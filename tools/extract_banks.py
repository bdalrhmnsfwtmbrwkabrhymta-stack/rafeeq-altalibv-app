#!/usr/bin/env python3
"""يستخرج كل سؤال وكل اختيار وكل تفسير من بنوك الأسئلة في التطبيق إلى ملف نصي للمراجعة."""
import glob, json, os, re, sys

AR = re.compile(r'[\u0600-\u06FF]')


def strings_in(text):
    out, i, n = [], 0, len(text)
    while i < n:
        if text[i] == '"':
            j, buf = i + 1, []
            while j < n:
                if text[j] == '\\':
                    buf.append(text[j:j + 2]); j += 2; continue
                if text[j] == '"':
                    break
                buf.append(text[j]); j += 1
            out.append(''.join(buf)); i = j + 1
        else:
            i += 1
    return out


def balanced_calls(src, name):
    """يرجّع كل استدعاء name(...) بمحتواه المتوازن مع رقم السطر."""
    out = []
    for m in re.finditer(re.escape(name) + r'\(', src):
        start = m.end()
        depth, i, n = 1, start, len(src)
        in_str = False
        while i < n and depth:
            c = src[i]
            if in_str:
                if c == '\\':
                    i += 2; continue
                if c == '"':
                    in_str = False
            elif c == '"':
                in_str = True
            elif c == '(':
                depth += 1
            elif c == ')':
                depth -= 1
                if depth == 0:
                    break
            i += 1
        line = src.count('\n', 0, m.start()) + 1
        out.append((line, src[start:i]))
    return out


FILES = {
    'computer': ("app/src/main/java/com/example/domain/computer/ComputerUnit*.kt", "ComputerQuestion"),
    'placement': ("app/src/main/java/com/example/domain/computer/ComputerPlacementTest.kt", "ComputerPlacementQuestion"),
    'games': ("app/src/main/java/com/app/games/Verified*.kt", "GameQuestion"),
    'gamesbank': ("app/src/main/java/com/app/games/HighSchoolCurriculumBank.kt", "GameQuestion"),
}


def main():
    rows = []
    for kind, (pattern, ctor) in FILES.items():
        for path in sorted(glob.glob(pattern)):
            src = open(path, encoding='utf-8').read()
            for line, body in balanced_calls(src, ctor):
                ss = [s for s in strings_in(body) if AR.search(s) and len(s) > 2]
                if len(ss) < 3:
                    continue
                rows.append({'kind': kind, 'file': os.path.basename(path), 'line': line,
                             'prompt': ss[0], 'options': ss[1:-1], 'explanation': ss[-1]})
    json.dump(rows, open('/tmp/banks_full.json', 'w'), ensure_ascii=False, indent=0)
    from collections import Counter
    print('questions:', len(rows), dict(Counter(r['kind'] for r in rows)))
    print('strings:', sum(1 + len(r['options']) + 1 for r in rows))


if __name__ == '__main__':
    main()
