#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""بيحوّل بنك أسئلة التطبيق (Kotlin) لـJSON عشان البوت يستخدمه.

المصدر: app/src/main/java/com/app/games/HighSchoolCurriculumBank.kt
        app/src/main/java/com/app/games/Verified*202*.kt
الاستخدام:  python3 bank_to_json.py <مسار الريبو> [ملف الخروج]
"""
import json
import os
import re
import sys

FIELDS = ["id", "prompt", "options", "correctIndex", "explanation",
          "isBossQuestion", "sourceLabel", "grade"]

# الملفات اللي فيها أسئلة، والمادة/الصف بتاع كل ملف
VERIFIED_FILES = {
    "VerifiedPhys2025.kt": ("PHYSICS", "GRADE_3"),
    "VerifiedChem2025.kt": ("CHEMISTRY", "GRADE_3"),
    "VerifiedBio2025.kt": ("BIOLOGY", "GRADE_3"),
    "VerifiedGeo2024.kt": ("GEOLOGY", "GRADE_3"),
}

SUBJECT_LISTS = {
    "physicsQuestions": "PHYSICS",
    "chemistryQuestions": "CHEMISTRY",
    "biologyQuestions": "BIOLOGY",
    "mathQuestions": "MATH",
    "arabicQuestions": "ARABIC",
    "englishQuestions": "ENGLISH",
    "frenchQuestions": "FRENCH",
    "historyQuestions": "HISTORY",
    "geographyQuestions": "GEOGRAPHY",
    "philosophyQuestions": "PHILOSOPHY",
    "psychologyQuestions": "PSYCHOLOGY",
    "scienceQuestions": "SCIENCE",
}


def skip_string(text, index):
    """بيرجّع آخر index لسلسلة نصية Kotlin بدأت عند index."""
    if text.startswith('"""', index):
        end = text.find('"""', index + 3)
        return len(text) - 1 if end < 0 else end + 2
    index += 1
    while index < len(text):
        char = text[index]
        if char == "\\":
            index += 2
            continue
        if char == '"':
            return index
        index += 1
    return index


def split_top_level(text, separators=","):
    """تقسيم على مستوى الأقواس برّه النصوص."""
    parts, depth, start, index = [], 0, 0, 0
    while index < len(text):
        char = text[index]
        if char == '"':
            index = skip_string(text, index) + 1
            continue
        if char in "([{":
            depth += 1
        elif char in ")]}":
            depth -= 1
        elif char in separators and depth == 0:
            parts.append(text[start:index])
            start = index + 1
        index += 1
    parts.append(text[start:])
    return [part.strip() for part in parts if part.strip()]


def unquote(value):
    value = value.strip()
    if value.startswith('"""') and value.endswith('"""') and len(value) >= 6:
        return value[3:-3]
    if value.startswith('"') and value.endswith('"'):
        body = value[1:-1]
        return (body.replace('\\n', '\n').replace('\\t', '\t')
                .replace('\\"', '"').replace("\\'", "'").replace('\\\\', '\\'))
    return value


def parse_options(value):
    value = value.strip()
    inner = value
    for opener in ("listOf(", "mutableListOf(", "arrayListOf("):
        if value.startswith(opener):
            inner = value[len(opener):-1]
            break
    return [unquote(part) for part in split_top_level(inner)]


def parse_call(body):
    """بيرجّع dict للحقول اللي في استدعاء GameQuestion(...)."""
    values = {}
    positional = [field for field in FIELDS]
    used = set()
    for part in split_top_level(body):
        head = split_top_level(part, "=")
        if len(head) >= 2 and re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*", head[0]):
            key, raw = head[0], "=".join(head[1:])
        else:
            key, raw = None, part
        if key is None:
            for candidate in positional:
                if candidate not in used:
                    key = candidate
                    break
            if key is None:
                continue
        used.add(key)
        raw = raw.strip()
        if key == "options":
            values[key] = parse_options(raw)
        elif key == "correctIndex":
            try:
                values[key] = int(raw)
            except ValueError:
                values[key] = 0
        elif key == "isBossQuestion":
            values[key] = raw.lower() == "true"
        elif key == "grade":
            values[key] = raw.split(".")[-1].strip()
        else:
            values[key] = unquote(raw)
    return values


def find_calls(text):
    """كل استدعاءات GameQuestion(...) مع موقعها."""
    calls = []
    index = 0
    while True:
        index = text.find("GameQuestion(", index)
        if index < 0:
            return calls
        start = index + len("GameQuestion(")
        depth, cursor = 1, start
        while cursor < len(text) and depth > 0:
            char = text[cursor]
            if char == '"':
                cursor = skip_string(text, cursor) + 1
                continue
            if char == "(":
                depth += 1
            elif char == ")":
                depth -= 1
            cursor += 1
        calls.append((index, text[start:cursor - 1]))
        index = cursor


def subject_for(text, position, default_subject):
    if default_subject:
        return default_subject
    best, best_pos = None, -1
    for name, subject in SUBJECT_LISTS.items():
        found = text.find("val %s " % name)
        if found < 0:
            found = text.find("val %s=" % name)
        if 0 <= found < position and found > best_pos:
            best, best_pos = subject, found
    return best or "UNKNOWN"


def main():
    if len(sys.argv) < 2:
        print("الاستخدام: python3 bank_to_json.py <مسار الريبو> [ملف الخروج]")
        return 2
    repo = sys.argv[1]
    out_path = sys.argv[2] if len(sys.argv) > 2 else os.path.join(
        os.path.dirname(os.path.abspath(__file__)), "content", "bank.json")
    games = os.path.join(repo, "app/src/main/java/com/app/games")
    if not os.path.isdir(games):
        print("مش لاقي مجلد اللعبة: %s" % games)
        return 1

    questions = []
    seen = set()

    bank = os.path.join(games, "HighSchoolCurriculumBank.kt")
    with open(bank, encoding="utf-8") as handle:
        text = handle.read()
    for position, body in find_calls(text):
        data = parse_call(body)
        subject = subject_for(text, position, None)
        questions.append((subject, "GRADE_3", data))

    for name, (subject, grade) in VERIFIED_FILES.items():
        path = os.path.join(games, name)
        if not os.path.exists(path):
            print("تنبيه: %s مش موجود" % name)
            continue
        with open(path, encoding="utf-8") as handle:
            text = handle.read()
        for _position, body in find_calls(text):
            data = parse_call(body)
            questions.append((subject, data.get("grade") or grade, data))

    output = []
    for subject, grade, data in questions:
        prompt = (data.get("prompt") or "").strip()
        options = [option.strip() for option in (data.get("options") or []) if option.strip()]
        if not prompt or len(options) < 2:
            continue
        correct = data.get("correctIndex") or 0
        if not 0 <= correct < len(options):
            correct = 0
        key = (subject, prompt)
        if key in seen:
            continue
        seen.add(key)
        output.append({
            "id": data.get("id") or "",
            "subject": subject,
            "grade": grade,
            "question": prompt,
            "options": options,
            "correct": correct,
            "explanation": (data.get("explanation") or "").strip(),
        })

    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "w", encoding="utf-8") as handle:
        json.dump({"count": len(output), "questions": output}, handle,
                  ensure_ascii=False, indent=1)

    by_subject = {}
    for item in output:
        by_subject[item["subject"]] = by_subject.get(item["subject"], 0) + 1
    print("الأسئلة: %d → %s" % (len(output), out_path))
    for subject, count in sorted(by_subject.items(), key=lambda pair: -pair[1]):
        print("  %-12s %d" % (subject, count))
    with_explanation = sum(1 for item in output if item["explanation"])
    print("فيهم شرح: %d / %d" % (with_explanation, len(output)))
    three = sum(1 for item in output if len(item["options"]) == 3)
    four = sum(1 for item in output if len(item["options"]) == 4)
    print("٣ اختيارات: %d — ٤ اختيارات: %d — غير كده: %d"
          % (three, four, len(output) - three - four))
    return 0


if __name__ == "__main__":
    sys.exit(main())
