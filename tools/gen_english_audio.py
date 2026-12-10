#!/usr/bin/env python3
"""يولّد ملفات صوت إنجليزية للجمل والكلمات اللي في قسم الإنجليزية.

ليه: صوت أندرويد (TTS) بيحتاج صوت إنجليزي متثبت على الجهاز. لو الجهاز مفيهوش
صوت إنجليزي، التطبيق ماينطقش حاجة. الملفات دي بتتولد وقت البناء وبتتحط جوه
الـ APK، فالتطبيق ينطق من غير ما يعتمد على صوت الجهاز.

الاستخدام (من جذر الريبو):
    python3 tools/gen_english_audio.py            # يكمّل اللي ناقص
    python3 tools/gen_english_audio.py --limit 100

النتيجة: app/src/main/assets/english/<sha1 أول 16 حرف>.ogg
التطبيق بيحسب نفس الهاش من النص عشان يلاقي الملف.
"""
import argparse
import hashlib
import os
import re
import subprocess
import sys
import time
import urllib.parse
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app/src/main/java/com/example")
# الملفات بتتحط في assets وبالتالي جوه الـ APK، لأنها المصدر الأول للصوت
OUT = os.path.join(ROOT, "app/src/main/assets/english")

# الملفات اللي فيها محتوى إنجليزي حقيقي بيتعرض للطالب
# الأولوية: محتوى الدرس الحقيقي (منهج A1 + أمثلة القواعد)، وبعدين الباقي
CORE_FILES = [
    "domain/english/EnglishA1Curriculum.kt",
    "ui/screens/english/EnglishGrammarScreen.kt",
]
REST_FILES = [
    "domain/english/EnglishDictionaryData.kt",
    "domain/english/EnglishPhrasesDatabase.kt",
    "ui/screens/english/EnglishModuleScreens.kt",
]

LATIN = re.compile(r"^[A-Za-z0-9 ,.'!?;:()\-/&%$\"]{3,}$")
# حاجات مش نص إنجليزي: رموز كود، مسارات، أسماء كلاسات، فواصل
SKIP = re.compile(r"(\$|\.kt$|\.png$|\.ttf$|^[A-Z_]+$|^[a-z]+[A-Z])")
# معرّفات الدروس (زي a1-u5-l4) مش كلام بيتنطق
LESSON_ID = re.compile(r"^[a-z]{1,3}[0-9]+(-[a-z0-9]+)+$")


def collect_texts(group="all"):
    if group == "core":
        files = CORE_FILES
    elif group == "rest":
        files = REST_FILES
    else:
        files = CORE_FILES + REST_FILES
    seen = {}
    for rel in files:
        path = os.path.join(SRC, rel)
        if not os.path.exists(path):
            continue
        with open(path, encoding="utf-8") as f:
            src = f.read()
        for raw in re.findall(r'"((?:[^"\\]|\\.)*)"', src):
            text = raw.strip()
            if not LATIN.match(text) or SKIP.search(text) or LESSON_ID.match(text):
                continue
            # لازم يكون فيه حرفين لاتين على الأقل وكلمة إنجليزية حقيقية
            if len(re.findall(r"[A-Za-z]", text)) < 3:
                continue
            seen[text] = True
    return sorted(seen)


PRON_SCREEN = "ui/screens/EnglishLearningDashboardScreen.kt"
PRON_LINE = re.compile(r"(MinimalPairData\(|SoundItemData\()")
WORD = re.compile(r'"([a-z]{2,15})"')


def collect_pronunciation_words():
    """كلمات شاشة النطق: أزواج الأصوات المتلخبطه والـ٤٤ صوت.

    الشاشة دي بتشغّل الكلمة لوحدها عند الضغط، فلو الملف مش موجود التطبيق بيروح
    لصوت الشبكة، والكلمة بتوصل متأخرة. عشان كده كل كلمة هنا ليها ملف جوه التطبيق.
    """
    path = os.path.join(SRC, PRON_SCREEN)
    words = []
    if not os.path.exists(path):
        return words
    for line in open(path, encoding="utf-8"):
        if PRON_LINE.search(line):
            words.extend(WORD.findall(line))
    return words


def asset_name(text):
    return hashlib.sha1(text.encode("utf-8")).hexdigest()[:16] + ".ogg"


def fetch(text, dest_ogg):
    url = (
        "https://translate.google.com/translate_tts?ie=UTF-8&q="
        + urllib.parse.quote(text)
        + "&tl=en&client=tw-ob"
    )
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    tmp_mp3 = dest_ogg + ".mp3"
    with urllib.request.urlopen(req, timeout=25) as r, open(tmp_mp3, "wb") as f:
        data = r.read()
        if len(data) < 2000:
            raise RuntimeError("رد قصير أوي من خدمة الصوت")
        f.write(data)
    subprocess.run(
        ["ffmpeg", "-loglevel", "error", "-y", "-i", tmp_mp3,
         "-c:a", "libopus", "-b:a", "24k", "-ac", "1", "-ar", "24000", dest_ogg],
        check=True,
    )
    os.remove(tmp_mp3)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--limit", type=int, default=0, help="أقصى عدد ملفات في التشغيل الواحد")
    ap.add_argument("--delay", type=float, default=0.25, help="انتظار بين الطلبات")
    ap.add_argument("--group", choices=["core", "rest", "pron", "all"], default="core")
    args = ap.parse_args()

    os.makedirs(OUT, exist_ok=True)
    texts = collect_texts(args.group)
    if args.group in ("pron", "all"):
        for word in collect_pronunciation_words():
            if word not in texts:
                texts.append(word)
    todo = [t for t in texts if not os.path.exists(os.path.join(OUT, asset_name(t)))]
    print(f"نصوص إنجليزية: {len(texts)} | ناقص: {len(todo)}", flush=True)

    done = 0
    failed = []
    for text in todo:
        if args.limit and done >= args.limit:
            break
        dest = os.path.join(OUT, asset_name(text))
        try:
            fetch(text, dest)
            done += 1
        except Exception as exc:  # noqa: BLE001
            failed.append((text, str(exc)))
        time.sleep(args.delay)

    print(f"اتولد: {done} | فشل: {len(failed)} | الباقي: {len(todo) - done - len(failed)}", flush=True)
    for text, err in failed[:10]:
        print("  فشل:", text[:50], "|", err, flush=True)
    return 0 if not failed else 1


if __name__ == "__main__":
    sys.exit(main())
