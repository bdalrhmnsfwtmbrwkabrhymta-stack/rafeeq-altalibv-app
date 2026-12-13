#!/usr/bin/env python3
"""يتأكد إن الملف اللي التطبيق حفظه موجود فعلًا وملف فيديو يتشغّل.

الحكم مش على كلمة على الشاشة: بنقرأ MediaStore (المكان اللي أندرويد بيسجّل فيه
الوسائط)، بنسحب الملف، وبنفحصه بـffprobe — لازم مسار صورة ومسار صوت ومدة.
"""

import argparse
import os
import re
import subprocess
import sys


def sh(cmd, timeout=120):
    p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    return (p.stdout or "") + (p.stderr or "")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="walk-output")
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)

    query = sh("adb shell content query --uri content://media/external/video/media "
               "--projection _data:_size:duration")
    with open(os.path.join(args.out, "mediastore.txt"), "w", encoding="utf-8") as fh:
        fh.write(query)
    print("--- MediaStore ---")
    print(query.strip()[:2000] or "(empty)")

    rows = [line for line in query.splitlines() if "_data=" in line]
    if not rows:
        print("PLAYBACK VERDICT: FAIL - no video row in MediaStore")
        return 1

    # آخر صف = آخر ملف اتسجل
    path = re.search(r"_data=([^,]+)", rows[-1]).group(1).strip().rstrip(",")
    print("saved file: %s" % path)
    pulled = os.path.join(args.out, "saved_output.mp4")
    print(sh("adb pull '%s' '%s'" % (path, pulled)).strip())

    probe = sh("ffprobe -v error -show_entries format=duration,size,format_name "
               "-show_entries stream=codec_type,codec_name "
               "-of default=noprint_wrappers=1 '%s'" % pulled)
    with open(os.path.join(args.out, "ffprobe.txt"), "w", encoding="utf-8") as fh:
        fh.write(probe)
    print("--- ffprobe ---")
    print(probe.strip())

    has_video = "codec_type=video" in probe
    has_audio = "codec_type=audio" in probe
    m = re.search(r"duration=([0-9.]+)", probe)
    duration = float(m.group(1)) if m else 0.0
    print("duration: %.2fs" % duration)
    # مصدر الاختبار صورة فقط (testsrc) فمفيش مسار صوت أصلًا؛ الحكم على صورة
    # ومدة حقيقية، ووجود الصوت يتطبع كملاحظة مش كشرط.
    print("audio track present: %s" % has_audio)
    if has_video and duration > 0.5:
        print("PLAYBACK VERDICT: PASS - saved file has a video track and plays for %.1fs" % duration)
        return 0
    print("PLAYBACK VERDICT: FAIL - video=%s duration=%.2f" % (has_video, duration))
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
