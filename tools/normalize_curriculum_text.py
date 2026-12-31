#!/usr/bin/env python3
"""تطبيع نص المنهج: إصلاح لام-ألف المكسور اللي جاي من PDF الوزارة.

المشكلة اللي بيحلها: طبقة النص في كتب الوزارة بتطلع الحروف مقلوبة في لام-ألف،
فالكلمة بتتحفظ «األول» بدل «الأول». الكلمات دي بتتشحن في `assets/curriculum`
وبتتعرض للمستخدم حرفيًا (اختيارات وتفسيرات أسئلة «فهم النص»)، فالتشويه مش داخلي.

القواعد (حتمية، مفيش تخمين):
    األ → األ   (يعني «األول» → «الأول»)
    اإل → اإل
    اآل → اآل
    اال → اال

قاعدة «أواال» مقصود إنها **مش** مطبّقة: بتصلّح حالة وبتكسر حالات.

الاستخدام:
    python tools/normalize_curriculum_text.py                 # تقرير قبل/بعد بس
    python tools/normalize_curriculum_text.py --in-place      # يصلّح الملفات
    python tools/normalize_curriculum_text.py --gate 0.5      # بوابة: وحدات فوق النسبة دي
"""
import argparse
import json
import pathlib
import re
import sys

RULES = (
    ("األ", "الأ"),
    ("اإل", "الإ"),
    ("اآل", "الآ"),
    ("اال", "الا"),
)

AR_WORD = re.compile(r"[\u0600-\u06FF]{2,}")
BROKEN_TOKENS = ("اأ", "اإ", "اآ", "اال")

# الحقول النصية اللي بتتشحن وبتتعرض
LIST_TEXT_KEYS = ("sentences", "facts", "rules")
PLAIN_TEXT_KEYS = ("title", "textExcerpt")


def normalize(text: str) -> str:
    for src, dst in RULES:
        text = text.replace(src, dst)
    return text


def broken_ratio(text: str):
    words = AR_WORD.findall(text or "")
    if not words:
        return 0.0, 0
    broken = sum(text.count(tok) for tok in BROKEN_TOKENS)
    return broken / len(words) * 100.0, len(words)


def unit_texts(unit: dict):
    """كل النصوص اللي في الوحدة (عشان القياس والتطبيع يغطوا نفس الحاجة)."""
    out = []
    for key in PLAIN_TEXT_KEYS:
        v = unit.get(key)
        if isinstance(v, str) and v:
            out.append(v)
    for key in LIST_TEXT_KEYS:
        for item in unit.get(key) or []:
            if isinstance(item, str):
                out.append(item)
            elif isinstance(item, dict) and isinstance(item.get("text"), str):
                out.append(item["text"])
    for item in unit.get("vocabulary") or []:
        if isinstance(item, dict):
            for key in ("term", "meaning"):
                if isinstance(item.get(key), str):
                    out.append(item[key])
    for item in unit.get("objectives") or []:
        if isinstance(item, str):
            out.append(item)
    return out


def apply_to_unit(unit: dict) -> dict:
    for key in PLAIN_TEXT_KEYS:
        if isinstance(unit.get(key), str):
            unit[key] = normalize(unit[key])
    for key in LIST_TEXT_KEYS:
        items = unit.get(key)
        if not isinstance(items, list):
            continue
        new_items = []
        for item in items:
            if isinstance(item, str):
                new_items.append(normalize(item))
            elif isinstance(item, dict):
                item = dict(item)
                for k in ("text", "evidence"):
                    if isinstance(item.get(k), str):
                        item[k] = normalize(item[k])
                new_items.append(item)
            else:
                new_items.append(item)
        unit[key] = new_items
    if isinstance(unit.get("vocabulary"), list):
        vocab = []
        for item in unit["vocabulary"]:
            if isinstance(item, dict):
                item = dict(item)
                for k in ("term", "meaning", "evidence"):
                    if isinstance(item.get(k), str):
                        item[k] = normalize(item[k])
            vocab.append(item)
        unit["vocabulary"] = vocab
    if isinstance(unit.get("objectives"), list):
        unit["objectives"] = [normalize(x) if isinstance(x, str) else x for x in unit["objectives"]]
    return unit


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--units", default="app/src/main/assets/curriculum/units")
    ap.add_argument("--in-place", action="store_true")
    ap.add_argument("--gate", type=float, default=0.5,
                    help="أقصى نسبة تشويه مسموحة بعد التطبيع (%)")
    args = ap.parse_args()

    units_dir = pathlib.Path(args.units)
    if not units_dir.is_dir():
        print("مش لاقي مجلد الوحدات: %s" % units_dir)
        return 2

    before_total = after_total = words_total = 0
    samples = []
    gated = []
    for path in sorted(units_dir.glob("*.json")):
        unit = json.loads(path.read_text(encoding="utf-8"))
        before_text = "\n".join(unit_texts(unit))
        b_ratio, words = broken_ratio(before_text)
        normalized = apply_to_unit(json.loads(json.dumps(unit)))
        after_text = "\n".join(unit_texts(normalized))
        a_ratio, _ = broken_ratio(after_text)

        before_total += sum(before_text.count(tok) for tok in BROKEN_TOKENS)
        after_total += sum(after_text.count(tok) for tok in BROKEN_TOKENS)
        words_total += words

        # عيّنة قبل/بعد
        for w in AR_WORD.findall(before_text):
            fw = normalize(w)
            if fw != w and len(samples) < 12 and (w, fw) not in samples:
                samples.append((w, fw))

        if a_ratio > args.gate:
            gated.append((path.name, round(a_ratio, 2)))

        if args.in_place:
            path.write_text(json.dumps(normalized, ensure_ascii=False, indent=1), encoding="utf-8")

    print("قبل: %d كلمة مشوّهة من %d كلمة عربية (%.2f%%)"
          % (before_total, words_total, before_total / max(1, words_total) * 100))
    print("بعد: %d كلمة مشوّهة (%.2f%%)"
          % (after_total, after_total / max(1, words_total) * 100))
    print("\nعيّنة قبل → بعد:")
    for a, b in samples:
        print("   %s → %s" % (a, b))
    if gated:
        print("\nبوابة %.1f%%: وحدات لسه مشوّهة (متتشحنش):" % args.gate)
        for name, ratio in gated:
            print("   %s  %.2f%%" % (name, ratio))
    else:
        print("\nبوابة %.1f%%: كل الوحدات عدّت." % args.gate)
    if not args.in_place:
        print("\n(تقرير بس — استخدم --in-place عشان يكتب)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
