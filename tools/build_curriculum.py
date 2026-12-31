#!/usr/bin/env python3
"""يبني خريطة المنهج ونطاقات الوحدات من كتب وزارة التربية والتعليم.

المسار الكامل (يشتغل في CI قبل بناء الـAPK):

  1) ينزّل كل كتاب من فهرس المكتبة الإلكترونية (tools/curriculum/books_index.json).
  2) يستخرج نص الكتاب:
       - كتاب PDF نصي  → pdftotext -layout (كل الصفحات).
       - كتاب مصوّر (سكان) → مسار OCR: pdftoppm + tesseract -l ara+eng.
         الصفحات المختارة بس: صفحات الفهرس (أول 4 صفحات) + عيّنة موزّعة على الكتاب
         (حد أقصى --ocr-max-pages صفحة لكل كتاب)، مش الكتاب كله توفيرًا للوقت.
  3) يستخرج الوحدات من الفهرس (الوحدة/الموضوع/الباب/الفصل/Unit) — وفي الكتب المصوّرة
     من نص الـOCR لنفس صفحات الفهرس.
  4) يوزّع صفحات الكتاب على الوحدات عن طريق عنوان الوحدة في أول كل صفحة،
     ويستخرج نطاق كل وحدة من نصّها: مفردات + قواعد + حقائق، وكل عنصر بيرجّع
     مرجعه `text:i` (رقم الجملة) عشان الفحص الحتمي يتحقق منه.
  5) يكتب app/src/main/assets/curriculum/map.json و units/<unitId>.json
     و build/curriculum_report.json (تقرير: أي كتاب اتعمله OCR وأي لأ، وكل وحدة اتحفظت ولا اتحبست).

قواعد الشحن:
  - الوحدة اللي مفيش فيها ولا حقيقة واحدة (facts=0) → reviewNeeded=true ومش بتتشحن
    في map.json، وبتتكتب في build/curriculum_review/ للمراجعة بس.
  - نص طلاسم (عربي أقل من 40% من الحروف) مش بيتولّد منه أسئلة أبدًا.

متغيرات البيئة:
  CURRICULUM_OCR=0          يقفل الـOCR خالص (استخراج PDF النصي بس).
  CURRICULUM_OCR_DPI=130    دقة تحويل الصفحة لصورة.
  CURRICULUM_OCR_JOBS=4     عدد الصفحات المتوازية.
  CURRICULUM_CACHE=path     مجلد الكاش (الافتراضي .curriculum_cache) — بيتحفظ في CI.

الاستخدام:
  python tools/build_curriculum.py --out app/src/main/assets/curriculum
  python tools/build_curriculum.py --grades sec3,prep1 --deadline-seconds 600
  python tools/build_curriculum.py --selftest /tmp/book.txt
"""
import argparse
import collections
import concurrent.futures
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
INDEX = os.path.join(ROOT, "tools", "curriculum", "books_index.json")
CACHE = os.environ.get("CURRICULUM_CACHE") or os.path.join(ROOT, ".curriculum_cache")

# ---------------------------------------------------------------------------
# تسميات الصفوف والمواد
# ---------------------------------------------------------------------------
AR_ORD = {"الأول": 1, "الأولى": 1, "الثاني": 2, "الثانية": 2, "الثالث": 3, "الثالثة": 3,
          "الرابع": 4, "الرابعة": 4, "الخامس": 5, "الخامسة": 5, "السادس": 6, "السادسة": 6,
          "السابع": 7, "السابعة": 7, "الثامن": 8, "الثامنة": 8, "التاسع": 9, "التاسعة": 9,
          "العاشر": 10, "العاشرة": 10,
          "one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6,
          "seven": 7, "eight": 8, "nine": 9, "ten": 10}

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

# حروف السلسلة: الوحدة u، الموضوع r، الباب b، الفصل f، الدرس d، المحور m، Unit u...
CONTAINERS = [("الوحدة", "u"), ("الموضوع", "r"), ("موضوع", "r"), ("الباب", "b"), ("باب", "b"),
              ("الفصل", "f"), ("فصل", "f"), ("الدرس", "d"), ("درس", "d"), ("المحور", "m"),
              ("محور", "m"), ("unit", "u"), ("module", "m"), ("theme", "t"), ("chapter", "c"),
              ("section", "s"), ("part", "p")]

# ---------------------------------------------------------------- تطبيع النص
# طبقة نص كتب الوزارة بتطلع لام-ألف مقلوبة («األول» بدل «الأول»)، والكلمات دي
# بتتشحن وبتتعرض للمستخدم حرفيًا في أسئلة فهم النص. الإصلاح حتمي مش تخمين:
LAM_ALEF_RULES = (("األ", "الأ"), ("اإل", "الإ"), ("اآل", "الآ"), ("اال", "الا"))
BROKEN_TOKENS = ("اأ", "اإ", "اآ", "اال")
AR_WORD_RE = re.compile(r"[\u0600-\u06FF]{2,}")
BROKEN_TEXT_GATE = 0.5  # نسبة تشويه مسموحة بعد التطبيع (%)


def normalize_lam_alef(text):
    if not isinstance(text, str):
        return text
    for src, dst in LAM_ALEF_RULES:
        text = text.replace(src, dst)
    return text


def normalize_unit_text(unit):
    """يطبّع كل الحقول النصية في الوحدة (نفس الحقول اللي بتتشحن)."""
    unit["title"] = normalize_lam_alef(unit.get("title", ""))
    unit["textExcerpt"] = normalize_lam_alef(unit.get("textExcerpt", ""))
    for key in ("sentences",):
        unit[key] = [normalize_lam_alef(x) for x in (unit.get(key) or [])]
    for key in ("facts", "rules"):
        items = []
        for item in unit.get(key) or []:
            if isinstance(item, dict):
                item = dict(item)
                for k in ("text", "evidence"):
                    if k in item:
                        item[k] = normalize_lam_alef(item[k])
            items.append(item)
        unit[key] = items
    vocab = []
    for item in unit.get("vocabulary") or []:
        if isinstance(item, dict):
            item = dict(item)
            for k in ("term", "meaning", "evidence"):
                if k in item:
                    item[k] = normalize_lam_alef(item[k])
        vocab.append(item)
    unit["vocabulary"] = vocab
    return unit


def broken_text_ratio(unit):
    """نسبة الكلمات المشوّهة في الوحدة (%)."""
    chunks = [unit.get("textExcerpt", "")] + list(unit.get("sentences") or [])
    for key in ("facts", "rules"):
        for item in unit.get(key) or []:
            chunks.append(item.get("text", "") if isinstance(item, dict) else str(item))
    text = "\n".join(c for c in chunks if c)
    words = AR_WORD_RE.findall(text)
    if not words:
        return 0.0
    broken = sum(text.count(tok) for tok in BROKEN_TOKENS)
    return broken / len(words) * 100.0


ARABIC_SUBJECTS = {"ARABIC", "MATH", "SCIENCE", "PHYSICS", "CHEMISTRY", "BIOLOGY",
                   "HISTORY", "GEOGRAPHY", "PHILOSOPHY", "PSYCHOLOGY", "SOCIAL", "GEOLOGY"}
LANGUAGE_SUBJECTS = {"ARABIC", "ENGLISH", "FRENCH"}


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


# ---------------------------------------------------------------------------
# نصوص عربية/إنجليزية: تنظيف وتطبيع
# ---------------------------------------------------------------------------
AR_LETTER = re.compile(r"[\u0621-\u064A]")
LA_LETTER = re.compile(r"[A-Za-z]")
TASHKEEL = re.compile(r"[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED\u0640]")


def norm_ar(text):
    """تطبيع للمقارنة: شيل التشكيل ووحّد الألف/الياء/التاء المربوطة."""
    text = TASHKEEL.sub("", text)
    text = re.sub(r"[أإآٱ]", "ا", text)
    text = re.sub(r"[ىي]", "ي", text)
    text = re.sub(r"[ةه]", "ه", text)
    text = re.sub(r"[ؤئء]", "ء", text)
    return re.sub(r"\s+", " ", text).strip()


def norm_any(text):
    text = text.lower().replace("**", "")
    return re.sub(r"[^\w\u0621-\u064A]+", " ", text).strip()


def arabic_ratio(text):
    arabic = len(AR_LETTER.findall(text))
    latin = len(LA_LETTER.findall(text))
    total = arabic + latin
    return (arabic / total) if total else 0.0


def text_quality(text, subject_id, threshold=0.40):
    """ok / garbled: الكتب العربية لازم يكون فيها نص عربي فعلي مش طلاسم ترميز."""
    if not text or len(AR_LETTER.findall(text)) + len(LA_LETTER.findall(text)) < 40:
        return "garbled"
    if subject_id not in ARABIC_SUBJECTS:
        return "ok"
    return "ok" if arabic_ratio(text) >= threshold else "garbled"


def clean(text):
    text = text.replace("**", "").replace("\u200f", "").replace("\u200e", "")
    text = re.sub(r"[\.\u2026\u00b7]{2,}", " ", text)
    text = re.sub(r"\s+\d{1,3}\s*$", "", text)
    return re.sub(r"\s+", " ", text).strip(" .-–—:|")


def is_title(title):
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


# ---------------------------------------------------------------------------
# PDF: تنزيل، نص، وOCR
# ---------------------------------------------------------------------------
def book_path(url):
    return os.path.join(CACHE, hashlib.md5(url.encode()).hexdigest() + ".pdf")


def download(url):
    os.makedirs(CACHE, exist_ok=True)
    path = book_path(url)
    if os.path.exists(path) and os.path.getsize(path) > 10_000:
        return path
    req = urllib.request.Request(url, headers={"User-Agent": "rafeeq-curriculum/1.0"})
    with urllib.request.urlopen(req, timeout=180) as r, open(path, "wb") as f:
        shutil.copyfileobj(r, f)
    return path


def pdf_page_count(path):
    out = subprocess.run(["pdfinfo", path], capture_output=True, text=True)
    m = re.search(r"Pages:\s+(\d+)", out.stdout or "")
    return int(m.group(1)) if m else 0


def pdf_pages_text(path):
    out = subprocess.run(["pdftotext", "-layout", path, "-"], capture_output=True, text=True)
    text = out.stdout or ""
    return text.split("\f") if text else []


def page_is_texty(page, subject_id):
    letters = len(AR_LETTER.findall(page)) + len(LA_LETTER.findall(page))
    if letters < 120:
        return False
    if subject_id in ARABIC_SUBJECTS and arabic_ratio(page) < 0.35:
        return False
    return True


def ocr_langs(subject_id):
    """لغة tesseract المناسبة: عربي للكتب العربية، فرنسي للفرنساوي، إنجليزي لغيرها."""
    if subject_id in ARABIC_SUBJECTS:
        return "ara"
    return "fra" if subject_id == "FRENCH" else "eng"


def ocr_available(lang):
    exe = shutil.which("tesseract") and shutil.which("pdftoppm")
    if not exe:
        return False
    out = subprocess.run(["tesseract", "--list-langs"], capture_output=True, text=True)
    langs = (out.stdout or "") + (out.stderr or "")
    return lang in langs or (lang == "ara+eng" and "ara" in langs and "eng" in langs)


def ocr_page(pdf, index0, lang, dpi, cache_dir):
    """OCR لصفحة واحدة (index0 من الصفر) مع كاش على القرص. يرجّع النص أو ''."""
    key = os.path.join(cache_dir, f"p{index0:04d}_{dpi}_{lang.replace('+', '-')}.txt")
    if os.path.exists(key):
        return open(key, encoding="utf-8").read()
    tmp = key + ".img"
    try:
        subprocess.run(["pdftoppm", "-r", str(dpi), "-f", str(index0 + 1), "-l", str(index0 + 1),
                        "-png", "-singlefile", pdf, tmp], capture_output=True, timeout=180)
        img = tmp + ".png"
        if not os.path.exists(img):
            return ""
        out = subprocess.run(["tesseract", img, "-", "-l", lang, "--psm", "6"],
                             capture_output=True, text=True, timeout=180)
        text = (out.stdout or "").strip()
        with open(key, "w", encoding="utf-8") as f:
            f.write(text)
        return text
    except Exception as exc:  # noqa: BLE001
        print(f"[warn] ocr page {index0}: {exc}", file=sys.stderr)
        return ""
    finally:
        for leftover in (tmp + ".png", tmp):
            if os.path.exists(leftover):
                os.remove(leftover)


def ocr_pages(pdf, indices, lang, dpi, jobs, cache_dir):
    """OCR لعدة صفحات بالتوازي. يرجّع {index: text}."""
    os.makedirs(cache_dir, exist_ok=True)
    result = {}
    if not indices:
        return result
    with concurrent.futures.ThreadPoolExecutor(max_workers=max(1, jobs)) as pool:
        futures = {pool.submit(ocr_page, pdf, i, lang, dpi, cache_dir): i for i in indices}
        for fut in concurrent.futures.as_completed(futures):
            idx = futures[fut]
            try:
                result[idx] = fut.result()
            except Exception:  # noqa: BLE001
                result[idx] = ""
    return result


TOC_MARKERS = ("المحتويات", "المحتویات", "محتويات الكتاب", "فهرس", "Contents", "CONTENTS", "Table of Contents")
DOT_LEADER = re.compile(r"[\.\u00b7\u2026]{2,}|\.{3,}")


def looks_like_toc(text):
    if not text:
        return False
    score = 0
    if any(m in text for m in TOC_MARKERS):
        score += 2
    score += min(3, len(DOT_LEADER.findall(text)))
    score += min(3, sum(1 for line in text.split("\n")
                        if re.search(r"(الوحدة|الموضوع|الباب|الفصل|\bUnit\b|\bChapter\b)", line)))
    return score >= 3


def sample_indices(page_count, want, skip_head=4):
    """عيّنة موزّعة على الكتاب (بعد صفحة الغلاف/الفهرس)."""
    first = min(skip_head, max(0, page_count - 2))
    last = max(first, page_count - 2)
    if last - first + 1 <= want:
        return list(range(first, last + 1))
    step = (last - first) / float(want - 1)
    return sorted({int(round(first + i * step)) for i in range(want)})


# ---------------------------------------------------------------------------
# استخراج الوحدات من الفهرس أو من عناوين الصفحات
# ---------------------------------------------------------------------------
# OCR بيخلط حروف متشابهة (ف/ق، س/ش، ب/ت/ث/ن، د/ذ، ر/ز...)، فالأنماط بتقبل البدائل دي
FUZZY = {"ا": "[اأإآٱ]", "ل": "[ل]", "ف": "[فق]", "ق": "[قف]", "ص": "[صض]", "ض": "[ضص]",
         "ح": "[حجخ]", "ج": "[جحخ]", "د": "[دذ]", "ذ": "[دذ]", "ر": "[رز]", "ز": "[رز]",
         "س": "[سش]", "ش": "[سش]", "ع": "[عغ]", "غ": "[عغ]", "ب": "[بتثنب]", "ت": "[تثن]",
         "ث": "[ثتن]", "ن": "[نت]", "م": "[م]", "و": "[وؤ]", "ه": "[هة]", "ة": "[هة]",
         "ي": "[يىئ]", "ى": "[يى]", "ء": "[ءئؤ]", "ك": "[ك]"}


def fuzzy_pattern(word):
    return "".join(FUZZY.get(ch, re.escape(ch)) for ch in word)


ORD_ALT = "|".join(fuzzy_pattern(w) for w in sorted(AR_ORD.keys(), key=len, reverse=True))
CONTAINER_ALT = "|".join(fuzzy_pattern(c) for c, _ in CONTAINERS)
HEAD_RE = re.compile(
    r"(?P<cont>" + CONTAINER_ALT + r")\s*(?:رقم\s*)?[:\-–]?\s*(?P<ord>" + ORD_ALT + r"|\d{1,2})\b",
    re.I)
TOC_LINE_RE = re.compile(r"^(?P<rest>.*?)(?P<dots>[\.\u00b7\u2026\s]{3,})(?P<page>\d{1,4})\s*$")


def container_letter(word):
    low = word.lower()
    for needle, letter in CONTAINERS:
        if needle.lower() == low:
            return letter
    for needle, letter in CONTAINERS:
        if needle.lower() in low:
            return letter
    return "u"


def parse_units(text):
    """يرجّع [(letter, n, title)] من فهرس الكتاب أو من عناوين الوحدات.

    بيتعامل مع العربي (الوحدة/الموضوع/الباب/الفصل + الأول/الثاني/١/2)
    والإنجليزي (Unit 1 / Chapter Two).
    """
    found = {}
    for raw in re.split(r"[\f\n]", text or ""):
        line = raw.strip()
        if len(line) < 5:
            continue
        m = HEAD_RE.search(line)
        if not m:
            continue
        letter = container_letter(m.group("cont"))
        key = m.group("ord")
        n = AR_ORD.get(key) or AR_ORD.get(key.lower()) or (int(key) if key.isdigit() else None)
        if not n:
            continue
        rest = line[m.end():]
        rest = TOC_LINE_RE.sub(lambda mm: mm.group("rest"), rest)
        title = clean(re.sub(r"[\u0640]", "", rest))
        title = re.sub(r"^[\s:.\-–—]+", "", title)
        if not is_title(title):
            continue
        if (letter, n) not in found or len(title) > len(found[(letter, n)]):
            found[(letter, n)] = title
    return [(letter, n, title) for (letter, n), title in found.items()]


def detect_page_header(text):
    """(letter, n) من أول سطور الصفحة — عنوان الوحدة في رأس الصفحة."""
    if not text:
        return None
    lines = [ln.strip() for ln in text.split("\n") if ln.strip()][:3]
    m = None
    for line in lines:
        m = re.match(r"^(?:\W{0,3})" + HEAD_RE.pattern, line, re.I)
        if m:
            break
    if not m:
        return None
    key = m.group("ord")
    n = AR_ORD.get(key) or AR_ORD.get(key.lower()) or (int(key) if key.isdigit() else None)
    if not n:
        return None
    return (container_letter(m.group("cont")), n)


# ---------------------------------------------------------------------------
# استخراج النطاق: مفردات + قواعد + حقائق (كل عنصر بمرجعه text:i)
# ---------------------------------------------------------------------------
STOP_EN = set("""a an the and or but if then than that this these those there here of in on at to for from by with
without about into over under between among during before after above below up down out off again further once
is are was were be been being am do does did doing have has had having will would shall should can could may might
must not no nor so very too also only just such both each few more most other some any all own same as well
which who whom whose what when where why how i you he she it we they me him her us them my your his its our their
one two three four five six seven eight nine ten first second third next last new used using use make made
said says say page unit lesson exercise exercises activity activities example examples answer answers question
questions complete write read look listen choose correct true false number letter word words sentence sentences
""".split())

STOP_AR = set("""من في على إلى الى عن مع هذا هذه ذلك تلك التي الذي الذين اللاتي هو هي هم هن أنا أنت نحن أن إن كان كانت
يكون تكون قد لقد لم لن لا ما ماذا كيف متى أين لماذا هل ثم أو و ف ب ل ك كل بعض غير بين عند منذ حتى إذا لو لكن بل
كما أيضا ايضا هناك هنالك هنا الآن الان اليوم أمس غدا كذلك حيث فيه فيها به بها له لها لهم منه منها عليه عليها
إليه إليها ولا وما ومن وفي وعلى وإلى وهو وهي فإن وإن وقد وكان وكانت ليس ليست مما فيما بينهما عليهما نفس
أي أيها يا أيها كذلك مثلا مثل نحو خلال بعد قبل أثناء ضمن دون سوى إلا الا فقط جدا جدًا أكثر اكثر أقل اقل
يمكن يمكننا نستطيع تستطيع يجب ينبغي لابد لازم عندنا لدينا نحتاج تحت فوق أمام خلف يمين شمال داخل خارج
تعالى عليه وسلم صلى رضي الله سبحانه القرآن الحديث الشريف
""".split())

WORD_RE = re.compile(r"[A-Za-z][A-Za-z'\-]{2,}|[\u0621-\u064A][\u0621-\u064A\-]{2,}")


def split_sentences(text, min_len=28, max_len=240):
    """يقسّم النص لجمل مفهرسة. الفهرس هو مرجع text:i."""
    if not text:
        return []
    flat = re.sub(r"[ \t]+", " ", text)
    flat = re.sub(r"\n{2,}", "\n", flat)
    pieces = re.split(r"(?<=[\.\!\?؟])\s+|\n+", flat)
    merged = []
    buf = ""
    for piece in pieces:
        piece = piece.strip(" .•·-–—|»«\"'")
        if len(piece) < 3:
            continue
        buf = (buf + " " + piece).strip() if buf else piece
        if len(buf) >= min_len:
            merged.append(buf)
            buf = ""
    if buf:
        merged.append(buf)
    out = []
    for s in merged:
        s = re.sub(r"\s+", " ", s).strip()
        if len(s) < 20:
            continue
        if len(s) > max_len:
            for i in range(0, len(s), max_len):
                chunk = s[i:i + max_len].strip()
                if len(chunk) >= 20:
                    out.append(chunk)
        else:
            out.append(s)
    return out


GRAMMAR_PATTERNS = [
    ("المضارع التام", r"\b(have|has)\s+(been|\w+ed|gone|done|seen|made|taken|written|given|known|shown|"
                      r"spoken|broken|chosen|driven|eaten|fallen|felt|found|got|gotten|heard|held|kept|lost|"
                      r"met|paid|put|read|run|said|sent|set|sold|spent|stood|told|thought|understood|won|worn)\b"),
    ("الماضي التام", r"\bhad\s+(\w+ed|been|gone|done|seen|made|taken|written|given|known)\b"),
    ("المبني للمجهول", r"\b(is|are|was|were|be|been|being)\s+(\w+ed|born|done|made|given|taken|written|seen|known)\b"),
    ("المستقبل", r"\bwill\s+(\w+)\b"),
    ("الشرط الأول", r"\bif\s+[^.]{3,60}\b(will|can|may|should)\b"),
    ("الشرط الثاني", r"\bif\s+[^.]{3,60}\b(would|could)\b"),
    ("المضارع المستمر", r"\b(am|is|are)\s+\w+ing\b"),
    ("الالتزام والواجب", r"\b(must|should|ought to|have to|has to)\b"),
    ("الضمائر الموصولة", r"\b(who|whom|which|whose)\b[^.]{3,60}"),
    ("المقارنة والتفضيل", r"\b(\w+er|more\s+\w+)\s+than\b|\bthe\s+(\w+est|most\s+\w+)\b"),
    ("الكلام المنقول", r"\b(said|told|asked)\s+(that|me|him|her|us|them|if|whether)\b"),
    ("المصدر والجار والمجرور بعد الفعل", r"\b(enjoy|like|love|hate|avoid|finish|mind|suggest|stop)\s+\w+ing\b"),
    ("used to", r"\bused to\s+\w+"),
    ("الغرض والنتيجة", r"\b(so|such)\b[^.]{2,40}\bthat\b|\bin order to\b|\bso as to\b"),
    ("الأسئلة غير المباشرة", r"\b(do you know|can you tell me|wonder)\b[^.?]{3,60}"),
]

AR_GRAMMAR_TERMS = [
    "الفاعل", "المفعول به", "المفعول المطلق", "المفعول لأجله", "المفعول فيه", "نائب الفاعل",
    "المبتدأ", "الخبر", "كان وأخواتها", "إن وأخواتها", "الحال", "التمييز", "البدل", "النعت",
    "المضاف إليه", "جمع التكسير", "جمع المؤنث السالم", "جمع المذكر السالم", "الممنوع من الصرف",
    "الهمزة المتطرفة", "الهمزة المتوسطة", "الألف اللينة", "التاء المربوطة", "الميزان الصرفي",
    "اسم الفاعل", "اسم المفعول", "صيغة المبالغة", "أسلوب الشرط", "أسلوب النداء", "أسلوب الاستفهام",
    "أسلوب التعجب", "الاستعارة", "التشبيه", "الكناية", "المجاز المرسل", "الجناس", "الطباق",
    "المقابلة", "التقديم والتأخير", "الإيجاز", "الإطناب", "الالتفات", "الإعراب", "البناء والإعراب",
    "الأسماء الخمسة", "الأفعال الخمسة", "الممنوع من الصرف", "العدد والمعدود", "الضمائر",
]

DEF_CUES_EN = (" is a ", " is an ", " is the ", " are called", " is called", " means ",
               " refers to ", " defined as", " consists of", " is made up of")
DEF_CUES_AR = ("هو ", "هي ", "يُعرف", "يعرف بأنه", "تعرف بأنها", "يسمى", "تسمى", "يعني",
               "عبارة عن", "يتكون من", "تتكون من", "تعريف", "ينص على", "تنص على", "هيئة")
NUMBER_CUE = re.compile(r"\d+([.,]\d+)?\s*(%|km|cm|mm|kg|mg|ml|°c|°|م|كم|سم|مم|كجم|جم|مل|لتر|درجة|"
                        r"مليون|ألف|سنة|عام|ثانية|دقيقة|ساعة|فولت|أمبير|جول|نيوتن|مول)")
EQUATION = re.compile(r"[A-Za-z\u0621-\u064A]\s*=\s*[^=]{1,40}")


def extract_vocabulary(sentences, subject_id, cap=12):
    freq = collections.Counter()
    first = {}
    for i, sentence in enumerate(sentences):
        for m in WORD_RE.finditer(sentence):
            word = m.group(0)
            low = word.lower()
            if len(low) < 4:
                continue
            if re.search(r"\d", low):
                continue
            if low in STOP_EN or low in STOP_AR:
                continue
            if subject_id in ARABIC_SUBJECTS and not AR_LETTER.search(low):
                continue
            if subject_id in ("ENGLISH", "FRENCH") and not LA_LETTER.search(low):
                continue
            freq[low] += 1
            first.setdefault(low, (i, word))
    need_two = subject_id in ARABIC_SUBJECTS  # OCR بيلخبط الكلمات اللي بتظهر مرة واحدة
    ranked = sorted(freq.items(), key=lambda kv: (-kv[1], -len(kv[0])))
    out = []
    for low, count in ranked:
        if need_two and count < 2:
            continue
        idx, surface = first[low]
        out.append({"term": surface, "meaning": "", "ref": f"text:{idx}",
                    "evidence": sentences[idx][:220]})
        if len(out) >= cap:
            break
    return out


def extract_rules(sentences, subject_id, cap=6):
    out = []
    seen = set()
    if subject_id in LANGUAGE_SUBJECTS:
        if subject_id == "ARABIC":
            for i, sentence in enumerate(sentences):
                flat = norm_ar(sentence)
                for term in AR_GRAMMAR_TERMS:
                    if norm_ar(term) in flat and term not in seen:
                        seen.add(term)
                        out.append({"title": term, "body": sentence[:220],
                                    "ref": f"text:{i}", "evidence": sentence[:220]})
                        break
                if len(out) >= cap:
                    break
        else:
            for name, pattern in GRAMMAR_PATTERNS:
                for i, sentence in enumerate(sentences):
                    if re.search(pattern, sentence, re.I):
                        out.append({"title": name, "body": sentence[:220],
                                    "ref": f"text:{i}", "evidence": sentence[:220]})
                        break
                if len(out) >= cap:
                    break
    else:
        for i, sentence in enumerate(sentences):
            if EQUATION.search(sentence) or any(c in sentence for c in ("قانون", "ينص", "تعريف", "العلاقة", "نستنتج")):
                title = sentence.split(":")[0][:48] if ":" in sentence else "قانون/علاقة"
                out.append({"title": title.strip(), "body": sentence[:220],
                            "ref": f"text:{i}", "evidence": sentence[:220]})
            if len(out) >= cap:
                break
    return out


def extract_facts(sentences, subject_id, cap=8):
    """حقائق: تعريفات (X هو Y / X is a Y) أو أرقام/وحدات أو معادلات. كل حقيقة بمرجعها."""
    defs, numeric = [], []
    for i, sentence in enumerate(sentences):
        low = sentence.lower()
        has_def = any(cue.strip() in low if cue.strip().isascii() else cue in sentence
                      for cue in DEF_CUES_EN + DEF_CUES_AR)
        has_num = bool(NUMBER_CUE.search(sentence)) or bool(EQUATION.search(sentence))
        if has_def:
            defs.append((i, sentence))
        elif has_num:
            numeric.append((i, sentence))
    out = []
    for i, sentence in defs + numeric:
        out.append({"text": sentence[:220], "ref": f"text:{i}", "evidence": sentence[:220]})
        if len(out) >= cap:
            break
    return out


def build_scope(unit_title, subject_id, excerpt):
    """نطاق الوحدة من نصّها: جمل مفهرسة + مفردات + قواعد + حقائق."""
    sentences = split_sentences(excerpt)[:60]
    vocab = extract_vocabulary(sentences, subject_id)
    rules = extract_rules(sentences, subject_id)
    facts = extract_facts(sentences, subject_id)
    return {
        "sentences": sentences,
        "vocabulary": vocab,
        "rules": rules,
        "facts": facts,
        "textExcerpt": excerpt[:4000],
    }


# ---------------------------------------------------------------------------
# الكتاب: نص كامل أو OCR محدود
# ---------------------------------------------------------------------------
def book_pages(pdf, subject_id, opts, cache_dir):
    """يرجّع (pages: dict index→text, info: dict) — pdftotext أو OCR محدود الصفحات."""
    info = {"pages": pdf_page_count(pdf), "textSource": "pdftext", "ocrPages": 0, "sampled": 0}
    pages = pdf_pages_text(pdf)
    if not pages:
        pages = []
    texty = sum(1 for p in pages if page_is_texty(p, subject_id))
    total = max(1, len(pages))
    info["textyRatio"] = round(texty / total, 3)
    if texty / total >= 0.5:
        info["textSource"] = "pdftext"
        # صفحات الفهرس في أول الكتاب هي مصدر أسماء الوحدات (ومعاه احتياطي: نص الكتاب كله)
        info["tocText"] = "\n".join(pages[:min(14, len(pages))])
        info["tocFound"] = True
        info["fullText"] = "\n".join(pages)
        return {i: p for i, p in enumerate(pages)}, info

    if not opts.ocr or not ocr_available(ocr_langs(subject_id)):
        info["textSource"] = "unreadable"
        return {}, info

    lang = ocr_langs(subject_id)
    dpi = opts.ocr_dpi
    jobs = opts.ocr_jobs
    page_count = info["pages"] or total
    # ١) صفحات الفهرس
    toc_idx = list(range(1, min(5, page_count)))
    toc_texts = ocr_pages(pdf, toc_idx, lang, dpi, jobs, cache_dir)
    toc_text = "\n".join(toc_texts.get(i, "") for i in sorted(toc_texts))
    info["tocFound"] = looks_like_toc(toc_text)
    units_hint = parse_units(toc_text) if info["tocFound"] else []
    info["unitsFromToc"] = len(units_hint)
    # ٢) عيّنة موزّعة: صفحتين لكل وحدة متوقعة (بحد أدنى 8 وأقصى --ocr-max-pages)
    want = min(opts.ocr_max_pages, max(10, min(12, len(units_hint)) * 2))
    spread = sample_indices(page_count, want, skip_head=5)
    rest = [i for i in spread if i not in toc_texts]
    if rest:
        spread_texts = ocr_pages(pdf, rest, lang, dpi, jobs, cache_dir)
        toc_texts.update(spread_texts)
    info["ocrPages"] = len(toc_texts)
    info["sampled"] = len(rest)
    info["textSource"] = "ocr"
    info["tocText"] = toc_text if info["tocFound"] else ""
    return {i: t for i, t in toc_texts.items() if t}, info


CONTAINER_WORD = {"u": "الوحدة", "r": "الموضوع", "b": "الباب", "f": "الفصل",
                  "d": "الدرس", "m": "المحور", "t": "الموضوع", "c": "الفصل", "s": "القسم",
                  "p": "الجزء"}
ORD_WORD = {1: "الأول", 2: "الثاني", 3: "الثالث", 4: "الرابع", 5: "الخامس", 6: "السادس",
            7: "السابع", 8: "الثامن", 9: "التاسع", 10: "العاشر"}
ORD_WORD_F = {1: "الأولى", 2: "الثانية", 3: "الثالثة", 4: "الرابعة", 5: "الخامسة", 6: "السادسة",
              7: "السابعة", 8: "الثامنة", 9: "التاسعة", 10: "العاشرة"}
FEMININE = {"u", "f", "s"}


def label_for(letter, n, subject_id):
    """اسم الوحدة من الكتاب نفسه (الوحدة الثانية...) لما الفهرس مايديش عنوانًا مقروءًا."""
    if subject_id in ("ENGLISH", "FRENCH"):
        return f"Unit {n}"
    word = (ORD_WORD_F if letter in FEMININE else ORD_WORD).get(n, str(n))
    return f"{CONTAINER_WORD.get(letter, 'الوحدة')} {word}"


def units_for_book(pages, info, subject_id):
    """الوحدات من رؤوس صفحات الكتاب، والعنوان من الفهرس لو موجود وإلا اسم الوحدة نفسه."""
    toc_titles = {(letter, n): title for letter, n, title in
                  parse_units(info.get("tocText") or "") if title}
    if not toc_titles and info.get("fullText"):
        toc_titles = {(letter, n): title for letter, n, title in parse_units(info["fullText"]) if title}

    order = []
    for idx in sorted(pages):
        head = detect_page_header(pages[idx])
        if head and head not in order:
            order.append(head)

    buckets = {key: [] for key in order}
    current = None
    for idx in sorted(pages):
        head = detect_page_header(pages[idx])
        if head in buckets:
            current = head
        if current is not None:
            buckets[current].append(pages[idx])

    out = []
    for letter, n in order:
        title = toc_titles.get((letter, n)) or label_for(letter, n, subject_id)
        out.append({"letter": letter, "n": n, "title": title,
                    "text": "\n".join(buckets[(letter, n)])})
    return out


# ---------------------------------------------------------------------------
# main
# ---------------------------------------------------------------------------
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=os.path.join(ROOT, "app/src/main/assets/curriculum"))
    ap.add_argument("--report", default=os.path.join(ROOT, "build/curriculum_report.json"))
    ap.add_argument("--grades", default="", help="قصر التشغيل على صفوف، مثال: sec3,prep1")
    ap.add_argument("--limit-books", type=int, default=0)
    ap.add_argument("--deadline-seconds", type=int, default=0,
                    help="يوقف بعد المدة دي ويحفظ اللي خلص (الكاش بيخلّي اللي بعده يكمّل)")
    ap.add_argument("--no-ocr", action="store_true")
    ap.add_argument("--ocr-dpi", type=int, default=int(os.environ.get("CURRICULUM_OCR_DPI", "130")))
    ap.add_argument("--ocr-jobs", type=int, default=int(os.environ.get("CURRICULUM_OCR_JOBS", "4")))
    ap.add_argument("--ocr-max-pages", type=int, default=16)
    ap.add_argument("--selftest")
    args = ap.parse_args()
    args.ocr = not args.no_ocr and os.environ.get("CURRICULUM_OCR", "1") != "0"

    if args.selftest:
        text = open(args.selftest, encoding="utf-8").read()
        sentences = split_sentences(text)[:12]
        scope = build_scope("", "ARABIC", text)
        print(json.dumps({
            "units": parse_units(text)[:8],
            "sentences": sentences[:6],
            "vocab": scope["vocabulary"][:6],
            "rules": scope["rules"][:3],
            "facts": scope["facts"][:4],
        }, ensure_ascii=False, indent=1)[:4000])
        return

    started = time.time()
    wanted_grades = {g.strip() for g in args.grades.split(",") if g.strip()}
    index = json.load(open(INDEX, encoding="utf-8"))
    os.makedirs(os.path.join(args.out, "units"), exist_ok=True)
    os.makedirs(os.path.dirname(args.report), exist_ok=True)
    review_dir = os.path.join(os.path.dirname(args.report), "curriculum_review")
    os.makedirs(review_dir, exist_ok=True)
    os.makedirs(CACHE, exist_ok=True)

    grades = {}
    report = {"generatedAt": time.strftime("%Y-%m-%dT%H:%M:%S"),
              "ocrEnabled": args.ocr, "ocrDpi": args.ocr_dpi, "ocrJobs": args.ocr_jobs,
              "ocrMaxPages": args.ocr_max_pages, "books": [], "totals": collections.Counter()}
    books_done = 0

    for book in index:
        if args.limit_books and books_done >= args.limit_books:
            break
        if args.deadline_seconds and time.time() - started > args.deadline_seconds:
            print("[info] deadline reached, saving partial output", file=sys.stderr)
            break
        grade_id = GRADE_IDS.get(book["grade"])
        subject_id = subject_key(book["subject"])
        if not grade_id or not subject_id:
            continue
        if wanted_grades and grade_id not in wanted_grades:
            continue
        if not book["link"].lower().endswith(".pdf"):
            continue
        books_done += 1
        book_row = {"grade": grade_id, "subject": subject_id, "title": book["subject"],
                    "url": book["link"], "term": book["term"]}
        try:
            pdf = download(book["link"])
        except Exception as exc:  # noqa: BLE001
            book_row.update({"error": f"download: {exc}"[:160]})
            report["books"].append(book_row)
            report["totals"]["downloadFailed"] += 1
            print(f"[warn] تحميل فشل: {book['subject']} — {book['grade']}: {exc}", file=sys.stderr)
            continue

        cache_dir = os.path.join(CACHE, "ocr", hashlib.md5(book["link"].encode()).hexdigest())
        pages, info = book_pages(pdf, subject_id, args, cache_dir)
        book_row.update({"pages": info.get("pages"), "textSource": info.get("textSource"),
                         "textyRatio": info.get("textyRatio"), "ocrPages": info.get("ocrPages", 0),
                         "tocFound": info.get("tocFound"), "unitsFromToc": info.get("unitsFromToc", 0)})

        if info.get("textSource") == "unreadable" or not pages:
            book_row["status"] = "unreadable"
            report["books"].append(book_row)
            report["totals"]["unreadable"] += 1
            print(f"[warn] مش مقروء (مفيش OCR متاح): {book['subject']} — {book['grade']}", file=sys.stderr)
            continue

        whole = "\n".join(pages[i] for i in sorted(pages))
        book_quality = text_quality(whole, subject_id)
        units = units_for_book(pages, info, subject_id)
        term = 1 if "الأول" in book["term"] else 2
        series = sorted({u["letter"] for u in units})
        unit_nodes = []
        shipped = held = 0
        for unit in units:
            letter, n, title = unit["letter"], unit["n"], unit["title"]
            if not title:
                continue
            suffix = f"u{n}" if len(series) == 1 else f"{letter}{n}"
            unit_id = f"{grade_id}_{subject_id.lower()}_t{term}_{suffix}"
            excerpt = re.sub(r"\n{2,}", "\n", unit["text"]).strip()
            unit_quality = text_quality(excerpt, subject_id) if excerpt else "garbled"
            scope = build_scope(title, subject_id, excerpt) if unit_quality == "ok" else {
                "sentences": [], "vocabulary": [], "rules": [], "facts": [], "textExcerpt": ""}
            content = len(scope["vocabulary"]) + len(scope["rules"]) + len(scope["facts"])
            needs_review = (not scope["facts"]) or content == 0
            scope_full = {
                "unitId": unit_id, "gradeId": grade_id, "subjectId": subject_id, "term": term,
                "title": title, "series": letter,
                "objectives": [], "vocabulary": scope["vocabulary"], "rules": scope["rules"],
                "facts": scope["facts"], "sentences": scope["sentences"],
                "textExcerpt": scope["textExcerpt"], "textQuality": unit_quality,
                "sourceBook": book["link"], "sourceYear": book.get("sourceYear", "2026-2027"),
                "reviewNeeded": needs_review,
                "contentScore": content,
            }
            # تطبيع لام-ألف قبل الشحن، وبوابة: أي وحدة لسه مشوّهة متتشحنش.
            scope_full = normalize_unit_text(scope_full)
            broken_ratio = broken_text_ratio(scope_full)
            if broken_ratio > BROKEN_TEXT_GATE:
                needs_review = True
                scope_full["reviewNeeded"] = True
                scope_full["brokenTextRatio"] = round(broken_ratio, 2)
                report["totals"].setdefault("unitsBrokenText", 0)
                report["totals"]["unitsBrokenText"] += 1
            target = (review_dir if needs_review else os.path.join(args.out, "units"))
            with open(os.path.join(target, f"{unit_id}.json"), "w", encoding="utf-8") as f:
                json.dump(scope_full, f, ensure_ascii=False, indent=1)
            if needs_review:
                held += 1
                report["totals"]["unitsHeld"] += 1
                continue
            shipped += 1
            report["totals"]["unitsShipped"] += 1
            report["totals"]["vocab"] += len(scope["vocabulary"])
            report["totals"]["rules"] += len(scope["rules"])
            report["totals"]["facts"] += len(scope["facts"])
            unit_nodes.append({"n": n, "title": title, "id": unit_id, "series": letter,
                               "contentScore": content})
        book_row.update({"unitsFound": len(units), "unitsShipped": shipped, "unitsHeld": held,
                         "status": "ok" if shipped else "no-units"})
        report["books"].append(book_row)
        report["totals"]["books"] += 1
        if shipped:
            report["totals"]["booksWithUnits"] += 1
        if info.get("textSource") == "ocr":
            report["totals"]["booksOcr"] += 1
        print(f"[ok] {grade_id}/{subject_id}: {book['term']} — source={info.get('textSource')} "
              f"ocr={info.get('ocrPages', 0)}p units={len(units)} shipped={shipped} held={held}",
              file=sys.stderr)
        if not unit_nodes:
            continue
        grades.setdefault(grade_id, {"id": grade_id, "title": book["grade"], "subjects": {}}) \
            .setdefault("subjects", {}).setdefault(subject_id, {"id": subject_id, "title": book["subject"], "books": []}) \
            ["books"].append({
                "term": term, "title": book["subject"], "role": role_of(book["subject"]),
                "url": book["link"], "units": unit_nodes,
                "unitsSource": "moe-fulltext" if info.get("textSource") == "pdftext" else "moe-ocr",
            })

    out = {"schemaVersion": 2,
           "generatedFrom": "MOE electronic library — student books (text + OCR)",
           "grades": []}
    for grade in grades.values():
        grade["subjects"] = sorted(grade["subjects"].values(), key=lambda s: s["id"])
        out["grades"].append(grade)
    out["grades"].sort(key=lambda g: g["id"])
    with open(os.path.join(args.out, "map.json"), "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=1)

    report["totals"] = dict(report["totals"])
    report["elapsedSeconds"] = round(time.time() - started, 1)
    with open(args.report, "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=1)
    print(json.dumps({"totals": report["totals"], "elapsed": report["elapsedSeconds"]},
                     ensure_ascii=False))


if __name__ == "__main__":
    main()
