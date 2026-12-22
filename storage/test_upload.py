#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار رفع/تنزيل ملف كبير على سيرفر متعلم — نفس المسار اللي التطبيق هيستخدمه.

    python3 test_upload.py            # ملف ١٥٠ ميجا افتراضيًا
    python3 test_upload.py --mb 300
"""
import argparse
import hashlib
import json
import os
import shutil
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = "/tmp/rafiq-upload"
PORT = 18099
BASE = "http://127.0.0.1:%d" % PORT
TOKEN = "uploadtoken"
results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + (("  |  " + str(detail)) if detail else ""))


def make_file(path, megabytes):
    chunk = os.urandom(1024 * 1024)
    with open(path, "wb") as handle:
        for _ in range(megabytes):
            handle.write(chunk)
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for block in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(block)
    return os.path.getsize(path), digest.hexdigest()


def upload(path, remote_path, token=TOKEN, extra_headers=None):
    size = os.path.getsize(path)
    headers = {"Content-Type": "application/octet-stream", "Content-Length": str(size)}
    if token:
        headers["X-Token"] = token
    if extra_headers:
        headers.update(extra_headers)
    with open(path, "rb") as body:
        request = urllib.request.Request(BASE + "/f/" + remote_path, data=body,
                                         headers=headers, method="PUT")
        began = time.time()
        try:
            with urllib.request.urlopen(request, timeout=600) as response:
                payload = json.loads(response.read().decode())
                return response.status, payload, time.time() - began
        except urllib.error.HTTPError as error:
            try:
                return error.code, json.loads(error.read().decode()), time.time() - began
            except Exception:  # noqa: BLE001
                return error.code, {}, time.time() - began
        except (BrokenPipeError, ConnectionResetError, urllib.error.URLError) as error:
            # السيرفر بيرفض ويقفل بدري (توكن غلط/حجم كبير) فالعميل بيلاقي الأنبوب اتقطع
            return 0, {"error": "connection closed early: %s" % error}, time.time() - began


def download(remote_path, token=TOKEN):
    url = BASE + "/f/" + remote_path + "?token=" + urllib.parse.quote(token or "")
    request = urllib.request.Request(url, method="GET")
    began = time.time()
    try:
        with urllib.request.urlopen(request, timeout=600) as response:
            digest = hashlib.sha256()
            total = 0
            for block in iter(lambda: response.read(1024 * 1024), b""):
                digest.update(block)
                total += len(block)
            return response.status, total, digest.hexdigest(), time.time() - began
    except urllib.error.HTTPError as error:
        return error.code, 0, "", time.time() - began


def raw_path_probe(raw_path):
    """بيبعت المسار الخام زي ما هو (urllib بينضّف .. من نفسه فمش صالح للاختبار ده)."""
    with socket.create_connection(("127.0.0.1", PORT), timeout=20) as sock:
        request = (
            "PUT %s HTTP/1.1\r\n"
            "Host: 127.0.0.1\r\n"
            "X-Token: %s\r\n"
            "Content-Type: application/octet-stream\r\n"
            "Content-Length: 5\r\n"
            "\r\nhello" % (raw_path, TOKEN)
        )
        sock.sendall(request.encode())
        sock.settimeout(20)
        try:
            raw = sock.recv(4096).decode("utf-8", "replace")
        except socket.timeout:
            return 0, "timeout"
    line = raw.split("\r\n", 1)[0]
    return (int(line.split()[1]) if len(line.split()) > 1 else 0), raw[-120:]


def oversize_headers_probe(content_length):
    """بيبعت الهيدرز بس (من غير جسم) عشان نشوف الرفض من غير ما ننقل ٦٠٠ ميجا."""
    with socket.create_connection(("127.0.0.1", PORT), timeout=20) as sock:
        request = (
            "PUT /f/batches/test/huge.bin HTTP/1.1\r\n"
            "Host: 127.0.0.1\r\n"
            "X-Token: %s\r\n"
            "Content-Type: application/octet-stream\r\n"
            "Content-Length: %d\r\n"
            "\r\n" % (TOKEN, content_length)
        )
        sock.sendall(request.encode())
        sock.settimeout(20)
        try:
            raw = sock.recv(4096).decode("utf-8", "replace")
        except socket.timeout:
            return 0, "timeout"
    line = raw.split("\r\n", 1)[0]
    code = int(line.split()[1]) if len(line.split()) > 1 else 0
    return code, raw[-200:]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--mb", type=int, default=150)
    args = parser.parse_args()

    shutil.rmtree(ROOT, ignore_errors=True)
    os.makedirs(os.path.join(ROOT, "data"))
    with open(os.path.join(ROOT, "token"), "w") as handle:
        handle.write(TOKEN + "\n")
    with open(os.path.join(ROOT, "config.json"), "w", encoding="utf-8") as handle:
        json.dump({"auth_mode": "shared", "membership_check": False}, handle)
    env = dict(os.environ, RAFIQ_HOME=ROOT, PORT=str(PORT), PYTHONUNBUFFERED="1")
    proc = subprocess.Popen([sys.executable, os.path.join(HERE, "server.py")], env=env,
                            stdout=open(os.path.join(ROOT, "out.log"), "wb"),
                            stderr=subprocess.STDOUT)
    big = "/tmp/upload-big.bin"
    try:
        for _ in range(80):
            time.sleep(0.25)
            try:
                with urllib.request.urlopen(BASE + "/health", timeout=3):
                    break
            except Exception:  # noqa: BLE001
                continue

        size, digest = make_file(big, args.mb)
        check("1) الملف التجريبي اتجهّز", size == args.mb * 1024 * 1024,
              "%.0f ميجا" % (size / 1048576.0))

        status, payload, elapsed = upload(big, "batches/test/big-%d.bin" % args.mb)
        speed = (size / 1048576.0) / elapsed if elapsed else 0
        check("2) الرفع نجح", status == 200 and payload.get("ok"), (status, payload))
        check("3) الرد فيه path وحجم صح",
              payload.get("size") == size and str(payload.get("path", "")).endswith(".bin"),
              {key: payload.get(key) for key in ("path", "size")})
        check("4) الرد فيه sha256 مطابق", payload.get("sha256") == digest,
              (payload.get("sha256") or "")[:16] + "…")
        check("5) الزمن معقول", elapsed < 120,
              "%.1f ثانية — %.0f ميجا/ث" % (elapsed, speed))

        remote = payload.get("path") or ""
        status, got, got_digest, dl_elapsed = download(remote)
        check("6) التنزيل بالتوكن رجع 200", status == 200, status)
        check("7) البايتات زي بعض بالظبط (sha256)", got == size and got_digest == digest,
              "%d بايت في %.1f ثانية" % (got, dl_elapsed))

        small = "/tmp/upload-small.bin"
        make_file(small, 1)
        status, payload_small, _elapsed = upload(small, "batches/test/denied.bin", token="wrong-token")
        check("8) توكن غلط = 401", status == 401, (status, str(payload_small)[:60]))

        status, payload_small, _elapsed = upload(small, "batches/test/no-token.bin", token=None)
        check("9) من غير توكن = 401", status == 401, (status, str(payload_small)[:60]))

        status, body = oversize_headers_probe(600 * 1024 * 1024)
        check("10) أكبر من ٥٠٠ ميجا = 413", status == 413, (status, str(body)[:80]))

        status, got, _digest, _elapsed = download(remote, token="wrong-token")
        check("11) تنزيل بتوكن غلط = 401", status == 401, status)

        status, detail = raw_path_probe("/f/batches/test/../../etc/escape.bin")
        check("12) مسار فيه .. مرفوض (خام)", status in (400, 403), (status, str(detail)[:70]))

        passed = sum(1 for _n, ok, _d in results if ok)
        print("\n== %d/%d نجحوا ==" % (passed, len(results)))
        return 0 if passed == len(results) else 1
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=10)
        except subprocess.TimeoutExpired:
            proc.kill()
        for leftover in (big, "/tmp/upload-small.bin"):
            if os.path.exists(leftover):
                os.remove(leftover)


if __name__ == "__main__":
    sys.exit(main())
