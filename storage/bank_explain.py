#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""بيولّد شرح لكل سؤال في bank.json باستخدام Gemini (flash-lite) — مجاني.

- resumable: بيحفظ كل نتيجة أول ما تيجي في content/bank_explanations.json
- --max-seconds: يقف بعد الوقت ده (عشان يشتغل على دفعات)
- --proofread: مرحلة تانية بتصلّح الإملاء في الشروح من غير ما تلمس الإجابة
"""
import argparse
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
BANK = os.path.join(HERE, "content", "bank.json")
STORE = os.path.join(HERE, "content", "bank_explanations.json")
KEY_FILE = os.environ.get("GEMINI_KEY_FILE") or os.path.join(
    os.path.expanduser("~"), ".config", "mutaalim", "gemini.key")
MODEL = os.environ.get("GEMINI_MODEL", "gemini-3.5-flash-lite")
API = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent"

SYSTEM = """أنت مدرس مصري خبير في مناهج الثانوية العامة.
بتكتب شرح قصير جدًا لسؤال اختيار من متعدد: سطر واحد أو سطرين بالكتير.
- ابدأ بـ«الصح: » وبعدها الإجابة الصحيحة زي ما هي في السؤال، وبعدها سبب مختصر جدًا.
- عربي فصيح بسيط، من غير حشو ولا مقدمات ولا إعادة للسؤال.
- ممنوع تغيّر الإجابة الصحيحة أو ترجّح اختيار تاني.
- لو السؤال ناقص معلومة، اشرح الفكرة العامة اللي بتخلّي الإجابة صح.
- راجع الإملاء والنحو قبل ما ترد. الهمزات والتاء المربوطة لازم تكون صح.
- رد بـJSON بس."""

PROOF_SYSTEM = """أنت مدقّق لغوي مصري.
هتاخد قايمة شروح عربية لأسئلة اختيار من متعدد. صلّح الأخطاء الإملائية والنحوية الواضحة بس
(همزات، تاء مربوطة، جمع، ترتيب كلمات مشوّه)، من غير ما تغيّر المعنى ولا الإجابة الصحيحة،
ومن غير ما تطوّل النص. لو النص سليم سيبه زي ما هو بالظبط.
رد بـJSON بس."""


def read_key():
    try:
        with open(KEY_FILE, encoding="utf-8") as handle:
            return handle.read().strip()
    except OSError:
        return ""


def call_gemini(key, system, prompt, timeout=90):
    body = {
        "contents": [{"role": "user", "parts": [{"text": prompt}]}],
        "systemInstruction": {"parts": [{"text": system}]},
        "generationConfig": {"responseMimeType": "application/json", "temperature": 0.2},
    }
    data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    request = urllib.request.Request(
        (API % MODEL) + "?key=" + key, data=data,
        headers={"Content-Type": "application/json"}, method="POST")
    with urllib.request.urlopen(request, timeout=timeout) as response:
        payload = json.loads(response.read().decode("utf-8"))
    text = ""
    for part in payload.get("candidates", [{}])[0].get("content", {}).get("parts", []):
        text += part.get("text", "")
    usage = payload.get("usageMetadata", {})
    return text, usage


def parse_json(text):
    text = (text or "").strip()
    if text.startswith("```"):
        text = re.sub(r"^```[a-zA-Z]*\n?", "", text)
        text = re.sub(r"\n?```$", "", text.strip())
    try:
        return json.loads(text)
    except json.JSONDecodeError:
        start, end = text.find("["), text.rfind("]")
        if 0 <= start < end:
            try:
                return json.loads(text[start:end + 1])
            except json.JSONDecodeError:
                return None
    return None


def load_store():
    if os.path.exists(STORE):
        with open(STORE, encoding="utf-8") as handle:
            return json.load(handle)
    return {}


def save_store(store):
    tmp = STORE + ".tmp"
    with open(tmp, "w", encoding="utf-8") as handle:
        json.dump(store, handle, ensure_ascii=False, indent=1)
    os.replace(tmp, STORE)


def question_block(items, start_index):
    lines = []
    for offset, item in enumerate(items):
        options = " | ".join(item["options"])
        lines.append("%d. السؤال: %s\n   الاختيارات: %s\n   الصح: %s"
                     % (start_index + offset, item["question"], options,
                        item["options"][item["correct"]]))
    return "\n".join(lines)


def generate(key, questions, store, deadline, batch=8):
    todo = [item for item in questions if item["id"] not in store]
    done_now, tokens = 0, 0
    while todo and time.time() < deadline:
        chunk = todo[:batch]
        prompt = ("اكتب شرح لكل سؤال من دول. رد بـJSON array، كل عنصر فيه "
                  "`id` (نفسه) و`explanation` (نص الشرح بس).\n\n"
                  + "\n".join('id: %s\nالسؤال: %s\nالاختيارات: %s\nالصح: %s\n'
                              % (item["id"], item["question"],
                                 " | ".join(item["options"]),
                                 item["options"][item["correct"]])
                              for item in chunk))
        try:
            text, usage = call_gemini(key, SYSTEM, prompt)
        except urllib.error.HTTPError as error:
            wait = 5
            if error.code == 429:
                wait = 30
            print("HTTP %s — هستنى %d ثانية" % (error.code, wait), flush=True)
            time.sleep(wait)
            continue
        except Exception as error:  # noqa: BLE001
            print("فشل نداء: %s" % error, flush=True)
            time.sleep(5)
            continue
        tokens += usage.get("totalTokenCount") or 0
        parsed = parse_json(text)
        if not isinstance(parsed, list):
            print("رد مش JSON — هعيد المحاولة", flush=True)
            time.sleep(3)
            continue
        got = 0
        for entry in parsed:
            if not isinstance(entry, dict):
                continue
            qid = str(entry.get("id") or "").strip()
            explanation = (entry.get("explanation") or "").strip()
            if qid in {item["id"] for item in chunk} and len(explanation) >= 15:
                store[qid] = explanation
                got += 1
        save_store(store)
        done_now += got
        print("دفعة: %d/%d — الإجمالي %d/%d — توكنز %d"
              % (got, len(chunk), len(store), len(questions), tokens), flush=True)
        todo = [item for item in questions if item["id"] not in store]
        if not got:
            time.sleep(3)
        time.sleep(4)
    return done_now


def proofread(key, questions, store, deadline, batch=12):
    fixed = 0
    pending = [item for item in questions if item["id"] in store]
    index = int(os.environ.get("PROOF_FROM", "0") or 0)
    while index < len(pending) and time.time() < deadline:
        chunk = pending[index:index + batch]
        payload = [{"id": item["id"], "text": store[item["id"]]} for item in chunk]
        prompt = ("صلّح الإملاء في الشروح دي لو فيه أخطاء واضحة، ورجّع نفس الـJSON "
                  "بنفس الـid و`text` بعد التصحيح:\n"
                  + json.dumps(payload, ensure_ascii=False))
        try:
            text, _usage = call_gemini(key, PROOF_SYSTEM, prompt)
        except Exception as error:  # noqa: BLE001
            print("تدقيق فشل: %s" % error, flush=True)
            time.sleep(5)
            continue
        parsed = parse_json(text)
        if isinstance(parsed, list):
            for entry in parsed:
                qid = str((entry or {}).get("id") or "").strip()
                text_value = ((entry or {}).get("text") or "").strip()
                if qid in store and len(text_value) >= 15 and text_value != store[qid]:
                    store[qid] = text_value
                    fixed += 1
            save_store(store)
        index += batch
        print("تدقيق: %d/%d — اتغيّر %d" % (index, len(pending), fixed), flush=True)
        time.sleep(4)
    return fixed, index


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--max-seconds", type=int, default=100)
    parser.add_argument("--proofread", action="store_true")
    parser.add_argument("--only-missing", action="store_true")
    args = parser.parse_args()

    key = read_key()
    if not key:
        print("مفيش مفتاح في %s" % KEY_FILE)
        return 2
    with open(BANK, encoding="utf-8") as handle:
        bank = json.load(handle)
    questions = bank["questions"]
    store = load_store()
    deadline = time.time() + args.max_seconds

    if args.proofread:
        fixed, done = proofread(key, questions, store, deadline)
        print("خلص التدقيق: %d من %d، اتغيّر %d" % (done, len(store), fixed))
        return 0

    generate(key, questions, store, deadline)
    missing = [item["id"] for item in questions if item["id"] not in store]
    print("باقي: %d من %d" % (len(missing), len(questions)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
