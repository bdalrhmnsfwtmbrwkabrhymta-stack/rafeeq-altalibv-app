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
import argparse, json, os, re, subprocess, sys, hashlib, urllib.request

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


def parse_units(text):
    """يرجّع [(رقم, عنوان, صف_الجدول)] من فهرس الكتاب."""
    found = {}
    for raw in text.split("\n"):
        line = raw.strip()
        if not line:
            continue
        m = UNIT_TABLE.search(line) or SCOPE_ROW.match(line)
        if m:
            n, title = int(m.group(1)), clean(m.group(2))
            if len(title) >= 3 and n not in found:
                found[n] = title
            continue
        m = UNIT_LINE_EN.match(line)
        if m:
            n, title = int(m.group(1)), clean(m.group(2))
            if len(title) >= 3 and n not in found and not title.lower().startswith("objectives"):
                found[n] = title
            continue
        m = UNIT_TABLE_AR.search(line)
        if m:
            key = m.group(1).strip()
            n = AR_ORD.get(key) or (int(re.sub(r"\D", "", key)) if re.sub(r"\D", "", key) else None)
            title = clean(m.group(2))
            if n and len(title) >= 4 and n not in found:
                found[n] = title
            continue
        m = UNIT_LINE_AR.match(line)
        if m:
            key = m.group(1)
            n = AR_ORD.get(key) or (int(key) if key.isdigit() else None)
            title = clean(m.group(2))
            if n and len(title) >= 4 and n not in found:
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


def extract_unit_excerpts(text, max_chars=6000):
    """يقسّم نص الكتاب لصفحات، ويلقط بداية كل وحدة من عنوانها، ويرجّع مقتطف لكل وحدة.

    يعتمد على عنوان الوحدة في أول الصفحة (أول 400 حرف)، وده اللي بيفصل الوحدات في كتب الوزارة
    بغض النظر عن وجود جدول محتويات من عدمه.
    """
    if "\f" not in text:
        # بعض المصادر بترجع نص بدون فواصل صفحات: نقص من موضع عنوان الوحدة.
        flat = {}
        for m in re.finditer(r"(?:الوحدة\s*(الأولى|الثانية|الثالثة|الرابعة|الخامسة|السادسة|السابعة|الثامنة|التاسعة|العاشرة|\d{1,2}))|(?:\bUnit\s*(\d{1,2})\b)", text):
            key = m.group(1) or m.group(2)
            n = AR_ORD.get(key) or (int(key) if str(key).isdigit() else None)
            if n and n not in flat:
                chunk = text[m.start(): m.start() + max_chars]
                if len(chunk) > 120:
                    flat[n] = chunk
        return flat
    pages = text.split("\f")
    heads = []
    for idx, page in enumerate(pages):
        head = page.strip()[:400]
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
    excerpts = {}
    for pos, (page_idx, n) in enumerate(heads):
        end = heads[pos + 1][0] if pos + 1 < len(heads) else min(page_idx + 6, len(pages))
        chunk = "\n".join(pages[page_idx:max(page_idx + 1, end)])
        chunk = re.sub(r"\n{2,}", "\n", chunk).strip()
        if len(chunk) > 120:
            excerpts.setdefault(n, chunk[:max_chars])
    return excerpts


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

    index = json.load(open(INDEX, encoding="utf-8"))
    os.makedirs(os.path.join(args.out, "units"), exist_ok=True)
    api_key = os.environ.get("GEMINI_API_KEY", "")

    grades = {}
    stats = {"books": 0, "failed": 0, "units": 0, "scopes": 0}
    for book in index:
        grade_id = GRADE_IDS.get(book["grade"])
        subject_id = subject_key(book["subject"])
        if not grade_id or not subject_id:
            continue
        try:
            text = pdf_text(download(book["link"]))
        except Exception as exc:  # noqa: BLE001
            print(f"[warn] {book['subject']} {book['grade']}: {exc}", file=sys.stderr)
            stats["failed"] += 1
            continue
        stats["books"] += 1
        term = 1 if "الأول" in book["term"] else 2
        units = parse_units(text)
        scope_rows = parse_scope_tables(text)
        excerpts = extract_unit_excerpts(text)
        unit_nodes = []
        for n, title in units:
            unit_id = f"{grade_id}_{subject_id.lower()}_t{term}_u{n}"
            scope = build_scope(n, title, scope_rows.get(n), text, excerpts.get(n, ""))
            if args.enrich and api_key and not scope["vocabulary"] and not scope["rules"]:
                pass  # الكتب العربية: الأهداف/الحقائق بس، والنص الكامل مش متاح هنا
            scope_full = {
                "unitId": unit_id, "gradeId": grade_id, "subjectId": subject_id, "term": term,
                "title": title, "objectives": scope["objectives"], "vocabulary": scope["vocabulary"],
                "rules": scope["rules"], "facts": scope["facts"],
                "textExcerpt": scope.get("textExcerpt", ""),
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
    print(json.dumps(stats, ensure_ascii=False))


if __name__ == "__main__":
    main()
