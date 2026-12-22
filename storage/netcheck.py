#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""بيطبع أرقام الشبكة اللي محتاجها في صفحة الراوتر (مفيش أي تغيير على أي حاجة).

    python3 ~/rafiq-server/netcheck.py
"""
import json
import socket
import subprocess
import urllib.request


def local_ip():
    """IP اللابتوب في شبكة البيت — من غير ما نبعت أي بيانات."""
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        sock.connect(("192.168.1.1", 9))       # مفيش حزمة بتتبعت فعلاً
        return sock.getsockname()[0]
    except OSError:
        return ""
    finally:
        sock.close()


def default_gateway():
    try:
        with open("/proc/net/route", encoding="utf-8") as handle:
            for line in handle.readlines()[1:]:
                parts = line.split()
                if len(parts) > 2 and parts[1] == "00000000":
                    raw = int(parts[2], 16)
                    return "%d.%d.%d.%d" % (raw & 0xFF, (raw >> 8) & 0xFF,
                                            (raw >> 16) & 0xFF, (raw >> 24) & 0xFF)
    except OSError:
        pass
    return ""


def public_ip():
    for url in ("https://api.ipify.org?format=json", "https://ifconfig.me/all.json"):
        try:
            with urllib.request.urlopen(url, timeout=8) as response:
                data = json.loads(response.read().decode())
            return data.get("ip") or ""
        except Exception:  # noqa: BLE001
            continue
    return ""


def listening_ports():
    try:
        out = subprocess.run(["ss", "-lntu"], capture_output=True, text=True, timeout=8).stdout
    except Exception:  # noqa: BLE001
        return []
    found = []
    for line in out.splitlines()[1:]:
        parts = line.split()
        if len(parts) < 5:
            continue
        local = parts[4]
        port = local.rsplit(":", 1)[-1]
        if port in ("7880", "7881", "8088") or port.isdigit() and 50000 <= int(port) <= 50100:
            found.append("%s %s" % (parts[0], local))
    return found


def main():
    ip = local_ip()
    gateway = default_gateway()
    public = public_ip()
    print("== أرقام الشبكة ==")
    print("IP اللابتوب في البيت:  %s" % (ip or "مش معروف"))
    print("IP الراوتر:             %s" % (gateway or "مش معروف"))
    print("IP النت من بره:         %s" % (public or "مش قادر أتأكد"))
    if ip.startswith("100.64.") or ip.startswith("10.0."):
        print("ملاحظة: عنوانك الداخلي شكله شبكة مزوّد (CGNAT) — ممكن فتح البورتات ما يشتغلش.")
    if public.startswith("100.64.") or public.startswith("10."):
        print("ملاحظة: الـIP اللي بيتشوفه النت داخلي = CGNAT. فتح البورتات غالبًا مش هيفيد.")
    ports = listening_ports()
    print("\n== بورتات السيرفر شغالة ==")
    print("\n".join(ports) if ports else "مفيش بورت من بتوع متعلم شغال دلوقتي (طبيعي لو LiveKit مش متثبت).")
    print("\n== اللي هتحتاجه في صفحة الراوتر ==")
    print("  TCP 7880 و TCP 7881 و UDP 50000-50100 → توجّههم لـ %s" % (ip or "IP اللابتوب"))
    print("  التفاصيل خطوة بخطوة في: ~/rafiq-server/ROUTER-PORTS.md")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
