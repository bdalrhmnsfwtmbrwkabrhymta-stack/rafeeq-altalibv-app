#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""مساعد صوتي محلي (زي سيري) على لابتوب متعلم.

يسمع من المايك، يحوّل الكلام لنص بـ whisper.cpp، يرد بـ qwen2.5-0.5b
اللي شغال على 127.0.0.1:9931، وينطق الرد بصوت عربي بـ piper.
كله محلي: مفيش إنترنت، مفيش أي خدمة مدفوعة، مكتبات بايثون القياسية بس.

كمان بيشغّل جسر HTTP صغير عشان بورد ESP32 يبقى مايك وسبيكر عن بعد:
  GET  /voice/health        -> حالة المساعد
  POST /voice/ask?wake=0|1  -> ياخد WAV (أو PCM خام + X-Rate) ويرجّع WAV بالرد
  GET  /voice/say?text=...  -> يرجّع WAV للنص من غير ما يشغّله على اللابتوب

أوضاع:
  python3 voice-assistant.py            # الحلقة العادية (يستنى كلمة التنبيه)
  python3 voice-assistant.py --once      # جملة واحدة وبعدين يقفل
  python3 voice-assistant.py --say TEXT  # ينطق نص ويقفل (اختبار الصوت)
  python3 voice-assistant.py --ask TEXT  # يسأل الموديل وينطق الرد (اختبار العقل)
  python3 voice-assistant.py --listen N  # يسجّل N ثانية ويكتب النص اللي سمعه
  python3 voice-assistant.py --bridge    # الجسر بس، من غير مايك اللابتوب
"""

import array
import base64
import http.server
import json
import math
import os
import re
import ssl
import subprocess
import sys
import tempfile
import threading
import time
import unicodedata
import urllib.error
import urllib.parse
import urllib.request
import wave

APP = "/home/et/rafiq-server"
VOICE = os.path.join(APP, "voice")
CONFIG_PATH = os.path.join(VOICE, "config.json")
LOG_PATH = os.path.join(APP, "voice.log")
PID_PATH = os.path.join(VOICE, "voice.pid")

RATE = 16000
CHANNELS = 1
SAMPLE_WIDTH = 2
FRAME_MS = 30
FRAME_BYTES = int(RATE * FRAME_MS / 1000) * SAMPLE_WIDTH * CHANNELS

DEFAULTS = {
    "rec_device": "hw:0,0",
    "play_device": "plughw:0,0",
    "whisper_bin": os.path.join(VOICE, "whisper", "whisper-cli"),
    "whisper_model": os.path.join(VOICE, "whisper", "ggml-small-q5_1.bin"),
    "whisper_fallbacks": [os.path.join(VOICE, "whisper", "ggml-base.bin"),
                          os.path.join(VOICE, "whisper", "ggml-tiny.bin")],
    "tools_enabled": True,
    "stream_reply": True,
    "tts_min_clause_chars": 14,
    "timer_max_minutes": 240,
    "allowed_apps": {
        "firefox": "firefox", "chrome": "google-chrome", "chromium": "chromium",
        "code": "code", "vscode": "code", "files": "nautilus",
        "calculator": "gnome-calculator", "terminal": "gnome-terminal",
        "vlc": "vlc", "settings": "gnome-control-center",
    },
    "tts_bin": os.path.join(VOICE, "sherpa", "sherpa-onnx-v1.13.8-linux-x64-shared", "bin",
                            "sherpa-onnx-offline-tts"),
    "tts_lib": os.path.join(VOICE, "sherpa", "sherpa-onnx-v1.13.8-linux-x64-shared", "lib"),
    "tts_model": os.path.join(VOICE, "sherpa", "vits-piper-ar_JO-kareem-medium-int8",
                              "ar_JO-kareem-medium.onnx"),
    "tts_tokens": os.path.join(VOICE, "sherpa", "vits-piper-ar_JO-kareem-medium-int8", "tokens.txt"),
    "tts_data_dir": os.path.join(VOICE, "sherpa", "vits-piper-ar_JO-kareem-medium-int8",
                                 "espeak-ng-data"),
    "capture_gain": 60,
    "stt_prompt": "أسئلة قصيرة بالعامية المصرية: يا متعلم، الساعة كام؟ الجو عامل ايه؟ افتح ملف المحاضرة. عايز ألخص الدرس.",
    "llm_url": "http://127.0.0.1:9931/v1/chat/completions",
    "llm_model": "qwen2.5-0.5b-instruct",
    "threads": 4,
    "lang": "ar",
    "wake_words": ["متعلم", "سيري"],
    "followup_seconds": 12,
    "silence_ms": 500,
    "max_utterance_seconds": 15,
    "min_utterance_seconds": 0.45,
    "speech_rms": 2500,
    "reply_limit": 60,
    "bridge_port": 8099,
    "page_token": "",
    "page_port": 8443,
    "cert_file": os.path.join(VOICE, "cert.pem"),
    "key_file": os.path.join(VOICE, "key.pem"),
    "gemini_key": "",
    "gemini_model": "gemini-3.1-flash-lite",
    "tts_length_scale": 0.9,
    "online": False,
    "tts_online": False,
    "bridge_enabled": True,
    "local_mic_enabled": True,
}


# ---------------------------------------------------------------- أدوات صغيرة
def load_config():
    cfg = dict(DEFAULTS)
    try:
        with open(CONFIG_PATH, "r", encoding="utf-8") as handle:
            cfg.update(json.load(handle) or {})
    except (OSError, ValueError):
        pass
    return cfg


def log(message):
    line = "[%s] %s" % (time.strftime("%Y-%m-%d %H:%M:%S"), message)
    print(line, flush=True)
    try:
        with open(LOG_PATH, "a", encoding="utf-8") as handle:
            handle.write(line + "\n")
    except OSError:
        pass


def normalize_arabic(text):
    """يشيل التشكيل ويوحّد الحروف عشان مقارنة كلمة التنبيه."""
    text = unicodedata.normalize("NFKC", text or "")
    text = re.sub(r"[\u064B-\u0652\u0670\u0640]", "", text)
    text = text.replace("أ", "ا").replace("إ", "ا").replace("آ", "ا")
    text = text.replace("ى", "ي").replace("ة", "ه").replace("ؤ", "و").replace("ئ", "ي")
    return text


def clean_for_speech(text):
    """يشيل الماركداون والرموز اللي مالهاش لازمة في الكلام."""
    text = re.sub(r"```.*?```", " ", text or "", flags=re.S)
    text = re.sub(r"[*_#`>|]+", " ", text)
    text = re.sub(r"\[(.*?)\]\(.*?\)", r"\1", text)
    text = re.sub(r"[\U0001F300-\U0001FAFF\u2600-\u27BF]", " ", text)
    text = re.sub(r"\s+", " ", text).strip()
    return text


# ---------------------------------------------------------------- حالة مشتركة (لصفحة الوش)
STATE = {
    "state": "idle",        # idle | listening | thinking | speaking
    "stage": "",            # stt | llm | tts
    "level": 0.0,           # 0..1 مستوى الصوت الحالي
    "question": "",
    "reply": "",
    "metrics": {},
    "turns": [],
    "since": time.time(),
}
STATE_LOCK = threading.Lock()


def set_state(state=None, **kw):
    with STATE_LOCK:
        if state is not None:
            STATE["state"] = state
            STATE["since"] = time.time()
        STATE.update(kw)


def note_metric(**kw):
    with STATE_LOCK:
        STATE["metrics"].update(kw)


# ---------------------------------------------------------------- تقطيع الكلام
def split_ready(buf, min_chars):
    """أجزاء جاهزة من بافر الستريم: تنتهي بعلامة وقف وطولها كفاية.

    النقطة بين رقمين (3.8) مش نهاية جملة.
    """
    ready = []
    while True:
        cut = -1
        size = len(buf)
        for index, char in enumerate(buf):
            if char in "!?؟":
                cut = index + 1
            elif char in ".،,":
                nxt = buf[index + 1] if index + 1 < size else ""
                prev = buf[index - 1] if index > 0 else ""
                if nxt and nxt.isspace():
                    cut = index + 1
                elif not nxt and not prev.isdigit():
                    cut = index + 1
            if cut != -1 and cut >= min_chars:
                break
        if cut == -1:
            break
        ready.append(buf[:cut].strip())
        buf = buf[cut:].lstrip()
    return ready, buf


# ---------------------------------------------------------------- أدوات الجهاز
TOOL_SPECS = [
    ("system_status", "{}", "حالة الجهاز: الرام والديسك والحرارة والبطارية"),
    ("open_app", '{"name":"firefox"}', "يفتح تطبيق من القائمة المسموحة"),
    ("timer", '{"minutes":10,"label":"تنبيه"}', "مؤقت بالدقايق"),
    ("volume", '{"level":60}', "يظبط صوت السبيكر من ٠ لـ١٠٠"),
    ("stop", "{}", "يوقف المؤقت"),
    ("time", "{}", "الساعة والتاريخ"),
]

TOOL_PROMPT = (
    "\n\nلو الطلب محتاج فعل على الجهاز، اطلع سطر واحد بس فيه JSON بالشكل ده "
    "وممنوع أي كلام تاني معاه:\n"
    '{"tool":"الاسم","args":{...}}\n'
    "الأدوات:\n"
    + "\n".join("- %s %s : %s" % item for item in TOOL_SPECS)
    + "\nأمثلة:\n"
    'مستخدم: عندك كام رام؟ -> {"tool":"system_status","args":{}}\n'
    'مستخدم: افتح المتصفح -> {"tool":"open_app","args":{"name":"firefox"}}\n'
    'مستخدم: نبهني بعد عشر دقايق -> {"tool":"timer","args":{"minutes":10,"label":"تنبيه"}}\n'
    "لو مش محتاج أداة، رد كلام عادي من غير JSON خالص."
)

TIMER = {"cancel": None, "label": "", "ends": 0.0}
TIMER_LOCK = threading.Lock()


def _mem_gb():
    total = avail = 0.0
    try:
        with open("/proc/meminfo", "r", encoding="utf-8") as handle:
            for line in handle:
                key, _, value = line.partition(":")
                if key == "MemTotal":
                    total = int(value.split()[0]) / 1024.0 / 1024.0
                elif key == "MemAvailable":
                    avail = int(value.split()[0]) / 1024.0 / 1024.0
    except (OSError, ValueError, IndexError):
        pass
    return total, avail


def _disk_gb():
    try:
        stat = os.statvfs("/")
        return stat.f_bavail * stat.f_frsize / 1e9, stat.f_blocks * stat.f_frsize / 1e9
    except OSError:
        return 0.0, 0.0


def _battery():
    try:
        for name in sorted(os.listdir("/sys/class/power_supply")):
            if not name.startswith("BAT"):
                continue
            with open("/sys/class/power_supply/%s/capacity" % name, "r",
                      encoding="utf-8") as handle:
                return "%s%%" % handle.read().strip()
    except OSError:
        pass
    return None


def _temp():
    try:
        for name in sorted(os.listdir("/sys/class/thermal")):
            if not name.startswith("thermal_zone"):
                continue
            try:
                with open("/sys/class/thermal/%s/temp" % name, "r", encoding="utf-8") as handle:
                    value = int(handle.read().strip())
            except (OSError, ValueError):
                continue
            if value > 1000:
                return "%d درجة" % (value // 1000)
    except OSError:
        pass
    return None


def tool_system_status(cfg, args):
    total, avail = _mem_gb()
    free, size = _disk_gb()
    parts = ["الرام %.1f جيجا فاضية من %.0f" % (avail, total),
             "الديسك %.0f جيجا فاضية من %.0f" % (free, size)]
    temp = _temp()
    if temp:
        parts.append("الحرارة %s" % temp)
    battery = _battery()
    if battery:
        parts.append("البطارية %s" % battery)
    return "، ".join(parts) + "."


def tool_open_app(cfg, args):
    apps = cfg.get("allowed_apps") or {}
    wanted = str(args.get("name") or "").strip().lower()
    command = apps.get(wanted)
    if not command:
        for key in sorted(apps):
            if key in wanted or wanted in key:
                command, wanted = apps[key], key
                break
    if not command:
        return "مش لاقي التطبيق ده. اللي عندي: %s." % "، ".join(sorted(apps))
    try:
        subprocess.Popen([command], stdout=subprocess.DEVNULL,
                         stderr=subprocess.DEVNULL, start_new_session=True)
    except OSError as error:
        log("فتح %s فشل: %s" % (command, error))
        return "مش قادر أفتح %s." % wanted
    return "فتحت %s." % wanted


def tool_timer(cfg, args):
    try:
        minutes = float(args.get("minutes") or 0)
    except (TypeError, ValueError):
        minutes = 0
    limit = float(cfg.get("timer_max_minutes") or 240)
    if minutes <= 0 or minutes > limit:
        return "قولي الوقت بالدقايق، من دقيقة لـ%d ساعة." % int(limit // 60)
    label = str(args.get("label") or "المؤقت").strip()[:60]
    tool_stop(cfg, {})
    event = threading.Event()
    with TIMER_LOCK:
        TIMER.update(cancel=event, label=label, ends=time.time() + minutes * 60)

    def fire():
        if event.wait(minutes * 60):
            return
        beep(cfg, freq=990, ms=260)
        speak("خلص الوقت. %s" % label, cfg)

    threading.Thread(target=fire, daemon=True).start()
    shown = int(minutes) if minutes >= 1 else round(minutes, 1)
    return "تمام، %s بعد %s دقيقة." % (label, shown)


def tool_volume(cfg, args):
    try:
        level = int(args.get("level"))
    except (TypeError, ValueError):
        return "قولي الصوت كام من مية."
    level = max(0, min(100, level))
    try:
        subprocess.call(["amixer", "-q", "sset", "Master", "%d%%" % level],
                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    except OSError:
        return "مفيش أداة صوت متاحة."
    return "الصوت بقى %d." % level


def tool_stop(cfg, args):
    with TIMER_LOCK:
        event = TIMER.get("cancel")
        label = TIMER.get("label")
        TIMER.update(cancel=None, label="", ends=0.0)
    if event:
        event.set()
        return "قفلت مؤقت %s." % label
    return "مفيش حاجة شغالة."


def tool_time(cfg, args):
    now = time.localtime()
    hour = now.tm_hour % 12 or 12
    if now.tm_hour < 12:
        part = "الصبح"
    elif now.tm_hour < 17:
        part = "بعد الضهر"
    else:
        part = "بالليل"
    days = ["الاتنين", "التلات", "الأربع", "الخميس", "الجمعة", "السبت", "الحد"]
    return "الساعة %d و%d دقيقة %s، يوم %s." % (hour, now.tm_min, part, days[now.tm_wday])


TOOL_FUNCS = {
    "system_status": tool_system_status,
    "open_app": tool_open_app,
    "timer": tool_timer,
    "volume": tool_volume,
    "stop": tool_stop,
    "time": tool_time,
}


def speech_clauses(text, min_chars=None):
    """كل أجزاء الكلام في نص كامل — بما فيها آخر جزء مش منتهي بعلامة."""
    ready, rest = split_ready(text or "", int(min_chars or 8))
    if rest.strip():
        ready.append(rest.strip())
    return ready or [text or ""]


def parse_tool(text):
    """يطلع {tool, args} من رد الموديل، أو None."""
    if not text:
        return None
    match = re.search(r'\{[^{}]*"tool"[^{}]*\}', text, re.S)
    if not match:
        return None
    try:
        obj = json.loads(match.group(0))
    except ValueError:
        return None
    if isinstance(obj, dict) and obj.get("tool"):
        return obj
    return None


def run_tool(cfg, name, args):
    func = TOOL_FUNCS.get(str(name or "").strip())
    if not func:
        return "الأمر ده مش موجود عندي."
    try:
        return func(cfg, args or {})
    except Exception as error:  # noqa: BLE001 - أداة ما تقعش البايبلاين
        log("أداة %s فشلت: %r" % (name, error))
        return "حصلت مشكلة وأنا بنفذ الأمر."


# ---------------------------------------------------------------- الصوت مع مستوى
def play_wav_with_level(path, cfg):
    """يشغّل wav وبيحرّك الفم على مستوى الصوت الحقيقي."""
    levels = []
    try:
        with wave.open(path, "rb") as handle:
            rate = handle.getframerate() or RATE
            width = handle.getsampwidth() or 2
            frames = handle.readframes(handle.getnframes())
        if width == 2:
            step = max(2, int(rate * 0.03) * width)
            for start in range(0, len(frames), step):
                chunk = frames[start:start + step]
                samples = array.array("h")
                samples.frombytes(chunk[:len(chunk) // 2 * 2])
                if not samples:
                    break
                total = 0
                for value in samples:
                    total += value * value
                levels.append(min(1.0, math.sqrt(total / len(samples)) / 9000.0))
    except (OSError, wave.Error, ValueError):
        levels = []
    try:
        proc = subprocess.Popen(["aplay", "-q", "-D", cfg["play_device"], path],
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    except OSError as error:
        log("aplay فشل: %s" % error)
        return False
    index = 0
    while proc.poll() is None:
        if levels and index < len(levels):
            set_state(level=levels[index])
            index += 1
        elif levels:
            set_state(level=0.0)
        time.sleep(0.03)
    set_state(level=0.0)
    return proc.returncode == 0


# ---------------------------------------------------------------- الرد بالستريم
def system_prompt(cfg):
    prompt = SYSTEM_PROMPT
    if cfg.get("tools_enabled", True):
        prompt = prompt + TOOL_PROMPT
    # Qwen3 بيفكر قبل ما يرد افتراضيًا، والتفكير بيضيع ثواني ومساحة ctx
    return prompt + "\n/no_think"


def ask_llm_stream(question, cfg, history=None):
    """أجزاء الرد من الموديل (SSE). بيرفع لو الاتصال فشل."""
    messages = [{"role": "system", "content": system_prompt(cfg)}]
    for item in (history or [])[-4:]:
        messages.append(item)
    messages.append({"role": "user", "content": question})
    payload = json.dumps({
        "model": cfg["llm_model"],
        "messages": messages,
        "temperature": 0.6,
        "max_tokens": 120,
        "stream": True,
        "cache_prompt": True,
    }).encode("utf-8")
    request = urllib.request.Request(cfg["llm_url"], data=payload,
                                     headers={"Content-Type": "application/json"})
    response = urllib.request.urlopen(request, timeout=120)
    try:
        for raw in response:
            line = raw.decode("utf-8", "ignore").strip()
            if not line.startswith("data:"):
                continue
            data = line[5:].strip()
            if data == "[DONE]":
                break
            try:
                obj = json.loads(data)
            except ValueError:
                continue
            for choice in obj.get("choices") or []:
                piece = (choice.get("delta") or {}).get("content") or ""
                if piece:
                    yield piece
    finally:
        response.close()


def respond(question, cfg, history=None, speak_it=True):
    """يرد على السؤال: ستريم + نطق أول جملة بدري. بيرجّع (نص، مقاييس)."""
    started = time.time()
    set_state("thinking", stage="llm", question=question, reply="")
    metrics = {"stt_ms": STATE["metrics"].get("stt_ms", 0)}
    queue_clauses = []
    first_audio = [0.0]
    first_token = [0.0]
    spoken = [0.0]
    queue = None
    worker = None

    if speak_it:
        import queue as _queue  # noqa: F401 - عشان ما نلمسش اسم queue بره
        queue = _queue.Queue()

        def speaker():
            while True:
                clause = queue.get()
                if clause is None:
                    break
                path = tts_to_file(clause, cfg)
                if not path:
                    continue
                if not first_audio[0]:
                    first_audio[0] = (time.time() - started) * 1000.0
                    set_state("speaking", stage="tts")
                begin = time.time()
                play_wav_with_level(path, cfg)
                spoken[0] += time.time() - begin

        worker = threading.Thread(target=speaker, daemon=True)
        worker.start()

    buffer = ""
    said = []
    stream_failed = False
    if cfg.get("stream_reply", True):
        try:
            for piece in ask_llm_stream(question, cfg, history):
                if not first_token[0]:
                    first_token[0] = (time.time() - started) * 1000.0
                    set_state(stage="tts")
                buffer += piece
                head = buffer.lstrip()
                if '"tool"' in buffer or head.startswith("{"):
                    continue
                ready, buffer = split_ready(buffer, int(cfg.get("tts_min_clause_chars") or 14))
                for clause in ready:
                    said.append(clause)
                    if queue is not None:
                        queue.put(clause)
        except Exception as error:  # noqa: BLE001
            stream_failed = True
            log("الستريم فشل (%r) — هرجع للطلب العادي" % (error,))
    if stream_failed or not cfg.get("stream_reply", True):
        reply = ask_llm(question, cfg, history)
        buffer = reply or ""
        said = []

    tool = parse_tool(buffer)
    if tool:
        log("أداة: %s %s" % (tool.get("tool"), tool.get("args")))
        answer = run_tool(cfg, tool.get("tool"), tool.get("args"))
        said = []
        if queue is not None:
            for clause in speech_clauses(answer, 1):
                queue.put(clause)
        reply_text = answer
    else:
        reply_text = clean_for_speech(" ".join(said + [buffer]))
        if queue is not None and not said:
            for clause in speech_clauses(reply_text, 1):
                queue.put(clause)

    if queue is not None:
        queue.put(None)
        worker.join()

    if not speak_it:
        # في القياس بنحوّل أول جملة لصوت من غير ما نشغّلها، عشان رقم «أول صوت» يبقى حقيقي
        head = (speech_clauses(reply_text, 1) or [reply_text])[0]
        if head:
            tts_to_file(head, cfg)
            first_audio[0] = (time.time() - started) * 1000.0

    metrics.update({
        "llm_ttft_ms": int(first_token[0] or (time.time() - started) * 1000.0),
        "tts_first_ms": int(first_audio[0]),
        "speech_s": round(spoken[0], 2),
        "total_ms": int((time.time() - started) * 1000.0),
        "tool": (tool or {}).get("tool") if tool else None,
    })
    if speak_it:
        set_state("idle", stage="", reply=reply_text)
    with STATE_LOCK:
        STATE["metrics"].update(metrics)
        STATE["turns"] = (STATE["turns"] + [{"q": question, "a": reply_text,
                                             "m": metrics}])[-5:]
    if history is not None:
        history.append({"role": "user", "content": question})
        history.append({"role": "assistant", "content": reply_text})
    return reply_text, metrics


def drop_capture_gain(cfg):
    """لو المايك بيشبع، ننزّل المكسب درجة ونحفظه."""
    gain = int(cfg.get("capture_gain") or 100)
    new_gain = max(20, int(gain * 0.5))
    if new_gain == gain:
        return
    cfg["capture_gain"] = new_gain
    for control in ("Capture", "Digital"):
        try:
            subprocess.call(["amixer", "-c", "0", "sset", control, "%d%%" % new_gain, "cap"],
                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        except OSError:
            pass
    log("المايك كان مشبع، نزّلت المكسب من %d%% لـ%d%%" % (gain, new_gain))


def probe_online(cfg):
    """بيقيس Gemini مرة واحدة: لو بطيء أو فشل، بنشتغل محلي في الجلسة دي."""
    if not cfg.get("gemini_key"):
        return
    started = time.time()
    text = gemini_call(cfg, [{"text": "قول تمام"}], max_tokens=16, timeout=8)
    took = time.time() - started
    if not text:
        cfg["online"] = False
        log("Gemini مش راد (%0.1f ث) — هشتغل محلي" % took)
        return
    log("Gemini سريع: %.1f ث (%s)" % (took, text[:30]))
    if took > 4.0:
        cfg["online"] = False
        log("Gemini بطيء (%0.1f ث) — المحلي أسرع، هشتغل محلي" % took)
        return
    voice_started = time.time()
    voice = tts_online("تمام", cfg)
    voice_took = time.time() - voice_started
    if not voice:
        cfg["tts_online"] = False
        log("صوت Gemini مش راد (%.1f ث) — هستخدم الصوت المحلي" % voice_took)
    else:
        log("صوت Gemini سريع: %.1f ث" % voice_took)


def warm_model(cfg):
    """طلب صغير في الأول عشان الموديل يسخّن والرد الأول ما يبقاش بطيء."""
    started = time.time()
    try:
        reply = ask_llm("السلام عليكم", cfg)
        log("تسخين الموديل: %.1f ث (%s)" % (time.time() - started, (reply or "")[:40]))
        tts_to_file("تمام", cfg)
    except Exception as error:  # noqa: BLE001 - مش مشكلة لو فشل
        log("تسخين الموديل فشل: %r" % (error,))
    try:
        probe_online(cfg)
    except Exception as error:  # noqa: BLE001
        log("فحص Gemini فشل: %r" % (error,))


def apply_capture_gain(cfg):
    """يثبّت مكسب المايك اللي اتظبط وقت التثبيت (عشان ما يشبعش)."""
    gain = int(cfg.get("capture_gain") or 0)
    if not gain:
        return
    for control in ("Capture", "Digital"):
        try:
            subprocess.call(["amixer", "-c", "0", "sset", control, "%d%%" % gain, "cap"],
                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        except OSError:
            pass


def play_wav(path, cfg):
    try:
        return subprocess.call(
            ["aplay", "-q", "-D", cfg["play_device"], path],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL) == 0
    except OSError as error:
        log("aplay فشل: %s" % error)
        return False


def beep(cfg, freq=880, ms=90):
    """نغمة قصيرة بتقول للمستخدم إن المساعد سمع كلمة التنبيه."""
    try:
        frames = array.array("h")
        total = int(RATE * ms / 1000)
        for i in range(total):
            frames.append(int(6000 * math.sin(2 * math.pi * freq * i / RATE)))
        with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as handle:
            path = handle.name
        with wave.open(path, "wb") as wav:
            wav.setnchannels(1)
            wav.setsampwidth(2)
            wav.setframerate(RATE)
            wav.writeframes(frames.tobytes())
        play_wav(path, cfg)
        os.unlink(path)
    except Exception as error:  # noqa: BLE001 - النغمة مش أساسية
        log("beep: %s" % error)


# ---------------------------------------------------------------- التسجيل
class Recorder:
    """يقرا من arecord على طول ويقطّع الكلام بفاصل السكوت."""

    def __init__(self, cfg):
        self.cfg = cfg
        self.proc = None
        self.stderr_path = os.path.join(VOICE, "arecord.err")

    def start(self):
        self.stop()
        cmd = ["arecord", "-q", "-D", self.cfg["rec_device"], "-f", "S16_LE",
               "-r", str(RATE), "-c", str(CHANNELS), "-t", "raw"]
        try:
            err = open(self.stderr_path, "wb")
            self.proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=err,
                                         bufsize=0)
        except OSError as error:
            log("arecord مشتغلش: %s" % error)
            self.proc = None
            return False
        return True

    def stop(self):
        if self.proc is not None:
            try:
                self.proc.terminate()
                self.proc.wait(timeout=3)
            except Exception:  # noqa: BLE001
                try:
                    self.proc.kill()
                except Exception:  # noqa: BLE001
                    pass
            self.proc = None

    def frames(self):
        """جيلد الفريمات الخام من arecord."""
        if self.proc is None or self.proc.stdout is None:
            return
        while True:
            chunk = self.proc.stdout.read(FRAME_BYTES)
            if not chunk:
                raise IOError("arecord قفل")
            if len(chunk) < FRAME_BYTES:
                chunk += self.proc.stdout.read(FRAME_BYTES - len(chunk))
            if len(chunk) < FRAME_BYTES:
                raise IOError("arecord قفل")
            yield chunk

    @staticmethod
    def rms(frame):
        samples = array.array("h")
        samples.frombytes(frame)
        if not samples:
            return 0.0
        total = 0
        for value in samples:
            total += value * value
        return math.sqrt(total / len(samples))


def record_utterance(rec, cfg, max_seconds=None):
    """يستنى كلام ويقف عند السكوت. بيرجّع مسار wav أو None."""
    if not rec.start():
        return None
    max_seconds = max_seconds or cfg["max_utterance_seconds"]
    silence_frames = int(cfg["silence_ms"] / FRAME_MS)
    pre_roll = 10                      # ٣٠٠ ملي قبل بداية الكلام
    threshold = cfg["speech_rms"]
    noise = None
    ring = []
    collected = []
    speaking = False
    quiet = 0
    started_at = None
    warmup = 6
    saturated = 0
    first_levels = []
    try:
        for frame in rec.frames():
            if warmup > 0:
                warmup -= 1
                continue
            level = Recorder.rms(frame)
            if len(first_levels) < 3:
                first_levels.append(int(level))
                if len(first_levels) == 3:
                    log("أول ٣ مستويات من المايك: %s" % first_levels)
            if noise is None:
                noise = max(level, 50.0)
            if level > 28000:
                # saturation: the capture is clipping, this is not speech
                saturated += 1
                if saturated in (40, 80):
                    drop_capture_gain(cfg)
                continue
            saturated = 0
            if not speaking:
                noise = (noise * 0.985) + (level * 0.015)
                gate = max(threshold, noise * 2.5)
                ring.append(frame)
                if len(ring) > pre_roll:
                    ring.pop(0)
                if level >= gate:
                    speaking = True
                    started_at = time.time()
                    collected = list(ring)
                    quiet = 0
                    log("سمعت كلام (مستوى %.0f)" % level)
                continue
            collected.append(frame)
            quiet = quiet + 1 if level < max(threshold, noise * 2.2) else 0
            duration = time.time() - started_at
            if quiet >= silence_frames:
                break
            if duration >= max_seconds:
                log("قطعت التسجيل عند %.0f ثانية" % duration)
                break
    except Exception as error:  # noqa: BLE001
        log("خطأ في التسجيل: %s" % error)
        return None
    finally:
        rec.stop()
    if not collected:
        return None
    seconds = len(collected) * FRAME_MS / 1000.0
    if seconds < cfg["min_utterance_seconds"]:
        log("الكلام قصير أوي (%.2f ث)" % seconds)
        return None
    path = os.path.join(VOICE, "last-utterance.wav")
    with wave.open(path, "wb") as wav:
        wav.setnchannels(CHANNELS)
        wav.setsampwidth(SAMPLE_WIDTH)
        wav.setframerate(RATE)
        wav.writeframes(b"".join(collected))
    log("سجلت %.1f ثانية" % seconds)
    return path


# ---------------------------------------------------------------- الكلام
def pick_whisper_model(cfg):
    """أول موديل موجود من القايمة — عشان ما نقعش لو ملف ناقص."""
    for candidate in [cfg.get("whisper_model")] + list(cfg.get("whisper_fallbacks") or []):
        if candidate and os.path.exists(candidate):
            return candidate
    return cfg.get("whisper_model")


def transcribe(path, cfg):
    if cfg.get("online", False) and cfg.get("gemini_key"):
        online = transcribe_online(path, cfg)
        if online:
            return online
    model = pick_whisper_model(cfg)
    cmd = [cfg["whisper_bin"], "-m", model, "-f", path,
           "-l", cfg["lang"], "-t", str(cfg["threads"]), "-nt", "-np", "-bs", "1"]
    if cfg.get("stt_prompt"):
        cmd += ["--prompt", cfg["stt_prompt"]]
    started = time.time()
    try:
        result = subprocess.run(cmd, capture_output=True, text=True, timeout=180)
    except (OSError, subprocess.TimeoutExpired) as error:
        log("whisper فشل: %s" % error)
        return ""
    text = (result.stdout or "").strip()
    if result.returncode != 0:
        log("whisper رجّع %s: %s" % (result.returncode, (result.stderr or "")[-300:]))
    lines = []
    for line in text.splitlines():
        line = line.strip()
        if not line or line.startswith("["):
            continue
        lines.append(line)
    text = " ".join(lines).strip()
    took = time.time() - started
    log("النص (%.1f ث): %s" % (took, text or "<فاضي>"))
    note_metric(stt_ms=int(took * 1000), stt_model=os.path.basename(model))
    return text


GEMINI_TTS_MODEL = "gemini-2.5-flash-preview-tts"
GEMINI_TTS_VOICE = "Kore"


def tts_online(text, cfg):
    """صوت من Gemini (أسرع من المحلي على الجهاز ده). بيرجّع المسار أو None."""
    key = str(cfg.get("gemini_key") or "").strip()
    if not key or not cfg.get("online", False) or not cfg.get("tts_online", False):
        return None
    payload = json.dumps({
        "contents": [{"parts": [{"text": text}]}],
        "generationConfig": {
            "responseModalities": ["AUDIO"],
            "speechConfig": {"voiceConfig": {"prebuiltVoiceConfig": {"voiceName": GEMINI_TTS_VOICE}}},
        },
    }).encode("utf-8")
    request = urllib.request.Request(
        "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s"
        % (GEMINI_TTS_MODEL, key), data=payload, headers={"Content-Type": "application/json"})
    started = time.time()
    try:
        with urllib.request.urlopen(request, timeout=6) as response:
            body = json.loads(response.read().decode("utf-8"))
    except (urllib.error.URLError, OSError, ValueError) as error:
        log("Gemini TTS فشل: %s" % error)
        return None
    try:
        parts = body["candidates"][0]["content"]["parts"]
        data = None
        for part in parts:
            inline = part.get("inlineData") or part.get("inline_data")
            if inline and inline.get("data"):
                data = inline["data"]
                break
        if not data:
            raise KeyError("no audio")
        pcm = base64.b64decode(data)
    except (KeyError, IndexError, TypeError, ValueError):
        log("Gemini TTS رد مش مفهوم: %s" % str(body)[:140])
        return None
    path = os.path.join(VOICE, "reply.wav")
    with wave.open(path, "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(24000)
        wav.writeframes(pcm)
    log("صوت Gemini في %.1f ث (%.1f ث كلام)" % (time.time() - started, len(pcm) / 2.0 / 24000))
    return path


def tts_to_file(text, cfg):
    """يحوّل نص لملف wav بصوت عربي (sherpa-onnx + piper voice). بيرجّع المسار أو None."""
    text = clean_for_speech(text)
    if not text:
        return None
    if len(text) > cfg["reply_limit"]:
        text = text[:cfg["reply_limit"]].rsplit(" ", 1)[0] + "."
    online = tts_online(text, cfg)
    if online:
        return online
    out = os.path.join(VOICE, "reply.wav")
    cmd = [cfg["tts_bin"],
           "--vits-model=%s" % cfg["tts_model"],
           "--vits-tokens=%s" % cfg["tts_tokens"],
           "--vits-data-dir=%s" % cfg["tts_data_dir"],
           "--num-threads=%d" % cfg["threads"],
           "--vits-length-scale=%s" % (cfg.get("tts_length_scale") or 1.0),
           "--output-filename=%s" % out,
           text]
    env = dict(os.environ)
    env["LD_LIBRARY_PATH"] = cfg["tts_lib"] + ":" + env.get("LD_LIBRARY_PATH", "")
    started = time.time()
    try:
        result = subprocess.run(cmd, capture_output=True, text=True, timeout=180, env=env)
    except (OSError, subprocess.TimeoutExpired) as error:
        log("الصوت مشتغلش: %s" % error)
        return None
    if result.returncode != 0 or not os.path.exists(out):
        log("tts رجّع %s: %s" % (result.returncode, (result.stderr or "")[-300:]))
        return None
    log("اتحوّل لصوت في %.1f ث: %s" % (time.time() - started, text))
    return out


def speak(text, cfg):
    path = tts_to_file(text, cfg)
    if not path:
        return False
    if cfg.get("face_enabled", True):
        set_state("speaking", stage="tts")
        ok = play_wav_with_level(path, cfg)
        set_state("idle", stage="")
        return ok
    return play_wav(path, cfg)


# ---------------------------------------------------------------- العقل
SYSTEM_PROMPT = (
    "انت «متعلم»، مساعد صوتي على لابتوب المستخدم. اتكلم **عامية مصرية** بس "
    "(«أيوه»، «معلش»، «تحت أمرك»، «زي الفل»). ممنوع الفصحى الرسمية وممنوع "
    "«كيف يمكنني مساعدتك». **الرد سطر واحد بس، ١٠ كلمات بالكتير**، لأن كلامك "
    "بيتقال بصوت عالي والوقت مهم. لو السؤال محتاج تفصيل، ادّي أهم حاجة واسأله "
    "لو عايز أكتر. لو مش عارف، قول «مش عارف» بصراحة."
)


GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s"


def gemini_call(cfg, parts, max_tokens=60, timeout=15):
    """نداء واحد لـ Gemini. بيرجّع النص أو "" لو فشل/مفيش مفتاح."""
    key = str(cfg.get("gemini_key") or "").strip()
    if not key or not cfg.get("online", True):
        return ""
    model = cfg.get("gemini_model") or "gemini-3.1-flash-lite"
    for name, budget in ((model, 0), (model, None), ("gemini-flash-latest", 0)):
        config = {"temperature": 0.4, "maxOutputTokens": max_tokens}
        if budget is not None:
            config["thinkingConfig"] = {"thinkingBudget": budget}
        payload = json.dumps({"contents": [{"parts": parts}],
                              "generationConfig": config}).encode("utf-8")
        request = urllib.request.Request(
            GEMINI_URL % (name, key), data=payload,
            headers={"Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(request, timeout=timeout) as response:
                body = json.loads(response.read().decode("utf-8"))
        except urllib.error.HTTPError as error:
            log("Gemini %s (budget %s): HTTP %s" % (name, budget, error.code))
            if error.code in (400, 403, 404):
                continue
            return ""
        except (urllib.error.URLError, OSError, ValueError) as error:
            log("Gemini %s: %s" % (name, error))
            return ""
        try:
            candidate = body["candidates"][0]
            pieces = candidate["content"]["parts"]
            text = "".join(p.get("text", "") for p in pieces).strip()
        except (KeyError, IndexError, TypeError):
            text = ""
        if text:
            return text
        log("Gemini %s: رد فاضي (%s)" % (name, str(body)[:120]))
    return ""


def transcribe_online(path, cfg):
    """تحويل الكلام لنص عن طريق Gemini. بيرجّع "" لو فشل (فنرجع للمحلي)."""
    try:
        with open(path, "rb") as handle:
            audio = base64.b64encode(handle.read()).decode("ascii")
    except OSError:
        return ""
    started = time.time()
    text = gemini_call(cfg, [
        {"text": "فرّغ الكلام اللي في التسجيل ده بالحرف بالعربي المصري. "
                 "اكتب النص بس، من غير أي شرح ولا تعليق."},
        {"inline_data": {"mime_type": "audio/wav", "data": audio}},
    ], max_tokens=400, timeout=20)
    if not text:
        return ""
    text = text.strip().strip('"')
    log("Gemini سمع في %.1f ث: %s" % (time.time() - started, text[:120]))
    return text


def ask_gemini(question, cfg, history=None):
    """الرد من Gemini، وبيرجّع "" لو فشل (فنرجع للمحلي)."""
    messages = SYSTEM_PROMPT
    if history:
        tail = "\n".join("%s: %s" % ("المستخدم" if m["role"] == "user" else "انت", m["content"])
                         for m in history[-4:])
        messages = messages + "\n\nآخر الكلام:\n" + tail
    started = time.time()
    text = gemini_call(cfg, [{"text": messages + "\n\nالمستخدم: " + question}],
                       max_tokens=160, timeout=5)
    if not text:
        return ""
    text = clean_for_speech(text)
    log("Gemini رد في %.1f ث: %s" % (time.time() - started, text[:120]))
    return text


def ask_llm(question, cfg, history=None):
    messages = [{"role": "system", "content": SYSTEM_PROMPT}]
    for item in (history or [])[-6:]:
        messages.append(item)
    messages.append({"role": "user", "content": question})
    payload = json.dumps({
        "model": cfg["llm_model"],
        "messages": messages,
        "temperature": 0.6,
        "max_tokens": 40,
        "stream": False,
    }).encode("utf-8")
    request = urllib.request.Request(cfg["llm_url"], data=payload,
                                     headers={"Content-Type": "application/json"})
    started = time.time()
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            body = json.loads(response.read().decode("utf-8"))
    except (urllib.error.URLError, OSError, ValueError) as error:
        log("الموديل مش راد: %s" % error)
        return ""
    try:
        reply = body["choices"][0]["message"]["content"]
    except (KeyError, IndexError, TypeError):
        log("رد الموديل مش مفهوم: %s" % str(body)[:200])
        return ""
    reply = clean_for_speech(reply)
    log("الموديل رد في %.1f ث: %s" % (time.time() - started, reply))
    return reply


# ---------------------------------------------------------------- كلمة التنبيه
def find_wake(text, cfg):
    """بيرجّع السؤال من غير كلمة التنبيه، أو None لو مش بينادي عليه."""
    norm = normalize_arabic(text)
    for word in cfg["wake_words"]:
        if normalize_arabic(word) not in norm:
            continue
        rest = text
        for candidate in (word, "يا " + word, "يا" + word):
            rest = re.sub(re.escape(candidate), " ", rest, count=1)
        return rest.strip(" ،,.؟!؟")
    return None


# ---------------------------------------------------------------- جسر البورد
PAGE_HTML = """<!doctype html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<meta name="theme-color" content="#111827">
<title>متعلم — المساعد الصوتي</title>
<style>
  :root { color-scheme: dark; }
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  body { margin:0; min-height:100vh; background:#0b1220; color:#e5e7eb;
         font-family: system-ui, "Segoe UI", Tahoma, sans-serif;
         display:flex; flex-direction:column; align-items:center; justify-content:space-between;
         padding:18px 16px 26px; }
  header { text-align:center; margin-top:6px; }
  h1 { font-size:20px; margin:0 0 4px; font-weight:700; }
  #state { font-size:17px; color:#9ca3af; min-height:24px; }
  #state.on { color:#34d399; }
  #state.think { color:#fbbf24; }
  #state.talk { color:#60a5fa; }
  #log { width:100%; max-width:520px; font-size:14px; color:#94a3b8; line-height:1.7;
         min-height:72px; text-align:center; }
  #btn { width:min(74vw, 260px); height:min(74vw, 260px); border-radius:50%;
         border:0; background:linear-gradient(160deg,#2563eb,#1e40af); color:#fff;
         font-size:22px; font-weight:700; box-shadow:0 12px 40px rgba(37,99,235,.45);
         transition:transform .08s ease, background .2s ease; touch-action:none;
         display:flex; align-items:center; justify-content:center; user-select:none; }
  #btn:active, #btn.rec { transform:scale(.96); background:linear-gradient(160deg,#dc2626,#991b1b);
         box-shadow:0 12px 40px rgba(220,38,38,.45); }
  #btn:disabled { opacity:.45; }
  footer { font-size:12px; color:#64748b; text-align:center; line-height:1.6; }
  #level { width:min(74vw,260px); height:6px; border-radius:3px; background:#1f2937; margin:10px 0 0; overflow:hidden; }
  #level > i { display:block; height:100%; width:0; background:#34d399; transition:width .06s linear; }
</style>
</head>
<body>
<header>
  <h1>متعلم</h1>
  <div id="state">جاهز — دوس واتكلم</div>
  <div id="level"><i></i></div>
</header>
<div id="log">اضغط الزرار وانت بتتكلم، وسيبه لما تخلص. الرد هيطلع من سماعة الموبايل.</div>
<button id="btn">اتكلم</button>
<footer>صفحة محلية على اللابتوب — مفيش إنترنت ومفيش تسجيل بيتحفظ</footer>
<script>
const K = new URLSearchParams(location.search).get("k") || "";
const btn = document.getElementById("btn");
const stateEl = document.getElementById("state");
const logEl = document.getElementById("log");
const levelEl = document.querySelector("#level > i");
let ctx = null, stream = null, node = null, chunks = [], recording = false, busy = false, sampleRate = 16000;

function setState(text, cls) {
  stateEl.textContent = text;
  stateEl.className = cls || "";
}

async function ensureMic() {
  if (stream) return;
  stream = await navigator.mediaDevices.getUserMedia({
    audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true, autoGainControl: true }
  });
  ctx = new (window.AudioContext || window.webkitAudioContext)({ sampleRate: 16000 });
  sampleRate = ctx.sampleRate || 16000;
  const src = ctx.createMediaStreamSource(stream);
  node = ctx.createScriptProcessor(4096, 1, 1);
  node.onaudioprocess = (event) => {
    if (!recording) return;
    const data = event.inputBuffer.getChannelData(0);
    chunks.push(new Float32Array(data));
    let peak = 0;
    for (let i = 0; i < data.length; i += 8) peak = Math.max(peak, Math.abs(data[i]));
    levelEl.style.width = Math.min(100, Math.round(peak * 140)) + "%";
  };
  src.connect(node);
  node.connect(ctx.destination);
}

function toWav(buffers, rate) {
  let length = 0;
  for (const b of buffers) length += b.length;
  const pcm = new Int16Array(length);
  let offset = 0;
  for (const b of buffers) {
    for (let i = 0; i < b.length; i++) {
      const v = Math.max(-1, Math.min(1, b[i]));
      pcm[offset++] = v < 0 ? v * 0x8000 : v * 0x7fff;
    }
  }
  const buffer = new ArrayBuffer(44 + pcm.length * 2);
  const view = new DataView(buffer);
  const str = (o, s) => { for (let i = 0; i < s.length; i++) view.setUint8(o + i, s.charCodeAt(i)); };
  str(0, "RIFF"); view.setUint32(4, 36 + pcm.length * 2, true); str(8, "WAVE");
  str(12, "fmt "); view.setUint32(16, 16, true); view.setUint16(20, 1, true);
  view.setUint16(22, 1, true); view.setUint32(24, rate, true);
  view.setUint32(28, rate * 2, true); view.setUint16(32, 2, true); view.setUint16(34, 16, true);
  str(36, "data"); view.setUint32(40, pcm.length * 2, true);
  new Int16Array(buffer, 44).set(pcm);
  return new Blob([buffer], { type: "audio/wav" });
}

async function start() {
  if (recording || busy) return;
  try {
    await ensureMic();
    if (ctx.state === "suspended") await ctx.resume();
  } catch (err) {
    setState("محتاج إذن المايك", "");
    logEl.textContent = "المتصفح رفض المايك: " + err.message + " — لازم تفتح الرابط من غير تحذير شهادة، وتسمح بالمايك.";
    return;
  }
  chunks = [];
  recording = true;
  btn.classList.add("rec");
  btn.textContent = "بسمع…";
  setState("بيسمع…", "on");
  logEl.textContent = "اتكلم عادي، ولما تخلص سيب الزرار.";
}

async function stop() {
  if (!recording) return;
  recording = false;
  btn.classList.remove("rec");
  btn.textContent = "بيفكر…";
  btn.disabled = true;
  levelEl.style.width = "0%";
  setState("بيفكر…", "think");
  const blob = toWav(chunks, sampleRate);
  chunks = [];
  if (blob.size < 8000) {
    setState("مسمعتش حاجة", "");
    logEl.textContent = "الصوت كان قصير أوي — دوس تاني واتكلم أقرب للمايك.";
    btn.disabled = false; btn.textContent = "اتكلم";
    return;
  }
  const started = Date.now();
  try {
    const res = await fetch("/voice/ask?wake=0&k=" + encodeURIComponent(K), {
      method: "POST", headers: { "Content-Type": "audio/wav" }, body: blob
    });
    const type = res.headers.get("Content-Type") || "";
    if (type.indexOf("audio") === 0) {
      const audio = new Audio(URL.createObjectURL(await res.blob()));
      setState("بيرد…", "talk");
      logEl.textContent = "الرد وصل بعد " + ((Date.now() - started) / 1000).toFixed(1) + " ثانية.";
      audio.onended = () => { setState("جاهز — دوس واتكلم", ""); btn.disabled = false; btn.textContent = "اتكلم"; };
      await audio.play();
    } else {
      const data = await res.json().catch(() => ({}));
      setState("مفهمتش", "");
      logEl.textContent = "اللابتوب مردّش: " + (data.error || res.status);
      btn.disabled = false; btn.textContent = "اتكلم";
    }
  } catch (err) {
    setState("مش قادر أوصل لللابتوب", "");
    logEl.textContent = "الشبكة قطعت: " + err.message;
    btn.disabled = false; btn.textContent = "اتكلم";
  }
}

btn.addEventListener("pointerdown", (e) => { e.preventDefault(); start(); });
btn.addEventListener("pointerup", (e) => { e.preventDefault(); stop(); });
btn.addEventListener("pointercancel", () => stop());
btn.addEventListener("pointerleave", () => { if (recording) stop(); });
if (!navigator.mediaDevices || !window.isSecureContext) {
  setState("الرابط لازم يبقى HTTPS", "");
  logEl.textContent = "المتصفح بيمنع المايك على http. افتح رابط https اللي فوق.";
  btn.disabled = true;
}
</script>
</body>
</html>
"""


def pcm_to_wav(pcm_path, wav_path, rate=16000, channels=1, width=2):
    with open(pcm_path, "rb") as handle:
        data = handle.read()
    with wave.open(wav_path, "wb") as wav:
        wav.setnchannels(channels)
        wav.setsampwidth(width)
        wav.setframerate(rate)
        wav.writeframes(data)
    return len(data)


FACE_HTML = r"""<!doctype html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>مساعد — الوش</title>
<style>
  :root { color-scheme: dark; --cyan:#38bdf8; }
  * { box-sizing:border-box; }
  html,body { height:100%; margin:0; background:#070d17; color:#e2e8f0;
    font-family:system-ui,"Segoe UI",Tahoma,sans-serif; overflow:hidden; }
  #wrap { height:100%; display:flex; flex-direction:column; align-items:center;
    justify-content:center; gap:2.5vh; padding:2vh 3vw; }
  #pipe { display:flex; gap:14px; direction:ltr; }
  .chip { display:flex; flex-direction:column; align-items:center; gap:2px;
    border:2px solid #1f3b57; border-radius:14px; padding:6px 18px; min-width:96px;
    background:#0b1726; color:#5b7791; font-size:13px; transition:.25s; }
  .chip b { font-size:15px; letter-spacing:.5px; }
  .chip small { font-size:11px; opacity:.85; }
  .chip.on { border-color:var(--cyan); color:#e0f2fe; background:#0e2233;
    box-shadow:0 0 20px rgba(56,189,248,.35); }
  #face { position:relative; width:min(68vw,50vh); aspect-ratio:1.42/1; }
  .eye { position:absolute; top:17%; width:25%; height:31%; background:var(--cyan);
    border-radius:40% 40% 42% 42%; transition:transform .22s ease, height .22s ease,
    border-radius .22s ease, opacity .3s ease; }
  #eyeL { left:12%; } #eyeR { right:12%; }
  #mouth { position:absolute; left:50%; bottom:15%; transform:translateX(-50%);
    width:20%; height:9%; background:var(--cyan);
    border-radius:10px 10px 999px 999px;
    transition:height .07s linear, width .12s linear, border-radius .18s ease; }
  #face.idle .eye { animation:blink 6.5s infinite; }
  @keyframes blink { 0%,93%,100% { transform:scaleY(1); } 96% { transform:scaleY(.1); } }
  #face.listen .eye { transform:scaleY(1.09); }
  #face.listen #mouth { width:15%; height:6%; border-radius:999px; }
  #face.think .eye { transform:scaleY(.82) translateY(-3%); }
  #face.think #mouth { width:12%; height:4.5%; border-radius:999px; }
  #face.talk #mouth { border-radius:999px; }
  #face.off .eye { height:5%; border-radius:999px; opacity:.4; animation:none; }
  #cap { text-align:center; max-width:84vw; min-height:3.6em; }
  #q { font-size:clamp(12px,1.6vw,16px); color:#5b7791; }
  #a { font-size:clamp(16px,2.4vw,25px); color:#e2e8f0; line-height:1.55; margin-top:.35em; }
  #foot { position:fixed; bottom:8px; left:0; right:0; text-align:center;
    font-size:11px; color:#2c4055; }
</style>
</head>
<body>
<div id="wrap">
  <div id="pipe">
    <div class="chip" id="c-stt"><b>STT</b><small>بيسمع</small></div>
    <div class="chip" id="c-llm"><b>LLM</b><small>بيفكر</small></div>
    <div class="chip" id="c-tts"><b>TTS</b><small>بيتكلم</small></div>
  </div>
  <div id="face" class="idle">
    <div class="eye" id="eyeL"></div>
    <div class="eye" id="eyeR"></div>
    <div id="mouth"></div>
  </div>
  <div id="cap"><div id="q"></div><div id="a"></div></div>
</div>
<div id="foot">مساعد محلي — الصوت مايطلعش من الجهاز · قول «يا متعلم»</div>
<script>
const face = document.getElementById("face");
const mouth = document.getElementById("mouth");
const qEl = document.getElementById("q"), aEl = document.getElementById("a");
const chips = { stt: document.getElementById("c-stt"), llm: document.getElementById("c-llm"),
                tts: document.getElementById("c-tts") };
let lastQ = "", lastA = "", seen = 0;

function paint(s) {
  const st = s.state || "idle";
  face.className = st === "thinking" ? "think" : st === "listening" ? "listen" :
                   st === "speaking" ? "talk" : "idle";
  const lvl = Math.max(0, Math.min(1, s.level || 0));
  if (st === "speaking") {
    mouth.style.height = (6 + lvl * 17) + "%";
    mouth.style.width = (24 + lvl * 3) + "%";
  } else {
    mouth.style.height = "";
    mouth.style.width = "";
  }
  const stage = s.stage || "";
  chips.stt.classList.toggle("on", stage === "stt" || st === "listening");
  chips.llm.classList.toggle("on", stage === "llm" || st === "thinking");
  chips.tts.classList.toggle("on", stage === "tts" || st === "speaking");
  if (s.wake_words && s.wake_words.length && !seen) {
    seen = 1;
    document.getElementById("foot").textContent =
      "قول «" + s.wake_words.join("» أو «") + "» — الصوت مايطلعش من الجهاز";
  }
  if (s.question && s.question !== lastQ) { lastQ = s.question; qEl.textContent = "«" + s.question + "»"; }
  if (s.reply && s.reply !== lastA) { lastA = s.reply; aEl.textContent = s.reply; }
}

async function tick() {
  try {
    const res = await fetch("/voice/state", { cache: "no-store" });
    paint(await res.json());
  } catch (e) { /* الجسر مقفول لحظيًا */ }
  setTimeout(tick, 120);
}
tick();
</script>
</body>
</html>
"""


class BridgeHandler(http.server.BaseHTTPRequestHandler):
    """جسر صغير لبورد ESP32: ياخد صوت ويرجّع صوت."""

    protocol_version = "HTTP/1.1"
    cfg = None
    history = None

    def log_message(self, fmt, *args):  # noqa: A003 - مفيش لوج لكل ريكوست
        return

    def _json(self, code, payload):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _send_wav(self, path):
        try:
            with open(path, "rb") as handle:
                data = handle.read()
        except OSError:
            self._json(500, {"ok": False, "error": "no audio"})
            return
        self.send_response(200)
        self.send_header("Content-Type", "audio/wav")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def _read_body(self, dest):
        """يقرا الجسم (chunked أو بطول معروف) ويكتبه في ملف."""
        encoding = (self.headers.get("Transfer-Encoding") or "").lower()
        total = 0
        limit = 24 * 1024 * 1024
        with open(dest, "wb") as handle:
            if "chunked" in encoding:
                while total < limit:
                    line = self.rfile.readline(64).strip()
                    if not line:
                        break
                    try:
                        size = int(line.split(b";")[0], 16)
                    except ValueError:
                        break
                    if size == 0:
                        self.rfile.readline(64)
                        break
                    remaining = size
                    while remaining > 0:
                        chunk = self.rfile.read(min(65536, remaining))
                        if not chunk:
                            break
                        handle.write(chunk)
                        total += len(chunk)
                        remaining -= len(chunk)
                    self.rfile.read(2)
            else:
                remaining = int(self.headers.get("Content-Length") or 0)
                while remaining > 0 and total < limit:
                    chunk = self.rfile.read(min(65536, remaining))
                    if not chunk:
                        break
                    handle.write(chunk)
                    total += len(chunk)
                    remaining -= len(chunk)
        return total

    def do_GET(self):  # noqa: N802 - اسم إلزامي في http.server
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path in ("/", "/index.html"):
            body = PAGE_HTML.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(body)
            return
        if parsed.path == "/voice/health":
            self._json(200, {"ok": True, "wake_words": self.cfg["wake_words"],
                             "model": self.cfg["llm_model"],
                             "sample_rate": RATE})
            return
        if parsed.path == "/voice/say":
            text = urllib.parse.parse_qs(parsed.query).get("text", [""])[0]
            path = tts_to_file(text, self.cfg)
            if not path:
                self._json(400, {"ok": False, "error": "empty text"})
                return
            self._send_wav(path)
            return
        if parsed.path == "/voice/state":
            with STATE_LOCK:
                payload = dict(STATE)
            payload["level"] = round(float(payload.get("level") or 0.0), 3)
            payload["wake_words"] = self.cfg.get("wake_words")
            payload["stt_model"] = os.path.basename(pick_whisper_model(self.cfg) or "")
            payload["llm_model"] = self.cfg.get("llm_model")
            self._json(200, payload)
            return
        if parsed.path in ("/voice/face", "/face"):
            body = FACE_HTML.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(body)
            return
        self._json(404, {"ok": False, "error": "unknown path"})

    def do_POST(self):  # noqa: N802
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path != "/voice/ask":
            self._json(404, {"ok": False, "error": "unknown path"})
            return
        query = urllib.parse.parse_qs(parsed.query)
        token = str(self.cfg.get("page_token") or "")
        if token and query.get("k", [""])[0] != token:
            self._json(403, {"ok": False, "error": "token"})
            return
        require_wake = query.get("wake", ["1"])[0] not in ("0", "false", "no")
        raw = os.path.join(VOICE, "board-upload.bin")
        wav_path = os.path.join(VOICE, "board-utterance.wav")
        size = self._read_body(raw)
        if size < 8000:
            self._json(400, {"ok": False, "error": "too short", "bytes": size})
            return
        try:
            with open(raw, "rb") as handle:
                head = handle.read(4)
            if head == b"RIFF":
                os.replace(raw, wav_path)
            else:
                rate = int(self.headers.get("X-Rate") or RATE)
                pcm_to_wav(raw, wav_path, rate=rate)
        except (OSError, ValueError) as error:
            self._json(500, {"ok": False, "error": str(error)})
            return
        log("البورد بعت %.0f كيلو بايت صوت" % (size / 1024.0))
        text = transcribe(wav_path, self.cfg)
        if not text:
            self._json(200, {"ok": False, "error": "no speech", "text": ""})
            return
        question = text
        if require_wake:
            question = find_wake(text, self.cfg)
            if question is None:
                self._json(200, {"ok": False, "error": "no wake word", "text": text})
                return
        reply = (ask_gemini(question, self.cfg, self.history)
                 or ask_llm(question, self.cfg, self.history))
        if not reply:
            self._json(200, {"ok": False, "error": "model silent", "text": text})
            return
        path = tts_to_file(reply, self.cfg)
        if not path:
            self._json(500, {"ok": False, "error": "tts failed", "text": text})
            return
        self.send_response(200)
        self.send_header("Content-Type", "audio/wav")
        self.send_header("X-Question", urllib.parse.quote(question[:200]))
        with open(path, "rb") as handle:
            data = handle.read()
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)
        if self.history is not None:
            self.history.append({"role": "user", "content": question})
            self.history.append({"role": "assistant", "content": reply})


def start_bridge(cfg, history):
    port = int(cfg.get("bridge_port") or 8099)
    BridgeHandler.cfg = cfg
    BridgeHandler.history = history
    try:
        server = http.server.ThreadingHTTPServer(("0.0.0.0", port), BridgeHandler)
    except OSError as error:
        log("الجسر مشتغلش على المنفذ %s: %s" % (port, error))
        return None
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    log("الجسر شغال على المنفذ %s (للESP32)" % port)
    https_port = int(cfg.get("page_port") or 0)
    cert, keyfile = cfg.get("cert_file"), cfg.get("key_file")
    if https_port and cert and keyfile and os.path.exists(cert) and os.path.exists(keyfile):
        try:
            secure = http.server.ThreadingHTTPServer(("0.0.0.0", https_port), BridgeHandler)
            context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            context.load_cert_chain(cert, keyfile)
            secure.socket = context.wrap_socket(secure.socket, server_side=True)
            threading.Thread(target=secure.serve_forever, daemon=True).start()
            log("صفحة الموبايل شغالة على https منفذ %s" % https_port)
        except (OSError, ssl.SSLError) as error:
            log("صفحة https مشتغلتش على %s: %s" % (https_port, error))
    return server


# ---------------------------------------------------------------- الحلقة
def listen_and_answer(cfg, history, allow_without_wake):
    set_state("listening", stage="mic")
    rec = Recorder(cfg)
    path = record_utterance(rec, cfg)
    if not path:
        return None, False
    asked_at = time.time()
    set_state("thinking", stage="stt")
    text = transcribe(path, cfg)
    if not text:
        return None, False
    if time.time() - asked_at > 4.5:
        beep(cfg, freq=660, ms=110)
    if allow_without_wake:
        question = text
    else:
        question = find_wake(text, cfg)
        if question is None:
            log("مش بينادي عليّا، سايبها")
            return None, False
        beep(cfg)
        if not question:
            speak("أيوه، قول.", cfg)
            return None, True
    reply, _metrics = respond(question, cfg, history)
    if not reply:
        speak("معلش، مخي مش راد دلوقتي.", cfg)
        return None, False
    return reply, True


def single_instance():
    try:
        with open(PID_PATH, "r", encoding="utf-8") as handle:
            old = int((handle.read() or "0").strip() or 0)
        if old and old != os.getpid():
            os.kill(old, 0)
            return False
    except (OSError, ValueError):
        pass
    try:
        with open(PID_PATH, "w", encoding="utf-8") as handle:
            handle.write(str(os.getpid()))
    except OSError:
        pass
    return True


def run_bench(cfg):
    """قياس كل مرحلة على الجهاز ده. بيطبع سطر BENCH_JSON للنسخ."""
    import shutil
    result = {
        "cpu_cores": os.cpu_count(),
        "mem_total_gb": round(_mem_gb()[0], 2),
        "mem_avail_gb": round(_mem_gb()[1], 2),
        "display": os.environ.get("DISPLAY") or "",
        "whisper_bin": os.path.exists(cfg.get("whisper_bin") or ""),
        "whisper_models": [os.path.basename(m) for m in
                           [cfg.get("whisper_model")] + list(cfg.get("whisper_fallbacks") or [])
                           if m and os.path.exists(m)],
        "tools": sorted(shutil.which(t) or "" for t in ("arecord", "aplay", "amixer", "xdg-open")),
    }
    sample_text = "النهاردة الجو حلو في القاهرة، والدرس بدأ الساعة تسعة."
    log("=== bench: صوت ===")
    tts_rows = []
    begin = time.time()
    path = tts_to_file(sample_text, cfg)
    tts_total = time.time() - begin
    if path:
        try:
            with wave.open(path, "rb") as handle:
                seconds = handle.getnframes() / float(handle.getframerate() or 1)
        except (OSError, wave.Error):
            seconds = 0.0
        tts_rows.append({"engine": cfg.get("tts_engine") or "piper",
                         "synth_ms": int(tts_total * 1000),
                         "audio_s": round(seconds, 2),
                         "rtf": round(tts_total / seconds, 2) if seconds else None})
    result["tts"] = tts_rows
    log("=== bench: تحويل الكلام لنص ===")
    stt_rows = []
    if path:
        for model in [cfg.get("whisper_model")] + list(cfg.get("whisper_fallbacks") or []):
            if not model or not os.path.exists(model):
                continue
            trial = dict(cfg)
            trial["whisper_model"] = model
            trial["whisper_fallbacks"] = []
            trial["online"] = False
            started = time.time()
            heard = transcribe(path, trial)
            took = time.time() - started
            stt_rows.append({"model": os.path.basename(model), "ms": int(took * 1000),
                             "audio_s": round(seconds, 2),
                             "rtf": round(took / seconds, 2) if seconds else None,
                             "text": heard[:120]})
    result["stt"] = stt_rows
    log("=== bench: الموديل ===")
    llm_rows = []
    for question in ("عندك كام رام؟", "احكي لي جملة قصيرة عن القاهرة", "الساعة كام؟"):
        started = time.time()
        first = 0.0
        pieces = []
        try:
            for piece in ask_llm_stream(question, cfg):
                if not first:
                    first = (time.time() - started) * 1000.0
                pieces.append(piece)
        except Exception as error:  # noqa: BLE001
            llm_rows.append({"q": question, "error": repr(error)})
            continue
        total = (time.time() - started) * 1000.0
        text = "".join(pieces)
        llm_rows.append({"q": question, "ttft_ms": int(first), "total_ms": int(total),
                         "chars": len(text), "chars_per_s": round(len(text) / (total / 1000.0), 1),
                         "reply": clean_for_speech(text)[:120]})
    result["llm"] = llm_rows
    log("=== bench: دور كامل (من آخر الكلام لأول صوت) ===")
    if path:
        started = time.time()
        set_state("thinking", stage="stt")
        text = transcribe(path, cfg)
        stt_ms = int((time.time() - started) * 1000.0)
        started = time.time()
        reply, metrics = respond(text, cfg, [], speak_it=False)
        result["end_to_end"] = {
            "heard": text,
            "reply": reply[:120],
            "stt_ms": stt_ms,
            "llm_ttft_ms": metrics.get("llm_ttft_ms"),
            "tts_first_ms": metrics.get("tts_first_ms"),
            "first_audio_ms": stt_ms + int(metrics.get("tts_first_ms") or 0),
            "total_ms": int((time.time() - started) * 1000.0) + stt_ms,
        }
    set_state("idle", stage="")
    print("BENCH_JSON " + json.dumps(result, ensure_ascii=False), flush=True)
    return result


def main(argv):
    cfg = load_config()
    mode = argv[1] if len(argv) > 1 else ""
    if mode == "--bench":
        run_bench(cfg)
        return 0
    if mode == "--face":
        port = int(cfg.get("bridge_port") or 8099)
        url = "http://127.0.0.1:%d/voice/face" % port
        try:
            subprocess.Popen(["xdg-open", url], stdout=subprocess.DEVNULL,
                             stderr=subprocess.DEVNULL)
        except OSError:
            log("افتح الرابط ده في المتصفح: %s" % url)
        return 0
    if mode == "--say":
        speak(" ".join(argv[2:]) or "أنا شغال.", cfg)
        return 0
    if mode == "--ask":
        question = " ".join(argv[2:]) or "قولي انت مين في جملة"
        reply = ask_llm(question, cfg)
        speak(reply or "معلش، مخي مش راد دلوقتي.", cfg)
        return 0
    if mode == "--listen":
        seconds = float(argv[2]) if len(argv) > 2 else 5.0
        rec = Recorder(cfg)
        path = record_utterance(rec, cfg, max_seconds=seconds)
        if path:
            transcribe(path, cfg)
        return 0
    if mode == "--bridge":
        log("=== جسر الصوت بس (من غير مايك اللابتوب) ===")
        history = []
        if not cfg.get("bridge_enabled", True):
            log("الجسر مقفول في الإعدادات")
            return 1
        start_bridge(cfg, history)
        while True:
            time.sleep(3600)
    if not single_instance():
        log("فيه نسخة شغالة بالفعل، هقفل")
        return 0
    log("=== المساعد الصوتي بدأ ===")
    log("تسجيل من %s / سماع على %s" % (cfg["rec_device"], cfg["play_device"]))
    apply_capture_gain(cfg)
    warm_model(cfg)
    history = []
    if cfg.get("bridge_enabled", True):
        start_bridge(cfg, history)
    if not cfg.get("local_mic_enabled", True):
        log("مايك اللابتوب مقفول — البورد بس اللي بيكلمني")
        while True:
            time.sleep(3600)
    follow_until = 0.0
    while True:
        try:
            allow = time.time() < follow_until
            if not allow:
                log("مستني كلمة التنبيه (%s)" % " / ".join(cfg["wake_words"]))
            reply, woke = listen_and_answer(cfg, history, allow)
            if reply or woke:
                follow_until = time.time() + cfg["followup_seconds"]
        except KeyboardInterrupt:
            log("قفلت بأمر من المستخدم")
            return 0
        except Exception as error:  # noqa: BLE001 - الحلقة ما تقعش
            log("خطأ غير متوقع: %r" % (error,))
            time.sleep(2)


if __name__ == "__main__":
    sys.exit(main(sys.argv))
