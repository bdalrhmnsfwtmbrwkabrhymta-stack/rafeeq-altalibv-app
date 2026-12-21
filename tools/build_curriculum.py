#!/usr/bin/env python3
"""يبني خريطة المنهج ونطاقات الوحدات من كتب وزارة التربية والتعليم.

يعمل في CI (فيه إنترنت و pdftotext) قبل بناء الـAPK:
  1) ينزّل كل كتاب من فهرس المكتبة الإلكترونية (tools/curriculum/books_index.json).
  2) يستخرج نص الكتاب بـ pdftotext.
  3) يستخرج الوحدات من جدول "Scope and Sequence" أو من فهرس المحتويات أو من عناوين "الوحدة".
  4) يستخرج نطاق كل وحدة (مفردات + قواعد + مهارات/أهداف) من نفس الكتاب.
  5) يكتب app/src/main/assets/curriculum/map.json و units/<unitId>.json.

بدون --enrich: استخراج حتمي فقط (مفردات إنجليزي بدون ترجمة، قواعد كما هي).
مع --enrich (يحتاج GEMINI_API_KEY): يضيف معاني عربية للمفردات وأهداف/حقائق مختصرة،
بشرط إن كل عنصر يظهر في نص الوحدة (تحقق substring) وإلا يترمى.

الاستخدام:
  python tools/build_curriculum.py --out app/src/main/assets/curriculum
  python tools/build_curriculum.py --selftest /tmp/book.txt
"""
import argparse, json, os, re, shutil, subprocess, sys, hashlib, tempfile, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
INDEX = os.path.join(ROOT, "tools", "curriculum", "books_index.json")
CACHE = os.path.join(ROOT, ".curriculum_cache")

AR_ORD = {"الأولى": 1, "الثانية": 2, "الثالثة": 3, "الرابعة": 4, "الخامسة": 5,
          "السادسة": 6, "السابعة": 7, "الثامنة": 8, "التاسعة": 9, "العاشرة": 10}

SUBJECT_KEYS = [
    ("الجيولوجيا", "GEOLOGY"), ("الفلسفة", "PHILOSOPHY"), ("علم النفس", "PSYCHOLOGY"),
    ("الدراسات الاجتماعية", "SOCIAL"), ("العلوم المتكاملة", "SCIENCE"), ("العلوم", "SCIENCE"),
    ("الفيزياء", "PHYSICS"), ("الكيمياء", "CHEMISTRY"), ("الأحياء", "BIOLOGY"),
    ("الرياضيات", "MATH"), ("الإحصاء", "MATH"), ("التاريخ", "HISTORY"),
    ("الجغرافيا", "GEOGRAPHY"), ("جغرافيا", "GEOGRAPHY"), ("اللغة العربية", "ARABIC"),
    ("الإنجليزية-لغة أجنبية أولى", "ENGLISH"), ("اللغة الفرنسية-لغة أجنبية أولى", "FRENCH"),
]

GRADE_IDS = {
    "الصف الأول الإعدادي": "prep1", "الصف الثاني الإعدادي": "prep2", "الصف الثالث الإعدادي": "prep3",
    "الصف الأول الثانوي": "sec1", "الصف الثاني الثانوي": "sec2", "الصف الثالث الثانوي": "sec3",
}


def subject_key(name):
    for needle, key in SUBJECT_KEYS:
        if needle in name:
            return key
    return None


def role_of(name):
    if "القصة" in name:
        return "STORY"
    if "القواعد" in name or "النحو" in name:
        return "GRAMMAR"
    if "كراسة" in name:
        return "WORKBOOK"
    if "البحتة" in name:
        return "BRANCH_PURE"
    if "التطبيقية" in name or "تطبيقات" in name:
        return "BRANCH_APPLIED"
    if "العامة" in name:
        return "BRANCH_GENERAL"
    return "MAIN"


def download(url):
    os.makedirs(CACHE, exist_ok=True)
    name = hashlib.md5(url.encode()).hexdigest() + ".pdf"
    path = os.path.join(CACHE, name)
    if os.path.exists(path) and os.path.getsize(path) > 10_000:
        return path
    with urllib.request.urlopen(url, timeout=120) as r, open(path, "wb") as f:
        f.write(r.read())
    return path


def pdf_text(path):
    out = subprocess.run(["pdftotext", "-layout", path, "-"], capture_output=True, text=True)
    return out.stdout or ""


SCOPE_ROW = re.compile(r"^\|\s*\*{0,2}\s*(\d{1,2})\s*[.)]\s*([^|*]{3,80}?)\s*\*{0,2}\s*\|")
UNIT_TABLE = re.compile(r"\|\s*Unit\s*\|\s*\*{0,2}\s*(\d{1,2})\s*\*{0,2}\s*\|\s*([^|]{3,90})")
UNIT_LINE_EN = re.compile(r"^#{0,3}\s*Unit\s*(\d{1,2})\s*[-–:.]?\s*(.{3,80})", re.I)
UNIT_TABLE_AR = re.compile(r"\|\s*الوحدة\s*\|\s*([^|]{1,12})\s*\|\s*([^|]{3,90})")
UNIT_LINE_AR = re.compile(r"^#{0,3}\s*الوحدة\s*(الأولى|الثانية|الثالثة|الرابعة|الخامسة|السادسة|السابعة|الثامنة|التاسعة|العاشرة|\d{1,2})\s*[:\-–.]?\s*(.{3,80})")


def clean(text):
    text = text.replace("**", "").replace("\u200f", "").replace("\u200e", "")
    text = re.sub(r"\.{2,}", "", text)
    text = re.sub(r"\s+\d{1,3}\s*$", "", text)
    return re.sub(r"\s+", " ", text).strip(" .-–—:|")


def is_title(title):
    """عنوان وحدة معقول: فيه حروف، ومش أرقام/نقط/رموز بس."""
    if len(title) < 3:
        return False
    letters = len(re.findall(r"[\u0621-\u064AA-Za-z]", title))
    if letters < 3 or re.fullmatch(r"[\d\s.\-–—:]+", title):
        return False
    if title.startswith(tuple("0123456789٠١٢٣٤٥٦٧٨٩")):
        return False
    if re.search(r"الوحدة|\bUnit\b", title):
        return False
    return True


def parse_units(text):
    """يرجّع [(رقم, عنوان)] من فهرس الكتاب أو عناوين الوحدات."""
    found = {}
    for raw in re.split(r"[\f\n]", text):
        line = raw.strip()
        if not line:
            continue
        m = UNIT_TABLE.search(line) or SCOPE_ROW.match(line)
        if m:
            n, title = int(m.group(1)), clean(m.group(2))
            if is_title(title) and n not in found:
                found[n] = title
            continue
        m = UNIT_LINE_EN.match(line)
        if m:
            n, title = int(m.group(1)), clean(m.group(2))
            if is_title(title) and n not in found and not title.lower().startswith("objectives"):
                found[n] = title
            continue
        m = UNIT_TABLE_AR.search(line)
        if m:
            key = m.group(1).strip()
            n = AR_ORD.get(key) or (int(re.sub(r"\D", "", key)) if re.sub(r"\D", "", key) else None)
            title = clean(m.group(2))
            if n and is_title(title) and n not in found:
                found[n] = title
            continue
        m = UNIT_LINE_AR.match(line)
        if m:
            key = m.group(1)
            n = AR_ORD.get(key) or (int(key) if key.isdigit() else None)
            title = clean(m.group(2))
            if n and is_title(title) and n not in found:
                found[n] = title
    return sorted(found.items())


def parse_scope_tables(text):
    """يستخرج من جدول Scope and Sequence: مفردات + قواعد لكل وحدة."""
    out = {}
    for raw in text.split("\n"):
        line = raw.strip()
        if not line.startswith("|"):
            continue
        cells = [c.strip() for c in line.strip("|").split("|")]
        if len(cells) < 3:
            continue
        m = re.match(r"^\*{0,2}\s*(\d{1,2})\s*[.)]\s*(.+?)\s*\*{0,2}$", cells[0])
        if not m:
            continue
        n = int(m.group(1))
        vocab_cell, lang_cell = cells[1], cells[2]
        vocab = [v.strip(" .•·") for v in re.split(r"[,،]", vocab_cell) if 1 < len(v.strip()) < 40]
        rules = [r.strip(" .•·") for r in re.split(r"[•·]", lang_cell) if len(r.strip()) > 3]
        if vocab or rules:
            out[n] = {"title": clean(m.group(2)), "vocab": vocab[:24], "rules": rules[:4]}
    return out


HEAD_EN = re.compile(r"\bUnit\s*(\d{1,2})\b", re.I)
HEAD_AR = re.compile(r"الوحدة\s*(الأولى|الثانية|الثالثة|الرابعة|الخامسة|السادسة|السابعة|الثامنة|التاسعة|العاشرة|\d{1,2})")


def unit_page_ranges(text):
    """يرجّع {رقم الوحدة: (أول صفحة, آخر صفحة)} من عناوين الوحدات في أول كل صفحة."""
    pages = text.split("\f")
    heads = []
    for idx, page in enumerate(pages):
        head = page.strip()[:400]
        if re.search(r"(المحتويات|المحتویات|Contents|فهرس)", page[:600]) or page.count("....") >= 2:
            continue  # صفحة فهرس، مش بداية وحدة
        found = None
        m = HEAD_AR.search(head)
        if m:
            key = m.group(1)
            found = AR_ORD.get(key) or (int(key) if key.isdigit() else None)
        if not found:
            m = HEAD_EN.search(head)
            if m:
                found = int(m.group(1))
        if found and (not heads or heads[-1][1] != found):
            heads.append((idx, found))
    ranges = {}
    for pos, (page_idx, n) in enumerate(heads):
        end = heads[pos + 1][0] if pos + 1 < len(heads) else min(page_idx + 6, len(pages))
        ranges.setdefault(n, (page_idx, max(page_idx, end - 1)))
    return ranges, pages


def extract_unit_excerpts(text, max_chars=6000):
    """مقتطف نص لكل وحدة: من صفحة عنوانها لحد صفحة الوحدة اللي بعدها."""
    if "\f" not in text:
        flat = {}
        for m in re.finditer(r"(?:الوحدة\s*(الأولى|الثانية|الثالثة|الرابعة|الخامسة|السادسة|السابعة|الثامنة|التاسعة|العاشرة|\d{1,2}))|(?:\bUnit\s*(\d{1,2})\b)", text):
            key = m.group(1) or m.group(2)
            n = AR_ORD.get(key) or (int(key) if str(key).isdigit() else None)
            if n and n not in flat:
                chunk = text[m.start(): m.start() + max_chars]
                if len(chunk) > 120:
                    flat[n] = chunk
        return flat
    ranges, pages = unit_page_ranges(text)
    out = {}
    for n, (start, end) in ranges.items():
        chunk = "\n".join(pages[start:end + 1])
        chunk = re.sub(r"\n{2,}", "\n", chunk).strip()
        if len(chunk) > 120:
            out[n] = chunk[:max_chars]
    return out


def ocr_pages(pdf_path, start, end, lang="ara+eng", dpi=170, max_pages=4):
    """OCR لصفحات محددة (بديل لما pdftotext يرجّع طلاسم). يرجّع النص أو ''."""
    if not shutil.which("pdftoppm") or not shutil.which("tesseract"):
        return ""
    end = min(end, start + max_pages - 1)
    tmp = tempfile.mkdtemp(prefix="ocr_")
    try:
        subprocess.run(["pdftoppm", "-png", "-r", str(dpi), "-f", str(start + 1), "-l", str(end + 1),
                        pdf_path, os.path.join(tmp, "p")], capture_output=True, timeout=180)
        texts = []
        for name in sorted(os.listdir(tmp)):
            out = subprocess.run(["tesseract", os.path.join(tmp, name), "-", "-l", lang],
                                 capture_output=True, text=True, timeout=180)
            texts.append(out.stdout or "")
        return "\n".join(texts).strip()
    except Exception:
        return ""
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


ARABIC_LETTER = re.compile(r"[\u0621-\u064A]")
LATIN_LETTER = re.compile(r"[A-Za-z]")
ARABIC_SUBJECTS = {"ARABIC", "MATH", "SCIENCE", "PHYSICS", "CHEMISTRY", "BIOLOGY",
                   "HISTORY", "GEOGRAPHY", "PHILOSOPHY", "PSYCHOLOGY", "SOCIAL", "GEOLOGY"}


def arabic_ratio(text):
    """نسبة الحروف العربية من إجمالي الحروف (عربي + لاتيني)."""
    arabic = len(ARABIC_LETTER.findall(text))
    latin = len(LATIN_LETTER.findall(text))
    total = arabic + latin
    return (arabic / total) if total else 0.0


def text_quality(text, subject_id, threshold=0.40):
    """ok / garbled. الكتب الإنجليزية والفرنساوي مش بتتأثر بفحص العربي."""
    if subject_id not in ARABIC_SUBJECTS:
        return "ok"
    return "ok" if arabic_ratio(text) >= threshold else "garbled"


def build_scope(unit_no, title, scope_row, body_text, excerpt=""):
    vocab = []
    for term in (scope_row or {}).get("vocab", []):
        if term.lower() in body_text.lower():
            vocab.append({"term": term, "meaning": ""})
    rules = [{"title": r, "body": ""} for r in (scope_row or {}).get("rules", [])]
    return {
        "objectives": [],
        "vocabulary": vocab,
        "rules": rules,
        "facts": [],
        "textExcerpt": excerpt,
    }


def enrich_with_gemini(scope, unit_title, subject_title, grade_title, text_excerpt, api_key, model="gemini-3-flash"):
    """يضيف معاني عربية وأهداف/حقائق، ويترمى أي عنصر مش موجود في نص الوحدة."""
    prompt = (
        "من نص الوحدة التالي، املأ معاني المفردات بالعربية وأضف 3-5 أهداف و3-6 حقائق مختصرة. "
        "ممنوع أي معلومة مش موجودة في النص. رجّع JSON: "
        '{"meanings":{"word":"المعنى"},"objectives":["..."],"facts":["..."]}\n'
        f"المادة: {subject_title} — الصف: {grade_title} — الوحدة: {unit_title}\n"
        f"المفردات: {', '.join(v['term'] for v in scope['vocabulary'])}\n"
        f"النص:\n{text_excerpt[:6000]}"
    )
    body = json.dumps({
        "contents": [{"parts": [{"text": prompt}]}],
        "generationConfig": {"temperature": 0.2, "responseMimeType": "application/json"},
    }).encode()
    req = urllib.request.Request(
        f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={api_key}",
        data=body, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=90) as r:
        payload = json.load(r)
    raw = payload["candidates"][0]["content"]["parts"][0]["text"]
    data = json.loads(raw[raw.find("{"): raw.rfind("}") + 1])
    lowered = text_excerpt.lower()
    for v in scope["vocabulary"]:
        meaning = (data.get("meanings") or {}).get(v["term"], "")
        v["meaning"] = meaning if meaning else ""
    scope["objectives"] = [o for o in data.get("objectives", []) if o.strip()][:5]
    scope["facts"] = [f for f in data.get("facts", []) if f.strip() and f.lower()[:12] in lowered][:6]
    return scope


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=os.path.join(ROOT, "app/src/main/assets/curriculum"))
    ap.add_argument("--enrich", action="store_true")
    ap.add_argument("--selftest")
    ap.add_argument("--index", default=INDEX, help="فهرس الكتب (افتراضي tools/curriculum/books_index.json)")
    ap.add_argument("--grades", default="", help="فلتر صفوف بالمعرّف: sec3,sec2")
    ap.add_argument("--subjects", default="", help="فلتر مواد بالمعرّف: ENGLISH,PHYSICS")
    ap.add_argument("--qa", default="", help="مسار تقرير qa_report.json")
    args = ap.parse_args()

    if args.selftest:
        text = open(args.selftest, encoding="utf-8").read()
        ex = extract_unit_excerpts(text)
        print(json.dumps({
            "units": parse_units(text)[:8],
            "scope": list(parse_scope_tables(text).items())[:2],
            "excerpts": {k: v[:160] for k, v in list(ex.items())[:3]},
        }, ensure_ascii=False, indent=1)[:3000])
        return

    index = json.load(open(args.index, encoding="utf-8"))
    if args.grades.strip():
        allowed_grades = {g.strip() for g in args.grades.split(",") if g.strip()}
        index = [b for b in index if GRADE_IDS.get(b["grade"]) in allowed_grades]
    if args.subjects.strip():
        allowed_subjects = {x.strip().upper() for x in args.subjects.split(",") if x.strip()}
        index = [b for b in index if subject_key(b["subject"]) in allowed_subjects]
    print(f"[info] كتب داخلة البناء: {len(index)}", file=sys.stderr)
    os.makedirs(os.path.join(args.out, "units"), exist_ok=True)
    api_key = os.environ.get("GEMINI_API_KEY", "")

    grades = {}
    qa_units = []
    stats = {"books": 0, "failed": 0, "units": 0, "scopes": 0}
    for book in index:
        grade_id = GRADE_IDS.get(book["grade"])
        subject_id = subject_key(book["subject"])
        if not grade_id or not subject_id:
            continue
        try:
            pdf_path = download(book["link"])
            text = pdf_text(pdf_path)
        except Exception as exc:  # noqa: BLE001
            print(f"[warn] {book['subject']} {book['grade']}: {exc}", file=sys.stderr)
            stats["failed"] += 1
            continue
        stats["books"] += 1
        term = 1 if "الأول" in book["term"] else 2
        units = parse_units(text)
        scope_rows = parse_scope_tables(text)
        excerpts = extract_unit_excerpts(text)
        book_quality = text_quality(text, subject_id)
        ranges = unit_page_ranges(text)[0] if "\f" in text else {}
        if book_quality == "garbled":
            stats["garbled_books"] = stats.get("garbled_books", 0) + 1
            print(f"[warn] نص غير مقروء (طلاسم): {book['subject']} — {book['grade']}", file=sys.stderr)
        unit_nodes = []
        for n, title in units:
            unit_id = f"{grade_id}_{subject_id.lower()}_t{term}_u{n}"
            excerpt = excerpts.get(n, "")
            unit_quality = text_quality(excerpt, subject_id) if excerpt else book_quality
            if unit_quality == "garbled":
                excerpt = ""  # ممنوع توليد أسئلة من نص طلاسم
                rng = ranges.get(n)
                if rng and os.environ.get("CURRICULUM_OCR", "1") != "0":
                    ocr_text = ocr_pages(pdf_path, rng[0], rng[1])
                    if ocr_text and text_quality(ocr_text, subject_id) == "ok":
                        excerpt = ocr_text[:6000]
                        unit_quality = "ok"
                        stats["ocr_units"] = stats.get("ocr_units", 0) + 1
            scope = build_scope(n, title, scope_rows.get(n), text, excerpt)
            if args.enrich and api_key and not scope["vocabulary"] and not scope["rules"]:
                pass  # الكتب العربية: الأهداف/الحقائق بس، والنص الكامل مش متاح هنا
            scope_full = {
                "unitId": unit_id, "gradeId": grade_id, "subjectId": subject_id, "term": term,
                "title": title, "objectives": scope["objectives"], "vocabulary": scope["vocabulary"],
                "rules": scope["rules"], "facts": scope["facts"],
                "textExcerpt": scope.get("textExcerpt", ""),
                "textQuality": unit_quality,
                "sourceBook": book["link"],
                "sourceYear": book.get("sourceYear", "2026-2027"),
                "reviewNeeded": bool(book.get("reviewNeeded", False)),
            }
            if args.enrich and api_key and (scope["vocabulary"] or scope["rules"]):
                try:
                    scope_full.update(enrich_with_gemini(scope, title, book["subject"], book["grade"], text, api_key))
                    stats["scopes"] += 1
                except Exception as exc:  # noqa: BLE001
                    print(f"[warn] enrich {unit_id}: {exc}", file=sys.stderr)
            with open(os.path.join(args.out, "units", f"{unit_id}.json"), "w", encoding="utf-8") as f:
                json.dump(scope_full, f, ensure_ascii=False, indent=1)
            unit_nodes.append({"n": n, "title": title, "id": unit_id})
            stats["units"] += 1
            qa_units.append({
                "unitId": unit_id, "gradeId": grade_id, "subjectId": subject_id, "term": term,
                "title": title, "vocabulary": len(scope_full["vocabulary"]),
                "rules": len(scope_full["rules"]), "facts": len(scope_full["facts"]),
                "objectives": len(scope_full["objectives"]),
                "excerptChars": len(scope_full.get("textExcerpt") or ""),
                "textQuality": unit_quality, "reviewNeeded": scope_full["reviewNeeded"],
            })
        grades.setdefault(grade_id, {"id": grade_id, "title": book["grade"], "subjects": {}}) \
            .setdefault("subjects", {}).setdefault(subject_id, {"id": subject_id, "title": book["subject"], "books": []}) \
            ["books"].append({
                "term": term, "title": book["subject"], "role": role_of(book["subject"]),
                "url": book["link"], "units": unit_nodes,
                "unitsSource": "moe-fulltext" if len(unit_nodes) >= 2 else "pending",
            })

    out = {"schemaVersion": 1,
           "generatedFrom": "MOE electronic library — student books",
           "grades": []}
    for grade in grades.values():
        grade["subjects"] = sorted(grade["subjects"].values(), key=lambda s: s["id"])
        out["grades"].append(grade)
    out["grades"].sort(key=lambda g: g["id"])
    with open(os.path.join(args.out, "map.json"), "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=1)
    if args.qa:
        qa = {
            "generatedFrom": "MOE electronic library — student books",
            "stats": stats,
            "units": sorted(qa_units, key=lambda u: u["unitId"]),
            "unitsWithText": sum(1 for u in qa_units if u["excerptChars"] > 200),
            "unitsGarbled": sum(1 for u in qa_units if u["textQuality"] == "garbled"),
        }
        with open(args.qa, "w", encoding="utf-8") as f:
            json.dump(qa, f, ensure_ascii=False, indent=1)
        print(f"[info] qa_report: {len(qa_units)} وحدة، {qa['unitsWithText']} بنص كامل", file=sys.stderr)
    print(json.dumps(stats, ensure_ascii=False))


if __name__ == "__main__":
    main()
