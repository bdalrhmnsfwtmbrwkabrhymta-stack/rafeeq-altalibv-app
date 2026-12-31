#!/usr/bin/env python3
"""فحص أسماء حقول UserSettings قبل أي باتش.

السبب: باتش ٠٢٢ استخدم `local.gradeYear` والحقل الحقيقي `studentGradeYear`،
فوقع بناء كامل. الفحص ده بيمسك نفس نوع الغلطة من غير كومبايل.

بيتحقق من:
  - كل `userSettings.<name>` (مع استثناء أعضاء الـState/Flow المعروفة)
  - كل `local.<name>` جوه MainViewModel.kt (لأن `local = userSettings.value` هناك)

الاستخدام: python3 tools/check_settings_fields.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PREFS = ROOT / "app/src/main/java/com/example/data/preferences/UserPreferencesRepository.kt"
SRC = ROOT / "app/src/main/java"

# أعضاء مش من UserSettings: State/Flow/Delegate
NOT_A_FIELD = {
    "value", "collectAsState", "collectAsStateWithLifecycle", "collect",
    "replayCache", "first", "map", "update", "compareAndSet", "component1",
}


def settings_fields() -> set:
    """كل أسماء الحقول: باراميترات الـconstructor + الخصائص المحسوبة (val x get() = …)."""
    text = PREFS.read_text(encoding="utf-8")
    m = re.search(r"data class UserSettings\(", text)
    if not m:
        sys.exit("مش لاقي data class UserSettings")
    i = m.end() - 1
    depth = 0
    for j in range(i, len(text)):
        if text[j] == "(":
            depth += 1
        elif text[j] == ")":
            depth -= 1
            if depth == 0:
                params_end = j
                break
    params = text[m.end():params_end]
    names = set(re.findall(r"val\s+(\w+)\s*:", params))
    # جسم الكلاس (الخصائص المحسوبة)
    body_start = text.find("{", params_end)
    if body_start != -1:
        depth = 0
        for j in range(body_start, len(text)):
            if text[j] == "{":
                depth += 1
            elif text[j] == "}":
                depth -= 1
                if depth == 0:
                    body = text[body_start:j]
                    names |= set(re.findall(r"val\s+(\w+)", body))
                    break
    return names


def main() -> int:
    fields = settings_fields()
    problems = []
    for path in sorted(SRC.rglob("*.kt")):
        text = path.read_text(encoding="utf-8", errors="replace")
        for m in re.finditer(r"\buserSettings\.(\w+)", text):
            name = m.group(1)
            if name in NOT_A_FIELD or name in fields:
                continue
            line = text[: m.start()].count("\n") + 1
            problems.append((path, line, "userSettings." + name))
        if path.name == "MainViewModel.kt":
            for m in re.finditer(r"\blocal\.(\w+)", text):
                name = m.group(1)
                if name in fields:
                    continue
                line = text[: m.start()].count("\n") + 1
                problems.append((path, line, "local." + name))

    if not problems:
        print("OK: كل حقول UserSettings المستخدمة موجودة (%d حقل)" % len(fields))
        return 0
    for path, line, ref in problems:
        print("%s:%d  %s" % (path.relative_to(ROOT), line, ref))
    print("إجمالي: %d" % len(problems))
    return 1


if __name__ == "__main__":
    sys.exit(main())
