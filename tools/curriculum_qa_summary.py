#!/usr/bin/env python3
"""يطبع ملخص qa_report.json اللي بيطلع من build_curriculum.py."""
import json
import sys

path = sys.argv[1] if len(sys.argv) > 1 else "build/curriculum/qa_report.json"
qa = json.load(open(path, encoding="utf-8"))
print("stats:", qa.get("stats"))
units = qa.get("units", [])
print("units:", len(units), "withText:", qa.get("unitsWithText"), "garbled:", qa.get("unitsGarbled"))
for u in units:
    print(
        u["unitId"],
        "vocab", u["vocabulary"],
        "rules", u["rules"],
        "facts", u["facts"],
        "excerpt", u["excerptChars"],
        "quality", u["textQuality"],
        "review", u["reviewNeeded"],
    )
