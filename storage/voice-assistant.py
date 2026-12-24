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
    "whisper_model": os.path.join(VOICE, "whisper", "ggml-tiny.bin"),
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
    "online": True,
    "tts_online": True,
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
def transcribe(path, cfg):
    if cfg.get("online", True) and cfg.get("gemini_key"):
        online = transcribe_online(path, cfg)
        if online:
            return online
    cmd = [cfg["whisper_bin"], "-m", cfg["whisper_model"], "-f", path,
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
    log("النص (%.1f ث): %s" % (time.time() - started, text or "<فاضي>"))
    return text


GEMINI_TTS_MODEL = "gemini-2.5-flash-preview-tts"
GEMINI_TTS_VOICE = "Kore"


def tts_online(text, cfg):
    """صوت من Gemini (أسرع من المحلي على الجهاز ده). بيرجّع المسار أو None."""
    key = str(cfg.get("gemini_key") or "").strip()
    if not key or not cfg.get("online", True) or not cfg.get("tts_online", True):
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
                       max_tokens=160, timeout=15)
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
    rec = Recorder(cfg)
    path = record_utterance(rec, cfg)
    if not path:
        return None, False
    asked_at = time.time()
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
    reply = ask_gemini(question, cfg, history) or ask_llm(question, cfg, history)
    if not reply:
        speak("معلش، مخي مش راد دلوقتي.", cfg)
        return None, False
    speak(reply, cfg)
    history.append({"role": "user", "content": question})
    history.append({"role": "assistant", "content": reply})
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


def main(argv):
    cfg = load_config()
    mode = argv[1] if len(argv) > 1 else ""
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
