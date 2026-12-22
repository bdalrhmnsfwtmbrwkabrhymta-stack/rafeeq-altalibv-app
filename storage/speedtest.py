#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""قياس سرعة النت من/إلى اللابتوب — بيشتغل على اللابتوب نفسه.

    curl -fsSL <raw>/storage/speedtest.py | python3

بيقيس:
  ١) سرعة الخط نفسها (تنزيل ورفع) عن طريق Cloudflare Speed.
  ٢) المسار الحقيقي اللي التطبيق هيستخدمه: رفع وتنزيل ملفات من الرابط العام
     (Tailscale Funnel) — يعني بيمر على نفس الطريق اللي الطالب هيمر عليه.
مبيطبعش أي سر — بيقرا التوكن من ~/rafiq-server/token.
"""

import json
import os
import time
import urllib.error
import urllib.request

PUBLIC = os.environ.get("RAFIQ_PUBLIC", "https://2009.tail8bfb3b.ts.net").rstrip("/")
HOME = os.environ.get("RAFIQ_HOME_DIR") or os.path.expanduser("~")
TOKEN_FILE = os.path.join(HOME, "rafiq-server", "token")
CLOUDFLARE = "https://speed.cloudflare.com"
SIZES = [("٥ ميجا", 5 * 1024 * 1024), ("٢٠ ميجا", 20 * 1024 * 1024)]
RUNS = 3


def token():
    try:
        with open(TOKEN_FILE, "r", encoding="utf-8") as handle:
            return handle.read().strip()
    except OSError:
        return ""


TOKEN = token()


def mbit(bytes_count, seconds):
    if seconds <= 0:
        return 0.0
    return (bytes_count * 8) / seconds / 1_000_000


UA = "Mozilla/5.0 (X11; Linux x86_64) rafiq-speedtest/1.0"


def download(url, expected=None, headers=None, chunk=256 * 1024, timeout=120):
    hdrs = {"User-Agent": UA}
    hdrs.update(headers or {})
    request = urllib.request.Request(url, headers=hdrs)
    started = time.perf_counter()
    total = 0
    with urllib.request.urlopen(request, timeout=timeout) as response:
        while True:
            block = response.read(chunk)
            if not block:
                break
            total += len(block)
    return total, time.perf_counter() - started


def upload(url, size, headers=None, timeout=180):
    blob = b"\0" * size
    hdrs = {"Content-Type": "application/octet-stream", "User-Agent": UA}
    hdrs.update(headers or {})
    request = urllib.request.Request(url, data=blob, headers=hdrs, method="POST")
    started = time.perf_counter()
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            response.read()
    except urllib.error.HTTPError as error:
        if error.code >= 400:
            raise
    return size, time.perf_counter() - started


def put(url, size, headers, timeout=180):
    blob = b"\0" * size
    hdrs = {"User-Agent": UA}
    hdrs.update(headers or {})
    request = urllib.request.Request(url, data=blob, headers=hdrs, method="PUT")
    started = time.perf_counter()
    with urllib.request.urlopen(request, timeout=timeout) as response:
        response.read()
    return size, time.perf_counter() - started


def average(values):
    return sum(values) / len(values) if values else 0.0


def bench(label, fn, sizes=SIZES, runs=RUNS):
    print("\n== %s ==" % label)
    per_size = {}
    for name, size in sizes:
        speeds = []
        for attempt in range(runs):
            try:
                sent, seconds = fn(size)
            except Exception as error:  # noqa: BLE001
                print("  %s محاولة %d: فشل (%s)" % (name, attempt + 1, type(error).__name__))
                continue
            speed = mbit(sent, seconds)
            speeds.append(speed)
            print("  %s محاولة %d: %6.2f ميجابت/ث  (%.2f ميجا/ث) في %.2f ثانية"
                  % (name, attempt + 1, speed, speed / 8, seconds))
        if speeds:
            per_size[name] = average(speeds)
    for name, value in per_size.items():
        print("  متوسط %s: %.2f ميجابت/ث" % (name, value))
    return per_size


def main():
    print("قياس سرعة النت — %s" % time.strftime("%Y-%m-%d %H:%M:%S"))
    print("الرابط العام: %s" % PUBLIC)

    line_down = bench("الخط — تنزيل (Cloudflare)", lambda size: download(
        "%s/__down?bytes=%d" % (CLOUDFLARE, size)))
    line_up = bench("الخط — رفع (Cloudflare)", lambda size: upload(
        "%s/__up" % CLOUDFLARE, size))

    funnel_down = funnel_up = {}
    if TOKEN:
        headers = {"X-Token": TOKEN}
        stamp = int(time.time())
        funnel_up = bench("المسار الحقيقي — رفع للرابط العام", lambda size: put(
            "%s/f/_speedtest/up-%d-%d.bin" % (PUBLIC, stamp, size), size, headers))
        funnel_down = bench("المسار الحقيقي — تنزيل من الرابط العام", lambda size: download(
            "%s/f/_speedtest/up-%d-%d.bin?token=%s" % (PUBLIC, stamp, size, TOKEN), headers=headers),
            runs=1)
        # تنظيف
        for _name, size in SIZES:
            try:
                cleanup_headers = dict(headers)
                cleanup_headers["User-Agent"] = UA
                request = urllib.request.Request(
                    "%s/f/_speedtest/up-%d-%d.bin" % (PUBLIC, stamp, size),
                    headers=cleanup_headers, method="DELETE")
                urllib.request.urlopen(request, timeout=30).read()
            except Exception:  # noqa: BLE001
                pass
    else:
        print("\n== المسار الحقيقي ==\n  اتخطى: التوكن مش موجود في ~/rafiq-server/token")

    up_speed = funnel_up.get("٥ ميجا") or line_up.get("٥ ميجا") or 0.0
    print("\n== الخلاصة ==")
    print("  رفع الخط:            %.2f ميجابت/ث" % (line_up.get("٥ ميجا", 0.0) or 0.0))
    print("  تنزيل الخط:          %.2f ميجابت/ث" % (line_down.get("٥ ميجا", 0.0) or 0.0))
    if funnel_up:
        print("  رفع على المسار:      %.2f ميجابت/ث" % (funnel_up.get("٥ ميجا", 0.0) or 0.0))
        print("  تنزيل على المسار:    %.2f ميجابت/ث" % (funnel_down.get("٥ ميجا", 0.0) or 0.0))
    if up_speed:
        calls = int((up_speed * 1000 / 80) * 0.6)
        print("  مكالمات relayed متزامنة مقدّرة (٨٠ كيلوبت للمكالمة، ٦٠٪ استخدام): %d" % calls)
        per_minute = up_speed * 1_000_000 / 8 * 60 / 1_000_000
        print("  رفع بالدقيقة: %.0f ميجا (يعني ملف ٢٠ ميجا بيرفع في %.1f ثانية)"
              % (per_minute, 20 / (per_minute / 60) if per_minute else 0))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
