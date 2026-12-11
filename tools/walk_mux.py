#!/usr/bin/env python3
"""إثبات الدمج الداخلي على الإموليتور: بيثبّت حزمة الاختبار ويشغّل
اختبار MuxTracksMergeTest اللي بيدمج صورة منفصلة وصوت منفصل بدالة
التطبيق نفسها (MediaMuxer) ويقرا الملف الناتج. مافيش يوتيوب ولا شبكة.

السكربت بيتشغّل كسطر واحد في الـworkflow، فكل المنطق جواه: الـemulator
runner بينفّذ كل سطر لوحده، وده اللي كان بيكسر بلوك if متعدد السطور.
"""

import argparse
import os
import subprocess


def sh(cmd, timeout=300):
    try:
        p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
        return ((p.stdout or "") + (p.stderr or "")).strip()
    except subprocess.TimeoutExpired:
        return "TIMEOUT: " + cmd


def find_apks(root):
    found = []
    for base, _dirs, files in os.walk(root):
        for name in files:
            if name.endswith(".apk"):
                found.append(os.path.join(base, name))
    return found


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="walk-output")
    ap.add_argument("--test-dir", default="walk-apk-test")
    ap.add_argument("--package", default="com.aistudio.rafiqaltalib.app.tlzqbp")
    ap.add_argument("--runner-class", default="com.hawas.study.rafid.worker.MuxTracksMergeTest")
    args = ap.parse_args()

    os.makedirs(args.out, exist_ok=True)
    lines = []

    def log(msg):
        lines.append(str(msg))
        print(msg, flush=True)
        with open(os.path.join(args.out, "mux-test.txt"), "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")

    apks = find_apks(args.test_dir)
    log("looking in %s -> %s" % (args.test_dir, apks or "nothing"))
    if not apks:
        listing = sh("ls -R %s" % args.test_dir)
        log("directory listing:\n%s" % (listing or "empty"))
        return 0

    test_apk = apks[0]
    log("install: %s" % sh("adb install -r -t %s" % test_apk))
    log("packages: %s" % sh("adb shell pm list packages | grep -i %s" % args.package))

    component = "%s.test/androidx.test.runner.AndroidJUnitRunner" % args.package
    result = sh(
        "adb shell am instrument -w -r -e class %s %s" % (args.runner_class, component),
        timeout=600,
    )
    log("instrument:\n%s" % result)
    ok = "OK (1 test)" in result
    log("VERDICT: %s" % ("PASS" if ok else "FAIL"))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
