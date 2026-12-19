#!/usr/bin/env python3
"""فحص سريع لسكربتات المشي قبل ما نشغّل الإموليتور:
1) كل ملف بيتقرا كـPython سليم.
2) مفيش دالة بتنادي دالة مش معرّفة ولا مستوردة — ده اللي خلّى مشي
   الدفعات يقع مرتين بـNameError بعد ما الإموليتور كان فتح أصلاً.

بيتشاف في ثواني بدل ما نضيّع دورة كاملة (بناء + إموليتور) على غلطة اسم.
"""

import ast
import builtins
import glob
import sys


def defined_names(tree):
    names = set()
    for node in ast.walk(tree):
        if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef)):
            names.add(node.name)
        elif isinstance(node, ast.Name) and isinstance(node.ctx, ast.Store):
            names.add(node.id)
        elif isinstance(node, (ast.Import, ast.ImportFrom)):
            for alias in node.names:
                names.add((alias.asname or alias.name).split(".")[0])
        elif isinstance(node, ast.arg):
            names.add(node.arg)
        elif isinstance(node, ast.ExceptHandler) and node.name:
            names.add(node.name)
    return names


def check(path):
    problems = []
    try:
        tree = ast.parse(open(path, encoding="utf-8").read(), filename=path)
    except SyntaxError as e:
        return ["%s: syntax error line %s: %s" % (path, e.lineno, e.msg)]
    known = defined_names(tree) | set(dir(builtins))
    for node in ast.walk(tree):
        if isinstance(node, ast.Call) and isinstance(node.func, ast.Name):
            name = node.func.id
            if name not in known:
                problems.append("%s:%d calls undefined name %r" % (path, node.lineno, name))
    return problems


def main():
    problems = []
    for path in sorted(glob.glob("tools/walk_*.py")):
        problems.extend(check(path))
    if problems:
        for p in problems:
            print(p)
        print("WALK CHECK: FAIL (%d problem(s))" % len(problems))
        return 1
    print("WALK CHECK: OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
