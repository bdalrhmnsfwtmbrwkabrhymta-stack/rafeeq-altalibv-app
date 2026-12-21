#!/usr/bin/env python3
"""اختبار جودة توليد أسئلة الألعاب لكل صف × مادة × نوع مرحلة.

لكل وحدة في خريطة المنهج:
  - يبني نفس أمر التوليد اللي التطبيق بيستخدمه.
  - يولّد الأسئلة (Gemini REST) — أو يبني الأمر فقط مع --dry-run.
  - يمرّر نفس الفحص الحتمي اللي في التطبيق + مدقق مستقل.
  - يطلع تقرير لكل صف: نسبة القبول، التكرار، الأخطاء الشائعة.

حد النجاح: نسبة قبول ≥ 95% لكل صف (--min-pass).

الاستخدام:
  GEMINI_API_KEY=... python tools/qa_games.py --map app/src/main/assets/curriculum/map.json --out build/qa
  python tools/qa_games.py --dry-run --limit 6
"""
import argparse, json, os, re, sys, unicodedata, urllib.request, collections

BANDS = {
    "prep": dict(max_prompt=12, max_option=3, recall=.6, understand=.3, apply=.1, hint=True),
    "sec": dict(max_prompt=22, max_option=4, recall=.3, understand=.4, apply=.3, hint=False),
}
STAGES = [
    ("VOCAB", "تمهيد ومفردات", "vocab", 6, False),
    ("GRAMMAR", "قواعد ومفاهيم", "grammar", 7, False),
    ("READING", "قراءة واستنتاج", "reading", 7, False),
    ("TIMED_MIX", "تحدي الوقت", "mixed", 8, False),
    ("BOSS", "الزعيم", "boss", 5, True),
]
BANNED = ["كل ما سبق", "جميع ما سبق", "لا شيء مما سبق", "كل مما يلي", "لا أعرف",
          "كما ذكرنا", "في الفيديو", "حسب ما ورد", "http://", "https://"]


def norm(text):
    text = unicodedata.normalize("NFKD", text.lower())
    text = re.sub(r"[\u0640]", "", text)
    text = re.sub(r"[^\w\u0600-\u06FF]+", " ", text)
    return re.sub(r"\s+", " ", text).strip()


def words(text):
    return len([w for w in re.split(r"\s+", text.strip()) if w])


def band_for(grade_id):
    return BANDS["prep"] if grade_id.startswith("prep") else BANDS["sec"]


def load_scope(root, unit_id):
    path = os.path.join(root, "units", unit_id + ".json")
    if os.path.exists(path):
        return json.load(open(path, encoding="utf-8"))
    return {"unitId": unit_id, "vocabulary": [], "rules": [], "facts": [], "objectives": []}


def scope_lines(scope, band):
    out = []
    for i, o in enumerate(scope.get("objectives", [])):
        out.append(f"obj:{i} — هدف: {o}")
    for i, v in enumerate(scope.get("vocabulary", [])):
        out.append(f"voc:{i} — {v['term']} = {v.get('meaning','')}" if band["hint"] else f"voc:{i} — {v['term']}")
    for i, r in enumerate(scope.get("rules", [])):
        out.append(f"rule:{i} — {r['title']}: {r.get('body','')}")
    for i, f in enumerate(scope.get("facts", [])):
        out.append(f"fact:{i} — {f}")
    sentences = scope.get("sentences") or []
    if sentences:
        out.append("جمل نص الوحدة (sourceRef لازم يكون واحد منها):")
        for i, sentence in enumerate(sentences[:40]):
            out.append(f"text:{i} — {sentence[:200]}")
    elif scope.get("textExcerpt"):
        out.append("text:0 — مقتطف من نص الوحدة:")
        out.append(scope["textExcerpt"][:2500])
    return out


def scope_refs(scope):
    refs = {f"obj:{i}" for i in range(len(scope.get('objectives') or []))}
    refs |= {f"voc:{i}" for i in range(len(scope.get('vocabulary') or []))}
    refs |= {f"rule:{i}" for i in range(len(scope.get('rules') or []))}
    refs |= {f"fact:{i}" for i in range(len(scope.get('facts') or []))}
    sentences = scope.get("sentences") or []
    if sentences:
        refs |= {f"text:{i}" for i in range(len(sentences))}
    elif scope.get("textExcerpt"):
        refs.add("text:0")
    return refs


def evidence_for(scope, ref):
    sentences = scope.get("sentences") or []
    if ref.startswith("text:"):
        i = int(ref.split(":")[1] or -1)
        if 0 <= i < len(sentences):
            return sentences[i]
        return (scope.get("textExcerpt") or "")[:300] if i == 0 and not sentences else ""
    for key, field in (("voc:", "vocabulary"), ("rule:", "rules"), ("fact:", "facts"), ("obj:", "objectives")):
        if ref.startswith(key):
            i = int(ref.split(":")[1] or -1)
            items = scope.get(field) or []
            if 0 <= i < len(items):
                item = items[i]
                if isinstance(item, dict):
                    return item.get("evidence") or item.get("body") or item.get("term") or item.get("text") or ""
                return str(item)
    return ""


def build_prompt(unit, scope, stage, band):
    _, title_ar, skill, count, boss = stage
    lines = [
        f"الصف: {unit['gradeTitle']} — المادة: {unit['subjectTitle']} — الوحدة: {unit['number']} «{unit['title']}»",
        f"نوع المرحلة: {title_ar} (المهارة: {skill})",
        f"عدد الأسئلة: {count}",
        "نطاق الوحدة (المصدر الوحيد المسموح):",
        *scope_lines(scope, band),
        f"قواعد الطول: السؤال ≤ {band['max_prompt']} كلمة، الاختيار ≤ {band['max_option']} كلمة.",
        "رجّع JSON: {\"questions\":[{\"prompt\":\"\",\"options\":[\"\",\"\",\"\"],\"correctIndex\":0,"
        "\"explanation\":\"\",\"skill\":\"\",\"difficulty\":\"\",\"sourceRef\":\"voc:0\",\"isBoss\":false}]}",
        "sourceRef لازم يكون مرجع من اللي فوق.",
    ]
    return "\n".join(lines)


def qc(item, band, refs, subject_id, scope=None):
    reasons = []
    opts = item.get("options") or []
    if len(opts) != 3:
        reasons.append(f"options={len(opts)}")
    if len({norm(o) for o in opts}) != len(opts):
        reasons.append("اختيارات مكررة")
    if item.get("correctIndex") not in (0, 1, 2):
        reasons.append("correctIndex خارج المدى")
    if not item.get("prompt", "").strip():
        reasons.append("سؤال فاضي")
    if not item.get("explanation", "").strip():
        reasons.append("مفيش تفسير")
    if words(item.get("prompt", "")) > band["max_prompt"]:
        reasons.append("سؤال طويل")
    if any(words(o) > band["max_option"] for o in opts):
        reasons.append("اختيار طويل")
    hay = (item.get("prompt", "") + " " + " ".join(opts)).lower()
    for phrase in BANNED:
        if phrase in hay:
            reasons.append(f"ممنوع: {phrase}")
            break
    ref = item.get("sourceRef", "")
    if not ref:
        reasons.append("مفيش sourceRef")
    elif refs and ref not in refs:
        reasons.append("sourceRef مش من النطاق")
    elif scope is not None and not evidence_for(scope, ref):
        reasons.append("المرجع مش ليه نص")
    evidence = evidence_for(scope, ref) if (scope is not None and ref) else ""
    if item.get("skill") == "vocab" and evidence:
        answer = (item.get("options") or [""])[item.get("correctIndex", 0)] if item.get("options") else ""
        if answer and norm(answer) not in norm(evidence):
            reasons.append("إجابة المفردات مش في النص")
    correct = opts[item.get("correctIndex", 0)] if opts and item.get("correctIndex") in (0, 1, 2) else ""
    others = [o for i, o in enumerate(opts) if i != item.get("correctIndex")]
    if others and len(correct) > max(len(o) for o in others) * 2 and len(correct) - max(len(o) for o in others) > 14:
        reasons.append("الإجابة أطول بفارق")
    if re.search(r"[0-9٠-٩]", item.get("prompt", "")) and subject_id in ("MATH", "PHYSICS", "CHEMISTRY"):
        if norm(correct) not in norm(item.get("explanation", "")):
            reasons.append("رقمي بدون تحقق في التفسير")
    return reasons


def verify_prompt(items, scope, band):
    lines = ["أنت مدقق مستقل. حل كل سؤال من نطاق الوحدة فقط، وبعدها احكم على كل اختيار.",
             "نطاق الوحدة:", *scope_lines(scope, band), "", "الأسئلة (مفتاح الإجابة مخفي عنك):"]
    for idx, item in enumerate(items):
        lines.append(f"id=q{idx}")
        lines.append("Q: " + item.get("prompt", ""))
        for i, o in enumerate(item.get("options") or []):
            lines.append(f"  [{i}] {o}")
    lines += ["", "لكل سؤال رجّع id و chosenIndex و optionVerdicts (3 قيم good/weak/bad) و reason.",
              "لو السؤال غامض أو مش من النطاق حط chosenIndex = -1.",
              '{"results":[{"id":"q0","chosenIndex":1,"optionVerdicts":["bad","good","bad"],"reason":""}]}']
    return "\n".join(lines)


def verify_keeps(items, results):
    by = {r.get("id"): r for r in results}
    kept = []
    for idx, item in enumerate(items):
        v = by.get(f"q{idx}")
        if not v:
            continue
        key = item.get("correctIndex")
        verdicts = v.get("optionVerdicts") or []
        if v.get("chosenIndex") == key and len(verdicts) == 3 and verdicts[key] == "good" \
           and all(x == "bad" for i, x in enumerate(verdicts) if i != key):
            kept.append(item)
    return kept


def gemini(prompt, api_key, model="gemini-3-flash", temperature=0.6):
    body = json.dumps({
        "contents": [{"parts": [{"text": prompt}]}],
        "generationConfig": {"temperature": temperature, "responseMimeType": "application/json"},
    }).encode()
    req = urllib.request.Request(
        f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={api_key}",
        data=body, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=120) as r:
        payload = json.load(r)
    raw = payload["candidates"][0]["content"]["parts"][0]["text"]
    return json.loads(raw[raw.find("{"): raw.rfind("}") + 1])


def scope_audit(cmap, root, args):
    """يفحص كل وحدة مشحونة: المحتوى المستخرج، صحة المراجع، وتغطية الوحدات لكل كتاب."""
    os.makedirs(args.out, exist_ok=True)
    report = {"mode": "scope-audit", "map": args.map, "grades": {}}
    ok_all = True
    for grade in cmap.get("grades", []):
        gid = grade["id"]
        row = {"units": 0, "unitsWithFacts": 0, "unitsWithVocab": 0, "unitsWithRules": 0,
               "unitsThin": 0, "orphanRefs": 0, "badScopes": 0, "books": 0,
               "vocab": 0, "rules": 0, "facts": 0, "failures": []}
        for subject in grade.get("subjects", []):
            for book in subject.get("books", []):
                row["books"] += 1
                for node in book.get("units", []):
                    unit_id = node.get("id")
                    scope = load_scope(root, unit_id)
                    row["units"] += 1
                    v, r, f = len(scope.get("vocabulary") or []), len(scope.get("rules") or []), len(scope.get("facts") or [])
                    row["vocab"] += v; row["rules"] += r; row["facts"] += f
                    if f: row["unitsWithFacts"] += 1
                    if v: row["unitsWithVocab"] += 1
                    if r: row["unitsWithRules"] += 1
                    refs = scope_refs(scope)
                    bad = []
                    if not scope.get("unitId"):
                        bad.append("مفيش unitId")
                    if not f:
                        bad.append("facts=0")
                    if not scope.get("sentences"):
                        bad.append("مفيش جمل مفهرسة")
                    for bucket in ("vocabulary", "rules", "facts"):
                        for i, item in enumerate(scope.get(bucket) or []):
                            ref = item.get("ref") if isinstance(item, dict) else ""
                            if not ref:
                                bad.append(f"{bucket}:{i} بلا مرجع")
                            elif ref not in refs:
                                bad.append(f"{bucket}:{i} مرجع مش موجود ({ref})")
                    if v + r + f < 6:
                        row["unitsThin"] += 1
                    row["orphanRefs"] += len([b for b in bad if "مرجع" in b])
                    if bad:
                        row["badScopes"] += 1
                        row["failures"].append({"unit": unit_id, "reasons": bad[:6]})
        total = max(1, row["units"])
        row["passRate"] = round((row["units"] - row["badScopes"]) / total, 4)
        row["meetsThreshold"] = row["passRate"] >= args.min_pass
        ok_all = ok_all and row["meetsThreshold"]
        row["failures"] = row["failures"][:30]
        report["grades"][gid] = row
    with open(os.path.join(args.out, "qa_report.json"), "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=1)
    print(f"{'grade':8} {'units':>5} {'facts>0':>7} {'vocab':>5} {'rules':>5} {'facts':>5} {'bad':>4} {'pass':>7}")
    for gid, g in report["grades"].items():
        print(f"{gid:8} {g['units']:5} {g['unitsWithFacts']:7} {g['vocab']:5} {g['rules']:5} {g['facts']:5} "
              f"{g['badScopes']:4} {g['passRate']*100:6.1f}%")
    print("PASS" if ok_all else "FAIL")
    return 0 if ok_all else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--map", default="app/src/main/assets/curriculum/map.json")
    ap.add_argument("--out", default="build/qa")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--limit", type=int, default=0, help="حد أقصى لعدد الوحدات لكل صف")
    ap.add_argument("--min-pass", type=float, default=0.95)
    ap.add_argument("--model", default="gemini-3-flash")
    ap.add_argument("--scope-audit", action="store_true",
                    help="فحص النطاقات المستخرجة نفسها بدون Gemini (مراجع + محتوى)")
    args = ap.parse_args()

    cmap = json.load(open(args.map, encoding="utf-8"))
    root = os.path.dirname(args.map)
    if args.scope_audit:
        return scope_audit(cmap, root, args)
    api_key = os.environ.get("GEMINI_API_KEY", "")
    if not args.dry_run and not api_key:
        print("GEMINI_API_KEY مطلوب (أو استخدم --dry-run)", file=sys.stderr)
        return 2

    os.makedirs(args.out, exist_ok=True)
    report = {"model": args.model, "dryRun": args.dry_run, "grades": {}}

    for grade in cmap.get("grades", []):
        gid = grade["id"]
        band = band_for(gid)
        stats = collections.Counter()
        failures = []
        units_done = 0
        for subject in grade.get("subjects", []):
            for book in subject.get("books", []):
                if book.get("unitsSource") == "pending":
                    continue
                for unit_node in book.get("units", []):
                    if args.limit and units_done >= args.limit:
                        break
                    unit = {
                        "gradeTitle": grade["title"], "subjectTitle": subject["title"],
                        "subjectId": subject["id"], "number": unit_node["n"], "title": unit_node["title"],
                        "unitId": unit_node.get("id") or f"{gid}_{subject['id'].lower()}_t{book['term']}_u{unit_node['n']}",
                    }
                    scope = load_scope(root, unit["unitId"])
                    if scope.get("textQuality") == "garbled":
                        stats["skipped_garbled"] += 1
                        continue
                    refs = scope_refs(scope)
                    for stage in STAGES:
                        prompt = build_prompt(unit, scope, stage, band)
                        stats["prompts"] += 1
                        if args.dry_run:
                            continue
                        try:
                            data = gemini(prompt, api_key, args.model, 0.6 if not stage[4] else 0.7)
                        except Exception as exc:  # noqa: BLE001
                            stats["gen_errors"] += 1
                            failures.append({"unit": unit["unitId"], "stage": stage[0], "error": str(exc)[:200]})
                            continue
                        items = data.get("questions", []) if isinstance(data, dict) else []
                        stats["generated"] += len(items)
                        verified = []
                        if items:
                            try:
                                vdata = gemini(verify_prompt(items, scope, band), api_key, args.model, 0.0)
                                verified = verify_keeps(items, vdata.get("results", []) if isinstance(vdata, dict) else [])
                                stats["verified"] += len(verified)
                            except Exception as exc:  # noqa: BLE001
                                stats["verify_errors"] += 1
                                failures.append({"unit": unit["unitId"], "stage": stage[0], "verify_error": str(exc)[:160]})
                                verified = []
                        items = verified
                        seen = set()
                        for item in items:
                            reasons = qc(item, band, refs, subject["id"], scope)
                            if norm(item.get("prompt", "")) in seen:
                                reasons.append("مكرر في نفس الدفعة")
                            seen.add(norm(item.get("prompt", "")))
                            if reasons:
                                stats["rejected"] += 1
                                failures.append({"unit": unit["unitId"], "stage": stage[0],
                                                 "prompt": item.get("prompt", "")[:90], "reasons": reasons})
                            else:
                                stats["accepted"] += 1
                    units_done += 1
        total = stats["accepted"] + stats["rejected"]
        pass_rate = (stats["accepted"] / total) if total else 0.0
        report["grades"][gid] = {
            "unitsTested": units_done, "prompts": stats["prompts"], "generated": stats["generated"],
            "accepted": stats["accepted"], "rejected": stats["rejected"], "genErrors": stats["gen_errors"],
            "skippedGarbled": stats["skipped_garbled"],
            "verified": stats["verified"], "verifyErrors": stats["verify_errors"],
            "passRate": round(pass_rate, 4), "meetsThreshold": pass_rate >= args.min_pass or args.dry_run,
            "failures": failures[:40],
        }

    with open(os.path.join(args.out, "qa_report.json"), "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=1)

    print(f"{'grade':8} {'units':>5} {'gen':>5} {'ver':>5} {'ok':>5} {'rej':>5} {'pass':>7}")
    ok = True
    for gid, g in report["grades"].items():
        print(f"{gid:8} {g['unitsTested']:5} {g['generated']:5} {g['verified']:5} {g['accepted']:5} {g['rejected']:5} {g['passRate']*100:6.1f}%")
        ok = ok and g["meetsThreshold"]
    print("PASS" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
