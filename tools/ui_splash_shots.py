#!/usr/bin/env python3
"""تصوير لحظة الإقلاع: شاشة نظام أندرويد 12+ وبعدها شاشة التطبيق.

الهدف مش إننا نقول "اشتغلت": الهدف إننا نطلع صور حقيقية من الإيموليتر نقدر
نشوفها بالعين، ومعاها أرقام البكسل اللي تثبت إن ما فيش فلاش أبيض قبل الصورة.

الطريقة:
  1. screenrecord في الخلفية، وبعده إطلاق التطبيق، وبعده سحب الفيديو وتفكيكه لإطارات.
  2. لو الإيموليتر مش بيدعم screenrecord، بنمسك إطارات بـ screencap في حلقة سريعة.
  3. كل إطار بنقرا لونه (ركن الشاشة + النص) بـ ffmpeg من غير أي مكتبة صور.

الاستخدام:
    python3 tools/ui_splash_shots.py --package com.aistudio.rafiqaltalib.app.tlzqbp --out splash-output
"""
import argparse
import os
import shutil
import subprocess
import time


def sh(cmd, timeout=180):
    p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    return p.returncode, (p.stdout or "") + (p.stderr or "")


def adb(*args, timeout=180):
    return sh("adb " + " ".join(args), timeout=timeout)


def raw_pixel(path, x, y, w=1, h=1):
    """لون بكسل واحد (أو متوسط مساحة) من صورة، بـ ffmpeg، من غير مكتبات صور."""
    cmd = (
        'ffmpeg -v error -i "%s" -vf "crop=%d:%d:%d:%d,scale=1:1" -f rawvideo -pix_fmt rgb24 -'
        % (path, w, h, x, y)
    )
    p = subprocess.run(cmd, shell=True, capture_output=True)
    data = p.stdout or b""
    if len(data) < 3:
        return None
    return (data[0], data[1], data[2])


def img_size(path):
    p = subprocess.run(
        'ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0 "%s"' % path,
        shell=True, capture_output=True, text=True,
    )
    try:
        w, h = (p.stdout or "").strip().split(",")[:2]
        return int(w), int(h)
    except Exception:
        return None, None


def near(a, b, tol=12):
    if a is None or b is None:
        return False
    return all(abs(a[i] - b[i]) <= tol for i in range(3))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", required=True)
    ap.add_argument("--out", default="splash-output")
    ap.add_argument("--api-level", default=os.environ.get("SPLASH_API_LEVEL", "?"))
    ap.add_argument("--edge-hex", default="0D0D14", help="لون حرف الصورة المتوقع")
    args = ap.parse_args()

    out = args.out
    os.makedirs(out, exist_ok=True)
    frames_dir = os.path.join(out, "frames")
    os.makedirs(frames_dir, exist_ok=True)
    pkg = args.package
    edge = tuple(int(args.edge_hex[i:i + 2], 16) for i in (0, 2, 4))

    lines = []
    def log(msg):
        print(msg)
        lines.append(msg)

    rc, api = adb("shell getprop ro.build.version.sdk")
    log("# تصوير لحظة الإقلاع — API %s (الطلب: %s)" % ((api or "").strip(), args.api_level))
    log("")

    adb("shell", "am", "force-stop", pkg)
    adb("shell", "rm", "-f", "/sdcard/launch.mp4")
    time.sleep(1.0)

    # 1) فيديو للشاشة كلها من أول لحظة
    sh('adb shell "screenrecord --time-limit 10 --bit-rate 8000000 /sdcard/launch.mp4" >/dev/null 2>&1 &', timeout=15)
    time.sleep(0.7)
    adb("shell", "am", "start", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-p", pkg)
    launch_ts = time.time()

    # 2) إطارات ثابتة كخطة بديلة (screencap أسرع من الفيديو في بعض الإيموليترات)
    stills = []
    for i in range(14):
        path = os.path.join(out, "still_%02d.png" % i)
        sh("adb exec-out screencap -p > %s" % path, timeout=40)
        if os.path.exists(path) and os.path.getsize(path) > 1000:
            stills.append((round(time.time() - launch_ts, 2), path))
        else:
            if os.path.exists(path):
                os.remove(path)
        time.sleep(0.15)

    time.sleep(5.0)
    sh("adb shell pkill -INT screenrecord", timeout=30)
    time.sleep(1.5)
    adb("pull", "/sdcard/launch.mp4", os.path.join(out, "launch.mp4"), timeout=90)

    mp4 = os.path.join(out, "launch.mp4")
    frames = []
    if os.path.exists(mp4) and os.path.getsize(mp4) > 10000 and shutil.which("ffmpeg"):
        sh('ffmpeg -v error -y -i "%s" -vf fps=25 "%s/f_%%03d.png"' % (mp4, frames_dir), timeout=300)
        for name in sorted(os.listdir(frames_dir)):
            if name.endswith(".png"):
                frames.append(os.path.join(frames_dir, name))
    log("إطارات الفيديو: %d، صور screencap: %d" % (len(frames), len(stills)))
    log("")

    # 3) تحليل: أول إطار، أول إطار فيه الصورة، وهل في فلاش أبيض
    sample = frames[:1] + frames[:40]
    rows = []
    for path in frames:
        w, h = img_size(path)
        if not w:
            continue
        corner = raw_pixel(path, 2, 2, 4, 4)
        center = raw_pixel(path, w // 2 - 20, int(h * 0.45), 40, 40)
        rows.append((os.path.basename(path), corner, center))
        if len(rows) >= 40:
            break

    white_first = False
    if rows:
        first = rows[0]
        white_first = first[1] is not None and all(c > 235 for c in first[1])
        log("أول إطار: %s — لون الركن %s — لون الوسط %s" % (first[0], first[1], first[2]))
        log("الركن مطابق للون حرف الصورة (%s): %s" % (args.edge_hex, "أيوه" if near(first[1], edge, 16) else "لأ"))
        log("فلاش أبيض قبل الصورة: %s" % ("أيوه — ده عيب" if white_first else "لأ"))

    # الصور اللي بنبعتبرها المهمة
    picks = []
    if frames:
        picks.append(("splash_01_system_first_frame.png", frames[0]))
        # أول إطار مختلف عن الأول بوضوح = أول لحظة ظهرت فيها صورة التطبيق
        base = rows[0][2] if rows else None
        for (name, corner, center) in rows[1:]:
            if base and center and sum(abs(center[i] - base[i]) for i in range(3)) > 40:
                picks.append(("splash_02_app_frame.png", os.path.join(frames_dir, name)))
                break
        picks.append(("splash_03_late_frame.png", frames[-1]))
    for name, src in picks:
        try:
            shutil.copyfile(src, os.path.join(out, name))
        except Exception as e:
            log("تعذّر نسخ %s: %s" % (src, e))

    for ts, path in stills[:6]:
        try:
            shutil.copyfile(path, os.path.join(out, "splash_still_%s.png" % str(ts).replace(".", "_")))
        except Exception:
            pass

    log("")
    log("الصور المحفوظة: " + ", ".join(sorted(n for n in os.listdir(out) if n.endswith(".png") and n.startswith("splash_"))))
    with open(os.path.join(out, "splash-report.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    print("done")


if __name__ == "__main__":
    main()
