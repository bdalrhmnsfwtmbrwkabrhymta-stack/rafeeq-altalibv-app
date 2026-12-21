#!/usr/bin/env python3
"""فحص بنيوي سريع لملفات Kotlin: توازن الأقواس والأقواس المربعة والدائرية مع تجاهل النصوص والتعليقات.

مش بديل عن المترجم، لكنه بيمسك الأخطاء الهيكلية (قوس ناقص، نص مش مقفول) قبل بناء كامل.
"""
import sys, pathlib

def check(path):
    src = pathlib.Path(path).read_text(encoding='utf-8')
    stack = []
    i = 0
    n = len(src)
    line = 1
    in_line_comment = False
    in_block_comment = False
    in_string = False
    in_raw = False
    in_char = False
    errors = []
    while i < n:
        c = src[i]
        nxt = src[i + 1] if i + 1 < n else ''
        if c == '\n':
            line += 1
            in_line_comment = False
            i += 1
            continue
        if in_line_comment:
            i += 1
            continue
        if in_block_comment:
            if c == '*' and nxt == '/':
                in_block_comment = False
                i += 2
                continue
            i += 1
            continue
        if in_string:
            if c == '\\':
                i += 2
                continue
            if c == '"':
                in_string = False
            i += 1
            continue
        if in_raw:
            if src[i:i + 3] == '"""':
                in_raw = False
                i += 3
                continue
            i += 1
            continue
        if in_char:
            if c == '\\':
                i += 2
                continue
            if c == "'":
                in_char = False
            i += 1
            continue
        if c == '/' and nxt == '/':
            in_line_comment = True
            i += 2
            continue
        if c == '/' and nxt == '*':
            in_block_comment = True
            i += 2
            continue
        if src[i:i + 3] == '"""':
            in_raw = True
            i += 3
            continue
        if c == '"':
            in_string = True
            i += 1
            continue
        if c == "'":
            in_char = True
            i += 1
            continue
        if c in '([{':
            stack.append((c, line))
        elif c in ')]}':
            if not stack:
                errors.append(f"{path}:{line}: قوس مقفول بدون فتح {c}")
            else:
                o, ol = stack.pop()
                pairs = {'(': ')', '[': ']', '{': '}'}
                if pairs[o] != c:
                    errors.append(f"{path}:{line}: عدم تطابق {o} (سطر {ol}) مع {c}")
        i += 1
    if in_string or in_raw or in_char:
        errors.append(f"{path}: نص غير مقفول في آخر الملف")
    for o, ol in stack:
        errors.append(f"{path}:{ol}: قوس مفتوح بدون قفل {o}")
    return errors

if __name__ == '__main__':
    files = sys.argv[1:]
    bad = []
    for f in files:
        bad += check(f)
    print("\n".join(bad) if bad else f"OK: {len(files)} ملف بدون أخطاء بنيوية")
    sys.exit(1 if bad else 0)
