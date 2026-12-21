#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
سيرفر متعلم — ملفات + شات الدفعات. Python 3 stdlib بس (مفيش أي pip package).

التشغيل اليدوي:
    python3 ~/rafiq-server/server.py
أو على بورت تاني:
    PORT=8099 python3 ~/rafiq-server/server.py

بيسمع على 127.0.0.1:8088 (النفق — Tailscale — هو اللي بيوصّله للنت).
التخزين: ~/rafiq-server/data
الشات:   ~/rafiq-server/data/chat.db  (SQLite — WAL)
التوكن:  ~/rafiq-server/token  (لو مش موجود بيتولّد 32 حرف hex ويتطبع مرة واحدة)
اللوج:   ~/rafiq-server/server.log

مسارات الملفات:
    PUT    /f/<path>        رفع (body خام)  → {"ok":true,"path":...,"size":...,"sha256":...}
    GET    /f/<path>        تنزيل (streaming + Content-Disposition)
    DELETE /f/<path>        حذف
    GET    /list?prefix=    قايمة [{path,size,mtime}]
    GET    /health          {"ok":true,"uptime":...}

مسارات الشات:
    POST   /msg             {room,sender,sender_name,kind,body,file_path,client_id}
                            → {ok,id,created_at,duplicate,message}
    GET    /msgs?room=&since_id=&before_id=&limit=
                            → {ok,room,messages,count,last_id,has_more}
    GET    /rooms           → {ok,rooms:[{room,count,last_id,last}]}
    POST   /read            {room,sender,last_id} → {ok,room,sender,last_id}
    GET    /unread?room=&sender=
                            → {ok,unread,last_id} أو {ok,rooms:[{room,unread,last_id}]}

التوثيق: هيدر X-Token أو ?token= (ماعدا /health).
"""

import collections
import hashlib
import hmac
import json
import logging
import logging.handlers
import os
import posixpath
import re
import shutil
import sqlite3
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
CHAT_DB = os.environ.get("RAFIQ_CHAT_DB") or os.path.join(DATA_DIR, "chat.db")
MAX_UPLOAD = 500 * 1024 * 1024          # 500 ميجا
CHUNK = 1024 * 1024                      # ميجا في المرة — مفيش قراءة كاملة في الرام
LOG_MAX_BYTES = 5 * 1024 * 1024

# حدود الشات
MAX_TEXT = 4000                          # أقصى طول للرسالة النصية (حرف)
MAX_ID_LEN = 64                          # room / sender
MAX_SENDER_NAME = 80
MAX_CLIENT_ID = 128
MAX_JSON_BODY = 64 * 1024                # أقصى حجم لطلب JSON
MAX_PAGE = 100                           # أقصى عدد رسايل في الرد
DEFAULT_PAGE = 50
RATE_COUNT = 50                          # ٥٠ رسالة
RATE_WINDOW = 60                         # في الدقيقة
KINDS = ("text", "voice", "file", "image")
ID_RE = re.compile(r"^[A-Za-z0-9_.:@\-]{1,%d}$" % MAX_ID_LEN)
CLIENT_ID_RE = re.compile(r"^[A-Za-z0-9_.:@\-]{1,%d}$" % MAX_CLIENT_ID)

# ملفات قاعدة الشات محجوزة — ممنوع رفعها أو تنزيلها أو حذفها من مسارات الملفات
RESERVED_FILES = {
    posixpath.basename(CHAT_DB),
    posixpath.basename(CHAT_DB) + "-wal",
    posixpath.basename(CHAT_DB) + "-shm",
}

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


def human_json(handler, payload, status=200, headers=None):
    body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    handler.send_response(status)
    handler.send_header("Content-Type", "application/json; charset=utf-8")
    handler.send_header("Content-Length", str(len(body)))
    handler.send_header("Cache-Control", "no-store")
    for name, value in (headers or {}).items():
        handler.send_header(name, value)
    handler.end_headers()
    handler.wfile.write(body)


# ---------------- قاعدة بيانات الشات ----------------
# اتصال واحد مشترك + قفل: الجهاز ٤ جيجا، فمش عاوزين اتصال SQLite لكل thread.
_DB_LOCK = threading.Lock()
_DB_CONN = None

SCHEMA = (
    """
    CREATE TABLE IF NOT EXISTS messages (
        id          INTEGER PRIMARY KEY AUTOINCREMENT,
        room        TEXT    NOT NULL,
        sender      TEXT    NOT NULL,
        sender_name TEXT    NOT NULL DEFAULT '',
        kind        TEXT    NOT NULL DEFAULT 'text',
        body        TEXT    NOT NULL DEFAULT '',
        file_path   TEXT,
        created_at  INTEGER NOT NULL,
        client_id   TEXT UNIQUE
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_messages_room_id ON messages(room, id)",
    "CREATE INDEX IF NOT EXISTS idx_messages_room_created ON messages(room, created_at)",
    """
    CREATE TABLE IF NOT EXISTS reads (
        room       TEXT    NOT NULL,
        sender     TEXT    NOT NULL,
        last_id    INTEGER NOT NULL DEFAULT 0,
        updated_at INTEGER NOT NULL,
        PRIMARY KEY (room, sender)
    )
    """,
)


def init_chat_db():
    """بتفتح قاعدة الشات وتجهّز الجداول والفهارس (بتتنادى مرة عند البدء)."""
    global _DB_CONN
    os.makedirs(os.path.dirname(CHAT_DB) or DATA_DIR, exist_ok=True)
    conn = sqlite3.connect(CHAT_DB, timeout=15, isolation_level=None, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA journal_mode=WAL")
    conn.execute("PRAGMA synchronous=NORMAL")
    conn.execute("PRAGMA busy_timeout=8000")
    for statement in SCHEMA:
        conn.execute(statement)
    _DB_CONN = conn
    return conn


def db():
    if _DB_CONN is None:
        init_chat_db()
    return _DB_CONN


def message_dict(row):
    file_path = row["file_path"] or None
    return {
        "id": row["id"],
        "room": row["room"],
        "sender": row["sender"],
        "sender_name": row["sender_name"] or "",
        "kind": row["kind"],
        "body": row["body"] or "",
        "file_path": file_path,
        "file_url": ("/f/" + urllib.parse.quote(file_path, safe="/")) if file_path else None,
        "created_at": row["created_at"],
        "client_id": row["client_id"],
    }


# ---------------- rate limit في الذاكرة ----------------
_RATE_LOCK = threading.Lock()
_RATE = {}


def rate_check(sender):
    """بيرجّع (مسموح؟, ثواني الانتظار)."""
    now = time.time()
    with _RATE_LOCK:
        bucket = _RATE.get(sender)
        if bucket is None:
            bucket = collections.deque()
            _RATE[sender] = bucket
        while bucket and now - bucket[0] > RATE_WINDOW:
            bucket.popleft()
        if len(bucket) >= RATE_COUNT:
            wait = int(RATE_WINDOW - (now - bucket[0])) + 1
            return False, wait
        bucket.append(now)
        if len(_RATE) > 2000:  # ننضف المرسلين اللي بطّلوا يبعتوا
            for key in [k for k, v in _RATE.items() if not v]:
                _RATE.pop(key, None)
        return True, 0


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "RafiqStorage/1.1"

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

    def _reject(self, status, message, extra=None, headers=None):
        # بنقفل الاتصال: ممكن يكون فيه body لسه ما اتقراش، والقفل بيمنع تلوّث الطلب اللي بعده
        self.close_connection = True
        payload = {"ok": False, "error": message}
        if extra:
            payload.update(extra)
        human_json(self, payload, status, headers=headers)

    def _read_json(self):
        """بيرجّع (dict, خطأ)."""
        try:
            length = int(self.headers.get("Content-Length", ""))
        except (TypeError, ValueError):
            return None, "لازم Content-Length"
        if length <= 0:
            return None, "الطلب فاضي"
        if length > MAX_JSON_BODY:
            return None, "الطلب أكبر من 64 كيلو"
        raw = self.rfile.read(length)
        if len(raw) != length:
            return None, "الطلب ناقص"
        try:
            data = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, ValueError):
            return None, "JSON غير صالح"
        if not isinstance(data, dict):
            return None, "لازم JSON object"
        return data, None

    @staticmethod
    def _clean_id(value):
        """room / sender: نص آمن ≤ ٦٤ حرف."""
        if not isinstance(value, str):
            return None
        value = value.strip()
        if not ID_RE.match(value):
            return None
        return value

    @staticmethod
    def _int_param(query, name, default):
        raw = query.get(name, [""])[0]
        if raw is None or raw == "":
            return default, None
        try:
            value = int(raw)
        except (TypeError, ValueError):
            return None, "المعامل %s لازم يكون رقم" % name
        if value < 0:
            return None, "المعامل %s لازم يكون موجب" % name
        return value, None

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
        if path == "/msgs":
            self.handle_msgs(query)
            return
        if path == "/rooms":
            self.handle_rooms(query)
            return
        if path == "/unread":
            self.handle_unread(query)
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
                    if name in RESERVED_FILES:
                        continue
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

    def handle_msgs(self, query):
        room = self._clean_id(query.get("room", [""])[0])
        if room is None:
            self._reject(400, "room مطلوب (أحرف إنجليزي/أرقام/_ - . : @ وبحد أقصى ٦٤)")
            return
        since_id, error = self._int_param(query, "since_id", 0)
        if error:
            self._reject(400, error)
            return
        before_id, error = self._int_param(query, "before_id", None)
        if error:
            self._reject(400, error)
            return
        limit, error = self._int_param(query, "limit", DEFAULT_PAGE)
        if error:
            self._reject(400, error)
            return
        if limit < 1:
            limit = 1
        if limit > MAX_PAGE:
            limit = MAX_PAGE

        with _DB_LOCK:
            conn = db()
            if before_id is not None:
                rows = conn.execute(
                    "SELECT * FROM messages WHERE room = ? AND id < ? ORDER BY id DESC LIMIT ?",
                    (room, before_id, limit + 1),
                ).fetchall()
            else:
                rows = conn.execute(
                    "SELECT * FROM messages WHERE room = ? AND id > ? ORDER BY id ASC LIMIT ?",
                    (room, since_id, limit + 1),
                ).fetchall()
        has_more = len(rows) > limit
        rows = rows[:limit]
        if before_id is not None:
            rows = list(reversed(rows))
        messages = [message_dict(row) for row in rows]
        last_id = messages[-1]["id"] if messages else since_id
        human_json(self, {
            "ok": True,
            "room": room,
            "messages": messages,
            "count": len(messages),
            "last_id": last_id,
            "has_more": has_more,
        })

    def handle_rooms(self, query):
        with _DB_LOCK:
            conn = db()
            rows = conn.execute(
                """
                SELECT m.*, t.count AS msg_count
                FROM messages m
                JOIN (
                    SELECT room, COUNT(*) AS count, MAX(id) AS max_id
                    FROM messages GROUP BY room
                ) t ON t.room = m.room AND t.max_id = m.id
                ORDER BY m.id DESC
                """
            ).fetchall()
        rooms = []
        for row in rows:
            rooms.append({
                "room": row["room"],
                "count": row["msg_count"],
                "last_id": row["id"],
                "last": message_dict(row),
            })
        human_json(self, {"ok": True, "rooms": rooms, "count": len(rooms)})

    def handle_unread(self, query):
        sender = self._clean_id(query.get("sender", [""])[0])
        if sender is None:
            self._reject(400, "sender مطلوب")
            return
        raw_room = query.get("room", [""])[0]
        with _DB_LOCK:
            conn = db()
            if raw_room:
                room = self._clean_id(raw_room)
                if room is None:
                    self._reject(400, "room غير صالح")
                    return
                last_row = conn.execute(
                    "SELECT last_id FROM reads WHERE room = ? AND sender = ?", (room, sender)
                ).fetchone()
                last_id = last_row["last_id"] if last_row else 0
                count = conn.execute(
                    "SELECT COUNT(*) AS c FROM messages WHERE room = ? AND id > ? AND sender <> ?",
                    (room, last_id, sender),
                ).fetchone()["c"]
                human_json(self, {
                    "ok": True,
                    "room": room,
                    "sender": sender,
                    "unread": count,
                    "last_id": last_id,
                })
                return
            rows = conn.execute(
                """
                SELECT m.room AS room,
                       COUNT(*) AS unread,
                       MAX(m.id) AS last_id
                FROM messages m
                LEFT JOIN reads r ON r.room = m.room AND r.sender = ?
                WHERE m.sender <> ? AND m.id > COALESCE(r.last_id, 0)
                GROUP BY m.room
                ORDER BY last_id DESC
                """,
                (sender, sender),
            ).fetchall()
        rooms = [
            {"room": row["room"], "unread": row["unread"], "last_id": row["last_id"]}
            for row in rows
        ]
        human_json(self, {"ok": True, "sender": sender, "rooms": rooms})

    def handle_download(self, raw):
        relative = safe_rel_path(raw)
        if relative is None:
            self._reject(400, "مسار مرفوض")
            return
        if posixpath.basename(relative) in RESERVED_FILES:
            self._reject(400, "مسار محجوز")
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

    # ---------- POST ----------
    def do_POST(self):
        path, query = self._split()
        if not self._authorized(query):
            self._reject(401, "توكن غلط أو ناقص")
            return
        if path == "/msg":
            self.handle_msg(query)
            return
        if path == "/read":
            self.handle_read(query)
            return
        self._reject(404, "مسار مش موجود")

    def handle_msg(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return

        room = self._clean_id(data.get("room"))
        if room is None:
            self._reject(400, "room مطلوب (إنجليزي/أرقام/_ - . : @ وبحد أقصى ٦٤)")
            return
        sender = self._clean_id(data.get("sender"))
        if sender is None:
            self._reject(400, "sender مطلوب (إنجليزي/أرقام/_ - . : @ وبحد أقصى ٦٤)")
            return

        sender_name = data.get("sender_name") or ""
        if not isinstance(sender_name, str):
            self._reject(400, "sender_name لازم نص")
            return
        sender_name = " ".join(sender_name.split())[:MAX_SENDER_NAME]

        kind = (data.get("kind") or "text").strip().lower() if isinstance(data.get("kind") or "text", str) else ""
        if kind not in KINDS:
            self._reject(400, "kind لازم يكون واحد من: " + ", ".join(KINDS))
            return

        body = data.get("body") or ""
        if not isinstance(body, str):
            self._reject(400, "body لازم نص")
            return
        if len(body) > MAX_TEXT:
            self._reject(400, "الرسالة أطول من %d حرف" % MAX_TEXT)
            return
        if kind == "text" and not body.strip():
            self._reject(400, "الرسالة النصية فاضية")
            return

        file_path = data.get("file_path")
        if file_path not in (None, ""):
            if not isinstance(file_path, str):
                self._reject(400, "file_path لازم نص")
                return
            relative = safe_rel_path(file_path)
            if relative is None:
                self._reject(400, "file_path مرفوض")
                return
            if not os.path.isfile(os.path.join(DATA_DIR, relative)):
                self._reject(400, "الملف مش موجود — ارفعه الأول على /f/")
                return
            file_path = relative
        else:
            file_path = None
        if kind != "text" and file_path is None:
            self._reject(400, "الرسايل من نوع %s لازم يكون معاها file_path" % kind)
            return

        client_id = data.get("client_id")
        if client_id in (None, ""):
            client_id = None
        elif not isinstance(client_id, str) or not CLIENT_ID_RE.match(client_id.strip()):
            self._reject(400, "client_id غير صالح (إنجليزي/أرقام/_ - . : @ وبحد أقصى ١٢٨)")
            return
        else:
            client_id = client_id.strip()

        allowed, wait = rate_check(sender)
        if not allowed:
            self._reject(
                429,
                "بعّتت كتير — استنى %d ثانية" % wait,
                extra={"retry_after": wait},
                headers={"Retry-After": str(wait)},
            )
            return

        created_at = int(time.time() * 1000)  # مللي ثانية
        duplicate = False
        with _DB_LOCK:
            conn = db()
            try:
                cursor = conn.execute(
                    """
                    INSERT INTO messages
                        (room, sender, sender_name, kind, body, file_path, created_at, client_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (room, sender, sender_name, kind, body, file_path, created_at, client_id),
                )
                new_id = cursor.lastrowid
            except sqlite3.IntegrityError:
                if client_id is None:
                    self._reject(500, "فشل حفظ الرسالة")
                    return
                existing = conn.execute(
                    "SELECT * FROM messages WHERE client_id = ?", (client_id,)
                ).fetchone()
                if existing is None:
                    self._reject(500, "فشل حفظ الرسالة")
                    return
                duplicate = True
                new_id = existing["id"]
                created_at = existing["created_at"]
            row = conn.execute("SELECT * FROM messages WHERE id = ?", (new_id,)).fetchone()

        if not duplicate:
            LOG.info("رسالة %d في %s من %s (%s)", new_id, room, sender, kind)
        human_json(self, {
            "ok": True,
            "id": new_id,
            "created_at": created_at,
            "duplicate": duplicate,
            "message": message_dict(row) if row else None,
        })

    def handle_read(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        room = self._clean_id(data.get("room"))
        sender = self._clean_id(data.get("sender"))
        if room is None or sender is None:
            self._reject(400, "room و sender مطلوبين")
            return
        try:
            last_id = int(data.get("last_id", 0))
        except (TypeError, ValueError):
            self._reject(400, "last_id لازم رقم")
            return
        if last_id < 0:
            self._reject(400, "last_id لازم موجب")
            return

        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            conn.execute(
                """
                INSERT INTO reads (room, sender, last_id, updated_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(room, sender) DO UPDATE SET
                    last_id = MAX(reads.last_id, excluded.last_id),
                    updated_at = excluded.updated_at
                """,
                (room, sender, last_id, now),
            )
            row = conn.execute(
                "SELECT last_id FROM reads WHERE room = ? AND sender = ?", (room, sender)
            ).fetchone()
        human_json(self, {
            "ok": True,
            "room": room,
            "sender": sender,
            "last_id": row["last_id"] if row else last_id,
        })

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

        if posixpath.basename(relative) in RESERVED_FILES:
            self._reject(400, "مسار محجوز")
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
        if posixpath.basename(relative) in RESERVED_FILES:
            self._reject(400, "مسار محجوز")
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
    init_chat_db()
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    server.daemon_threads = True
    LOG.info("بدء السيرفر على %s:%d — التخزين %s — الشات %s", HOST, PORT, DATA_DIR, CHAT_DB)
    print(
        "rafiq-server شغال على http://%s:%d — التخزين %s — الشات %s"
        % (HOST, PORT, DATA_DIR, CHAT_DB),
        flush=True,
    )
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nقفل", flush=True)
    finally:
        server.server_close()


if __name__ == "__main__":
    sys.exit(main())
