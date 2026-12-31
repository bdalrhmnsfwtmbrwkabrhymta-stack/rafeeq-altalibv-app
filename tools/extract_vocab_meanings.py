#!/usr/bin/env python3
"""يستخرج معاني مفردات المنهج من نص الكتاب نفسه — بلا تخمين.

المشكلة: ملفات `assets/curriculum/units/*.json` فيها مصطلحات بـ`meaning` فاضي
(٤٣٢ مصطلح). المستخدم مش بيشوف مصطلح بلا معنى (الفِلتر في
`OfflineScopeQuestions.kt:21` بيشيله)، بس المصدر الأوفلاين بيبقى أضعف من حجمه.

القاعدة: **المعنى لازم يكون جملة موجودة في نص الوحدة نفسها وفيها المصطلح**.
مفيش صياغة جديدة، مفيش معنى من برّه. المصطلح اللي مالقاش تعريف في نصه
بيتكتب في `skipped` — وبيتشال من الشحن، مش بيتخمّن.

بيشتغل على نسخة (`--out`) ومش بيلمس `assets` إلا لو قلت `--in-place`.

الاستخدام:
    python tools/extract_vocab_meanings.py                 # تقرير بس
    python tools/extract_vocab_meanings.py --out /tmp/vm  # يكتب ملفات المعاني
    python tools/extract_vocab_meanings.py --in-place      # يعدّل assets (بعد المراجعة)
"""
import argparse
import json
import pathlib
import re
import sys

# علامات التعريف اللي بتخلي الجملة "تعريف" مش مجرد ذكر
DEFINITION_MARKERS = (
    "هو ", "هي ", "بأنه", "بأنها", "يعرف", "تعرف", "يُعرف", "تُعرف",
    "يسمى", "تسمى", "يُسمى", "تُسمى", ":", "ـهو", "عبارة عن",
)

TASHKEEL = re.compile(r"[\u064B-\u0652\u0670\u0640]")
NORMALIZE = str.maketrans({"أ": "ا", "إ": "ا", "آ": "ا", "ى": "ي", "ة": "ه", "ؤ": "و", "ئ": "ي"})


def norm(text: str) -> str:
    return TASHKEEL.sub("", text or "").translate(NORMALIZE)


def sentences_of(unit: dict):
    """كل جمل الوحدة مع مرجعها: sentences + facts + textExcerpt."""
    out = []
    for s in unit.get("sentences") or []:
        if isinstance(s, str):
            out.append((s, None))
        elif isinstance(s, dict):
            out.append((s.get("text", ""), s.get("ref")))
    for f in unit.get("facts") or []:
        if isinstance(f, dict):
            out.append((f.get("text", ""), f.get("ref")))
        elif isinstance(f, str):
            out.append((f, None))
    excerpt = unit.get("textExcerpt") or ""
    if excerpt:
        for piece in re.split(r"(?<=[.!؟])\s+", excerpt):
            out.append((piece.strip(), None))
    return [(t.strip(), r) for t, r in out if t and t.strip()]


def find_definition(term: str, sentences):
    """أقصر جملة فيها المصطلح + علامة تعريف، بشرط إن المصطلح في أولها."""
    nterm = norm(term)
    if len(nterm) < 3:
        return None
    best = None
    for text, ref in sentences:
        ntext = norm(text)
        if nterm not in ntext:
            continue
        if not any(m in text or m in ntext for m in DEFINITION_MARKERS):
            continue
        # المصطلح لازم يكون في أول ٦٠٪ من الجملة (التعريف بيبدأ بالمصطلح)
        if ntext.index(nterm) > len(ntext) * 0.6:
            continue
        if not (30 <= len(text) <= 240):
            continue
        if best is None or len(text) < len(best[0]):
            best = (text, ref)
    return best


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--units", default="app/src/main/assets/curriculum/units")
    ap.add_argument("--out", default="")
    ap.add_argument("--in-place", action="store_true")
    args = ap.parse_args()

    units_dir = pathlib.Path(args.units)
    if not units_dir.is_dir():
        print("مش لاقي مجلد الوحدات: %s" % units_dir)
        return 2
    out_dir = pathlib.Path(args.out) if args.out else None
    if out_dir:
        out_dir.mkdir(parents=True, exist_ok=True)

    per_subject = {}
    total_terms = total_filled = 0
    for path in sorted(units_dir.glob("*.json")):
        unit = json.loads(path.read_text(encoding="utf-8"))
        subject = unit.get("subjectId") or path.stem
        sentences = sentences_of(unit)
        vocab = unit.get("vocabulary") or []
        filled, skipped = [], []
        for item in vocab:
            if not isinstance(item, dict):
                continue
            total_terms += 1
            term = (item.get("term") or "").strip()
            if not term:
                continue
            if (item.get("meaning") or "").strip():
                filled.append(item)
                continue
            hit = find_definition(term, sentences)
            if hit:
                item = dict(item)
                item["meaning"] = hit[0]
                item["meaningSource"] = "book-text"
                if hit[1]:
                    item["meaningRef"] = hit[1]
                filled.append(item)
                total_filled += 1
            else:
                skipped.append(term)
        stat = per_subject.setdefault(subject, {"filled": 0, "skipped": 0, "units": 0})
        stat["filled"] += len(filled)
        stat["skipped"] += len(skipped)
        stat["units"] += 1
        if out_dir:
            payload = {
                "unitId": unit.get("unitId"),
                "subjectId": subject,
                "vocabulary": filled,
                "skipped": skipped,
            }
            (out_dir / path.name).write_text(
                json.dumps(payload, ensure_ascii=False, indent=1), encoding="utf-8"
            )
        if args.in_place:
            unit["vocabulary"] = filled
            path.write_text(json.dumps(unit, ensure_ascii=False, indent=1), encoding="utf-8")

    print(f"{'subject':14} {'units':>5} {'بمعنى':>7} {'بلا معنى':>9}")
    for subject, s in sorted(per_subject.items()):
        print(f"{subject:14} {s['units']:5} {s['filled']:7} {s['skipped']:9}")
    print(f"\nإجمالي المصطلحات: {total_terms} · اتلقى لها تعريف في نص الكتاب: {total_filled}")
    if not out_dir and not args.in_place:
        print("(تقرير بس — مفيش ملفات اتكتبت. استخدم --out أو --in-place)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
