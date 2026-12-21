#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
سيرفر تخزين متعلم — Python 3 stdlib بس (مفيش أي pip package).

التشغيل اليدوي:
    python3 ~/rafiq-server/server.py
أو على بورت تاني:
    PORT=8099 python3 ~/rafiq-server/server.py

بيسمع على 127.0.0.1:8088 (النفق — Tailscale — هو اللي بيوصّله للنت).
التخزين: ~/rafiq-server/data
التوكن:  ~/rafiq-server/token  (لو مش موجود بيتولّد 32 حرف hex ويتطبع مرة واحدة)
اللوج:   ~/rafiq-server/server.log

المسارات:
    PUT    /f/<path>        رفع (body خام)  → {"ok":true,"path":...,"size":...,"sha256":...}
    GET    /f/<path>        تنزيل (streaming + Content-Disposition)
    DELETE /f/<path>        حذف
    GET    /list?prefix=    قايمة [{path,size,mtime}]
    GET    /health          {"ok":true,"uptime":...}

التوثيق: هيدر X-Token أو ?token= (ماعدا /health).
"""

import hashlib
import hmac
import json
import logging
import logging.handlers
import os
import posixpath
import shutil
import sys
import threading
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HOST = os.environ.get("HOST", "127.0.0.1")
PORT = int(os.environ.get("PORT", "8088"))
BASE_DIR = os.environ.get("RAFIQ_HOME") or os.path.join(os.path.expanduser("~"), "rafiq-server")
DATA_DIR = os.environ.get("RAFIQ_DATA") or os.path.join(BASE_DIR, "data")
TOKEN_FILE = os.environ.get("RAFIQ_TOKEN_FILE") or os.path.join(BASE_DIR, "token")
LOG_FILE = os.environ.get("RAFIQ_LOG") or os.path.join(BASE_DIR, "server.log")
MAX_UPLOAD = 500 * 1024 * 1024          # 500 ميجا
CHUNK = 1024 * 1024                      # ميجا في المرة — مفيش قراءة كاملة في الرام
LOG_MAX_BYTES = 5 * 1024 * 1024

STARTED_AT = time.time()


def setup_logging():
    os.makedirs(BASE_DIR, exist_ok=True)
    logger = logging.getLogger("rafiq")
    logger.setLevel(logging.INFO)
    handler = logging.handlers.RotatingFileHandler(
        LOG_FILE, maxBytes=LOG_MAX_BYTES, backupCount=3, encoding="utf-8"
    )
    handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(message)s"))
    logger.addHandler(handler)
    return logger


LOG = setup_logging()


def load_or_create_token():
    os.makedirs(BASE_DIR, exist_ok=True)
    try:
        with open(TOKEN_FILE, "r", encoding="utf-8") as handle:
            token = handle.read().strip()
        if token:
            return token
    except FileNotFoundError:
        pass
    token = os.urandom(16).hex()  # 32 حرف hex
    fd = os.open(TOKEN_FILE, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as handle:
        handle.write(token + "\n")
    print("=" * 60, flush=True)
    print("التوكن اتولّد جديد واتحفظ في: " + TOKEN_FILE, flush=True)
    print("TOKEN=" + token, flush=True)
    print("=" * 60, flush=True)
    return token


TOKEN = load_or_create_token()


def safe_rel_path(raw):
    """بيرجّع مسار نسبي آمن جوه DATA_DIR، أو None لو المسار مرفوض."""
    if not raw:
        return None
    decoded = urllib.parse.unquote(raw).replace("\\", "/")
    if "\x00" in decoded:
        return None
    # أي محاولة خروج عن المجلد مرفوضة
    if ".." in decoded.split("/"):
        return None
    cleaned = posixpath.normpath("/" + decoded.lstrip("/")).lstrip("/")
    if not cleaned or cleaned.startswith(".."):
        return None
    absolute = os.path.realpath(os.path.join(DATA_DIR, cleaned))
    root = os.path.realpath(DATA_DIR)
    if absolute != root and not absolute.startswith(root + os.sep):
        return None
    return cleaned


def human_json(handler, payload, status=200):
    body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    handler.send_response(status)
    handler.send_header("Content-Type", "application/json; charset=utf-8")
    handler.send_header("Content-Length", str(len(body)))
    handler.send_header("Cache-Control", "no-store")
    handler.end_headers()
    handler.wfile.write(body)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "RafiqStorage/1.0"

    # ---------- أدوات ----------
    def log_message(self, fmt, *args):  # اللوج بتاعنا بدل stderr
        LOG.info("%s - %s", self.address_string(), fmt % args)

    def _authorized(self, query):
        supplied = self.headers.get("X-Token") or (query.get("token", [""])[0] if query else "")
        if not supplied:
            return False
        return hmac.compare_digest(supplied, TOKEN)

    def _split(self):
        parsed = urllib.parse.urlsplit(self.path)
        return parsed.path, urllib.parse.parse_qs(parsed.query, keep_blank_values=True)

    def _reject(self, status, message):
        human_json(self, {"ok": False, "error": message}, status)

    # ---------- GET ----------
    def do_GET(self):
        path, query = self._split()
        if path == "/health":
            human_json(self, {"ok": True, "uptime": round(time.time() - STARTED_AT, 1)})
            return
        if not self._authorized(query):
            self._reject(401, "توكن غلط أو ناقص")
            return
        if path == "/list":
            self.handle_list(query)
            return
        if path.startswith("/f/"):
            self.handle_download(path[3:])
            return
        self._reject(404, "مسار مش موجود")

    def handle_list(self, query):
        prefix = (query.get("prefix", [""])[0] or "").strip("/")
        entries = []
        root = os.path.realpath(DATA_DIR)
        if os.path.isdir(root):
            for current, _dirs, files in os.walk(root):
                for name in files:
                    absolute = os.path.join(current, name)
                    relative = os.path.relpath(absolute, root).replace(os.sep, "/")
                    if prefix and not relative.startswith(prefix):
                        continue
                    try:
                        stat = os.stat(absolute)
                    except OSError:
                        continue
                    entries.append({
                        "path": relative,
                        "size": stat.st_size,
                        "mtime": int(stat.st_mtime),
                    })
        entries.sort(key=lambda item: item["mtime"], reverse=True)
        human_json(self, entries)

    def handle_download(self, raw):
        relative = safe_rel_path(raw)
        if relative is None:
            self._reject(400, "مسار مرفوض")
            return
        absolute = os.path.join(DATA_DIR, relative)
        if not os.path.isfile(absolute):
            self._reject(404, "الملف مش موجود")
            return
        size = os.path.getsize(absolute)
        name = posixpath.basename(relative)
        self.send_response(200)
        self.send_header("Content-Type", "application/octet-stream")
        self.send_header("Content-Length", str(size))
        self.send_header(
            "Content-Disposition",
            'attachment; filename="%s"; filename*=UTF-8\'\'%s'
            % (name.encode("ascii", "replace").decode("ascii"), urllib.parse.quote(name)),
        )
        self.end_headers()
        try:
            with open(absolute, "rb") as handle:
                shutil.copyfileobj(handle, self.wfile, CHUNK)  # streaming على قطع
        except (BrokenPipeError, ConnectionResetError):
            LOG.info("التنزيل اتقطع: %s", relative)

    # ---------- PUT ----------
    def do_PUT(self):
        path, query = self._split()
        if not self._authorized(query):
            self._reject(401, "توكن غلط أو ناقص")
            return
        if not path.startswith("/f/"):
            self._reject(404, "مسار مش موجود")
            return
        relative = safe_rel_path(path[3:])
        if relative is None:
            self._reject(400, "مسار مرفوض")
            return
        try:
            length = int(self.headers.get("Content-Length", ""))
        except (TypeError, ValueError):
            self._reject(411, "لازم Content-Length")
            return
        if length < 0:
            self._reject(400, "طول غير صالح")
            return
        if length > MAX_UPLOAD:
            self._reject(413, "الملف أكبر من 500 ميجا")
            return

        target = os.path.join(DATA_DIR, relative)
        os.makedirs(os.path.dirname(target) or DATA_DIR, exist_ok=True)
        temp = target + ".part"
        digest = hashlib.sha256()
        written = 0
        try:
            with open(temp, "wb") as handle:
                while written < length:
                    chunk = self.rfile.read(min(CHUNK, length - written))
                    if not chunk:
                        break
                    digest.update(chunk)
                    handle.write(chunk)
                    written += len(chunk)
            if written != length:
                raise IOError("الرفع ناقص: %d من %d" % (written, length))
            os.replace(temp, target)
        except Exception as error:  # noqa: BLE001
            try:
                if os.path.exists(temp):
                    os.remove(temp)
            except OSError:
                pass
            LOG.warning("رفع فشل %s: %s", relative, error)
            self._reject(500, "الرفع فشل: %s" % error)
            return
        LOG.info("رفع %s (%d بايت)", relative, written)
        human_json(self, {
            "ok": True,
            "path": relative,
            "size": written,
            "sha256": digest.hexdigest(),
        })

    # ---------- DELETE ----------
    def do_DELETE(self):
        path, query = self._split()
        if not self._authorized(query):
            self._reject(401, "توكن غلط أو ناقص")
            return
        if not path.startswith("/f/"):
            self._reject(404, "مسار مش موجود")
            return
        relative = safe_rel_path(path[3:])
        if relative is None:
            self._reject(400, "مسار مرفوض")
            return
        absolute = os.path.join(DATA_DIR, relative)
        if not os.path.isfile(absolute):
            self._reject(404, "الملف مش موجود")
            return
        try:
            os.remove(absolute)
        except OSError as error:
            self._reject(500, "الحذف فشل: %s" % error)
            return
        LOG.info("حذف %s", relative)
        human_json(self, {"ok": True, "path": relative, "deleted": True})


def main():
    os.makedirs(DATA_DIR, exist_ok=True)
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    server.daemon_threads = True
    LOG.info("بدء السيرفر على %s:%d — التخزين %s", HOST, PORT, DATA_DIR)
    print("rafiq-server شغال على http://%s:%d — التخزين %s" % (HOST, PORT, DATA_DIR), flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nقفل", flush=True)
    finally:
        server.server_close()


if __name__ == "__main__":
    sys.exit(main())
