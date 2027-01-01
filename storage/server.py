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

مسارات الملفات (معزولة لكل دفعة):
    POST   /auth/session    Firebase ID token → {session,expires_in,cohorts} — جلسة ١٥ دقيقة مربوطة بالـuid
    POST   /f/sign          {path,ttl?} → {url,expires_in} — رابط موقّع بينتهي بدل التوكن في الـURL
    PUT    /f/<path>        رفع (body خام)  → {"ok":true,"path":...,"size":...,"sha256":...}
    GET    /f/<path>        تنزيل (streaming) — إما Authorization أو ?sig=&exp=
    DELETE /f/<path>        حذف
    GET    /list?prefix=    قايمة [{path,size,mtime}] — بس اللي الطالب مسموح له بيه
    GET    /health          {"ok":true,"uptime":...,"speedtest":{...}} — أرقام آخر قياس سرعة
    GET    /tts             ?text=&voice=achird|salma|shakir&rate=0 → صوت جاهز
                            achird = Gemini TTS (صوت Instinct) → WAV، وبعده edge-tts → MP3
                            لو المحرك الأساسي فشل (429/حصة/نت) بننزل للبديل وX-TTS-Fallback بيقول
                            التوليد بيتخزّن على القرص: نفس النص/الصوت/السرعة بيرجع من الكاش
                            التفاصيل في storage/TTS-API.md
    GET    /tts/voices      {"ok":true,"voices":[...],"max_chars":1000,"engines":{...}}
    GET    /admin/db-stats  نفس local_batch_stats() — توكن أدمن بس
    GET    /admin/build     {"build":...,"uptime":...} — توكن أدمن بس
    POST   /admin/import-firestore  {dry_run:true|false} → تقرير run_import_cli زي ما هو — توكن أدمن بس
    GET    /admin/cohorts   {cohorts:[{id,title,members,messages,bans,created_at}]} — توكن أدمن بس
    DELETE /admin/cohorts/<id>  {"confirm":"delete"} → مسح دفعة واحدة بكل اللي يخصها — توكن أدمن بس
                            (مفيش مسار يمسح كل الدفعات — واحدة بالمعرّف بس)
    POST   /admin/deploy    {sha,sha256,confirm:"deploy"} → ينزّل storage/server.py من كوميت،
                            يتأكد من sha256، يعمل نسخة احتياطية، يستبدل، ويعيد تشغيل الخدمة — توكن أدمن بس
    POST   /admin/setup     {name:"model",sha:"<40 hex>",confirm:"run"} → ينزّل storage/setup-<name>.sh
    POST   /admin/call-turn {confirm:"run", api_url, api_key} or {username, credential} -> writes TURN keys into config.json (600), never logged
                            من الكوميت ده ويشغّله في الخلفية — توكن أدمن بس
                            (الاسم من whitelist بس: model، model-small، bot. مفيش أي args ولا cmd من الريكوست)
                            الـsha بيوصل للسكربت كـRAFIQ_SETUP_SHA عشان ينزّل من الكوميت ده بالظبط
    GET    /admin/setup-status  آخر حالة تثبيت + آخر ٤٠ سطر من اللوج — توكن أدمن بس
    GET    /admin/llm-log?lines=120  آخر سطور llm/llm.log (١..٥٠٠) — توكن أدمن بس
    GET    /admin/server-log?lines=120  آخر سطور server.log (١..٥٠٠) — توكن أدمن بس
    GET    /admin/sysinfo   موديل الجهاز والرام والمعالج (ملفات نظام ثابتة) — توكن أدمن بس
    GET    /admin/watchdog  محتوى watchdog-state.json زي ما هو — توكن أدمن بس
    GET    /admin/storage-inventory  جرد Firebase Storage (عدد/حجم/بادئات) — قراية بس — توكن أدمن بس
                            (المسار ثابت في الكود — مفيش أي مسار ملف من الريكوست)
    GET    /whoami          {"ok":true,"auth":"firebase|shared","uid":...} — يتأكد من التوكن

مسارات الشات:
    POST   /msg             {room,sender,sender_name,kind,body,file_path,client_id}
                            → {ok,id,created_at,duplicate,message}
    GET    /msgs?room=&since_id=&before_id=&limit=
                            → {ok,room,messages,count,last_id,has_more}
    GET    /rooms           → {ok,rooms:[{room,count,last_id,last}]}
    POST   /read            {room,sender,last_id} → {ok,room,sender,last_id}
    GET    /unread?room=&sender=
                            → {ok,unread,last_id} أو {ok,rooms:[{room,unread,last_id}]}
    POST   /react           {message_id,sender,emoji} — رياكشن واحد لكل عضو (نفس الإيموجي تاني = إزالة)
    PATCH  /msg/<id>        {body} — تعديل رسالتي أنا (صاحبها بس، 409 لو ممسوحة)
    DELETE /msg/<id>        مسح ناعم لصاحبة الرسالة أو uid في admin_uids (idempotent)
    POST   /report          {room,message_id,reason} — بلاغ عن رسالة (١٠ في الساعة للحساب)
    GET    /progress/<module>   تقدّمي أنا في مادة (computer|english) — uid من التوكن
    PUT    /progress/<module>   {profile:{...}} — كتابة تقدّمي (٦٤ كيلو كحد أقصى)
    POST   /forward         {room,sender,sender_name,message_id,client_id}
    POST   /call/start      {room,to,client_id} → {ok,call_id,call}
    POST   /call/signal     {call_id,type,payload} — accept/reject/busy/offer/answer/ice/hangup
    GET    /call/poll       ?call_id=&since_id=&wait=20 — long-poll (بيتمسك لحد ما يجي signal)
    GET    /call/ice        → {ok,ice_servers:[{urls,username,credential}]} (STUN + TURN)
    POST   /link/code       {sender} → {ok,code,deep_link,expires_in}  (من التطبيق، موثّق)
    GET    /link/status     → {ok,linked,chat_id,linked_at} للحساب صاحب التوكن بس
    POST   /link/claim      {code,chat_id,phone?} → {ok,uid}          (داخلي — X-Internal)
    GET    /link/lookup     ?chat_id= → {ok,uid,phone}                (داخلي)
    PATCH  /batch/<id>  {title?,pinnedNotice?,subjectNames?,approvalRequired?,uploadPermission?,imageBase64?}
    GET    /batch/<id>/bans          → المحظورين من الدفعة (مشرف)
    POST   /batch/<id>/bans/<uid>    → حظر عضو من الدفعة (مشرف)
    DELETE /batch/<id>/bans/<uid>    → رفع الحظر
    GET    /batch/search?q=&limit=  → بحث بالاسم أو بالكود (من غير كشف الأعضاء)
    POST   /batch  {title,educationalStage,gradeYear,approvalRequired,subjectNames,code?} → إنشاء دفعة
    POST   /batch/join-by-code {code}  → انضمام بالكود (نفس منطق /join)
    DELETE /batch/<id>  {"confirm":"delete"} → مسح الدفعة نهائيًا (صاحبها بس): صفوف + ملفات
    GET    /batch/<id>/request/me?wait=20  → حالة طلبي أنا (لغير الأعضاء كمان، long-poll اختياري)
    GET    /batch/<id>/messages?since_id=&before_id=&limit=  → رسايل الدفعة (شكل CloudCohortMessage)
    POST   /batch/<id>/messages   {text,attachmentType,attachmentPath,audioDurationSec,replyToId,client_id}
    POST   /batch/<id>/messages/<mid>/react {emoji}  — رياكشن لكل عضو (نفسه تاني = إزالة)
    DELETE /batch/<id>/messages/<mid>  — صاحب الرسالة أو مشرف (مسح ناعم)
    GET    /batch/<id>/messages/poll?since_id=&since_updated=&wait=20  — long-poll للشات
    POST   /batch/<id>/purge  {"confirm":"delete"} → مسح كل ملفات batches/<id>/ (صاحب الدفعة بس)
    POST   /notify          {event,cohort,...} أو {to_uid,title,body}  → إشعار FCM (يدوي/اختبار)
    POST   /notify/watch    دورة مراقبة واحدة فورًا → {new_requests,decided,sent,...}
    GET    /notify/status   متظبط؟ شغال؟ آخر إيه؟ (مش بيسرّب المفتاح)
    POST   /notify/token    {token,platform} → تسجيل جهاز محليًا (من غير Firestore)
    DELETE /notify/token    {token} → إلغاء تسجيل الجهاز
    GET    /notify/tokens   الأجهزة المسجلة (التوكن مقصوص) + عدد الحسابات الفريدة
    GET    /admin/accounts  قايمة حسابات Firebase Auth (قراءة، من غير أي هاش)
    POST   /admin/accounts/purge  {"confirm":"delete","emails":[...]|"uids":[...]|"all":true} → حذف حسابات example.com بس (dry_run=true للمعاينة)
                                  {"confirm":"delete","all":true} → حذف كل الحسابات (بموافقة صريحة)
    POST   /admin/firestore/wipe · /admin/files/wipe · /admin/chatdb/wipe  {"confirm":"wipe"} → مسح شامل
    POST   /notify/prune    تنضيف: توكنات حسابات محذوفة أو أقدم من notify_prune_days
    PUT    /schedule        {sender,sessions:[...]} → {ok,count}      (من التطبيق، موثّق)
    GET    /schedule        ?uid= → {ok,sessions,updated_at}          (داخلي)
    GET    /msgs بيرجّع كمان: attachments[], reactions[], reply_preview, forwarded_preview

التوثيق (ماعدا /health):
    Authorization: Bearer <Firebase ID token>   → مصادقة Firebase (uid = صاحب التوكن)
    X-Token: <التوكن المشترك>                   → للتجربة الداخلية (auth_mode: shared أو both)
    مسارات /admin/* ليها توكن لوحدها:
        X-Admin-Token: <admin_token>   → مطلوب في كل مسار أدمن
        لو admin_token مش متظبط في config.json، كل مسارات /admin/* بترجع 404 (كأنها مش موجودة).
        التوكن غلط أو ناقص → 403 من غير أي تفاصيل. التوكن نفسه مش بيتكتب في اللوج أبدًا.
    الإعدادات في ~/rafiq-server/config.json وبتتقرا من غير restart:
        auth_mode: shared | firebase | both
        admin_token: سر مسارات /admin/* (فاضي = المسارات مقفولة 404)
        firebase_project_id / firestore_database_id
        membership_check: يتأكد من عضوية الدفعة في Firestore (الشات)
        file_scope: cohort (افتراضي) | open — عزل الملفات لكل دفعة
        file_membership: true — يتحقق من العضوية في Firestore قبل أي ملف (مستقل عن membership_check)
        session_ttl: 900 — عمر الجلسة القصيرة بالثواني
        signed_url_ttl: 600 / signed_url_max_ttl: 3600 — عمر الرابط الموقّع

    العزل (file_scope=cohort):
        batches/<id>/… و groups/<id>/… → لازم عضوية متحققة في <id> (وإلا 403)
        users/<uid>/…                 → صاحب التوكن بس
        أي مسار تاني                  → التوكن المشترك بس (السيرفر)
        X-Token المشترك بيفضل على كل المسارات — للتجربة والـCI (فترة انتقالية)

الإشعارات (FCM HTTP v1):
    ثريد في الخلفية كل notify_poll_seconds بيبص على طلبات الانضمام PENDING:
    طلب جديد → إشعار لمشرفي الدفعة، وتغيّر الحالة → إشعار لصاحب الطلب.
    التوقيع بـservice account: ~/rafiq-server/fcm-service-account.json (مش في git).
    التوكنات من push_tokens/{token} (التطبيق بيكتبها) — والميت بيتحذف لوحده.

النسخ الاحتياطي والقياس:
    python3 server.py --backup      → ~/rafiq-server/backups (آخر ٧ نسخ، مؤقت systemd يومي)
    python3 server.py --speedtest   → ~/rafiq-server/speedtest.json (و/health بيرجّعه)
    python3 server.py --batch-members <cohort_id>   → أعضاء الدفعة من الداتابيز المحلية
    python3 server.py --add-member <cohort_id> <uid> [--name] [--role] [--title]
    python3 server.py --notify-prune [--days 7] [--dry-run] → تنضيف توكنات الأجهزة
    python3 server.py --wipe-batches [--dry-run] → مسح كل الملفات المرفوعة تحت data/
"""

import base64
from datetime import datetime, timedelta, timezone
import collections
import glob
import hashlib
import hmac
import json
import logging
import logging.handlers
import os
import posixpath
import re
import secrets
import shutil
import subprocess
import socket
import sqlite3
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import wave
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HOST = os.environ.get("HOST", "127.0.0.1")
PORT = int(os.environ.get("PORT", "8088"))
BASE_DIR = os.environ.get("RAFIQ_HOME") or os.path.join(os.path.expanduser("~"), "rafiq-server")
DATA_DIR = os.environ.get("RAFIQ_DATA") or os.path.join(BASE_DIR, "data")
TOKEN_FILE = os.environ.get("RAFIQ_TOKEN_FILE") or os.path.join(BASE_DIR, "token")
LOG_FILE = os.environ.get("RAFIQ_LOG") or os.path.join(BASE_DIR, "server.log")
CHAT_DB = os.environ.get("RAFIQ_CHAT_DB") or os.path.join(DATA_DIR, "chat.db")
CONFIG_FILE = os.environ.get("RAFIQ_CONFIG") or os.path.join(BASE_DIR, "config.json")
BACKUP_DIR = os.environ.get("RAFIQ_BACKUP_DIR") or os.path.join(BASE_DIR, "backups")
BACKUP_KEEP = 7
MAX_UPLOAD = 500 * 1024 * 1024          # 500 ميجا
UPLOAD_IDLE_TIMEOUT = int(os.environ.get("RAFIQ_UPLOAD_IDLE_TIMEOUT", "120"))  # ثانية من غير بيانات = اتقطع
CHUNK = 1024 * 1024                      # ميجا في المرة — مفيش قراءة كاملة في الرام
LOG_MAX_BYTES = 5 * 1024 * 1024

# حدود الشات
MAX_TEXT = 4000                          # أقصى طول للرسالة النصية (حرف)
MAX_ID_LEN = 64                          # room / sender
MAX_SENDER_NAME = 80
PROGRESS_MODULES = ("computer", "english")   # قايمة ثابتة — مفيش اسم جدول من الريكوست
MAX_PROGRESS_BYTES = 64 * 1024
REPORT_COUNT = 10                             # بلاغات في الساعة للحساب الواحد
MAX_CLIENT_ID = 128
MAX_JSON_BODY = 64 * 1024                # أقصى حجم لطلب JSON
DRAIN_LIMIT = 2 * 1024 * 1024             # لو الاتصال اترفض، نقرا الـbody لغاية الحجم ده عشان الرد يوصل
MAX_PAGE = 100                           # أقصى عدد رسايل في الرد
DEFAULT_PAGE = 50
RATE_COUNT = 50                          # ٥٠ رسالة
RATE_WINDOW = 60                         # في الدقيقة
KINDS = ("text", "voice", "file", "image")
ATTACHMENT_KINDS = ("voice", "file", "image")
MAX_ATTACHMENTS = 10                     # أقصى عدد مرفقات في رسالة واحدة
MAX_EMOJI = 64
REACT_COUNT = 200                        # رياكشنات في الدقيقة لكل عضو
ADMIN_LOGIN_COUNT = 10                 # محاولات دخول الأدمن في الساعة لكل IP
# عمر توكن الأدمن: قصير عمدًا. أي تسريب (أو نسخة احتياطية للجهاز) بيبقى بلا قيمة بعد ساعات.
ADMIN_SESSION_TTL = 8 * 3600
PREVIEW_LEN = 120
CODE_RE = re.compile(r"^\d{8}$")            # كود الدفعة: ٨ أرقام (نفس التطبيق)
ID_RE = re.compile(r"^[A-Za-z0-9_.:@\-]{1,%d}$" % MAX_ID_LEN)
CLIENT_ID_RE = re.compile(r"^[A-Za-z0-9_.:@\-]{1,%d}$" % MAX_CLIENT_ID)

# ملفات قاعدة الشات محجوزة — ممنوع رفعها أو تنزيلها أو حذفها من مسارات الملفات
RESERVED_FILES = {
    posixpath.basename(CHAT_DB),
    posixpath.basename(CHAT_DB) + "-wal",
    posixpath.basename(CHAT_DB) + "-shm",
}

# سياق التوقيع للطلب الحالي: كل thread بيخدم طلب واحد، فده آمن من غير أقفال.
# لما الطالب داخل بـFirebase/جلسة، file_url بيرجع رابط موقّع بدل ما يبعت توكن في الـURL.
_SIGN_CTX = threading.local()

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


def strip_path_query(raw):
    """بيشيل ?query أو #fragment من آخر مقطع في المسار بس.

    بيرجّع (المسار, None) لو مفيش حاجة اتشالت، أو (المسار بعد التنضيف, العلامة)
    لو فيه query في المقطع الأخير. العلامات اللي في مقاطع أعلى بتتساب زي ما هي.
    """
    if not isinstance(raw, str) or not raw:
        return raw, None
    start = raw.rfind("/") + 1
    marks = [pos for pos in (raw.find("?", start), raw.find("#", start)) if pos != -1]
    if not marks:
        return raw, None
    cut = min(marks)
    return raw[:cut], raw[cut]


def redact_path_query(raw):
    """نسخة آمنة للّوج: بتشيل قيمة الـquery (ممكن تكون توكن) وبتسيب علامتها وطولها."""
    if not isinstance(raw, str) or not raw:
        return raw
    start = raw.rfind("/") + 1
    marks = [pos for pos in (raw.find("?", start), raw.find("#", start)) if pos != -1]
    if not marks:
        return raw
    cut = min(marks)
    return "%s%s***%d" % (raw[:cut], raw[cut], len(raw) - cut - 1)


CORS_HEADERS = {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Headers": "Content-Type, X-Token, Authorization",
    "Access-Control-Allow-Methods": "GET, POST, PUT, DELETE, OPTIONS",
    "Access-Control-Max-Age": "86400",
}


def human_json(handler, payload, status=200, headers=None):
    body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    handler.send_response(status)
    handler.send_header("Content-Type", "application/json; charset=utf-8")
    handler.send_header("Content-Length", str(len(body)))
    handler.send_header("Cache-Control", "no-store")
    for name, value in CORS_HEADERS.items():
        handler.send_header(name, value)
    for name, value in (headers or {}).items():
        handler.send_header(name, value)
    handler.end_headers()
    handler.wfile.write(body)


# ---------------- الإعدادات ----------------
DEFAULT_CONFIG = {
    "auth_mode": "shared",              # shared | firebase | both
    "telegram_webhook_secret": "",       # سر مسار /bot/<secret> (فاضي = المسار مقفول)
    "telegram_webhook_on": False,           # البوت بيقرا من الطابور المحلي بدل getUpdates
    "firebase_project_id": "gen-lang-client-0819404609",
    "firebase_project_number": "538453565193",
    "firestore_database_id": "ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d",
    "membership_check": False,          # يتأكد من Firestore إن العضو في الدفعة (الشات)
    "membership_cache_seconds": 60,
    "file_scope": "cohort",              # cohort | open — عزل الملفات لكل دفعة
    "file_membership": True,             # تحقق العضوية في Firestore قبل أي ملف
    "session_ttl": 900,                  # عمر الجلسة القصيرة (ثانية) — ١٥ دقيقة
    "signed_url_ttl": 600,               # عمر الرابط الموقّع (ثانية) — ١٠ دقايق
    "signed_url_max_ttl": 3600,          # أقصى عمر مسموح لطلب رابط
    "session_secret": "",                # لو فاضي بيتولّد في ~/rafiq-server/session.secret
    "notify_enabled": True,              # إرسال الإشعارات متاح (محتاج fcm-service-account.json)
    "notify_watch": True,                # متابعة طلبات الانضمام من السيرفر لوحده
    "notify_poll_seconds": 60,           # كل قد إيه السيرفر يبص على الطلبات
    "notify_max_per_poll": 50,           # أقصى إشعارات في الدورة الواحدة (حماية من الطوفان)
    "notify_daily_cap": 2000,            # أقصى إشعار في اليوم للسيرفر كله
    "notify_prune_days": 7,              # التوكنات الأقدم من كده بتتشال في التنضيف
    "notify_messages": True,             # إشعار لكل رسالة/ملف جديد في شات الدفعة
    "livekit_token_ttl": 7200,          # صلاحية توكن دخول غرفة LiveKit (ثانية)
    "notify_calls": True,               # إشعار مكالمة جاية (عشان التليفون يرن والتطبيق مقفول)
    "call_notify_channel": "",          # قناة الرنين في التطبيق (فاضية = mutaalim_push_v1)
    "notify_shared_full": True,          # التوكن المشترك يبعت لأي حد (للتشخيص) — يتقفل في الإنتاج
    "purge_only_domain": "example.com",  # حذف الحسابات: النطاق المسموح بس (حاجز أمان)
    "ice_stun": ["stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"],
    "turn_url": "",                      # مثال: turns:global.relay.metered.ca:443?transport=tcp
    "turn_secret": "",                   # سر TURN REST (مش بيتطبع ولا بيوصل للتطبيق)
    "turn_ttl": 3600,
    # credentials ثابتة من مزوّد TURN (بدل TURN REST) — بتتبعت للتطبيق زي ما هي
    "turn_username": "",
    "turn_credential": "",
    # أو مزوّد بيدّي credentials عبر API (Metered وغيرة): السيرفر بيجيبها ويحفظها كاش
    "turn_api_url": "",                  # مثال: https://<app>.metered.live/api/v1/turn/credentials
    "turn_api_key": "",                  # المفتاح (مش بيتطبع ولا بيوصل للتطبيق)
    "turn_api_ttl": 600,                 # ثواني كاش الـcredentials من الـAPI
    "public_url": "https://2009.tail8bfb3b.ts.net",
    "bot_username": "motaaalim_helper_bot",
    "internal_secret": "",               # لو فاضي بيتولّد في ~/rafiq-server/internal.secret
    "admin_token": "",                   # سر مسارات /admin/* — فاضي = المسارات مقفولة (404)
    "admin_uids": [],                     # uids مسموح لها تحذف رسائل غيرها في الشات العام
    # دخول الأدمن من التطبيق: رقم الموبايل + رقم سري (الباسورد نفسه مش بيتخزن — بصمة PBKDF2 بس)
    "admin_phone": "",                    # مثال: +201007730570
    "admin_uid": "",                      # uid اللي الجلسة بتتربط بيه
    "admin_secret_hash": "",              # hex PBKDF2-HMAC-SHA256
    "admin_secret_salt": "",              # hex
    "admin_secret_iter": 200000,
    # كود إعداد لمرة واحدة: بيتولّد على السيرفر، المستخدم بيكتبه مرة واحدة في شاشة «أول مرة»
    "admin_setup_code": "",
    "admin_setup_used": False,
}

_CONFIG_CACHE = {"mtime": None, "data": None}


def write_config_keys(updates):
    """(ok, خطأ) — بيحدّث مفاتيح في config.json من غير ما يمسح الباقي.

    كتابة ذرّية: ملف مؤقت + rename، عشان لو الخدمة قرأت في النص متلاقيش ملف ناقص.
    """
    try:
        data = {}
        if os.path.exists(CONFIG_FILE):
            with open(CONFIG_FILE, "r", encoding="utf-8") as handle:
                loaded = json.load(handle)
            if isinstance(loaded, dict):
                data = loaded
        data.update(updates)
        temp = CONFIG_FILE + ".tmp"
        with open(temp, "w", encoding="utf-8") as handle:
            json.dump(data, handle, ensure_ascii=False, indent=2)
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temp, CONFIG_FILE)
        return True, None
    except Exception as error:  # noqa: BLE001
        return False, "مش قادر أكتب config.json: %s" % error


def normalize_phone(raw):
    """رقم موبايل زي ما اتكتب (أرقام + ممكن + في الأول). بيرجع None لو مش صالح."""
    if raw is None:
        return None
    text = str(raw).strip()
    plus = text.startswith("+")
    digits = "".join(ch for ch in text if ch.isdigit())
    if len(digits) < 8 or len(digits) > 16:
        return None
    return ("+" + digits) if plus else digits


def phone_key(raw):
    """مفتاح المقارنة: آخر ٩ أرقام. عشان ‎01007730570 و‎+201007730570 يبقوا نفس الرقم."""
    if raw is None:
        return None
    digits = "".join(ch for ch in str(raw) if ch.isdigit())
    if len(digits) < 9:
        return None
    return digits[-9:]


def current_config():
    """بيقرا config.json وبيعيد القراءة لو الملف اتغير (من غير restart)."""
    global _CONFIG_CACHE
    try:
        mtime = os.path.getmtime(CONFIG_FILE)
    except OSError:
        mtime = 0
    if _CONFIG_CACHE["data"] is not None and _CONFIG_CACHE["mtime"] == mtime:
        return _CONFIG_CACHE["data"]
    data = dict(DEFAULT_CONFIG)
    if mtime:
        try:
            with open(CONFIG_FILE, "r", encoding="utf-8") as handle:
                loaded = json.load(handle)
            if isinstance(loaded, dict):
                for key in DEFAULT_CONFIG:
                    if key in loaded:
                        data[key] = loaded[key]
        except Exception as error:  # noqa: BLE001
            LOG.warning("config.json فيه مشكلة: %s", error)
    _CONFIG_CACHE = {"mtime": mtime, "data": data}
    return data


# ---------------- Firebase ID token (JWT RS256) ----------------
GOOGLE_CERTS_URL = (
    "https://www.googleapis.com/robot/v1/metadata/x509/"
    "securetoken@system.gserviceaccount.com"
)
RSA_OID = bytes.fromhex("2a864886f70d010101")
SHA256_DIGEST_INFO = bytes.fromhex("3031300d060960864801650304020105000420")
_CERTS = {"data": {}, "expires": 0.0}
CERTS_CACHE_FILE = os.environ.get("RAFIQ_CERTS_CACHE") or os.path.join(DATA_DIR, "google-certs.json")


def certs_cache_read():
    """آخر مفاتيح اتخزنت على الديسك: (data, fetched_at) أو ({}, 0)."""
    try:
        with open(CERTS_CACHE_FILE, "r", encoding="utf-8") as handle:
            saved = json.load(handle)
    except (OSError, ValueError):
        return {}, 0.0
    if not isinstance(saved, dict):
        return {}, 0.0
    data = saved.get("data")
    if not isinstance(data, dict) or not data:
        return {}, 0.0
    try:
        fetched = float(saved.get("fetched_at") or 0)
    except (TypeError, ValueError):
        fetched = 0.0
    return data, fetched


def certs_cache_write(data):
    """بيحفظ المفاتيح ٦٠٠ عشان النت لو قطع أو الخدمة قامت من جديد تفضل بتوثّق."""
    temp = CERTS_CACHE_FILE + ".part"
    try:
        os.makedirs(os.path.dirname(CERTS_CACHE_FILE) or ".", exist_ok=True)
        with open(temp, "w", encoding="utf-8") as handle:
            json.dump({"fetched_at": time.time(), "data": data}, handle, ensure_ascii=False)
        os.chmod(temp, 0o600)
        os.replace(temp, CERTS_CACHE_FILE)
    except OSError as error:
        LOG.warning("مش قادر أحفظ مفاتيح جوجل على الديسك: %s", error)


def firebase_certs():
    """مفاتيح جوجل العامة (kid → شهادة PEM) مع كاش."""
    now = time.time()
    if _CERTS["data"] and now < _CERTS["expires"]:
        return _CERTS["data"]
    # النت قطع أو جوجل مش بترد؟ بنستخدم آخر نسخة محفوظة على الديسك بدل ما نرفض كل توكن.
    if not _CERTS["data"]:
        saved, fetched = certs_cache_read()
        if saved:
            _CERTS["data"] = saved
            _CERTS["expires"] = now + 300
            LOG.warning("مفاتيح جوجل من الكاش المحلي (آخر تحديث %s) — الشبكة مش متاحة",
                        time.strftime("%Y-%m-%d %H:%M", time.localtime(fetched)) if fetched else "مجهول")
            return saved
    url = os.environ.get("RAFIQ_FIREBASE_CERTS_URL") or GOOGLE_CERTS_URL
    max_age = 3600
    if url.startswith("file://"):
        with open(url[7:], "r", encoding="utf-8") as handle:
            raw = handle.read()
        max_age = 60
    else:
        request = urllib.request.Request(url, headers={"User-Agent": "rafiq-server"})
        with urllib.request.urlopen(request, timeout=10) as response:
            raw = response.read().decode("utf-8")
            match = re.search(r"max-age=(\d+)", response.headers.get("Cache-Control", ""))
            if match:
                max_age = int(match.group(1))
    data = json.loads(raw)
    if not isinstance(data, dict):
        raise ValueError("رد مفاتيح جوجل مش JSON object")
    _CERTS["data"] = data
    _CERTS["expires"] = now + max(60, min(max_age, 21600))
    if not url.startswith("file://"):
        certs_cache_write(data)
    return data


def _der_tlv(data, offset):
    """(tag, بداية القيمة, نهاية القيمة) لعنصر DER."""
    if offset + 2 > len(data):
        raise ValueError("DER قصير")
    tag = data[offset]
    offset += 1
    length = data[offset]
    offset += 1
    if length & 0x80:
        count = length & 0x7F
        if count == 0 or offset + count > len(data):
            raise ValueError("طول DER غلط")
        length = int.from_bytes(data[offset:offset + count], "big")
        offset += count
    if offset + length > len(data):
        raise ValueError("DER اتجاوز")
    return tag, offset, offset + length


def rsa_from_cert(pem):
    """(n, e) من شهادة X.509 بصيغة PEM — من غير مكتبات خارجية."""
    body = "".join(line for line in pem.splitlines() if "-----" not in line).strip()
    der = base64.b64decode(body)
    _tag, start, _end = _der_tlv(der, 0)              # Certificate
    _tag, tbs_start, tbs_end = _der_tlv(der, start)   # tbsCertificate
    index = tbs_start
    while index < tbs_end:
        tag, vstart, vend = _der_tlv(der, index)
        if tag == 0x30:
            try:
                inner_tag, inner_start, inner_end = _der_tlv(der, vstart)
                if inner_tag == 0x30:                  # AlgorithmIdentifier
                    oid_tag, oid_start, oid_end = _der_tlv(der, inner_start)
                    if oid_tag == 0x06 and der[oid_start:oid_end] == RSA_OID:
                        bit_tag, bit_start, _bit_end = _der_tlv(der, inner_end)
                        if bit_tag == 0x03:            # BIT STRING → RSAPublicKey
                            seq_tag, seq_start, _seq_end = _der_tlv(der, bit_start + 1)
                            if seq_tag == 0x30:
                                mod_tag, mod_start, mod_end = _der_tlv(der, seq_start)
                                exp_tag, exp_start, exp_end = _der_tlv(der, mod_end)
                                if mod_tag == 0x02 and exp_tag == 0x02:
                                    return (int.from_bytes(der[mod_start:mod_end], "big"),
                                            int.from_bytes(der[exp_start:exp_end], "big"))
            except ValueError:
                pass
        index = vend
    raise ValueError("مفيش مفتاح RSA في الشهادة")


def b64url_decode(text):
    padding = "=" * (-len(text) % 4)
    return base64.urlsafe_b64decode(text + padding)


def verify_firebase_token(token):
    """(info, خطأ) — بيتأكد من التوقيع والصلاحية والمشروع."""
    config = current_config()
    project = str(config.get("firebase_project_id") or "").strip()
    number = str(config.get("firebase_project_number") or "").strip()
    allowed = {value for value in (project, number) if value}
    if not allowed:
        return None, "firebase_project_id مش متظبط في config.json"
    parts = token.split(".")
    if len(parts) != 3:
        return None, "مش JWT"
    try:
        header = json.loads(b64url_decode(parts[0]))
        claims = json.loads(b64url_decode(parts[1]))
        signature = b64url_decode(parts[2])
    except Exception:  # noqa: BLE001
        return None, "JWT تالف"
    if not isinstance(header, dict) or not isinstance(claims, dict):
        return None, "JWT تالف"
    if header.get("alg") != "RS256":
        return None, "alg لازم RS256"
    kid = header.get("kid")
    try:
        certs = firebase_certs()
    except Exception as error:  # noqa: BLE001
        saved, _fetched = certs_cache_read()
        if saved:
            certs = saved
            LOG.warning("توثيق بمفاتيح محفوظة بعد فشل جلبها: %s", error)
        else:
            return None, "مش قادر أجيب مفاتيح جوجل: %s" % error
    pem = certs.get(kid) if isinstance(certs, dict) else None
    if not pem:  # يمكن مفتاح جديد اتضاف — نجدد مرة واحدة
        _CERTS["expires"] = 0.0
        try:
            pem = firebase_certs().get(kid)
        except Exception:  # noqa: BLE001
            pem = None
    if not pem:
        return None, "kid مش معروف"
    try:
        modulus, exponent = rsa_from_cert(pem)
    except Exception as error:  # noqa: BLE001
        return None, "شهادة مش مقروءة: %s" % error
    size = (modulus.bit_length() + 7) // 8
    if len(signature) != size:
        return None, "طول التوقيع غلط"
    digest = hashlib.sha256((parts[0] + "." + parts[1]).encode("ascii")).digest()
    padding = size - 3 - len(SHA256_DIGEST_INFO) - len(digest)
    if padding < 8:
        return None, "مفتاح صغير أوي"
    expected = b"\x00\x01" + b"\xff" * padding + b"\x00" + SHA256_DIGEST_INFO + digest
    actual = pow(int.from_bytes(signature, "big"), exponent, modulus).to_bytes(size, "big")
    if not hmac.compare_digest(actual, expected):
        return None, "التوقيع غلط"
    now = int(time.time())
    try:
        expires = int(claims.get("exp", 0))
        issued = int(claims.get("iat", 0))
    except (TypeError, ValueError):
        return None, "exp/iat غلط"
    if expires <= now:
        return None, "التوكن منتهي"
    if issued > now + 120:
        return None, "iat في المستقبل"
    audience = claims.get("aud")
    if audience not in allowed:
        return None, "aud مش بتاع المشروع"
    issuers = {"https://securetoken.google.com/" + value for value in allowed}
    if claims.get("iss") not in issuers:
        return None, "iss مش بتاع المشروع"
    uid = claims.get("sub") or claims.get("user_id")
    if not isinstance(uid, str) or not uid or len(uid) > 128:
        return None, "sub غلط"
    return {"uid": uid, "claims": claims}, None


# ---------------- عضوية الدفعة من Firestore ----------------
FIRESTORE_BASE = os.environ.get("RAFIQ_FIRESTORE_BASE") or "https://firestore.googleapis.com"
_MEMBER_CACHE = {}
_MEMBER_LOCK = threading.Lock()


def member_cache_get(key):
    now = time.time()
    with _MEMBER_LOCK:
        item = _MEMBER_CACHE.get(key)
        if item is None:
            return None
        if item[0] > now:
            return item[1]
        _MEMBER_CACHE.pop(key, None)
    return None


def member_cache_put(key, value, ttl):
    with _MEMBER_LOCK:
        if len(_MEMBER_CACHE) > 5000:
            now = time.time()
            for stale in [k for k, v in _MEMBER_CACHE.items() if v[0] <= now]:
                _MEMBER_CACHE.pop(stale, None)
        _MEMBER_CACHE[key] = (time.time() + ttl, value)


def firestore_get(id_token, path):
    """(status, json) — قراءة مستند من Firestore بتوكن المستخدم نفسه (القواعد بتتطبق)."""
    config = current_config()
    project = str(config.get("firebase_project_id") or "").strip()
    database = str(config.get("firestore_database_id") or "").strip()
    if not project:
        return 0, None
    url = "%s/v1/projects/%s/databases/%s/documents/%s" % (
        FIRESTORE_BASE.rstrip("/"), project, urllib.parse.quote(database, safe=""),
        urllib.parse.quote(path, safe="/"))
    request = urllib.request.Request(url, headers={
        "Authorization": "Bearer " + id_token,
        "User-Agent": "rafiq-server",
    })
    try:
        with urllib.request.urlopen(request, timeout=6) as response:
            return response.status, json.loads(response.read() or b"{}")
    except urllib.error.HTTPError as error:
        return error.code, None
    except Exception as error:  # noqa: BLE001
        LOG.warning("Firestore فشل: %s", error)
        return 0, None


def is_batch_member(id_token, uid, room, enforce=False):
    """عضو في الدفعة؟ بيقرا من Firestore: cohorts/{room}/members/{uid} أو groups/{room}.memberUids.

    enforce=True → التحقق إجباري (الملفات) ومش متأثر بمفتاح الشات membership_check.
    """
    config = current_config()
    if not enforce and not config.get("membership_check"):
        return True
    if not id_token or not uid or not room:
        return False
    key = uid + "|" + room
    cached = member_cache_get(key)
    if cached is not None:
        return cached
    ttl = int(config.get("membership_cache_seconds") or 60)
    status, _body = firestore_get(id_token, "cohorts/%s/members/%s" % (room, uid))
    if status == 200:
        member_cache_put(key, True, ttl)
        return True
    if status not in (403, 404):
        member_cache_put(key, False, 10)  # فشل شبكة → نقفل مؤقتًا
        return False
    status, body = firestore_get(id_token, "groups/%s" % room)
    if status == 200 and isinstance(body, dict):
        fields = body.get("fields") or {}
        values = (((fields.get("memberUids") or {}).get("arrayValue") or {}).get("values") or [])
        if any(item.get("stringValue") == uid for item in values if isinstance(item, dict)):
            member_cache_put(key, True, ttl)
            return True
        member_cache_put(key, False, 30)
        return False
    if status in (403, 404):
        member_cache_put(key, False, 30)
        return False
    member_cache_put(key, False, 10)
    return False


def is_batch_member_admin(uid, room):
    """عضوية الدفعة بصلاحية السيرفر — للجلسات اللي معاها id_token مش موجود.

    الجلسة بتشيل الدفعات اللي التطبيق صرّح بيها وقت إنشائها بس، فأي دفعة
    اتعملت بعد كده (أو تطبيق بيبعت قايمة فاضية) كانت بتترفض غلط بـ403.
    """
    if not uid or not room:
        return False
    key = "admin|" + uid + "|" + room
    cached = member_cache_get(key)
    if cached is not None:
        return cached
    ttl = int(current_config().get("membership_cache_seconds") or 60)
    status, fields = admin_get("cohorts/%s/members/%s" % (room, uid))
    if status == 200 and fields is not None:
        member_cache_put(key, True, ttl)
        return True
    if status not in (403, 404):
        member_cache_put(key, False, 10)      # مفيش صلاحية أدمن أو فشل شبكة
        return False
    status, fields = admin_get("groups/%s" % room)
    if status == 200 and isinstance(fields, dict):
        values = (((fields.get("memberUids") or {}).get("arrayValue") or {}).get("values") or [])
        if any(isinstance(item, dict) and item.get("stringValue") == uid for item in values):
            member_cache_put(key, True, ttl)
            return True
    member_cache_put(key, False, 30)
    return False


# ---------------- جلسات قصيرة العمر + روابط موقّعة + عزل المسارات ----------------
SESSION_SECRET_FILE = os.environ.get("RAFIQ_SESSION_SECRET_FILE") or os.path.join(BASE_DIR, "session.secret")
_SESSION = {"secret": None}


def session_secret():
    """سر توقيع الجلسات والروابط — مش بيطلع في أي رد ولا بيوصل للتطبيق."""
    if _SESSION["secret"]:
        return _SESSION["secret"]
    from_config = str(current_config().get("session_secret") or "").strip()
    if from_config:
        _SESSION["secret"] = from_config.encode("utf-8")
        return _SESSION["secret"]
    try:
        with open(SESSION_SECRET_FILE, "r", encoding="utf-8") as handle:
            stored = handle.read().strip()
        if stored:
            _SESSION["secret"] = stored.encode("utf-8")
            return _SESSION["secret"]
    except OSError:
        pass
    generated = os.urandom(32).hex()
    try:
        fd = os.open(SESSION_SECRET_FILE, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as handle:
            handle.write(generated + "\n")
    except OSError as error:
        LOG.warning("كتابة سر الجلسات فشلت: %s", error)
    _SESSION["secret"] = generated.encode("utf-8")
    return _SESSION["secret"]


def _b64url_encode(data):
    return base64.urlsafe_b64encode(data).decode("ascii").rstrip("=")


def session_ttl():
    try:
        value = int(current_config().get("session_ttl") or 900)
    except (TypeError, ValueError):
        value = 900
    return max(60, min(value, 3600))


def signed_ttl():
    try:
        value = int(current_config().get("signed_url_ttl") or 600)
    except (TypeError, ValueError):
        value = 600
    return max(30, min(value, 3600))


def signed_max_ttl():
    try:
        value = int(current_config().get("signed_url_max_ttl") or 3600)
    except (TypeError, ValueError):
        value = 3600
    return max(signed_ttl(), min(value, 86400))


def file_membership_on():
    """هل نتحقق من عضوية الدفعة قبل أي ملف؟ (افتراضي: آه)"""
    return bool(current_config().get("file_membership", True))


def file_scope_mode():
    return str(current_config().get("file_scope") or "cohort").lower()


def session_token(uid, cohorts, ttl, epoch=""):
    """جلسة موقّعة: s1.<base64(uid|exp|cohorts[|epoch])>.<hmac> — مربوطة بالـuid
    وبالدفعات المتحققة. جلسة الأدمن بتحمل كمان epoch مشتق من بصمة الباسورد، فأي
    تغيير للباسورد بيبطّل كل التوكنات القديمة فورًا."""
    expires = int(time.time()) + int(ttl)
    fields = ["v1", uid, str(expires), ",".join(sorted(cohorts))]
    if epoch:
        fields.append(str(epoch))
    payload = "|".join(fields)
    signature = hmac.new(session_secret(), payload.encode("utf-8"), hashlib.sha256).hexdigest()
    return "s1." + _b64url_encode(payload.encode("utf-8")) + "." + signature


def verify_session(token):
    """(info, خطأ) — info = {uid, exp, cohorts}."""
    if not isinstance(token, str) or not token.startswith("s1."):
        return None, "مش جلسة"
    parts = token.split(".")
    if len(parts) != 3:
        return None, "جلسة تالفة"
    try:
        payload = b64url_decode(parts[1]).decode("utf-8")
    except Exception:  # noqa: BLE001
        return None, "جلسة تالفة"
    bits = payload.split("|")
    if len(bits) not in (4, 5) or bits[0] != "v1":
        return None, "جلسة تالفة"
    expected = hmac.new(session_secret(), payload.encode("utf-8"), hashlib.sha256).hexdigest()
    if not hmac.compare_digest(expected, parts[2]):
        return None, "توقيع الجلسة غلط"
    try:
        expires = int(bits[2])
    except (TypeError, ValueError):
        return None, "جلسة تالفة"
    if expires <= int(time.time()):
        return None, "الجلسة انتهت — اعمل /auth/session من جديد"
    uid = bits[1]
    if not uid or len(uid) > 128:
        return None, "جلسة تالفة"
    cohorts = [item for item in bits[3].split(",") if item]
    epoch = bits[4] if len(bits) == 5 else ""
    return {"uid": uid, "exp": expires, "cohorts": cohorts, "epoch": epoch}, None


def admin_token_epoch():
    """بصمة قصيرة مشتقة من هاش باسورد الأدمن. بتتحط في توكن الأدمن، وبتتغير
    أوتوماتيك لما الباسورد يتغير — فالتوكنات القديمة بتبقى مرفوضة."""
    raw = str(current_config().get("admin_secret_hash") or "").strip()
    if not raw:
        return ""
    return hashlib.sha256(("admin-epoch|" + raw).encode("utf-8")).hexdigest()[:16]


def file_sig(path, uid, expires):
    """توقيع الرابط — مربوط بالمسار وصاحبه ووقت الانتهاء، فأي تغيير فيهم يلغيه."""
    message = "f1|%s|%s|%d" % (path, uid or "", int(expires))
    return hmac.new(session_secret(), message.encode("utf-8"), hashlib.sha256).hexdigest()


def verify_file_sig(path, uid, sig, expires):
    """(ok, خطأ) — الرابط الموقّع صالح؟"""
    if not sig or not expires:
        return False, "مفيش توقيع"
    try:
        expires_at = int(expires)
    except (TypeError, ValueError):
        return False, "توقيع تالف"
    if expires_at <= int(time.time()):
        return False, "الرابط انتهى — اطلب رابط جديد"
    expected = file_sig(path, uid, expires_at)
    if not hmac.compare_digest(expected, str(sig)):
        return False, "توقيع الرابط غلط"
    return True, ""


def path_scope(relative):
    """(نوع, معرّف) — batches/<id>/… أو groups/<id>/… أو users/<uid>/… أو (None, None)."""
    parts = relative.split("/")
    if len(parts) >= 2 and parts[0] in ("batches", "groups", "users"):
        return parts[0], parts[1]
    return None, None


def file_access(caller, relative):
    """(مسموح, سبب) — هل صاحب الطلب يقدر يوصل للمسار ده؟

    caller = {kind: shared|session|firebase, uid, cohorts, id_token}
    """
    if caller.get("kind") == "shared":
        return True, ""
    if file_scope_mode() == "open":
        return True, ""
    uid = caller.get("uid") or ""
    head, ident = path_scope(relative)
    if head in ("batches", "groups"):
        if ident in (caller.get("cohorts") or []):
            return True, ""
        # عضوية محلية (السيرفر عارف الدفعة) — من غير ما نسأل Firestore
        if head == "batches":
            known, role = local_batch_access(uid, ident)
            if known:
                if batch_can_view(role):
                    return True, ""
                return False, "مش عضو في %s" % ident
        if file_membership_on():
            if caller.get("id_token") and is_batch_member(caller["id_token"], uid, ident, enforce=True):
                return True, ""
            # الجلسة مفيهاش id_token: بنسأل Firestore بمفتاح السيرفر بدل ما نرفض
            if is_batch_member_admin(uid, ident):
                return True, ""
        return False, "مش عضو في %s" % ident
    if head == "users":
        if ident and ident == uid:
            return True, ""
        return False, "المسار ده مش بتاعك"
    return False, "المسار ده للسيرفر بس (التوكن المشترك)"


# ---------------- مسح دفعة كاملة (لصاحب الدفعة بس) ----------------
def batch_dir(cohort):
    """مسار مجلد الدفعة — بيمنع أي خروج بره مجلد البيانات."""
    relative = safe_rel_path("batches/%s" % cohort)
    if relative is None:
        return None
    absolute = os.path.realpath(os.path.join(DATA_DIR, relative))
    root = os.path.realpath(DATA_DIR)
    if absolute != os.path.join(root, "batches", cohort):
        return None
    return absolute


def batch_file_stats(cohort):
    """(عدد الملفات, مجموع البايتات) لملفات الدفعة."""
    target = batch_dir(cohort)
    if not target or not os.path.isdir(target):
        return 0, 0
    count = 0
    total = 0
    for current, _dirs, files in os.walk(target):
        for name in files:
            path = os.path.join(current, name)
            try:
                total += os.path.getsize(path)
            except OSError:
                continue
            count += 1
    return count, total


def purge_batch_files(cohort):
    """مسح كل ملفات batches/<id>/ — (مسح؟, عدد, بايت). مفيش رجوع."""
    target = batch_dir(cohort)
    if not target:
        return False, 0, 0
    if not os.path.isdir(target):
        return True, 0, 0
    count, total = batch_file_stats(cohort)
    shutil.rmtree(target, ignore_errors=True)
    return True, count, total


def purge_batch_chat(cohort):
    """مسح رسايل/مرفقات/رياكشنات الغرفة اللي اسمها = معرّف الدفعة (لو موجودة)."""
    conn = db()
    ids = [row["id"] for row in conn.execute("SELECT id FROM messages WHERE room = ?", (cohort,))]
    if ids:
        marks = ",".join("?" * len(ids))
        conn.execute("DELETE FROM reactions WHERE message_id IN (%s)" % marks, tuple(ids))
        conn.execute("DELETE FROM attachments WHERE message_id IN (%s)" % marks, tuple(ids))
        conn.execute("DELETE FROM messages WHERE room = ?", (cohort,))
    conn.execute("DELETE FROM reads WHERE room = ?", (cohort,))
    conn.execute("DELETE FROM calls WHERE room = ?", (cohort,))
    return len(ids)


REPO_SLUG = os.environ.get("RAFIQ_REPO") or "bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app"
SERVICE_NAME = os.environ.get("RAFIQ_SERVICE") or "mutaalim-storage"
RAW_SERVER_URL = ("https://raw.githubusercontent.com/%s/%%s/storage/server.py" % REPO_SLUG)
SHA40_RE = re.compile(r"^[0-9a-f]{40}$")
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
SECRET_FILES = ("token", "config.json", "fcm-service-account.json",
                os.path.join("data", "chat.db"))


def harden_files():
    """chmod 600 على الملفات الحساسة. بيسجل تحذير لو فشل — مش بيوقف السيرفر."""
    for relative in SECRET_FILES:
        path = os.path.join(BASE_DIR, relative)
        if not os.path.exists(path):
            continue
        try:
            os.chmod(path, 0o600)
        except OSError as error:  # noqa: BLE001
            LOG.warning("مش قادر أظبط صلاحيات %s: %s", path, error)


def deploy_server_file(sha, digest):
    """ينزّل storage/server.py من كوميت معيّن ويستبدل ملف السيرفر الشغال.

    الترتيب: تنزيل → تحقق sha256 → نسخة احتياطية → استبدال ذرّي → إعادة تشغيل الخدمة.
    لو إعادة التشغيل فشلت بيرجّع النسخة القديمة فورًا وبيرفع RuntimeError.
    """
    try:
        with urllib.request.urlopen(RAW_SERVER_URL % sha, timeout=60) as response:
            payload = response.read()
    except Exception as error:  # noqa: BLE001
        raise RuntimeError("تنزيل الملف فشل: %s" % error)
    actual = hashlib.sha256(payload).hexdigest()
    if actual != digest:
        raise RuntimeError("sha256 مش مطابق — المتوقع %s واللي نزل %s" % (digest, actual))
    match = re.search(rb'BUILD_TAG\s*=\s*"([^"]+)"', payload)
    new_build = match.group(1).decode("utf-8", "replace") if match else ""
    target = os.path.abspath(__file__)
    try:
        mode = os.stat(target).st_mode & 0o777
    except OSError:
        mode = 0o700
    backup = "%s.backup-%s" % (target, time.strftime("%Y%m%d-%H%M%S"))
    try:
        shutil.copy2(target, backup)
    except OSError as error:  # noqa: BLE001
        raise RuntimeError("مش قادر أعمل نسخة احتياطية: %s" % error)
    temp = target + ".new"
    try:
        with open(temp, "wb") as handle:
            handle.write(payload)
        os.chmod(temp, mode)
        os.replace(temp, target)
    except OSError as error:  # noqa: BLE001
        try:
            os.remove(temp)
        except OSError:
            pass
        raise RuntimeError("الاستبدال فشل: %s" % error)
    restart_error = ""
    try:
        result = subprocess.run(["sudo", "-n", "systemctl", "restart", SERVICE_NAME],
                                capture_output=True, text=True, timeout=90)
        failed = result.returncode != 0
        if failed:
            restart_error = (result.stderr or result.stdout or "").strip()[:300]
    except Exception as error:  # noqa: BLE001
        failed = True
        restart_error = str(error)[:300]
    if failed:
        try:
            shutil.copy2(backup, target)
        except OSError as error:  # noqa: BLE001
            LOG.error("رجوع الملف القديم فشل كمان: %s", error)
        raise RuntimeError("إعادة التشغيل فشلت (%s) — رجّعت الملف القديم" % restart_error)
    return {"from": BUILD_TAG, "to": new_build or "?", "backup": os.path.basename(backup)}


# ---------------- التحديث الذاتي من فرع مخصّص ----------------
# السيرفر بيقرا manifest موقّع من فرع مخصّص (server-auto) كل فترة. لو الـsha256
# اللي في الـmanifest مختلف عن الملف الشغال: بيتحقق من التوقيع بمفتاح RSA عام
# مدمج هنا، بينزّل الملف من نفس الفرع، بيتأكد إن sha256 مطابق للرقم الموقّع،
# بيتأكد إن الملف بيتصرّف (compile)، بياخد نسخة احتياطية، بيستبدل ذرّي، بيعيد
# التشغيل، وبيرجّع الملف القديم لو إعادة التشغيل فشلت.
#
# نفس الـmanifest ممكن يشيل بلوك "app" موقّع بتوقيع تاني: ملفات التطبيق (الـAPK)
# وlatest.json. السيرفر بينزّلها بنفسه من رابط https ويتحقق من sha256 قبل أي كتابة.
#
# الأمان: التوقيع هو البوابة. اللي عنده push على المستودع ما عندهوش المفتاح
# الخاص، فأي ملف بيحاول يدفعه بيترفض قبل أي كتابة على القرص.
AUTO_UPDATE_BRANCH = os.environ.get("RAFIQ_AUTO_BRANCH") or "server-auto"
AUTO_UPDATE_MANIFEST = os.environ.get("RAFIQ_AUTO_MANIFEST") or "storage/auto-update.json"
AUTO_UPDATE_SOURCE = os.environ.get("RAFIQ_AUTO_SOURCE") or "storage/server.py"
AUTO_UPDATE_BASE = (os.environ.get("RAFIQ_AUTO_BASE")
                    or "https://raw.githubusercontent.com/%s" % REPO_SLUG).rstrip("/")
AUTO_UPDATE_INTERVAL = int(os.environ.get("RAFIQ_AUTO_INTERVAL") or "1200")   # ٢٠ دقيقة
AUTO_UPDATE_MIN_IDLE = int(os.environ.get("RAFIQ_AUTO_MIN_IDLE") or "90")
AUTO_UPDATE_MAX_FAILS = 3
AUTO_UPDATE_APP_MAX_BYTES = 400 * 1024 * 1024
# للتجربة المحلية بس — الخدمة الحقيقية بتستخدم sudo -n systemctl
AUTO_UPDATE_RESTART_CMD = os.environ.get("RAFIQ_AUTO_RESTART_CMD") or ""
AUTO_UPDATE_PUBKEY_N = int(
    "CF1F2740F2F11619639D2E5A236AD80D8F7D0FE82F11EAF97A4435AC79D4B14D0967F7EE1A7C4710"
    "BD06A48190879DE6AE6A93364A5198AC80687D09B7112D6634DF6632FA50F7523D2691C0F57B1954"
    "31A17D4C97BA1820F5DFA95287BCF0A98748AB2FB1DAAF2839A106CA34D1E57AA58FC84DB415A41D"
    "3741A6F75A50C235BBDABCEA36BE13032A7B939FB389D8BD52757B3440A5E56380A9E539AB3E023D"
    "314019FA24DDD3D826A7F4D7299A24A0488BAF43C1D03D8423B099398184EBD491A46377921A8963"
    "D3ED008D7885B7EA94E59905CC01B17F8F00D1C33D81B0D3B111E9CAA830EF9B7C8BD88FEAFA61FF"
    "16211B4836CC95438046D248643861EB96747323DFBC55539F07C7403906E6168BE3C0D110F0B5C6"
    "E8C0F7EC2CA93BFA615EE5D40F54B31F8092B1DF3E7C63A16C7F77EF582EE6AEFAE532B390FB7FB6"
    "87CE2CE707B57BEA09C0DC3102937E1430ED60B0A0C3C90B836A39310B55E67C8DFF9E5D90AE83A2"
    "A4E1A4D1575A028D17BBC0403AF5B6B80DB58688682E69D7",
    16)
AUTO_UPDATE_PUBKEY_E = 65537
AUTO_UPDATE_STATE_FILE = (os.environ.get("RAFIQ_AUTO_STATE")
                          or os.path.join(BASE_DIR, "auto-update-state.json"))
_SHA256_PKCS1_PREFIX = bytes.fromhex("3031300d060960864801650304020105000420")
_AUTO_UPDATE = {"last_check": 0.0, "last_result": "", "busy": False}
_AUTO_UPDATE_LOCK = threading.Lock()
LAST_REQUEST_AT = [0.0]     # آخر طلب وصله السيرفر
LAST_WRITE_AT = [0.0]       # آخر طلب كتابة (POST/PUT/DELETE) — ده اللي بيأجّل restart


def _auto_update_stamp():
    return time.strftime("%Y-%m-%dT%H:%M:%S%z")


def auto_update_state_read():
    try:
        with open(AUTO_UPDATE_STATE_FILE, "r", encoding="utf-8") as handle:
            data = json.load(handle)
        return data if isinstance(data, dict) else {}
    except (OSError, ValueError):
        return {}


def auto_update_state_write(**updates):
    data = auto_update_state_read()
    data.update(updates)
    data["updated_at"] = _auto_update_stamp()
    temp = AUTO_UPDATE_STATE_FILE + ".tmp"
    try:
        with open(temp, "w", encoding="utf-8") as handle:
            json.dump(data, handle, ensure_ascii=False, indent=1)
        os.replace(temp, AUTO_UPDATE_STATE_FILE)
    except OSError as error:
        LOG.warning("auto-update: كتابة ملف الحالة فشلت: %s", error)
    return data


def auto_update_file_sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def rsa_sha256_verify(modulus, exponent, message, signature):
    """تحقق توقيع RSA PKCS#1 v1.5/SHA-256 من غير أي مكتبة خارجية."""
    if not signature:
        return False
    size = (modulus.bit_length() + 7) // 8
    if len(signature) != size:
        return False
    value = int.from_bytes(signature, "big")
    if value >= modulus:
        return False
    decoded = pow(value, exponent, modulus).to_bytes(size, "big")
    tail = _SHA256_PKCS1_PREFIX + hashlib.sha256(message).digest()
    padding = size - 3 - len(tail)
    if padding < 8:
        return False
    expected = b"\x00\x01" + (b"\xff" * padding) + b"\x00" + tail
    return hmac.compare_digest(decoded, expected)


def auto_update_url(branch, path):
    stamp = int(time.time())
    return "%s/%s/%s?cb=%d" % (AUTO_UPDATE_BASE, branch, path, stamp)


def auto_update_http_get(url, timeout=60):
    request = urllib.request.Request(url, headers={
        "Cache-Control": "no-cache",
        "Pragma": "no-cache",
        "User-Agent": "rafiq-auto-update",
    })
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return response.read()


def auto_update_fetch(target_path=None):
    """قراءة الـmanifest + التحقق من التوقيع + تنزيل الملف. مفيش أي كتابة هنا."""
    target = os.path.abspath(target_path or __file__)
    try:
        running = auto_update_file_sha256(target)
    except OSError as error:
        return {"ok": False, "stage": "running_sha", "error": str(error)[:200]}
    try:
        raw = auto_update_http_get(
            auto_update_url(AUTO_UPDATE_BRANCH, AUTO_UPDATE_MANIFEST), timeout=45)
    except Exception as error:  # noqa: BLE001
        return {"ok": False, "stage": "manifest", "error": str(error)[:300], "running_sha": running}
    try:
        manifest = json.loads(raw.decode("utf-8"))
    except (ValueError, UnicodeDecodeError) as error:
        return {"ok": False, "stage": "manifest_json", "error": str(error)[:200], "running_sha": running}
    if not isinstance(manifest, dict):
        return {"ok": False, "stage": "manifest_shape", "error": "manifest not an object",
                "running_sha": running}
    sha = str(manifest.get("sha256") or "").strip().lower()
    version = str(manifest.get("version") or "").strip()[:40]
    signature_text = str(manifest.get("signature") or "").strip()
    if not SHA256_RE.match(sha):
        return {"ok": False, "stage": "manifest_sha", "error": "sha256 is not 64 hex",
                "running_sha": running}
    if sha == running:
        return {"ok": True, "action": "up_to_date", "running_sha": running,
                "manifest_sha": sha, "version": version, "manifest": manifest}
    try:
        signature = base64.b64decode(signature_text.encode("ascii"), validate=True)
    except Exception:  # noqa: BLE001
        signature = b""
    if not rsa_sha256_verify(AUTO_UPDATE_PUBKEY_N, AUTO_UPDATE_PUBKEY_E,
                             sha.encode("ascii"), signature):
        return {"ok": False, "stage": "signature", "error": "manifest signature rejected",
                "running_sha": running, "manifest_sha": sha, "version": version,
                "manifest": manifest}
    try:
        payload = auto_update_http_get(
            auto_update_url(AUTO_UPDATE_BRANCH, AUTO_UPDATE_SOURCE), timeout=120)
    except Exception as error:  # noqa: BLE001
        return {"ok": False, "stage": "download", "error": str(error)[:300],
                "running_sha": running, "manifest_sha": sha, "version": version,
                "manifest": manifest}
    actual = hashlib.sha256(payload).hexdigest()
    if actual != sha:
        return {"ok": False, "stage": "download_sha", "error": "downloaded sha256 mismatch",
                "expected": sha, "actual": actual, "version": version, "manifest": manifest}
    try:
        compile(payload, target, "exec")
    except SyntaxError as error:
        return {"ok": False, "stage": "compile",
                "error": "%s (line %s)" % (error.msg, error.lineno),
                "manifest_sha": sha, "version": version, "manifest": manifest}
    return {"ok": True, "action": "update", "payload": payload, "running_sha": running,
            "manifest_sha": sha, "version": version, "manifest": manifest}


def install_server_payload(payload, target_path=None):
    """نسخة احتياطية → استبدال ذرّي → إعادة تشغيل → رجوع لو فشلت."""
    target = os.path.abspath(target_path or __file__)
    try:
        mode = os.stat(target).st_mode & 0o777
    except OSError:
        mode = 0o700
    backup = "%s.backup-%s" % (target, time.strftime("%Y%m%d-%H%M%S"))
    try:
        shutil.copy2(target, backup)
    except OSError as error:
        return {"ok": False, "error": "backup: %s" % error}
    temp = target + ".new"
    try:
        with open(temp, "wb") as handle:
            handle.write(payload)
        os.chmod(temp, mode)
        os.replace(temp, target)
    except OSError as error:
        try:
            os.remove(temp)
        except OSError:
            pass
        return {"ok": False, "error": "replace: %s" % error}
    argv = AUTO_UPDATE_RESTART_CMD.split() or ["sudo", "-n", "systemctl", "restart", SERVICE_NAME]
    try:
        result = subprocess.run(argv, capture_output=True, text=True, timeout=90)
        failed = result.returncode != 0
        detail = (result.stderr or result.stdout or "").strip()[:300] if failed else ""
    except Exception as error:  # noqa: BLE001
        failed, detail = True, str(error)[:300]
    if failed:
        try:
            shutil.copy2(backup, target)
        except OSError as error:
            LOG.error("auto-update: رجوع الملف القديم فشل كمان: %s", error)
            return {"ok": False, "error": "restart failed and rollback failed: %s" % detail,
                    "backup": os.path.basename(backup)}
        return {"ok": False, "error": "restart: %s" % detail, "rolled_back": True,
                "backup": os.path.basename(backup)}
    return {"ok": True, "backup": os.path.basename(backup)}


def auto_update_url_allowed(url):
    """https دايمًا. http مسموح على loopback بس (اختبار محلي) — والتوقيع هو البوابة."""
    lowered = str(url or "").strip().lower()
    if lowered.startswith("https://"):
        return True
    return (lowered.startswith("http://127.0.0.1") or lowered.startswith("http://localhost")
            or lowered.startswith("http://[::1]"))


def auto_update_app_canonical(app):
    return json.dumps(app, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")


def auto_update_app_state():
    """اللي موجود فعلًا في مجلد التطبيق: sha256 لكل ملف + latest.json الحالي."""
    state = {"files": {}, "latest": None}
    try:
        names = sorted(os.listdir(APP_DIR))
    except OSError:
        return state
    for name in names:
        if not APP_FILE_RE.match(name) or name.endswith(".part"):
            continue
        path = os.path.join(APP_DIR, name)
        if not os.path.isfile(path):
            continue
        try:
            state["files"][name] = auto_update_file_sha256(path)
        except OSError:
            continue
    try:
        with open(os.path.join(APP_DIR, "latest.json"), "r", encoding="utf-8") as handle:
            state["latest"] = json.load(handle)
    except (OSError, ValueError):
        state["latest"] = None
    return state


def auto_update_app_download(url, target, expect_sha):
    temp = target + ".part"
    digest = hashlib.sha256()
    size = 0
    request = urllib.request.Request(url, headers={"User-Agent": "rafiq-auto-update"})
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            with open(temp, "wb") as handle:
                while True:
                    chunk = response.read(1 << 20)
                    if not chunk:
                        break
                    size += len(chunk)
                    if size > AUTO_UPDATE_APP_MAX_BYTES:
                        raise RuntimeError("file larger than the limit")
                    digest.update(chunk)
                    handle.write(chunk)
        if digest.hexdigest() != expect_sha:
            raise RuntimeError("sha256 mismatch (%s)" % digest.hexdigest()[:12])
        os.replace(temp, target)
        return {"ok": True, "bytes": size}
    except Exception as error:  # noqa: BLE001
        try:
            os.remove(temp)
        except OSError:
            pass
        return {"ok": False, "error": str(error)[:200]}


def auto_update_app_sync(manifest):
    """مزامنة ملفات التطبيق من بلوك "app" الموقّع. مفيش كتابة قبل التحقق من التوقيع."""
    app = manifest.get("app")
    if not isinstance(app, dict):
        return None
    signature_text = str(manifest.get("app_signature") or "").strip()
    try:
        signature = base64.b64decode(signature_text.encode("ascii"), validate=True)
    except Exception:  # noqa: BLE001
        signature = b""
    digest = hashlib.sha256(auto_update_app_canonical(app)).hexdigest()
    if not rsa_sha256_verify(AUTO_UPDATE_PUBKEY_N, AUTO_UPDATE_PUBKEY_E,
                             digest.encode("ascii"), signature):
        return {"ok": False, "stage": "app_signature", "error": "app signature rejected"}
    latest = app.get("latest")
    files = app.get("files")
    if not isinstance(latest, dict) or not isinstance(files, list):
        return {"ok": False, "stage": "app_shape", "error": "app block malformed"}
    version_code = latest.get("versionCode")
    version_name = str(latest.get("versionName") or "").strip()
    # التطبيق بيقرا "apk" كمسار ("/app/rassala-4001.apk")، والملف نفسه اسم مسطّح
    apk_value = str(latest.get("apk") or "").strip()
    apk_name = apk_value
    for prefix in ("/app/", "app/"):
        if apk_name.startswith(prefix):
            apk_name = apk_name[len(prefix):]
            break
    apk_sha = str(latest.get("sha256") or "").strip().lower()
    if not isinstance(version_code, int) or isinstance(version_code, bool) or version_code <= 0:
        return {"ok": False, "stage": "app_version", "error": "versionCode must be a positive int"}
    if not version_name:
        return {"ok": False, "stage": "app_version", "error": "versionName is empty"}
    if not APP_FILE_RE.match(apk_name) or not SHA256_RE.match(apk_sha):
        return {"ok": False, "stage": "app_names", "error": "apk name or sha256 is invalid"}
    plan = []
    for item in files:
        if not isinstance(item, dict):
            return {"ok": False, "stage": "app_file", "error": "file entry is not an object"}
        name = str(item.get("name") or "").strip()
        sha = str(item.get("sha256") or "").strip().lower()
        url = str(item.get("url") or "").strip()
        if not APP_FILE_RE.match(name) or not SHA256_RE.match(sha):
            return {"ok": False, "stage": "app_file", "error": "bad name/sha256: %s" % name[:40]}
        if not auto_update_url_allowed(url):
            return {"ok": False, "stage": "app_url", "error": "url must be https"}
        plan.append({"name": name, "sha256": sha, "url": url})
    if apk_name not in {item["name"] for item in plan}:
        return {"ok": False, "stage": "app_plan", "error": "apk is not in the file list"}
    if str(latest.get("sha256") or "").strip().lower() not in {item["sha256"] for item in plan}:
        return {"ok": False, "stage": "app_plan", "error": "apk sha256 is not in the file list"}
    try:
        os.makedirs(APP_DIR, exist_ok=True)
    except OSError as error:
        return {"ok": False, "stage": "app_dir", "error": str(error)[:200]}
    existing = auto_update_app_state()["files"]
    downloaded = []
    for item in plan:
        target = os.path.join(APP_DIR, item["name"])
        if existing.get(item["name"]) == item["sha256"]:
            continue
        LOG.warning("auto-update: بننزّل ملف التطبيق %s", item["name"])
        outcome = auto_update_app_download(item["url"], target, item["sha256"])
        if not outcome.get("ok"):
            return {"ok": False, "stage": "app_download",
                    "error": "%s: %s" % (item["name"], outcome.get("error"))}
        downloaded.append({"name": item["name"], "bytes": outcome.get("bytes")})
    wanted = {"versionCode": version_code, "versionName": version_name,
              "apk": "/app/" + apk_name, "sha256": apk_sha}
    current = auto_update_app_state()["latest"]
    same = isinstance(current, dict) and all(
        str(current.get(key)) == str(wanted[key]) for key in wanted)
    if not same:
        temp = os.path.join(APP_DIR, "latest.json.part")
        with open(temp, "w", encoding="utf-8") as handle:
            json.dump(wanted, handle, ensure_ascii=False, indent=1)
        os.replace(temp, os.path.join(APP_DIR, "latest.json"))
    return {"ok": True, "action": "synced" if (downloaded or not same) else "current",
            "downloaded": downloaded, "latest": wanted}


def auto_update_version_key(text):
    """مفتاح مقارنة لنسخة زي 2027-01-01.2 — بيرجّع tuple أرقام أو None."""
    raw = str(text or "").strip()
    if not raw:
        return None
    pieces = raw.replace("_", ".").replace("-", ".").split(".")
    numbers = []
    for piece in pieces:
        if not piece.isdigit():
            return None
        numbers.append(int(piece))
    return tuple(numbers) if len(numbers) >= 3 else None


def auto_update_check(force=False, target_path=None):
    """دورة واحدة. force بيتخطى شرط السكون (مش شرط الأمان)."""
    if not _AUTO_UPDATE_LOCK.acquire(blocking=False):
        return {"ok": False, "stage": "busy"}
    try:
        now = time.time()
        _AUTO_UPDATE["last_check"] = now
        state = auto_update_state_read()
        result = auto_update_fetch(target_path=target_path)
        manifest = result.pop("manifest", None)
        app_result = None
        if isinstance(manifest, dict):
            try:
                app_result = auto_update_app_sync(manifest)
            except Exception as error:  # noqa: BLE001
                app_result = {"ok": False, "stage": "app_error", "error": str(error)[:200]}
            if app_result is not None:
                auto_update_state_write(
                    app_last_result=str(app_result.get("stage") or app_result.get("action") or ""),
                    app_error=str(app_result.get("error") or "")[:300],
                    app_latest=(app_result.get("latest") or {}).get("versionCode") or "")
                if app_result.get("action") == "synced":
                    LOG.warning("auto-update: ملفات التطبيق اتزامنت (%s)",
                                (app_result.get("latest") or {}).get("apk"))
                elif not app_result.get("ok"):
                    LOG.warning("auto-update: مزامنة التطبيق فشلت — %s", app_result.get("error"))
        manifest_sha = str(result.get("manifest_sha") or "")
        # ممنوع ننزل نسخة أقدم من الشغالة: راو جيت هاب بيخزّن ٥ دقايق، فممكن
        # يبان manifest قديم بعد دفعة — من غير الحاجز ده السيرفر يرجع نفسه لورا.
        running_key = auto_update_version_key(BUILD_TAG)
        target_key = auto_update_version_key(result.get("version"))
        if running_key and target_key and target_key < running_key:
            _AUTO_UPDATE["last_result"] = "downgrade_refused"
            auto_update_state_write(last_result="downgrade_refused",
                                    manifest_sha=manifest_sha,
                                    version=result.get("version", ""),
                                    last_check=_auto_update_stamp())
            LOG.warning("auto-update: مرفوض — الـmanifest بيشاور على نسخة أقدم (%s < %s)",
                        result.get("version"), BUILD_TAG)
            return {"ok": False, "stage": "downgrade_refused",
                    "manifest_sha": manifest_sha, "app": app_result}
        if manifest_sha and state.get("failed_sha") == manifest_sha:
            fails = int(state.get("fails") or 0)
            if fails >= AUTO_UPDATE_MAX_FAILS and result.get("action") == "update":
                _AUTO_UPDATE["last_result"] = "gave_up"
                auto_update_state_write(last_result="gave_up", fails=fails,
                                        last_check=_auto_update_stamp())
                LOG.error("auto-update: %s فشل %d مرات — وقفت المحاولة لحد ما تيجي نسخة جديدة",
                          manifest_sha[:12], fails)
                return {"ok": False, "stage": "gave_up", "fails": fails,
                        "manifest_sha": manifest_sha, "app": app_result}
        if not result.get("ok") or result.get("action") != "update":
            label = str(result.get("stage") or result.get("action") or "unknown")
            _AUTO_UPDATE["last_result"] = label
            auto_update_state_write(last_result=label,
                                    running_sha=result.get("running_sha", ""),
                                    manifest_sha=manifest_sha,
                                    version=result.get("version", ""),
                                    error=str(result.get("error") or "")[:300],
                                    last_check=_auto_update_stamp())
            if result.get("stage") == "signature":
                LOG.error("auto-update: توقيع الـmanifest مرفوض (manifest=%s)", manifest_sha[:12])
            elif result.get("stage"):
                LOG.warning("auto-update: %s — %s", result.get("stage"), result.get("error"))
            result["app"] = app_result
            return result
        # السكون المحسوب على طلبات الكتابة بس: قراءة حالة (/health أو /batch) مش
        # سبب كافي نأجّل restart، وكانت هي اللي حبست التحديث قبل كده.
        idle = now - float(LAST_WRITE_AT[0] or 0.0)
        # لو السيرفر مش بيسكن أبدًا (تطبيق بيكتب كل شوية) ما نفضلش بنأجّل للأبد:
        # بعد ٣ تأجيلات لنفس النسخة بننزّل ونعمل restart مهما كان فيه طلبات.
        deferred = int(state.get("deferred_count") or 0)
        if state.get("deferred_sha") != manifest_sha:
            deferred = 0
        if not force and idle < AUTO_UPDATE_MIN_IDLE and deferred < 3:
            _AUTO_UPDATE["last_result"] = "deferred"
            auto_update_state_write(last_result="deferred", manifest_sha=manifest_sha,
                                    deferred_sha=manifest_sha, deferred_count=deferred + 1,
                                    idle_seconds=round(idle, 1),
                                    last_check=_auto_update_stamp())
            return {"ok": True, "stage": "deferred", "idle": round(idle, 1),
                    "manifest_sha": manifest_sha, "app": app_result}
        LOG.warning("auto-update: بنزّل %s (%s) — الشغال %s",
                    result.get("version") or "?", manifest_sha[:12],
                    str(result.get("running_sha") or "")[:12])
        install = install_server_payload(result["payload"], target_path=target_path)
        if install.get("ok"):
            _AUTO_UPDATE["last_result"] = "applied"
            auto_update_state_write(last_result="applied", manifest_sha=manifest_sha,
                                    version=result.get("version", ""), fails=0, failed_sha="",
                                    deferred_count=0, deferred_sha="",
                                    applied_at=_auto_update_stamp(),
                                    backup=install.get("backup", ""),
                                    last_check=_auto_update_stamp())
            LOG.warning("auto-update: اتطبّق %s — الخدمة هتقوم على النسخة الجديدة",
                        manifest_sha[:12])
            return {"ok": True, "stage": "applied", "manifest_sha": manifest_sha,
                    "backup": install.get("backup"), "app": app_result}
        fails = int(state.get("fails") or 0) + 1 if state.get("failed_sha") == manifest_sha else 1
        _AUTO_UPDATE["last_result"] = "failed"
        auto_update_state_write(last_result="failed", failed_sha=manifest_sha, fails=fails,
                                error=str(install.get("error"))[:300],
                                last_check=_auto_update_stamp())
        LOG.error("auto-update: فشل (%s) — محاولة %d من %d", install.get("error"),
                  fails, AUTO_UPDATE_MAX_FAILS)
        return {"ok": False, "stage": "install", "error": install.get("error"),
                "fails": fails, "app": app_result}
    finally:
        _AUTO_UPDATE_LOCK.release()


def auto_update_status():
    state = auto_update_state_read()
    try:
        running = str((build_fingerprint() or {}).get("build_hash") or "")
    except Exception:  # noqa: BLE001
        running = ""
    app_state = auto_update_app_state()
    return {"enabled": True,
            "branch": AUTO_UPDATE_BRANCH,
            "interval_seconds": AUTO_UPDATE_INTERVAL,
            "running_sha": running,
            "manifest_sha": state.get("manifest_sha") or "",
            "version": state.get("version") or "",
            "last_result": _AUTO_UPDATE.get("last_result") or state.get("last_result") or "",
            "last_check": state.get("last_check") or "",
            "applied_at": state.get("applied_at") or "",
            "fails": state.get("fails") or 0,
            "error": state.get("error") or "",
            "app_last_result": state.get("app_last_result") or "",
            "app_latest": app_state.get("latest"),
            "app_files": sorted(app_state.get("files") or {})}


def auto_update_loop():
    time.sleep(90)     # أول فحص بعد دقيقة ونص من بدء الخدمة
    while True:
        try:
            auto_update_check()
        except Exception as error:  # noqa: BLE001
            LOG.warning("auto-update: دورة فشلت: %s", error)
        time.sleep(max(300, AUTO_UPDATE_INTERVAL))


def start_auto_update():
    thread = threading.Thread(target=auto_update_loop, name="auto-update", daemon=True)
    thread.start()
    return thread


DMI_MEMORY_TYPES = {
    0x01: "Other", 0x02: "Unknown", 0x03: "DRAM", 0x0F: "SDRAM", 0x11: "RDRAM",
    0x12: "DDR", 0x13: "DDR2", 0x14: "DDR2 FB-DIMM", 0x18: "DDR3", 0x19: "FBD2",
    0x1A: "DDR4", 0x1B: "LPDDR", 0x1C: "LPDDR2", 0x1D: "LPDDR3", 0x1E: "LPDDR4",
    0x1F: "Logical non-volatile device", 0x20: "HBM", 0x21: "HBM2",
    0x22: "DDR5", 0x23: "LPDDR5",
}
DMI_FORM_FACTORS = {
    0x01: "Other", 0x02: "Unknown", 0x07: "SIMM", 0x08: "DIMM", 0x09: "TSOP",
    0x0A: "PGA", 0x0B: "RIMM", 0x0C: "SODIMM", 0x0D: "SRIMM", 0x0E: "SMD",
    0x0F: "SSMP", 0x10: "QFP", 0x11: "TQFP", 0x12: "SOJ", 0x13: "LGA",
    0x14: "FB-DIMM", 0x15: "Die",
}


def read_text_file(path, limit=4096):
    """نص ملف صغير، أو None لو الملف مش موجود/مش مقروء. مفيش أي استثناء بيطلع بره."""
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as handle:
            return handle.read(limit).strip()
    except OSError:
        return None


def meminfo_kb(key):
    try:
        with open("/proc/meminfo", "r", encoding="utf-8", errors="replace") as handle:
            for line in handle:
                if line.startswith(key + ":"):
                    parts = line.split()
                    if len(parts) >= 2 and parts[1].isdigit():
                        return int(parts[1])
    except OSError:
        return None
    return None


def parse_dmi_type17(blob):
    """موديول رام واحد من بلوب SMBIOS type 17 الخام. بيرجّع dict أو None لو البلوب مش مفهوم."""
    if len(blob) < 0x15:
        return None
    length = blob[1]
    if length < 0x15 or length > len(blob):
        return None
    strings = []
    if length < len(blob):
        tail = blob[length:]
        strings = [part.decode("utf-8", "replace").strip() for part in tail.split(b"\x00")]

    def s_at(index):
        if 1 <= index <= len(strings):
            value = strings[index - 1]
            return value or None
        return None

    size = int.from_bytes(blob[0x0C:0x0E], "little")
    size_mb = None
    if size not in (0, 0xFFFF):
        size_mb = (size & 0x7FFF) // 1024 if size & 0x8000 else size
    memory_type = blob[0x12] if length > 0x12 else None
    speed = int.from_bytes(blob[0x15:0x17], "little") if length >= 0x17 else None
    configured = int.from_bytes(blob[0x1C:0x1E], "little") if length >= 0x1E else None
    form = blob[0x0E] if length > 0x0E else None
    return {
        "handle": int.from_bytes(blob[0x02:0x04], "little") if len(blob) >= 4 else None,
        "size_mb": size_mb,
        "form_factor": DMI_FORM_FACTORS.get(form, form),
        "locator": s_at(blob[0x10]) if length > 0x10 else None,
        "bank_locator": s_at(blob[0x11]) if length > 0x11 else None,
        "memory_type": DMI_MEMORY_TYPES.get(memory_type, memory_type),
        "speed_mts": speed,
        "configured_speed_mts": configured,
        "manufacturer": s_at(blob[0x17]) if length > 0x17 else None,
        "part_number": s_at(blob[0x1A]) if length > 0x1A else None,
        "rank": blob[0x1B] if length > 0x1B else None,
    }


def dmi_memory_modules():
    """كل موديولات الرام من /sys/firmware/dmi/entries/17-*/raw. أي مشكلة → []."""
    modules = []
    for path in sorted(glob.glob("/sys/firmware/dmi/entries/17-*/raw")):
        try:
            with open(path, "rb") as handle:
                blob = handle.read()
        except OSError:
            continue
        parsed = parse_dmi_type17(blob)
        if parsed:
            modules.append(parsed)
    return modules


class SetupBusy(RuntimeError):
    """فيه تثبيت شغال بالفعل — الرد 409 مش خطأ في الطلب."""


SETUP_SCRIPTS = {"edge-tts": "setup-edge-tts.sh",
                 "tts-selftest": "setup-tts-selftest.sh",
                 "model": "setup-model.sh",
                 "model-small": "setup-model-small.sh",
                 "model-1.7b": "setup-model-1.7b.sh",
                 "bot": "setup-bot.sh",
                 "watchdog": "setup-watchdog.sh",
                 "voice-probe": "voice-probe.sh",
                 "voice": "setup-voice.sh",
                 "voice-tune": "setup-voice-tune.sh",
                 "voice-off": "setup-voice-off.sh",
                 "llama": "setup-llama.sh",
                 "speedtest-off": "setup-speedtest-off.sh",
                 "purge-orphans": "setup-purge-orphans.sh",
                 "adhan-catalog": "setup-adhan-catalog.sh",
                 "adhan-prune": "setup-adhan-prune.sh",
                 "call-turn": "setup-call-turn.sh",
                 "llama-diag": "setup-llama-diag.sh",
                 "maint": "setup-maint.sh",
                 "phone": "setup-phone.sh",
                 "net-guard": "setup-net-guard.sh"}
_SETUP_LOCK = threading.Lock()
_SETUP_STATE = {"name": "", "state": "idle", "returncode": None,
                "started_at": None, "ended_at": None}


def setup_log_path(name):
    return os.path.join(BASE_DIR, "setup-%s.log" % name)


def setup_state():
    """آخر حالة تثبيت + آخر ٤٠ سطر من اللوج بتاعه."""
    with _SETUP_LOCK:
        state = dict(_SETUP_STATE)
    tail = []
    if state["name"]:
        try:
            with open(setup_log_path(state["name"]), "r", encoding="utf-8",
                      errors="replace") as handle:
                tail = handle.read().splitlines()[-40:]
        except OSError:
            tail = []
    state["log"] = tail
    return state


def start_setup(name, sha):
    """بينزّل setup-<name>.sh من الكوميت المطلوب ويشغّله في ثريد. بيرجّع مسار اللوج.

    مفيش أي وسيلة تمرير args أو cmd من الريكوست — الاسم من الـwhitelist والـsha بس.
    """
    file_name = SETUP_SCRIPTS[name]
    url = "https://raw.githubusercontent.com/%s/%s/storage/%s" % (REPO_SLUG, sha, file_name)
    script = os.path.join("/tmp", "rafiq-setup-%s.sh" % name)
    try:
        with urllib.request.urlopen(url, timeout=60) as response:
            payload = response.read()
    except Exception as error:  # noqa: BLE001
        raise RuntimeError("تنزيل السكربت فشل: %s" % error)
    if not payload:
        raise RuntimeError("السكربت اللي نزل فاضي: %s" % file_name)
    try:
        with open(script, "wb") as handle:
            handle.write(payload)
        os.chmod(script, 0o700)
    except OSError as error:  # noqa: BLE001
        raise RuntimeError("مش قادر أكتب السكربت: %s" % error)
    LOG.info("setup %s: نزّل %s (%d بايت) من %s", name, file_name, len(payload), sha[:10])
    log_path = setup_log_path(name)
    with _SETUP_LOCK:
        if _SETUP_STATE["state"] == "running":
            raise SetupBusy("فيه تثبيت شغال دلوقتي: %s" % _SETUP_STATE["name"])
        _SETUP_STATE.update({"name": name, "state": "running", "returncode": None,
                             "started_at": int(time.time()), "ended_at": None})
    # الـsha بيوصل للسكربت كـenv عشان ينزّل من الكوميت ده بالظبط مش من الفرع (كاش الـCDN).
    # sudo بيشيل الـenv الافتراضي، فبنمرّره صريح في الأمر نفسه.
    command = ["bash", script]
    child_env = dict(os.environ, RAFIQ_SETUP_SHA=sha)
    if os.geteuid() == 0:
        command = ["sudo", "-n", "-u", "et", "env", "RAFIQ_SETUP_SHA=%s" % sha, "bash", script]

    def worker():
        code = -1
        try:
            with open(log_path, "wb") as log:
                code = subprocess.call(command, stdout=log, stderr=subprocess.STDOUT,
                                       cwd=BASE_DIR, timeout=3600, env=child_env)
        except subprocess.TimeoutExpired:
            code = -2
        except Exception as error:  # noqa: BLE001
            LOG.error("setup %s وقع: %s", name, error)
            code = -1
        with _SETUP_LOCK:
            _SETUP_STATE.update({"state": "finished" if code == 0 else "failed",
                                 "returncode": code, "ended_at": int(time.time())})

    threading.Thread(target=worker, name="setup-" + name, daemon=True).start()
    return log_path


def admin_cohorts_list():
    """كل دفعة في الداتابيز المحلية بأعدادها — لمسارات الأدمن بس."""
    conn = db()
    rows = conn.execute(
        "SELECT c.id, c.title, c.created_at,"
        " (SELECT COUNT(*) FROM cohort_members m WHERE m.cohort_id = c.id) AS members,"
        " (SELECT COUNT(*) FROM messages g WHERE g.room = c.id) AS messages,"
        " (SELECT COUNT(*) FROM cohort_bans b WHERE b.cohort_id = c.id) AS bans"
        " FROM cohorts c ORDER BY c.created_at DESC").fetchall()
    return [{"id": row["id"], "title": row["title"], "members": row["members"],
             "messages": row["messages"], "bans": row["bans"],
             "created_at": row["created_at"]} for row in rows]


def admin_delete_cohort(cohort):
    """مسح دفعة واحدة: صفوفها + حظرها + شاتها + ملفات batches/<id>/ — بيرجّع الأعداد."""
    conn = db()
    existed = conn.execute("SELECT 1 FROM cohorts WHERE id = ?", (cohort,)).fetchone() is not None
    counts = delete_batch_rows(conn, cohort)
    counts["cohort_bans"] = conn.execute(
        "DELETE FROM cohort_bans WHERE cohort_id = ?", (cohort,)).rowcount
    removed, files, size = purge_batch_files(cohort)
    counts["files"] = files
    counts["bytes"] = size
    counts["files_removed"] = bool(removed)
    return existed, counts


def delete_batch_rows(conn, cohort):
    """مسح كل صفوف الدفعة (أعضاء، طلبات، أحداث، شات، مكالمات) — بيرجّع الأعداد."""
    counts = {"members": 0, "requests": 0, "events": 0, "messages": 0, "attachments": 0,
              "reactions": 0, "reads": 0, "calls": 0, "notify_state": 0}
    ids = [row["id"] for row in conn.execute(
        "SELECT id FROM messages WHERE room = ?", (cohort,))]
    if ids:
        marks = ",".join("?" * len(ids))
        counts["reactions"] = conn.execute(
            "DELETE FROM reactions WHERE message_id IN (%s)" % marks, tuple(ids)).rowcount
        counts["attachments"] = conn.execute(
            "DELETE FROM attachments WHERE message_id IN (%s)" % marks, tuple(ids)).rowcount
        counts["messages"] = conn.execute(
            "DELETE FROM messages WHERE room = ?", (cohort,)).rowcount
    counts["reads"] = conn.execute("DELETE FROM reads WHERE room = ?", (cohort,)).rowcount
    counts["calls"] = conn.execute("DELETE FROM calls WHERE room = ?", (cohort,)).rowcount
    counts["members"] = conn.execute(
        "DELETE FROM cohort_members WHERE cohort_id = ?", (cohort,)).rowcount
    counts["requests"] = conn.execute(
        "DELETE FROM cohort_requests WHERE cohort_id = ?", (cohort,)).rowcount
    counts["events"] = conn.execute(
        "DELETE FROM batch_events WHERE cohort_id = ?", (cohort,)).rowcount
    counts["notify_state"] = conn.execute(
        "DELETE FROM notify_state WHERE cohort = ?", (cohort,)).rowcount
    conn.execute("DELETE FROM op_log WHERE cohort_id = ?", (cohort,))
    conn.execute("DELETE FROM cohorts WHERE id = ?", (cohort,))
    return counts


# ---------------- إشعارات FCM (HTTP v1) من غير أي مكتبة خارجية ----------------
FCM_KEY_FILE = os.environ.get("RAFIQ_FCM_KEY_FILE") or os.path.join(BASE_DIR, "fcm-service-account.json")
OAUTH_BASE = os.environ.get("RAFIQ_OAUTH_BASE") or "https://oauth2.googleapis.com"
FCM_BASE = os.environ.get("RAFIQ_FCM_BASE") or "https://fcm.googleapis.com"
SCOPE_MESSAGING = "https://www.googleapis.com/auth/firebase.messaging"
SCOPE_DATASTORE = "https://www.googleapis.com/auth/datastore"
SCOPE_IDENTITY = "https://www.googleapis.com/auth/identitytoolkit"
SCOPE_STORAGE = "https://www.googleapis.com/auth/devstorage.read_only"
STORAGE_BASE = os.environ.get("RAFIQ_STORAGE_BASE") or "https://storage.googleapis.com"
IDENTITY_BASE = os.environ.get("RAFIQ_IDENTITY_BASE") or "https://identitytoolkit.googleapis.com"
NOTIFY_SCOPES = (SCOPE_MESSAGING, SCOPE_DATASTORE)
_FCM_KEY = {"mtime": None, "data": None}
_SA_TOKEN = {}
_SA_LOCK = threading.Lock()


def fcm_key():
    """service account بتاع Firebase (JSON) — من اللابتوب بس، مش في git ولا في أي رد."""
    try:
        mtime = os.path.getmtime(FCM_KEY_FILE)
    except OSError:
        return None
    if _FCM_KEY["data"] is not None and _FCM_KEY["mtime"] == mtime:
        return _FCM_KEY["data"]
    try:
        with open(FCM_KEY_FILE, "r", encoding="utf-8") as handle:
            data = json.load(handle)
    except Exception as error:  # noqa: BLE001
        LOG.warning("ملف service account مش مقروء: %s", error)
        return None
    if not isinstance(data, dict) or not data.get("private_key") or not data.get("client_email"):
        LOG.warning("ملف service account ناقص (private_key/client_email)")
        return None
    _FCM_KEY["data"] = data
    _FCM_KEY["mtime"] = mtime
    return data


def fcm_ready():
    """إرسال الإشعارات متاح؟ (مفتاح موجود + المفتاح في الإعدادات + المشروع معروف)"""
    return bool(fcm_key()) and bool(current_config().get("notify_enabled", True))


def _pem_der(pem):
    body = "".join(line.strip() for line in pem.strip().splitlines() if "-----" not in line)
    return base64.b64decode(body)


def _der_int(data, offset):
    tag, start, end = _der_tlv(data, offset)
    if tag != 0x02:
        raise ValueError("مش INTEGER")
    return int.from_bytes(data[start:end], "big"), end


def _rsa_private_der(der):
    """(n, d) من RSAPrivateKey DER — بيفكّ PKCS#8 بردو."""
    tag, start, _end = _der_tlv(der, 0)
    if tag != 0x30:
        raise ValueError("DER مش sequence")
    offset = start
    _version, offset = _der_int(der, offset)
    tag2, _s2, end2 = _der_tlv(der, offset)
    if tag2 == 0x30:  # PKCS#8: version, AlgorithmIdentifier, OCTET STRING { RSAPrivateKey }
        offset = end2
        tag3, start3, end3 = _der_tlv(der, offset)
        if tag3 != 0x04:
            raise ValueError("PKCS#8 مفيهوش OCTET STRING")
        return _rsa_private_der(der[start3:end3])
    # PKCS#1: version, n, e, d, p, q, dp, dq, qinv
    modulus, offset = _der_int(der, offset)
    _exponent, offset = _der_int(der, offset)
    private, offset = _der_int(der, offset)
    return modulus, private


def rsa_sign_sha256(pem, message):
    """توقيع RS256 (PKCS#1 v1.5) بـpow() — نفس أسلوب التحقق الموجود، من غير pip."""
    modulus, private = _rsa_private_der(_pem_der(pem))
    size = (modulus.bit_length() + 7) // 8
    digest = hashlib.sha256(message).digest()
    padding = size - 3 - len(SHA256_DIGEST_INFO) - len(digest)
    if padding < 8:
        raise ValueError("مفتاح صغير أوي")
    block = b"\x00\x01" + b"\xff" * padding + b"\x00" + SHA256_DIGEST_INFO + digest
    return pow(int.from_bytes(block, "big"), private, modulus).to_bytes(size, "big")


def service_jwt(key, scopes, lifetime=3600):
    """JWT للـOAuth2 (jwt-bearer grant) موقّع بمفتاح الـservice account."""
    now = int(time.time())
    header = {"alg": "RS256", "typ": "JWT"}
    if key.get("private_key_id"):
        header["kid"] = key["private_key_id"]
    claims = {
        "iss": key["client_email"],
        "scope": " ".join(scopes),
        "aud": key.get("token_uri") or (OAUTH_BASE + "/token"),
        "iat": now,
        "exp": now + lifetime,
    }
    message = (_b64url_encode(json.dumps(header).encode("utf-8")) + "."
               + _b64url_encode(json.dumps(claims).encode("utf-8")))
    signature = rsa_sign_sha256(key["private_key"], message.encode("ascii"))
    return message + "." + _b64url_encode(signature)


def _storage_get(path, token, timeout=30):
    """GET على Storage JSON API — (json, خطأ). قراية بس."""
    request = urllib.request.Request(
        STORAGE_BASE.rstrip("/") + path,
        headers={"Authorization": "Bearer " + token, "User-Agent": "rafiq-server"})
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return json.loads(response.read() or b"{}"), None
    except urllib.error.HTTPError as error:
        detail = error.read()[:300].decode("utf-8", "replace")
        return None, "Storage رفض (%d): %s" % (error.code, detail)
    except Exception as error:  # noqa: BLE001
        return None, "مش قادر أوصل Storage: %s" % error


def storage_bucket(token, project_id):
    """اسم الـbucket الافتراضي: من قايمة المشروع، وإلا من الأسماء المتوقعة."""
    names = []
    payload, error = _storage_get("/storage/v1/b?project=" + urllib.parse.quote(project_id or ""), token)
    if payload is not None:
        names = [item.get("name") or "" for item in (payload.get("items") or [])]
    candidates = [name for name in names if name.endswith(".appspot.com") or
                  name.endswith(".firebasestorage.app")]
    for name in candidates:
        return name, None
    for name in (project_id + ".firebasestorage.app", project_id + ".appspot.com"):
        if not project_id:
            continue
        meta, _meta_error = _storage_get("/storage/v1/b/" + urllib.parse.quote(name, safe=""), token)
        if meta and meta.get("name"):
            return meta["name"], None
    if names:
        return names[0], None
    return "", error or "مفيش bucket في المشروع"


def storage_inventory(max_objects=200000):
    """جرد Firebase Storage: العدد والحجم والتوزيع بالبادئات. قراية بس، مفيش تنزيل."""
    key = fcm_key()
    if not key:
        return None, "مفيش fcm-service-account.json على السيرفر"
    project_id = str(key.get("project_id") or "")
    token, error = service_access_token((SCOPE_STORAGE,))
    if error:
        return None, error
    bucket, bucket_error = storage_bucket(token, project_id)
    if not bucket:
        return None, bucket_error or "مش لاقي الـbucket"
    count = 0
    total_bytes = 0
    by_top = {}
    by_second = {}
    by_type = {}
    page_token = ""
    truncated = False
    while True:
        query = {"maxResults": "1000",
                 "fields": "items(name,size,contentType),nextPageToken"}
        if page_token:
            query["pageToken"] = page_token
        path = "/storage/v1/b/%s/o?%s" % (urllib.parse.quote(bucket, safe=""),
                                          urllib.parse.urlencode(query))
        payload, list_error = _storage_get(path, token, timeout=60)
        if list_error:
            return None, list_error
        items = payload.get("items") or []
        for item in items:
            name = str(item.get("name") or "")
            try:
                size = int(item.get("size") or 0)
            except (TypeError, ValueError):
                size = 0
            count += 1
            total_bytes += size
            parts = name.split("/")
            top = (parts[0] + "/") if len(parts) > 1 else "(root)"
            second = ("/".join(parts[:2]) + "/") if len(parts) > 2 else top
            kind = str(item.get("contentType") or "unknown")
            for table, key_name in ((by_top, top), (by_second, second), (by_type, kind)):
                entry = table.setdefault(key_name, {"count": 0, "bytes": 0})
                entry["count"] += 1
                entry["bytes"] += size
        if count >= max_objects:
            truncated = True
            break
        page_token = payload.get("nextPageToken") or ""
        if not page_token:
            break

    def top_of(table, limit):
        rows = [{"name": name, "count": value["count"], "bytes": value["bytes"]}
                for name, value in table.items()]
        rows.sort(key=lambda row: row["bytes"], reverse=True)
        return rows[:limit]

    return {
        "ok": True,
        "project": project_id,
        "bucket": bucket,
        "count": count,
        "total_bytes": total_bytes,
        "truncated": truncated,
        "prefixes": top_of(by_top, 20),
        "prefixes_two_levels": top_of(by_second, 30),
        "content_types": top_of(by_type, 15),
    }, None


def service_access_token(scopes=NOTIFY_SCOPES):
    """توكن OAuth2 للـservice account مع كاش — (token, خطأ)."""
    cache_key = " ".join(scopes)
    now = time.time()
    with _SA_LOCK:
        cached = _SA_TOKEN.get(cache_key)
        if cached and cached[1] > now:
            return cached[0], None
    key = fcm_key()
    if not key:
        return None, "مفيش fcm-service-account.json على السيرفر"
    try:
        assertion = service_jwt(key, scopes)
    except Exception as error:  # noqa: BLE001
        return None, "مفتاح service account مش مقروء: %s" % error
    body = urllib.parse.urlencode({
        "grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
        "assertion": assertion,
    }).encode()
    request = urllib.request.Request(
        OAUTH_BASE.rstrip("/") + "/token", data=body,
        headers={"Content-Type": "application/x-www-form-urlencoded", "User-Agent": "rafiq-server"})
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            payload = json.loads(response.read() or b"{}")
    except urllib.error.HTTPError as error:
        detail = error.read()[:300].decode("utf-8", "replace")
        return None, "جوجل رفضت توقيع المفتاح (%d): %s" % (error.code, detail)
    except Exception as error:  # noqa: BLE001
        return None, "مش قادر أوصل OAuth: %s" % error
    token = payload.get("access_token")
    if not token:
        return None, "رد OAuth مفيهوش access_token"
    try:
        expires_in = int(payload.get("expires_in") or 3600)
    except (TypeError, ValueError):
        expires_in = 3600
    with _SA_LOCK:
        _SA_TOKEN[cache_key] = (token, now + max(60, expires_in - 120))
    return token, None


def admin_request(method, path, body=None, scopes=NOTIFY_SCOPES):
    """طلب لـFirestore/FCM بصلاحية السيرفر (بتتجاوز القواعد). (status, json, خطأ)"""
    token, error = service_access_token(scopes)
    if error:
        return 0, None, error
    data = json.dumps(body).encode() if body is not None else None
    headers = {"Authorization": "Bearer " + token, "User-Agent": "rafiq-server"}
    if data is not None:
        headers["Content-Type"] = "application/json; charset=utf-8"
    request = urllib.request.Request(path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            raw = response.read()
            return response.status, (json.loads(raw) if raw else {}), None
    except urllib.error.HTTPError as error:
        raw = error.read()[:400]
        try:
            payload = json.loads(raw or b"{}")
        except Exception:  # noqa: BLE001
            payload = {"_raw": raw.decode("utf-8", "replace")}
        return error.code, payload, None
    except Exception as error:  # noqa: BLE001
        return 0, None, str(error)


def firestore_doc_path(path):
    config = current_config()
    project = str(config.get("firebase_project_id") or "").strip()
    database = str(config.get("firestore_database_id") or "").strip()
    if not project:
        return None
    return "%s/v1/projects/%s/databases/%s/documents/%s" % (
        FIRESTORE_BASE.rstrip("/"), project, urllib.parse.quote(database, safe=""),
        urllib.parse.quote(path, safe="/"))


def admin_get(path):
    """قراءة مستند بصلاحية السيرفر — (status, fields|None)."""
    url = firestore_doc_path(path)
    if not url:
        return 0, None
    status, payload, _error = admin_request("GET", url)
    if status == 200 and isinstance(payload, dict):
        return 200, payload.get("fields") or {}
    return status, None


def admin_delete(path):
    url = firestore_doc_path(path)
    if not url:
        return 0
    status, _payload, _error = admin_request("DELETE", url)
    return status


def admin_query_messages(since_ms, limit=50):
    """رسايل جديدة بعد وقت معيّن (collection group) — بحقول مختارة بس.

    بنستبعد attachmentPreviewBase64 من القراءة — ممكن يوصل ٧٠٠ كيلو للرسالة الواحدة.
    """
    config = current_config()
    project = str(config.get("firebase_project_id") or "").strip()
    database = str(config.get("firestore_database_id") or "").strip()
    if not project:
        return 0, []
    url = "%s/v1/projects/%s/databases/%s/documents:runQuery" % (
        FIRESTORE_BASE.rstrip("/"), project, urllib.parse.quote(database, safe=""))
    moment = datetime.fromtimestamp(since_ms / 1000.0, tz=timezone.utc)
    stamp = moment.strftime("%Y-%m-%dT%H:%M:%S.000Z")
    query = {
        "from": [{"collectionId": "messages", "allDescendants": True}],
        "where": {"fieldFilter": {
            "field": {"fieldPath": "createdAt"},
            "op": "GREATER_THAN",
            "value": {"timestampValue": stamp},
        }},
        "orderBy": [{"field": {"fieldPath": "createdAt"}, "direction": "ASCENDING"}],
        "limit": max(1, min(limit, 200)),
        "select": {"fields": [
            {"fieldPath": "cohortId"}, {"fieldPath": "senderUid"},
            {"fieldPath": "senderName"}, {"fieldPath": "text"},
            {"fieldPath": "attachmentType"}, {"fieldPath": "attachmentName"},
            {"fieldPath": "createdAt"},
        ]},
    }
    status, payload, error = admin_request("POST", url, {"structuredQuery": query})
    if error:
        return 0, []
    if status != 200 or not isinstance(payload, list):
        _LAST_FS_ERROR["text"] = json.dumps(payload or {}, ensure_ascii=False)[:600]
        return status, []
    documents = []
    for item in payload:
        document = (item or {}).get("document")
        if isinstance(document, dict):
            documents.append({"path": document.get("name", ""),
                              "fields": document.get("fields") or {}})
    return 200, documents


def admin_query(collection, field, value, all_descendants=False, parent=None):
    """(status, [{"path":..., "fields":{...}}]) — استعلام واحد على حقل واحد."""
    config = current_config()
    project = str(config.get("firebase_project_id") or "").strip()
    database = str(config.get("firestore_database_id") or "").strip()
    if not project:
        return 0, []
    base = "%s/v1/projects/%s/databases/%s/documents" % (
        FIRESTORE_BASE.rstrip("/"), project, urllib.parse.quote(database, safe=""))
    if parent:
        url = base + "/" + urllib.parse.quote(parent.strip("/"), safe="/") + ":runQuery"
    else:
        url = base + ":runQuery"
    query = {
        "from": [{"collectionId": collection, "allDescendants": bool(all_descendants)}],
        "where": {"fieldFilter": {
            "field": {"fieldPath": field},
            "op": "EQUAL",
            "value": {"stringValue": value},
        }},
    }
    status, payload, _error = admin_request("POST", url, {"structuredQuery": query})
    if status != 200 or not isinstance(payload, list):
        # بنحتفظ بنص الخطأ: لو الفهرسة ناقصة، جوجل بتبعت رابط إنشاء الفهرس جوّاه
        _LAST_FS_ERROR["text"] = json.dumps(payload or _error, ensure_ascii=False)[:600]
        if "index" in _LAST_FS_ERROR["text"].lower():
            _NOTIFY_STATS["last_index_hint"] = _LAST_FS_ERROR["text"]
        return status, []
    documents = []
    for item in payload:
        document = (item or {}).get("document")
        if isinstance(document, dict):
            documents.append({"path": document.get("name", ""), "fields": document.get("fields") or {}})
    return status, documents


def fs_string(fields, name):
    value = (fields or {}).get(name) or {}
    if isinstance(value, dict):
        return value.get("stringValue") or ""
    return ""


def fs_array(fields, name):
    value = ((fields or {}).get(name) or {}).get("arrayValue") or {}
    return [item.get("stringValue") for item in (value.get("values") or [])
            if isinstance(item, dict) and item.get("stringValue")]


def fs_map(fields, name):
    """mapValue (زي reactions: {emoji: عدد}) → dict أرقام."""
    value = (fields.get(name) or {}).get("mapValue") or {}
    result = {}
    for key, item in (value.get("fields") or {}).items():
        if "integerValue" in item:
            result[key] = int_or_none(item["integerValue"]) or 0
        elif "doubleValue" in item:
            result[key] = int(item.get("doubleValue") or 0)
    return result


def server_path_from_url(url):
    """رابط /f/batches/... (اللي التطبيق بيحفظه في attachmentUrl) → مسار داخلي."""
    text = str(url or "").strip()
    marker = "/f/"
    index = text.find(marker)
    if index < 0:
        return None
    raw = text[index + len(marker):].split("?")[0]
    try:
        raw = urllib.parse.unquote(raw)
    except Exception:  # noqa: BLE001
        return None
    return safe_rel_path(raw)


def short_doc_id(path):
    """المعرّف الأخير في مسار مستند Firestore."""
    return (path or "").rstrip("/").rsplit("/", 1)[-1]


def admin_query_tokens(page_size=300, limit=3000):
    """كل مستندات push_tokens مع تتبّع الصفحات — (status, [مستندات])."""
    config = current_config()
    project = str(config.get("firebase_project_id") or "").strip()
    database = str(config.get("firestore_database_id") or "").strip()
    if not project:
        return 0, []
    base = "%s/v1/projects/%s/databases/%s/documents/push_tokens" % (
        FIRESTORE_BASE.rstrip("/"), project, urllib.parse.quote(database, safe=""))
    documents = []
    token_page = ""
    for _ in range(50):
        url = "%s?pageSize=%d" % (base, page_size)
        if token_page:
            url += "&pageToken=" + urllib.parse.quote(token_page)
        status, payload, _error = admin_request("GET", url)
        if status != 200 or not isinstance(payload, dict):
            return status, documents
        for item in (payload.get("documents") or []):
            documents.append({"path": item.get("name", ""), "fields": item.get("fields") or {}})
        token_page = payload.get("nextPageToken") or ""
        if not token_page or len(documents) >= limit:
            break
    return 200, documents


def admin_list_docs(path, page_size=300, limit=5000):
    """كل مستندات كوليكشن (أو كوليكشن فرعي) بترقيم صفحات — (status, [مستندات])."""
    config = current_config()
    project = str(config.get("firebase_project_id") or "").strip()
    database = str(config.get("firestore_database_id") or "").strip()
    if not project:
        return 0, []
    base = "%s/v1/projects/%s/databases/%s/documents/%s" % (
        FIRESTORE_BASE.rstrip("/"), project, urllib.parse.quote(database, safe=""),
        urllib.parse.quote(path.strip("/"), safe="/"))
    documents = []
    page = ""
    for _ in range(60):
        url = "%s?pageSize=%d" % (base, page_size)
        if page:
            url += "&pageToken=" + urllib.parse.quote(page)
        status, payload, _error = admin_request("GET", url)
        if status == 404:
            return 200, documents
        if status != 200 or not isinstance(payload, dict):
            return status, documents
        for item in (payload.get("documents") or []):
            documents.append({"path": item.get("name", ""), "fields": item.get("fields") or {}})
        page = payload.get("nextPageToken") or ""
        if not page or len(documents) >= limit:
            break
    return 200, documents


# ---------------- بيانات الدفعات على السيرفر (BATCH-API.md) ----------------
BATCH_ROLES = ("CREATOR", "SUPERVISOR", "STUDENT")


COHORT_ID_ALPHABET = ("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789")


def new_cohort_id():
    """معرّف دفعة جديد بنفس شكل معرّفات فايربيز (٢٠ حرف/رقم)."""
    return "".join(secrets.choice(COHORT_ID_ALPHABET) for _ in range(20))


def batch_cohort_json(row):
    """صف الدفعة → نفس أسماء حقول فايربيز اللي التطبيق بيعرفها."""
    subjects = []
    if row["subject_names"]:
        try:
            subjects = json.loads(row["subject_names"])
        except (TypeError, ValueError):
            subjects = []
    return {
        "id": row["id"],
        "title": row["title"],
        "educationalStage": row["stage"] or "",
        "gradeYear": ("" if row["grade_year"] is None else str(row["grade_year"])),
        "creatorUid": row["creator_uid"],
        "visibility": row["visibility"] or "PRIVATE",
        "approvalRequired": bool(row["approval_required"]),
        "pinnedNotice": row["pinned_notice"] or "",
        "subjectNames": subjects if isinstance(subjects, list) else [],
        "uploadPermission": (row["upload_permission"] or "ADMIN_ONLY"),
        "imageUrl": ("/f/%s" % row["image_path"]) if row["image_path"] else None,
        "createdAt": row["created_at"],
        "updatedAt": row["updated_at"],
        "rev": row["rev"],
    }


def batch_search_json(conn, row, uid):
    """ملخص دفعة لنتيجة بحث — غير العضو مايشوفش كود ولا عدد أعضاء ولا تعليق مثبّت."""
    item = batch_cohort_json(row)
    role = batch_role(conn, row, uid)
    item["role"] = role if batch_can_view(role) else ""
    if batch_can_view(role):
        item["code"] = row["code"] or ""
        item["studentsCount"] = conn.execute(
            "SELECT COUNT(*) AS n FROM cohort_members WHERE cohort_id = ?", (row["id"],)).fetchone()["n"]
        creator = conn.execute(
            "SELECT display_name FROM cohort_members WHERE cohort_id = ? AND uid = ?",
            (row["id"], row["creator_uid"] or "")).fetchone()
        item["creatorName"] = (creator["display_name"] if creator is not None else "") or ""
    else:
        item.pop("pinnedNotice", None)
    return item


def batch_member_row(conn, cohort_id, uid):
    return conn.execute(
        "SELECT * FROM cohort_members WHERE cohort_id = ? AND uid = ?", (cohort_id, uid)).fetchone()


# ---------------- fallback العضوية من Firestore ----------------
# العضو ممكن يكون انضم وهو على Firestore (أو الاستيراد فاته)، وساعتها الشات كان
# بيرجع 403 صامت لأن العضوية محلية بس. هنا بنسأل Firestore مرة كل ٦٠ ثانية، ولو
# لقيناه بنكتب صفه محليًا فباقي الطلبات تبقى محلية.
_MEMBER_FALLBACK = {}
_MEMBER_FALLBACK_LOCK = threading.Lock()
MEMBER_FALLBACK_TTL = 60
# عدادات بسيطة تبان في /admin/db-stats عشان تتأكد من غير ما تفتح اللوج
_MEMBER_FALLBACK_STATS = {"checks": 0, "adopted": 0, "misses": 0, "errors": 0}


def adopt_cohort_member(cohort_id, uid, role, display_name="", joined_at=0):
    """يكتب صف العضوية محليًا (أو يحدّث الدور/الاسم) — مفيش رجوع، مجرد تبنّي."""
    role = "SUPERVISOR" if str(role or "").upper() == "SUPERVISOR" else "STUDENT"
    name = str(display_name or "").strip()[:80]
    with _DB_LOCK:
        db().execute(
            "INSERT INTO cohort_members (cohort_id, uid, role, display_name, grade_year,"
            " joined_at) VALUES (?,?,?,?,?,?) ON CONFLICT(cohort_id, uid) DO UPDATE SET"
            " role=excluded.role,"
            " display_name=CASE WHEN excluded.display_name <> ''"
            " THEN excluded.display_name ELSE cohort_members.display_name END",
            (cohort_id, uid, role, name, 0, int(joined_at or time.time() * 1000)))


def firestore_member_role(cohort_id, uid):
    """دور العضو من Firestore ("" لو مش عضو أو Firestore مش متاح) — كاش ٦٠ ثانية."""
    key = (cohort_id, uid)
    now = time.time()
    try:
        ttl = int(current_config().get("membership_fallback_seconds") or MEMBER_FALLBACK_TTL)
    except (TypeError, ValueError):
        ttl = MEMBER_FALLBACK_TTL
    with _MEMBER_FALLBACK_LOCK:
        cached = _MEMBER_FALLBACK.get(key)
        if cached is not None and now - cached[0] < ttl:
            return cached[1]
    role = ""
    _MEMBER_FALLBACK_STATS["checks"] += 1
    try:
        status, fields = admin_get("cohorts/%s/members/%s" % (cohort_id, uid))
    except Exception as error:  # noqa: BLE001 - الشات ما يقعش لو Firestore اتأخر
        LOG.warning("membership fallback: قراءة Firestore وقعت %s/%s: %s",
                    cohort_id, uid[:8], error)
        status, fields = 0, None
        _MEMBER_FALLBACK_STATS["errors"] += 1
    if status == 200 and fields is not None:
        role = "SUPERVISOR" if fs_string(fields, "role").upper() == "SUPERVISOR" else "STUDENT"
        joined = parse_fs_ts((fields.get("joinedAt") or {}).get("timestampValue")) * 1000
        adopt_cohort_member(cohort_id, uid, role, fs_string(fields, "displayName"), joined)
        _MEMBER_FALLBACK_STATS["adopted"] += 1
        LOG.info("membership fallback: %s عضو في %s (Firestore) — اتبنّى محليًا",
                 uid[:8], cohort_id)
    else:
        _MEMBER_FALLBACK_STATS["misses"] += 1
    with _MEMBER_FALLBACK_LOCK:
        if len(_MEMBER_FALLBACK) > 5000:
            _MEMBER_FALLBACK.clear()
        _MEMBER_FALLBACK[key] = (now, role)
    return role


def role_from_member_row(member):
    return "SUPERVISOR" if (member["role"] or "").upper() == "SUPERVISOR" else "STUDENT"


def batch_role(conn, cohort_row, uid):
    """CREATOR | SUPERVISOR | STUDENT | "" (مش عضو)."""
    if not cohort_row or not uid:
        return ""
    if cohort_row["creator_uid"] == uid:
        return "CREATOR"
    member = batch_member_row(conn, cohort_row["id"], uid)
    if member is None:
        return ""
    return role_from_member_row(member)


UPLOAD_PERMISSIONS = ("ADMIN_ONLY", "ALL")


def batch_upload_permission(row):
    """صلاحية رفع الملفات في الدفعة: ADMIN_ONLY (المشرف بس) أو ANY_MEMBER."""
    value = (row["upload_permission"] or "ADMIN_ONLY").upper() if row is not None else "ADMIN_ONLY"
    return value if value in UPLOAD_PERMISSIONS else "ADMIN_ONLY"


def batch_can_post_files(conn, row, role, uid):
    """يقدر يبعت ملف/صورة/تسجيل؟ (مش محظور، والصلاحية تسمح)."""
    if batch_is_banned(conn, uid) or cohort_is_banned(conn, row["id"], uid):
        return False
    if role in ("CREATOR", "SUPERVISOR"):
        return True
    return batch_upload_permission(row) == "ALL"


def drop_stored_file(relative):
    """مسح ملف من التخزين بأمان — المسار جوّه DATA_DIR بس."""
    try:
        safe = safe_rel_path(relative)
        if not safe:
            return False
        root = os.path.realpath(DATA_DIR)
        target = os.path.realpath(os.path.join(root, safe))
        if not target.startswith(root + os.sep):
            return False
        if os.path.isfile(target):
            os.remove(target)
            return True
    except OSError:
        return False
    return False


def batch_upload_allowed(uid, cohort_id):
    """(مسموح, سبب) — يقدر يرفع ملفات في الدفعة دي؟ نفس قاعدة مسار الرسايل."""
    if not uid:
        return False, "مش مسجل دخول"
    with _DB_LOCK:
        conn = db()
        row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
        if row is None:
            return True, ""
        role = batch_role(conn, row, uid)
        if not batch_can_view(role):
            return False, "مش عضو في الدفعة دي"
        if batch_can_post_files(conn, row, role, uid):
            return True, ""
        return False, "الرفع مقفول في الدفعة دي — المشرف بس"


def cohort_is_banned(conn, cohort_id, uid):
    """محظور من الدفعة دي تحديدًا؟ (الحظر على مستوى الدفعة مش الحساب)."""
    if not uid:
        return False
    return conn.execute(
        "SELECT 1 FROM cohort_bans WHERE cohort_id = ? AND uid = ?",
        (cohort_id, uid)).fetchone() is not None


def batch_is_banned(conn, uid):
    if not uid:
        return False
    row = conn.execute("SELECT until FROM bans WHERE uid = ?", (uid,)).fetchone()
    if row is None:
        return False
    return not (row["until"] and row["until"] < int(time.time()))


def batch_file_delete_allowed(uid, cohort_id, relative):
    """(مسموح, سبب) — مسح ملف: صاحبه أو مشرف/صاحب الدفعة بس."""
    if not uid:
        return False, "مش مسجل دخول"
    with _DB_LOCK:
        conn = db()
        row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
        if row is None:
            return False, "الدفعة مش موجودة"
        role = batch_role(conn, row, uid)
        if role in ("CREATOR", "SUPERVISOR"):
            return True, ""
        mine = conn.execute(
            "SELECT 1 FROM attachments a JOIN messages m ON m.id = a.message_id "
            "WHERE a.file_path = ? AND m.sender = ? LIMIT 1", (relative, uid)).fetchone()
        if mine is not None:
            return True, ""
        own = conn.execute(
            "SELECT 1 FROM messages WHERE file_path = ? AND sender = ? LIMIT 1",
            (relative, uid)).fetchone()
        if own is not None:
            return True, ""
        return False, "تقدر تمسح ملفاتك بس"


def batch_bump_rev(conn, cohort_id):
    """كل تعديل على الدفعة أو عضويتها بيزوّد rev — أساس قفل التزامن."""
    conn.execute("UPDATE cohorts SET rev = rev + 1, updated_at = ? WHERE id = ?",
                 (int(time.time() * 1000), cohort_id))


def batch_event_add(conn, cohort_id, kind, payload=None, actor=None):
    """حدث للـlong-poll: أي تغيير في الدفعة بيتسجل هنا عشان الشاشات المفتوحة تعرف فورًا."""
    row = conn.execute("SELECT rev FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
    rev = int(row["rev"]) if row else 0
    cursor = conn.execute(
        "INSERT INTO batch_events (cohort_id, kind, payload, actor, rev, created_at)"
        " VALUES (?,?,?,?,?,?)",
        (cohort_id, kind, json.dumps(payload or {}, ensure_ascii=False), actor or "", rev,
         int(time.time() * 1000)))
    return cursor.lastrowid


def op_log_get(conn, op_id):
    """نتيجة عملية اتسجلت قبل كده بنفس client_op_id (منع التكرار)."""
    if not op_id:
        return None
    row = conn.execute("SELECT result FROM op_log WHERE op_id = ?", (op_id,)).fetchone()
    if row is None:
        return None
    try:
        return json.loads(row["result"])
    except (TypeError, ValueError):
        return None


def op_log_put(conn, op_id, cohort_id, uid, action, result):
    if not op_id:
        return
    conn.execute(
        "INSERT OR REPLACE INTO op_log (op_id, cohort_id, uid, action, result, created_at)"
        " VALUES (?,?,?,?,?,?)",
        (op_id, cohort_id, uid, action, json.dumps(result, ensure_ascii=False), int(time.time())))


def batch_client_op(data):
    """client_op_id اختياري من الـbody — طوله محدود."""
    value = data.get("client_op_id") if isinstance(data, dict) else None
    if not isinstance(value, str):
        return ""
    value = value.strip()
    return value[:64] if value else ""


def batch_rev_conflict(conn, cohort_id, data):
    """True لو العميل شايف نسخة قديمة (rev)."""
    wanted = data.get("rev") if isinstance(data, dict) else None
    if wanted in (None, ""):
        return False
    try:
        wanted = int(wanted)
    except (TypeError, ValueError):
        return True
    row = conn.execute("SELECT rev FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
    return row is None or int(row["rev"]) != wanted


def batch_member_json(row, cohort_id):
    return {
        "uid": row["uid"],
        "userId": row["uid"],
        "cohortId": cohort_id,
        "displayName": row["display_name"] or "",
        "gradeYear": row["grade_year"] or 0,
        "role": "SUPERVISOR" if (row["role"] or "").upper() == "SUPERVISOR" else "STUDENT",
        "joinedAt": row["joined_at"],
    }


def batch_can_view(role):
    return role in ("CREATOR", "SUPERVISOR", "STUDENT")


# ---------------- شات الدفعة: عضوية محلية بدل Firestore ----------------
COHORT_TEXT_MAX = 5000                 # أقصى طول لرسالة الدفعة (نفس حد التطبيق)
CHAT_KIND_BY_TYPE = {"NONE": "text", "IMAGE": "image", "AUDIO": "voice",
                     "FILE": "file", "LINK": "file"}
CHAT_TYPE_BY_KIND = {"text": "NONE", "image": "IMAGE", "voice": "AUDIO", "file": "FILE"}


def pick_field(data, *names):
    """أول قيمة موجودة من الأسماء دي (بيaccept snake_case وcamelCase)."""
    for name in names:
        if isinstance(data, dict) and data.get(name) not in (None, ""):
            return data[name]
    return None


def local_batch_access(uid, cohort_id):
    """(الدور) لو الدفعة معروفة محليًا وفيه دور — وإلا ("",) يعني «مش عارف، اسأل Firestore».

    ليه؟ لأن الداتابيز المحلية ممكن تكون ناقصة (الاستيراد لسه ما اشتغلش)، وساعتها
    عضو حقيقي في فايربيز مالوش صف محلي — مانرفضهوش، نسيب فايربيز تقرر.
    """
    if not uid or not cohort_id:
        return False, ""
    with _DB_LOCK:
        conn = db()
        row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
        if row is None:
            return False, ""
        role = batch_role(conn, row, uid)
        if not batch_can_view(role):
            return False, ""
        return True, role


def parse_fs_ts(text):
    """"2026-12-23T08:00:00.123Z" → ثواني Unix (٠ لو مش معروف)."""
    text = str(text or "").strip()
    if len(text) < 19:
        return 0
    try:
        moment = datetime.strptime(text[:19], "%Y-%m-%dT%H:%M:%S").replace(tzinfo=timezone.utc)
    except ValueError:
        return 0
    return int(moment.timestamp())


def accounts_existing(uids):
    """(set من الـuid الموجودين فعلًا في Firebase Auth، خطأ) — دفعات ١٠٠."""
    config = current_config()
    project = str(config.get("firebase_project_id") or "").strip()
    if not project:
        return None, "مشروع Firebase مش معروف"
    url = "%s/v1/projects/%s/accounts:lookup" % (IDENTITY_BASE.rstrip("/"), project)
    found = set()
    for start in range(0, len(uids), 100):
        chunk = uids[start:start + 100]
        status, payload, error = admin_request(
            "POST", url, {"localId": chunk}, scopes=(SCOPE_IDENTITY,))
        if error:
            return None, error
        if status != 200:
            return None, "accounts:lookup رد %s" % status
        for user in ((payload or {}).get("users") or []):
            local = user.get("localId")
            if local:
                found.add(local)
    return found, None


def list_auth_accounts(limit=5000):
    """كل حسابات Firebase Auth — (قايمة, خطأ). مابيرجّعش أي هاش ولا كلمة سر."""
    config = current_config()
    project = str(config.get("firebase_project_id") or "").strip()
    if not project:
        return None, "مشروع Firebase مش معروف"
    base = "%s/v1/projects/%s/accounts:batchGet" % (IDENTITY_BASE.rstrip("/"), project)
    accounts = []
    token_page = ""
    for _ in range(60):
        url = base + "?maxResults=1000"
        if token_page:
            url += "&pageToken=" + urllib.parse.quote(token_page)
        status, payload, error = admin_request("GET", url, scopes=(SCOPE_IDENTITY,))
        if error:
            return None, error
        if status != 200 or not isinstance(payload, dict):
            return None, "accounts:batchGet رد %s: %s" % (
                status, json.dumps(payload, ensure_ascii=False)[:200])
        for user in (payload.get("users") or []):
            providers = sorted({(item.get("providerId") or "") for item in (user.get("providerUserInfo") or [])
                                if isinstance(item, dict)} - {""})
            accounts.append({
                "uid": user.get("localId") or "",
                "email": user.get("email") or "",
                "created_at": int(user.get("createdAt") or 0),
                "last_login_at": int(user.get("lastLoginAt") or 0),
                "providers": providers,
                "disabled": bool(user.get("disabled")),
            })
        token_page = payload.get("nextPageToken") or ""
        if not token_page or len(accounts) >= limit:
            break
    return accounts, None


def account_domain(email):
    return (email or "").rsplit("@", 1)[-1].strip().lower() if "@" in (email or "") else ""


def select_purge_targets(accounts, only_domain, uids, emails, wipe_all):
    """(targets, refused, not_found) — اختيار حسابات المسح مع حاجز النطاق.

    emails أقوى من uids: لو الاتنين موجودين، الإيميلات هي اللي تتطبّق.
    أي حساب نطاقه مش only_domain بيرجع في refused ومش بيتمسح أبدًا.
    """
    refused = []
    not_found = []
    if wipe_all:
        return list(accounts), refused, not_found
    if emails is not None:
        by_email = {(item.get("email") or "").strip().lower(): item for item in accounts}
        targets = []
        for raw in emails:
            key = str(raw or "").strip().lower()
            item = by_email.get(key)
            if item is None:
                not_found.append(key)
            else:
                targets.append(item)
    elif uids is not None:
        by_uid = {item.get("uid") or "": item for item in accounts}
        targets = []
        for raw in uids:
            item = by_uid.get(str(raw or ""))
            if item is None:
                not_found.append(str(raw))
            else:
                targets.append(item)
    else:
        targets = [item for item in accounts
                   if account_domain(item.get("email")) == only_domain]
    refused = [item for item in targets
               if account_domain(item.get("email")) != only_domain]
    kept = [item for item in targets
            if account_domain(item.get("email")) == only_domain]
    return kept, refused, not_found


# ---------------- إشعارات شات الدفعة (رسالة/ملف جديد) ----------------
def cohort_member_uids(cohort):
    """(uids, خطأ) — كل أعضاء الدفعة (مع كاش)."""
    cache_key = "mem|" + cohort
    cached = member_cache_get(cache_key)
    if cached is not None:
        return cached, None
    # الدفعة معروفة محليًا → الأعضاء من الداتابيز المحلية (Firestore بره المسار)
    with _DB_LOCK:
        conn = db()
        row = conn.execute("SELECT creator_uid FROM cohorts WHERE id = ?", (cohort,)).fetchone()
        if row is not None:
            uids = [item["uid"] for item in conn.execute(
                "SELECT uid FROM cohort_members WHERE cohort_id = ? ORDER BY joined_at",
                (cohort,))]
            creator = row["creator_uid"] or ""
            if creator and creator not in uids:
                uids.insert(0, creator)
            member_cache_put(cache_key, uids,
                             int(current_config().get("membership_cache_seconds") or 60))
            return uids, None
    status, documents = admin_query("members", "cohortId", cohort, parent="cohorts/%s" % cohort)
    if status not in (200, 404):
        return [], "قراءة الأعضاء فشلت (%s)" % status
    uids = []
    for document in documents:
        uid = fs_string(document["fields"], "userId") or short_doc_id(document["path"])
        if uid and uid not in uids:
            uids.append(uid)
    ttl = int(current_config().get("membership_cache_seconds") or 60)
    member_cache_put(cache_key, uids, ttl)
    return uids, None


def group_member_uids(group):
    """أعضاء مجموعة (groups/<id>.memberUids) مع كاش."""
    cache_key = "gmem|" + group
    cached = member_cache_get(cache_key)
    if cached is not None:
        return cached, None
    status, fields = admin_get("groups/%s" % group)
    if status != 200 or fields is None:
        return [], "المجموعة مش موجودة (%s)" % status
    uids = fs_array(fields, "memberUids")
    ttl = int(current_config().get("membership_cache_seconds") or 60)
    member_cache_put(cache_key, uids, ttl)
    return uids, None


def message_parts(path):
    """cohorts/<id>/messages/<mid> أو groups/<id>/messages/<mid> → (النوع, المعرّف, messageId)."""
    bits = [part for part in short_fs_path(path).split("/") if part]
    if len(bits) >= 4 and bits[-2] == "messages" and bits[-4] in ("cohorts", "groups"):
        return bits[-4], bits[-3], bits[-1]
    return "", "", ""


def message_preview(fields):
    """نص قصير للإشعار + نوع المحتوى."""
    kind = fs_string(fields, "attachmentType").upper() or "NONE"
    text = clean_text(fs_string(fields, "text"), 140)
    name = clean_text(fs_string(fields, "attachmentName"), 60)
    if kind == "IMAGE":
        return ("📷 صورة" + ((": " + text) if text else "")), "image"
    if kind == "AUDIO":
        return "🎤 رسالة صوتية", "voice"
    if kind == "FILE":
        return ("📎 ملف" + (": " + name if name else "")), "file"
    if kind == "LINK":
        return ("🔗 رابط" + (": " + text if text else "")), "link"
    return (text or "رسالة جديدة"), "text"


def seen_once(key, stamp):
    """بنسجّل الرسالة كـ«اتبعتت» — بيرجّع True أول مرة بس (منع التكرار)."""
    conn = db()
    cursor = conn.execute("INSERT OR IGNORE INTO notify_seen (path, ts) VALUES (?, ?)", (key, stamp))
    return bool(cursor.rowcount)


def meta_get(key, default=""):
    row = db().execute("SELECT value FROM notify_meta WHERE key = ?", (key,)).fetchone()
    return row["value"] if row is not None else default


def meta_put(key, value):
    db().execute("INSERT INTO notify_meta (key, value) VALUES (?, ?)"
                 " ON CONFLICT(key) DO UPDATE SET value = excluded.value", (key, str(value)))


def notify_chat_message(kind, owner, message_id, fields, sender=None, budget=50):
    """إشعار أعضاء الدفعة/المجموعة برسالة جديدة (من غير المرسل)."""
    sender_uid = clean_text(fs_string(fields, "senderUid"), 128)
    sender_name = clean_text(fs_string(fields, "senderName"), 60) or "عضو"
    if sender and sender_uid and sender != sender_uid:
        return {"skipped": "sender mismatch"}
    if kind == "cohorts":
        uids, error = cohort_member_uids(owner)
        _title, cohort_title = cohort_supervisors(owner)
    else:
        uids, error = group_member_uids(owner)
        status, fields_group = admin_get("groups/%s" % owner)
        cohort_title = clean_text(fs_string(fields_group or {}, "name"), 60) or "المجموعة"
    if error:
        return {"skipped": error}
    recipients = [uid for uid in uids if uid and uid != sender_uid][:max(1, budget)]
    if not recipients:
        return {"skipped": "مفيش مستلمين"}
    body, content_kind = message_preview(fields)
    data = {
        "type": "chat_message",
        "route": "dofaati",
        "batchId": owner,
        "messageId": message_id,
        "kind": content_kind,
        "senderUid": sender_uid,
        "senderName": sender_name,
        "group": "1" if kind == "groups" else "0",
    }
    return notify_uids(recipients, "%s · %s" % (sender_name, cohort_title), body, data,
                       sender="watch", event="chat_message")


def watch_messages_once(budget=50):
    """دورة واحدة: رسايل جديدة في شات الدفعات والمجموعات → إشعار للباقي."""
    config = current_config()
    if not config.get("notify_messages", True):
        return {"ok": True, "skipped": "notify_messages مقفول"}
    since = meta_get("messages_since", "")
    if not since:
        # أول تشغيل: من دلوقتي — مفيش إشعارات عن تاريخ قديم
        stamp = int(time.time() * 1000) - 5000
        meta_put("messages_since", stamp)
        return {"ok": True, "first_run": True, "sent": 0}
    try:
        since_ms = int(since)
    except (TypeError, ValueError):
        since_ms = int(time.time() * 1000) - 5000
        meta_put("messages_since", since_ms)
    # تداخل ثانية واحدة: رسالتين في نفس المللي ثانية مايضيعش واحدة،
    # والتكرار مأمون لأن notify_seen بيمنع الإرسال المكرر
    status, documents = admin_query_messages(max(0, since_ms - 1000))
    if status != 200:
        _NOTIFY_STATS["last_error"] = "قراءة الرسايل فشلت (%s)" % status
        return {"ok": False, "error": _NOTIFY_STATS["last_error"]}
    total = {"ok": True, "messages": 0, "sent": 0, "failed": 0, "removed": 0, "skipped": 0}
    newest = since_ms
    for document in documents:
        kind, owner, message_id = message_parts(document["path"])
        stamp = parse_fs_ts((document["fields"].get("createdAt") or {}).get("timestampValue"))
        stamp = stamp * 1000 if stamp and stamp < 10 ** 11 else stamp
        if stamp and stamp > newest:
            newest = stamp
        if not kind or not owner or not message_id:
            continue
        if not seen_once("%s/%s/messages/%s" % (kind, owner, message_id), int(time.time() * 1000)):
            continue
        if budget <= 0:
            total["skipped"] += 1
            continue
        result = notify_chat_message(kind, owner, message_id, document["fields"], budget=budget)
        total["messages"] += 1
        if "skipped" in result:
            total["skipped"] += 1
            continue
        total["sent"] += result.get("sent", 0)
        total["failed"] += result.get("failed", 0)
        total["removed"] += result.get("removed", 0)
        budget -= 1
    if newest > since_ms:
        meta_put("messages_since", newest)
    if total["sent"] or total["messages"]:
        LOG.info("إشعارات رسايل: %s", total)
    return total


# ---------------- مسح شامل: Firestore + ملفات + قاعدة الشات ----------------
FS_TOP_COLLECTIONS = (
    "users", "cohorts", "groups", "chats", "batch_index", "cohort_codes",
    "group_invites", "bans", "admins", "reports", "publicChat", "push_tokens",
)
# كوليكشنز فرعية معروفة من الكود والقواعد (ولو فيه غيرها، listCollectionIds بيلاقيه)
FS_KNOWN_SUBS = ("members", "requests", "messages", "tasks", "notes", "exam_attempts",
                 "english", "computer", "subjects", "diagnostics")


def fs_doc_url(relative, suffix=""):
    config = current_config()
    project = str(config.get("firebase_project_id") or "").strip()
    database = str(config.get("firestore_database_id") or "").strip()
    if not project:
        return None
    return "%s/v1/projects/%s/databases/%s/documents/%s%s" % (
        FIRESTORE_BASE.rstrip("/"), project, urllib.parse.quote(database, safe=""),
        urllib.parse.quote(relative.strip("/"), safe="/"), suffix)


def fs_list_ids(collection_path, limit=20000):
    """[مسارات نسبية للمستندات داخل كوليكشن] — صفحة صفحة."""
    url = fs_doc_url(collection_path)
    if not url:
        return []
    found = []
    token_page = ""
    for _ in range(200):
        page_url = url + "?pageSize=300"
        if token_page:
            page_url += "&pageToken=" + urllib.parse.quote(token_page)
        status, payload, _error = admin_request("GET", page_url)
        if status == 404:      # كوليكشن فاضي
            return found
        if status != 200 or not isinstance(payload, dict):
            return found
        for document in (payload.get("documents") or []):
            name = document.get("name") or ""
            if "/documents/" in name:
                found.append(name.split("/documents/", 1)[1])
        token_page = payload.get("nextPageToken") or ""
        if not token_page or len(found) >= limit:
            break
    return found


def fs_list_subcollections(document_path):
    """أسماء الكوليكشنز الفرعية جوه مستند (أو على المستوى الأعلى لو __root__)."""
    if document_path == "__root__":
        config = current_config()
        project = str(config.get("firebase_project_id") or "").strip()
        database = str(config.get("firestore_database_id") or "").strip()
        if not project:
            return []
        url = "%s/v1/projects/%s/databases/%s/documents:listCollectionIds" % (
            FIRESTORE_BASE.rstrip("/"), project, urllib.parse.quote(database, safe=""))
    else:
        url = fs_doc_url(document_path, ":listCollectionIds")
    if not url:
        return []
    status, payload, _error = admin_request("POST", url, {})
    if status != 200 or not isinstance(payload, dict):
        return []
    return [str(item) for item in (payload.get("collectionIds") or []) if isinstance(item, str)]


def fs_delete_doc(document_path):
    url = fs_doc_url(document_path)
    if not url:
        return False
    status, _payload, _error = admin_request("DELETE", url)
    return status in (200, 204, 404)


def wipe_firestore(dry_run=False, workers=8):
    """مسح كل كوليكشنز التطبيق (مع الفرعية) — dry_run بيعد بس."""
    report = {"ok": True, "dry_run": bool(dry_run), "collections": {}, "documents": 0,
              "subcollections": 0, "deleted": 0, "failed": 0, "leftovers": [],
              "extra_top": [], "extra_subs": []}
    plan = []
    top = list(FS_TOP_COLLECTIONS)
    root_ids = fs_list_subcollections("__root__")
    for name in root_ids:
        if name not in top:
            top.append(name)
            report["extra_top"].append(name)
    for collection in top:
        documents = fs_list_ids(collection)
        report["collections"][collection] = len(documents)
        report["documents"] += len(documents)
        for document in documents:
            for sub in fs_list_subcollections(document):
                if sub not in FS_KNOWN_SUBS:
                    report["extra_subs"].append("%s/%s" % (document, sub))
                sub_docs = fs_list_ids("%s/%s" % (document, sub))
                report["subcollections"] += 1
                report["documents"] += len(sub_docs)
                plan.extend(sub_docs)
            plan.append(document)
    if dry_run:
        report["would_delete"] = len(plan)
        report["sample"] = plan[:10]
        return report
    with ThreadPoolExecutor(max_workers=max(1, min(workers, 16))) as pool:
        for ok in pool.map(fs_delete_doc, plan):
            if ok:
                report["deleted"] += 1
            else:
                report["failed"] += 1
    for collection in top:
        for leftover in fs_list_ids(collection)[:5]:
            report["leftovers"].append(leftover)
    LOG.warning("مسح Firestore: %d اتمسح، %d فشل، %d فاضل",
                report["deleted"], report["failed"], len(report["leftovers"]))
    return report


def files_inventory():
    """(عدد الملفات, البايتات, المجلدات الأعلى) تحت data/ ما عدا قاعدة الشات."""
    root = os.path.realpath(DATA_DIR)
    count = 0
    total = 0
    folders = set()
    for current, _dirs, files in os.walk(root):
        for name in files:
            if name in RESERVED_FILES:
                continue
            path = os.path.join(current, name)
            try:
                total += os.path.getsize(path)
            except OSError:
                continue
            count += 1
            relative = os.path.relpath(current, root).replace(os.sep, "/")
            folders.add(relative.split("/")[0] if relative != "." else "")
    return count, total, sorted(item for item in folders if item)


def wipe_files(dry_run=False):
    """مسح كل الملفات المرفوعة تحت data/ — قاعدة الشات مستثناة."""
    root = os.path.realpath(DATA_DIR)
    count, total, folders = files_inventory()
    report = {"ok": True, "dry_run": bool(dry_run), "files": count, "bytes": total,
              "folders": folders, "removed_files": 0}
    if dry_run:
        return report
    removed = 0
    for entry in os.listdir(root):
        path = os.path.join(root, entry)
        if entry in RESERVED_FILES:
            continue
        if os.path.isdir(path):
            for current, _dirs, files in os.walk(path):
                removed += sum(1 for name in files if name not in RESERVED_FILES)
            shutil.rmtree(path, ignore_errors=True)
        elif os.path.isfile(path):
            try:
                os.remove(path)
                removed += 1
            except OSError:
                pass
    report["removed_files"] = removed
    LOG.warning("مسح ملفات: %d ملف (%d بايت)", removed, total)
    return report


CHAT_TABLES = ("messages", "attachments", "reactions", "reads", "calls", "call_signals",
               "link_codes", "telegram_links", "schedules", "study_subjects", "study_tasks",
               "study_exams", "study_sessions", "notify_state", "notify_log")


def wipe_chatdb(dry_run=False):
    """تفريغ قاعدة الشات (الجداول تفضل، البيانات تمسح)."""
    conn = db()
    counts = {}
    for table in CHAT_TABLES:
        try:
            counts[table] = conn.execute("SELECT COUNT(*) FROM %s" % table).fetchone()[0]
        except sqlite3.Error:
            counts[table] = 0
    report = {"ok": True, "dry_run": bool(dry_run), "rows": counts,
              "total_rows": sum(counts.values()), "removed": 0}
    if dry_run:
        return report
    removed = 0
    for table in CHAT_TABLES:
        try:
            removed += conn.execute("DELETE FROM %s" % table).rowcount or 0
        except sqlite3.Error as error:
            LOG.warning("تفريغ %s فشل: %s", table, error)
    try:
        conn.execute("VACUUM")
    except sqlite3.Error:
        pass
    report["removed"] = removed
    LOG.warning("تفريغ قاعدة الشات: %d صف", removed)
    return report


def prune_push_tokens(days=None, dry_run=False):
    """تنضيف توكنات الأجهزة: حساب محذوف أو توكن أقدم من المدة → حذف.

    الحساب المحذوف بنعرفه من Firebase Auth نفسه (accounts:lookup) — أدق من
    إننا نبص على مستند users/{uid}، لأن المستند ده مش مضمون إنه موجود لحساب شغال.
    """
    if days is None:
        try:
            days = int(current_config().get("notify_prune_days") or 7)
        except (TypeError, ValueError):
            days = 7
    days = max(1, min(days, 3650))
    cutoff = int(time.time()) - days * 86400
    status, documents = admin_query_tokens()
    if status != 200:
        return {"ok": False, "error": "قراءة التوكنات فشلت (%s)" % status}
    devices = []
    for document in documents:
        fields = document["fields"]
        devices.append({
            "path": short_fs_path(document["path"]),
            "uid": fs_string(fields, "uid"),
            "updated": parse_fs_ts((fields.get("updatedAt") or {}).get("timestampValue")),
        })
    uids = sorted({item["uid"] for item in devices if item["uid"]})
    existing, error = accounts_existing(uids) if uids else (set(), None)
    if error:
        return {"ok": False, "error": "التحقق من الحسابات فشل: %s" % error}
    report = {"ok": True, "dry_run": bool(dry_run), "days": days, "total": len(devices),
              "unique_uids": len(uids), "kept": 0, "deleted_dead_account": 0,
              "deleted_stale": 0, "deleted_no_uid": 0, "failed": 0}
    for item in devices:
        uid = item["uid"]
        reason = ""
        if not uid:
            reason = "deleted_no_uid"
        elif existing is not None and uid not in existing:
            reason = "deleted_dead_account"
        elif item["updated"] and item["updated"] < cutoff:
            reason = "deleted_stale"
        if not reason:
            report["kept"] += 1
            continue
        if dry_run:
            report[reason] += 1
            continue
        if admin_delete(item["path"]) in (200, 204, 404):
            report[reason] += 1
        else:
            report["failed"] += 1
    if report["deleted_dead_account"] or report["deleted_stale"] or report["deleted_no_uid"]:
        LOG.info("تنضيف توكنات: %s", report)
    return report


def local_push_tokens(uid):
    """توكنات الأجهزة من الداتابيز المحلية (التطبيق بيسجلها على /notify/token)."""
    if not uid:
        return []
    with _DB_LOCK:
        conn = db()
        return [row["token"] for row in conn.execute(
            "SELECT token FROM push_tokens WHERE uid = ? ORDER BY updated_at DESC LIMIT 20", (uid,))]


def notify_token_register(uid, token, platform="android"):
    """تسجيل جهاز محليًا — مفيش Firestore في المسار."""
    now = int(time.time())
    with _DB_LOCK:
        conn = db()
        conn.execute(
            "INSERT INTO push_tokens (token, uid, platform, updated_at) VALUES (?,?,?,?)"
            " ON CONFLICT(token) DO UPDATE SET uid = excluded.uid,"
            " platform = excluded.platform, updated_at = excluded.updated_at",
            (token, uid, platform, now))
    LOG.info("تسجيل جهاز: uid=%s platform=%s", uid, platform)
    return {"ok": True, "uid": uid, "platform": platform, "registered": True}


def notify_token_forget(token):
    with _DB_LOCK:
        conn = db()
        cur = conn.execute("DELETE FROM push_tokens WHERE token = ?", (token,))
    return {"ok": True, "removed": cur.rowcount > 0}


def push_tokens_for(uid):
    """(توكنات الأجهزة، خطأ) — المحلي الأول، وبعدين Firestore لو مفيش حاجة محلية."""
    tokens = local_push_tokens(uid)
    if tokens:
        return tokens, None
    status, documents = admin_query("push_tokens", "uid", uid)
    if status != 200:
        # Firestore مش متاح: مفيش توكن محلي، بس ده مش خطأ في السيرفر
        return [], "قراءة التوكنات فشلت (%s)" % status
    tokens = []
    for document in documents:
        token = fs_string(document["fields"], "token") or short_doc_id(document["path"])
        if token and token not in tokens:
            tokens.append(token)
    return tokens, None


def fcm_send(token, title, body, data, channel=None, collapse_key=None, ttl=None, visible=True):
    """إرسال إشعار لجهاز واحد. (ok, error_code, خطأ)

    visible=False → رسالة بيانات بس (من غير notification): التطبيق بيستقبلها
    في onMessageReceived ومابيظهرش أي حاجة في شريط الإشعارات. بتستخدم في
    إلغاء رنين مكالمة، مش في إشعار المستخدم.
    """
    config = current_config()
    project = str((fcm_key() or {}).get("project_id") or config.get("firebase_project_id") or "").strip()
    if not project:
        return False, "NO_PROJECT", "مشروع Firebase مش معروف"
    android = {"priority": "HIGH"}
    if visible:
        android["notification"] = {"channel_id": channel or "mutaalim_push_v1"}
    if collapse_key:
        android["collapse_key"] = str(collapse_key)[:64]
    if ttl:
        android["ttl"] = str(ttl)
    message = {
        "message": {
            "token": token,
            "data": {str(k): str(v) for k, v in (data or {}).items()},
            "android": android,
        }
    }
    if visible:
        message["message"]["notification"] = {"title": title, "body": body}
    url = "%s/v1/projects/%s/messages:send" % (FCM_BASE.rstrip("/"), project)
    status, payload, error = admin_request("POST", url, message, scopes=(SCOPE_MESSAGING,))
    if error:
        return False, "NETWORK", error
    if status == 200:
        # اسم الرسالة اللي جوجل رجّعته = دليل القبول (بيتسجل في الرد للتشخيص)
        return True, "", str((payload or {}).get("name") or "")
    details = payload if isinstance(payload, dict) else {}
    error_info = (((details.get("error") or {}).get("details") or [{}])[0] or {}).get("errorCode") or ""
    if not error_info:
        error_info = str((details.get("error") or {}).get("status") or "")
    return False, error_info or "HTTP_%d" % status, json.dumps(details, ensure_ascii=False)[:200]


def user_display_name(uid):
    """اسم صاحب الحساب من users/<uid> — بكاش ٥ دقايق. بيرجّع "" لو مش موجود."""
    if not uid:
        return ""
    key = "name|" + uid
    cached = member_cache_get(key)
    if cached is not None:
        return cached
    name = ""
    with _DB_LOCK:
        conn = db()
        row = conn.execute(
            "SELECT display_name FROM cohort_members WHERE uid = ? AND display_name <> ''"
            " ORDER BY joined_at DESC LIMIT 1", (uid,)).fetchone()
        if row is not None:
            name = clean_text(row["display_name"], 60)
    if name:
        member_cache_put(key, name, 300)
        return name
    status, fields = admin_get("users/%s" % uid)
    if status == 200 and isinstance(fields, dict):
        for field in ("displayName", "name", "studentName"):
            name = fs_string(fields, field)
            if name:
                break
    name = clean_text(name, 60)
    member_cache_put(key, name, 300)
    return name


LIVEKIT_KEYS_FILE = os.environ.get("RAFIQ_LIVEKIT_KEYS") or os.path.join(BASE_DIR, "livekit-keys")


def livekit_settings():
    """(api_key, api_secret, public_url) — من config.json أو من livekit-keys اللي المثبّت بيكتبه."""
    config = current_config()
    values = {
        "API_KEY": str(config.get("livekit_api_key") or "").strip(),
        "API_SECRET": str(config.get("livekit_api_secret") or "").strip(),
        "PUBLIC_IP": str(config.get("livekit_public_ip") or "").strip(),
        "PORT": str(config.get("livekit_port") or "7880").strip(),
    }
    if os.path.isfile(LIVEKIT_KEYS_FILE):
        try:
            with open(LIVEKIT_KEYS_FILE, encoding="utf-8") as handle:
                for line in handle:
                    line = line.strip()
                    if not line or line.startswith("#") or "=" not in line:
                        continue
                    name, value = line.split("=", 1)
                    name = name.strip().upper()
                    if name in values and not values[name]:
                        values[name] = value.strip().strip('"').strip("'")
        except OSError:
            pass
    url = str(config.get("livekit_public_url") or "").strip()
    if not url and values["PUBLIC_IP"]:
        url = "ws://%s:%s" % (values["PUBLIC_IP"], values["PORT"] or "7880")
    return values["API_KEY"], values["API_SECRET"], url


def b64url_json(payload):
    raw = json.dumps(payload, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
    return base64.urlsafe_b64encode(raw).decode("ascii").rstrip("=")


def livekit_token(api_key, api_secret, identity, name, room, ttl=7200):
    """توكن دخول LiveKit (JWT HS256) — الغرفة والهوية والصلاحيات جواه."""
    now = int(time.time())
    header = {"alg": "HS256", "typ": "JWT"}
    claims = {
        "exp": now + int(ttl), "nbf": now - 5, "iss": api_key, "sub": identity,
        "name": name or identity,
        "video": {"room": room, "roomJoin": True, "canPublish": True,
                  "canSubscribe": True, "canPublishData": True},
    }
    signing = b64url_json(header) + "." + b64url_json(claims)
    signature = hmac.new(api_secret.encode("utf-8"), signing.encode("ascii"),
                         hashlib.sha256).digest()
    return signing + "." + base64.urlsafe_b64encode(signature).decode("ascii").rstrip("=")


def notify_call_ring(callee, caller, call_id, room):
    """إشعار مكالمة جاية — عشان التليفون يرن والتطبيق مش مفتوح.

    رسالة إشعار عادية (مش بيانات بس) عشان النظام يعرضها حتى لو التطبيق مقفول،
    وttl قصير عشان مكالمة فاتت ما توصلش متأخرة بعد دقايق.
    """
    config = current_config()
    if not config.get("notify_enabled", True) or not config.get("notify_calls", True):
        return {"ok": False, "skipped": "notify_calls مقفول", "sent": 0}
    caller_name = user_display_name(caller) or "طالب"
    data = {
        "type": "call_ring", "route": "dofaati", "callId": str(call_id),
        "batchId": room, "room": room, "fromUid": caller,
        "fromName": caller_name, "kind": "audio", "group": "0",
    }
    return notify_uids([callee], "مكالمة من %s" % caller_name,
                       "مكالمة صوتية جاية — افتح التطبيق للرد", data,
                       sender="call", event="call_ring",
                       channel=str(config.get("call_notify_channel") or "mutaalim_push_v1"),
                       collapse_key="call_%s" % call_id, ttl="60s")


def notify_room_ring(uid, host, call_id, room, count):
    """إشعار مكالمة جماعية — نفس نوع call_ring ومعاه groupCall=1."""
    config = current_config()
    if not config.get("notify_enabled", True) or not config.get("notify_calls", True):
        return {"ok": False, "skipped": "notify_calls مقفول", "sent": 0}
    host_name = user_display_name(host) or "طالب"
    data = {
        "type": "call_ring", "groupCall": "1", "route": "dofaati",
        "callId": str(call_id), "batchId": room, "room": room,
        "fromUid": host, "fromName": host_name, "kind": "audio",
        "members": str(count),
    }
    return notify_uids([uid], "مكالمة جماعية من %s" % host_name,
                       "مكالمة صوتية جماعية — افتح التطبيق للانضمام", data,
                       sender="call", event="call_group_ring",
                       channel=str(config.get("call_notify_channel") or "mutaalim_push_v1"),
                       collapse_key="call_g%s" % call_id, ttl="60s")


def notify_room_end(uids, call_id, reason="ended"):
    """قفل المكالمة الجماعية: رسالة بيانات بس — بتوقف الرنين والشاشة عند الباقي."""
    data = {"type": "call_cancel", "groupCall": "1", "route": "dofaati",
            "callId": str(call_id), "reason": reason}
    return notify_uids(uids, "", "", data, sender="call", event="call_group_end",
                       collapse_key="call_g%s" % call_id, ttl="20s", visible=False)


def notify_call_cancel(callee, call_id, reason="hangup"):
    """إلغاء الرنين: رسالة بيانات بس — بتوقف النغمة من غير أي إشعار في الشريط."""
    data = {"type": "call_cancel", "route": "dofaati", "callId": str(call_id),
            "reason": reason}
    return notify_uids([callee], "", "", data, sender="call", event="call_cancel",
                       collapse_key="call_%s" % call_id, ttl="20s", visible=False)


def notify_event_texts(event, cohort_title, name):
    """نصوص الإشعارات — مكتوبة هنا، مش من التطبيق (عشان محدش يزوّر «تم القبول»)."""
    if event == "join_request":
        return ("طلب انضمام جديد", "%s عايز ينضم لدفعة %s" % (name, cohort_title),
                {"type": event, "route": "dofaati"})
    if event == "join_approved":
        return ("تم قبولك في الدفعة", "أهلاً بيك في %s — تقدر تدخل الشات دلوقتي" % cohort_title,
                {"type": event, "route": "dofaati"})
    if event == "join_rejected":
        return ("طلب الانضمام", "طلبك في %s ما اتقبلش" % cohort_title, {"type": event, "route": "dofaati"})
    return ("متعلم", "عندك إشعار جديد", {"type": event})


# ---------------- محرّك الإشعارات: مراقبة طلبات الانضمام ----------------
_NOTIFY_LOCK = threading.RLock()
_NOTIFY_STATS = {"last_run": None, "last_error": "", "last_index_hint": "", "runs": 0, "sent": 0}
_LAST_FS_ERROR = {"text": ""}


def clean_text(value, limit=120):
    """نص آمن للإشعار: من غير أسطر ولا حروف تحكم ولا طول زيادة."""
    text = "".join(char for char in str(value or "") if char.isprintable())
    return text.strip()[:limit]


def cohort_supervisors(cohort):
    """(قايمة المشرفين, اسم الدفعة) — من creatorUid + الأعضاء role=SUPERVISOR."""
    cache_key = "sup|" + cohort
    cached = member_cache_get(cache_key)
    if cached is not None:
        return cached
    ttl = int(current_config().get("membership_cache_seconds") or 60)
    uids = []
    title = ""
    with _DB_LOCK:
        conn = db()
        row = conn.execute("SELECT creator_uid, title FROM cohorts WHERE id = ?", (cohort,)).fetchone()
        if row is not None:
            title = clean_text(row["title"], 80)
            if row["creator_uid"]:
                uids.append(row["creator_uid"])
            for item in conn.execute(
                "SELECT uid FROM cohort_members WHERE cohort_id = ? AND role = 'SUPERVISOR'"
                " ORDER BY joined_at", (cohort,)):
                if item["uid"] and item["uid"] not in uids:
                    uids.append(item["uid"])
            result = (uids, title or "الدفعة")
            member_cache_put(cache_key, result, ttl)
            return result
    status, fields = admin_get("cohorts/%s" % cohort)
    if status == 200 and fields is not None:
        creator = fs_string(fields, "creatorUid")
        title = clean_text(fs_string(fields, "title"), 80)
        if creator:
            uids.append(creator)
    status, documents = admin_query("members", "role", "SUPERVISOR", parent="cohorts/%s" % cohort)
    if status == 200:
        for document in documents:
            uid = fs_string(document["fields"], "userId") or short_doc_id(document["path"])
            if uid and uid not in uids:
                uids.append(uid)
    result = (uids, title or "الدفعة")
    if status in (200, 404) or uids:
        member_cache_put(cache_key, result, ttl)
    return result


def notify_uids(uids, title, body, data, sender="server", event="",
               channel=None, collapse_key=None, ttl=None, visible=True):
    """إرسال إشعار لمجموعة مستخدمين، مع تنضيف التوكنات الميتة. بيرجّع ملخص."""
    summary = {"recipients": 0, "tokens": 0, "sent": 0, "failed": 0, "removed": 0, "errors": []}
    title = clean_text(title, 100)
    body = clean_text(body, 200)
    seen = set()
    for uid in uids:
        uid = clean_text(uid, 128)
        if not uid or uid in seen:
            continue
        seen.add(uid)
        tokens, error = push_tokens_for(uid)
        if error:
            summary["errors"].append({"uid": uid, "error": error})
            continue
        summary["recipients"] += 1
        for token in tokens:
            summary["tokens"] += 1
            ok, code, detail = fcm_send(token, title, body, data, channel=channel,
                                       collapse_key=collapse_key, ttl=ttl, visible=visible)
            if ok:
                summary["sent"] += 1
                if detail and len(summary.setdefault("message_ids", [])) < 3:
                    summary["message_ids"].append(detail)
                continue
            summary["failed"] += 1
            summary["errors"].append({"uid": uid, "code": code})
            # التوكن الميت بيتشال فورًا عشان ما نحاولش تاني
            if code in ("UNREGISTERED", "INVALID_ARGUMENT", "SENDER_ID_MISMATCH"):
                if admin_delete("push_tokens/%s" % token) in (200, 204, 404):
                    summary["removed"] += 1
        conn = db()
        conn.execute(
            "INSERT INTO notify_log (ts, sender, event, recipient, tokens, sent, failed, removed)"
            " VALUES (?,?,?,?,?,?,?,?)",
            (int(time.time()), sender, event, uid, len(tokens), summary["sent"], summary["failed"],
             summary["removed"]))
    return summary


def notify_state_row(path):
    row = db().execute("SELECT * FROM notify_state WHERE path = ?", (path,)).fetchone()
    return row


def notify_state_save(path, cohort, requester, name, status, pending=0, final=0):
    now = int(time.time())
    conn = db()
    existing = notify_state_row(path)
    if existing is None:
        conn.execute(
            "INSERT INTO notify_state (path, cohort, requester, name, status, notified_pending,"
            " notified_final, first_seen, updated_at) VALUES (?,?,?,?,?,?,?,?,?)",
            (path, cohort, requester, name, status, pending, final, now, now))
    else:
        conn.execute(
            "UPDATE notify_state SET status = ?, name = ?, updated_at = ?,"
            " notified_pending = MAX(notified_pending, ?), notified_final = MAX(notified_final, ?)"
            " WHERE path = ?",
            (status, name or existing["name"], now, pending, final, path))


def short_fs_path(path):
    """اسم المستند الكامل من Firestore → مسار نسبي (cohorts/x/requests/y)."""
    text = path or ""
    if "/documents/" in text:
        text = text.split("/documents/", 1)[1]
    return text.strip("/")


def request_parts(path):
    """cohorts/<id>/requests/<uid> → (id, uid) — وإلا ("", "")."""
    bits = [part for part in short_fs_path(path).split("/") if part]
    if len(bits) >= 4 and bits[-4] == "cohorts" and bits[-2] == "requests":
        return bits[-3], bits[-1]
    return "", ""


def notify_pending_requests():
    """(قايمة [(cohort, requester, name)] أو None لو فشلت) — المحلي الأول، Firestore بديل."""
    with _DB_LOCK:
        conn = db()
        known = conn.execute("SELECT COUNT(*) AS n FROM cohorts").fetchone()["n"]
        if known:
            rows = conn.execute(
                "SELECT cohort_id, uid, display_name FROM cohort_requests"
                " WHERE status = 'PENDING' ORDER BY requested_at LIMIT 200").fetchall()
            return [(row["cohort_id"], row["uid"], row["display_name"] or "") for row in rows]
    status, documents = admin_query("requests", "status", "PENDING", all_descendants=True)
    if status != 200:
        return None
    items = []
    for document in documents:
        cohort, requester = request_parts(document["path"])
        if cohort and requester:
            items.append((cohort, requester, fs_string(document["fields"], "displayName") or ""))
    return items


def local_cohort_known(cohort_id):
    with _DB_LOCK:
        conn = db()
        return conn.execute("SELECT 1 FROM cohorts WHERE id = ?", (cohort_id,)).fetchone() is not None


def notify_watch_once():
    """دورة واحدة: طلب جديد → إشعار للمشرفين، وتغيّر الحالة → إشعار للطالب."""
    if not fcm_ready():
        return {"ok": False, "error": "الإشعارات مش متظبطة (مفيش fcm-service-account.json)"}
    config = current_config()
    max_per_poll = int(config.get("notify_max_per_poll") or 50)
    total = {"new_requests": 0, "decided": 0, "sent": 0, "failed": 0, "removed": 0, "skipped": 0}
    budget = max_per_poll
    pending = notify_pending_requests()
    if pending is None:
        detail = (_LAST_FS_ERROR.get("text") or "")[:300]
        message = "قراءة الطلبات فشلت%s" % ((" — " + detail) if detail else "")
        _NOTIFY_STATS["last_error"] = message
        return {"ok": False, "error": message, "index_hint": _NOTIFY_STATS.get("last_index_hint") or None}
    for cohort, requester, display in pending:
        relative = "cohorts/%s/requests/%s" % (cohort, requester)
        name = clean_text(display, 60) or "طالب"
        row = notify_state_row(relative)
        if row is not None and row["notified_pending"]:
            continue
        if budget <= 0:
            total["skipped"] += 1
            continue
        supervisors, cohort_title = cohort_supervisors(cohort)
        if not supervisors:
            notify_state_save(relative, cohort, requester, name, "PENDING")
            continue
        title, body, data = notify_event_texts("join_request", cohort_title, name)
        data = dict(data, batchId=cohort, requesterUid=requester)
        result = notify_uids(supervisors, title, body, data, sender="watch", event="join_request")
        total["new_requests"] += 1
        total["sent"] += result["sent"]
        total["failed"] += result["failed"]
        total["removed"] += result["removed"]
        budget -= max(1, result["sent"])
        # لو مفيش أي جهاز استلم (المشرف لسه ما سجّلش توكن)، بنسيبها مفتوحة ساعة ونحاول تاني
        fresh = bool(row is None) or (int(time.time()) - int(row["first_seen"] or 0) < 3600)
        notify_state_save(relative, cohort, requester, name, "PENDING",
                          pending=1 if result["sent"] > 0 else 0)
        if result["sent"] == 0 and not fresh:
            notify_state_save(relative, cohort, requester, name, "PENDING", final=1)
    # الطلبات اللي شفناها واتقررت بعد كده
    cutoff = int(time.time()) - 7 * 86400
    rows = db().execute(
        "SELECT * FROM notify_state WHERE notified_final = 0 AND notified_pending = 1"
        " AND first_seen >= ? ORDER BY updated_at LIMIT 200", (cutoff,)).fetchall()
    for row in rows:
        current = ""
        if local_cohort_known(row["cohort"]):
            with _DB_LOCK:
                conn = db()
                local = conn.execute(
                    "SELECT status FROM cohort_requests WHERE cohort_id = ? AND uid = ?",
                    (row["cohort"], row["requester"])).fetchone()
            if local is None:
                notify_state_save(row["path"], row["cohort"], row["requester"], row["name"],
                                  "GONE", final=1)
                continue
            current = (local["status"] or "").upper()
        else:
            status, fields = admin_get(short_fs_path(row["path"]))
            if status == 404:
                notify_state_save(row["path"], row["cohort"], row["requester"], row["name"],
                                  "GONE", final=1)
                continue
            if status != 200 or fields is None:
                continue
            current = fs_string(fields, "status").upper()
        if current == "PENDING":
            continue
        if current not in ("APPROVED", "REJECTED"):
            continue
        if budget <= 0:
            total["skipped"] += 1
            continue
        _supervisors, cohort_title = cohort_supervisors(row["cohort"])
        event = "join_approved" if current == "APPROVED" else "join_rejected"
        title, body, data = notify_event_texts(event, cohort_title, row["name"] or "طالب")
        data = dict(data, batchId=row["cohort"])
        result = notify_uids([row["requester"]], title, body, data, sender="watch", event=event)
        total["decided"] += 1
        total["sent"] += result["sent"]
        total["failed"] += result["failed"]
        total["removed"] += result["removed"]
        budget -= 1
        stale = (int(time.time()) - int(row["first_seen"] or 0)) > 86400
        notify_state_save(row["path"], row["cohort"], row["requester"], row["name"], current,
                          final=1 if (result["sent"] > 0 or stale) else 0)
    _NOTIFY_STATS["last_run"] = int(time.time())
    _NOTIFY_STATS["runs"] += 1
    _NOTIFY_STATS["sent"] += total["sent"]
    _NOTIFY_STATS["last_error"] = ""
    # بعد الطلبات: رسايل شات الدفعات الجديدة
    try:
        with _DB_LOCK:
            local_cohorts = db().execute("SELECT COUNT(*) AS n FROM cohorts").fetchone()["n"]
        if local_cohorts:
            messages = watch_local_messages_once(budget=max(1, max_per_poll - total["sent"]))
        else:
            messages = watch_messages_once(budget=max(1, max_per_poll - total["sent"]))
        if messages.get("messages") or messages.get("sent"):
            total["chat_messages"] = messages.get("messages", 0)
            total["sent"] += messages.get("sent", 0)
            total["failed"] += messages.get("failed", 0)
            total["removed"] += messages.get("removed", 0)
        if not messages.get("ok", True):
            total["messages_error"] = messages.get("error")
    except Exception as error:  # noqa: BLE001
        LOG.warning("دورة رسايل فشلت: %s", error)
        total["messages_error"] = str(error)
    if total["sent"] or total["decided"] or total["new_requests"]:
        LOG.info("إشعارات: %s", total)
    return dict(total, ok=True)


def watch_local_messages_once(budget=50):
    """رسايل جديدة في شات الدفعات من الداتابيز المحلية → إشعار للباقي (مفيش Firestore)."""
    config = current_config()
    if not config.get("notify_messages", True):
        return {"ok": True, "skipped": "notify_messages مقفول"}
    cursor = meta_get("local_messages_since", "")
    if not cursor:
        # أول تشغيل: من آخر رسالة موجودة دلوقتي — مفيش إشعارات عن تاريخ قديم
        with _DB_LOCK:
            top = db().execute("SELECT COALESCE(MAX(id), 0) AS m FROM messages").fetchone()["m"]
        meta_put("local_messages_since", int(top or 0))
        return {"ok": True, "first_run": True, "sent": 0}
    since_id = int_or_none(cursor) or 0
    with _DB_LOCK:
        conn = db()
        rows = conn.execute(
            "SELECT m.id, m.room, m.sender, m.sender_name, m.kind, m.body FROM messages m"
            " JOIN cohorts c ON c.id = m.room WHERE m.id > ? AND m.deleted_at IS NULL"
            " ORDER BY m.id LIMIT 200", (since_id,)).fetchall()
    total = {"ok": True, "messages": 0, "sent": 0, "failed": 0, "removed": 0, "skipped": 0}
    newest = since_id
    for row in rows:
        newest = max(newest, int(row["id"]))
        if budget <= 0:
            total["skipped"] += 1
            continue
        members, title = cohort_member_uids(row["room"])
        targets = [uid for uid in members if uid and uid != row["sender"]]
        if not targets:
            continue
        sender_name = row["sender_name"] or user_display_name(row["sender"]) or "طالب"
        preview = " ".join((row["body"] or "").split())[:120]
        if not preview:
            preview = KIND_LABEL.get(row["kind"], "مرفق")
        data = {"type": "chat_message", "route": "dofaati", "batchId": row["room"],
                "room": row["room"], "messageId": str(row["id"])}
        result = notify_uids(targets, "دفعة %s" % (title or ""), "%s: %s" % (sender_name, preview),
                             data, sender="watch", event="chat_message")
        total["messages"] += 1
        total["sent"] += result["sent"]
        total["failed"] += result["failed"]
        total["removed"] += result["removed"]
        budget -= 1
    meta_put("local_messages_since", newest)
    return total


def notify_watcher_loop():
    """ثريد في الخلفية: طلبات الانضمام + رسايل الشات كل notify_poll_seconds."""
    while True:
        interval = 60
        try:
            interval = max(15, int(current_config().get("notify_poll_seconds") or 60))
            if fcm_ready() and current_config().get("notify_watch", True):
                with _NOTIFY_LOCK:
                    notify_watch_once()
        except Exception as error:  # noqa: BLE001
            _NOTIFY_STATS["last_error"] = str(error)
            LOG.warning("دورة إشعارات فشلت: %s", error)
        time.sleep(interval)


def start_notify_watcher():
    thread = threading.Thread(target=notify_watcher_loop, name="notify-watcher", daemon=True)
    thread.start()
    return thread


# ---------------- الربط بتليجرام وجدول المذاكرة ----------------
INTERNAL_SECRET_FILE = os.environ.get("RAFIQ_INTERNAL_SECRET_FILE") or os.path.join(BASE_DIR, "internal.secret")
CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"   # من غير 0/O/1/I عشان تتقرا
CODE_LENGTH = 8
CODE_TTL = 600                       # ١٠ دقايق
CODE_MAX_ATTEMPTS = 5
MAX_SESSIONS = 100
TIME_RE = re.compile(r"^([01][0-9]|2[0-3]):[0-5][0-9]$")
_INTERNAL = {"secret": None}


def internal_secret():
    """سر داخلي بين السيرفر والبوت — مش بيوصل للتطبيق ولا بيطلع في أي رد."""
    if _INTERNAL["secret"]:
        return _INTERNAL["secret"]
    from_config = str(current_config().get("internal_secret") or "").strip()
    if from_config:
        _INTERNAL["secret"] = from_config
        return from_config
    try:
        with open(INTERNAL_SECRET_FILE, "r", encoding="utf-8") as handle:
            stored = handle.read().strip()
        if stored:
            _INTERNAL["secret"] = stored
            return stored
    except OSError:
        pass
    generated = os.urandom(24).hex()
    try:
        fd = os.open(INTERNAL_SECRET_FILE, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as handle:
            handle.write(generated + "\n")
    except OSError as error:
        LOG.warning("كتابة السر الداخلي فشلت: %s", error)
    _INTERNAL["secret"] = generated
    return generated


def new_code():
    return "".join(secrets.choice(CODE_ALPHABET) for _ in range(CODE_LENGTH))


def deep_link(code):
    username = str(current_config().get("bot_username") or "motaaalim_helper_bot").lstrip("@")
    return "https://t.me/%s?start=%s" % (username, code)


def schedule_dict(row):
    if row is None:
        return {"sessions": [], "updated_at": None}
    try:
        sessions = json.loads(row["payload"])
    except (TypeError, ValueError):
        sessions = []
    return {"sessions": sessions if isinstance(sessions, list) else [],
            "updated_at": row["updated_at"]}


# ---------------- الواجبات والامتحانات والساعات ----------------
STUDY_TZ = "Africa/Cairo"
MAX_STUDY_SUBJECTS = 60
MAX_STUDY_TASKS = 500
MAX_STUDY_EXAMS = 100
MAX_STUDY_SESSIONS = 3000


def study_tz():
    try:
        from zoneinfo import ZoneInfo
        return ZoneInfo(STUDY_TZ)
    except Exception:  # noqa: BLE001
        return None


def _local_moment(stamp=None):
    seconds = time.time() if stamp is None else stamp
    zone = study_tz()
    return datetime.fromtimestamp(seconds, zone) if zone else datetime.fromtimestamp(seconds)


def week_start_ms(stamp=None):
    """بداية الأسبوع الدراسي (السبت ٠٠:٠٠ بتوقيت القاهرة) بالميلي ثانية."""
    moment = _local_moment(stamp)
    back = (moment.weekday() - 5) % 7          # ٥ = السبت
    start = (moment - timedelta(days=back)).replace(hour=0, minute=0, second=0, microsecond=0)
    return int(start.timestamp() * 1000)


def day_start_ms(stamp=None):
    moment = _local_moment(stamp)
    return int(moment.replace(hour=0, minute=0, second=0, microsecond=0).timestamp() * 1000)


def study_totals(conn, uid, since_ms):
    rows = conn.execute(
        "SELECT subject_id, SUM(minutes) AS minutes, COUNT(*) AS sessions FROM study_sessions"
        " WHERE uid = ? AND started_at >= ? GROUP BY subject_id",
        (uid, since_ms)).fetchall()
    total, count, by_subject = 0, 0, {}
    for row in rows:
        minutes = int(row["minutes"] or 0)
        total += minutes
        count += int(row["sessions"] or 0)
        by_subject[str(row["subject_id"] or "")] = minutes
    return {"minutes": total, "hours": round(total / 60.0, 2),
            "sessions": count, "by_subject": by_subject}


# ---------------- المكالمات ----------------
CALL_TYPES = ("accept", "reject", "busy", "offer", "answer", "ice", "hangup")
CALL_RING_TIMEOUT = 45          # ثانية قبل ما المكالمة تبقى فايتة
BUILD_TAG = "2027-01-01.5"     # علامة النسخة — بتتغيّر مع كل تحديث بيتعمله على اللابتوب


_BUILD_FP_CACHE = {}


def build_fingerprint():
    """بصمة الملف اللي شغال فعلًا: sha256 كامل + الحجم + وقت التعديل.

    بتتغيّر لوحدها مع أي نشر من غير ما حد يفتكر يزوّد BUILD_TAG، فمقارنة
    build_hash بالـsha256 بتاع الملف في الكوميت بتثبت إن النشر وصل.
    """
    # كاش على (mtime, size): الملف بيتقرا ويتهاش ٦٠٠ كيلو في كل نداء /health،
    # وده كان بيخلي /health نفسه ياخد ٥ ثواني على الهارد القديم. المفتاح بيتغير
    # لوحده مع أي نشر، فمفيش أي بصمة قديمة بتفضل ظاهرة.
    global _BUILD_FP_CACHE
    try:
        path = os.path.abspath(__file__)
        stat_info = os.stat(path)
        key = (int(stat_info.st_mtime), stat_info.st_size)
        cached = _BUILD_FP_CACHE
        if cached.get("key") == key and cached.get("data"):
            return cached["data"]
        with open(path, "rb") as handle:
            digest = hashlib.sha256(handle.read()).hexdigest()
        data = {"build_hash": digest,
                "build_bytes": stat_info.st_size,
                "build_mtime": int(stat_info.st_mtime)}
        _BUILD_FP_CACHE = {"key": key, "data": data}
        return data
    except OSError:
        return {}
CALL_WAIT_DEFAULT = 20
CALL_WAIT_MAX = 25
CALL_POLL_STEP = 1.0
ROOM_MAX_PARTICIPANTS = 6       # المايسترو + 5 (ميش: كل واحد بيتصل بكل واحد)
MAX_WAITERS = 40
_WAITERS = {"count": 0}
_WAITERS_LOCK = threading.Lock()


def call_dict(row):
    duration = 0
    if row["answered_at"] and row["ended_at"]:
        duration = max(0, int((row["ended_at"] - row["answered_at"]) / 1000))
    return {
        "id": row["id"],
        "room": row["room"],
        "caller": row["caller"],
        "callee": row["callee"],
        "state": row["state"],
        "created_at": row["created_at"],
        "answered_at": row["answered_at"],
        "ended_at": row["ended_at"],
        "ended_reason": row["ended_reason"],
        "duration": duration,
    }


def room_call_dict(row):
    """مكالمة جماعية — نفس شكل call_dict بس بعلم group وبدون callee."""
    return {
        "id": row["id"], "room": row["room"], "host": row["host"], "state": row["state"],
        "created_at": row["created_at"], "ended_at": row["ended_at"],
        "ended_reason": row["ended_reason"], "group": True,
    }


def room_members_raw(conn, call_id):
    """صفوف الأعضاء الخام — من غير أي نداء شبكة (الأسماء بتتحسب بره قفل الداتابيز)."""
    return conn.execute(
        "SELECT * FROM room_members WHERE call_id = ?"
        " ORDER BY (state = 'JOINED') DESC, joined_at IS NULL, joined_at, uid", (call_id,)
    ).fetchall()


def room_members_named(rows):
    """أعضاء المكالمة بأسمائهم (الاسم بكاش 5 دقايق)."""
    return [{"uid": row["uid"], "state": row["state"],
             "name": user_display_name(row["uid"]), "joined_at": row["joined_at"]}
            for row in rows]


def room_call_state(conn, call_id, now_ms):
    """(row|None, صفوف الأعضاء الخام) — مع تنضيف المكالمات القديمة الأول."""
    expire_room_calls(conn, now_ms)
    row = conn.execute("SELECT * FROM room_calls WHERE id = ?", (call_id,)).fetchone()
    if row is None:
        return None, []
    return row, room_members_raw(conn, call_id)


def room_joined_count(conn, call_id):
    row = conn.execute(
        "SELECT COUNT(*) AS n FROM room_members WHERE call_id = ? AND state = 'JOINED'", (call_id,)
    ).fetchone()
    return int(row["n"] if row else 0)


def expire_room_calls(conn, now_ms):
    """رنين عدّى 45 ثانية من غير اتنين = missed، ومكالمة فضل فيها واحد = خلصت."""
    limit = now_ms - CALL_RING_TIMEOUT * 1000
    for row in conn.execute(
        "SELECT * FROM room_calls WHERE state = 'RINGING' AND created_at < ?", (limit,)
    ).fetchall():
        if room_joined_count(conn, row["id"]) >= 2:
            conn.execute("UPDATE room_calls SET state = 'ACTIVE' WHERE id = ?", (row["id"],))
        else:
            conn.execute(
                "UPDATE room_calls SET state = 'ENDED', ended_at = ?, ended_reason = 'missed'"
                " WHERE id = ?", (now_ms, row["id"]))
    for row in conn.execute("SELECT * FROM room_calls WHERE state = 'ACTIVE'").fetchall():
        if room_joined_count(conn, row["id"]) < 2:
            conn.execute(
                "UPDATE room_calls SET state = 'ENDED', ended_at = ?, ended_reason = 'left'"
                " WHERE id = ?", (now_ms, row["id"]))


def expire_calls(conn, now_ms):
    """المكالمات اللي رنّت أكتر من ٤٥ ثانية بتبقى missed وتتقفل."""
    limit = now_ms - CALL_RING_TIMEOUT * 1000
    stale = conn.execute(
        "SELECT * FROM calls WHERE state = 'RINGING' AND created_at < ?", (limit,)
    ).fetchall()
    for row in stale:
        conn.execute(
            "UPDATE calls SET state = 'ENDED', ended_at = ?, ended_reason = 'missed' WHERE id = ?",
            (now_ms, row["id"]),
        )
        record_call_message(conn, row["id"], now_ms)


def record_call_message(conn, call_id, now_ms):
    """بيسجّل المكالمة في الشات (idempotent بمفتاح client_id)."""
    row = conn.execute("SELECT * FROM calls WHERE id = ?", (call_id,)).fetchone()
    if row is None:
        return
    duration = 0
    if row["answered_at"] and row["ended_at"]:
        duration = max(0, int((row["ended_at"] - row["answered_at"]) / 1000))
    # نص مقروء للمستخدم — التطبيق مايعرفش نوع 'call' فكان بيعرض JSON خام.
    # البيانات المنظمة موجودة أصلاً في جدول calls، فمفيش حاجة بتضيع.
    reason = str(row["ended_reason"] or "ended").strip().lower()
    if reason in ("missed", "timeout", "no_answer", "no-answer"):
        body = "\U0001F4DE مكالمة فائتة"
    elif duration >= 60:
        body = "\U0001F4DE مكالمة صوتية — %d دقيقة و%d ثانية" % (duration // 60, duration % 60)
    elif duration > 0:
        body = "\U0001F4DE مكالمة صوتية — %d ثانية" % duration
    else:
        body = "\U0001F4DE مكالمة صوتية"
    conn.execute(
        """
        INSERT OR IGNORE INTO messages
            (room, sender, sender_name, kind, body, file_path, created_at, client_id,
             reply_to, forwarded_from, forwarded_room)
        VALUES (?, ?, '', 'call', ?, NULL, ?, ?, NULL, NULL, NULL)
        """,
        (row["room"], row["caller"], body, now_ms, "call-%d" % row["id"]),
    )


# STUN عام مجاني — لازم على الأقل ده عشان الـP2P يشتغل من ورا NAT عادي
DEFAULT_STUN = ("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302")


_TURN_API_CACHE = {"at": 0.0, "servers": None}


def turn_api_credentials():
    """iceServers من مزوّد TURN عبر API (زي Metered) — بكاش، ومن غير أي تسريب للمفتاح.

    بيرجّع [] لو المشوّد مش متظبط. لو النداء فشل وبيرجّع آخر نسخة ناجحة لو موجودة،
    عشان مكالمة شغالة ما تقعش لمجرد إن الـAPI اتأخر لحظة.
    """
    config = current_config()
    url = str(config.get("turn_api_url") or "").strip()
    key = str(config.get("turn_api_key") or "").strip()
    if not url:
        return []
    if not key:
        # ممكن اللينك نفسه يكون فيه apiKey= جاهز
        if "apikey=" in url.lower():
            key = ""
        else:
            return []
    try:
        ttl = int(config.get("turn_api_ttl") or 600)
    except (TypeError, ValueError):
        ttl = 600
    now = time.time()
    cached = _TURN_API_CACHE.get("servers")
    if cached is not None and now - _TURN_API_CACHE.get("at", 0.0) < ttl:
        return cached
    target = url if not key else url + ("&" if "?" in url else "?") + urllib.parse.urlencode({"apiKey": key})
    try:
        with urllib.request.urlopen(target, timeout=8) as response:
            payload = json.loads(response.read().decode("utf-8", "replace"))
    except Exception as error:  # noqa: BLE001 - المكالمة ما تقعش عشان مزوّد خارجي
        LOG.warning("turn api: جلب الـcredentials فشل (%s)", type(error).__name__)
        return cached or []
    if isinstance(payload, list):
        items = payload
    elif isinstance(payload, dict):
        items = payload.get("iceServers") or payload.get("ice_servers") or []
    else:
        items = []
    servers = []
    for item in items:
        if not isinstance(item, dict):
            continue
        urls = item.get("urls") or item.get("url")
        if isinstance(urls, str):
            urls = [urls]
        if not urls:
            continue
        entry = {"urls": [str(u).strip() for u in urls if str(u).strip()]}
        if not entry["urls"]:
            continue
        if item.get("username"):
            entry["username"] = str(item["username"])
        if item.get("credential"):
            entry["credential"] = str(item["credential"])
        servers.append(entry)
    if servers:
        _TURN_API_CACHE.update({"at": now, "servers": servers})
        LOG.info("turn api: %d خادم TURN اتقرأ من المزوّد", len(servers))
        return servers
    LOG.warning("turn api: الرد مفيهوش أي خادم TURN")
    return cached or []


def ice_servers(uid):
    """STUN + TURN. ثلاث طرق للـTURN، بأولوية: API المزوّد، ثم TURN REST، ثم credentials ثابتة.

    كلهم بيخرجوا في نفس الشكل اللي التطبيق بيقراه (`urls` + `username` + `credential`)،
    فتبديل المزوّد = تغيير في config.json بس، من غير أي كود جديد ولا تحديث للتطبيق.
    """
    config = current_config()
    servers = []
    stun = [url for url in (config.get("ice_stun") or DEFAULT_STUN)
            if isinstance(url, str) and url.strip()]
    if stun:
        servers.append({"urls": [url.strip() for url in stun]})
    turn_url = str(config.get("turn_url") or "").strip()
    turn_urls = [item.strip() for item in turn_url.split(",") if item.strip()]
    api_servers = turn_api_credentials()
    if api_servers:
        # المزوّد بيرجّع عناوينه وcredentials بتاعته بنفسه
        servers.extend(api_servers)
        return servers
    if not turn_urls:
        return servers
    secret = str(config.get("turn_secret") or "").strip()
    static_user = str(config.get("turn_username") or "").strip()
    static_pass = str(config.get("turn_credential") or "").strip()
    if secret:
        try:
            ttl = int(config.get("turn_ttl") or 3600)
        except (TypeError, ValueError):
            ttl = 3600
        username = "%d:%s" % (int(time.time()) + ttl, uid or "guest")
        digest = hmac.new(secret.encode("utf-8"), username.encode("utf-8"), hashlib.sha1).digest()
        servers.append({"urls": turn_urls, "username": username,
                        "credential": base64.b64encode(digest).decode("ascii")})
    elif static_user and static_pass:
        servers.append({"urls": turn_urls, "username": static_user,
                        "credential": static_pass})
    else:
        LOG.warning("turn_url متظبط من غير credentials (secret أو username/credential) — TURN اتخطى")
    return servers


# ---------------- قياس السرعة ----------------
SPEED_FILE = os.environ.get("RAFIQ_SPEED_FILE") or os.path.join(BASE_DIR, "speedtest.json")
SPEED_UA = "Mozilla/5.0 (X11; Linux x86_64) rafiq-speedtest/1.0"
SPEED_PLAN = ((5 * 1024 * 1024, 2), (10 * 1024 * 1024, 1))   # (الحجم، عدد المرات)
_SPEED_CACHE = {"mtime": None, "data": None}


def _mbps(byte_count, seconds):
    if seconds <= 0:
        return 0.0
    return round((byte_count * 8) / seconds / 1_000_000, 2)


def _speed_download(url, headers=None, timeout=60):
    hdrs = {"User-Agent": SPEED_UA}
    hdrs.update(headers or {})
    request = urllib.request.Request(url, headers=hdrs)
    started = time.perf_counter()
    total = 0
    with urllib.request.urlopen(request, timeout=timeout) as response:
        while True:
            block = response.read(256 * 1024)
            if not block:
                break
            total += len(block)
    return total, time.perf_counter() - started


def _speed_upload(url, size, method="POST", headers=None, timeout=90):
    blob = b"\0" * size
    hdrs = {"User-Agent": SPEED_UA, "Content-Type": "application/octet-stream"}
    hdrs.update(headers or {})
    request = urllib.request.Request(url, data=blob, headers=hdrs, method=method)
    started = time.perf_counter()
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            response.read()
    except urllib.error.HTTPError as error:
        if error.code >= 400:
            raise
    return size, time.perf_counter() - started


def _bench(fn, label):
    samples = []
    for size, runs in SPEED_PLAN:
        for _ in range(runs):
            try:
                count, seconds = fn(size)
            except Exception as error:  # noqa: BLE001
                LOG.warning("قياس %s فشل: %s", label, error)
                continue
            samples.append(_mbps(count, seconds))
    if not samples:
        return None
    return round(sum(samples) / len(samples), 2)


SPEEDTEST_ENV = "RAFIQ_SPEEDTEST"


def speedtest_allowed():
    """القياس مش بيشتغل غير لما حد يطلبه صريح: RAFIQ_SPEEDTEST=1.

    كل تشغيل بيسحب وينزّل ~٤٠ ميجا من cloudflare، والخط محدود. التايمر اليومي
    بيفضل موجود لكنه بيخرج في جزء من الثانية من غير أي طلب شبكة.
    """
    value = str(os.environ.get(SPEEDTEST_ENV, "") or "").strip().lower()
    return value in ("1", "true", "yes", "on")


def run_speedtest():
    """بياخد الأرقام ويحفظها في speedtest.json (اللي /health بيرجّعه)."""
    if not speedtest_allowed():
        print("speedtest skipped (set %s=1 to run)" % SPEEDTEST_ENV, flush=True)
        return 0
    started = int(time.time())
    result = {"at": started, "at_text": time.strftime("%Y-%m-%d %H:%M:%S")}
    result["line_down_mbps"] = _bench(
        lambda size: _speed_download("https://speed.cloudflare.com/__down?bytes=%d" % size), "تنزيل الخط")
    result["line_up_mbps"] = _bench(
        lambda size: _speed_upload("https://speed.cloudflare.com/__up", size), "رفع الخط")

    # ملاحظة: قياس المسار العام من اللابتوب نفسه بيطلع غلط (Tailscale MagicDNS
    # بيحوّل اسم الـts.net للـIP الداخلي، فالطلب بيفضل محلي). الرقم المعتمد هو رقم الخط.
    up = result.get("line_up_mbps") or 0
    # تقدير المكالمات المتزامنة على افتراضين واضحين (٦٠٪ من الرفع للمكالمات):
    # ٨٠ كيلوبت للمكالمة = جودة اقتصادية، ١٥٠ كيلوبت = جودة مريحة
    result["relayed_calls_estimate"] = int((up * 1000 / 80) * 0.6) if up else 0
    result["relayed_calls_comfort"] = int((up * 1000 / 150) * 0.6) if up else 0
    result["ok"] = bool(result.get("line_down_mbps") or result.get("line_up_mbps"))
    try:
        with open(SPEED_FILE, "w", encoding="utf-8") as handle:
            json.dump(result, handle, ensure_ascii=False, indent=2)
    except OSError as error:
        LOG.warning("حفظ نتيجة السرعة فشل: %s", error)
    print("قياس السرعة %s" % result["at_text"], flush=True)
    print("  تنزيل الخط: %.2f ميجابت/ث" % (result.get("line_down_mbps") or 0), flush=True)
    print("  رفع الخط:   %.2f ميجابت/ث" % (result.get("line_up_mbps") or 0), flush=True)
    print("  مكالمات relayed متزامنة: %d على ٨٠ كيلوبت (اقتصادي) — %d على ١٥٠ كيلوبت (مريح)"
          % (result["relayed_calls_estimate"], result["relayed_calls_comfort"]), flush=True)
    return 0 if result["ok"] else 1


def last_speedtest():
    """آخر نتيجة محفوظة (بيتقرا في /health)."""
    try:
        mtime = os.path.getmtime(SPEED_FILE)
    except OSError:
        return None
    if _SPEED_CACHE["mtime"] == mtime and _SPEED_CACHE["data"] is not None:
        return _SPEED_CACHE["data"]
    try:
        with open(SPEED_FILE, "r", encoding="utf-8") as handle:
            data = json.load(handle)
        if not isinstance(data, dict):
            data = None
    except (OSError, ValueError):
        data = None
    _SPEED_CACHE["mtime"] = mtime
    _SPEED_CACHE["data"] = data
    return data


# ---------------- نسخة احتياطية ----------------
def run_backup(keep=BACKUP_KEEP):
    """نسخة يومية من chat.db (SQLite backup API — آمنة مع WAL) مع الاحتفاظ بآخر keep نسخ."""
    os.makedirs(BACKUP_DIR, exist_ok=True)
    stamp = time.strftime("%Y%m%d-%H%M%S") + "-%03d" % (int(time.time() * 1000) % 1000)
    target = os.path.join(BACKUP_DIR, "chat-%s.db" % stamp)
    source = sqlite3.connect(CHAT_DB, timeout=30)
    try:
        destination = sqlite3.connect(target)
        try:
            with destination:
                source.backup(destination)
        finally:
            destination.close()
    finally:
        source.close()
    backups = sorted(glob.glob(os.path.join(BACKUP_DIR, "chat-*.db")))
    removed = 0
    for old in backups[:-keep] if keep > 0 else []:
        try:
            os.remove(old)
            removed += 1
        except OSError as error:
            LOG.warning("مسح نسخة قديمة فشل %s: %s", old, error)
    kept = sorted(glob.glob(os.path.join(BACKUP_DIR, "chat-*.db")))
    print("نسخة احتياطية: %s (%d بايت) — عدد النسخ: %d — اتمسح: %d"
          % (target, os.path.getsize(target), len(kept), removed), flush=True)
    return 0


# ---------------- قاعدة بيانات الشات ----------------
# اتصال واحد مشترك + قفل: الجهاز ٤ جيجا، فمش عاوزين اتصال SQLite لكل thread.
_DB_LOCK = threading.RLock()   # RLock: بعض المسارات بتنادي مساعدين بياخدوا القفل جوّه القفل
_DB_CONN = None

# ---------- مؤشر الكتابة (في الرام بس، بيختفي لوحده) ----------
TYPING_TTL = 5.0          # ثواني: الإشارة تنتهي لوحدها
TYPING_MAX = 20           # أقصى عدد إشارات في الرد
TYPING_STATES = ("typing", "recording")
_TYPING = {}              # (room, uid) -> (state, name, expires_at)
_TYPING_LOCK = threading.Lock()


def typing_set(room, uid, name, state):
    """يسجّل إشارة كتابة/تسجيل، أو يشيلها لو state=stopped."""
    now = time.time()
    with _TYPING_LOCK:
        if state == "stopped":
            _TYPING.pop((room, uid), None)
            return
        _TYPING[(room, uid)] = (state, str(name or "")[:40], now + TYPING_TTL)


def typing_snapshot(room, uid):
    """إشارات الكتابة الحيّة في الدفعة، من غير صاحب الطلب، وبعد تنضيف المنتهي."""
    now = time.time()
    items = []
    with _TYPING_LOCK:
        for key in list(_TYPING.keys()):
            state, name, expires = _TYPING[key]
            if expires <= now:
                _TYPING.pop(key, None)
                continue
            if key[0] != room or key[1] == uid:
                continue
            items.append({"uid": key[1], "name": name, "state": state,
                          "expires_in": round(expires - now, 1)})
    items.sort(key=lambda item: item["expires_in"])
    return items[:TYPING_MAX]


def batch_unread_count(conn, uid, cohort_id):
    """عدد رسايل الدفعة اللي بعد آخر قراية ليّا، من غير رسايلي أنا."""
    row = conn.execute(
        "SELECT COUNT(*) AS n FROM messages WHERE room = ? AND sender <> ?"
        " AND id > COALESCE((SELECT last_id FROM reads WHERE room = ? AND sender = ?), 0)",
        (cohort_id, uid, cohort_id, uid)).fetchone()
    return int(row["n"] or 0) if row is not None else 0


SCHEMA = (
    """
    CREATE TABLE IF NOT EXISTS messages (
        id              INTEGER PRIMARY KEY AUTOINCREMENT,
        room            TEXT    NOT NULL,
        sender          TEXT    NOT NULL,
        sender_name     TEXT    NOT NULL DEFAULT '',
        kind            TEXT    NOT NULL DEFAULT 'text',
        body            TEXT    NOT NULL DEFAULT '',
        file_path       TEXT,
        created_at      INTEGER NOT NULL,
        client_id       TEXT UNIQUE,
        reply_to        INTEGER,
        forwarded_from  INTEGER,
        forwarded_room  TEXT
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
    """
    CREATE TABLE IF NOT EXISTS message_reads (
        message_id INTEGER NOT NULL,
        uid        TEXT    NOT NULL,
        room       TEXT    NOT NULL,
        read_at    INTEGER NOT NULL,
        PRIMARY KEY (message_id, uid)
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_message_reads_room ON message_reads(room, uid)",
    """
    CREATE TABLE IF NOT EXISTS attachments (
        id         INTEGER PRIMARY KEY AUTOINCREMENT,
        message_id INTEGER NOT NULL,
        position   INTEGER NOT NULL DEFAULT 0,
        kind       TEXT    NOT NULL DEFAULT 'file',
        file_path  TEXT    NOT NULL,
        thumb_path TEXT,
        width      INTEGER,
        height     INTEGER,
        size       INTEGER,
        mime       TEXT,
        duration   INTEGER,
        created_at INTEGER NOT NULL
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_attachments_message ON attachments(message_id, position)",
    """
    CREATE TABLE IF NOT EXISTS reactions (
        message_id INTEGER NOT NULL,
        sender     TEXT    NOT NULL,
        emoji      TEXT    NOT NULL,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (message_id, sender)
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_reactions_message ON reactions(message_id)",
    """
    CREATE TABLE IF NOT EXISTS calls (
        id           INTEGER PRIMARY KEY AUTOINCREMENT,
        room         TEXT    NOT NULL,
        caller       TEXT    NOT NULL,
        callee       TEXT    NOT NULL,
        state        TEXT    NOT NULL DEFAULT 'RINGING',
        created_at   INTEGER NOT NULL,
        answered_at  INTEGER,
        ended_at     INTEGER,
        ended_reason TEXT,
        client_id    TEXT UNIQUE
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_calls_state ON calls(state, created_at)",
    """
    CREATE TABLE IF NOT EXISTS call_signals (
        id         INTEGER PRIMARY KEY AUTOINCREMENT,
        call_id    INTEGER NOT NULL,
        sender     TEXT    NOT NULL,
        type       TEXT    NOT NULL,
        payload    TEXT,
        created_at INTEGER NOT NULL
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_call_signals_call ON call_signals(call_id, id)",
    """
    CREATE TABLE IF NOT EXISTS room_calls (
        id           INTEGER PRIMARY KEY AUTOINCREMENT,
        room         TEXT    NOT NULL,
        host         TEXT    NOT NULL,
        state        TEXT    NOT NULL,
        created_at   INTEGER NOT NULL,
        ended_at     INTEGER,
        ended_reason TEXT,
        client_id    TEXT UNIQUE
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_room_calls_room ON room_calls(room, state)",
    """
    CREATE TABLE IF NOT EXISTS room_members (
        call_id   INTEGER NOT NULL,
        uid       TEXT    NOT NULL,
        state     TEXT    NOT NULL,
        joined_at INTEGER,
        left_at   INTEGER,
        PRIMARY KEY (call_id, uid)
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS room_signals (
        id         INTEGER PRIMARY KEY AUTOINCREMENT,
        call_id    INTEGER NOT NULL,
        sender     TEXT    NOT NULL,
        target     TEXT    NOT NULL,
        type       TEXT    NOT NULL,
        payload    TEXT,
        created_at INTEGER NOT NULL
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_room_signals_target ON room_signals(call_id, target, id)",
    """
    CREATE TABLE IF NOT EXISTS cohorts (
        id                TEXT PRIMARY KEY,
        title             TEXT    NOT NULL,
        stage             TEXT,
        grade_year        INTEGER,
        creator_uid       TEXT    NOT NULL,
        visibility        TEXT    NOT NULL DEFAULT 'PRIVATE',
        approval_required INTEGER NOT NULL DEFAULT 1,
        pinned_notice     TEXT,
        image_path        TEXT,
        subject_names     TEXT,
        code              TEXT,
        created_at        INTEGER NOT NULL,
        updated_at        INTEGER NOT NULL,
        rev               INTEGER NOT NULL DEFAULT 1
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_cohorts_creator ON cohorts(creator_uid)",
    """
    CREATE TABLE IF NOT EXISTS cohort_members (
        cohort_id    TEXT    NOT NULL,
        uid          TEXT    NOT NULL,
        role         TEXT    NOT NULL DEFAULT 'STUDENT',
        display_name TEXT,
        grade_year   INTEGER,
        joined_at    INTEGER NOT NULL,
        PRIMARY KEY (cohort_id, uid)
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_cohort_members_uid ON cohort_members(uid)",
    """
    CREATE TABLE IF NOT EXISTS cohort_requests (
        cohort_id    TEXT    NOT NULL,
        uid          TEXT    NOT NULL,
        display_name TEXT,
        status       TEXT    NOT NULL DEFAULT 'PENDING',
        note         TEXT,
        requested_at INTEGER NOT NULL,
        decided_at   INTEGER,
        decided_by   TEXT,
        PRIMARY KEY (cohort_id, uid)
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_cohort_requests_status ON cohort_requests(cohort_id, status)",
    """
    CREATE TABLE IF NOT EXISTS batch_events (
        id         INTEGER PRIMARY KEY AUTOINCREMENT,
        cohort_id  TEXT    NOT NULL,
        kind       TEXT    NOT NULL,
        payload    TEXT,
        actor      TEXT,
        rev        INTEGER NOT NULL DEFAULT 0,
        created_at INTEGER NOT NULL
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_batch_events_cohort ON batch_events(cohort_id, id)",
    """
    CREATE TABLE IF NOT EXISTS op_log (
        op_id      TEXT PRIMARY KEY,
        cohort_id  TEXT,
        uid        TEXT,
        action     TEXT,
        result     TEXT    NOT NULL,
        created_at INTEGER NOT NULL
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS bans (
        uid        TEXT PRIMARY KEY,
        reason     TEXT,
        until      INTEGER,
        created_at INTEGER NOT NULL
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS cohort_bans (
        cohort_id  TEXT    NOT NULL,
        uid        TEXT    NOT NULL,
        reason     TEXT,
        created_by TEXT,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (cohort_id, uid)
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_cohort_bans_uid ON cohort_bans(uid)",
    """
    CREATE TABLE IF NOT EXISTS link_codes (
        code       TEXT PRIMARY KEY,
        uid        TEXT    NOT NULL,
        created_at INTEGER NOT NULL,
        expires_at INTEGER NOT NULL,
        used       INTEGER NOT NULL DEFAULT 0,
        attempts   INTEGER NOT NULL DEFAULT 0
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_link_codes_uid ON link_codes(uid, created_at)",
    """
    CREATE TABLE IF NOT EXISTS telegram_links (
        uid       TEXT PRIMARY KEY,
        chat_id   INTEGER NOT NULL UNIQUE,
        phone     TEXT,
        linked_at INTEGER NOT NULL
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS schedules (
        uid        TEXT PRIMARY KEY,
        payload    TEXT NOT NULL,
        updated_at INTEGER NOT NULL
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS study_subjects (
        uid                 TEXT NOT NULL,
        subject_id          TEXT NOT NULL,
        name                TEXT NOT NULL DEFAULT '',
        target_weekly_hours REAL NOT NULL DEFAULT 0,
        updated_at          INTEGER NOT NULL,
        PRIMARY KEY (uid, subject_id)
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS study_tasks (
        uid        TEXT NOT NULL,
        task_id    TEXT NOT NULL,
        subject_id TEXT,
        title      TEXT NOT NULL DEFAULT '',
        due_at     INTEGER,
        priority   TEXT,
        done       INTEGER NOT NULL DEFAULT 0,
        updated_at INTEGER NOT NULL,
        PRIMARY KEY (uid, task_id)
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS study_exams (
        uid           TEXT NOT NULL,
        exam_id       TEXT NOT NULL,
        subject_id    TEXT,
        title         TEXT NOT NULL DEFAULT '',
        at_ms         INTEGER,
        location      TEXT,
        total_topics  INTEGER NOT NULL DEFAULT 0,
        studied_topics INTEGER NOT NULL DEFAULT 0,
        updated_at    INTEGER NOT NULL,
        PRIMARY KEY (uid, exam_id)
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS study_sessions (
        uid         TEXT NOT NULL,
        session_key TEXT NOT NULL,
        subject_id  TEXT,
        minutes     INTEGER NOT NULL DEFAULT 0,
        started_at  INTEGER NOT NULL,
        source      TEXT NOT NULL DEFAULT 'app',
        created_at  INTEGER NOT NULL,
        PRIMARY KEY (uid, session_key)
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_study_sessions_uid ON study_sessions (uid, started_at)",
    """
    CREATE TABLE IF NOT EXISTS push_tokens (
        token      TEXT    PRIMARY KEY,
        uid        TEXT    NOT NULL,
        platform   TEXT    NOT NULL DEFAULT 'android',
        updated_at INTEGER NOT NULL
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_push_tokens_uid ON push_tokens(uid)",
    """
    CREATE TABLE IF NOT EXISTS notify_state (
        path             TEXT PRIMARY KEY,
        cohort           TEXT NOT NULL DEFAULT '',
        requester        TEXT NOT NULL DEFAULT '',
        name             TEXT NOT NULL DEFAULT '',
        status           TEXT NOT NULL DEFAULT '',
        notified_pending INTEGER NOT NULL DEFAULT 0,
        notified_final   INTEGER NOT NULL DEFAULT 0,
        first_seen       INTEGER NOT NULL DEFAULT 0,
        updated_at       INTEGER NOT NULL DEFAULT 0
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_notify_state_status ON notify_state(status, notified_final)",
    """
    CREATE TABLE IF NOT EXISTS bot_updates (
        id          INTEGER PRIMARY KEY AUTOINCREMENT,
        update_id   INTEGER,
        body        TEXT NOT NULL,
        received_at INTEGER NOT NULL DEFAULT 0,
        consumed_at INTEGER
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_bot_updates_pending ON bot_updates(consumed_at, id)",
    """
    CREATE TABLE IF NOT EXISTS notify_log (
        id         INTEGER PRIMARY KEY AUTOINCREMENT,
        ts         INTEGER NOT NULL,
        sender     TEXT NOT NULL DEFAULT '',
        event      TEXT NOT NULL DEFAULT '',
        recipient  TEXT NOT NULL DEFAULT '',
        tokens     INTEGER NOT NULL DEFAULT 0,
        sent       INTEGER NOT NULL DEFAULT 0,
        failed     INTEGER NOT NULL DEFAULT 0,
        removed    INTEGER NOT NULL DEFAULT 0
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_notify_log_ts ON notify_log(ts)",
    """
    CREATE TABLE IF NOT EXISTS notify_seen (
        path TEXT PRIMARY KEY,
        ts   INTEGER NOT NULL DEFAULT 0
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS notify_meta (
        key   TEXT PRIMARY KEY,
        value TEXT NOT NULL DEFAULT ''
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS reports (
        id         INTEGER PRIMARY KEY AUTOINCREMENT,
        room       TEXT    NOT NULL,
        message_id INTEGER NOT NULL,
        reporter   TEXT    NOT NULL,
        reason     TEXT    NOT NULL DEFAULT '',
        created_at INTEGER NOT NULL
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_reports_created ON reports(created_at)",
    "CREATE INDEX IF NOT EXISTS idx_reports_message ON reports(message_id)",
    """
    CREATE TABLE IF NOT EXISTS progress (
        uid        TEXT    NOT NULL,
        module     TEXT    NOT NULL,
        body       TEXT    NOT NULL DEFAULT '{}',
        updated_at INTEGER NOT NULL DEFAULT 0,
        PRIMARY KEY (uid, module)
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS videos (
        id         INTEGER PRIMARY KEY AUTOINCREMENT,
        module     TEXT    NOT NULL,
        title      TEXT    NOT NULL,
        video_id   TEXT    NOT NULL DEFAULT '',
        url        TEXT    NOT NULL DEFAULT '',
        channel    TEXT    NOT NULL DEFAULT '',
        lesson_id  TEXT    NOT NULL DEFAULT '',
        position   INTEGER NOT NULL DEFAULT 0,
        created_by TEXT    NOT NULL DEFAULT '',
        created_at INTEGER NOT NULL DEFAULT 0,
        updated_at INTEGER NOT NULL DEFAULT 0,
        deleted_at INTEGER
    )
    """,
    """
    CREATE UNIQUE INDEX IF NOT EXISTS videos_module_video
        ON videos (module, video_id) WHERE video_id <> ''
    """,
    """
    CREATE TABLE IF NOT EXISTS posts (
        id          INTEGER PRIMARY KEY AUTOINCREMENT,
        uid         TEXT    NOT NULL,
        author_name TEXT    NOT NULL DEFAULT '',
        text        TEXT    NOT NULL DEFAULT '',
        image_path  TEXT    NOT NULL DEFAULT '',
        status      TEXT    NOT NULL DEFAULT 'PENDING',   -- PENDING | APPROVED | REJECTED
        created_at  INTEGER NOT NULL DEFAULT 0,
        deleted_at  INTEGER
    )
    """,
    """
    CREATE INDEX IF NOT EXISTS posts_feed ON posts (status, id)
    """,
    """
    CREATE TABLE IF NOT EXISTS post_likes (
        post_id    INTEGER NOT NULL,
        uid        TEXT    NOT NULL,
        created_at INTEGER NOT NULL DEFAULT 0,
        PRIMARY KEY (post_id, uid)
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS post_comments (
        id          INTEGER PRIMARY KEY AUTOINCREMENT,
        post_id     INTEGER NOT NULL,
        uid         TEXT    NOT NULL,
        author_name TEXT    NOT NULL DEFAULT '',
        text        TEXT    NOT NULL DEFAULT '',
        created_at  INTEGER NOT NULL DEFAULT 0,
        deleted_at  INTEGER
    )
    """,
    """
    CREATE INDEX IF NOT EXISTS post_comments_post ON post_comments (post_id, id)
    """,
    """
    CREATE TABLE IF NOT EXISTS study_rooms (
        id               INTEGER PRIMARY KEY AUTOINCREMENT,
        code             TEXT    NOT NULL UNIQUE,
        owner_uid        TEXT    NOT NULL,
        title            TEXT    NOT NULL DEFAULT '',
        subject          TEXT    NOT NULL DEFAULT '',
        seats            INTEGER NOT NULL DEFAULT 0,
        status           TEXT    NOT NULL DEFAULT 'OPEN',
        focus_minutes    INTEGER NOT NULL DEFAULT 0,
        focus_started_at INTEGER NOT NULL DEFAULT 0,
        created_at       INTEGER NOT NULL DEFAULT 0,
        closed_at        INTEGER
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS study_room_members (
        id        INTEGER PRIMARY KEY AUTOINCREMENT,
        room_id   INTEGER NOT NULL,
        uid       TEXT    NOT NULL,
        name      TEXT    NOT NULL DEFAULT '',
        character TEXT    NOT NULL DEFAULT '',
        mic       INTEGER NOT NULL DEFAULT 1,
        hand      INTEGER NOT NULL DEFAULT 0,
        joined_at INTEGER NOT NULL DEFAULT 0,
        left_at   INTEGER,
        UNIQUE(room_id, uid)
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS study_room_pages (
        id         INTEGER PRIMARY KEY AUTOINCREMENT,
        room_id    INTEGER NOT NULL,
        uid        TEXT    NOT NULL,
        image_path TEXT    NOT NULL DEFAULT '',
        created_at INTEGER NOT NULL DEFAULT 0,
        deleted_at INTEGER
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS study_room_events (
        id         INTEGER PRIMARY KEY AUTOINCREMENT,
        room_id    INTEGER NOT NULL,
        uid        TEXT    NOT NULL,
        kind       TEXT    NOT NULL,
        payload    TEXT    NOT NULL DEFAULT '',
        created_at INTEGER NOT NULL DEFAULT 0
    )
    """,
    """
    CREATE INDEX IF NOT EXISTS study_room_events_room ON study_room_events (room_id, id)
    """,
    """
    CREATE TABLE IF NOT EXISTS room_quiz_answers (
        id     INTEGER PRIMARY KEY AUTOINCREMENT,
        code   TEXT    NOT NULL,
        idx    INTEGER NOT NULL,
        uid    TEXT    NOT NULL,
        choice INTEGER NOT NULL,
        at     INTEGER NOT NULL DEFAULT 0,
        UNIQUE(code, idx, uid)
    )
    """,
    """
    CREATE INDEX IF NOT EXISTS room_quiz_answers_room ON room_quiz_answers (code, idx)
    """,
)

# أعمدة اتضافت بعد أول نسخة — بتتضاف لوحدها لو القاعدة قديمة
MIGRATIONS = (
    ("cohorts", "upload_permission", "TEXT"),
    ("attachments", "name", "TEXT"),
    ("messages", "updated_at", "INTEGER"),
    ("messages", "deleted_at", "INTEGER"),
    ("messages", "reply_to", "INTEGER"),
    ("messages", "forwarded_from", "INTEGER"),
    ("messages", "forwarded_room", "TEXT"),
    ("study_rooms", "subject", "TEXT NOT NULL DEFAULT ''"),
    ("study_rooms", "seats", "INTEGER NOT NULL DEFAULT 0"),
    ("study_rooms", "quiz_json", "TEXT NOT NULL DEFAULT ''"),
)


def ensure_columns(conn):
    for table, name, decl in MIGRATIONS:
        existing = {row["name"] for row in conn.execute("PRAGMA table_info(%s)" % table)}
        if name not in existing:
            conn.execute("ALTER TABLE %s ADD COLUMN %s %s" % (table, name, decl))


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
    ensure_columns(conn)
    # مرة واحدة: رسايل المكالمات القديمة كانت JSON خام — بنخليها نص مقروء
    try:
        conn.execute("UPDATE messages SET body = ? WHERE kind = 'call' AND body LIKE '{%'",
                     ("\U0001F4DE مكالمة صوتية",))
    except sqlite3.Error:
        pass
    _DB_CONN = conn
    return conn


def db():
    if _DB_CONN is None:
        init_chat_db()
    return _DB_CONN


KIND_LABEL = {"voice": "رسالة صوتية", "image": "صورة", "file": "ملف"}


def file_url(path):
    """رابط الملف. لو الطالب داخل بـFirebase/جلسة، بيرجع رابط موقّع بينتهي (مفيش توكن في الـURL)."""
    if not path:
        return None
    base = "/f/" + urllib.parse.quote(path, safe="/")
    signer = getattr(_SIGN_CTX, "signer", None)
    if not signer:
        return base
    expires = int(time.time()) + int(signer.get("ttl") or signed_ttl())
    uid = signer.get("uid") or ""
    signature = file_sig(path, uid, expires)
    return "%s?sig=%s&exp=%d&u=%s" % (base, signature, expires, urllib.parse.quote(uid, safe=""))


def float_or_zero(value):
    try:
        return float(value)
    except (TypeError, ValueError):
        return 0.0


def ms_or_none(value):
    """طابع زمني بالميلي ثانية (لحد ٢١٠٠). int_or_none مخصص للثواني وبيقف عند 10^9."""
    if value in (None, ""):
        return None
    try:
        number = int(value)
    except (TypeError, ValueError):
        return None
    if number < 0 or number > 4_102_444_800_000:
        return None
    return number


def int_or_none(value):
    if value in (None, ""):
        return None
    try:
        number = int(value)
    except (TypeError, ValueError):
        return None
    if number < 0 or number > 10 ** 9:
        return None
    return number


def chat_id_or_none(value):
    """معرّف شات تليجرام — أرقامه بتعدّي المليار (10 خانات)، فمش بنستخدم حد int_or_none بتاع المكالمات."""
    if value in (None, ""):
        return None
    try:
        number = int(value)
    except (TypeError, ValueError):
        return None
    if number <= 0 or number > 10 ** 15:
        return None
    return number


def preview_of(row):
    body = " ".join((row["body"] or "").split())[:PREVIEW_LEN]
    if not body:
        body = KIND_LABEL.get(row["kind"], "")
    return {
        "id": row["id"],
        "sender": row["sender"],
        "sender_name": row["sender_name"] or "",
        "kind": row["kind"],
        "body": body,
        "has_file": bool(row["file_path"]),
    }


def attachment_dict(row):
    return {
        "id": row["id"],
        "position": row["position"],
        "kind": row["kind"],
        "file_path": row["file_path"],
        "file_url": file_url(row["file_path"]),
        "thumb_path": row["thumb_path"],
        "thumb_url": file_url(row["thumb_path"]),
        "width": row["width"],
        "height": row["height"],
        "size": row["size"],
        "mime": row["mime"],
        "duration": row["duration"],
    }


def base_message(row):
    path = row["file_path"] or None
    return {
        "id": row["id"],
        "room": row["room"],
        "sender": row["sender"],
        "sender_name": row["sender_name"] or "",
        "kind": row["kind"],
        "body": row["body"] or "",
        "file_path": path,
        "file_url": file_url(path),
        "created_at": row["created_at"],
        "client_id": row["client_id"],
        "reply_to": row["reply_to"],
        "forwarded_from": row["forwarded_from"],
        "forwarded_room": row["forwarded_room"],
        "attachments": [],
        "reactions": [],
        "reply_preview": None,
        "forwarded_preview": None,
        # مسح ناعم: التطبيق بيخفي الرسالة دي، والسيرفر مبيشيلهاش من القاعدة
        "deleted": bool(row["deleted_at"]),
    }


def reactions_for(conn, message_ids, viewer=None):
    """رياكشنات مجموعة رسايل مجمّعة: {message_id: [{emoji,count,senders,mine}]}."""
    result = {message_id: [] for message_id in message_ids}
    if not message_ids:
        return result
    marks = ",".join("?" * len(message_ids))
    grouped = {}
    for row in conn.execute(
        "SELECT message_id, sender, emoji FROM reactions WHERE message_id IN (%s)"
        " ORDER BY created_at, rowid" % marks,
        tuple(message_ids),
    ):
        grouped.setdefault(row["message_id"], {}).setdefault(row["emoji"], []).append(row["sender"])
    for message_id, emojis in grouped.items():
        for emoji, senders in emojis.items():
            result[message_id].append({
                "emoji": emoji,
                "count": len(senders),
                "senders": senders,
                "mine": bool(viewer and viewer in senders),
            })
    return result


def enrich(conn, rows, viewer=None):
    """صفوف الرسايل → dicts كاملة: مرفقات + رياكشنات + معاينة الرد والتحويل."""
    if not rows:
        return []
    messages = [base_message(row) for row in rows]
    by_id = {row["id"]: message for row, message in zip(rows, messages)}
    ids = [row["id"] for row in rows]
    marks = ",".join("?" * len(ids))

    ref_ids = set()
    for row in rows:
        if row["reply_to"]:
            ref_ids.add(row["reply_to"])
        if row["forwarded_from"]:
            ref_ids.add(row["forwarded_from"])
    previews = {}
    if ref_ids:
        ref_marks = ",".join("?" * len(ref_ids))
        for row in conn.execute(
            "SELECT id, sender, sender_name, kind, body, file_path FROM messages"
            " WHERE id IN (%s)" % ref_marks,
            tuple(ref_ids),
        ):
            previews[row["id"]] = preview_of(row)

    for row in conn.execute(
        "SELECT * FROM attachments WHERE message_id IN (%s) ORDER BY message_id, position, id" % marks,
        tuple(ids),
    ):
        by_id[row["message_id"]]["attachments"].append(attachment_dict(row))

    grouped = reactions_for(conn, ids, viewer)
    for message_id, reactions in grouped.items():
        by_id[message_id]["reactions"] = reactions

    for row in rows:
        message = by_id[row["id"]]
        if row["reply_to"]:
            message["reply_preview"] = previews.get(row["reply_to"])
        if row["forwarded_from"]:
            message["forwarded_preview"] = previews.get(row["forwarded_from"])
    return messages


def bump_message_updated(conn, room, message_id):
    """updated_at متزايد دايمًا في نفس الدفعة — عشان كورسور الـpoll مايفوّتش تغيير."""
    now = int(time.time() * 1000)
    top = conn.execute(
        "SELECT MAX(COALESCE(updated_at, created_at)) AS m FROM messages WHERE room = ?", (room,)
    ).fetchone()["m"] or 0
    stamp = max(now, int(top) + 1)
    conn.execute("UPDATE messages SET updated_at = ? WHERE id = ?", (stamp, message_id))
    return stamp


def next_message_stamp(conn, room):
    """ختم زمني متزايد للرسالة الجديدة (created_at من الساعة، updated_at متزايد)."""
    now = int(time.time() * 1000)
    top = conn.execute(
        "SELECT MAX(COALESCE(updated_at, created_at)) AS m FROM messages WHERE room = ?", (room,)
    ).fetchone()["m"] or 0
    return now, max(now, int(top) + 1)


def cohort_messages_json(conn, rows, cohort_id, viewer, role):
    """صفوف الرسايل بشكل التطبيق متوقعه (نفس أسماء حقول CloudCohortMessage)."""
    if not rows:
        return []
    ids = [row["id"] for row in rows]
    marks = ",".join("?" * len(ids))
    attachments = {}
    for att in conn.execute(
        "SELECT * FROM attachments WHERE message_id IN (%s) ORDER BY message_id, position, id" % marks,
        tuple(ids),
    ):
        attachments.setdefault(att["message_id"], []).append(att)
    counts = {}
    for react in conn.execute(
        "SELECT message_id, emoji, COUNT(*) AS n FROM reactions"
        " WHERE message_id IN (%s) GROUP BY message_id, emoji" % marks, tuple(ids)
    ):
        counts.setdefault(react["message_id"], {})[react["emoji"]] = react["n"]
    mine = {}
    if viewer:
        for react in conn.execute(
            "SELECT message_id, emoji FROM reactions WHERE sender = ? AND message_id IN (%s)" % marks,
            (viewer,) + tuple(ids),
        ):
            mine[react["message_id"]] = react["emoji"]
    previews = {}
    refs = {row["reply_to"] for row in rows if row["reply_to"]}
    if refs:
        ref_marks = ",".join("?" * len(refs))
        for ref in conn.execute(
            "SELECT id, sender, sender_name, kind, body, file_path FROM messages"
            " WHERE id IN (%s)" % ref_marks, tuple(refs)
        ):
            previews[ref["id"]] = preview_of(ref)
    can_moderate = role in ("CREATOR", "SUPERVISOR")
    items = []
    for row in rows:
        deleted = bool(row["deleted_at"])
        atts = attachments.get(row["id"]) or []
        primary = atts[0] if (atts and not deleted) else None
        name = row["sender_name"] or ""
        reply = previews.get(row["reply_to"]) if row["reply_to"] else None
        fallback_name = primary["file_path"].rsplit("/", 1)[-1] if primary else None
        items.append({
            "id": str(row["id"]),
            "cohortId": cohort_id,
            "senderUid": row["sender"],
            "senderName": name,
            "senderInitial": name[:1] or "ط",
            "text": "" if deleted else (row["body"] or ""),
            "replyToId": str(row["reply_to"]) if row["reply_to"] else None,
            "replyToPreview": None if (deleted or reply is None) else (reply["body"] or ""),
            "attachmentType": "NONE" if not primary else CHAT_TYPE_BY_KIND.get(primary["kind"], "FILE"),
            "attachmentName": (primary["name"] or fallback_name) if primary else None,
            "attachmentPath": primary["file_path"] if primary else None,
            "attachmentUrl": file_url(primary["file_path"]) if primary else None,
            "attachmentThumbUrl": file_url(primary["thumb_path"]) if (primary and primary["thumb_path"]) else None,
            "attachmentSize": int(primary["size"] or 0) if primary else 0,
            "attachmentMime": primary["mime"] if primary else None,
            "audioDurationSec": int(primary["duration"] or 0) if primary else 0,
            "reactions": counts.get(row["id"], {}),
            "myReaction": mine.get(row["id"], ""),
            "createdAt": int(row["created_at"]),
            "updatedAt": int(row["updated_at"] or row["created_at"]),
            "deleted": deleted,
            "mine": bool(viewer) and row["sender"] == viewer,
            "canDelete": (bool(viewer) and row["sender"] == viewer) or can_moderate,
        })
    return items


def build_attachment(index, item, fallback_kind):
    """(dict, خطأ) — بيتحقق من مرفق واحد ويتأكد إن الملف مرفوع فعلًا."""
    if not isinstance(item, dict):
        return None, "كل مرفق لازم يكون object"
    kind = item.get("kind") or fallback_kind or "file"
    if kind not in ATTACHMENT_KINDS:
        return None, "نوع المرفق لازم voice أو file أو image"
    raw_path = item.get("file_path")
    relative = safe_rel_path(raw_path if isinstance(raw_path, str) else "")
    if relative is None:
        return None, "file_path مرفوض"
    if not os.path.isfile(os.path.join(DATA_DIR, relative)):
        return None, "مرفق مش موجود — ارفعه الأول على /f/"
    thumb_rel = None
    raw_thumb = item.get("thumb_path")
    if raw_thumb not in (None, ""):
        thumb_rel = safe_rel_path(raw_thumb if isinstance(raw_thumb, str) else "")
        if thumb_rel is None or not os.path.isfile(os.path.join(DATA_DIR, thumb_rel)):
            return None, "thumb_path مش موجود — ارفعه الأول على /f/"
    mime = item.get("mime")
    return {
        "position": index,
        "kind": kind,
        "file_path": relative,
        "thumb_path": thumb_rel,
        "width": int_or_none(item.get("width")),
        "height": int_or_none(item.get("height")),
        "size": int_or_none(item.get("size")),
        "mime": (mime[:120] if isinstance(mime, str) else ""),
        "duration": int_or_none(item.get("duration")),
    }, None


# ---------------- rate limit في الذاكرة ----------------
_RATE_LOCK = threading.Lock()
_RATE = {}


def rate_check(key, limit=RATE_COUNT, window=RATE_WINDOW):
    """بيرجّع (مسموح؟, ثواني الانتظار) — كل مفتاح ليه عدّاده."""
    now = time.time()
    with _RATE_LOCK:
        bucket = _RATE.get(key)
        if bucket is None:
            bucket = collections.deque()
            _RATE[key] = bucket
        while bucket and now - bucket[0] > window:
            bucket.popleft()
        if len(bucket) >= limit:
            wait = int(window - (now - bucket[0])) + 1
            return False, wait
        bucket.append(now)
        if len(_RATE) > 2000:  # ننضف المفاتيح اللي بطّلت
            for stale in [k for k, v in _RATE.items() if not v]:
                _RATE.pop(stale, None)
        return True, 0


# ---------------- media library (adhan etc): admin upload + public read ----------------
MEDIA_DIR = os.environ.get("RAFIQ_MEDIA") or os.path.join(BASE_DIR, "media")
MEDIA_MAX_BYTES = 50 * 1024 * 1024
MEDIA_CACHE = "public, max-age=86400"
MEDIA_TYPES = {".mp3": "audio/mpeg", ".m4a": "audio/mp4", ".wav": "audio/wav",
               ".ogg": "audio/ogg", ".opus": "audio/opus", ".json": "application/json; charset=utf-8",
               ".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".png": "image/png",
               ".txt": "text/plain; charset=utf-8"}
MEDIA_SAFE_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._/-]{0,180}$")
# Public ids never start with "_" or ".": a stray _tmp/_probe file that gets uploaded
# can never be served through the public routes below.
MEDIA_ID_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$")
APP_DIR = os.environ.get("RAFIQ_APP") or os.path.join(BASE_DIR, "app")
APP_FILE_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]{0,80}$")
_MEDIA_ETAG = {}


def media_relative(raw):
    """Safe relative path inside MEDIA_DIR, or None. Rejects .., absolute paths and odd chars."""
    text = str(raw or "").strip().replace("\\", "/")
    if not text or text.startswith("/") or "\x00" in text:
        return None
    if not MEDIA_SAFE_RE.match(text):
        return None
    parts = [part for part in text.split("/") if part]
    if not parts or any(part in (".", "..") for part in parts):
        return None
    relative = "/".join(parts)
    root = os.path.realpath(MEDIA_DIR)
    absolute = os.path.realpath(os.path.join(root, relative))
    if absolute != root and not absolute.startswith(root + os.sep):
        return None
    return relative


def media_public_servable(relative):
    """True when /media/... can actually serve this path (same rules as handle_media_get)."""
    if relative == "adhan/catalog.json":
        return True
    if relative.startswith("adhan/"):
        tail = relative[len("adhan/"):]
        if tail.endswith(".mp3") and MEDIA_ID_RE.match(tail[:-len(".mp3")]):
            return True
        if tail.endswith("/orig") and MEDIA_ID_RE.match(tail[:-len("/orig")]):
            return True
    return False


def media_content_type(path):
    return MEDIA_TYPES.get(os.path.splitext(path)[1].lower(), "application/octet-stream")


def media_etag(path):
    """sha256 of the file, cached by (path, mtime, size) so Range requests do not re-hash."""
    try:
        info = os.stat(path)
    except OSError:
        return ""
    key = (path, info.st_mtime_ns, info.st_size)
    cached = _MEDIA_ETAG.get(path)
    if cached and cached[0] == key:
        return cached[1]
    digest = hashlib.sha256()
    try:
        with open(path, "rb") as handle:
            for chunk in iter(lambda: handle.read(256 * 1024), b""):
                digest.update(chunk)
    except OSError:
        return ""
    value = digest.hexdigest()
    if len(_MEDIA_ETAG) > 512:
        _MEDIA_ETAG.clear()
    _MEDIA_ETAG[path] = (key, value)
    return value


# ---------------- read-only system probes for /admin/sysinfo ----------------
# Every command below is a fixed string chosen here in the code. Nothing from a request
# ever reaches a shell, there are no arguments, and each call has a short timeout.
PROBE_TIMEOUT = 6


def probe_run(args, timeout=PROBE_TIMEOUT):
    """Run a fixed argv (no shell) and return {ok, code, text}. Never raises."""
    try:
        done = subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              timeout=timeout)
    except subprocess.TimeoutExpired:
        return {"ok": False, "code": None, "text": "timeout"}
    except (OSError, ValueError) as error:
        return {"ok": False, "code": None, "text": str(error)[:200]}
    text = done.stdout.decode("utf-8", "replace").strip()
    return {"ok": done.returncode == 0, "code": done.returncode, "text": text[:2000]}


def probe_units():
    """systemctl state for the units that matter. Read-only."""
    out = {}
    for unit in ("mutaalim-storage", "mutaalim-bot", "llama", "tailscaled"):
        out[unit] = {
            "enabled": probe_run(["systemctl", "is-enabled", unit])["text"][:80],
            "active": probe_run(["systemctl", "is-active", unit])["text"][:80],
        }
    return out


def probe_sudo():
    """Can the service user restart storage without a password? Uses sudo -n -l (no password)."""
    listing = probe_run(["sudo", "-n", "-l"], timeout=5)
    text = listing["text"]
    return {"listing_ok": listing["ok"],
            "can_restart_storage": "mutaalim-storage" in text,
            "text": text[:800]}


def probe_tailscale():
    status = probe_run(["tailscale", "status"], timeout=6)
    funnel = probe_run(["tailscale", "funnel", "status"], timeout=6)
    lines = [line for line in status["text"].splitlines() if line.strip()]
    return {"ok": status["ok"], "peers": max(0, len(lines) - 1),
            "first": lines[0][:200] if lines else "",
            "funnel": funnel["text"][:400]}


def probe_cron():
    listing = probe_run(["crontab", "-l"], timeout=5)
    lines = [line for line in listing["text"].splitlines()
             if line.strip() and not line.strip().startswith("#")]
    return {"ok": listing["ok"], "count": len(lines), "lines": [line[:200] for line in lines[:40]]}


def probe_timers():
    listing = probe_run(["systemctl", "list-timers", "--all", "--no-pager"], timeout=6)
    keep = [line.strip() for line in listing["text"].splitlines()
            if "rafiq" in line or "mutaalim" in line or "speedtest" in line]
    return {"ok": listing["ok"], "lines": [line[:200] for line in keep[:20]]}


def probe_disk():
    try:
        usage = shutil.disk_usage("/")
        return {"ok": True, "total_bytes": usage.total, "free_bytes": usage.free,
                "used_bytes": usage.used}
    except OSError as error:
        return {"ok": False, "error": str(error)[:200]}


def probe_model():
    result = {"ok": False}
    try:
        with urllib.request.urlopen("http://127.0.0.1:9931/health", timeout=4) as response:
            result["ok"] = response.status == 200
            result["text"] = response.read(200).decode("utf-8", "replace")
    except Exception as error:  # noqa: BLE001
        result["error"] = str(error)[:160]
    return result


def probe_media():
    root = MEDIA_DIR
    if not os.path.isdir(root):
        return {"ok": False, "exists": False, "dir": root, "error": "media folder missing"}
    count = 0
    total = 0
    for folder, _dirs, files in os.walk(root, followlinks=False):
        for name in files:
            absolute = os.path.join(folder, name)
            if os.path.islink(absolute):
                continue
            try:
                total += os.path.getsize(absolute)
            except OSError:
                continue
            count += 1
    return {"ok": count > 0, "exists": True, "dir": root, "files": count, "bytes": total}


# ---------------- TTS: صوت عربي طبيعي من اللابتوب ----------------
# صوت التطبيق بيتولّد هنا بدل ما يعتمد على محرك النطق الضعيف اللي في الجهاز.
# السلسلة بالترتيب (كلها مجانية، ومن غير أي مفتاح مدفوع):
#   1) Gemini TTS  — نفس صوت Instinct (Achird) باللهجة المصرية. المفتاح بيتقرا من
#      ~/rafiq-server/voice/config.json وقت التشغيل (مش في الكود ولا في اللوج).
#   2) edge-tts    — أصوات مايكروسوفت العصبية المصرية (سلمى/شاكر)، من غير مفتاح.
#   3) الخدمة المحلية (sherpa-onnx من setup-tts.sh) — أوفلاين لما النت يقطع.
# اللي بيتولّد بيتخزّن على القرص، فالتكرار بيرجع من الكاش في أجزاء من الثانية.
TTS_DIR = os.environ.get("RAFIQ_TTS_DIR") or os.path.join(BASE_DIR, "tts")
TTS_CACHE_DIR = os.path.join(TTS_DIR, "cache")
TTS_TMP_DIR = os.path.join(TTS_DIR, "tmp")
TTS_PY_FILE = os.path.join(TTS_DIR, "python")     # سطر واحد: مسار المفسّر اللي setup-edge-tts اتأكد إنه بيستورد edge_tts
TTS_PYLIBS = os.path.join(TTS_DIR, "pylibs")      # تنصيب بديل (pip --target) لما الـvenv مش متاح
TTS_STATS_FILE = os.path.join(TTS_DIR, "stats.json")   # عدادات التوليد/الكاش (بتفضل بعد restart)
TTS_VOICE_CONFIG = os.path.join(BASE_DIR, "voice", "config.json")   # فيه gemini_key (صوت المساعد)
TTS_MAX_CHARS = 1000                      # أقصى طول للنص في الطلب الواحد
TTS_TIMEOUT = int(os.environ.get("RAFIQ_TTS_TIMEOUT", "45"))          # ثانية لأقصى انتظار لتوليد edge
TTS_GEMINI_TIMEOUT = int(os.environ.get("RAFIQ_TTS_GEMINI_TIMEOUT", "90"))
TTS_GEMINI_MODEL = os.environ.get("RAFIQ_TTS_GEMINI_MODEL", "gemini-2.5-flash-preview-tts")
TTS_GEMINI_URL = ("https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent"
                  % TTS_GEMINI_MODEL)
# تعليمات الأسلوب: بتخلّي القراءة مصرية وودّية زي كلام Instinct، والنموذج مبيقراهاش بصوت عالي.
TTS_GEMINI_STYLE = ("اقرأ النص اللي بعد النقطتين بصوت مصري طبيعي، ودود ومباشر، "
                    "كأنك بتتكلم مع طالب بتحبه وبتشرح له:\n")
TTS_CACHE_MAX_BYTES = int(os.environ.get("RAFIQ_TTS_CACHE_MB", "256")) * 1024 * 1024
TTS_RATE_COUNT = 60                       # توليد في الدقيقة للحساب الواحد (اللي من الكاش مش بيتحسب)
TTS_LOCAL_URL = os.environ.get("RAFIQ_TTS_LOCAL_URL", "http://127.0.0.1:9932/tts")
TTS_DEFAULT_VOICE = "achird"
# المحركات الاحتياطية معطّلة افتراضيًا: صوت السيرفر = Gemini/Achird بس،
# ولو مش متاح التطبيق يرجع لصوت الجهاز (503 + {"fallback":"device"}).
# لو حبيت تجرب محرك تاني في المسار: RAFIQ_TTS_FALLBACKS=edge,local
TTS_FALLBACKS = [item.strip().lower() for item in
                 (os.environ.get("RAFIQ_TTS_FALLBACKS") or "").split(",") if item.strip()]
# كل صوت: المحرك الأساسي بتاعه، والاسم اللي بيتنده بيه في المحرك ده، والصوت البديل لو فشل.
TTS_VOICES = {
    "achird": {"engine": "gemini", "id": "Achird", "fallback": "shakir",
               "label": "أشيرد — صوت Instinct (مصري)", "gender": "male"},
    "salma": {"engine": "edge", "id": "ar-EG-SalmaNeural", "fallback": None,
              "label": "سلمى — مصرية (صوت بنت)", "gender": "female"},
    "shakir": {"engine": "edge", "id": "ar-EG-ShakirNeural", "fallback": None,
               "label": "شاكر — مصري (صوت ولد)", "gender": "male"},
}
_TTS_BY_ID = {item["id"].lower(): alias for alias, item in TTS_VOICES.items()}
_TTS_STATE = {"edge": None, "edge_checked": 0.0, "hits": 0, "generated": 0, "misses": 0,
              "bytes": 0, "hit_total": 0, "gen_total": 0, "by_engine": {}, "dirty": 0,
              "loaded": False}
_TTS_STATS_LOCK = threading.Lock()
_TTS_GEMINI_DOWN = {"until": 0.0, "code": 0}
_TTS_LOCKS = {}
_TTS_LOCKS_GUARD = threading.Lock()
_TTS_PY_CACHE = {}          # مسار المفسّر → (بيستورد edge_tts؟, وقت الفحص)
_TTS_KEY_CACHE = {"mtime": None, "key": ""}
_TTS_RATE_RE = re.compile(r"^[+-]?\d{1,2}%?$")
_TTS_PCM_RATE_RE = re.compile(r"rate=(\d+)")


def tts_env():
    """بيئة التشغيل: + PYTHONPATH لو فيه تنصيب بديل في tts/pylibs."""
    env = dict(os.environ, PYTHONIOENCODING="utf-8")
    if os.path.isdir(TTS_PYLIBS):
        current = env.get("PYTHONPATH", "")
        env["PYTHONPATH"] = TTS_PYLIBS + (os.pathsep + current if current else "")
    return env


def tts_imports(python):
    """المفسّر ده بيعرف يستورد edge_tts؟ (النتيجة بتتحفظ، مش فحص لكل طلب)."""
    try:
        result = subprocess.run([python, "-c", "import edge_tts"],
                                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                                stderr=subprocess.DEVNULL, timeout=20, env=tts_env())
        return result.returncode == 0
    except Exception:  # noqa: BLE001
        return False


def tts_python(refresh=False):
    """المفسّر اللي فعلاً بيعرف يستورد edge_tts.

    الترتيب: RAFIQ_TTS_PYTHON → الملف اللي setup-edge-tts كتبه → venv السيرفر → مفسّر الخدمة.
    وجود الملف مش معناه إنه شغال: venv اتعمل من غير pip بيرجع "No module named pip"،
    ولو سلمناه للتوليد هيخبّي تنصيب تاني شغال — عشان كده بنفحص الاستيراد مش وجود الملف.
    """
    candidates = []
    override = (os.environ.get("RAFIQ_TTS_PYTHON") or "").strip()
    if override:
        candidates.append(override)
    try:
        with open(TTS_PY_FILE, "r", encoding="utf-8") as handle:
            recorded = handle.read().strip()
    except OSError:
        recorded = ""
    if recorded:
        candidates.append(recorded)
    candidates.append(os.path.join(TTS_DIR, "venv", "bin", "python3"))
    candidates.append(sys.executable)
    now = time.time()
    for candidate in candidates:
        if not (os.path.isfile(candidate) and os.access(candidate, os.X_OK)):
            continue
        cached = _TTS_PY_CACHE.get(candidate)
        if cached and not refresh:
            ttl = 300 if cached[0] else 30
            if now - cached[1] < ttl:
                if cached[0]:
                    return candidate
                continue
        ok = tts_imports(candidate)
        _TTS_PY_CACHE[candidate] = (ok, now)
        if ok:
            return candidate
    return sys.executable


def tts_status(refresh=True, probe=True):
    """حالة محركات الصوت من مكان واحد.

    /health و/tts/voices كانوا بيحسبوا نفس الحاجة بطريقتين، فـ/health كان بيقول
    edge_ready=true (متسطّب) و/tts/voices كان بيقول engines.edge=false (متقفل في
    الإعدادات). هنا بنرجّع الحالتين صريحين: edge_installed (متسطّب؟) وedge_enabled
    (مسموح في الإعدادات؟)، وengines.edge هو الناتج الفعلي — والاتنين بيقروا من هنا.
    """
    if probe:
        edge_installed = bool(tts_edge_ready(refresh=refresh))
    else:
        # من غير أي فحص جديد: /health بيتنادى كل دقيقة، ما يصحّش يشغّل subprocess
        cached = _TTS_STATE["edge"]
        edge_installed = bool(cached) if cached is not None else False
    edge_enabled = bool(tts_engine_enabled("edge"))
    local_enabled = bool(tts_engine_enabled("local"))
    gemini_ready = bool(tts_gemini_key())
    edge_usable = edge_installed and edge_enabled
    if gemini_ready:
        engine = "gemini"
    elif edge_usable:
        engine = "edge-tts"
    else:
        # آخر احتمال دايمًا "local": التطبيق بيعتبر أي قيمة تانية محرك سيرفر،
        # ولو مفيش محرك شغال هو بيرجع للجهاز بنفسه (fallback=device).
        engine = "local"
    return {"engine": engine,
            "gemini_ready": gemini_ready,
            "gemini_model": TTS_GEMINI_MODEL,
            "edge_installed": edge_installed,
            "edge_enabled": edge_enabled,
            "engines": {"gemini": gemini_ready, "edge": edge_usable,
                        "local": local_enabled}}


def tts_health_payload():
    """نفس حقول /tts/voices في /health — من غير فحص جديد (بيستخدم الكاش)."""
    status = tts_status(refresh=False, probe=False)
    return {"engine": status["engine"],
            "gemini_key": status["gemini_ready"],
            "gemini_model": status["gemini_model"],
            "edge_ready": status["edge_installed"],
            "edge_enabled": status["edge_enabled"],
            "engines": status["engines"],
            "voices": [alias for alias, _item in tts_public_voices()],
            "cache": tts_cache_stats()}


def tts_edge_ready(refresh=False):
    """edge-tts متسطّب؟ الفحص بيتم مرة ويفضل محفوظ (عشان تنصيب جديد يبان من غير restart)."""
    now = time.time()
    cached = _TTS_STATE["edge"]
    if cached is not None and not refresh:
        # السلبية بتتفحص تاني بسرعة (لو حد لسه مسطّب edge-tts)، والموجبة كل ٥ دقايق
        ttl = 300 if cached else 30
        if now - _TTS_STATE["edge_checked"] < ttl:
            return cached
    ok = False
    try:
        result = subprocess.run([tts_python(refresh=refresh), "-c", "import edge_tts"],
                                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                                stderr=subprocess.DEVNULL, timeout=20, env=tts_env())
        ok = result.returncode == 0
    except Exception:  # noqa: BLE001
        ok = False
    _TTS_STATE["edge"] = ok
    _TTS_STATE["edge_checked"] = now
    return ok


def tts_gemini_key():
    """مفتاح Gemini من ~/rafiq-server/voice/config.json (أو من env للتجربة).

    المفتاح بيتقرا وقت التشغيل عشان تغييره ما يحتاجش restart، وعمره ما بيتطبع ولا بيتكتب في اللوج.
    """
    override = (os.environ.get("RAFIQ_TTS_GEMINI_KEY") or "").strip()
    if override:
        return override
    try:
        stat = os.stat(TTS_VOICE_CONFIG)
    except OSError:
        return ""
    if _TTS_KEY_CACHE["mtime"] == stat.st_mtime:
        return _TTS_KEY_CACHE["key"]
    key = ""
    try:
        with open(TTS_VOICE_CONFIG, "r", encoding="utf-8") as handle:
            data = json.load(handle)
        if isinstance(data, dict):
            key = str(data.get("gemini_key") or "").strip()
    except (OSError, ValueError):
        key = ""
    _TTS_KEY_CACHE.update({"mtime": stat.st_mtime, "key": key})
    return key


def tts_resolve_voice(raw):
    """alias أو الاسم الكامل (ar-EG-SalmaNeural / Achird) → (alias, spec) أو (None, None)."""
    name = (raw or "").strip()
    if not name:
        name = TTS_DEFAULT_VOICE
    low = name.lower()
    if low in TTS_VOICES:
        return low, TTS_VOICES[low]
    if low in _TTS_BY_ID:
        alias = _TTS_BY_ID[low]
        return alias, TTS_VOICES[alias]
    return None, None


def tts_resolve_rate(raw):
    """سرعة القراءة: من -50% لـ+50% (بعلامة % أو من غيرها) → ("+0%", None) أو (None, خطأ)."""
    text = (raw or "").strip()
    if not text:
        return "+0%", None
    if not _TTS_RATE_RE.match(text):
        return None, "rate لازم يكون زي -20% أو +10 (من -50% لـ+50%)"
    number = int(text.rstrip("%"))
    if number < -50 or number > 50:
        return None, "rate لازم يكون بين -50% و+50%"
    return ("+%d%%" % number if number >= 0 else "%d%%" % number), None


def tts_engine_enabled(engine):
    """المحرك شغال في المسار؟ Gemini دايمًا، والباقي بالفلاج بس (معطّل افتراضيًا)."""
    if engine == "gemini":
        return True
    return engine in TTS_FALLBACKS


def tts_public_voices():
    """الأصوات اللي تتعلن للتطبيق — اللي محركها شغال بس."""
    return [(alias, item) for alias, item in TTS_VOICES.items()
            if tts_engine_enabled(item["engine"])]


def tts_attempts(spec):
    """ترتيب المحاولات لصوت معيّن: المحرك الأساسي، وبعده الاحتياط المسموح بيه بس."""
    chain = [(spec["engine"], spec["id"])]
    fallback = spec.get("fallback")
    if fallback and fallback in TTS_VOICES:
        item = TTS_VOICES[fallback]
        if tts_engine_enabled(item["engine"]):
            chain.append((item["engine"], item["id"]))
    if tts_engine_enabled("local"):
        chain.append(("local", ""))
    return chain


def tts_cache_key(alias, rate, text, slot="primary"):
    """بصمة الطلب. slot="fallback" بيخلي صوت الاحتياط ما يلوّثش مكان الأساسي."""
    payload = "v2|%s|%s|%s" % (alias, rate, text)
    if slot != "primary":
        payload += "|" + slot
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def tts_cache_paths(key, ext):
    folder = os.path.join(TTS_CACHE_DIR, key[:2])
    return folder, os.path.join(folder, "%s.%s" % (key, ext))


def tts_cache_lookup(key):
    """(path, content_type, engine) لأي نسخة موجودة في الكاش، أو (None, None, None)."""
    for ext, content_type in (("mp3", "audio/mpeg"), ("wav", "audio/wav")):
        _folder, path = tts_cache_paths(key, ext)
        try:
            if os.path.getsize(path) > 1024:
                engine = ""
                try:
                    with open(os.path.join(os.path.dirname(path), key + ".json"),
                              "r", encoding="utf-8") as handle:
                        engine = str(json.load(handle).get("engine") or "")
                except (OSError, ValueError):
                    engine = ""
                return path, content_type, engine or ("edge" if ext == "mp3" else "local")
        except OSError:
            continue
    return None, None, None


def tts_valid_audio(path, ext):
    """الملف صوت صالح فعلاً؟ (مش ملف فاضي ولا صفحة خطأ اتخزنت بالغلط)."""
    try:
        size = os.path.getsize(path)
        if size < 1024:
            return False
        with open(path, "rb") as handle:
            head = handle.read(4)
    except OSError:
        return False
    if ext == "mp3":
        return head[:3] == b"ID3" or (head[0] == 0xFF and (head[1] & 0xE0) == 0xE0)
    if ext == "wav":
        return head[:4] == b"RIFF"
    return True


def tts_short_error(detail, limit=200):
    """رسالة خطأ قصيرة من رد جوجل — من غير أي مفتاح ولا جسم طويل في اللوج."""
    text = (detail or "").strip()
    try:
        parsed = json.loads(text)
        message = parsed.get("error", {}).get("message")
        if message:
            text = str(message)
    except (ValueError, AttributeError):
        pass
    return " ".join(text.split())[:limit]


def tts_generate_gemini(voice_name, text, target):
    """Gemini TTS → PCM 24k mono → WAV. بيرجّع (ok, خطأ, كود HTTP)."""
    key = tts_gemini_key()
    if not key:
        return False, "مفتاح Gemini مش موجود في %s" % TTS_VOICE_CONFIG, 0
    body = json.dumps({
        "contents": [{"parts": [{"text": TTS_GEMINI_STYLE + text}]}],
        "generationConfig": {
            "responseModalities": ["AUDIO"],
            "speechConfig": {"voiceConfig": {"prebuiltVoiceConfig": {"voiceName": voice_name}}},
        },
    }, ensure_ascii=False).encode("utf-8")
    request = urllib.request.Request(
        TTS_GEMINI_URL, data=body, method="POST",
        headers={"Content-Type": "application/json", "x-goog-api-key": key})
    try:
        with urllib.request.urlopen(request, timeout=TTS_GEMINI_TIMEOUT) as response:
            payload = response.read()
    except urllib.error.HTTPError as error:
        try:
            detail = error.read().decode("utf-8", "replace")
        except Exception:  # noqa: BLE001
            detail = ""
        return False, "Gemini رجع %s: %s" % (error.code, tts_short_error(detail) or "من غير تفاصيل"), error.code
    except Exception as error:  # noqa: BLE001
        return False, "Gemini مش متاح: %s" % error, 0
    try:
        data = json.loads(payload.decode("utf-8"))
    except ValueError:
        return False, "رد Gemini مش JSON", 0
    if isinstance(data, dict) and data.get("error"):
        return False, "Gemini: %s" % tts_short_error(json.dumps(data["error"], ensure_ascii=False)), 0
    candidates = (data or {}).get("candidates") or []
    if not candidates:
        return False, "Gemini رجع من غير صوت (يمكن المحتوى اترفض)", 0
    parts = ((candidates[0].get("content") or {}).get("parts")) or []
    audio = None
    mime = ""
    for part in parts:
        inline = part.get("inlineData") or part.get("inline_data")
        if inline and inline.get("data"):
            audio = inline["data"]
            mime = str(inline.get("mimeType") or inline.get("mime_type") or "")
            break
        if part.get("text"):
            return False, "Gemini رجّع نص بدل صوت: %s" % tts_short_error(part["text"], 120), 0
    if not audio:
        return False, "Gemini رجع من غير بيانات صوت", 0
    try:
        pcm = base64.b64decode(audio)
    except Exception:  # noqa: BLE001
        return False, "صوت Gemini مش base64 صالح", 0
    if len(pcm) < 2048:
        return False, "صوت Gemini قصير أوي (%d بايت)" % len(pcm), 0
    temp = target + ".part"
    # الموديلات الأحدث بترجّع WAV جاهز (audio/wav) مش PCM خام — بنمرّره زي ما هو
    if "wav" in mime.lower():
        try:
            with open(temp, "wb") as handle:
                handle.write(pcm)
            os.replace(temp, target)
        except OSError as error:
            return False, "مش قادر أكتب WAV: %s" % error, 0
        return True, "", 200
    rate = 24000
    match = _TTS_PCM_RATE_RE.search(mime)
    if match:
        try:
            rate = int(match.group(1))
        except ValueError:
            rate = 24000
    try:
        with wave.open(temp, "wb") as handle:
            handle.setnchannels(1)
            handle.setsampwidth(2)
            handle.setframerate(rate)
            handle.writeframes(pcm)
        os.replace(temp, target)
    except (OSError, wave.Error) as error:
        return False, "مش قادر أكتب WAV: %s" % error, 0
    return True, "", 200


def tts_generate_edge(voice_id, rate, text, target):
    """توليد MP3 بـedge-tts (subprocess عشان السيرفر يفضل stdlib). بيرجّع (ok, خطأ, محرك).

    النص بيتبعت كـargv (--text) مش في ملف: مفيش أي نص مستخدم بيتكتب على القرص.
    """
    os.makedirs(TTS_TMP_DIR, exist_ok=True)
    stem = os.path.join(TTS_TMP_DIR, "tts-%d-%s" % (int(time.time() * 1000), secrets.token_hex(4)))
    media_path = stem + ".mp3"
    try:
        # --rate=-10% بصيغة "قيمة في نفس الوسيط": argparse بيعتبر -10% لوحده اختيار مش قيمة
        command = [tts_python(), "-m", "edge_tts", "--voice", voice_id, "--rate=" + rate,
                   "--text", text, "--write-media", media_path, "--no-progress"]
        try:
            result = subprocess.run(command, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                                    stderr=subprocess.PIPE, timeout=TTS_TIMEOUT, env=tts_env())
        except subprocess.TimeoutExpired:
            return False, "التوليد خد أكتر من %d ثانية" % TTS_TIMEOUT, "edge"
        except OSError as error:
            return False, "مش قادر أشغّل edge-tts: %s" % error, "edge"
        detail = " | ".join(
            (result.stderr or b"").decode("utf-8", "replace").strip().splitlines()[-3:])[:300]
        if result.returncode != 0:
            return False, "edge-tts رجع %d: %s" % (result.returncode, detail or "من غير رسالة"), "edge"
        if not tts_valid_audio(media_path, "mp3"):
            return False, "الملف اللي طلع مش صوت صالح: %s" % (detail or "فاضي"), "edge"
        os.replace(media_path, target)
        return True, "", "edge"
    except OSError as error:
        return False, "مشكلة في ملفات الكاش: %s" % error, "edge"
    finally:
        try:
            os.remove(media_path)
        except OSError:
            pass


def tts_generate_local(text, target):
    """الخدمة المحلية (sherpa-onnx من setup-tts.sh) — بديل offline لما كل حاجة تفشل."""
    url = TTS_LOCAL_URL + "?" + urllib.parse.urlencode({"text": text})
    try:
        with urllib.request.urlopen(url, timeout=min(TTS_TIMEOUT, 30)) as response:
            payload = response.read()
    except Exception as error:  # noqa: BLE001
        return False, "الخدمة المحلية مش شغالة: %s" % error
    if len(payload) < 1024 or payload[:4] != b"RIFF":
        return False, "الخدمة المحلية رجّعت ملف مش صالح (%d بايت)" % len(payload)
    temp = target + ".part"
    try:
        with open(temp, "wb") as handle:
            handle.write(payload)
        os.replace(temp, target)
    except OSError as error:
        return False, "مش قادر أكتب الملف المحلي: %s" % error
    return True, ""


def tts_write_meta(key, voice_id, rate, text, engine):
    """ملف صغير جانب الصوت: إيه اللي اتولّد وإمتى — للتنضيف والفحص."""
    folder, _unused = tts_cache_paths(key, "mp3")
    # من غير أي نص: المفتاح (sha256) + عدد الحروف كفاية للرجوع والتشخيص
    meta = {"key": key, "voice": voice_id, "rate": rate, "chars": len(text),
            "engine": engine, "created_at": int(time.time())}
    try:
        os.makedirs(folder, exist_ok=True)
        with open(os.path.join(folder, key + ".json"), "w", encoding="utf-8") as handle:
            json.dump(meta, handle, ensure_ascii=False)
    except OSError:
        pass


def tts_prune_cache():
    """بيخلّي مجلد الكاش تحت الحد — بيشيل الأقدم استخدامًا. بيرجّع عدد الملفات اللي اتشالت."""
    try:
        entries = []
        total = 0
        for folder in glob.glob(os.path.join(TTS_CACHE_DIR, "*")):
            if not os.path.isdir(folder):
                continue
            for name in os.listdir(folder):
                if not name.endswith((".mp3", ".wav")):
                    continue
                path = os.path.join(folder, name)
                try:
                    stat = os.stat(path)
                except OSError:
                    continue
                total += stat.st_size
                entries.append((stat.st_mtime, stat.st_size, path))
        if total <= TTS_CACHE_MAX_BYTES:
            return 0
        target = int(TTS_CACHE_MAX_BYTES * 0.8)
        entries.sort()
        removed = 0
        for _mtime, size, path in entries:
            if total <= target:
                break
            try:
                os.remove(path)
                os.remove(path.rsplit(".", 1)[0] + ".json")
            except OSError:
                pass
            total -= size
            removed += 1
        return removed
    except OSError:
        return 0


def tts_key_lock(key):
    """قفل لكل مفتاح: طلبين لنفس النص في نفس اللحظة ما يولدوش مرتين."""
    with _TTS_LOCKS_GUARD:
        lock = _TTS_LOCKS.get(key)
        if lock is None:
            if len(_TTS_LOCKS) > 512:
                for stale in [item for item, value in _TTS_LOCKS.items() if not value.locked()]:
                    _TTS_LOCKS.pop(stale, None)
            lock = threading.Lock()
            _TTS_LOCKS[key] = lock
        return lock


def tts_stats_load():
    """بيقرا عدادات التوليد/الكاش المحفوظة على القرص (مرة واحدة في عمر العملية).

    العدادات في الرام بتتصفّر مع كل restart (زي كل deploy)، والملفات على القرص لأ —
    فمن غير الحفظ ده كان /health بيقول generated=1 وفيه ملفين متولّدين فعلاً.
    """
    with _TTS_STATS_LOCK:
        if _TTS_STATE["loaded"]:
            return
        _TTS_STATE["loaded"] = True
    data = {}
    try:
        with open(TTS_STATS_FILE, "r", encoding="utf-8") as handle:
            data = json.load(handle) or {}
    except (OSError, ValueError):
        data = {}
    if not isinstance(data, dict):
        data = {}
    with _TTS_STATS_LOCK:
        _TTS_STATE["gen_total"] = int(data.get("generated") or 0)
        _TTS_STATE["hit_total"] = int(data.get("hits") or 0)
        engines = data.get("by_engine")
        if isinstance(engines, dict):
            _TTS_STATE["by_engine"] = {str(name): int(count or 0) for name, count in engines.items()}


def tts_stats_save():
    """بيكتب العدادات (totals + لكل محرك) — كتابة ذرّية لملف صغير."""
    with _TTS_STATS_LOCK:
        data = {"generated": _TTS_STATE["gen_total"], "hits": _TTS_STATE["hit_total"],
                "by_engine": dict(_TTS_STATE["by_engine"]), "updated_at": int(time.time())}
    try:
        os.makedirs(TTS_DIR, exist_ok=True)
        temp = TTS_STATS_FILE + ".part"
        with open(temp, "w", encoding="utf-8") as handle:
            json.dump(data, handle, ensure_ascii=False)
        os.replace(temp, TTS_STATS_FILE)
    except OSError:
        pass


def tts_stats_bump(kind, engine=None):
    """kind = "hit" أو "generated".

    "generated" بيتزوّد في كل توليد ناجح (gemini/edge/local) وبس — مش في الكاش هيت
    ومش في الطلبات الفاشلة. "hit" بيتزوّد لما الصوت ييجي من الكاش.
    """
    tts_stats_load()
    save = False
    with _TTS_STATS_LOCK:
        if kind == "hit":
            _TTS_STATE["hits"] += 1
            _TTS_STATE["hit_total"] += 1
            _TTS_STATE["dirty"] += 1
            save = True   # ملف صغير (~120 بايت) — بنكتب مع كل هيت عشان العدّاد ما يغلطش
        else:
            _TTS_STATE["generated"] += 1
            _TTS_STATE["misses"] += 1
            _TTS_STATE["gen_total"] += 1
            if engine:
                _TTS_STATE["by_engine"][engine] = _TTS_STATE["by_engine"].get(engine, 0) + 1
            _TTS_STATE["dirty"] = 0
            save = True
    if save:
        tts_stats_save()


def tts_cache_stats():
    """حجم الكاش وعدد ملفاته — لأرقام /health و/tts/voices (قراية خفيفة)."""
    files = 0
    total = 0
    try:
        for folder in glob.glob(os.path.join(TTS_CACHE_DIR, "*")):
            if not os.path.isdir(folder):
                continue
            for name in os.listdir(folder):
                if name.endswith((".mp3", ".wav")):
                    try:
                        total += os.path.getsize(os.path.join(folder, name))
                        files += 1
                    except OSError:
                        continue
    except OSError:
        pass
    tts_stats_load()
    return {"files": files, "mb": round(total / (1024.0 * 1024.0), 1),
            "max_mb": int(TTS_CACHE_MAX_BYTES / (1024 * 1024)),
            # الإجمالي المحفوظ (ما بيتصفّرش مع restart) + اللي من بداية التشغيل ده
            "hits": _TTS_STATE["hit_total"], "generated": _TTS_STATE["gen_total"],
            "hits_since_start": _TTS_STATE["hits"],
            "generated_since_start": _TTS_STATE["generated"],
            "by_engine": dict(_TTS_STATE["by_engine"])}


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "RafiqStorage/1.1"

    # ---------- أدوات ----------
    def log_message(self, fmt, *args):  # اللوج بتاعنا بدل stderr
        LOG.info("%s - %s", self.address_string(), fmt % args)

    def log_request(self, code="-", size="-"):
        """سطر الوصول: المسار من غير الـquery — قيم البارامترات ما تتكتبش في اللوج.

        الـquery بيروح للسيرفر فيه نص المستخدم (بحث باسم طالب، سؤال، نص صوت)،
        واللوج بيتحفظ على القرص. بنسجّل أسماء البارامترات بس عشان التشخيص.
        """
        parts = urllib.parse.urlsplit(getattr(self, "path", ""))
        names = ""
        if parts.query:
            try:
                keys = sorted(urllib.parse.parse_qs(parts.query, keep_blank_values=True).keys())
            except ValueError:
                keys = []
            if keys:
                names = " [params: %s]" % ",".join(keys)
        elapsed = int((time.time() - getattr(self, "_t0", time.time())) * 1000)
        if self.uid:
            who = self.uid[:8]
        elif self.shared_token:
            who = "shared"
        else:
            who = "-"
        command = getattr(self, "command", "")
        self.log_message('"%s %s%s" %s %s %dms uid=%s', command, parts.path,
                         names, str(code), str(size), elapsed, who)
        if elapsed > 1500:
            LOG.warning("slow %s %s %dms uid=%s code=%s size=%s",
                        command, parts.path, elapsed, who, code, size)
        LAST_REQUEST_AT[0] = time.time()
        if command in ("POST", "PUT", "DELETE", "PATCH"):
            LAST_WRITE_AT[0] = time.time()

    def _split(self):
        self._body_read = False   # لسه ما اتقراش body — _reject بيقراه عشان العميل يستلم الرد
        self._t0 = time.time()    # بداية الطلب — لقياس الزمن في log_request
        parsed = urllib.parse.urlsplit(self.path)
        return parsed.path, urllib.parse.parse_qs(parsed.query, keep_blank_values=True)

    def _reset_auth(self):
        self.uid = None
        self.id_token = None
        self.claims = None
        self.shared_token = False
        self.session = None
        self.auth_kind = None
        _SIGN_CTX.signer = None

    def _auth(self, query):
        """بيرفض بنفسه لو فشل. بيعيّن uid / id_token / session / auth_kind."""
        header = self.headers.get("Authorization", "")
        self._reset_auth()
        if header.lower().startswith("bearer "):
            raw = header[7:].strip()
            if raw.startswith("s1."):
                info, error = verify_session(raw)
                if error:
                    self._reject(401, "جلسة مرفوضة: " + error)
                    return False
                # جلسة أدمن لازم تكون مربوطة ببصمة الباسورد الحالية: تغيير
                # الباسورد بيبطّل كل التوكنات القديمة فورًا (مش محتاجين تدوير السر).
                if info["uid"] in self._admin_uids():
                    if not info.get("epoch") or info["epoch"] != admin_token_epoch():
                        LOG.info("admin session مرفوضة: epoch قديم uid=%s", info["uid"][:8])
                        self._reject(401, "جلسة الأدمن انتهت — سجّل دخول تاني")
                        return False
                self.uid = info["uid"]
                self.session = info
                self.auth_kind = "session"
                _SIGN_CTX.signer = {"uid": self.uid, "ttl": signed_ttl()}
                return True
            info, error = verify_firebase_token(raw)
            if error:
                self._reject(401, "توكن Firebase مرفوض: " + error)
                return False
            self.uid = info["uid"]
            self.claims = info["claims"]
            self.id_token = raw
            self.auth_kind = "firebase"
            _SIGN_CTX.signer = {"uid": self.uid, "ttl": signed_ttl()}
            return True
        if (current_config().get("auth_mode") or "shared").lower() == "firebase":
            self._reject(401, "لازم Firebase ID token أو جلسة (Authorization: Bearer)")
            return False
        supplied = self.headers.get("X-Token") or (query.get("token", [""])[0] if query else "")
        if not supplied or not hmac.compare_digest(supplied, TOKEN):
            self._reject(401, "توكن غلط أو ناقص")
            return False
        self.shared_token = True
        self.auth_kind = "shared"
        return True

    def _caller(self):
        return {
            "kind": self.auth_kind or ("shared" if self.shared_token else "firebase"),
            "uid": self.uid,
            "cohorts": (self.session or {}).get("cohorts") or [],
            "id_token": self.id_token,
        }

    def _is_real_user(self):
        """مستخدم حقيقي (مش التوكن المشترك ولا السيرفر)."""
        if (self.auth_kind or "") == "shared" or self.shared_token:
            return False
        return bool(self.uid)

    def _allow_file(self, relative):
        """عزل الملفات: كل طالب في دفعته بس."""
        allowed, reason = file_access(self._caller(), relative)
        if allowed:
            return True
        LOG.info("رفض ملف %s لـ%s: %s", relative, self.uid, reason)
        self._reject(403, reason, extra={"path": relative})
        return False

    def _allow_room(self, room):
        """بيتأكد إن المستخدم المسجل عضو في الدفعة (لو المصادقة مفعّلة)."""
        if self.uid is None:
            return True
        known, role = local_batch_access(self.uid, room)
        if known:
            if batch_can_view(role):
                return True
            self._reject(403, "مش عضو في الدفعة دي")
            return False
        if is_batch_member(self.id_token, self.uid, room) or is_batch_member_admin(self.uid, room):
            return True
        self._reject(403, "مش عضو في الدفعة دي")
        return False

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Content-Length", "0")
        for name, value in CORS_HEADERS.items():
            self.send_header(name, value)
        self.end_headers()

    def _admin_gate(self, path):
        """بوابة مسارات الأدمن. بترفض بنفسها وبترجّع False لو مش مسموح.

        - admin_token مش متظبط → 404 (المسارات كأنها مش موجودة).
        - التوكن غلط أو ناقص → 403 من غير تفاصيل.
        - كل نداء بيتسجل في اللوج بسطر واحد: المسار + IP + النتيجة، من غير التوكن.
        """
        token = str(current_config().get("admin_token") or "").strip()
        if not token:
            LOG.info("admin %s from %s -> 404 (admin_token مش متظبط)", path, self.address_string())
            self._reject(404, "Not found")
            return False
        supplied = str(self.headers.get("X-Admin-Token", "") or "").strip()
        if not supplied or not hmac.compare_digest(supplied, token):
            self._reject(403, "forbidden")
            return False
        return True

    def _reject(self, status, message, extra=None, headers=None):
        if status in (401, 403):
            # سطر لكل فشل توثيق: المسار (من غير query) + IP — من غير أي توكن
            LOG.warning("auth فشل %s %s -> %s",
                        urllib.parse.urlsplit(self.path).path, self.address_string(), status)
        # لو فيه body صغير لسه ما اتقراش، نقراه ونتجاهله: العميل يستلم الرد بدل ما ياخد EPIPE
        # (الأجسام الكبيرة بنقفل عليها عشان ما نبلعش ٥٠٠ ميجا عشان نرفض)
        try:
            pending = int(self.headers.get("Content-Length", "") or 0)
        except (TypeError, ValueError):
            pending = 0
        if 0 < pending <= DRAIN_LIMIT and not getattr(self, "_body_read", False):
            try:
                self.connection.settimeout(10)
                self.rfile.read(pending)
                self._body_read = True
            except Exception:  # noqa: BLE001
                pass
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
        self._body_read = True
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

    # ---------- الصوت (TTS) ----------
    def handle_tts_voices(self, query):
        """الأصوات المتاحة + المحركات + أقصى طول نص — للتطبيق عشان يعمل اختيار صوت."""
        # refresh=True: الفحص من جديد كل مرة — عشان تنصيب edge-tts يبان فورًا من غير restart
        # كل حقول المحركات بتيجي من tts_status عشان /health و/tts/voices ما يتناقضوش
        status = tts_status(refresh=True)
        human_json(self, {
            "ok": True,
            "default": TTS_DEFAULT_VOICE,
            "max_chars": TTS_MAX_CHARS,
            "engine": status["engine"],
            "engines": status["engines"],
            "gemini": {"ready": status["gemini_ready"], "model": status["gemini_model"]},
            "edge_ready": status["edge_installed"],
            "edge_enabled": status["edge_enabled"],
            "cache": tts_cache_stats(),
            "fallback": "device",
            "fallbacks": TTS_FALLBACKS,
            "voices": [
                {"alias": alias, "id": item["id"], "engine": item["engine"],
                 "label": item["label"], "gender": item["gender"], "lang": "ar-EG"}
                for alias, item in tts_public_voices()
            ],
        })

    def _send_tts(self, path, content_type, spec, rate, key, cache_state, started, engine):
        """بيبعت ملف الصوت نفسه (streaming على قطع) مع هيدرات توضّح إيه اللي حصل."""
        try:
            size = os.path.getsize(path)
            handle = open(path, "rb")
        except OSError as error:
            self._reject(500, "ملف الصوت مش موجود: %s" % error)
            return
        try:
            self.send_response(200)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(size))
            self.send_header("Cache-Control", "public, max-age=604800")
            self.send_header("X-TTS-Voice", spec["id"])
            self.send_header("X-TTS-Alias", next((alias for alias, item in TTS_VOICES.items()
                                                 if item is spec), ""))
            self.send_header("X-TTS-Rate", rate)
            self.send_header("X-TTS-Key", key)
            self.send_header("X-TTS-Cache", cache_state)
            self.send_header("X-TTS-Engine", engine)
            if engine != spec["engine"]:
                # الصوت اللي رجع مش المحرك الأساسي: نقول ده صريح للتطبيق
                self.send_header("X-TTS-Fallback", engine)
                self.send_header("X-TTS-Primary-Engine", spec["engine"])
            self.send_header("X-TTS-Ms", str(int((time.time() - started) * 1000)))
            for name, value in CORS_HEADERS.items():
                self.send_header(name, value)
            self.end_headers()
            with handle:
                shutil.copyfileobj(handle, self.wfile, CHUNK)  # مش بنقرا الملف كله في الرام
        except (BrokenPipeError, ConnectionResetError):
            LOG.info("نزول الصوت اتقطع: %s", key[:12])

    def handle_tts(self, query):
        """GET /tts?text=&voice=&rate= → ملف صوت.

        الترتيب: Gemini TTS (صوت Achird) → edge-tts → الخدمة المحلية. أي محرك يفشل
        (429/حصة/نت) بننزل للي بعده وبنرجّع صوت برضه، والهيدر X-TTS-Fallback بيقول كده.
        """
        text = " ".join((query.get("text", [""])[0] or "").split())
        if not text:
            self._reject(400, "text مطلوب (النص اللي يتقري)")
            return
        if len(text) > TTS_MAX_CHARS:
            self._reject(400, "text أطول من %d حرف (الطلب %d حرف)" % (TTS_MAX_CHARS, len(text)))
            return
        alias, spec = tts_resolve_voice(query.get("voice", [""])[0])
        if not spec or not tts_engine_enabled(spec["engine"]):
            self._reject(400, "voice مش معروف — المتاح: "
                         + ", ".join(alias for alias, _item in tts_public_voices()))
            return
        rate, rate_error = tts_resolve_rate(query.get("rate", [""])[0])
        if rate is None:
            self._reject(400, rate_error)
            return
        primary_key = tts_cache_key(alias, rate, text)
        fallback_key = tts_cache_key(alias, rate, text, "fallback")
        started = time.time()
        # كاش الأساسي؟ يرجّع على طول — مفيش rate limit على الكاش لأنه مش بيكلّف توليد
        path, content_type, engine = tts_cache_lookup(primary_key)
        if path:
            tts_stats_bump("hit")
            self._send_tts(path, content_type, spec, rate, primary_key, "hit", started, engine)
            return
        allowed, wait = rate_check("tts:" + (self.uid or "shared"), TTS_RATE_COUNT)
        if not allowed:
            LOG.warning("rate limit /tts %s -> 429", self.address_string())
            self._reject(429, "طلبات صوت كتير — استنى %d ثانية" % wait, extra={"retry_after": wait})
            return
        with tts_key_lock(primary_key):
            # ممكن طلب تاني كان بيولّد نفس النص وخلص واحنا مستنيين على القفل
            path, content_type, engine = tts_cache_lookup(primary_key)
            if path:
                tts_stats_bump("hit")
                self._send_tts(path, content_type, spec, rate, primary_key, "hit", started, engine)
                return
            errors = []
            for index, (engine_name, voice_id) in enumerate(tts_attempts(spec)):
                slot_key = primary_key if index == 0 else fallback_key
                if engine_name == "gemini":
                    if not tts_gemini_key():
                        errors.append("Gemini: مفتاح مش موجود في %s" % TTS_VOICE_CONFIG)
                        continue
                    if _TTS_GEMINI_DOWN["until"] > time.time():
                        errors.append("Gemini: محاولة تانية بعد %d ثانية (كود %s)"
                                      % (int(_TTS_GEMINI_DOWN["until"] - time.time()) + 1,
                                         _TTS_GEMINI_DOWN["code"] or "؟"))
                        continue
                if engine_name == "edge" and not tts_edge_ready():
                    errors.append("edge-tts: مش متسطّب — شغّل storage/setup-edge-tts.sh")
                    continue
                if index > 0:
                    # نسخة احتياطية متخزّنة قبل كده لنفس النص؟ بنستخدمها بدل توليد جديد
                    path, content_type, engine = tts_cache_lookup(slot_key)
                    if path:
                        tts_stats_bump("hit")
                        self._send_tts(path, content_type, spec, rate, slot_key, "hit",
                                       started, engine)
                        return
                ext = "wav" if engine_name in ("gemini", "local") else "mp3"
                folder, target = tts_cache_paths(slot_key, ext)
                try:
                    os.makedirs(folder, exist_ok=True)
                except OSError as error:
                    errors.append("مش قادر أعمل مجلد الكاش: %s" % error)
                    continue
                ok = False
                if engine_name == "gemini":
                    ok, error, code = tts_generate_gemini(voice_id, text, target)
                    if ok:
                        _TTS_GEMINI_DOWN.update({"until": 0.0, "code": 0})
                    else:
                        # 403 (مفتاح/صلاحية) → قاطع ٥ دقايق، و429 (حد المعدل أو الحصة) → ٩٠ ثانية،
                        # وأي فشل تاني دقيقة. الطلب نفسه ما بيفشلش: بننزل للمحرك اللي بعده.
                        cool = 300 if code == 403 else (90 if code == 429 else 60)
                        _TTS_GEMINI_DOWN.update({"until": time.time() + cool, "code": code})
                        errors.append(error)
                        LOG.warning("tts: Gemini فشل (كود %s): %s", code or "؟", error)
                elif engine_name == "edge":
                    ok, error, _unused = tts_generate_edge(voice_id, rate, text, target)
                    if not ok:
                        errors.append(error)
                        LOG.warning("tts: edge-tts فشل (%s): %s", voice_id, error)
                else:
                    ok, error = tts_generate_local(text, target)
                    if not ok:
                        errors.append(error)
                if not ok:
                    continue
                tts_stats_bump("generated", engine_name)
                tts_write_meta(slot_key, voice_id or "local", rate, text, engine_name)
                content_type = "audio/mpeg" if ext == "mp3" else "audio/wav"
                # تنضيف الكاش بعد كل ٣٢ ميجا توليد جديد (مش بنلف على المجلد في كل طلب)
                try:
                    _TTS_STATE["bytes"] = _TTS_STATE.get("bytes", 0) + os.path.getsize(target)
                except OSError:
                    pass
                if _TTS_STATE["bytes"] >= 32 * 1024 * 1024:
                    removed = tts_prune_cache()
                    _TTS_STATE["bytes"] = 0
                    if removed:
                        LOG.info("tts cache: شال %d ملف قديم", removed)
                if engine_name != spec["engine"]:
                    LOG.info("tts: %s اتولّد من البديل %s (الأساسي %s فشل)",
                             alias, engine_name, spec["engine"])
                self._send_tts(target, content_type, spec, rate, slot_key, "miss",
                               started, engine_name)
                return
            # مفيش صوت من السيرفر: التطبيق يستخدم صوت الجهاز (مش خطأ في الطلب نفسه)
            retry = 0
            if _TTS_GEMINI_DOWN["until"] > time.time():
                retry = int(_TTS_GEMINI_DOWN["until"] - time.time()) + 1
            self._reject(503, "صوت السيرفر مش متاح دلوقتي — استخدم صوت الجهاز",
                         extra={"fallback": "device", "retry_after": retry,
                                "detail": " | ".join(errors)[:400],
                                "engines": [item[0] for item in tts_attempts(spec)]})

    # ---------- GET ----------
    def do_GET(self):
        path, query = self._split()
        self._reset_auth()          # uid موجود دايمًا — مسارات الأدمن مش بتعدي على _auth
        if path == "/posts":
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            self.handle_posts_get(query)
            return
        if path.startswith("/posts/") and path.endswith("/comments"):
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            post_id = int_or_none(path[len("/posts/"):-len("/comments")].strip("/"))
            if not post_id:
                self._reject(400, "معرّف بوست غير صالح")
                return
            self.handle_post_comments_get(query, post_id)
            return
        if path.startswith("/rooms/"):
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            code = path[len("/rooms/"):].strip("/").split("/")[0]
            self.handle_room_get(query, code)
            return
        if path == "/videos":
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            self.handle_videos_get(query)
            return
        if path in ("/admin/db-stats", "/admin/build", "/admin/cohorts", "/admin/setup-status",
                    "/admin/llm-log", "/admin/server-log", "/admin/sysinfo", "/admin/watchdog",
                    "/admin/storage-inventory", "/admin/alerts", "/admin/bot-queue",
                    "/admin/media/list"):
            if not self._admin_gate(path):
                return
            if path == "/admin/llm-log":
                self.handle_admin_llm_log(query)
                return
            if path == "/admin/server-log":
                self.handle_admin_server_log(query)
                return
            if path == "/admin/sysinfo":
                self.handle_admin_sysinfo()
                return
            if path == "/admin/watchdog":
                self.handle_admin_watchdog()
                return
            if path == "/admin/alerts":
                self.handle_admin_alerts(query)
                return
            if path == "/admin/bot-queue":
                self.handle_admin_bot_queue()
                return
            if path == "/admin/media/list":
                self.handle_admin_media_list(query)
                return
            if path == "/admin/storage-inventory":
                self.handle_admin_storage_inventory()
                return
            if path == "/admin/setup-status":
                human_json(self, {"ok": True, "setup": setup_state()})
            elif path == "/admin/cohorts":
                human_json(self, {"ok": True, "cohorts": admin_cohorts_list()})
            elif path == "/admin/db-stats":
                human_json(self, {"ok": True, "stats": local_batch_stats(),
                                  "membership_fallback": dict(_MEMBER_FALLBACK_STATS)})
            else:
                human_json(self, {"ok": True, "build": BUILD_TAG,
                                  "uptime": round(time.time() - STARTED_AT, 1)})
            LOG.info("admin %s from %s -> 200", path, self.address_string())
            return
        if path == "/health":
            human_json(self, self.health_payload())
            return
        # media library: public read, no token (the app downloads from here)
        if path.startswith("/media/"):
            self.handle_media_get(path, query, head_only=False)
            return
        if path.startswith("/app/"):
            self.handle_app_get(path, head_only=False)
            return
        if path == "/admin/auto-update":
            if not self._admin_gate(path):
                return
            human_json(self, {"ok": True, "auto_update": auto_update_status()})
            return
        # مسارات البوت الداخلية بتتقري بالسر الداخلي بس (مش بتوكن التطبيق)
        if path in ("/link/lookup", "/schedule", "/study") and self._internal_ok():
            self.uid = None
            self.id_token = None
            self.claims = None
            if path == "/link/lookup":
                self.handle_link_lookup(query)
            elif path == "/schedule":
                self.handle_schedule_get(query)
            else:
                self.handle_study_get(query)
            return
        if path.startswith("/f/") and query.get("sig") and query.get("exp"):
            # رابط موقّع: التوقيع نفسه هو الإذن، مفيش هيدر ولا توكن في الـURL
            self._reset_auth()
            self.handle_download(path[3:], query)
            return
        if path == "/admin/accounts":
            # توكن الأدمن بس — زي باقي /admin/* (قبل بوابة توثيق المستخدم)
            if not self._admin_gate(path):
                return
            self.handle_admin_accounts(query)
            return
        if not self._auth(query):
            self._reject(401, "توكن غلط أو ناقص")
            return
        if path == "/tts":
            self.handle_tts(query)
            return
        if path == "/tts/voices":
            self.handle_tts_voices(query)
            return
        if path == "/whoami":
            session = self.session or {}
            wanted = (query.get("path", [""])[0] or "").strip().lstrip("/")
            payload = {
                "ok": True,
                "auth": self.auth_kind,
                "uid": self.uid,
                "aud": self.claims.get("aud") if self.claims else None,
                "exp": self.claims.get("exp") if self.claims else None,
                "session_exp": session.get("exp"),
                "cohorts": session.get("cohorts") or [],
                "file_scope": file_scope_mode(),
                "file_membership": file_membership_on(),
            }
            if wanted:
                relative = safe_rel_path(wanted)
                allowed, reason = file_access(self._caller(), relative or "")
                payload["path"] = relative
                payload["allowed"] = bool(relative) and allowed
                payload["reason"] = reason
            human_json(self, payload)
            return
        if path == "/list":
            self.handle_list(query)
            return
        if path == "/msgs":
            self.handle_msgs(query)
            return
        if path.startswith("/progress/"):
            module = path[len("/progress/"):].strip("/").lower()
            if module not in PROGRESS_MODULES:
                self._reject(404, "module لازم يكون واحد من: " + ", ".join(PROGRESS_MODULES))
                return
            self.handle_progress_get(module)
            return
        if path == "/rooms":
            self.handle_rooms(query)
            return
        if path == "/unread":
            self.handle_unread(query)
            return
        if path == "/link/status":
            self.handle_link_status(query)
            return
        if path == "/link/lookup":
            self.handle_link_lookup(query)
            return
        if path == "/schedule":
            self.handle_schedule_get(query)
            return
        if path == "/study":
            self.handle_study_get(query)
            return
        if path == "/call/poll":
            self.handle_call_poll(query)
            return
        if path == "/call/room/poll":
            self.handle_room_poll(query)
            return
        if path == "/call/sr/poll":
            self.handle_sr_poll(query)
            return
        if path in ("/batch", "/batch/"):
            self.handle_batch_list(query)
            return
        if path == "/bans/me":
            self.handle_bans_me(query)
            return
        if path == "/batch/search":
            self.handle_batch_search(query)
            return
        parts = [item for item in path.split("/") if item]
        if len(parts) >= 2 and parts[0] == "batch":
            cohort_id = self._clean_id(parts[1])
            if cohort_id is None:
                self._reject(400, "معرّف دفعة غير صالح")
                return
            if len(parts) == 2:
                self.handle_batch_get(query, cohort_id)
                return
            if len(parts) == 3 and parts[2] == "members":
                self.handle_batch_members(query, cohort_id)
                return
            if len(parts) == 3 and parts[2] == "requests":
                self.handle_batch_requests(query, cohort_id)
                return
            if len(parts) == 4 and parts[2] == "request" and parts[3] == "me":
                self.handle_batch_request_me(query, cohort_id)
                return
            if len(parts) == 3 and parts[2] == "bans":
                self.handle_batch_bans(query, cohort_id)
                return
            if len(parts) == 3 and parts[2] == "permissions":
                self.handle_batch_permissions(query, cohort_id)
                return
            if len(parts) == 4 and parts[2] == "events" and parts[3] == "poll":
                self.handle_batch_events_poll(query, cohort_id)
                return
            if len(parts) == 3 and parts[2] == "messages":
                self.handle_batch_messages(query, cohort_id)
                return
            if len(parts) == 4 and parts[2] == "messages" and parts[3] == "poll":
                self.handle_batch_messages_poll(query, cohort_id)
                return
        if path == "/call/incoming":
            self.handle_call_incoming(query)
            return
        if path == "/call/ice":
            human_json(self, {"ok": True, "ice_servers": ice_servers(self.uid)})
            return
        if path == "/notify/status":
            self.handle_notify_status(query)
            return
        if path == "/notify/tokens":
            self.handle_notify_tokens(query)
            return
        if path == "/notify/token":
            self.handle_notify_token_register(query)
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
                    if not file_access(self._caller(), relative)[0]:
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
        if not self._allow_room(room):
            return
        viewer = self.uid if self.uid is not None else query.get("sender", [""])[0]
        viewer = self._clean_id(viewer) if viewer else None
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
        limit = max(1, min(limit, MAX_PAGE))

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
            messages = enrich(conn, rows, viewer)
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
            messages = enrich(conn, rows)
        rooms = []
        for row, message in zip(rows, messages):
            rooms.append({
                "room": row["room"],
                "count": row["msg_count"],
                "last_id": row["id"],
                "preview": preview_of(row),
                "last": message,
            })
        if self.uid is not None and current_config().get("membership_check"):
            rooms = [item for item in rooms
                     if is_batch_member(self.id_token, self.uid, item["room"])]
        human_json(self, {"ok": True, "rooms": rooms, "count": len(rooms)})

    def handle_unread(self, query):
        sender = self.uid if self.uid is not None else self._clean_id(query.get("sender", [""])[0])
        if sender is None:
            self._reject(400, "sender مطلوب")
            return
        raw_room = query.get("room", [""])[0]
        room = None
        if raw_room:
            room = self._clean_id(raw_room)
            if room is None:
                self._reject(400, "room غير صالح")
                return
            if not self._allow_room(room):
                return
        with _DB_LOCK:
            conn = db()
            if room:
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
        if self.uid is not None and current_config().get("membership_check"):
            rooms = [item for item in rooms
                     if is_batch_member(self.id_token, self.uid, item["room"])]
        human_json(self, {"ok": True, "sender": sender, "rooms": rooms})

    def handle_download(self, raw, query=None):
        relative = safe_rel_path(raw)
        if relative is None:
            self._reject(400, "مسار مرفوض")
            return
        if posixpath.basename(relative) in RESERVED_FILES:
            self._reject(400, "مسار محجوز")
            return
        query = query or {}
        sig = (query.get("sig", [""])[0] or "").strip()
        exp = (query.get("exp", [""])[0] or "").strip()
        if sig or exp:
            owner = (query.get("u", [""])[0] or "").strip()
            ok, error = verify_file_sig(relative, owner, sig, exp)
            if not ok:
                self._reject(403, error)
                return
        elif not self._allow_file(relative):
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

    # ---------- media library ----------
    def health_payload(self):
        """نفس جسم /health — مستخدم في GET وHEAD عشان ما يختلفوش."""
        payload = {"ok": True, "uptime": round(time.time() - STARTED_AT, 1),
                   # علامة الإصدار + اللي السيرفر بيعرفه (بيستخدمها التطبيق والمراقبة)
                   "build": BUILD_TAG,
                   "features": ["files", "chat", "calls", "study", "sessions", "notify",
                                "batch", "batch-chat", "tts"],
                   "tts": tts_health_payload(),
                   "notify": {"ready": fcm_ready(),
                              "watch": bool(current_config().get("notify_watch", True))},
                   "auto_update": auto_update_status()}
        payload.update(build_fingerprint())
        speed = last_speedtest()
        if speed:
            payload["speedtest"] = {
                "at": speed.get("at"),
                "line_down_mbps": speed.get("line_down_mbps"),
                "line_up_mbps": speed.get("line_up_mbps"),
                "relayed_calls_estimate": speed.get("relayed_calls_estimate"),
                "relayed_calls_estimate_kbps": 80,
                "relayed_calls_comfort": speed.get("relayed_calls_comfort"),
                "relayed_calls_comfort_kbps": 150,
                "relayed_calls_assumption": "٦٠٪ من سرعة الرفع للمكالمات، من غير فيديو",
            }
        return payload

    def do_HEAD(self):
        path, query = self._split()
        self._reset_auth()
        if path == "/health":
            # HEAD زي GET بالظبط: نفس الهيدرات وطول الجسم، من غير جسم
            body = json.dumps(self.health_payload(), ensure_ascii=False).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            for name, value in CORS_HEADERS.items():
                self.send_header(name, value)
            self.end_headers()
            return
        if path.startswith("/media/"):
            self.handle_media_get(path, query, head_only=True)
            return
        if path.startswith("/app/"):
            self.handle_app_get(path, head_only=True)
            return
        self.send_response(501)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def handle_app_get(self, path, head_only=False):
        """GET/HEAD /app/... — public read of the app update files.

        Two things live here: latest.json (the version manifest the app polls) and
        the apk itself. Public on purpose: the app checks for an update before it
        has any account. Only flat file names are served, never a subpath.
        """
        name = path[len("/app/"):].strip("/")
        if not name or "/" in name or not APP_FILE_RE.match(name):
            self._reject(404, "not found")
            return
        absolute = os.path.join(APP_DIR, name)
        # symlink ممكن يشاور برّه المجلد — الحقيقي لازم يفضل جواه
        root = os.path.realpath(APP_DIR)
        real = os.path.realpath(absolute)
        if not real.startswith(root + os.sep) or not os.path.isfile(real):
            self._reject(404, "not found")
            return
        if name.endswith(".json"):
            self._send_app_json(real, head_only=head_only)
            return
        kind = ("application/vnd.android.package-archive"
                if name.endswith(".apk") else None)
        self._media_send(real, head_only=head_only, content_type=kind)

    def _send_app_json(self, absolute, head_only=False):
        """الملف بيتقرا من القرص كل طلب — تعديله ما بيحتاجش restart."""
        try:
            with open(absolute, "rb") as handle:
                body = handle.read()
        except OSError as error:
            LOG.warning("app json مش مقروء %s: %s", absolute, error)
            self._reject(500, "الملف مش مقروء")
            return
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-cache, max-age=0")
        self.end_headers()
        if head_only:
            return
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            LOG.info("app json cut: %s", os.path.basename(absolute))

    def handle_media_get(self, path, query, head_only=False):
        """GET/HEAD /media/... - public read, refuses anything outside media/."""
        if path == "/media/adhan/catalog.json":
            relative = "adhan/catalog.json"
        elif path.startswith("/media/adhan/") and path.endswith("/orig"):
            room = path[len("/media/adhan/"):-len("/orig")].strip("/")
            if not MEDIA_ID_RE.match(room):
                self._reject(404, "not found")
                return
            relative = "adhan/%s/orig" % room
        elif path.startswith("/media/adhan/") and path.endswith(".mp3"):
            name = path[len("/media/adhan/"):-len(".mp3")].strip("/")
            if not MEDIA_ID_RE.match(name):
                self._reject(404, "not found")
                return
            relative = "adhan/%s.mp3" % name
        else:
            self._reject(404, "not found")
            return
        safe = media_relative(relative)
        if not safe:
            self._reject(404, "not found")
            return
        absolute = os.path.join(MEDIA_DIR, safe)
        if not os.path.isfile(absolute):
            self._reject(404, "not found")
            return
        if safe == "adhan/catalog.json":
            self._send_adhan_catalog(absolute, head_only=head_only)
            return
        self._media_send(absolute, head_only=head_only)

    def _public_base(self):
        """أصل العنوان اللي التطبيق بيوصل منه، من الهيدرز (funnel بيبعت X-Forwarded-*)."""
        host = (self.headers.get("X-Forwarded-Host") or self.headers.get("Host") or "").strip()
        scheme = (self.headers.get("X-Forwarded-Proto") or "").strip().lower()
        if scheme not in ("http", "https"):
            scheme = "https"
        if not host:
            return ""
        return "%s://%s" % (scheme, host.split(",")[0].strip())

    def _send_adhan_catalog(self, absolute, head_only=False):
        """GET /media/adhan/catalog.json — نفس الملف + url وurl_fallback لكل عنصر.

        التطبيق بيرمي أي عنصر url بتاعه فاضي، وكانت الملفات على القرص من غير الحقلين
        خالص، فالكتالوج كان بيرجع صفر عنصر. الحقلين بيتحسبوا وقت الطلب من الـid،
        فالملف على القرص ما بيتغيّرش وأي إضافة جديدة بتشتغل تلقائي.
        """
        try:
            with open(absolute, "r", encoding="utf-8") as handle:
                data = json.load(handle)
        except (OSError, ValueError) as error:
            LOG.warning("catalog: مش قادر أقرا %s: %s", absolute, error)
            self._reject(500, "catalog مش مقروء")
            return
        if isinstance(data, list):
            items = data
        elif isinstance(data, dict) and isinstance(data.get("items"), list):
            items = data["items"]
        else:
            self._reject(500, "catalog مش بالشكل المتوقع")
            return
        base = self._public_base()
        filled = 0
        for item in items:
            if not isinstance(item, dict):
                continue
            ident = str(item.get("id") or "").strip()
            if not ident or not MEDIA_ID_RE.match(ident):
                continue
            mp3 = "%s/media/adhan/%s.mp3" % (base, ident)
            if not str(item.get("url") or "").strip():
                item["url"] = mp3
                filled += 1
            if not str(item.get("url_fallback") or "").strip():
                # مفيش نسخة orig على السيرفر لأي عنصر دلوقتي (كلهم orig=null)، فلو
                # حطينا /orig هيرجع 404؛ بنخلي الاحتياطي نفس الـmp3.
                if item.get("orig"):
                    item["url_fallback"] = "%s/media/adhan/%s/orig" % (base, ident)
                else:
                    item["url_fallback"] = mp3
        body = json.dumps(data, ensure_ascii=False).encode("utf-8")
        etag = '"%s"' % hashlib.sha256(body).hexdigest()[:32]
        try:
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("ETag", etag)
            self.send_header("Cache-Control", "public, max-age=300")
            self.send_header("X-Catalog-Items", str(len(items)))
            self.send_header("X-Catalog-Url-Filled", str(filled))
            for name, value in CORS_HEADERS.items():
                self.send_header(name, value)
            self.end_headers()
            if not head_only:
                self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            LOG.info("catalog: العميل قطع الاتصال")
        if filled:
            LOG.info("catalog: اتضاف url لـ%d عنصر من %d", filled, len(items))

    def _media_send(self, absolute, head_only=False, content_type=None):
        try:
            size = os.path.getsize(absolute)
        except OSError:
            self._reject(404, "not found")
            return
        etag = media_etag(absolute)
        tag = '"%s"' % etag if etag else ""
        if tag:
            incoming = str(self.headers.get("If-None-Match") or "").strip()
            if incoming and incoming in (tag, etag, "W/" + tag):
                self.send_response(304)
                self.send_header("ETag", tag)
                self.send_header("Cache-Control", MEDIA_CACHE)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
        start, end, status = 0, max(0, size - 1), 200
        header = str(self.headers.get("Range") or "").strip()
        if header.lower().startswith("bytes=") and size > 0:
            spec = header[6:].split(",")[0].strip()
            bad = False
            if "-" in spec:
                left, right = [part.strip() for part in spec.split("-", 1)]
                if left == "" and right.isdigit():
                    wanted = int(right)
                    if wanted <= 0:
                        bad = True
                    else:
                        start = max(0, size - wanted)
                        end = size - 1
                elif left.isdigit() and right == "":
                    start = int(left)
                    end = size - 1
                elif left.isdigit() and right.isdigit():
                    start = int(left)
                    end = min(int(right), size - 1)
                else:
                    bad = True
            else:
                bad = True
            if not bad and (start > end or start >= size):
                bad = True
            if bad:
                self.send_response(416)
                self.send_header("Content-Range", "bytes */%d" % size)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            status = 206
        length = end - start + 1 if size > 0 else 0
        self.send_response(status)
        self.send_header("Content-Type", content_type or media_content_type(absolute))
        self.send_header("Content-Length", str(length))
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Cache-Control", MEDIA_CACHE)
        if tag:
            self.send_header("ETag", tag)
        if status == 206:
            self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, size))
        self.end_headers()
        if head_only or length <= 0:
            return
        try:
            with open(absolute, "rb") as handle:
                handle.seek(start)
                remaining = length
                while remaining > 0:
                    chunk = handle.read(min(CHUNK, remaining))
                    if not chunk:
                        break
                    self.wfile.write(chunk)
                    remaining -= len(chunk)
        except (BrokenPipeError, ConnectionResetError):
            LOG.info("media download cut: %s", os.path.basename(absolute))

    def handle_admin_call_turn(self, data):
        """POST /admin/call-turn — TURN في config.json من غير ما السر يعدي أي ملف أو لوج.

        Body: {"confirm":"run",
               "api_url":"https://<app>.metered.live/api/v1/turn/credentials",
               "api_key":"...",                       # وضع مزوّد الـAPI
               "urls":"turns:...:443?transport=tcp,turn:...:443",
               "username":"...", "credential":"..."}  # وضع credentials ثابتة
        كل الحقول اختيارية ما عدا confirm، ولازم ييجي وضع كامل:
        (api_url + api_key) أو (username + credential). المفتاح والباسورد
        بيتكتبوا في config.json بس — الرد فيه بوليانز وأطوال، مش القيم.
        """
        if str(data.get("confirm") or "") != "run":
            LOG.info("admin /admin/call-turn -> 400 (مفيش confirm)")
            self._reject(400, "محتاج تأكيد صريح: confirm=run")
            return
        updates = {}
        api_url = str(data.get("api_url") or "").strip()
        api_key = str(data.get("api_key") or "").strip()
        urls = str(data.get("urls") or "").strip()
        username = str(data.get("username") or "").strip()
        credential = str(data.get("credential") or "").strip()
        if api_url:
            parsed = urllib.parse.urlparse(api_url)
            if parsed.scheme != "https" or not parsed.netloc:
                LOG.info("admin /admin/call-turn -> 400 (api_url مش https)")
                self._reject(400, "api_url لازم يكون https")
                return
            updates["turn_api_url"] = api_url
        if api_key:
            updates["turn_api_key"] = api_key
        if urls:
            updates["turn_url"] = urls
        if username:
            updates["turn_username"] = username
        if credential:
            updates["turn_credential"] = credential
        has_api = bool(updates.get("turn_api_url")) and bool(updates.get("turn_api_key"))
        has_static = bool(updates.get("turn_username")) and bool(updates.get("turn_credential"))
        if not has_api and not has_static:
            LOG.info("admin /admin/call-turn -> 400 (مفيش وضع كامل)")
            self._reject(400, "محتاج (api_url + api_key) أو (username + credential)")
            return
        ok, error = write_config_keys(updates)
        if not ok:
            LOG.error("admin /admin/call-turn: كتابة config.json فشلت")
            self._reject(500, error)
            return
        try:
            os.chmod(CONFIG_FILE, 0o600)
        except OSError:
            pass
        _TURN_API_CACHE.update({"at": 0.0, "servers": None})
        config = current_config()
        modes = {
            "api": bool(str(config.get("turn_api_url") or "").strip())
                   and bool(str(config.get("turn_api_key") or "").strip()),
            "rest": bool(str(config.get("turn_secret") or "").strip()),
            "static": bool(str(config.get("turn_username") or "").strip())
                      and bool(str(config.get("turn_credential") or "").strip()),
            "urls": [item.strip() for item in str(config.get("turn_url") or "").split(",")
                     if item.strip()],
            "api_key_len": len(str(config.get("turn_api_key") or "").strip()),
        }
        LOG.warning("admin /admin/call-turn: اتظبط (api=%s rest=%s static=%s urls=%d key_len=%d)",
                    modes["api"], modes["rest"], modes["static"],
                    len(modes["urls"]), modes["api_key_len"])
        LOG.info("admin /admin/call-turn -> 200")
        human_json(self, {"ok": True, "modes": modes})
        return

    def handle_admin_media_upload(self, query):
        """POST /admin/media/upload?path=adhan/fajr.mp3 - raw body, 50 MB cap."""
        raw = str((query or {}).get("path", [""])[0] or "").strip()
        if not raw:
            raw = str(self.headers.get("X-Media-Path") or "").strip()
        relative = media_relative(raw)
        if not relative:
            self._reject(400, "bad path")
            return
        try:
            length = int(self.headers.get("Content-Length", "") or 0)
        except (TypeError, ValueError):
            length = 0
        if length <= 0:
            self._reject(411, "Content-Length required")
            return
        if length > MEDIA_MAX_BYTES:
            self._reject(413, "file larger than 50 MB")
            return
        absolute = os.path.join(MEDIA_DIR, relative)
        folder = os.path.dirname(absolute)
        try:
            os.makedirs(folder or MEDIA_DIR, exist_ok=True)
        except OSError as error:
            self._reject(500, "cannot create folder: %s" % error)
            return
        temp = absolute + ".part"
        digest = hashlib.sha256()
        written = 0
        try:
            with open(temp, "wb") as handle:
                remaining = length
                while remaining > 0:
                    chunk = self.rfile.read(min(CHUNK, remaining))
                    if not chunk:
                        break
                    handle.write(chunk)
                    digest.update(chunk)
                    written += len(chunk)
                    remaining -= len(chunk)
                handle.flush()
                os.fsync(handle.fileno())
        except OSError as error:
            try:
                os.remove(temp)
            except OSError:
                pass
            self._reject(500, "write failed: %s" % error)
            return
        self._body_read = True
        if written != length:
            try:
                os.remove(temp)
            except OSError:
                pass
            self._reject(400, "short upload (%d of %d bytes)" % (written, length))
            return
        try:
            os.replace(temp, absolute)
        except OSError as error:
            self._reject(500, "cannot move file into place: %s" % error)
            return
        servable = media_public_servable(relative)
        LOG.info("media upload %s (%d bytes, servable=%s) from %s",
                 relative, written, servable, self.address_string())
        payload = {"ok": True, "path": relative, "bytes": written,
                   "sha256": digest.hexdigest(), "servable": servable}
        if not servable:
            payload["note"] = "stored, but no public route serves this path"
        human_json(self, payload)

    def handle_admin_media_list(self, query):
        """GET /admin/media/list - كل ملفات المكتبة بأحجامها وبصمتها.

        قراية بس. بيقف عند ٥٠٠٠ ملف عشان ما يعلّقش، وما بيتبعش أي symlink.
        """
        try:
            limit = int((query or {}).get("limit", ["5000"])[0] or 5000)
        except (TypeError, ValueError):
            limit = 5000
        limit = max(1, min(limit, 5000))
        root = os.path.realpath(MEDIA_DIR)
        items = []
        total = 0
        truncated = False
        if os.path.isdir(root):
            for folder, dirs, files in os.walk(root, followlinks=False):
                dirs[:] = sorted(name for name in dirs
                                 if not os.path.islink(os.path.join(folder, name)))
                for name in sorted(files):
                    absolute = os.path.join(folder, name)
                    if os.path.islink(absolute) or not os.path.isfile(absolute):
                        continue
                    relative = os.path.relpath(absolute, root).replace(os.sep, "/")
                    if not media_relative(relative):
                        continue
                    if len(items) >= limit:
                        truncated = True
                        break
                    try:
                        size = os.path.getsize(absolute)
                    except OSError:
                        continue
                    total += size
                    items.append({"path": relative, "bytes": size,
                                  "sha256": media_etag(absolute),
                                  "servable": media_public_servable(relative)})
                if truncated:
                    break
        items.sort(key=lambda item: item["path"])
        human_json(self, {"ok": True, "dir": root, "count": len(items),
                          "total_bytes": total, "truncated": truncated, "files": items})

    def handle_admin_media_delete(self, query):
        """POST /admin/media/delete?path=adhan/x.mp3 (or {"path": "..."}) - removes one file.

        Same path rules as the upload. Idempotent: a missing file answers ok with
        existed=false, so a cleanup script can run twice. Never deletes a directory:
        empty folders above the file are pruned, nothing else is touched.
        """
        raw = str((query or {}).get("path", [""])[0] or "").strip()
        if not raw:
            data, error = self._read_json()
            if error:
                self._reject(400, error)
                return
            raw = str((data or {}).get("path") or "").strip()
        relative = media_relative(raw)
        if not relative:
            self._reject(400, "bad path")
            return
        absolute = os.path.join(MEDIA_DIR, relative)
        if os.path.isdir(absolute):
            self._reject(400, "path is a directory")
            return
        existed = os.path.isfile(absolute)
        if existed:
            try:
                os.remove(absolute)
            except OSError as error:
                self._reject(500, "delete failed: %s" % error)
                return
        folder = os.path.dirname(absolute)
        root = os.path.realpath(MEDIA_DIR)
        while True:
            real = os.path.realpath(folder)
            if real == root or not real.startswith(root + os.sep):
                break
            try:
                os.rmdir(folder)
            except OSError:
                break
            folder = os.path.dirname(folder)
        LOG.info("media delete %s existed=%s from %s", relative, existed, self.address_string())
        human_json(self, {"ok": True, "path": relative, "existed": existed})

    # ---------- POST ----------
    def do_POST(self):
        path, query = self._split()
        self._reset_auth()          # uid موجود دايمًا — مسارات الأدمن مش بتعدي على _auth
        if path == "/auth/session":
            # ٢٠ طلب في الدقيقة لكل IP — قبل أي توثيق عشان الطوفان مايوصلش للتحقق
            allowed, wait = rate_check("auth_session:" + self.address_string(), 20, 60)
            if not allowed:
                LOG.warning("rate limit %s %s -> 429", path, self.address_string())
                self._reject(429, "طلبات كتير — استنى %d ثانية" % wait,
                             extra={"retry_after": wait})
                return
        if path == "/posts":
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            self.handle_post_create(query)
            return
        if path.startswith("/posts/"):
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            parts = [item for item in path.split("/") if item]
            if len(parts) == 3 and parts[2] == "like":
                post_id = int_or_none(parts[1])
                if not post_id:
                    self._reject(400, "معرّف بوست غير صالح")
                    return
                self.handle_post_like(query, post_id)
                return
            if len(parts) == 3 and parts[2] == "comments":
                post_id = int_or_none(parts[1])
                if not post_id:
                    self._reject(400, "معرّف بوست غير صالح")
                    return
                self.handle_post_comment_create(query, post_id)
                return
            if len(parts) == 3 and parts[2] in ("approve", "reject"):
                post_id = int_or_none(parts[1])
                if not post_id:
                    self._reject(400, "معرّف بوست غير صالح")
                    return
                self.handle_post_moderate(query, post_id, parts[2])
                return
        if path == "/rooms":
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            self.handle_room_create(query)
            return
        if path == "/rooms/join":
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            self.handle_room_join(query)
            return
        if path.startswith("/rooms/"):
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            parts = [item for item in path.split("/") if item]
            if len(parts) >= 3:
                self.handle_room_action(query, parts[1], parts[2])
                return
            self._reject(400, "إجراء القعدة ناقص")
            return
        if path in ("/videos", "/videos/import"):
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            self.handle_videos_put(query)
            return
        if path.startswith("/bot/"):
            self.handle_bot_webhook(path)
            return
        if path == "/admin/set-secret":
            # مش ورا X-Admin-Token: بيتحمى بكود الإعداد لمرة واحدة
            self.handle_admin_set_secret()
            return
        if path == "/admin/login":
            self.handle_admin_login()
            return
        if path == "/admin/media/delete":
            if not self._admin_gate(path):
                return
            self.handle_admin_media_delete(query)
            return
        if path == "/admin/media/upload":
            if not self._admin_gate(path):
                return
            self.handle_admin_media_upload(query)
            return
        if path == "/admin/setup":
            if not self._admin_gate(path):
                return
            data, error = self._read_json()
            if error:
                LOG.info("admin %s from %s -> 400", path, self.address_string())
                self._reject(400, error)
                return
            name = str(data.get("name") or "").strip().lower()
            sha = str(data.get("sha") or "").strip().lower()
            if name not in SETUP_SCRIPTS:
                LOG.info("admin %s from %s -> 400 (اسم مش في القايمة)", path, self.address_string())
                self._reject(400, "name لازم يكون واحد من: %s" % ", ".join(sorted(SETUP_SCRIPTS)))
                return
            if not SHA40_RE.match(sha):
                LOG.info("admin %s from %s -> 400 (sha)", path, self.address_string())
                self._reject(400, "sha لازم 40 حرف hex")
                return
            if str(data.get("confirm") or "") != "run":
                LOG.info("admin %s from %s -> 400 (مفيش confirm)", path, self.address_string())
                self._reject(400, "محتاج تأكيد صريح: confirm=run")
                return
            try:
                log_path = start_setup(name, sha)
            except SetupBusy as exc:
                LOG.info("admin %s from %s -> 409", path, self.address_string())
                self._reject(409, str(exc))
                return
            except RuntimeError as exc:
                LOG.info("admin %s from %s -> 500", path, self.address_string())
                self._reject(500, str(exc))
                return
            LOG.warning("admin setup بدأ: %s (اللوج %s)", name, os.path.basename(log_path))
            LOG.info("admin %s from %s -> 200", path, self.address_string())
            human_json(self, {"ok": True, "started": True, "name": name,
                              "log": os.path.basename(log_path)})
            return
        if path == "/admin/voice-key":
            if not self._admin_gate(path):
                return
            data, error = self._read_json()
            if error:
                LOG.info("admin %s from %s -> 400", path, self.address_string())
                self._reject(400, error)
                return
            key = str(data.get("gemini_key") or "").strip()
            cfg_path = os.path.join(BASE_DIR, "voice", "config.json")
            try:
                with open(cfg_path, "r", encoding="utf-8") as handle:
                    voice_cfg = json.load(handle)
            except (OSError, ValueError):
                voice_cfg = {}
            voice_cfg["gemini_key"] = key
            voice_cfg["online"] = bool(key)
            try:
                with open(cfg_path, "w", encoding="utf-8") as handle:
                    json.dump(voice_cfg, handle, ensure_ascii=False, indent=2)
            except OSError as exc:
                LOG.error("admin voice-key: كتابة الإعدادات فشلت: %s", exc)
                self._reject(500, "config write failed")
                return
            restarted = False
            try:
                subprocess.run(["pkill", "-f", "voice-assistant.py"], timeout=10)
                time.sleep(1)
                subprocess.Popen(["/bin/bash", os.path.join(BASE_DIR, "voice", "run-voice.sh")],
                                 stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                restarted = True
            except Exception as exc:  # noqa: BLE001
                LOG.error("admin voice-key: إعادة التشغيل فشلت: %s", exc)
            LOG.warning("admin voice-key: مفتاح %s حرف، أونلاين=%s", len(key), bool(key))
            human_json(self, {"ok": True, "key_len": len(key), "online": bool(key),
                              "restarted": restarted})
            return
        if path == "/admin/call-turn":
            if not self._admin_gate(path):
                return
            data, error = self._read_json()
            if error:
                LOG.info("admin %s from %s -> 400", path, self.address_string())
                self._reject(400, error)
                return
            self.handle_admin_call_turn(data)
            return
        if path == "/admin/auto-update":
            if not self._admin_gate(path):
                return
            force = str((query.get("force", ["1"])[0] or "1")).strip() != "0"
            outcome = auto_update_check(force=force)
            safe = {key: value for key, value in outcome.items() if key != "payload"}
            human_json(self, {"ok": bool(outcome.get("ok")), "result": safe,
                              "auto_update": auto_update_status()})
            return
        if path == "/admin/deploy":
            if not self._admin_gate(path):
                return
            data, error = self._read_json()
            if error:
                LOG.info("admin %s from %s -> 400", path, self.address_string())
                self._reject(400, error)
                return
            sha = str(data.get("sha") or "").strip().lower()
            digest = str(data.get("sha256") or "").strip().lower()
            if not SHA40_RE.match(sha):
                LOG.info("admin %s from %s -> 400 (sha)", path, self.address_string())
                self._reject(400, "sha لازم 40 حرف hex")
                return
            if not SHA256_RE.match(digest):
                LOG.info("admin %s from %s -> 400 (sha256)", path, self.address_string())
                self._reject(400, "sha256 لازم 64 حرف hex")
                return
            if str(data.get("confirm") or "") != "deploy":
                LOG.info("admin %s from %s -> 400 (مفيش confirm)", path, self.address_string())
                self._reject(400, "محتاج تأكيد صريح: confirm=deploy")
                return
            try:
                info = deploy_server_file(sha, digest)
            except RuntimeError as exc:
                LOG.error("admin deploy فشل: %s", exc)
                LOG.info("admin %s from %s -> 500", path, self.address_string())
                self._reject(500, str(exc))
                return
            LOG.warning("admin deploy: %s -> %s (نسخة احتياطية %s)",
                        info["from"], info["to"], info["backup"])
            LOG.info("admin %s from %s -> 200", path, self.address_string())
            human_json(self, {"ok": True, "from": info["from"], "to": info["to"]})
            return
        if path == "/admin/import-firestore":
            if not self._admin_gate(path):
                return
            data, error = self._read_json()
            if error:
                LOG.info("admin %s from %s -> 400", path, self.address_string())
                self._reject(400, error)
                return
            dry_run = bool(data.get("dry_run", False))
            try:
                report = run_import_cli(dry_run=dry_run)
            except Exception as exc:  # noqa: BLE001
                LOG.exception("admin import-firestore وقع")
                LOG.info("admin %s from %s -> 500", path, self.address_string())
                self._reject(500, "الاستيراد وقع: %s" % exc)
                return
            LOG.info("admin %s from %s -> 200 dry_run=%s", path, self.address_string(), dry_run)
            human_json(self, report)
            return
        if path == "/study/session" and self._internal_ok():
            self.uid = None
            self.id_token = None
            self.claims = None
            self.handle_study_session(query)
            return
        if path == "/link/claim" and self._internal_ok():
            self.uid = None
            self.id_token = None
            self.claims = None
            self.handle_link_claim(query)
            return
        if path == "/admin/accounts/purge":
            # توكن الأدمن بس — زي باقي /admin/* (قبل بوابة توثيق المستخدم)
            if not self._admin_gate(path):
                return
            self.handle_admin_accounts_purge(query)
            return
        if path in ("/admin/firestore/wipe", "/admin/files/wipe", "/admin/chatdb/wipe"):
            # توكن الأدمن بس — كانت بعد بوابة توثيق المستخدم، يعني أي حساب مسجل يقدر ينفّذها
            if not self._admin_gate(path):
                return
            self.handle_admin_wipe(query, path.split("/")[2])
            return
        if not self._auth(query):
            self._reject(401, "توكن غلط أو ناقص")
            return
        if path == "/auth/session":
            self.handle_auth_session(query)
            return
        if path == "/f/sign":
            self.handle_file_sign(query)
            return
        if path.startswith("/batch/") and path.endswith("/purge"):
            self.handle_batch_purge(query)
            return
        if path == "/notify":
            self.handle_notify(query)
            return
        if path == "/notify/token":
            self.handle_notify_token_register(query)
            return
        if path == "/notify/watch":
            self.handle_notify_watch(query)
            return
        if path == "/notify/prune":
            self.handle_notify_prune(query)
            return
        if path == "/report":
            self.handle_report(query)
            return
        if path == "/msg":
            self.handle_msg(query)
            return
        if path == "/react":
            self.handle_react(query)
            return
        if path == "/forward":
            self.handle_forward(query)
            return
        if path == "/read":
            self.handle_read(query)
            return
        if path == "/link/code":
            self.handle_link_code(query)
            return
        if path == "/link/claim":
            self.handle_link_claim(query)
            return
        if path == "/study/session":
            self.handle_study_session(query)
            return
        if path == "/call/room/token":
            self.handle_room_token(query)
            return
        if path == "/admin/import/firestore":
            self.handle_batch_import(query)
            return
        if path == "/admin/bans":
            self.handle_bans_admin(query)
            return
        parts = [item for item in path.split("/") if item]
        if path in ("/batch", "/batch/"):
            self.handle_batch_create(query)
            return
        if path == "/batch/join-by-code":
            self.handle_batch_join_by_code(query)
            return
        if len(parts) >= 3 and parts[0] == "batch":
            cohort_id = self._clean_id(parts[1])
            if cohort_id is None:
                self._reject(400, "معرّف دفعة غير صالح")
                return
            if len(parts) == 3 and parts[2] == "join":
                self.handle_batch_join(query, cohort_id)
                return
            if len(parts) == 4 and parts[2] == "requests":
                target = self._clean_id(parts[3])
                if target is None:
                    self._reject(400, "معرّف مستخدم غير صالح")
                    return
                self.handle_batch_request_decide(query, cohort_id, target)
                return
            if len(parts) == 4 and parts[2] == "bans":
                target = self._clean_id(parts[3])
                if target is None:
                    self._reject(400, "معرّف مستخدم غير صالح")
                    return
                self.handle_batch_ban(query, cohort_id, target)
                return
            if len(parts) == 3 and parts[2] == "messages":
                self.handle_batch_message_send(query, cohort_id)
                return
            if len(parts) == 3 and parts[2] == "typing":
                self.handle_batch_typing(query, cohort_id)
                return
            if len(parts) == 3 and parts[2] == "read-all":
                self.handle_batch_read_all(query, cohort_id)
                return
            if len(parts) == 5 and parts[2] == "messages" and parts[4] == "read":
                message_id = int_or_none(parts[3])
                if not message_id:
                    self._reject(400, "معرّف رسالة غير صالح")
                    return
                self.handle_batch_message_read(query, cohort_id, message_id)
                return
            if len(parts) == 5 and parts[2] == "messages" and parts[4] == "react":
                message_id = int_or_none(parts[3])
                if not message_id:
                    self._reject(400, "معرّف رسالة غير صالح")
                    return
                self.handle_batch_message_react(query, cohort_id, message_id)
                return
        if path == "/call/room/start":
            self.handle_room_start(query)
            return
        if path == "/call/room/join":
            self.handle_room_join(query)
            return
        if path == "/call/room/signal":
            self.handle_room_signal(query)
            return
        if path == "/call/room/leave":
            self.handle_room_leave(query)
            return
        # مكالمة قاعة التحديات (study room) — مسار مستقل تمامًا عن الدفعات.
        if path == "/call/sr/start":
            self.handle_sr_start(query)
            return
        if path == "/call/sr/join":
            self.handle_sr_join(query)
            return
        if path == "/call/sr/signal":
            self.handle_sr_signal(query)
            return
        if path == "/call/sr/leave":
            self.handle_sr_leave(query)
            return
        if path == "/call/start":
            self.handle_call_start(query)
            return
        if path == "/call/signal":
            self.handle_call_signal(query)
            return
        self._reject(404, "مسار مش موجود")

    def handle_auth_session(self, query):
        """POST /auth/session — Firebase ID token → جلسة قصيرة مربوطة بالـuid + الدفعات المتحققة.

        التطبيق بيبعت الدفعات اللي هو عضو فيها في body {"cohorts": [...]}،
        والسيرفر بيتحقق من كل واحدة في Firestore وبيحط المتحقق بس جوّه الجلسة.
        """
        if not self.id_token or not self.uid:
            self._reject(401, "لازم Firebase ID token (مش جلسة ولا توكن مشترك)")
            return
        data, error = self._read_json()
        if error == "الطلب فاضي":
            data = {}
        elif error:
            self._reject(400, error)
            return
        declared = data.get("cohorts") or []
        if not isinstance(declared, list):
            self._reject(400, "cohorts لازم قايمة")
            return
        declared = [str(item).strip() for item in declared][:50]
        declared = [item for item in declared if ID_RE.match(item)]
        ttl = session_ttl()
        verified = []
        unknown = []
        for ident in declared:
            known, role = local_batch_access(self.uid, ident)
            if known and batch_can_view(role):
                verified.append(ident)
            else:
                unknown.append(ident)
        if not file_membership_on():
            verified.extend(unknown)
        else:
            for ident in unknown:
                if is_batch_member(self.id_token, self.uid, ident, enforce=True):
                    verified.append(ident)
        # حساب الأدمن لازم جلسته تحمل بصمة الباسورد الحالية، وإلا كل جلساته تترفض
        _epoch = admin_token_epoch() if self.uid in self._admin_uids() else ""
        token = session_token(self.uid, verified, ttl, _epoch)
        LOG.info("جلسة %s — %d دفعة متحققة من %d", self.uid, len(verified), len(declared))
        human_json(self, {
            "ok": True,
            "session": token,
            "uid": self.uid,
            "expires_in": ttl,
            "expires_at": int(time.time()) + ttl,
            "cohorts": verified,
            "rejected_cohorts": [item for item in declared if item not in verified],
            "file_scope": file_scope_mode(),
            "signed_url_ttl": signed_ttl(),
        })

    def handle_file_sign(self, query):
        """POST /f/sign — رابط موقّع بينتهي بدل ما التوكن يتحط في الـURL."""
        data, error = self._read_json()
        if error and error != "الطلب فاضي":
            self._reject(400, error)
            return
        data = data or {}
        raw = str(data.get("path") or query.get("path", [""])[0] or "").strip()
        if raw.startswith("/f/"):
            raw = raw[3:]
        relative = safe_rel_path(raw.lstrip("/"))
        if relative is None:
            self._reject(400, "مسار مرفوض")
            return
        if posixpath.basename(relative) in RESERVED_FILES:
            self._reject(400, "مسار محجوز")
            return
        if not self._allow_file(relative):
            return
        try:
            ttl = int(data.get("ttl") or query.get("ttl", ["0"])[0] or 0)
        except (TypeError, ValueError):
            ttl = 0
        if ttl <= 0:
            ttl = signed_ttl()
        ttl = max(30, min(ttl, signed_max_ttl()))
        expires = int(time.time()) + ttl
        uid = self.uid or ""
        signature = file_sig(relative, uid, expires)
        path_url = "/f/%s?sig=%s&exp=%d&u=%s" % (
            urllib.parse.quote(relative, safe="/"), signature, expires,
            urllib.parse.quote(uid, safe=""))
        public = str(current_config().get("public_url") or "").rstrip("/")
        human_json(self, {
            "ok": True,
            "url": path_url,
            "absolute_url": (public + path_url) if public else None,
            "path": relative,
            "expires_in": ttl,
            "expires_at": expires,
        })

    def handle_batch_purge(self, query):
        """POST /batch/<id>/purge — مسح دفعة كاملة (ملفات + شات). صاحب الدفعة بس.

        الترتيب المتفق عليه: السيرفر بيمسح الملفات **قبل** ما التطبيق يمسح مستندات
        Firestore، لأن التحقق من الملكية بيقرا creatorUid من مستند الدفعة.
        """
        path, _query = self._split()
        parts = [part for part in path.split("/") if part]
        if len(parts) != 3 or parts[0] != "batch" or parts[2] != "purge":
            self._reject(404, "مسار مش موجود")
            return
        cohort = parts[1]
        if not ID_RE.match(cohort):
            self._reject(400, "معرّف دفعة غير صالح")
            return
        data, error = self._read_json()
        if error and error != "الطلب فاضي":
            self._reject(400, error)
            return
        data = data or {}
        if str(data.get("confirm") or "") != "delete":
            self._reject(400, "محتاج تأكيد صريح: confirm=delete")
            return
        dry_run = bool(data.get("dry_run"))
        shared = self.uid is None
        if not shared:
            status, fields = admin_get("cohorts/%s" % cohort)
            creator = fs_string(fields, "creatorUid") if (status == 200 and fields) else ""
            source = "firestore"
            if not creator:
                # مستند Firestore مش موجود (دفعة يتيمة أو حساب اتمسح): بنرجع للسجل المحلي.
                # الرسالة القديمة كانت بتقول "امسح الملفات قبل ما تمسح الدفعة" وده كان مضلّل —
                # الملفات هي اللي المفروض تتشال، والدفعة نفسها مالهاش مستند أصلاً.
                creator = local_cohort_creator(cohort)
                source = "local"
            if not creator:
                self._reject(403, "مش قادر أتأكد إنك صاحب الدفعة: مفيش مستند في Firestore"
                                  " ومفيش سجل محلي للدفعة %s" % cohort)
                return
            if creator != self.uid:
                self._reject(403, "صاحب الدفعة بس هو اللي يمسحها")
                return
            LOG.info("purge %s: الملكية اتأكدت من %s", cohort, source)
        count, total = batch_file_stats(cohort)
        if dry_run:
            human_json(self, {"ok": True, "cohort": cohort, "dry_run": True,
                              "files": count, "bytes": total, "removed": False})
            return
        allowed, wait = rate_check("purge:" + (self.uid or "shared"), 5, 60)
        if not allowed:
            self._reject(429, "طلبات كتير — استنى %d ثانية" % wait, extra={"retry_after": wait})
            return
        removed, count, total = purge_batch_files(cohort)
        if not removed:
            self._reject(400, "مسار الدفعة مرفوض")
            return
        messages = purge_batch_chat(cohort)
        LOG.warning("مسح دفعة %s: %d ملف (%d بايت) و%d رسالة — بواسطة %s",
                    cohort, count, total, messages, self.uid or "shared")
        human_json(self, {"ok": True, "cohort": cohort, "dry_run": False, "files": count,
                          "bytes": total, "chat_messages": messages, "removed": True})

    def handle_notify(self, query):
        """POST /notify — إشعار يدوي/للاختبار (المسار الأساسي هو المراقب في الخلفية)."""
        if not fcm_ready():
            self._reject(503, "الإشعارات مش متظبطة على السيرفر (مفيش fcm-service-account.json)")
            return
        allowed, wait = rate_check("notify:" + (self.uid or "shared"), 30, 60)
        if not allowed:
            self._reject(429, "طلبات كتير — استنى %d ثانية" % wait, extra={"retry_after": wait})
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        with _NOTIFY_LOCK:
            event = clean_text(data.get("event"), 40).lower()
            if event:
                self._notify_event(event, data)
            else:
                self._notify_free(data)

    def _notify_event(self, event, data):
        """حدث جاهز: السيرفر بيتحقق من الصلاحية والنص بيتكتب هنا (مش من التطبيق)."""
        if event == "chat_message":
            self._notify_chat_message_event(data)
            return
        if event not in ("join_request", "join_approved", "join_rejected"):
            self._reject(400, "event مش معروف — join_request | join_approved | join_rejected | chat_message")
            return
        cohort = clean_text(data.get("cohort"), 64)
        if not cohort or not ID_RE.match(cohort):
            self._reject(400, "cohort مطلوب (معرّف الدفعة)")
            return
        shared = self.uid is None
        fields = None
        supervisors, cohort_title = cohort_supervisors(cohort)
        if event == "join_request":
            requester = self.uid or clean_text(data.get("to_uid"), 128)
            if not requester:
                self._reject(400, "مش عارف مين صاحب الطلب")
                return
            if not shared:
                status, fields = admin_get("cohorts/%s/requests/%s" % (cohort, requester))
                if status != 200 or fields is None:
                    self._reject(404, "مفيش طلب انضمام بالمعرّف ده في الدفعة")
                    return
                if fs_string(fields, "status").upper() != "PENDING":
                    self._reject(409, "الطلب مش PENDING — مفيش داعي لإشعار انضمام")
                    return
            name = clean_text((fields or {}).get("displayName") if not shared else data.get("name"), 60) or "طالب"
            title, body, extra = notify_event_texts(event, cohort_title, name)
            result = notify_uids(supervisors, title, body, dict(extra, batchId=cohort, requesterUid=requester),
                                 sender=self.uid or "shared", event=event)
            human_json(self, dict(result, ok=True, event=event, cohort=cohort))
            return
        target = clean_text(data.get("to_uid"), 128)
        if not target:
            self._reject(400, "to_uid مطلوب")
            return
        if not shared and self.uid not in supervisors:
            self._reject(403, "مشرف الدفعة بس اللي يبعت قرار الانضمام")
            return
        status, fields = admin_get("cohorts/%s/requests/%s" % (cohort, target))
        if status != 200 or fields is None:
            self._reject(404, "مفيش طلب انضمام للطالب ده في الدفعة")
            return
        current = fs_string(fields, "status").upper()
        expected = "APPROVED" if event == "join_approved" else "REJECTED"
        if current != expected:
            self._reject(409, "حالة الطلب في Firestore %s مش %s" % (current or "؟", expected),
                         extra={"status": current})
            return
        name = clean_text(fs_string(fields, "displayName"), 60) or "طالب"
        title, body, extra = notify_event_texts(event, cohort_title, name)
        result = notify_uids([target], title, body, dict(extra, batchId=cohort),
                             sender=self.uid or "shared", event=event)
        human_json(self, dict(result, ok=True, event=event, cohort=cohort))

    def _notify_chat_message_event(self, data):
        """إشعار فوري برسالة لسه مكتوبة في Firestore — التطبيق بيناديها بعد الإرسال.

        مكررة مع المراقب؟ لأ: الاتنين بيمروا على notify_seen، فأول واحد بس بيبعت.
        """
        cohort = clean_text(data.get("cohort"), 64)
        message_id = clean_text(data.get("message_id"), 128)
        if not cohort or not ID_RE.match(cohort) or not message_id or not ID_RE.match(message_id):
            self._reject(400, "cohort و message_id مطلوبين ومعرّفات صالحة")
            return
        is_group = str(data.get("group") or "") in ("1", "true", "yes")
        kind = "groups" if is_group else "cohorts"
        path = "%s/%s/messages/%s" % (kind, cohort, message_id)
        status, fields = admin_get(path)
        if status != 200 or fields is None:
            self._reject(404, "الرسالة مش موجودة في Firestore")
            return
        if self.uid is not None and fs_string(fields, "senderUid") != self.uid:
            self._reject(403, "مش مسموح تبعت إشعار عن رسالة مش بتاعتك")
            return
        if not seen_once(path, int(time.time() * 1000)):
            human_json(self, {"ok": True, "event": "chat_message", "duplicate": True,
                              "sent": 0, "failed": 0, "removed": 0})
            return
        result = notify_chat_message(kind, cohort, message_id, fields)
        human_json(self, dict(result, ok=True, event="chat_message"))

    def _notify_free(self, data):
        """إشعار حر: مشرف → عضو في دفعة بيشرف عليها، أو لنفسه بس."""
        targets = data.get("to_uids")
        if isinstance(targets, str):
            targets = [targets]
        if not isinstance(targets, list) or not targets:
            targets = [data.get("to_uid")]
        targets = [clean_text(item, 128) for item in targets if clean_text(item, 128)]
        if not targets:
            self._reject(400, "to_uid أو to_uids مطلوب")
            return
        if len(targets) > 50:
            self._reject(400, "أقصى ٥٠ مستلم في الطلب الواحد")
            return
        title = clean_text(data.get("title"), 100)
        body = clean_text(data.get("body"), 200)
        if not title or not body:
            self._reject(400, "title و body مطلوبين")
            return
        payload = data.get("data") or {}
        if not isinstance(payload, dict):
            self._reject(400, "data لازم يكون object")
            return
        if len(payload) > 10:
            self._reject(400, "data أقصاها ١٠ مفاتيح")
            return
        payload = {clean_text(key, 40): clean_text(value, 200) for key, value in payload.items()}
        if self.uid is None and not current_config().get("notify_shared_full", True):
            self._reject(403, "التوكن المشترك مش مسموح يبعت إشعارات — استخدم جلسة مستخدم")
            return
        if self.uid is not None:
            denied = [item for item in targets if not self._can_notify(self.uid, item)]
            if denied:
                self._reject(403, "مش مسموح تبعت إشعار لـ%d مستخدم" % len(denied),
                             extra={"denied": denied[:5]})
                return
        result = notify_uids(targets, title, body, payload, sender=self.uid or "shared", event="manual")
        human_json(self, dict(result, ok=True, event="manual"))

    def _can_notify(self, sender, target):
        """مشرف في دفعة فيها المستقبل، أو بيبعت لنفسه."""
        if not sender or not target:
            return False
        if sender == target:
            return True
        cache_key = "supcohorts|" + sender
        cohorts = member_cache_get(cache_key)
        if cohorts is None:
            cohorts = []
            status, documents = admin_query("members", "userId", sender, all_descendants=True)
            if status == 200:
                for document in documents:
                    bits = [part for part in document["path"].split("/") if part]
                    if len(bits) >= 4 and bits[-4] == "cohorts" and fs_string(document["fields"], "role").upper() == "SUPERVISOR":
                        cohorts.append(bits[-3])
            status, documents = admin_query("cohorts", "creatorUid", sender)
            if status == 200:
                for document in documents:
                    cohort_id = fs_string(document["fields"], "cohortId") or short_doc_id(document["path"])
                    if cohort_id and cohort_id not in cohorts:
                        cohorts.append(cohort_id)
            member_cache_put(cache_key, cohorts, 60)
        for cohort in cohorts:
            status, fields = admin_get("cohorts/%s/members/%s" % (cohort, target))
            if status == 200 and fields is not None:
                return True
        return False

    def handle_notify_watch(self, query):
        """POST /notify/watch — دورة مراقبة واحدة فورًا (للتشخيص والاختبار)."""
        allowed, wait = rate_check("notifywatch:" + (self.uid or "shared"), 10, 60)
        if not allowed:
            self._reject(429, "طلبات كتير — استنى %d ثانية" % wait, extra={"retry_after": wait})
            return
        with _NOTIFY_LOCK:
            result = notify_watch_once()
        human_json(self, result, 200 if result.get("ok") else 503)

    def handle_notify_token_register(self, query):
        """POST/DELETE /notify/token — تسجيل جهاز في الداتابيز المحلية (مفيش Firestore)."""
        if not self._auth(query):
            self._reject(401, "توكن غلط أو ناقص")
            return
        if self.command == "DELETE":
            data, error = self._read_json()
            if error:
                self._reject(400, error)
                return
            token = (data or {}).get("token")
            if not isinstance(token, str) or not token.strip():
                self._reject(400, "token مطلوب")
                return
            human_json(self, notify_token_forget(token.strip()))
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        token = (data or {}).get("token")
        if not isinstance(token, str) or not (10 <= len(token.strip()) <= 4096):
            self._reject(400, "token مطلوب")
            return
        uid = self.uid or self._clean_id((data or {}).get("uid"))
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم")
            return
        platform = (data or {}).get("platform") or "android"
        human_json(self, notify_token_register(uid, token.strip(),
                                               str(platform)[:20] or "android"))

    def handle_notify_tokens(self, query):
        """GET /notify/tokens — مين عنده أجهزة مسجلة (التوكن مقصوص، مش كامل)."""
        status, documents = admin_query_tokens()
        if status != 200:
            self._reject(503, "قراءة التوكنات فشلت (%s)" % status)
            return
        devices = []
        for document in documents:
            fields = document["fields"]
            token = fs_string(fields, "token") or short_doc_id(document["path"])
            devices.append({
                "uid": fs_string(fields, "uid"),
                "platform": fs_string(fields, "platform"),
                "updated_at": (fields.get("updatedAt") or {}).get("timestampValue"),
                "token_tail": ("…" + token[-6:]) if len(token) > 6 else "…",
            })
        devices.sort(key=lambda item: item.get("updated_at") or "", reverse=True)
        uids = sorted({item["uid"] for item in devices if item["uid"]})
        stamps = sorted(item["updated_at"] for item in devices if item.get("updated_at"))
        human_json(self, {
            "ok": True,
            "count": len(devices),
            "unique_uids": len(uids),
            "oldest": stamps[0] if stamps else None,
            "newest": stamps[-1] if stamps else None,
            "devices": devices[:50],
        })

    def handle_admin_wipe(self, query, what):
        """POST /admin/firestore/wipe · /admin/files/wipe · /admin/chatdb/wipe."""
        data, error = self._read_json()
        if error and error != "الطلب فاضي":
            self._reject(400, error)
            return
        data = data or {}
        confirm = str(data.get("confirm") or "")
        dry_run = bool(data.get("dry_run"))
        if not dry_run and confirm != "wipe":
            self._reject(400, "محتاج تأكيد صريح: confirm=wipe (أو dry_run=true)")
            return
        allowed, wait = rate_check("wipe:" + what + ":" + (getattr(self, "uid", None) or "shared"), 5, 120)
        if not allowed:
            self._reject(429, "استنى %d ثانية" % wait, extra={"retry_after": wait})
            return
        if what == "firestore":
            report = wipe_firestore(dry_run=dry_run)
        elif what == "files":
            report = wipe_files(dry_run=dry_run)
        else:
            report = wipe_chatdb(dry_run=dry_run)
        LOG.warning("طلب مسح %s (%s) من %s", what, "dry" if dry_run else "حقيقي", getattr(self, "uid", None) or "shared")
        human_json(self, report)

    def handle_admin_accounts(self, query):
        """GET /admin/accounts — قايمة حسابات Firebase Auth (قراءة بس، من غير أي هاش)."""
        allowed, wait = rate_check("accounts:" + (getattr(self, "uid", None) or "shared"), 30, 300)
        if not allowed:
            self._reject(429, "استنى %d ثانية" % wait, extra={"retry_after": wait})
            return
        accounts, error = list_auth_accounts()
        if error:
            self._reject(503, "قراءة الحسابات فشلت: %s" % error)
            return
        suffix = (query.get("suffix", [""])[0] or "").strip().lower()
        rows = accounts
        if suffix:
            rows = [item for item in accounts if account_domain(item["email"]) == suffix]
        domains = {}
        for item in accounts:
            domains[account_domain(item["email"])] = domains.get(account_domain(item["email"]), 0) + 1
        summary_only = (query.get("summary", [""])[0] or "") in ("1", "true", "yes")
        payload = {
            "ok": True,
            "total": len(accounts),
            "returned": len(rows),
            "by_domain": dict(sorted(domains.items(), key=lambda pair: -pair[1])),
            "suffix": suffix or None,
        }
        if not summary_only:
            rows = sorted(rows, key=lambda item: item["created_at"])
            payload["accounts"] = rows
        human_json(self, payload)

    def _purge_delete(self, targets, url):
        """حذف الحسابات فعليًا + تنضيف توكناتها. (deleted, failed, tokens_removed)."""
        deleted = []
        failed = []
        for start in range(0, len(targets), 100):
            chunk = [item["uid"] for item in targets[start:start + 100]]
            status, payload, error = admin_request(
                "POST", url, {"localIds": chunk, "force": True}, scopes=(SCOPE_IDENTITY,))
            if error or status != 200:
                failed.extend(chunk)
                LOG.warning("حذف حسابات فشل (%s): %s", status, error or payload)
                continue
            deleted.extend(chunk)
        tokens_removed = 0
        for uid in deleted:
            status, documents = admin_query("push_tokens", "uid", uid)
            if status != 200:
                continue
            for document in (documents or []):
                if admin_delete(short_fs_path(document["path"])) in (200, 204, 404):
                    tokens_removed += 1
        return deleted, failed, tokens_removed

    def handle_admin_accounts_purge(self, query):
        """POST /admin/accounts/purge — حذف حسابات نطاق معيّن (example.com بس).

        حاجز أمان: بيرفض أي حساب نطاقه مش النطاق المسموح، حتى لو الـuid اتبعت صريح.
        """
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        data = data or {}
        if str(data.get("confirm") or "") != "delete":
            self._reject(400, "محتاج تأكيد صريح: confirm=delete")
            return
        only_domain = str(current_config().get("purge_only_domain") or "example.com").strip().lower()
        wanted = data.get("uids")
        wanted_emails = data.get("emails")
        dry_run = bool(data.get("dry_run"))
        wipe_all = bool(data.get("all"))
        if wanted is not None and not isinstance(wanted, list):
            self._reject(400, "uids لازم قايمة")
            return
        if wanted_emails is not None and not isinstance(wanted_emails, list):
            self._reject(400, "emails لازم قايمة")
            return
        accounts, error = list_auth_accounts()
        if error:
            self._reject(503, "قراءة الحسابات فشلت: %s" % error)
            return
        if wipe_all:
            only_domain = "*"
        targets, refused, not_found = select_purge_targets(
            accounts, only_domain, wanted, wanted_emails, wipe_all)
        if dry_run:
            human_json(self, {"ok": True, "dry_run": True, "only_domain": only_domain,
                              "wipe_all": wipe_all, "would_delete": len(targets),
                              "uids": [item["uid"] for item in targets][:500],
                              "emails": [item["email"] for item in targets][:100],
                              "sample": [{"email": item.get("email") or "",
                                          "created_at": int(item.get("created_at") or 0),
                                          "last_login_at": int(item.get("last_login_at") or 0)}
                                         for item in targets[:20]],
                              "not_found": not_found[:20],
                              "refused_other_domain": [item["email"] for item in refused][:20]})
            return
        config = current_config()
        project = str(config.get("firebase_project_id") or "").strip()
        url = "%s/v1/projects/%s/accounts:batchDelete" % (IDENTITY_BASE.rstrip("/"), project)
        # أي استثناء هنا كان بيوقّع الاتصال (502 من النفق) من غير أي رد — بقى رد JSON بالسبب
        try:
            deleted, failed, tokens_removed = self._purge_delete(targets, url)
        except Exception as exc:  # noqa: BLE001
            LOG.exception("admin purge: الحذف وقع")
            human_json(self, {"ok": False, "stage": "delete", "dry_run": False,
                              "error": "%s: %s" % (type(exc).__name__, str(exc)[:200]),
                              "would_delete": len(targets)}, 500)
            return
        LOG.warning("حذف حسابات %s: %d اتحذف، %d فشل، %d توكن اتشال — بواسطة %s",
                    only_domain, len(deleted), len(failed), tokens_removed, getattr(self, "uid", None) or "shared")
        human_json(self, {"ok": True, "dry_run": False, "only_domain": only_domain,
                          "wipe_all": wipe_all,
                          "deleted": len(deleted), "failed": len(failed),
                          "refused_other_domain": [item["email"] for item in refused][:20],
                          "not_found": not_found[:20],
                          "tokens_removed": tokens_removed,
                          "deleted_uids": deleted[:500]})

    def handle_notify_prune(self, query):
        """POST /notify/prune — تنضيف التوكنات: حساب محذوف أو توكن قديم."""
        data, error = self._read_json()
        if error and error != "الطلب فاضي":
            self._reject(400, error)
            return
        data = data or {}
        try:
            days = int(data.get("days") or current_config().get("notify_prune_days") or 7)
        except (TypeError, ValueError):
            days = 7
        dry_run = bool(data.get("dry_run"))
        allowed, wait = rate_check("prune:" + (self.uid or "shared"), 3, 300)
        if not allowed:
            self._reject(429, "التنضيف اشتغل قريب — استنى %d ثانية" % wait, extra={"retry_after": wait})
            return
        report = prune_push_tokens(days=days, dry_run=dry_run)
        human_json(self, report, 200 if report.get("ok") else 503)

    def handle_notify_status(self, query):
        """GET /notify/status — متظبط؟ شغال؟ آخر إيه؟"""
        key = fcm_key()
        conn = db()
        last = [dict(row) for row in conn.execute(
            "SELECT ts, sender, event, recipient, sent, failed, removed FROM notify_log"
            " ORDER BY id DESC LIMIT 5")]
        watched = conn.execute(
            "SELECT COUNT(*) FROM notify_state WHERE notified_final = 0").fetchone()[0]
        human_json(self, {
            "ok": True,
            "configured": bool(key),
            "key_file": FCM_KEY_FILE,
            "project_id": (key or {}).get("project_id") or current_config().get("firebase_project_id"),
            "client_email": (key or {}).get("client_email"),
            "enabled": bool(current_config().get("notify_enabled", True)),
            "watch": bool(current_config().get("notify_watch", True)),
            "poll_seconds": current_config().get("notify_poll_seconds"),
            "stats": dict(_NOTIFY_STATS),
            "watching": watched,
            "recent": last,
        })

    def handle_msg(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return

        room = self._clean_id(data.get("room"))
        if room is None:
            self._reject(400, "room مطلوب (إنجليزي/أرقام/_ - . : @ وبحد أقصى ٦٤)")
            return
        sender = self.uid if self.uid is not None else self._clean_id(data.get("sender"))
        if sender is None:
            self._reject(400, "sender مطلوب (إنجليزي/أرقام/_ - . : @ وبحد أقصى ٦٤)")
            return
        if not self._allow_room(room):
            return

        sender_name = data.get("sender_name") or ""
        if not isinstance(sender_name, str):
            self._reject(400, "sender_name لازم نص")
            return
        sender_name = " ".join(sender_name.split())[:MAX_SENDER_NAME]

        raw_kind = data.get("kind") or "text"
        kind = raw_kind.strip().lower() if isinstance(raw_kind, str) else ""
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

        reply_to = data.get("reply_to")
        if reply_to in (None, "", 0, "0"):
            reply_to = None
        else:
            reply_to = int_or_none(reply_to)
            if not reply_to:
                self._reject(400, "reply_to لازم يكون رقم رسالة صحيح")
                return

        raw_attachments = data.get("attachments")
        if raw_attachments in (None, ""):
            raw_attachments = []
        if not isinstance(raw_attachments, list):
            self._reject(400, "attachments لازم قايمة")
            return
        if len(raw_attachments) > MAX_ATTACHMENTS:
            self._reject(400, "أقصى %d مرفقات في الرسالة" % MAX_ATTACHMENTS)
            return

        attachments = []
        for index, item in enumerate(raw_attachments):
            attachment, error = build_attachment(index, item, kind)
            if error:
                self._reject(400, error)
                return
            attachments.append(attachment)

        # الطريقة القديمة (ملف واحد على مستوى الرسالة) لسه شغالة
        file_path = data.get("file_path")
        if not attachments and file_path not in (None, ""):
            attachment, error = build_attachment(0, {
                "kind": kind if kind in ATTACHMENT_KINDS else "file",
                "file_path": file_path,
                "thumb_path": data.get("thumb_path"),
                "width": data.get("width"),
                "height": data.get("height"),
                "duration": data.get("duration"),
                "mime": data.get("mime"),
                "size": data.get("size"),
            }, kind)
            if error:
                self._reject(400, error)
                return
            attachments.append(attachment)

        if attachments:
            kinds = {item["kind"] for item in attachments}
            if kind not in ATTACHMENT_KINDS:
                kind = attachments[0]["kind"] if len(kinds) == 1 else "file"
        elif kind != "text":
            self._reject(400, "الرسايل من نوع %s لازم يكون معاها ملف" % kind)
            return
        if kind == "text" and not body.strip():
            self._reject(400, "الرسالة النصية فاضية")
            return

        client_id = data.get("client_id")
        if client_id in (None, ""):
            client_id = None
        elif not isinstance(client_id, str) or not CLIENT_ID_RE.match(client_id.strip()):
            self._reject(400, "client_id غير صالح (إنجليزي/أرقام/_ - . : @ وبحد أقصى ١٢٨)")
            return
        else:
            client_id = client_id.strip()

        allowed, wait = rate_check("msg:" + sender)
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
        primary_path = attachments[0]["file_path"] if attachments else None
        with _DB_LOCK:
            conn = db()
            if reply_to is not None:
                parent = conn.execute(
                    "SELECT id, room FROM messages WHERE id = ?", (reply_to,)
                ).fetchone()
                if parent is None:
                    self._reject(400, "الرسالة المردود عليها مش موجودة")
                    return
                if parent["room"] != room:
                    self._reject(400, "الرد لازم يكون على رسالة في نفس الغرفة")
                    return
            try:
                conn.execute("BEGIN IMMEDIATE")
                cursor = conn.execute(
                    """
                    INSERT INTO messages
                        (room, sender, sender_name, kind, body, file_path, created_at,
                         client_id, reply_to, forwarded_from, forwarded_room)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL)
                    """,
                    (room, sender, sender_name, kind, body, primary_path, created_at,
                     client_id, reply_to),
                )
                new_id = cursor.lastrowid
                for item in attachments:
                    conn.execute(
                        """
                        INSERT INTO attachments
                            (message_id, position, kind, file_path, thumb_path, width,
                             height, size, mime, duration, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                        (new_id, item["position"], item["kind"], item["file_path"],
                         item["thumb_path"], item["width"], item["height"], item["size"],
                         item["mime"], item["duration"], created_at),
                    )
                conn.execute("COMMIT")
            except sqlite3.IntegrityError:
                conn.execute("ROLLBACK")
                existing = conn.execute(
                    "SELECT * FROM messages WHERE client_id = ?", (client_id,)
                ).fetchone() if client_id else None
                if existing is None:
                    self._reject(500, "فشل حفظ الرسالة")
                    return
                duplicate = True
                new_id = existing["id"]
                created_at = existing["created_at"]
            except Exception as error:  # noqa: BLE001
                conn.execute("ROLLBACK")
                LOG.warning("حفظ الرسالة فشل: %s", error)
                self._reject(500, "فشل حفظ الرسالة")
                return
            row = conn.execute("SELECT * FROM messages WHERE id = ?", (new_id,)).fetchone()
            message = enrich(conn, [row])[0] if row else None

        if not duplicate:
            LOG.info("رسالة %d في %s من %s (%s، %d مرفق)",
                     new_id, room, sender, kind, len(attachments))
        human_json(self, {
            "ok": True,
            "id": new_id,
            "created_at": created_at,
            "duplicate": duplicate,
            "message": message,
        })

    def _admin_uids(self):
        raw = current_config().get("admin_uids") or []
        if not isinstance(raw, list):
            return set()
        return {str(item) for item in raw if isinstance(item, str) and item}

    def _message_row(self, message_id):
        with _DB_LOCK:
            return db().execute("SELECT * FROM messages WHERE id = ?", (message_id,)).fetchone()

    def handle_msg_edit(self, message_id):
        """PATCH /msg/<id> {body} — صاحب الرسالة بس، ومسموح لو مش ممسوحة."""
        uid = self.uid
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        body = data.get("body")
        if not isinstance(body, str) or not body.strip():
            self._reject(400, "body مطلوب")
            return
        body = body.strip()
        if len(body) > MAX_TEXT:
            self._reject(400, "الرسالة أطول من %d حرف" % MAX_TEXT)
            return
        row = self._message_row(message_id)
        if row is None:
            self._reject(404, "الرسالة مش موجودة")
            return
        if not self._allow_room(row["room"]):
            return
        if row["deleted_at"]:
            self._reject(409, "الرسالة دي اتمسحت")
            return
        if row["sender"] != uid:
            self._reject(403, "تقدر تعدّل رسالتك بس")
            return
        with _DB_LOCK:
            conn = db()
            stamp = bump_message_updated(conn, row["room"], message_id)
            conn.execute("UPDATE messages SET body = ? WHERE id = ?", (body, message_id))
        human_json(self, {"ok": True, "id": str(message_id), "body": body, "updatedAt": stamp})

    def handle_msg_delete(self, message_id):
        """DELETE /msg/<id> — مسح ناعم لصاحب الرسالة (أو uid في admin_uids). idempotent."""
        uid = self.uid
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        row = self._message_row(message_id)
        if row is None:
            self._reject(404, "الرسالة مش موجودة")
            return
        if not self._allow_room(row["room"]):
            return
        if row["deleted_at"]:
            human_json(self, {"ok": True, "id": str(message_id), "deleted": True, "already": True})
            return
        if row["sender"] != uid and uid not in self._admin_uids():
            self._reject(403, "مش مسموح تمسح الرسالة دي")
            return
        stamp = int(time.time() * 1000)
        paths_to_remove = []
        with _DB_LOCK:
            conn = db()
            conn.execute("UPDATE messages SET deleted_at = ?, body = '' WHERE id = ?",
                         (stamp, message_id))
            bump_message_updated(conn, row["room"], message_id)
            _rows = conn.execute(
                "SELECT file_path, thumb_path FROM attachments WHERE message_id = ?",
                (message_id,)).fetchall()
            _cand = []
            for _row in _rows:
                for _key in ("file_path", "thumb_path"):
                    if _row[_key]:
                        _cand.append(_row[_key])
            if row["file_path"]:
                _cand.append(row["file_path"])
            conn.execute("DELETE FROM attachments WHERE message_id = ?", (message_id,))
            for _rel in _cand:
                _still = conn.execute(
                    "SELECT 1 FROM attachments WHERE file_path = ? LIMIT 1",
                    (_rel,)).fetchone()
                if _still is None:
                    paths_to_remove.append(_rel)
        for _rel in paths_to_remove:
            drop_stored_file(_rel)
        human_json(self, {"ok": True, "id": str(message_id), "deleted": True})

    def handle_report(self, query):
        """POST /report {room,message_id,reason} — بلاغ عن رسالة، بحد ١٠ في الساعة."""
        uid = self.uid
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        room = self._clean_id(data.get("room"))
        if room is None:
            self._reject(400, "room مطلوب")
            return
        message_id = int_or_none(data.get("message_id"))
        if not message_id:
            self._reject(400, "message_id لازم يكون رقم رسالة صحيح")
            return
        reason = data.get("reason") or ""
        if not isinstance(reason, str):
            self._reject(400, "reason لازم نص")
            return
        reason = " ".join(reason.split())[:200]
        if not self._allow_room(room):
            return
        allowed, wait = rate_check("report:" + uid, REPORT_COUNT, 3600)
        if not allowed:
            self._reject(429, "بلاغات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return
        with _DB_LOCK:
            conn = db()
            target = conn.execute("SELECT room FROM messages WHERE id = ?", (message_id,)).fetchone()
            if target is None or target["room"] != room:
                self._reject(404, "الرسالة مش موجودة في الغرفة دي")
                return
            conn.execute(
                "INSERT INTO reports (room, message_id, reporter, reason, created_at)"
                " VALUES (?,?,?,?,?)", (room, message_id, uid, reason, int(time.time())))
        LOG.info("report room=%s message=%s by=%s", room, message_id, uid[:8])
        human_json(self, {"ok": True})

    def handle_progress_get(self, module):
        """GET /progress/<module> — تقدّم المستخدم نفسه (uid من التوكن)."""
        uid = self.uid
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        with _DB_LOCK:
            row = db().execute(
                "SELECT body, updated_at FROM progress WHERE uid = ? AND module = ?",
                (uid, module)).fetchone()
        profile = None
        updated = 0
        if row is not None:
            updated = int(row["updated_at"] or 0)
            try:
                profile = json.loads(row["body"]) if row["body"] else None
            except (TypeError, ValueError):
                profile = None
        human_json(self, {"ok": True, "module": module, "profile": profile, "updatedAt": updated})

    def handle_progress_put(self, module):
        """PUT /progress/<module> {profile:{...}} — كتابة تقدّم المستخدم نفسه."""
        uid = self.uid
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        profile = data.get("profile")
        if not isinstance(profile, dict):
            self._reject(400, "profile لازم يكون object")
            return
        try:
            text = json.dumps(profile, ensure_ascii=False)
        except (TypeError, ValueError):
            self._reject(400, "profile مش JSON صالح")
            return
        if len(text.encode("utf-8")) > MAX_PROGRESS_BYTES:
            self._reject(400, "profile أكبر من ٦٤ كيلو")
            return
        stamp = int(time.time() * 1000)
        with _DB_LOCK:
            db().execute(
                "INSERT INTO progress (uid, module, body, updated_at) VALUES (?,?,?,?)"
                " ON CONFLICT(uid, module) DO UPDATE SET body = excluded.body,"
                " updated_at = excluded.updated_at",
                (uid, module, text, stamp))
        human_json(self, {"ok": True, "module": module, "updatedAt": stamp})

    def handle_react(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        sender = self.uid if self.uid is not None else self._clean_id(data.get("sender"))
        if sender is None:
            self._reject(400, "sender مطلوب")
            return
        message_id = int_or_none(data.get("message_id"))
        if not message_id:
            self._reject(400, "message_id لازم يكون رقم رسالة صحيح")
            return
        emoji = data.get("emoji")
        if emoji is None:
            emoji = ""
        if not isinstance(emoji, str):
            self._reject(400, "emoji لازم نص")
            return
        emoji = emoji.strip()
        if len(emoji) > MAX_EMOJI:
            self._reject(400, "الإيموجي طويل أوي")
            return
        if any(ord(char) < 32 for char in emoji):
            self._reject(400, "الإيموجي فيه حروف غير مسموحة")
            return

        allowed, wait = rate_check("react:" + sender, REACT_COUNT)
        if not allowed:
            self._reject(429, "رياكشنات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return

        with _DB_LOCK:
            target = db().execute("SELECT room FROM messages WHERE id = ?", (message_id,)).fetchone()
        if target is None:
            self._reject(404, "الرسالة مش موجودة")
            return
        if not self._allow_room(target["room"]):
            return

        with _DB_LOCK:
            conn = db()
            existing = conn.execute(
                "SELECT emoji FROM reactions WHERE message_id = ? AND sender = ?",
                (message_id, sender),
            ).fetchone()
            removed = False
            if not emoji or (existing and existing["emoji"] == emoji):
                conn.execute(
                    "DELETE FROM reactions WHERE message_id = ? AND sender = ?",
                    (message_id, sender),
                )
                removed = True
            else:
                conn.execute(
                    """
                    INSERT INTO reactions (message_id, sender, emoji, created_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(message_id, sender) DO UPDATE SET
                        emoji = excluded.emoji, created_at = excluded.created_at
                    """,
                    (message_id, sender, emoji, int(time.time() * 1000)),
                )
            reactions = reactions_for(conn, [message_id], sender)[message_id]

        human_json(self, {
            "ok": True,
            "message_id": message_id,
            "removed": removed,
            "my_reaction": None if removed else emoji,
            "reactions": reactions,
        })

    def handle_forward(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        room = self._clean_id(data.get("room"))
        sender = self.uid if self.uid is not None else self._clean_id(data.get("sender"))
        if room is None or sender is None:
            self._reject(400, "room و sender مطلوبين")
            return
        if not self._allow_room(room):
            return
        sender_name = data.get("sender_name") or ""
        if not isinstance(sender_name, str):
            self._reject(400, "sender_name لازم نص")
            return
        sender_name = " ".join(sender_name.split())[:MAX_SENDER_NAME]
        message_id = int_or_none(data.get("message_id"))
        if not message_id:
            self._reject(400, "message_id لازم يكون رقم رسالة صحيح")
            return
        client_id = data.get("client_id")
        if client_id in (None, ""):
            client_id = None
        elif not isinstance(client_id, str) or not CLIENT_ID_RE.match(client_id.strip()):
            self._reject(400, "client_id غير صالح")
            return
        else:
            client_id = client_id.strip()

        allowed, wait = rate_check("msg:" + sender)
        if not allowed:
            self._reject(429, "بعّتت كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return

        created_at = int(time.time() * 1000)
        with _DB_LOCK:
            source = db().execute("SELECT * FROM messages WHERE id = ?", (message_id,)).fetchone()
        if source is None:
            self._reject(404, "الرسالة الأصلية مش موجودة")
            return
        if not self._allow_room(source["room"]):
            return

        with _DB_LOCK:
            conn = db()
            if client_id:
                existing = conn.execute(
                    "SELECT * FROM messages WHERE client_id = ?", (client_id,)
                ).fetchone()
                if existing is not None:
                    message = enrich(conn, [existing])[0]
                    human_json(self, {"ok": True, "id": existing["id"],
                                      "created_at": existing["created_at"],
                                      "duplicate": True, "message": message})
                    return
            try:
                conn.execute("BEGIN IMMEDIATE")
                cursor = conn.execute(
                    """
                    INSERT INTO messages
                        (room, sender, sender_name, kind, body, file_path, created_at,
                         client_id, reply_to, forwarded_from, forwarded_room)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, ?)
                    """,
                    (room, sender, sender_name, source["kind"], source["body"],
                     source["file_path"], created_at, client_id, source["id"], source["room"]),
                )
                new_id = cursor.lastrowid
                conn.execute(
                    """
                    INSERT INTO attachments
                        (message_id, position, kind, file_path, thumb_path, width, height,
                         size, mime, duration, created_at)
                    SELECT ?, position, kind, file_path, thumb_path, width, height,
                           size, mime, duration, ?
                    FROM attachments WHERE message_id = ? ORDER BY position, id
                    """,
                    (new_id, created_at, source["id"]),
                )
                conn.execute("COMMIT")
            except Exception as error:  # noqa: BLE001
                conn.execute("ROLLBACK")
                LOG.warning("تحويل فشل: %s", error)
                self._reject(500, "التحويل فشل")
                return
            row = conn.execute("SELECT * FROM messages WHERE id = ?", (new_id,)).fetchone()
            message = enrich(conn, [row])[0]

        LOG.info("تحويل %d → %d في %s", message_id, new_id, room)
        human_json(self, {"ok": True, "id": new_id, "created_at": created_at,
                          "duplicate": False, "message": message})

    # ---------- الربط بتليجرام + جدول المذاكرة ----------
    def _internal_ok(self):
        supplied = self.headers.get("X-Internal", "")
        return bool(supplied) and hmac.compare_digest(supplied, internal_secret())

    def _uid_from(self, data):
        if self.uid is not None:
            return self.uid
        return self._clean_id(data.get("sender")) if isinstance(data, dict) else None

    def handle_link_code(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        uid = self._uid_from(data)
        if uid is None:
            self._reject(400, "sender مطلوب")
            return
        allowed, wait = rate_check("link:" + uid, 10)
        if not allowed:
            self._reject(429, "طلبات ربط كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return
        now = int(time.time())
        code = None
        with _DB_LOCK:
            conn = db()
            conn.execute("DELETE FROM link_codes WHERE expires_at < ?", (now - 86400,))
            for _ in range(6):
                candidate = new_code()
                try:
                    conn.execute(
                        "INSERT INTO link_codes (code, uid, created_at, expires_at, used, attempts)"
                        " VALUES (?, ?, ?, ?, 0, 0)",
                        (candidate, uid, now, now + CODE_TTL),
                    )
                    code = candidate
                    break
                except sqlite3.IntegrityError:
                    continue
        if code is None:
            self._reject(500, "مش قادر أولّد كود")
            return
        human_json(self, {"ok": True, "code": code, "deep_link": deep_link(code),
                          "expires_in": CODE_TTL, "bot_username": str(current_config().get("bot_username") or "")})

    def handle_link_status(self, query):
        """GET /link/status — هل الحساب ده مربوط بتليجرام؟ (بيانات صاحبه بس)"""
        if self.uid is None:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        allowed, wait = rate_check("linkstatus:" + self.uid, 60)
        if not allowed:
            self._reject(429, "طلبات كتير — استنى %d ثانية" % wait, extra={"retry_after": wait})
            return
        row = db().execute(
            "SELECT chat_id, phone, linked_at FROM telegram_links WHERE uid = ?", (self.uid,)).fetchone()
        if row is None:
            human_json(self, {"ok": True, "linked": False})
            return
        human_json(self, {
            "ok": True,
            "linked": True,
            "chat_id": row["chat_id"],
            "linked_at": row["linked_at"],
            "phone": row["phone"] or None,
        })

    def handle_link_claim(self, query):
        if not self._internal_ok():
            self._reject(401, "محتاج السر الداخلي")
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        raw_code = data.get("code")
        code = raw_code.strip().upper() if isinstance(raw_code, str) else ""
        if not code:
            self._reject(400, "code مطلوب")
            return
        chat_id = chat_id_or_none(data.get("chat_id"))
        if not chat_id:
            self._reject(400, "chat_id لازم رقم")
            return
        if not (len(code) == CODE_LENGTH and code.isalnum()):
            self._reject(400, "الكود لازم %d حروف أو أرقام — ابعت الكود اللي ظهر في التطبيق زي ما هو"
                         % CODE_LENGTH)
            return
        phone = data.get("phone")
        phone = phone.strip()[:32] if isinstance(phone, str) and phone.strip() else None
        now = int(time.time())
        with _DB_LOCK:
            conn = db()
            row = conn.execute("SELECT * FROM link_codes WHERE code = ?", (code,)).fetchone()
            if row is None:
                self._reject(404, "الكود مش موجود")
                return
            if row["used"]:
                self._reject(409, "الكود مستخدم قبل كده")
                return
            if row["expires_at"] <= now:
                self._reject(400, "الكود انتهى — اطلب كود جديد من التطبيق")
                return
            if row["attempts"] >= CODE_MAX_ATTEMPTS:
                self._reject(429, "محاولات كتير على الكود ده")
                return
            conn.execute("UPDATE link_codes SET attempts = attempts + 1 WHERE code = ?", (code,))
            conn.execute("DELETE FROM telegram_links WHERE chat_id = ? AND uid <> ?", (chat_id, row["uid"]))
            conn.execute(
                """
                INSERT INTO telegram_links (uid, chat_id, phone, linked_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(uid) DO UPDATE SET
                    chat_id = excluded.chat_id,
                    phone = COALESCE(excluded.phone, telegram_links.phone),
                    linked_at = excluded.linked_at
                """,
                (row["uid"], chat_id, phone, now),
            )
            conn.execute("UPDATE link_codes SET used = 1 WHERE code = ?", (code,))
        LOG.info("ربط تليجرام: uid=%s chat=%s", row["uid"], chat_id)
        human_json(self, {"ok": True, "uid": row["uid"], "chat_id": chat_id})

    def handle_link_lookup(self, query):
        if not self._internal_ok():
            self._reject(401, "محتاج السر الداخلي")
            return
        chat_id = chat_id_or_none(query.get("chat_id", [""])[0])
        if not chat_id:
            self._reject(400, "chat_id مطلوب")
            return
        with _DB_LOCK:
            row = db().execute(
                "SELECT uid, phone, linked_at FROM telegram_links WHERE chat_id = ?", (chat_id,)
            ).fetchone()
        if row is None:
            human_json(self, {"ok": True, "uid": None})
            return
        human_json(self, {"ok": True, "uid": row["uid"], "phone": row["phone"],
                          "linked_at": row["linked_at"]})

    def handle_schedule_put(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        uid = self._uid_from(data)
        if uid is None:
            self._reject(400, "sender مطلوب")
            return
        raw = data.get("sessions")
        if not isinstance(raw, list):
            self._reject(400, "sessions لازم قايمة")
            return
        if len(raw) > MAX_SESSIONS:
            self._reject(400, "أقصى %d جلسة في الجدول" % MAX_SESSIONS)
            return
        sessions = []
        for index, item in enumerate(raw):
            if not isinstance(item, dict):
                self._reject(400, "كل جلسة لازم تكون object")
                return
            day = int_or_none(item.get("day"))
            if not day or day < 1 or day > 7:
                self._reject(400, "day لازم ١..٧ (١=السبت)")
                return
            start = item.get("start")
            end = item.get("end")
            if not isinstance(start, str) or not TIME_RE.match(start.strip()):
                self._reject(400, "start لازم يكون HH:MM")
                return
            if not isinstance(end, str) or not TIME_RE.match(end.strip()):
                self._reject(400, "end لازم يكون HH:MM")
                return
            subject = item.get("subject")
            if not isinstance(subject, str) or not subject.strip():
                self._reject(400, "subject مطلوب")
                return
            sessions.append({
                "day": day,
                "subject": " ".join(subject.split())[:60],
                "start": start.strip(),
                "end": end.strip(),
                "note": " ".join(str(item.get("note") or "").split())[:120],
                "room": " ".join(str(item.get("room") or "").split())[:120],
            })
        allowed, wait = rate_check("sched:" + uid, 30)
        if not allowed:
            self._reject(429, "تحديثات كتير للجدول — استنى %d ثانية" % wait)
            return
        now = int(time.time() * 1000)
        payload = json.dumps(sessions, ensure_ascii=False)
        with _DB_LOCK:
            conn = db()
            conn.execute(
                """
                INSERT INTO schedules (uid, payload, updated_at) VALUES (?, ?, ?)
                ON CONFLICT(uid) DO UPDATE SET payload = excluded.payload, updated_at = excluded.updated_at
                """,
                (uid, payload, now),
            )
        human_json(self, {"ok": True, "count": len(sessions), "updated_at": now})

    def handle_schedule_get(self, query):
        if not self._internal_ok():
            self._reject(401, "محتاج السر الداخلي")
            return
        uid = self._clean_id(query.get("uid", [""])[0])
        if uid is None:
            self._reject(400, "uid مطلوب")
            return
        with _DB_LOCK:
            row = db().execute(
                "SELECT payload, updated_at FROM schedules WHERE uid = ?", (uid,)
            ).fetchone()
        data = schedule_dict(row)
        human_json(self, {"ok": True, "uid": uid, "sessions": data["sessions"],
                          "updated_at": data["updated_at"]})

    # ---------- الواجبات والامتحانات والساعات ----------
    def handle_study_put(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        uid = self._uid_from(data)
        if uid is None:
            self._reject(400, "sender مطلوب")
            return
        allowed, wait = rate_check("study:" + uid, 30)
        if not allowed:
            self._reject(429, "تحديثات كتير — استنى %d ثانية" % wait)
            return

        subjects = data.get("subjects") or []
        tasks = data.get("tasks") or []
        exams = data.get("exams") or []
        sessions = data.get("sessions") or data.get("pomodoro") or []
        for name, value, limit in (("subjects", subjects, MAX_STUDY_SUBJECTS),
                                   ("tasks", tasks, MAX_STUDY_TASKS),
                                   ("exams", exams, MAX_STUDY_EXAMS),
                                   ("sessions", sessions, MAX_STUDY_SESSIONS)):
            if not isinstance(value, list):
                self._reject(400, "%s لازم قايمة" % name)
                return
            if len(value) > limit:
                self._reject(400, "أقصى %d عنصر في %s" % (limit, name))
                return

        now = int(time.time() * 1000)
        clean_subjects, clean_tasks, clean_exams, clean_sessions = [], [], [], []
        for item in subjects:
            if not isinstance(item, dict):
                self._reject(400, "كل مادة لازم تكون object")
                return
            subject_id = self._clean_id(item.get("id") or item.get("subject_id"))
            if subject_id is None:
                self._reject(400, "id المادة مطلوب")
                return
            clean_subjects.append((
                uid, subject_id, " ".join(str(item.get("name") or "").split())[:80],
                max(0.0, min(80.0, float_or_zero(item.get("target_weekly_hours")))), now))
        for item in tasks:
            if not isinstance(item, dict):
                self._reject(400, "كل واجب لازم يكون object")
                return
            task_id = self._clean_id(item.get("id") or item.get("task_id"))
            if task_id is None:
                self._reject(400, "id الواجب مطلوب")
                return
            clean_tasks.append((
                uid, task_id, self._clean_id(item.get("subject_id")),
                " ".join(str(item.get("title") or "").split())[:200],
                ms_or_none(item.get("due_at")), str(item.get("priority") or "")[:16] or None,
                1 if item.get("done") or item.get("completed") else 0, now))
        for item in exams:
            if not isinstance(item, dict):
                self._reject(400, "كل امتحان لازم يكون object")
                return
            exam_id = self._clean_id(item.get("id") or item.get("exam_id"))
            if exam_id is None:
                self._reject(400, "id الامتحان مطلوب")
                return
            clean_exams.append((
                uid, exam_id, self._clean_id(item.get("subject_id")),
                " ".join(str(item.get("title") or "").split())[:120],
                ms_or_none(item.get("at") or item.get("at_ms")),
                " ".join(str(item.get("location") or "").split())[:80] or None,
                max(0, int_or_none(item.get("total_topics")) or 0),
                max(0, int_or_none(item.get("studied_topics")) or 0), now))
        for item in sessions:
            if not isinstance(item, dict):
                self._reject(400, "كل جلسة لازم تكون object")
                return
            minutes = int_or_none(item.get("minutes") or item.get("duration_minutes"))
            if not minutes or minutes < 1 or minutes > 600:
                self._reject(400, "minutes لازم ١..٦٠٠")
                return
            started = ms_or_none(item.get("started_at") or item.get("at")) or now
            subject_id = self._clean_id(item.get("subject_id")) or ""
            key = str(item.get("key") or "%s:%s:%s" % (started, subject_id, minutes))[:120]
            clean_sessions.append((uid, key, subject_id or None, minutes, started, "app", now))

        with _DB_LOCK:
            conn = db()
            conn.execute("BEGIN IMMEDIATE")
            try:
                conn.execute("DELETE FROM study_subjects WHERE uid = ?", (uid,))
                conn.executemany(
                    "INSERT INTO study_subjects (uid, subject_id, name, target_weekly_hours, updated_at)"
                    " VALUES (?, ?, ?, ?, ?)", clean_subjects)
                conn.execute("DELETE FROM study_tasks WHERE uid = ?", (uid,))
                conn.executemany(
                    "INSERT INTO study_tasks (uid, task_id, subject_id, title, due_at, priority, done,"
                    " updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)", clean_tasks)
                conn.execute("DELETE FROM study_exams WHERE uid = ?", (uid,))
                conn.executemany(
                    "INSERT INTO study_exams (uid, exam_id, subject_id, title, at_ms, location,"
                    " total_topics, studied_topics, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    clean_exams)
                conn.executemany(
                    "INSERT OR IGNORE INTO study_sessions (uid, session_key, subject_id, minutes,"
                    " started_at, source, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)", clean_sessions)
                conn.execute("COMMIT")
            except Exception:
                conn.execute("ROLLBACK")
                raise
        human_json(self, {"ok": True, "subjects": len(clean_subjects), "tasks": len(clean_tasks),
                          "exams": len(clean_exams), "sessions": len(clean_sessions),
                          "updated_at": now})

    def handle_study_session(self, query):
        internal = self._internal_ok()
        if not internal and not self._auth(query):
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        uid = self._uid_from(data) or self._clean_id(data.get("uid"))
        if uid is None:
            self._reject(400, "sender/uid مطلوب")
            return
        minutes = int_or_none(data.get("minutes"))
        if not minutes or minutes < 1 or minutes > 600:
            self._reject(400, "minutes لازم ١..٦٠٠")
            return
        started = ms_or_none(data.get("started_at")) or int(time.time() * 1000)
        subject_id = self._clean_id(data.get("subject_id")) or ""
        key = str(data.get("key") or "%s:%s:%s" % (started, subject_id, minutes))[:120]
        source = "bot" if internal else "app"
        now = int(time.time() * 1000)
        with _DB_LOCK:
            cursor = db().execute(
                "INSERT OR IGNORE INTO study_sessions (uid, session_key, subject_id, minutes,"
                " started_at, source, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                (uid, key, subject_id or None, minutes, started, source, now))
            inserted = cursor.rowcount > 0
        human_json(self, {"ok": True, "inserted": inserted, "key": key, "source": source})

    def handle_study_get(self, query):
        if not self._internal_ok():
            self._reject(401, "محتاج السر الداخلي")
            return
        uid = self._clean_id(query.get("uid", [""])[0])
        if uid is None:
            self._reject(400, "uid مطلوب")
            return
        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            subjects = [dict(row) for row in conn.execute(
                "SELECT subject_id, name, target_weekly_hours FROM study_subjects WHERE uid = ?"
                " ORDER BY subject_id", (uid,)).fetchall()]
            tasks = [dict(row) for row in conn.execute(
                "SELECT task_id, subject_id, title, due_at, priority, done FROM study_tasks"
                " WHERE uid = ? AND done = 0 ORDER BY (due_at IS NULL), due_at LIMIT 200",
                (uid,)).fetchall()]
            exams = [dict(row) for row in conn.execute(
                "SELECT exam_id, subject_id, title, at_ms, location, total_topics, studied_topics"
                " FROM study_exams WHERE uid = ? AND (at_ms IS NULL OR at_ms >= ?)"
                " ORDER BY (at_ms IS NULL), at_ms LIMIT 50", (uid, now - 3 * 86400000)).fetchall()]
            today = study_totals(conn, uid, day_start_ms())
            week = study_totals(conn, uid, week_start_ms())
            recent = [dict(row) for row in conn.execute(
                "SELECT subject_id, minutes, started_at, source FROM study_sessions"
                " WHERE uid = ? ORDER BY started_at DESC LIMIT 20", (uid,)).fetchall()]
        human_json(self, {"ok": True, "uid": uid, "now": now,
                          "week_start": week_start_ms(), "day_start": day_start_ms(),
                          "subjects": subjects, "tasks": tasks, "exams": exams,
                          "today": today, "week": week, "recent": recent})

    # ---------- المكالمات ----------
    def _wait_slot(self):
        """بيحدد عدد الطلبات الممسوكة في نفس الوقت (كل واحد thread)."""
        with _WAITERS_LOCK:
            if _WAITERS["count"] >= MAX_WAITERS:
                return False
            _WAITERS["count"] += 1
            return True

    def _wait_release(self):
        with _WAITERS_LOCK:
            if _WAITERS["count"] > 0:
                _WAITERS["count"] -= 1

    def _call_party(self, data, key="sender"):
        if self.uid is not None:
            return self.uid
        return self._clean_id(data.get(key)) if isinstance(data, dict) else None

    def handle_room_start(self, query):
        """POST /call/room/start — يرن على كل أعضاء الدفعة (ميش: كل واحد بيتصل بكل واحد)."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        room = self._clean_id(data.get("room"))
        host = self._call_party(data)
        if room is None or host is None:
            self._reject(400, "room و sender مطلوبين")
            return
        if not self._allow_room(room):
            return
        client_id = data.get("client_id")
        if client_id in (None, ""):
            client_id = None
        elif not isinstance(client_id, str) or not CLIENT_ID_RE.match(client_id.strip()):
            self._reject(400, "client_id غير صالح")
            return
        else:
            client_id = client_id.strip()

        allowed, wait = rate_check("room:" + host, 6)
        if not allowed:
            self._reject(429, "مكالمات جماعية كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return

        invited = []
        raw_members = data.get("members")
        if isinstance(raw_members, list):
            for item in raw_members[:20]:
                uid = self._clean_id(item)
                if uid and uid != host and uid not in invited:
                    invited.append(uid)
        if not invited:
            uids, _err = cohort_member_uids(room)
            invited = [uid for uid in uids if uid and uid != host]
        invited = invited[:ROOM_MAX_PARTICIPANTS - 1]
        if not invited:
            self._reject(409, "مفيش أعضاء تانيين في الدفعة")
            return

        now = int(time.time() * 1000)
        ringing = []
        with _DB_LOCK:
            conn = db()
            expire_room_calls(conn, now)
            if client_id:
                existing = conn.execute("SELECT * FROM room_calls WHERE client_id = ?",
                                        (client_id,)).fetchone()
                if existing is not None:
                    row, rows = room_call_state(conn, existing["id"], now)
                    human_json(self, {"ok": True, "call_id": existing["id"], "duplicate": True,
                                      "call": room_call_dict(row),
                                      "members": room_members_named(rows)})
                    return
            live = conn.execute(
                "SELECT * FROM room_calls WHERE room = ? AND state IN ('RINGING','ACTIVE')"
                " ORDER BY id DESC LIMIT 1", (room,)).fetchone()
            if live is not None:
                if live["host"] == host:
                    row, rows = room_call_state(conn, live["id"], now)
                    human_json(self, {"ok": True, "call_id": live["id"], "duplicate": True,
                                      "call": room_call_dict(row),
                                      "members": room_members_named(rows)})
                    return
                self._reject(409, "فيه مكالمة جماعية شغالة في الدفعة",
                             extra={"busy": True, "call_id": live["id"]})
                return
            busy_uids = set()
            for row in conn.execute(
                    "SELECT caller, callee FROM calls WHERE state IN ('RINGING','ACTIVE')").fetchall():
                busy_uids.add(row["caller"])
                busy_uids.add(row["callee"])
            if host in busy_uids:
                self._reject(409, "انت في مكالمة تانية", extra={"busy": True})
                return
            try:
                conn.execute("BEGIN IMMEDIATE")
                cursor = conn.execute(
                    "INSERT INTO room_calls (room, host, state, created_at, client_id)"
                    " VALUES (?, ?, 'RINGING', ?, ?)", (room, host, now, client_id))
                call_id = cursor.lastrowid
                conn.execute(
                    "INSERT INTO room_members (call_id, uid, state, joined_at)"
                    " VALUES (?, ?, 'JOINED', ?)", (call_id, host, now))
                for uid in invited:
                    state = "BUSY" if uid in busy_uids else "INVITED"
                    conn.execute("INSERT INTO room_members (call_id, uid, state) VALUES (?,?,?)",
                                 (call_id, uid, state))
                    if state == "INVITED":
                        ringing.append(uid)
                conn.execute("COMMIT")
            except Exception as error:  # noqa: BLE001
                conn.execute("ROLLBACK")
                LOG.warning("بدء مكالمة جماعية فشل: %s", error)
                self._reject(500, "فشل بدء المكالمة الجماعية")
                return
            row, rows = room_call_state(conn, call_id, now)
        members = room_members_named(rows)
        LOG.info("مكالمة جماعية %d في %s: %s → %d مدعو (%d مشغول)",
                 call_id, room, host, len(ringing), len(invited) - len(ringing))
        human_json(self, {"ok": True, "call_id": call_id, "duplicate": False,
                          "call": room_call_dict(row), "members": members,
                          "ringing": ringing})
        if ringing:
            count = len(members)
            for uid in ringing:
                threading.Thread(target=notify_room_ring,
                                 args=(uid, host, call_id, room, count), daemon=True).start()

    def handle_room_join(self, query):
        """POST /call/room/join — المدعو ينضم؛ أول اتنين ينضموا يخلوا المكالمة ACTIVE."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        call_id = int_or_none(data.get("call_id"))
        me = self._call_party(data)
        if not call_id or me is None:
            self._reject(400, "call_id و sender مطلوبين")
            return
        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            row, rows = room_call_state(conn, call_id, now)
            if row is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            mine = conn.execute("SELECT * FROM room_members WHERE call_id = ? AND uid = ?",
                                (call_id, me)).fetchone()
            if mine is None:
                self._reject(403, "مش مدعو للمكالمة دي")
                return
            if row["state"] != "ENDED" and mine["state"] in ("INVITED", "BUSY"):
                conn.execute(
                    "UPDATE room_members SET state = 'JOINED', joined_at = ?, left_at = NULL"
                    " WHERE call_id = ? AND uid = ?", (now, call_id, me))
                if room_joined_count(conn, call_id) >= 2:
                    conn.execute(
                        "UPDATE room_calls SET state = 'ACTIVE'"
                        " WHERE id = ? AND state = 'RINGING'", (call_id,))
            row, rows = room_call_state(conn, call_id, now)
        human_json(self, {"ok": True, "closed": row["state"] == "ENDED",
                          "call": room_call_dict(row), "members": room_members_named(rows)})

    def handle_room_signal(self, query):
        """POST /call/room/signal — إشارة موجّهة لشخص واحد (offer/answer/ice/hangup/…)."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        call_id = int_or_none(data.get("call_id"))
        me = self._call_party(data)
        target = self._clean_id(data.get("target"))
        raw_type = data.get("type")
        kind = raw_type.strip().lower() if isinstance(raw_type, str) else ""
        if not call_id or me is None or target is None:
            self._reject(400, "call_id و sender و target مطلوبين")
            return
        if kind not in CALL_TYPES:
            self._reject(400, "type لازم يكون واحد من: " + ", ".join(CALL_TYPES))
            return
        if target == me:
            self._reject(400, "مينفعش تبعت إشارة لنفسك")
            return
        payload = data.get("payload")
        payload_text = None
        if payload is not None:
            try:
                payload_text = json.dumps(payload, ensure_ascii=False)
            except (TypeError, ValueError):
                self._reject(400, "payload مش JSON صالح")
                return
            if len(payload_text) > 32 * 1024:
                self._reject(400, "payload أكبر من 32 كيلو")
                return
        allowed, wait = rate_check("rsig:" + me, 400)
        if not allowed:
            self._reject(429, "إشارات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return
        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            row, _rows = room_call_state(conn, call_id, now)
            if row is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            if row["state"] == "ENDED":
                human_json(self, {"ok": True, "closed": True, "signal_id": None})
                return
            mine = conn.execute("SELECT * FROM room_members WHERE call_id = ? AND uid = ?",
                                (call_id, me)).fetchone()
            if mine is None or mine["state"] != "JOINED":
                self._reject(403, "مش في المكالمة")
                return
            theirs = conn.execute("SELECT * FROM room_members WHERE call_id = ? AND uid = ?",
                                  (call_id, target)).fetchone()
            if theirs is None:
                self._reject(404, "الطرف التاني مش في المكالمة")
                return
            cursor = conn.execute(
                "INSERT INTO room_signals (call_id, sender, target, type, payload, created_at)"
                " VALUES (?, ?, ?, ?, ?, ?)", (call_id, me, target, kind, payload_text, now))
            signal_id = cursor.lastrowid
        human_json(self, {"ok": True, "closed": False, "signal_id": signal_id})

    def handle_room_poll(self, query):
        """GET /call/room/poll — long-poll: إشاراتي أنا + قايمة الأعضاء + حالة المكالمة."""
        call_id, error = self._int_param(query, "call_id", None)
        if error or not call_id:
            self._reject(400, "call_id مطلوب")
            return
        since_id, error = self._int_param(query, "since_id", 0)
        if error:
            self._reject(400, error)
            return
        wait, error = self._int_param(query, "wait", CALL_WAIT_DEFAULT)
        if error:
            self._reject(400, error)
            return
        wait = max(0, min(wait, CALL_WAIT_MAX))
        me = self.uid if self.uid is not None else self._clean_id(query.get("sender", [""])[0])
        if me is None:
            self._reject(400, "sender مطلوب")
            return
        _wait_slot_held = self._wait_slot()
        if not _wait_slot_held:
            wait = 0
        try:
            deadline = time.time() + wait
            row = None
            rows = []
            signals = []
            while True:
                with _DB_LOCK:
                    conn = db()
                    row, rows = room_call_state(conn, call_id, int(time.time() * 1000))
                    if row is None:
                        self._reject(404, "المكالمة مش موجودة")
                        return
                    signals = conn.execute(
                        "SELECT * FROM room_signals WHERE call_id = ? AND target = ? AND id > ?"
                        " ORDER BY id ASC LIMIT 50", (call_id, me, since_id)).fetchall()
                if signals or row["state"] == "ENDED" or time.time() >= deadline:
                    break
                time.sleep(CALL_POLL_STEP)
        finally:
            if _wait_slot_held:
                self._wait_release()

        items = []
        for signal in signals:
            try:
                body = json.loads(signal["payload"]) if signal["payload"] else None
            except (TypeError, ValueError):
                body = None
            items.append({
                "id": signal["id"], "sender": signal["sender"], "type": signal["type"],
                "payload": body, "created_at": signal["created_at"],
            })
        human_json(self, {"ok": True, "closed": row["state"] == "ENDED",
                          "call": room_call_dict(row), "members": room_members_named(rows),
                          "signals": items,
                          "last_id": items[-1]["id"] if items else since_id})

    def handle_room_leave(self, query):
        """POST /call/room/leave — الخروج؛ لو المايسترو خرج أو فضل واحد بس، المكالمة تخلص للكل."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        call_id = int_or_none(data.get("call_id"))
        me = self._call_party(data)
        if not call_id or me is None:
            self._reject(400, "call_id و sender مطلوبين")
            return
        now = int(time.time() * 1000)
        ended = False
        reason = ""
        notify = []
        with _DB_LOCK:
            conn = db()
            row, rows = room_call_state(conn, call_id, now)
            if row is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            mine = conn.execute("SELECT * FROM room_members WHERE call_id = ? AND uid = ?",
                                (call_id, me)).fetchone()
            if mine is None:
                self._reject(403, "مش مدعو للمكالمة دي")
                return
            if row["state"] != "ENDED" and mine["state"] != "LEFT":
                conn.execute(
                    "UPDATE room_members SET state = 'LEFT', left_at = ?"
                    " WHERE call_id = ? AND uid = ?", (now, call_id, me))
                if me == row["host"]:
                    ended, reason = True, "host_left"
                elif room_joined_count(conn, call_id) < 2:
                    ended, reason = True, "left"
                if ended:
                    conn.execute(
                        "UPDATE room_calls SET state = 'ENDED', ended_at = ?, ended_reason = ?"
                        " WHERE id = ?", (now, reason, call_id))
                    notify = [item["uid"] for item in
                              conn.execute("SELECT uid FROM room_members WHERE call_id = ?"
                                           " AND state IN ('INVITED','JOINED','BUSY')"
                                           " AND uid <> ?", (call_id, me)).fetchall()]
            row, rows = room_call_state(conn, call_id, now)
        human_json(self, {"ok": True, "closed": row["state"] == "ENDED",
                          "call": room_call_dict(row), "members": room_members_named(rows)})
        if ended and notify:
            threading.Thread(target=notify_room_end,
                             args=(notify, call_id, reason), daemon=True).start()

    # ---------- مكالمة قاعة التحديات (study room) — إضافة بحتة ----------
    # نفس جداول room_calls / room_members / room_signals، بس المفتاح
    # "sr:<code>" والتصريح من study_room_members. مسار الدفعات ما بيتلمسش،
    # ومفيش أي تعديل على /call/room/*.

    def _sr_code_for_call(self, conn, call_id):
        """كود القاعة من صف المكالمة — None لو دي مش مكالمة قاعة."""
        row = conn.execute("SELECT room FROM room_calls WHERE id = ?", (call_id,)).fetchone()
        if row is None:
            return None
        room = str(row["room"] or "")
        return room[3:] if room.startswith("sr:") else None

    def _sr_member(self, conn, code, uid):
        """(صف القاعة، عضو؟) — العضو يعني مالك القاعة أو داخل فيها والقاعة مفتوحة."""
        if not code or not uid:
            return None, False
        row = conn.execute("SELECT * FROM study_rooms WHERE code = ?",
                           (str(code).strip(),)).fetchone()
        if row is None:
            return None, False
        if row["status"] != "OPEN":
            return row, False
        if row["owner_uid"] == uid:
            return row, True
        mine = conn.execute(
            "SELECT 1 FROM study_room_members WHERE room_id = ? AND uid = ? AND left_at IS NULL",
            (row["id"], uid)).fetchone()
        return row, mine is not None

    def _sr_room_uids(self, conn, room_row):
        """أعضاء القاعة الحاليين (المالك الأول) بحد أقصى ROOM_MAX_PARTICIPANTS."""
        uids = [item["uid"] for item in conn.execute(
            "SELECT uid FROM study_room_members WHERE room_id = ? AND left_at IS NULL"
            " ORDER BY joined_at ASC", (room_row["id"],)).fetchall()]
        owner = room_row["owner_uid"] or ""
        if owner and owner not in uids:
            uids.insert(0, owner)
        return [uid for uid in uids if uid][:ROOM_MAX_PARTICIPANTS]

    def _sr_refresh_ring(self, conn, call_id, now):
        """قاعة مستنية حد تاني: بنمدد نافذة الرنين عشان ما تتقفلش وهي شغالة."""
        conn.execute(
            "UPDATE room_calls SET created_at = ?"
            " WHERE id = ? AND room LIKE 'sr:%' AND state = 'RINGING'", (now, call_id))

    def handle_sr_start(self, query):
        """POST /call/sr/start — بدء مكالمة قاعة التحديات (mesh، من غير رنين push)."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        code = self._clean_id(data.get("room"))
        me = self._call_party(data)
        if code is None or me is None:
            self._reject(400, "room و sender مطلوبين")
            return
        now = int(time.time() * 1000)
        room_key = "sr:" + code
        with _DB_LOCK:
            conn = db()
            room_row, ok = self._sr_member(conn, code, me)
            if room_row is None:
                self._reject(404, "القاعة مش موجودة")
                return
            if not ok:
                self._reject(403, "مش عضو في القاعة دي")
                return
            expire_room_calls(conn, now)
            live = conn.execute(
                "SELECT * FROM room_calls WHERE room = ? AND state IN ('RINGING','ACTIVE')"
                " ORDER BY id DESC LIMIT 1", (room_key,)).fetchone()
            if live is not None:
                if live["host"] == me:
                    row, rows = room_call_state(conn, live["id"], now)
                    human_json(self, {"ok": True, "call_id": live["id"], "duplicate": True,
                                      "call": room_call_dict(row),
                                      "members": room_members_named(rows), "ringing": []})
                    return
                self._reject(409, "فيه مكالمة شغالة في القاعة",
                             extra={"busy": True, "call_id": live["id"]})
                return
            invited = [uid for uid in self._sr_room_uids(conn, room_row) if uid != me]
            try:
                conn.execute("BEGIN IMMEDIATE")
                cursor = conn.execute(
                    "INSERT INTO room_calls (room, host, state, created_at, client_id)"
                    " VALUES (?, ?, 'RINGING', ?, NULL)", (room_key, me, now))
                call_id = cursor.lastrowid
                conn.execute(
                    "INSERT INTO room_members (call_id, uid, state, joined_at)"
                    " VALUES (?, ?, 'JOINED', ?)", (call_id, me, now))
                for uid in invited:
                    conn.execute("INSERT OR IGNORE INTO room_members (call_id, uid, state)"
                                 " VALUES (?, ?, 'INVITED')", (call_id, uid))
                conn.execute("COMMIT")
            except Exception as error:  # noqa: BLE001
                conn.execute("ROLLBACK")
                LOG.warning("بدء مكالمة قاعة فشل: %s", error)
                self._reject(500, "فشل بدء مكالمة القاعة")
                return
            row, rows = room_call_state(conn, call_id, now)
        LOG.info("مكالمة قاعة %d في %s: %s → %d مدعو", call_id, code, me, len(invited))
        human_json(self, {"ok": True, "call_id": call_id, "duplicate": False,
                          "call": room_call_dict(row), "members": room_members_named(rows),
                          "ringing": []})

    def handle_sr_join(self, query):
        """POST /call/sr/join — عضو قاعة ينضم لمكالمتها."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        call_id = int_or_none(data.get("call_id"))
        me = self._call_party(data)
        if not call_id or me is None:
            self._reject(400, "call_id و sender مطلوبين")
            return
        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            code = self._sr_code_for_call(conn, call_id)
            if code is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            _room_row, ok = self._sr_member(conn, code, me)
            if not ok:
                self._reject(403, "مش عضو في القاعة دي")
                return
            self._sr_refresh_ring(conn, call_id, now)
            row, rows = room_call_state(conn, call_id, now)
            if row is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            mine = conn.execute("SELECT * FROM room_members WHERE call_id = ? AND uid = ?",
                                (call_id, me)).fetchone()
            if mine is None:
                conn.execute("INSERT INTO room_members (call_id, uid, state, joined_at)"
                             " VALUES (?, ?, 'JOINED', ?)", (call_id, me, now))
            elif row["state"] != "ENDED" and mine["state"] in ("INVITED", "BUSY"):
                conn.execute(
                    "UPDATE room_members SET state = 'JOINED', joined_at = ?, left_at = NULL"
                    " WHERE call_id = ? AND uid = ?", (now, call_id, me))
            if room_joined_count(conn, call_id) >= 2:
                conn.execute(
                    "UPDATE room_calls SET state = 'ACTIVE' WHERE id = ? AND state = 'RINGING'",
                    (call_id,))
            row, rows = room_call_state(conn, call_id, now)
        human_json(self, {"ok": True, "closed": row["state"] == "ENDED",
                          "call": room_call_dict(row), "members": room_members_named(rows)})

    def handle_sr_signal(self, query):
        """POST /call/sr/signal — إشارة موجّهة (offer/answer/ice/hangup) جوّه مكالمة قاعة."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        call_id = int_or_none(data.get("call_id"))
        me = self._call_party(data)
        target = self._clean_id(data.get("target"))
        raw_type = data.get("type")
        kind = raw_type.strip().lower() if isinstance(raw_type, str) else ""
        if not call_id or me is None or target is None:
            self._reject(400, "call_id و sender و target مطلوبين")
            return
        if kind not in CALL_TYPES:
            self._reject(400, "type لازم يكون واحد من: " + ", ".join(CALL_TYPES))
            return
        if target == me:
            self._reject(400, "مينفعش تبعت إشارة لنفسك")
            return
        payload = data.get("payload")
        payload_text = None
        if payload is not None:
            try:
                payload_text = json.dumps(payload, ensure_ascii=False)
            except (TypeError, ValueError):
                self._reject(400, "payload مش JSON صالح")
                return
            if len(payload_text) > 32 * 1024:
                self._reject(400, "payload أكبر من 32 كيلو")
                return
        allowed, wait = rate_check("srsig:" + me, 400)
        if not allowed:
            self._reject(429, "إشارات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return
        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            code = self._sr_code_for_call(conn, call_id)
            if code is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            _room_row, ok = self._sr_member(conn, code, me)
            if not ok:
                self._reject(403, "مش عضو في القاعة دي")
                return
            self._sr_refresh_ring(conn, call_id, now)
            row, _rows = room_call_state(conn, call_id, now)
            if row is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            if row["state"] == "ENDED":
                human_json(self, {"ok": True, "closed": True, "signal_id": None})
                return
            mine = conn.execute("SELECT * FROM room_members WHERE call_id = ? AND uid = ?",
                                (call_id, me)).fetchone()
            if mine is None or mine["state"] != "JOINED":
                self._reject(403, "مش في المكالمة")
                return
            theirs = conn.execute("SELECT * FROM room_members WHERE call_id = ? AND uid = ?",
                                  (call_id, target)).fetchone()
            if theirs is None:
                self._reject(404, "الطرف التاني مش في المكالمة")
                return
            cursor = conn.execute(
                "INSERT INTO room_signals (call_id, sender, target, type, payload, created_at)"
                " VALUES (?, ?, ?, ?, ?, ?)", (call_id, me, target, kind, payload_text, now))
            signal_id = cursor.lastrowid
        human_json(self, {"ok": True, "closed": False, "signal_id": signal_id})

    def handle_sr_poll(self, query):
        """GET /call/sr/poll — long-poll: إشاراتي + أعضاء المكالمة + حالتها."""
        call_id, error = self._int_param(query, "call_id", None)
        if error or not call_id:
            self._reject(400, "call_id مطلوب")
            return
        since_id, error = self._int_param(query, "since_id", 0)
        if error:
            self._reject(400, error)
            return
        wait, error = self._int_param(query, "wait", CALL_WAIT_DEFAULT)
        if error:
            self._reject(400, error)
            return
        wait = max(0, min(wait, CALL_WAIT_MAX))
        me = self.uid if self.uid is not None else self._clean_id(query.get("sender", [""])[0])
        if me is None:
            self._reject(400, "sender مطلوب")
            return
        with _DB_LOCK:
            conn = db()
            code = self._sr_code_for_call(conn, call_id)
            if code is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            _room_row, ok = self._sr_member(conn, code, me)
            if not ok:
                self._reject(403, "مش عضو في القاعة دي")
                return
        _wait_slot_held = self._wait_slot()
        if not _wait_slot_held:
            wait = 0
        try:
            deadline = time.time() + wait
            row = None
            rows = []
            signals = []
            while True:
                with _DB_LOCK:
                    conn = db()
                    self._sr_refresh_ring(conn, call_id, int(time.time() * 1000))
                    row, rows = room_call_state(conn, call_id, int(time.time() * 1000))
                    if row is None:
                        self._reject(404, "المكالمة مش موجودة")
                        return
                    signals = conn.execute(
                        "SELECT * FROM room_signals WHERE call_id = ? AND target = ? AND id > ?"
                        " ORDER BY id ASC LIMIT 50", (call_id, me, since_id)).fetchall()
                if signals or row["state"] == "ENDED" or time.time() >= deadline:
                    break
                time.sleep(CALL_POLL_STEP)
        finally:
            if _wait_slot_held:
                self._wait_release()
        items = []
        for signal in signals:
            try:
                body = json.loads(signal["payload"]) if signal["payload"] else None
            except (TypeError, ValueError):
                body = None
            items.append({
                "id": signal["id"], "sender": signal["sender"], "type": signal["type"],
                "payload": body, "created_at": signal["created_at"],
            })
        human_json(self, {"ok": True, "closed": row["state"] == "ENDED",
                          "call": room_call_dict(row), "members": room_members_named(rows),
                          "signals": items,
                          "last_id": items[-1]["id"] if items else since_id})

    def handle_sr_leave(self, query):
        """POST /call/sr/leave — الخروج من مكالمة القاعة؛ فضل واحد = خلصت."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        call_id = int_or_none(data.get("call_id"))
        me = self._call_party(data)
        if not call_id or me is None:
            self._reject(400, "call_id و sender مطلوبين")
            return
        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            code = self._sr_code_for_call(conn, call_id)
            if code is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            _room_row, ok = self._sr_member(conn, code, me)
            if not ok:
                self._reject(403, "مش عضو في القاعة دي")
                return
            row, rows = room_call_state(conn, call_id, now)
            if row is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            mine = conn.execute("SELECT * FROM room_members WHERE call_id = ? AND uid = ?",
                                (call_id, me)).fetchone()
            if mine is None:
                self._reject(403, "مش في المكالمة")
                return
            if row["state"] != "ENDED" and mine["state"] != "LEFT":
                conn.execute("UPDATE room_members SET state = 'LEFT', left_at = ?"
                             " WHERE call_id = ? AND uid = ?", (now, call_id, me))
                if room_joined_count(conn, call_id) < 2:
                    conn.execute(
                        "UPDATE room_calls SET state = 'ENDED', ended_at = ?, ended_reason = 'left'"
                        " WHERE id = ?", (now, call_id))
            row, rows = room_call_state(conn, call_id, now)
        human_json(self, {"ok": True, "closed": row["state"] == "ENDED",
                          "call": room_call_dict(row), "members": room_members_named(rows)})

    # ---------- بيانات الدفعات (المرحلة 1: قراية) ----------
    def _batch_uid(self, query):
        """صاحب الطلب — من التوكن، أو ?uid= للتوكن المشترك (داخلي/اختبار بس)."""
        if self.uid:
            return self.uid
        return self._clean_id((query.get("uid") or [""])[0])

    def handle_batch_list(self, query):
        """GET /batch — الدفعات اللي أنا عضو فيها (أو مالكها)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        conn = db()
        rows = conn.execute(
            "SELECT c.*, m.role AS my_role,"
            " (SELECT COUNT(*) FROM messages x WHERE x.room = c.id AND x.sender <> ?"
            "   AND x.id > COALESCE((SELECT r.last_id FROM reads r"
            "                        WHERE r.room = c.id AND r.sender = ?), 0)) AS unread_count"
            " FROM cohorts c"
            " LEFT JOIN cohort_members m ON m.cohort_id = c.id AND m.uid = ?"
            " WHERE c.creator_uid = ? OR m.uid IS NOT NULL"
            " ORDER BY c.updated_at DESC LIMIT 200", (uid, uid, uid, uid)).fetchall()
        items = []
        for row in rows:
            item = batch_cohort_json(row)
            item["unread"] = int(row["unread_count"] or 0)
            role = "CREATOR" if row["creator_uid"] == uid else (
                "SUPERVISOR" if (row["my_role"] or "").upper() == "SUPERVISOR" else "STUDENT")
            item["role"] = role
            if role in ("CREATOR", "SUPERVISOR"):
                item["code"] = row["code"] or ""
            items.append(item)
        human_json(self, {"ok": True, "count": len(items), "batches": items})

    def handle_batch_get(self, query, cohort_id):
        """GET /batch/<id> — الدفعة + دوري + الأعداد. غير العضو = 403 موحّد."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        conn = db()
        row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
        role = batch_role(conn, row, uid) if row is not None else ""
        if row is None or not batch_can_view(role):
            self._reject(403, "الدفعة مش متاحة للحساب ده")
            return
        members = conn.execute(
            "SELECT COUNT(*) AS n FROM cohort_members WHERE cohort_id = ?", (cohort_id,)).fetchone()["n"]
        pending = conn.execute(
            "SELECT COUNT(*) AS n FROM cohort_requests WHERE cohort_id = ? AND status = 'PENDING'",
            (cohort_id,)).fetchone()["n"]
        can_manage = role in ("CREATOR", "SUPERVISOR")
        cohort_item = batch_cohort_json(row)
        cohort_item["unread"] = batch_unread_count(conn, uid, cohort_id)
        cohort_item["role"] = role
        if can_manage:
            cohort_item["code"] = row["code"] or ""
        human_json(self, {
            "ok": True,
            "cohort": cohort_item,
            "me": {"uid": uid, "role": role, "canSend": True,
                   "canManage": can_manage, "canModerate": can_manage,
                   "banned": batch_is_banned(conn, uid)},
            "counts": {"members": members, "pending": pending},
        })

    def handle_batch_search(self, query):
        """GET /batch/search?q=&limit= — بحث بالاسم أو بالكود. مابيسرّبش أعضاء ولا محتوى."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        raw = (query.get("q") or [""])[0]
        q = " ".join(str(raw).split())[:80]
        limit, error = self._int_param(query, "limit", 20)
        if error:
            self._reject(400, error)
            return
        limit = max(1, min(limit, 50))
        if not q:
            human_json(self, {"ok": True, "query": "", "count": 0, "batches": []})
            return
        with _DB_LOCK:
            conn = db()
            rows = []
            if CODE_RE.match(q):
                row = conn.execute("SELECT * FROM cohorts WHERE code = ?", (q,)).fetchone()
                if row is not None:
                    rows = [row]
            if not rows:
                escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
                rows = conn.execute(
                    "SELECT * FROM cohorts WHERE title LIKE ? ESCAPE '\\'"
                    " ORDER BY title LIMIT ?", (escaped + "%", limit)).fetchall()
            items = [batch_search_json(conn, row, uid) for row in rows]
        human_json(self, {"ok": True, "query": q, "count": len(items), "batches": items})

    def handle_batch_create(self, query):
        """POST /batch — إنشاء دفعة. صاحبها بيبقى CREATOR + مشرف، والكود ٨ أرقام."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        data = data or {}
        uid = self._batch_uid_body(data)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        title = " ".join(str(data.get("title") or "").split())[:80]
        if not title:
            self._reject(400, "title مطلوب")
            return
        allowed, wait = rate_check("batchnew:" + uid, 10, 3600)
        if not allowed:
            self._reject(429, "عملت دفعات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return
        stage = str(data.get("educationalStage") or "")[:60]
        grade_raw = pick_field(data, "gradeYear", "grade_year")
        grade = ("" if grade_raw is None else str(grade_raw))[:60]
        visibility = str(data.get("visibility") or "PUBLIC_COHORT").upper()[:20]
        if visibility not in ("PUBLIC_COHORT", "PRIVATE"):
            visibility = "PUBLIC_COHORT"
        approval = data.get("approvalRequired")
        approval_required = 0 if approval is False else 1
        notice = str(data.get("pinnedNotice") or "")[:300]
        upload_permission = str(data.get("uploadPermission") or "ADMIN_ONLY").upper()[:20]
        if upload_permission not in UPLOAD_PERMISSIONS:
            upload_permission = "ADMIN_ONLY"
        subjects_raw = data.get("subjectNames") or []
        if not isinstance(subjects_raw, list):
            self._reject(400, "subjectNames لازم قايمة")
            return
        subjects = [str(item).strip()[:60] for item in subjects_raw if str(item).strip()][:20]
        code = str(data.get("code") or "").strip()
        if code and not CODE_RE.match(code):
            self._reject(400, "الكود ٨ أرقام")
            return
        display = " ".join(str(data.get("displayName") or data.get("creatorName") or "").split())[:80]
        display = display or user_display_name(uid) or "مشرف الدفعة"
        now = int(time.time() * 1000)
        cohort_id = new_cohort_id()
        with _DB_LOCK:
            conn = db()
            if code:
                if conn.execute("SELECT 1 FROM cohorts WHERE code = ?", (code,)).fetchone():
                    self._reject(409, "الكود ده مستخدم — جرّب غيره")
                    return
            else:
                for _ in range(20):
                    candidate = "%08d" % secrets.randbelow(10 ** 8)
                    if conn.execute("SELECT 1 FROM cohorts WHERE code = ?",
                                    (candidate,)).fetchone() is None:
                        code = candidate
                        break
                if not code:
                    self._reject(500, "مش قادر أولّد كود — جرّب تاني")
                    return
            image_path = ""
            raw_image = data.get("imageBase64")
            if isinstance(raw_image, str) and raw_image.strip():
                image_path = self._batch_cover_from_base64(cohort_id, raw_image)
            conn.execute(
                "INSERT INTO cohorts (id, title, stage, grade_year, creator_uid, visibility,"
                " approval_required, pinned_notice, image_path, subject_names, code,"
                " upload_permission, created_at, updated_at, rev)"
                " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,1)",
                (cohort_id, title, stage, grade, uid, visibility, approval_required,
                 notice, image_path, json.dumps(subjects, ensure_ascii=False) if subjects else "",
                 code, upload_permission, now, now),
            )
            conn.execute(
                "INSERT INTO cohort_members (cohort_id, uid, role, display_name, grade_year, joined_at)"
                " VALUES (?,?, 'SUPERVISOR', ?, 0, ?)",
                (cohort_id, uid, display, now),
            )
            batch_event_add(conn, cohort_id, "member_joined",
                            {"uid": uid, "displayName": display}, uid)
            row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
            item = batch_cohort_json(row)
        item["role"] = "CREATOR"
        item["code"] = code
        item["studentsCount"] = 1
        item["creatorName"] = display
        LOG.info("دفعة جديدة %s لـ%s", cohort_id, uid)
        human_json(self, {"ok": True, "id": cohort_id, "code": code, "cohort": item})

    def handle_batch_patch(self, query, cohort_id):
        """PATCH /batch/<id> — تعديل عنوان/تعليق مثبّت/مواد/موافقة. مشرف أو صاحب الدفعة."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        data = data or {}
        uid = self._batch_uid_body(data)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        with _DB_LOCK:
            conn = db()
            row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
            if row is None:
                self._reject(403, "الدفعة مش متاحة للحساب ده")
                return
            role = batch_role(conn, row, uid)
            if role not in ("CREATOR", "SUPERVISOR"):
                self._reject(403, "المشرف بس هو اللي يعدّل الدفعة")
                return
            if batch_rev_conflict(conn, cohort_id, data):
                self._reject(409, "الدفعة اتغيّرت — حدّث وشوف", extra={"rev": int(row["rev"])})
                return
            updates = {}
            for names, column, limit in (
                    (("title",), "title", 80),
                    (("pinnedNotice", "pinned_notice"), "pinned_notice", 300),
                    (("educationalStage", "educational_stage"), "stage", 60),
                    (("gradeYear", "grade_year"), "grade_year", 60)):
                value = pick_field(data, *names)
                if value is not None:
                    updates[column] = " ".join(str(value).split())[:limit]
            approval = data.get("approvalRequired")
            if approval is not None:
                updates["approval_required"] = 0 if approval is False else 1
            upload_permission = pick_field(data, "uploadPermission", "upload_permission")
            if upload_permission is not None:
                value = str(upload_permission).upper()[:20]
                if value not in UPLOAD_PERMISSIONS:
                    self._reject(400, "uploadPermission لازم ADMIN_ONLY أو ALL")
                    return
                updates["upload_permission"] = value
            raw_image = data.get("imageBase64")
            if isinstance(raw_image, str) and raw_image.strip():
                cover = self._batch_cover_from_base64(cohort_id, raw_image)
                if cover:
                    updates["image_path"] = cover
            subjects = data.get("subjectNames")
            if subjects is not None:
                if not isinstance(subjects, list):
                    self._reject(400, "subjectNames لازم قايمة")
                    return
                clean = [str(item).strip()[:60] for item in subjects if str(item).strip()][:20]
                updates["subject_names"] = json.dumps(clean, ensure_ascii=False) if clean else ""
            if "title" in updates and not updates["title"]:
                self._reject(400, "العنوان مايفضاش")
                return
            if not updates:
                self._reject(400, "مفيش حاجة تتعدّل")
                return
            assignments = ", ".join("%s = ?" % column for column in updates)
            conn.execute(
                "UPDATE cohorts SET %s, updated_at = ? WHERE id = ?" % assignments,
                tuple(updates.values()) + (int(time.time() * 1000), cohort_id))
            batch_bump_rev(conn, cohort_id)
            batch_event_add(conn, cohort_id, "cohort_updated",
                            {"fields": sorted(updates.keys())}, uid)
            row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
            item = batch_cohort_json(row)
        item["role"] = role
        item["code"] = row["code"] or ""
        human_json(self, {"ok": True, "cohort": item})

    def handle_batch_delete(self, query, cohort_id):
        """DELETE /batch/<id> {"confirm":"delete"} — صاحب الدفعة بس. مسح كامل، مفيش رجوع."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        data, error = self._read_json()
        if error and error != "الطلب فاضي":
            self._reject(400, error)
            return
        data = data or {}
        if str(data.get("confirm") or "") != "delete":
            self._reject(400, "محتاج تأكيد صريح: confirm=delete")
            return
        allowed, wait = rate_check("batchdel:" + uid, 5, 60)
        if not allowed:
            self._reject(429, "طلبات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return
        with _DB_LOCK:
            conn = db()
            row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
            if row is None:
                self._reject(404, "الدفعة مش موجودة")
                return
            role = batch_role(conn, row, uid)
            if role != "CREATOR":
                self._reject(403, "صاحب الدفعة بس هو اللي يمسحها")
                return
            counts = delete_batch_rows(conn, cohort_id)
        removed, files, total = purge_batch_files(cohort_id)
        if not removed:
            counts["files_error"] = True
        LOG.warning("مسح دفعة %s نهائيًا: %s ملف (%s بايت) — بواسطة %s",
                    cohort_id, files, total, uid)
        deleted = dict(counts)
        deleted["files"] = files
        deleted["bytes"] = total
        human_json(self, {"ok": True, "cohort": cohort_id, "deleted": deleted})

    def _batch_uid_body(self, data):
        if self.uid:
            return self.uid
        return self._clean_id((data or {}).get("uid"))

    def handle_batch_join(self, query, cohort_id):
        """POST /batch/<id>/join — طلب انضمام، أو انضمام مباشر لو الدفعة مش محتاجة موافقة."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        self._batch_join_apply(data or {}, cohort_id)

    def handle_batch_join_by_code(self, query):
        """POST /batch/join-by-code {code} — نفس منطق /join بس بالكود (٨ أرقام)."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        data = data or {}
        code = str(data.get("code") or "").strip()
        if not CODE_RE.match(code):
            self._reject(400, "الكود ٨ أرقام")
            return
        with _DB_LOCK:
            conn = db()
            row = conn.execute("SELECT id FROM cohorts WHERE code = ?", (code,)).fetchone()
        if row is None:
            self._reject(404, "مفيش دفعة بالكود ده")
            return
        self._batch_join_apply(data, row["id"])

    def _batch_join_apply(self, data, cohort_id):
        """الحتة المشتركة بين /join و/join-by-code."""
        uid = self._batch_uid_body(data)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        op_id = batch_client_op(data)
        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            cohort = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
            if cohort is None:
                self._reject(403, "الدفعة مش متاحة للحساب ده")
                return
            cached = op_log_get(conn, op_id)
            if cached is not None:
                human_json(self, cached)
                return
            if batch_is_banned(conn, uid) or cohort_is_banned(conn, cohort_id, uid):
                self._reject(403, "محظور")
                return
            if batch_role(conn, cohort, uid):
                result = {"ok": True, "state": "JOINED", "cohort": cohort_id}
                human_json(self, result)
                return
            if batch_rev_conflict(conn, cohort_id, data):
                self._reject(409, "الدفعة اتغيّرت — حدّث وشوف",
                             extra={"rev": int(cohort["rev"])})
                return
            existing = conn.execute(
                "SELECT * FROM cohort_requests WHERE cohort_id = ? AND uid = ?",
                (cohort_id, uid)).fetchone()
            if existing is not None and existing["status"] == "PENDING":
                result = {"ok": True, "state": "PENDING", "cohort": cohort_id,
                          "request": {"uid": uid, "status": "PENDING",
                                      "requestedAt": existing["requested_at"]}}
                human_json(self, result)
                return
            display = (data.get("display_name") or "").strip()[:80] or user_display_name(uid)
            if not cohort["approval_required"]:
                conn.execute(
                    "INSERT INTO cohort_members (cohort_id, uid, role, display_name, grade_year, joined_at)"
                    " VALUES (?,?, 'STUDENT', ?, 0, ?)"
                    " ON CONFLICT(cohort_id, uid) DO UPDATE SET joined_at = excluded.joined_at",
                    (cohort_id, uid, display, now))
                conn.execute("DELETE FROM cohort_requests WHERE cohort_id = ? AND uid = ?",
                             (cohort_id, uid))
                batch_bump_rev(conn, cohort_id)
                batch_event_add(conn, cohort_id, "member_joined",
                                {"uid": uid, "displayName": display}, uid)
                result = {"ok": True, "state": "JOINED", "cohort": cohort_id}
                op_log_put(conn, op_id, cohort_id, uid, "join", result)
                human_json(self, result)
                return
            conn.execute(
                "INSERT INTO cohort_requests (cohort_id, uid, display_name, status, note,"
                " requested_at) VALUES (?,?,?,'PENDING',?,?)"
                " ON CONFLICT(cohort_id, uid) DO UPDATE SET status = 'PENDING',"
                " requested_at = excluded.requested_at, display_name = excluded.display_name,"
                " decided_at = NULL, decided_by = NULL",
                (cohort_id, uid, display, (data.get("note") or "").strip()[:200] or None, now))
            batch_event_add(conn, cohort_id, "request_new",
                            {"uid": uid, "displayName": display}, uid)
            result = {"ok": True, "state": "PENDING", "cohort": cohort_id,
                      "request": {"uid": uid, "status": "PENDING", "requestedAt": now}}
            op_log_put(conn, op_id, cohort_id, uid, "join", result)
        human_json(self, result)

    def _batch_request_state(self, conn, cohort_id, uid, cohort_row):
        """حالة طلب الانضمام بتاعي في الدفعة (لغير الأعضاء كمان)."""
        role = batch_role(conn, cohort_row, uid)
        request = conn.execute(
            "SELECT * FROM cohort_requests WHERE cohort_id = ? AND uid = ?",
            (cohort_id, uid)).fetchone()
        member = batch_member_row(conn, cohort_id, uid)
        banned = batch_is_banned(conn, uid)
        if banned:
            state = "BANNED"
        elif batch_can_view(role):
            state = "MEMBER"
        elif request is not None:
            state = (request["status"] or "PENDING").upper()
        else:
            state = "NONE"
        visible = request is not None or batch_can_view(role)
        payload = {
            "ok": True,
            "cohort": cohort_id,
            "state": state,
            "request": None if request is None else {
                "uid": request["uid"],
                "status": (request["status"] or "").upper(),
                "requestedAt": request["requested_at"],
                "decidedAt": request["decided_at"],
            },
            "member": batch_member_json(member, cohort_id) if member is not None else None,
            "me": {"uid": uid, "role": role if batch_can_view(role) else "",
                   "canSend": batch_can_view(role) and not banned,
                   "canModerate": role in ("CREATOR", "SUPERVISOR"),
                   "banned": banned},
            "cohortInfo": {
                "id": cohort_id,
                "title": (cohort_row["title"] if visible else None),
                "approvalRequired": bool(cohort_row["approval_required"]),
                "imageUrl": file_url(cohort_row["image_path"]) if visible else None,
            },
        }
        return payload

    def handle_batch_request_me(self, query, cohort_id):
        """GET /batch/<id>/request/me — حالة طلبي أنا، لغير الأعضاء كمان.

        ?wait= يخليها long-poll: بتستنى لحد ما الحالة تتغير (قبول/رفض) أو الوقت يخلص.
        """
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        wait, error = self._int_param(query, "wait", 0)
        if error:
            self._reject(400, error)
            return
        wait = max(0, min(wait, CALL_WAIT_MAX))
        _wait_slot_held = self._wait_slot()
        if not _wait_slot_held:
            wait = 0
        try:
            deadline = time.time() + wait
            while True:
                with _DB_LOCK:
                    conn = db()
                    cohort_row = conn.execute(
                        "SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
                    if cohort_row is None:
                        self._reject(403, "الدفعة مش متاحة للحساب ده")
                        return
                    payload = self._batch_request_state(conn, cohort_id, uid, cohort_row)
                if payload["state"] != "PENDING" or time.time() >= deadline:
                    break
                time.sleep(CALL_POLL_STEP)
        finally:
            if _wait_slot_held:
                self._wait_release()
        payload["wait"] = wait
        human_json(self, payload)

    def handle_batch_requests(self, query, cohort_id):
        """GET /batch/<id>/requests — طلبات الانضمام المعلقة (مشرف بس)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        conn = db()
        cohort = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
        role = batch_role(conn, cohort, uid) if cohort is not None else ""
        if cohort is None or role not in ("CREATOR", "SUPERVISOR"):
            self._reject(403, "الدفعة مش متاحة للحساب ده")
            return
        rows = conn.execute(
            "SELECT * FROM cohort_requests WHERE cohort_id = ? AND status = 'PENDING'"
            " ORDER BY requested_at ASC LIMIT 200", (cohort_id,)).fetchall()
        items = [{
            "uid": row["uid"],
            "userId": row["uid"],
            "displayName": row["display_name"] or user_display_name(row["uid"]),
            "status": row["status"],
            "note": row["note"] or "",
            "requestedAt": row["requested_at"],
        } for row in rows]
        human_json(self, {"ok": True, "cohort": cohort_id, "count": len(items), "requests": items})

    def handle_batch_request_decide(self, query, cohort_id, target_uid):
        """POST /batch/<id>/requests/<uid> {action} — قبول/رفض (مشرف بس)."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        data = data or {}
        actor = self._batch_uid_body(data)
        if not actor:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        action = str(data.get("action") or "").strip().lower()
        if action not in ("approve", "reject"):
            self._reject(400, "action لازم approve أو reject")
            return
        op_id = batch_client_op(data)
        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            cohort = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
            role = batch_role(conn, cohort, actor) if cohort is not None else ""
            if cohort is None or role not in ("CREATOR", "SUPERVISOR"):
                self._reject(403, "الدفعة مش متاحة للحساب ده")
                return
            cached = op_log_get(conn, op_id)
            if cached is not None:
                human_json(self, cached)
                return
            request = conn.execute(
                "SELECT * FROM cohort_requests WHERE cohort_id = ? AND uid = ?",
                (cohort_id, target_uid)).fetchone()
            if request is None:
                self._reject(404, "الطلب مش موجود")
                return
            if request["status"] != "PENDING":
                self._reject(409, "الطلب اتقرر قبل كده",
                             extra={"status": request["status"]})
                return
            state = "APPROVED" if action == "approve" else "REJECTED"
            conn.execute(
                "UPDATE cohort_requests SET status = ?, decided_at = ?, decided_by = ?"
                " WHERE cohort_id = ? AND uid = ?", (state, now, actor, cohort_id, target_uid))
            if action == "approve":
                display = request["display_name"] or user_display_name(target_uid)
                conn.execute(
                    "INSERT INTO cohort_members (cohort_id, uid, role, display_name, grade_year, joined_at)"
                    " VALUES (?,?, 'STUDENT', ?, 0, ?)"
                    " ON CONFLICT(cohort_id, uid) DO NOTHING",
                    (cohort_id, target_uid, display, now))
            batch_bump_rev(conn, cohort_id)
            batch_event_add(conn, cohort_id,
                            "request_approved" if action == "approve" else "request_rejected",
                            {"uid": target_uid, "displayName": request["display_name"] or ""}, actor)
            member = batch_member_row(conn, cohort_id, target_uid)
            result = {"ok": True, "status": state, "cohort": cohort_id,
                      "member": batch_member_json(member, cohort_id) if member else None}
            op_log_put(conn, op_id, cohort_id, actor, "decide_" + action, result)
        human_json(self, result)

    def handle_batch_members(self, query, cohort_id):
        """GET /batch/<id>/members — الأسماء والأدوار للأعضاء بس."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        conn = db()
        row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
        role = batch_role(conn, row, uid) if row is not None else ""
        if row is None or not batch_can_view(role):
            self._reject(403, "الدفعة مش متاحة للحساب ده")
            return
        members = conn.execute(
            "SELECT * FROM cohort_members WHERE cohort_id = ?"
            " ORDER BY (role = 'SUPERVISOR') DESC, joined_at ASC, uid", (cohort_id,)).fetchall()
        items = [{
            "uid": item["uid"],
            "userId": item["uid"],
            "cohortId": cohort_id,
            "displayName": item["display_name"] or user_display_name(item["uid"]),
            "gradeYear": "" if item["grade_year"] is None else str(item["grade_year"]),
            "role": "SUPERVISOR" if (item["role"] or "").upper() == "SUPERVISOR" else "STUDENT",
            "joinedAt": item["joined_at"],
            "banned": cohort_is_banned(conn, cohort_id, item["uid"]),
        } for item in members]
        # التطبيق بيقرا "cohort" كـobject (نفس ملخص /batch/<id>) مش كنص
        cohort_item = batch_cohort_json(row)
        cohort_item["role"] = role
        if role in ("CREATOR", "SUPERVISOR"):
            cohort_item["code"] = row["code"] or ""
        human_json(self, {"ok": True, "cohort": cohort_item, "cohortId": cohort_id,
                          "count": len(items), "members": items})

    def handle_batch_request_delete(self, query, cohort_id, target_uid):
        """DELETE /batch/<id>/requests/<uid> — صاحب الطلب يلغيه أو المشرف يشيله."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        with _DB_LOCK:
            conn = db()
            cohort = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
            role = batch_role(conn, cohort, uid) if cohort is not None else ""
            if cohort is None or not role:
                self._reject(403, "الدفعة مش متاحة للحساب ده")
                return
            if uid != target_uid and role not in ("CREATOR", "SUPERVISOR"):
                self._reject(403, "الدفعة مش متاحة للحساب ده")
                return
            row = conn.execute("SELECT * FROM cohort_requests WHERE cohort_id = ? AND uid = ?",
                               (cohort_id, target_uid)).fetchone()
            if row is None:
                self._reject(404, "الطلب مش موجود")
                return
            conn.execute("DELETE FROM cohort_requests WHERE cohort_id = ? AND uid = ?",
                         (cohort_id, target_uid))
            batch_event_add(conn, cohort_id, "request_cancelled", {"uid": target_uid}, uid)
        human_json(self, {"ok": True, "cohort": cohort_id, "cancelled": target_uid})

    def handle_batch_ban(self, query, cohort_id, target_uid):
        """POST/DELETE /batch/<id>/bans/<uid> — حظر/رفع حظر عضو (مشرف أو صاحب الدفعة)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        data = {}
        if self.command != "DELETE":
            payload, error = self._read_json()
            if error and error != "الطلب فاضي":
                self._reject(400, error)
                return
            data = payload or {}
        with _DB_LOCK:
            conn = db()
            cohort = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
            role = batch_role(conn, cohort, uid) if cohort is not None else ""
            if cohort is None or not batch_can_view(role):
                self._reject(403, "الدفعة مش متاحة للحساب ده")
                return
            if role not in ("CREATOR", "SUPERVISOR"):
                self._reject(403, "المشرف بس هو اللي يحظر")
                return
            if target_uid == uid:
                self._reject(400, "مش هتحظر نفسك")
                return
            if self.command == "DELETE":
                conn.execute("DELETE FROM cohort_bans WHERE cohort_id = ? AND uid = ?",
                             (cohort_id, target_uid))
                batch_bump_rev(conn, cohort_id)
                batch_event_add(conn, cohort_id, "member_unbanned", {"uid": target_uid}, uid)
                human_json(self, {"ok": True, "cohort": cohort_id, "uid": target_uid,
                                  "banned": False})
                return
            member = batch_member_row(conn, cohort_id, target_uid)
            if member is None:
                self._reject(404, "العضو مش في الدفعة")
                return
            reason = " ".join(str(data.get("reason") or "").split())[:200]
            conn.execute(
                "INSERT INTO cohort_bans (cohort_id, uid, reason, created_by, created_at)"
                " VALUES (?,?,?,?,?) ON CONFLICT(cohort_id, uid) DO UPDATE SET"
                " reason = excluded.reason, created_by = excluded.created_by,"
                " created_at = excluded.created_at",
                (cohort_id, target_uid, reason or None, uid, int(time.time() * 1000)))
            conn.execute("DELETE FROM cohort_members WHERE cohort_id = ? AND uid = ?",
                         (cohort_id, target_uid))
            conn.execute("DELETE FROM cohort_requests WHERE cohort_id = ? AND uid = ?",
                         (cohort_id, target_uid))
            batch_bump_rev(conn, cohort_id)
            batch_event_add(conn, cohort_id, "member_banned",
                            {"uid": target_uid, "reason": reason}, uid)
        LOG.info("حظر %s من الدفعة %s بواسطة %s", target_uid, cohort_id, uid)
        human_json(self, {"ok": True, "cohort": cohort_id, "uid": target_uid,
                          "banned": True, "reason": reason})

    def handle_batch_bans(self, query, cohort_id):
        """GET /batch/<id>/bans — المحظورين من الدفعة دي (مشرف بس)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        conn = db()
        cohort = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
        role = batch_role(conn, cohort, uid) if cohort is not None else ""
        if cohort is None or not batch_can_view(role):
            self._reject(403, "الدفعة مش متاحة للحساب ده")
            return
        if role not in ("CREATOR", "SUPERVISOR"):
            self._reject(403, "المشرف بس هو اللي يشوف المحظورين")
            return
        rows = conn.execute(
            "SELECT * FROM cohort_bans WHERE cohort_id = ? ORDER BY created_at DESC LIMIT 200",
            (cohort_id,)).fetchall()
        human_json(self, {"ok": True, "cohort": cohort_id, "count": len(rows),
                          "bans": [{"uid": item["uid"], "reason": item["reason"] or "",
                                    "by": item["created_by"] or "",
                                    "createdAt": item["created_at"]} for item in rows]})

    def handle_batch_member_patch(self, query, cohort_id, target_uid):
        """PATCH /batch/<id>/members/<uid> {role} — ترقية/تنزيل دور (مشرف بس)."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        data = data or {}
        actor = self._batch_uid_body(data)
        if not actor:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        wanted = str(data.get("role") or "").strip().upper()
        if wanted not in ("SUPERVISOR", "STUDENT"):
            self._reject(400, "role لازم SUPERVISOR أو STUDENT")
            return
        op_id = batch_client_op(data)
        with _DB_LOCK:
            conn = db()
            cohort = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
            role = batch_role(conn, cohort, actor) if cohort is not None else ""
            if cohort is None or role not in ("CREATOR", "SUPERVISOR"):
                self._reject(403, "الدفعة مش متاحة للحساب ده")
                return
            cached = op_log_get(conn, op_id)
            if cached is not None:
                human_json(self, cached)
                return
            member = batch_member_row(conn, cohort_id, target_uid)
            if member is None:
                self._reject(404, "العضو مش في الدفعة")
                return
            if cohort["creator_uid"] == target_uid:
                self._reject(409, "دور صاحب الدفعة مايتغيّرش")
                return
            if batch_rev_conflict(conn, cohort_id, data):
                self._reject(409, "الدفعة اتغيّرت — حدّث وشوف", extra={"rev": int(cohort["rev"])})
                return
            conn.execute("UPDATE cohort_members SET role = ? WHERE cohort_id = ? AND uid = ?",
                         (wanted, cohort_id, target_uid))
            batch_bump_rev(conn, cohort_id)
            batch_event_add(conn, cohort_id, "member_role",
                            {"uid": target_uid, "role": wanted}, actor)
            member = batch_member_row(conn, cohort_id, target_uid)
            result = {"ok": True, "member": batch_member_json(member, cohort_id)}
            op_log_put(conn, op_id, cohort_id, actor, "role_" + wanted, result)
        human_json(self, result)

    def handle_batch_member_delete(self, query, cohort_id, target_uid):
        """DELETE /batch/<id>/members/<uid> — انسحاب (نفسه) أو إزالة (مشرف)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        with _DB_LOCK:
            conn = db()
            cohort = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
            role = batch_role(conn, cohort, uid) if cohort is not None else ""
            if cohort is None or not role:
                self._reject(403, "الدفعة مش متاحة للحساب ده")
                return
            if uid != target_uid and role not in ("CREATOR", "SUPERVISOR"):
                self._reject(403, "الدفعة مش متاحة للحساب ده")
                return
            if cohort["creator_uid"] == target_uid:
                self._reject(409, "صاحب الدفعة ماينشالش — امسح الدفعة بدل كده")
                return
            member = batch_member_row(conn, cohort_id, target_uid)
            if member is None:
                self._reject(404, "العضو مش في الدفعة")
                return
            conn.execute("DELETE FROM cohort_members WHERE cohort_id = ? AND uid = ?",
                         (cohort_id, target_uid))
            batch_bump_rev(conn, cohort_id)
            batch_event_add(conn, cohort_id,
                            "member_left" if uid == target_uid else "member_removed",
                            {"uid": target_uid}, uid)
        human_json(self, {"ok": True, "cohort": cohort_id, "removed": target_uid})

    def handle_batch_permissions(self, query, cohort_id):
        """GET /batch/<id>/permissions — التطبيق يخفي الزراير من غير ما يجرّب ويفشل."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        conn = db()
        cohort = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
        role = batch_role(conn, cohort, uid) if cohort is not None else ""
        if cohort is None or not batch_can_view(role):
            self._reject(403, "الدفعة مش متاحة للحساب ده")
            return
        banned = batch_is_banned(conn, uid) or cohort_is_banned(conn, cohort_id, uid)
        can_manage = role in ("CREATOR", "SUPERVISOR")
        human_json(self, {"ok": True, "cohort": cohort_id, "role": role,
                          "uploadPermission": batch_upload_permission(cohort),
                          "canSend": not banned, "canManage": can_manage,
                          "canModerate": can_manage,
                          "canPostFiles": batch_can_post_files(conn, cohort, role, uid),
                          "banned": banned, "reason": "محظور" if banned else ""})

    def handle_admin_storage_inventory(self):
        """GET /admin/storage-inventory — جرد Firebase Storage بالقراية بس.

        بيستخدم service account الموجود، وبيقرا بس: مفيش تنزيل ولا تعديل ولا حذف.
        """
        inventory, error = storage_inventory()
        if error:
            LOG.info("admin /admin/storage-inventory from %s -> 502 (%s)",
                     self.address_string(), error[:120])
            self._reject(502, error)
            return
        human_json(self, inventory)
        LOG.info("admin /admin/storage-inventory from %s -> 200 (%d objects)",
                 self.address_string(), inventory.get("count") or 0)

    def handle_admin_watchdog(self):
        """GET /admin/watchdog — محتوى watchdog-state.json زي ما هو.

        المسار ثابت في الكود؛ لو الملف مش موجود بنرجّع {"ok":true,"state":null}.
        """
        path = os.path.join(BASE_DIR, "watchdog-state.json")
        if not os.path.exists(path):
            human_json(self, {"ok": True, "state": None})
            LOG.info("admin /admin/watchdog from %s -> 200 (مفيش حالة)", self.address_string())
            return
        try:
            with open(path, "r", encoding="utf-8", errors="replace") as handle:
                state = json.load(handle)
        except (OSError, ValueError) as error:
            self._reject(500, "مش قادر أقرا الحالة: %s" % error)
            return
        if not isinstance(state, dict):
            state = {"ok": True, "state": state}
        human_json(self, state)
        LOG.info("admin /admin/watchdog from %s -> 200", self.address_string())

    # ---------------- admin login بالرقم السري ----------------

    def _admin_secret_matches(self, secret):
        """مقارنة ثابتة الزمن بين السر المدخل والبصمة المخزنة في config.json."""
        cfg = current_config()
        stored = str(cfg.get("admin_secret_hash") or "").strip()
        salt = str(cfg.get("admin_secret_salt") or "").strip()
        if not stored or not salt:
            return False
        try:
            iterations = int(cfg.get("admin_secret_iter") or 200000)
        except (TypeError, ValueError):
            iterations = 200000
        try:
            salt_bytes = bytes.fromhex(salt)
        except ValueError:
            return False
        digest = hashlib.pbkdf2_hmac("sha256", secret.encode("utf-8"), salt_bytes,
                                     iterations, dklen=32).hex()
        return hmac.compare_digest(digest, stored)

    def handle_admin_set_secret(self):
        """POST /admin/set-secret {phone, password, code} — مرة واحدة بكود الإعداد.

        الكود بيتولد على السيرفر (admin_setup_code)، والمستخدم بيكتبه مرة واحدة بس.
        أول نجاح: الكود بيتمسح وadmin_setup_used=true، وأي محاولة تانية 403.
        الباسورد نفسه مبيتخزنش — بصمة PBKDF2 بس.
        """
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        cfg = current_config()
        if bool(cfg.get("admin_setup_used")):
            self._reject(403, "الإعداد خلص خلاص — استخدم شاشة الدخول")
            return
        expected_code = str(cfg.get("admin_setup_code") or "").strip()
        if not expected_code:
            self._reject(403, "مفيش كود إعداد متولّد على السيرفر")
            return
        supplied = str(self.headers.get("X-Setup-Code", "") or data.get("code") or "").strip()
        if not supplied or not hmac.compare_digest(supplied, expected_code):
            LOG.info("admin /admin/set-secret from %s -> 403 (كود غلط)", self.address_string())
            self._reject(403, "كود الإعداد غلط")
            return
        phone = normalize_phone(data.get("phone"))
        secret = data.get("password") if data.get("password") is not None else data.get("secret")
        if not phone:
            self._reject(400, "رقم الموبايل مش صحيح")
            return
        if not isinstance(secret, str) or len(secret) < 6:
            self._reject(400, "الرقم السري لازم ٦ حروف على الأقل")
            return
        salt = os.urandom(16).hex()
        digest = hashlib.pbkdf2_hmac("sha256", secret.encode("utf-8"),
                                     bytes.fromhex(salt), 200000, dklen=32).hex()
        # الـuid بييجي من التطبيق (حساب الأدمن الحقيقي) وبيتخزن هنا — الجلسة بتتربط بيه
        uid = str(data.get("uid") or "").strip()
        if not uid or len(uid) > 128:
            self._reject(400, "uid مطلوب")
            return
        ok, error = write_config_keys({
            "admin_uid": uid,
            "admin_phone": phone,
            "admin_secret_hash": digest,
            "admin_secret_salt": salt,
            "admin_secret_iter": 200000,
            "admin_setup_code": "",
            "admin_setup_used": True,
        })
        if not ok:
            self._reject(500, error)
            return
        LOG.info("admin /admin/set-secret: phone set, hash rotated, setup code burnt")
        human_json(self, {"ok": True, "phone": phone, "setup_used": True})

    def handle_admin_login(self):
        """POST /admin/login {phone, password} — بيرجّع جلسة موقّعة للأدمن.

        التحقق هنا مش في التطبيق: الرقم لازم يطابق admin_phone، والسر يطابق البصمة.
        الرد واحد في كل حالات الفشل عشان ميتعرفش أي جزء غلط.
        """
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        allowed, wait = rate_check("admin-login:" + self.address_string(), ADMIN_LOGIN_COUNT)
        if not allowed:
            self._reject(429, "محاولات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return
        phone = normalize_phone(data.get("phone"))
        secret = data.get("password")
        cfg = current_config()
        if not str(cfg.get("admin_secret_hash") or "").strip():
            # لسه مفيش باسورد متظبط: الشاشة بتظهر خانة كود الإعداد
            human_json(self, {"ok": False, "setup_required": True})
            return
        expected_phone = normalize_phone(cfg.get("admin_phone"))
        phone_k = phone_key(phone)
        expected_k = phone_key(expected_phone)
        ok = bool(phone_k and expected_k and hmac.compare_digest(phone_k, expected_k)
                  and isinstance(secret, str) and secret and self._admin_secret_matches(secret))
        if not ok:
            LOG.info("admin /admin/login from %s -> 401", self.address_string())
            self._reject(401, "الرقم أو الرقم السري غلط")
            return
        uid = str(cfg.get("admin_uid") or "").strip()
        if not uid:
            self._reject(500, "admin_uid مش متظبط في config.json")
            return
        ttl = ADMIN_SESSION_TTL
        token = session_token(uid, [], ttl, admin_token_epoch())
        LOG.info("admin /admin/login from %s -> 200", self.address_string())
        human_json(self, {"ok": True, "token": token, "uid": uid, "expires_in": ttl})

    # ---------------- فيديوهات: مكتبة على السيرفر ----------------

    def _video_json(self, row):
        return {
            "id": row["id"], "module": row["module"], "title": row["title"],
            "video_id": row["video_id"], "url": row["url"], "channel": row["channel"],
            "lesson_id": row["lesson_id"], "position": row["position"],
            "created_by": row["created_by"], "created_at": row["created_at"],
            "updated_at": row["updated_at"],
        }

    def _video_admin_ok(self, uid):
        """الأدمن بس: uid في admin_uids (جلسة الأدمن أو توكن Firebase)."""
        return bool(uid) and uid in self._admin_uids()

    # ---------------- أفكار متعلم: بوستات + تعليقات + لايكات ----------------

    POST_TEXT_MAX = 5000

    def _post_json(self, row, uid, conn):
        likes = conn.execute("SELECT COUNT(*) AS c FROM post_likes WHERE post_id = ?",
                             (row["id"],)).fetchone()["c"]
        mine = conn.execute("SELECT 1 FROM post_likes WHERE post_id = ? AND uid = ?",
                            (row["id"], uid)).fetchone() is not None
        comments = conn.execute(
            "SELECT COUNT(*) AS c FROM post_comments WHERE post_id = ? AND deleted_at IS NULL",
            (row["id"],)).fetchone()["c"]
        return {
            "id": row["id"], "uid": row["uid"], "author_name": row["author_name"],
            "text": row["text"], "image_path": row["image_path"],
            "image_url": file_url(row["image_path"]) if row["image_path"] else "",
            "status": row["status"], "created_at": row["created_at"],
            "likes": likes, "liked": mine, "comments": comments,
        }

    def handle_posts_get(self, query):
        """GET /posts?limit=&before_id= — بوستات معتمدة + بوستاتي المعلّقة."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        limit, error = self._int_param(query, "limit", 20)
        if error:
            self._reject(400, error)
            return
        limit = max(1, min(limit, 50))
        before_id, error = self._int_param(query, "before_id", 0)
        if error:
            self._reject(400, error)
            return
        with _DB_LOCK:
            conn = db()
            if before_id:
                rows = conn.execute(
                    "SELECT * FROM posts WHERE deleted_at IS NULL AND id < ?"
                    " AND (status = 'APPROVED' OR uid = ?) ORDER BY id DESC LIMIT ?",
                    (before_id, uid, limit)).fetchall()
            else:
                rows = conn.execute(
                    "SELECT * FROM posts WHERE deleted_at IS NULL"
                    " AND (status = 'APPROVED' OR uid = ?) ORDER BY id DESC LIMIT ?",
                    (uid, limit)).fetchall()
            posts = [self._post_json(row, uid, conn) for row in rows]
        human_json(self, {"ok": True, "count": len(posts), "posts": posts})

    def handle_post_create(self, query):
        """POST /posts {text, image_path} — بوست جديد بحالة PENDING لحد مراجعة الإدارة."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        allowed, wait = rate_check("post:" + uid, 10, 3600)
        if not allowed:
            self._reject(429, "بوستات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        text = str(data.get("text") or "").strip()
        image_path = str(data.get("image_path") or "").strip()
        if not text and not image_path:
            self._reject(400, "اكتب حاجة أو ارفع صورة")
            return
        if len(text) > self.POST_TEXT_MAX:
            self._reject(400, "النص أطول من %d حرف" % self.POST_TEXT_MAX)
            return
        name = str(data.get("author_name") or "").strip()[:80]
        stamp = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            cursor = conn.execute(
                "INSERT INTO posts (uid, author_name, text, image_path, status, created_at)"
                " VALUES (?,?,?,?,'PENDING',?)",
                (uid, name, text, image_path, stamp))
            row = conn.execute("SELECT * FROM posts WHERE id = ?", (cursor.lastrowid,)).fetchone()
            post = self._post_json(row, uid, conn)
        LOG.info("post created id=%s by=%s", post["id"], uid[:8])
        human_json(self, {"ok": True, "post": post, "pending": True})

    def handle_post_like(self, query, post_id):
        """POST /posts/<id>/like — toggle: يحب/يشيل اللايك."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        with _DB_LOCK:
            conn = db()
            row = conn.execute("SELECT * FROM posts WHERE id = ? AND deleted_at IS NULL",
                               (post_id,)).fetchone()
            if row is None:
                self._reject(404, "البوست مش موجود")
                return
            existing = conn.execute("SELECT 1 FROM post_likes WHERE post_id = ? AND uid = ?",
                                    (post_id, uid)).fetchone()
            if existing is not None:
                conn.execute("DELETE FROM post_likes WHERE post_id = ? AND uid = ?", (post_id, uid))
                liked = False
            else:
                conn.execute("INSERT INTO post_likes (post_id, uid, created_at) VALUES (?,?,?)",
                             (post_id, uid, int(time.time() * 1000)))
                liked = True
            post = self._post_json(row, uid, conn)
        human_json(self, {"ok": True, "liked": liked, "likes": post["likes"]})

    def handle_post_comments_get(self, query, post_id):
        """GET /posts/<id>/comments — تعليقات بوست."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        with _DB_LOCK:
            conn = db()
            post = conn.execute("SELECT * FROM posts WHERE id = ? AND deleted_at IS NULL",
                                (post_id,)).fetchone()
            if post is None:
                self._reject(404, "البوست مش موجود")
                return
            rows = conn.execute(
                "SELECT * FROM post_comments WHERE post_id = ? AND deleted_at IS NULL"
                " ORDER BY id ASC LIMIT 200", (post_id,)).fetchall()
        human_json(self, {"ok": True, "count": len(rows), "comments": [
            {"id": row["id"], "uid": row["uid"], "author_name": row["author_name"],
             "text": row["text"], "created_at": row["created_at"]} for row in rows]})

    def handle_post_comment_create(self, query, post_id):
        """POST /posts/<id>/comments {text} — تعليق جديد."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        allowed, wait = rate_check("comment:" + uid, 60, 3600)
        if not allowed:
            self._reject(429, "تعليقات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        text = str(data.get("text") or "").strip()
        if not text:
            self._reject(400, "اكتب تعليق")
            return
        if len(text) > 1000:
            self._reject(400, "التعليق أطول من ١٠٠٠ حرف")
            return
        name = str(data.get("author_name") or "").strip()[:80]
        stamp = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            post = conn.execute("SELECT * FROM posts WHERE id = ? AND deleted_at IS NULL",
                                (post_id,)).fetchone()
            if post is None:
                self._reject(404, "البوست مش موجود")
                return
            cursor = conn.execute(
                "INSERT INTO post_comments (post_id, uid, author_name, text, created_at)"
                " VALUES (?,?,?,?,?)", (post_id, uid, name, text, stamp))
            row = conn.execute("SELECT * FROM post_comments WHERE id = ?",
                               (cursor.lastrowid,)).fetchone()
        human_json(self, {"ok": True, "comment": {
            "id": row["id"], "uid": row["uid"], "author_name": row["author_name"],
            "text": row["text"], "created_at": row["created_at"]}})

    def handle_post_moderate(self, query, post_id, action):
        """POST /posts/<id>/approve|reject — أدمن بس."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        if not (uid in self._admin_uids()):
            self._reject(403, "المسار ده للأدمن بس")
            return
        status = "APPROVED" if action == "approve" else "REJECTED"
        with _DB_LOCK:
            conn = db()
            row = conn.execute("SELECT id FROM posts WHERE id = ? AND deleted_at IS NULL",
                               (post_id,)).fetchone()
            if row is None:
                self._reject(404, "البوست مش موجود")
                return
            conn.execute("UPDATE posts SET status = ? WHERE id = ?", (status, post_id))
        human_json(self, {"ok": True, "status": status})

    # ---------------------------------------------------------------- قاعة التحديات

    ROOM_ACTIONS = ("reaction", "hand", "mic", "question", "page", "focus", "close", "leave",
                    "quiz_start", "quiz_answer", "quiz_reveal", "quiz_next")

    def _room_code(self, conn):
        for _ in range(40):
            code = "%06d" % secrets.randbelow(1000000)
            if not conn.execute("SELECT id FROM study_rooms WHERE code = ?", (code,)).fetchone():
                return code
        return ""

    def _room_row(self, conn, code):
        return conn.execute("SELECT * FROM study_rooms WHERE code = ?", (str(code).strip(),)).fetchone()

    def _room_event(self, conn, room_id, uid, kind, payload=""):
        conn.execute(
            "INSERT INTO study_room_events (room_id, uid, kind, payload, created_at) VALUES (?,?,?,?,?)",
            (room_id, uid, kind, str(payload), int(time.time() * 1000)))

    def _room_json(self, conn, room, uid, since_id=0):
        focus_left = 0
        if room["focus_started_at"] and room["focus_minutes"]:
            end = room["focus_started_at"] + room["focus_minutes"] * 60000
            focus_left = max(0, int((end - int(time.time() * 1000)) / 1000))
        members = conn.execute(
            "SELECT * FROM study_room_members WHERE room_id = ? AND left_at IS NULL ORDER BY joined_at ASC",
            (room["id"],)).fetchall()
        pages = conn.execute(
            "SELECT * FROM study_room_pages WHERE room_id = ? AND deleted_at IS NULL ORDER BY id ASC",
            (room["id"],)).fetchall()
        events = conn.execute(
            "SELECT * FROM study_room_events WHERE room_id = ? AND id > ? ORDER BY id ASC LIMIT 200",
            (room["id"], since_id)).fetchall()
        return {
            "code": room["code"], "status": room["status"], "title": room["title"],
            "subject": room["subject"], "seats": int(room["seats"] or 0),
            "owner_uid": room["owner_uid"], "is_owner": room["owner_uid"] == uid,
            "focus_minutes": room["focus_minutes"],
            "focus_started_at": room["focus_started_at"],
            "focus_seconds_left": focus_left,
            "mic_locked": focus_left > 0,
            "created_at": room["created_at"],
            "members": [{
                "uid": m["uid"], "name": m["name"], "character": m["character"],
                "mic": bool(m["mic"]), "hand": bool(m["hand"]), "joined_at": m["joined_at"],
            } for m in members],
            "pages": [{
                "id": p["id"], "uid": p["uid"], "image_path": p["image_path"],
                "image_url": file_url(p["image_path"]) if p["image_path"] else "",
                "created_at": p["created_at"],
            } for p in pages],
            "events": [{
                "id": e["id"], "uid": e["uid"], "kind": e["kind"],
                "payload": e["payload"], "created_at": e["created_at"],
            } for e in events],
            "quiz": self._room_quiz_json(conn, room, uid),
        }

    def _room_quiz_state(self, room):
        """تحدي القعدة المخزّن كـdict — {} لو مفيش تحدي."""
        try:
            raw = room["quiz_json"]
        except (IndexError, KeyError):
            return {}
        if not raw:
            return {}
        try:
            state = json.loads(raw)
        except (TypeError, ValueError):
            return {}
        return state if isinstance(state, dict) else {}

    def _room_quiz_json(self, conn, room, uid):
        """كائن التحدي اللي بيروح للتطبيق: الإجابة والاختيارات الصح بتتخفي لحد الكشف."""
        state = self._room_quiz_state(room)
        questions = state.get("questions") or []
        if not questions or state.get("ended"):
            # خلص التحدي → الكارت يختفي من عند الكل بدل ما يفضل معلّق.
            return None
        idx = max(0, min(int(state.get("idx") or 0), len(questions) - 1))
        current = questions[idx] or {}
        seconds = int(state.get("seconds") or 20)
        started = int(state.get("started_at") or 0)
        ends_at = started + seconds * 1000 if started else 0
        revealed = bool(state.get("revealed"))
        rows = conn.execute(
            "SELECT uid, choice FROM room_quiz_answers WHERE code = ? AND idx = ?",
            (room["code"], idx)).fetchall()
        scores = {}
        for row in conn.execute(
                "SELECT idx, uid, choice FROM room_quiz_answers WHERE code = ?",
                (room["code"],)).fetchall():
            pos = int(row["idx"])
            if pos < 0 or pos >= len(questions):
                continue
            if int((questions[pos] or {}).get("answer", -1)) == int(row["choice"]):
                scores[row["uid"]] = scores.get(row["uid"], 0) + 1
        return {
            "active": True,
            "idx": idx,
            "total": len(questions),
            "question": current.get("q") or "",
            "options": current.get("options") or [],
            "seconds": seconds,
            "ends_at": ends_at,
            "seconds_left": max(0, int((ends_at - int(time.time() * 1000)) / 1000)) if ends_at else 0,
            "answered": [r["uid"] for r in rows],
            "revealed": revealed,
            "answer": current.get("answer") if revealed else None,
            "my_choice": next((int(r["choice"]) for r in rows if r["uid"] == uid), None),
            "scores": scores,
            "is_owner": room["owner_uid"] == uid,
        }

    def handle_room_create(self, query):
        """POST /rooms {title, name, character} — صاحب القعدة بياخد كود ٦ أرقام."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        allowed, wait = rate_check("room:" + uid, 12, 3600)
        if not allowed:
            self._reject(429, "قعدات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        title = str(data.get("title") or "").strip()[:80]
        subject = str(data.get("subject") or "").strip()[:80]
        name = str(data.get("name") or "").strip()[:80]
        character = str(data.get("character") or "").strip()[:40]
        try:
            seats = int(data.get("seats") or 0)
        except (TypeError, ValueError):
            seats = 0
        if seats < 0 or seats > 5:
            self._reject(400, "عدد الكراسي من ٠ لـ٥")
            return
        stamp = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            code = self._room_code(conn)
            if not code:
                self._reject(503, "مفيش كود فاضي دلوقتي — جرّب تاني")
                return
            room_id = conn.execute(
                "INSERT INTO study_rooms (code, owner_uid, title, subject, seats, status, created_at)"
                " VALUES (?,?,?,?,?,'OPEN',?)", (code, uid, title, subject, seats, stamp)).lastrowid
            conn.execute(
                "INSERT INTO study_room_members (room_id, uid, name, character, mic, hand, joined_at)"
                " VALUES (?,?,?,?,1,0,?)", (room_id, uid, name, character, stamp))
            self._room_event(conn, room_id, uid, "join", "")
            payload = self._room_json(conn, self._room_row(conn, code), uid)
        LOG.info("study room created code=%s by=%s", code, uid[:8])
        human_json(self, {"ok": True, "room": payload})

    def handle_room_join(self, query):
        """POST /rooms/join {code, name, character} — الدخول بكود."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        code = str(data.get("code") or "").strip()
        if not code:
            self._reject(400, "اكتب كود القعدة")
            return
        name = str(data.get("name") or "").strip()[:80]
        character = str(data.get("character") or "").strip()[:40]
        stamp = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            room = self._room_row(conn, code)
            if not room:
                self._reject(404, "الكود مش موجود")
                return
            if room["status"] != "OPEN":
                self._reject(409, "القعدة دي اتقفلت")
                return
            member = conn.execute(
                "SELECT id FROM study_room_members WHERE room_id = ? AND uid = ?",
                (room["id"], uid)).fetchone()
            if member:
                conn.execute(
                    "UPDATE study_room_members SET name = ?, character = ?, left_at = NULL WHERE id = ?",
                    (name, character, member["id"]))
            else:
                conn.execute(
                    "INSERT INTO study_room_members (room_id, uid, name, character, mic, hand, joined_at)"
                    " VALUES (?,?,?,?,1,0,?)", (room["id"], uid, name, character, stamp))
            self._room_event(conn, room["id"], uid, "join", "")
            payload = self._room_json(conn, self._room_row(conn, code), uid)
        LOG.info("study room join code=%s by=%s", code, uid[:8])
        human_json(self, {"ok": True, "room": payload})

    def handle_room_get(self, query, code):
        """GET /rooms/<code>?since_id= — حالة القعدة والأعضاء والصفحات والأحداث الجديدة."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        since_id, error = self._int_param(query, "since_id", 0)
        if error:
            self._reject(400, error)
            return
        with _DB_LOCK:
            conn = db()
            room = self._room_row(conn, code)
            if not room:
                self._reject(404, "الكود مش موجود")
                return
            payload = self._room_json(conn, room, uid, since_id)
        human_json(self, {"ok": True, "room": payload})

    def handle_room_action(self, query, code, action):
        """POST /rooms/<code>/<action> — رياكشن، إيد، مايك، سؤال، صفحة، مؤقت، قفل، خروج."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        if action not in self.ROOM_ACTIONS:
            self._reject(404, "إجراء غير معروف")
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        stamp = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            room = self._room_row(conn, code)
            if not room:
                self._reject(404, "الكود مش موجود")
                return
            room_id = room["id"]
            is_owner = room["owner_uid"] == uid
            member = conn.execute(
                "SELECT * FROM study_room_members WHERE room_id = ? AND uid = ? AND left_at IS NULL",
                (room_id, uid)).fetchone()
            if action == "close":
                if not is_owner:
                    self._reject(403, "صاحب القعدة بس اللي يقفلها")
                    return
                conn.execute("UPDATE study_rooms SET status = 'CLOSED', closed_at = ? WHERE id = ?",
                             (stamp, room_id))
                self._room_event(conn, room_id, uid, "close", "")
            elif action == "focus":
                if not is_owner:
                    self._reject(403, "صاحب القعدة بس اللي يشغّل المؤقت")
                    return
                try:
                    minutes = int(data.get("minutes") or 0)
                except (TypeError, ValueError):
                    minutes = -1
                if minutes not in (0, 10, 25, 40):
                    self._reject(400, "المؤقت ١٠ أو ٢٥ أو ٤٠ دقيقة")
                    return
                if minutes:
                    conn.execute(
                        "UPDATE study_rooms SET focus_minutes = ?, focus_started_at = ? WHERE id = ?",
                        (minutes, stamp, room_id))
                else:
                    conn.execute(
                        "UPDATE study_rooms SET focus_minutes = 0, focus_started_at = 0 WHERE id = ?",
                        (room_id,))
                self._room_event(conn, room_id, uid, "focus", str(minutes))
            elif action == "leave":
                conn.execute("UPDATE study_room_members SET left_at = ? WHERE room_id = ? AND uid = ?",
                             (stamp, room_id, uid))
                self._room_event(conn, room_id, uid, "leave", "")
            elif action == "reaction":
                emoji = str(data.get("emoji") or "").strip()[:8]
                if not emoji:
                    self._reject(400, "رياكشن فاضي")
                    return
                allowed, wait = rate_check("roomreact:" + uid, 60, 60)
                if not allowed:
                    self._reject(429, "رياكشنات كتير — استنى %d ثانية" % wait)
                    return
                self._room_event(conn, room_id, uid, "reaction", emoji)
            elif action == "hand":
                if not member:
                    self._reject(403, "لازم تكون في القعدة")
                    return
                up = 1 if data.get("up") else 0
                conn.execute("UPDATE study_room_members SET hand = ? WHERE room_id = ? AND uid = ?",
                             (up, room_id, uid))
                self._room_event(conn, room_id, uid, "hand", "1" if up else "0")
            elif action == "mic":
                if not member:
                    self._reject(403, "لازم تكون في القعدة")
                    return
                on = 1 if data.get("on") else 0
                conn.execute("UPDATE study_room_members SET mic = ? WHERE room_id = ? AND uid = ?",
                             (on, room_id, uid))
            elif action == "question":
                text = str(data.get("text") or "").strip()[:300]
                if not text:
                    self._reject(400, "اكتب سؤالك")
                    return
                self._room_event(conn, room_id, uid, "question", text)
            elif action == "page":
                image_path = str(data.get("image_path") or "").strip()
                if not image_path:
                    self._reject(400, "ارفع الصفحة الأول")
                    return
                conn.execute(
                    "INSERT INTO study_room_pages (room_id, uid, image_path, created_at) VALUES (?,?,?,?)",
                    (room_id, uid, image_path, stamp))
                self._room_event(conn, room_id, uid, "page", image_path)
            elif action == "quiz_start":
                # صاحب القعدة بس. بنخزّن الأسئلة على القعدة نفسها، والإجابات في جدول لوحده.
                if not is_owner:
                    self._reject(403, "صاحب القعدة بس اللي يبدأ التحدي")
                    return
                questions = data.get("questions")
                if not isinstance(questions, list) or not (1 <= len(questions) <= 20):
                    self._reject(400, "التحدي من سؤال لـ٢٠ سؤال")
                    return
                clean = []
                for item in questions:
                    if not isinstance(item, dict):
                        self._reject(400, "سؤال غير صالح")
                        return
                    text = str(item.get("q") or "").strip()[:300]
                    options = item.get("options")
                    if not text or not isinstance(options, list) or not (2 <= len(options) <= 4):
                        self._reject(400, "كل سؤال محتاج نص و٢-٤ اختيارات")
                        return
                    opts = [str(o).strip()[:120] for o in options]
                    try:
                        answer = int(item.get("answer"))
                    except (TypeError, ValueError):
                        self._reject(400, "حدد الإجابة الصح لكل سؤال")
                        return
                    if answer < 0 or answer >= len(opts):
                        self._reject(400, "الإجابة الصح بره الاختيارات")
                        return
                    clean.append({"q": text, "options": opts, "answer": answer})
                try:
                    seconds = int(data.get("seconds") or 20)
                except (TypeError, ValueError):
                    seconds = 20
                seconds = max(10, min(seconds, 120))
                state = {"questions": clean, "seconds": seconds, "idx": 0,
                         "started_at": stamp, "revealed": False}
                conn.execute("UPDATE study_rooms SET quiz_json = ? WHERE id = ?",
                             (json.dumps(state, ensure_ascii=False), room_id))
                conn.execute("DELETE FROM room_quiz_answers WHERE code = ?", (code,))
                self._room_event(conn, room_id, uid, "quiz", "0")
            elif action == "quiz_answer":
                if not member:
                    self._reject(403, "لازم تكون في القعدة")
                    return
                state = self._room_quiz_state(room)
                questions = state.get("questions") or []
                if not questions:
                    self._reject(409, "مفيش تحدي شغال")
                    return
                qidx = max(0, min(int(state.get("idx") or 0), len(questions) - 1))
                if state.get("revealed"):
                    self._reject(409, "السؤال اتكشف — استنى اللي بعده")
                    return
                try:
                    choice = int(data.get("choice"))
                except (TypeError, ValueError):
                    self._reject(400, "اختار إجابة")
                    return
                options = (questions[qidx] or {}).get("options") or []
                if choice < 0 or choice >= len(options):
                    self._reject(400, "اختيار غير صالح")
                    return
                ends_at = int(state.get("started_at") or 0) + int(state.get("seconds") or 20) * 1000
                if ends_at and stamp > ends_at + 2000:
                    self._reject(409, "الوقت خلص")
                    return
                try:
                    conn.execute(
                        "INSERT INTO room_quiz_answers (code, idx, uid, choice, at) VALUES (?,?,?,?,?)",
                        (code, qidx, uid, choice, stamp))
                except sqlite3.IntegrityError:
                    # UNIQUE(code, idx, uid) — عضو ما يجاوبش مرتين على نفس السؤال.
                    self._reject(409, "جاوبت على السؤال ده قبل كده")
                    return
                self._room_event(conn, room_id, uid, "quiz_answer", str(qidx))
            elif action == "quiz_reveal":
                if not is_owner:
                    self._reject(403, "صاحب القعدة بس اللي يكشف الإجابة")
                    return
                state = self._room_quiz_state(room)
                if not state.get("questions"):
                    self._reject(409, "مفيش تحدي شغال")
                    return
                state["revealed"] = True
                conn.execute("UPDATE study_rooms SET quiz_json = ? WHERE id = ?",
                             (json.dumps(state, ensure_ascii=False), room_id))
                self._room_event(conn, room_id, uid, "quiz_reveal", str(int(state.get("idx") or 0)))
            elif action == "quiz_next":
                if not is_owner:
                    self._reject(403, "صاحب القعدة بس اللي ينقل للسؤال اللي بعده")
                    return
                state = self._room_quiz_state(room)
                questions = state.get("questions") or []
                if not questions:
                    self._reject(409, "مفيش تحدي شغال")
                    return
                qidx = int(state.get("idx") or 0)
                if not state.get("revealed"):
                    self._reject(409, "اكشف إجابة السؤال الأول")
                    return
                if qidx + 1 >= len(questions):
                    state["started_at"] = 0
                    state["ended"] = True
                    conn.execute("UPDATE study_rooms SET quiz_json = ? WHERE id = ?",
                                 (json.dumps(state, ensure_ascii=False), room_id))
                    self._room_event(conn, room_id, uid, "quiz_end", str(qidx))
                else:
                    state["idx"] = qidx + 1
                    state["started_at"] = stamp
                    state["revealed"] = False
                    conn.execute("UPDATE study_rooms SET quiz_json = ? WHERE id = ?",
                                 (json.dumps(state, ensure_ascii=False), room_id))
                    self._room_event(conn, room_id, uid, "quiz", str(qidx + 1))
            payload = self._room_json(conn, self._room_row(conn, code), uid)
        human_json(self, {"ok": True, "room": payload})

    def handle_videos_get(self, query):
        """GET /videos?module= — مكتبة الفيديوهات للمستخدم المسجّل."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        module = self._clean_id(query.get("module", [""])[0]) or ""
        with _DB_LOCK:
            conn = db()
            if module:
                rows = conn.execute(
                    "SELECT * FROM videos WHERE deleted_at IS NULL AND module = ?"
                    " ORDER BY position, id", (module,)).fetchall()
            else:
                rows = conn.execute(
                    "SELECT * FROM videos WHERE deleted_at IS NULL"
                    " ORDER BY module, position, id").fetchall()
        human_json(self, {"ok": True, "count": len(rows),
                          "videos": [self._video_json(row) for row in rows]})

    def handle_videos_put(self, query):
        """POST /videos (فيديو واحد) وPOST /videos/import (دفعة) — أدمن بس.

        الـimport idempotent: نفس (module, video_id) بيحدّث بدل ما يكرر، فالتطبيق
        يقدر يبعته كل مرة من غير صفوف زيادة.
        """
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        if not self._video_admin_ok(uid):
            self._reject(403, "المسار ده للأدمن بس")
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        items = data.get("videos") if isinstance(data.get("videos"), list) else [data]
        stamp = int(time.time() * 1000)
        added = 0
        updated = 0
        with _DB_LOCK:
            conn = db()
            for item in items:
                if not isinstance(item, dict):
                    continue
                module = self._clean_id(item.get("module")) or ""
                title = str(item.get("title") or "").strip()[:300]
                video_id = str(item.get("video_id") or "").strip()[:64]
                url = str(item.get("url") or "").strip()[:1000]
                channel = str(item.get("channel") or "").strip()[:200]
                lesson_id = str(item.get("lesson_id") or "").strip()[:64]
                try:
                    position = int(item.get("position") or 0)
                except (TypeError, ValueError):
                    position = 0
                if not module or not title or (not video_id and not url):
                    continue
                existing = None
                if video_id:
                    existing = conn.execute(
                        "SELECT id FROM videos WHERE module = ? AND video_id = ?",
                        (module, video_id)).fetchone()
                if existing is not None:
                    conn.execute(
                        "UPDATE videos SET title = ?, channel = ?, url = ?, lesson_id = ?,"
                        " position = ?, updated_at = ?, deleted_at = NULL WHERE id = ?",
                        (title, channel, url, lesson_id, position, stamp, existing["id"]))
                    updated += 1
                else:
                    conn.execute(
                        "INSERT INTO videos (module, title, video_id, url, channel, lesson_id,"
                        " position, created_by, created_at, updated_at)"
                        " VALUES (?,?,?,?,?,?,?,?,?,?)",
                        (module, title, video_id, url, channel, lesson_id, position,
                         uid, stamp, stamp))
                    added += 1
        LOG.info("videos: uid=%s added=%d updated=%d", uid[:8], added, updated)
        human_json(self, {"ok": True, "added": added, "updated": updated})

    def handle_video_patch(self, query, video_id):
        """PATCH /videos/<id> — تعديل/ترتيب فيديو (أدمن)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        if not self._video_admin_ok(uid):
            self._reject(403, "المسار ده للأدمن بس")
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        fields = []
        params = []
        for key, limit in (("title", 300), ("channel", 200), ("url", 1000),
                           ("video_id", 64), ("module", 64), ("lesson_id", 64)):
            if key in data:
                fields.append("%s = ?" % key)
                params.append(str(data.get(key) or "").strip()[:limit])
        if "position" in data:
            try:
                fields.append("position = ?")
                params.append(int(data.get("position") or 0))
            except (TypeError, ValueError):
                pass
        if not fields:
            self._reject(400, "مفيش حقل للتعديل")
            return
        fields.append("updated_at = ?")
        params.append(int(time.time() * 1000))
        with _DB_LOCK:
            conn = db()
            row = conn.execute("SELECT id FROM videos WHERE id = ? AND deleted_at IS NULL",
                               (video_id,)).fetchone()
            if row is None:
                self._reject(404, "الفيديو مش موجود")
                return
            params.append(video_id)
            conn.execute("UPDATE videos SET %s WHERE id = ?" % ", ".join(fields), tuple(params))
            updated = conn.execute("SELECT * FROM videos WHERE id = ?", (video_id,)).fetchone()
        human_json(self, {"ok": True, "video": self._video_json(updated)})

    def handle_video_delete(self, query, video_id):
        """DELETE /videos/<id> — مسح ناعم (أدمن)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        if not self._video_admin_ok(uid):
            self._reject(403, "المسار ده للأدمن بس")
            return
        stamp = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            row = conn.execute("SELECT id FROM videos WHERE id = ?", (video_id,)).fetchone()
            if row is None:
                self._reject(404, "الفيديو مش موجود")
                return
            conn.execute("UPDATE videos SET deleted_at = ?, updated_at = ? WHERE id = ?",
                         (stamp, stamp, video_id))
        human_json(self, {"ok": True, "deleted": str(video_id)})

    def handle_admin_alerts(self, query):
        """GET /admin/alerts?since=<epoch> — تنبيهات الحارس بعد لحظة معيّنة.

        قراية بس من watchdog-state.json. بيرجّع التنبيهات اللي `at` بتاعها
        أكبر من since، ومعاها آخر فحص وأسماء الفحوص الفاشلة، عشان أي مراقب
        (وكيل بمفتاح أدمن) يعرف يقرر من غير ما يسحب الملف كله كل مرة.
        """
        since = int_or_none((query or {}).get("since", [""])[0]) or 0
        path = os.path.join(BASE_DIR, "watchdog-state.json")
        state = {}
        try:
            with open(path, "r", encoding="utf-8", errors="replace") as handle:
                loaded = json.load(handle)
            if isinstance(loaded, dict):
                state = loaded
        except (OSError, ValueError):
            state = {}
        alerts = [item for item in (state.get("alerts") or [])
                  if isinstance(item, dict) and int(item.get("at") or 0) > since]
        checks = state.get("checks") or {}
        failed = [name for name, item in checks.items()
                  if isinstance(item, dict) and item.get("ok") is False]
        latest = max([int(item.get("at") or 0) for item in alerts] or [since])
        human_json(self, {"ok": True, "checked_at": state.get("checked_at"),
                          "since": since, "count": len(alerts), "latest": latest,
                          "failed": failed, "alerts": alerts[-20:],
                          "state_present": bool(state)})
        LOG.info("admin /admin/alerts since=%s -> 200 (%d)", since, len(alerts))

    def handle_admin_bot_queue(self):
        """GET /admin/bot-queue — حالة طابور تحديثات البوت (قراية بس)."""
        with _DB_LOCK:
            conn = db()
            pending = conn.execute(
                "SELECT COUNT(*) AS n FROM bot_updates WHERE consumed_at IS NULL").fetchone()["n"]
            total = conn.execute("SELECT COUNT(*) AS n FROM bot_updates").fetchone()["n"]
            oldest = conn.execute(
                "SELECT MIN(received_at) AS t FROM bot_updates WHERE consumed_at IS NULL").fetchone()["t"]
            last = conn.execute(
                "SELECT MAX(consumed_at) AS t FROM bot_updates").fetchone()["t"]
        config = current_config()
        human_json(self, {"ok": True, "pending": pending, "total": total,
                          "oldest_pending_at": oldest, "last_consumed_at": last,
                          "webhook_on": bool(config.get("telegram_webhook_on")),
                          "secret_set": bool(str(config.get("telegram_webhook_secret") or ""))})

    def handle_bot_webhook(self, path):
        """POST /bot/<secret> — تليجرام بيبعت التحديث هنا، وبيتحفظ في طابور محلي.

        مفيش أي تنفيذ هنا: بنخزّن الـupdate الخام والبوت بيقراه من الداتابيز.
        الحماية: السر في المسار + هيدر X-Telegram-Bot-Api-Secret-Token.
        """
        config = current_config()
        expected = str(config.get("telegram_webhook_secret") or "").strip()
        if not expected:
            self._reject(404, "مفيش webhook متظبط")
            return
        supplied = path[len("/bot/"):].strip("/")
        if not supplied or not hmac.compare_digest(supplied, expected):
            LOG.warning("bot webhook: سر المسار غلط من %s", self.address_string())
            self._reject(403, "forbidden")
            return
        header = str(self.headers.get("X-Telegram-Bot-Api-Secret-Token") or "").strip()
        if header and not hmac.compare_digest(header, expected):
            LOG.warning("bot webhook: الهيدر غلط من %s", self.address_string())
            self._reject(403, "forbidden")
            return
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        if not isinstance(data, dict) or not data:
            self._reject(400, "جسم مش صالح")
            return
        update_id = int_or_none(data.get("update_id"))
        stamp = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            if update_id is not None and conn.execute(
                    "SELECT 1 FROM bot_updates WHERE update_id = ?", (update_id,)).fetchone():
                human_json(self, {"ok": True, "duplicate": True})
                return
            conn.execute(
                "INSERT INTO bot_updates (update_id, body, received_at) VALUES (?,?,?)",
                (update_id, json.dumps(data, ensure_ascii=False), stamp))
            # سقف صحة: نمسح المقروء الأقدم من يوم، ولو الطابور اتخنّ نقلّم الأقدم
            conn.execute("DELETE FROM bot_updates WHERE consumed_at IS NOT NULL"
                         " AND consumed_at < ?", (stamp - 86400000,))
            pending = conn.execute(
                "SELECT COUNT(*) AS n FROM bot_updates WHERE consumed_at IS NULL").fetchone()["n"]
            if pending > 1000:
                conn.execute("DELETE FROM bot_updates WHERE id IN ("
                             " SELECT id FROM bot_updates WHERE consumed_at IS NULL"
                             " ORDER BY id ASC LIMIT ?)", (pending - 1000,))
        human_json(self, {"ok": True})

    def handle_admin_sysinfo(self):
        """GET /admin/sysinfo — موديل الجهاز والرام والمعالج.

        قراية ملفات نظام ثابتة بس: مفيش أي مسار أو أمر من الريكوست، وأي ملف مش
        موجود بيرجع null (أو [] للموديولات) — مش 500.
        """
        chassis = read_text_file("/sys/class/dmi/id/chassis_type", 64)
        chassis_type = int(chassis) if chassis and chassis.isdigit() else chassis
        cpu_model = None
        cpu_count = 0
        try:
            with open("/proc/cpuinfo", "r", encoding="utf-8", errors="replace") as handle:
                for line in handle:
                    if line.startswith("processor"):
                        cpu_count += 1
                    elif cpu_model is None and line.lower().startswith("model name"):
                        _, _, value = line.partition(":")
                        cpu_model = value.strip() or None
        except OSError:
            pass
        try:
            info = os.uname()
            uname = {"sysname": info.sysname, "release": info.release, "machine": info.machine}
        except (AttributeError, OSError):
            uname = {"sysname": None, "release": None, "machine": None}
        payload = {
            "ok": True,
            "sys_vendor": read_text_file("/sys/class/dmi/id/sys_vendor", 256),
            "product_name": read_text_file("/sys/class/dmi/id/product_name", 256),
            "product_version": read_text_file("/sys/class/dmi/id/product_version", 256),
            "board_name": read_text_file("/sys/class/dmi/id/board_name", 256),
            "board_version": read_text_file("/sys/class/dmi/id/board_version", 256),
            "bios_version": read_text_file("/sys/class/dmi/id/bios_version", 256),
            "chassis_type": chassis_type,
            "mem_total_kb": meminfo_kb("MemTotal"),
            "mem_available_kb": meminfo_kb("MemAvailable"),
            "swap_total_kb": meminfo_kb("SwapTotal"),
            "cpu_model": cpu_model,
            "cpu_count": cpu_count,
            "uname": uname,
            "mem_modules": dmi_memory_modules(),
            "services": probe_units(),
            "sudo": probe_sudo(),
            "tailscale": probe_tailscale(),
            "cron": probe_cron(),
            "timers": probe_timers(),
            "disk": probe_disk(),
            "model_9931": probe_model(),
            "media": probe_media(),
        }
        human_json(self, payload)
        LOG.info("admin /admin/sysinfo from %s -> 200 (%d modules)",
                 self.address_string(), len(payload["mem_modules"]))

    def handle_admin_server_log(self, query):
        """GET /admin/server-log?lines=120 — آخر سطور server.log (توكن الأدمن بس).

        القراية من آخر ٦٤ كيلو بس، عشان اللوج بيكبر والملف بيتلفّل.
        """
        try:
            lines = int((query.get("lines") or ["120"])[0])
        except (TypeError, ValueError):
            lines = 120
        lines = max(1, min(lines, 500))
        try:
            size = os.path.getsize(LOG_FILE)
            with open(LOG_FILE, "rb") as handle:
                if size > 65536:
                    handle.seek(size - 65536)
                raw = handle.read()
        except OSError as exc:
            human_json(self, {"ok": False, "error": "مش قادر أقرا اللوج: %s" % exc}, 500)
            return
        text = raw.decode("utf-8", "replace")
        tail = text.splitlines()[-lines:]
        human_json(self, {"ok": True, "file": os.path.basename(LOG_FILE),
                          "size": size, "lines": len(tail), "log": tail})

    def handle_admin_llm_log(self, query):
        """GET /admin/llm-log?lines=120 — آخر سطور لوج الموديل.

        المسار ثابت في الكود (llm/llm.log) — مفيش أي مسار ملف جاي من الريكوست،
        والعدد بيتحدد بين ١ و٥٠٠.
        """
        count, error = self._int_param(query, "lines", 120)
        if error:
            self._reject(400, error)
            return
        count = max(1, min(count, 500))
        log_path = os.path.join(BASE_DIR, "llm", "llm.log")
        if not os.path.exists(log_path):
            LOG.info("admin /admin/llm-log from %s -> 404 (مفيش لوج)", self.address_string())
            self._reject(404, "مفيش لوج للموديل لسه")
            return
        try:
            with open(log_path, "r", encoding="utf-8", errors="replace") as handle:
                tail = handle.read().splitlines()[-count:]
        except OSError as exc:
            self._reject(500, "مش قادر أقرا اللوج: %s" % exc)
            return
        human_json(self, {"ok": True, "lines": tail, "count": len(tail)})
        LOG.info("admin /admin/llm-log from %s -> 200 (%d سطر)", self.address_string(), len(tail))

    def handle_bans_me(self, query):
        """GET /bans/me — هل الحساب محظور."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        conn = db()
        row = conn.execute("SELECT reason, until FROM bans WHERE uid = ?", (uid,)).fetchone()
        banned = batch_is_banned(conn, uid) or conn.execute(
            "SELECT 1 FROM cohort_bans WHERE uid = ? LIMIT 1", (uid,)).fetchone() is not None
        human_json(self, {"ok": True, "banned": banned,
                          "reason": (row["reason"] if (banned and row) else "") or "",
                          "until": (row["until"] if banned and row else None)})

    def handle_bans_admin(self, query):
        """POST/DELETE /admin/bans?uid= — حظر/رفع حظر (X-Internal بس)."""
        if not self._internal_ok():
            self._reject(401, "محتاج السر الداخلي")
            return
        uid = self._clean_id((query.get("uid") or [""])[0])
        if not uid:
            self._reject(400, "uid مطلوب")
            return
        conn = db()
        if self.command == "DELETE":
            conn.execute("DELETE FROM bans WHERE uid = ?", (uid,))
            human_json(self, {"ok": True, "uid": uid, "banned": False})
            return
        data, error = self._read_json()
        if error and error != "الطلب فاضي":
            self._reject(400, error)
            return
        data = data or {}
        reason = (data.get("reason") or "").strip()[:200]
        until = int_or_none(data.get("until"))
        conn.execute(
            "INSERT INTO bans (uid, reason, until, created_at) VALUES (?,?,?,?)"
            " ON CONFLICT(uid) DO UPDATE SET reason = excluded.reason, until = excluded.until",
            (uid, reason, until, int(time.time())))
        human_json(self, {"ok": True, "uid": uid, "banned": True, "reason": reason, "until": until})

    def handle_batch_events_poll(self, query, cohort_id):
        """GET /batch/<id>/events/poll — long-poll: أي تغيير في الدفعة بيوصل فورًا."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        since_id, error = self._int_param(query, "since", 0)
        if error:
            self._reject(400, error)
            return
        wait, error = self._int_param(query, "wait", CALL_WAIT_DEFAULT)
        if error:
            self._reject(400, error)
            return
        wait = max(0, min(wait, CALL_WAIT_MAX))
        _wait_slot_held = self._wait_slot()
        if not _wait_slot_held:
            wait = 0
        try:
            deadline = time.time() + wait
            events = []
            row = None
            while True:
                with _DB_LOCK:
                    conn = db()
                    row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
                    role = batch_role(conn, row, uid) if row is not None else ""
                    if row is None or not batch_can_view(role):
                        self._reject(403, "الدفعة مش متاحة للحساب ده")
                        return
                    events = conn.execute(
                        "SELECT * FROM batch_events WHERE cohort_id = ? AND id > ?"
                        " ORDER BY id ASC LIMIT 100", (cohort_id, since_id)).fetchall()
                if events or time.time() >= deadline:
                    break
                time.sleep(CALL_POLL_STEP)
        finally:
            if _wait_slot_held:
                self._wait_release()
        items = []
        for event in events:
            try:
                payload = json.loads(event["payload"]) if event["payload"] else {}
            except (TypeError, ValueError):
                payload = {}
            items.append({"id": event["id"], "kind": event["kind"], "payload": payload,
                          "actor": event["actor"], "rev": event["rev"],
                          "createdAt": event["created_at"]})
        human_json(self, {"ok": True, "cohort": cohort_id, "events": items,
                          "last_id": items[-1]["id"] if items else since_id,
                          "rev": int(row["rev"])})

    # ---------------- شات الدفعة (المرحلة ٤) ----------------
    def _cohort_chat_member(self, uid, cohort_id):
        """(صف الدفعة, الدور) — أو يرفض 403 بسبب مفهوم في الـbody ويرجّع (None, "").

        العضوية محلية أولًا؛ لو مش موجودة محليًا بنسأل Firestore مرة (كاش ٦٠ ثانية)
        وبنتبنّى الصف — عشان عضو انضم من Firestore ما يتقفلش عليه الشات بـ403 صامت.
        """
        conn = db()
        row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
        if row is None:
            self._reject(403, "الدفعة مش موجودة على السيرفر", extra={"reason": "no_batch"})
            return None, ""
        role = batch_role(conn, row, uid)
        if not batch_can_view(role):
            role = firestore_member_role(cohort_id, uid)
            if not batch_can_view(role):
                self._reject(403, "الحساب مش عضو في الدفعة دي",
                             extra={"reason": "not_member", "cohort": cohort_id})
                return None, ""
        return row, role

    def handle_batch_typing(self, query, cohort_id):
        """POST /batch/<id>/typing — {state:"typing"|"recording"|"stopped"} في الرام، ٥ ثواني."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        row, role = self._cohort_chat_member(uid, cohort_id)
        if row is None:
            return
        data, error = self._read_json()
        if error and error != "الطلب فاضي":
            self._reject(400, error)
            return
        data = data or {}
        state = str(data.get("state") or "typing").strip().lower()
        if state in ("stop", "stoped", "idle", "none"):
            state = "stopped"
        if state != "stopped" and state not in TYPING_STATES:
            self._reject(400, "state لازم يكون typing أو recording أو stopped")
            return
        conn = db()
        name = ""
        member = conn.execute(
            "SELECT display_name FROM cohort_members WHERE cohort_id = ? AND uid = ?",
            (cohort_id, uid)).fetchone()
        if member is not None and member["display_name"]:
            name = str(member["display_name"])
        if not name:
            name = str(data.get("name") or "")[:40]
        typing_set(cohort_id, uid, name, state)
        human_json(self, {
            "ok": True,
            "cohort": cohort_id,
            "state": state,
            "expires_in": TYPING_TTL if state != "stopped" else 0,
        })

    def handle_batch_message_read(self, query, cohort_id, message_id):
        """POST /batch/<id>/messages/<mid>/read — قراية رسالة واحدة (مرة واحدة لكل مستخدم)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        row, role = self._cohort_chat_member(uid, cohort_id)
        if row is None:
            return
        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            found = conn.execute(
                "SELECT id FROM messages WHERE id = ? AND room = ?",
                (message_id, cohort_id)).fetchone()
            if found is None:
                self._reject(404, "الرسالة مش في الدفعة دي")
                return
            before = conn.execute(
                "SELECT 1 FROM message_reads WHERE message_id = ? AND uid = ?",
                (message_id, uid)).fetchone()
            if before is None:
                conn.execute(
                    "INSERT OR IGNORE INTO message_reads (message_id, uid, room, read_at)"
                    " VALUES (?, ?, ?, ?)", (message_id, uid, cohort_id, now))
            conn.execute(
                """
                INSERT INTO reads (room, sender, last_id, updated_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(room, sender) DO UPDATE SET
                    last_id = MAX(reads.last_id, excluded.last_id),
                    updated_at = excluded.updated_at
                """, (cohort_id, uid, message_id, now))
            unread = batch_unread_count(conn, uid, cohort_id)
        human_json(self, {
            "ok": True,
            "cohort": cohort_id,
            "message_id": message_id,
            "already": before is not None,
            "unread": unread,
        })

    def handle_batch_read_all(self, query, cohort_id):
        """POST /batch/<id>/read-all — قراية الدفعة كلها بضربة واحدة (marker + صفوف قراية)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        row, role = self._cohort_chat_member(uid, cohort_id)
        if row is None:
            return
        now = int(time.time() * 1000)
        marked = 0
        with _DB_LOCK:
            conn = db()
            last = conn.execute(
                "SELECT MAX(id) AS m FROM messages WHERE room = ?", (cohort_id,)).fetchone()
            last_id = int(last["m"] or 0) if last is not None else 0
            marker = conn.execute(
                "SELECT last_id FROM reads WHERE room = ? AND sender = ?",
                (cohort_id, uid)).fetchone()
            since = int(marker["last_id"] or 0) if marker is not None else 0
            if last_id > since:
                cur = conn.execute(
                    "INSERT OR IGNORE INTO message_reads (message_id, uid, room, read_at)"
                    " SELECT id, ?, ?, ? FROM messages WHERE room = ? AND id > ?"
                    " AND sender <> ? ORDER BY id ASC LIMIT 5000",
                    (uid, cohort_id, now, cohort_id, since, uid))
                marked = int(cur.rowcount or 0)
            conn.execute(
                """
                INSERT INTO reads (room, sender, last_id, updated_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(room, sender) DO UPDATE SET
                    last_id = MAX(reads.last_id, excluded.last_id),
                    updated_at = excluded.updated_at
                """, (cohort_id, uid, last_id, now))
            unread = batch_unread_count(conn, uid, cohort_id)
        human_json(self, {
            "ok": True,
            "cohort": cohort_id,
            "last_id": last_id,
            "marked": marked,
            "unread": unread,
        })

    def handle_batch_messages(self, query, cohort_id):
        """GET /batch/<id>/messages — صفحة رسايل + كورسورين (آخر id وآخر updated)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        row, role = self._cohort_chat_member(uid, cohort_id)
        if row is None:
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
        limit = max(1, min(limit, MAX_PAGE))
        with _DB_LOCK:
            conn = db()
            if before_id is not None:
                rows = conn.execute(
                    "SELECT * FROM messages WHERE room = ? AND id < ? ORDER BY id DESC LIMIT ?",
                    (cohort_id, before_id, limit + 1),
                ).fetchall()
                has_more = len(rows) > limit
                rows = list(reversed(rows[:limit]))
            else:
                rows = conn.execute(
                    "SELECT * FROM messages WHERE room = ? AND id > ? ORDER BY id ASC LIMIT ?",
                    (cohort_id, since_id, limit + 1),
                ).fetchall()
                has_more = len(rows) > limit
                rows = rows[:limit]
            messages = cohort_messages_json(conn, rows, cohort_id, uid, role)
            banned = batch_is_banned(conn, uid)
        last_id = int(rows[-1]["id"]) if rows else since_id
        last_updated = max([int(r["updated_at"] or r["created_at"]) for r in rows] or [0])
        human_json(self, {
            "ok": True,
            "cohort": cohort_id,
            "messages": messages,
            "count": len(messages),
            "last_id": last_id,
            "last_updated": last_updated,
            "has_more": has_more,
            "me": {"uid": uid, "role": role, "canSend": not banned,
                   "canModerate": role in ("CREATOR", "SUPERVISOR"), "banned": banned},
        })

    def handle_batch_message_send(self, query, cohort_id):
        """POST /batch/<id>/messages — إرسال رسالة/صورة/ملف/تسجيل صوتي."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        uid = self._batch_uid_body(data)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)",
                         extra={"reason": "no_auth"})
            return
        row, role = self._cohort_chat_member(uid, cohort_id)
        if row is None:
            return
        conn = db()
        if batch_is_banned(conn, uid):
            self._reject(403, "محظور", extra={"reason": "banned"})
            return

        text = pick_field(data, "text", "body") or ""
        if not isinstance(text, str):
            self._reject(400, "text لازم نص")
            return
        text = text.strip()
        if len(text) > COHORT_TEXT_MAX:
            self._reject(400, "الرسالة أطول من %d حرف" % COHORT_TEXT_MAX)
            return

        raw_type = pick_field(data, "attachmentType", "attachment_type") or "NONE"
        atype = str(raw_type).strip().upper()
        if atype not in CHAT_KIND_BY_TYPE:
            self._reject(400, "attachmentType لازم NONE أو IMAGE أو AUDIO أو FILE أو LINK")
            return
        kind = CHAT_KIND_BY_TYPE[atype]
        if kind == "text" and not text:
            self._reject(400, "الرسالة فاضية", extra={"reason": "empty_text"})
            return

        if kind != "text" and not batch_can_post_files(conn, row, role, uid):
            self._reject(403, "الرفع مقفول في الدفعة دي — المشرف بس اللي يبعت ملفات",
                         extra={"reason": "uploads_locked", "attachmentType": atype})
            return
        attachment = None
        if kind != "text":
            raw_path = pick_field(data, "attachmentPath", "attachment_path", "file_path")
            if isinstance(raw_path, str):
                cleaned_path, stripped_mark = strip_path_query(raw_path)
                if stripped_mark is not None:
                    LOG.warning("attachmentPath query stripped: %s -> %s",
                                redact_path_query(raw_path), cleaned_path)
                raw_path = cleaned_path
            relative = safe_rel_path(raw_path if isinstance(raw_path, str) else "")
            if relative is None:
                self._reject(400, "attachmentPath مرفوض")
                return
            head, ident = path_scope(relative)
            if head != "batches" or ident != cohort_id:
                self._reject(400, "المرفق لازم يكون جوّه batches/%s/" % cohort_id)
                return
            absolute = os.path.join(DATA_DIR, relative)
            if not os.path.isfile(absolute):
                self._reject(400, "المرفق مش موجود — ارفعه على /f/ الأول")
                return
            thumb_rel = None
            raw_thumb = pick_field(data, "thumbPath", "thumb_path")
            if isinstance(raw_thumb, str) and raw_thumb.strip():
                candidate = safe_rel_path(raw_thumb.strip())
                if candidate and os.path.isfile(os.path.join(DATA_DIR, candidate)):
                    thumb_rel = candidate
            duration = int_or_none(pick_field(data, "audioDurationSec", "audio_duration", "duration")) or 0
            mime = pick_field(data, "attachmentMime", "mime")
            name = pick_field(data, "attachmentName", "attachment_name")
            attachment = {
                "kind": kind,
                "file_path": relative,
                "thumb_path": thumb_rel,
                "size": os.path.getsize(absolute),
                "mime": (str(mime).strip()[:120] or None) if mime else None,
                "name": (str(name).strip()[:140] or None) if name else None,
                "duration": max(0, min(duration, 3600)) if kind == "voice" else 0,
            }

        reply_to = pick_field(data, "replyToId", "reply_to")
        if reply_to in (None, "", "0", 0):
            reply_to = None
        else:
            reply_to = int_or_none(reply_to)
            if not reply_to:
                self._reject(400, "replyToId لازم يكون رقم رسالة صحيح")
                return

        client_id = pick_field(data, "client_id", "clientId")
        if client_id in (None, ""):
            client_id = None
        elif not isinstance(client_id, str) or not CLIENT_ID_RE.match(client_id.strip()):
            self._reject(400, "client_id غير صالح")
            return
        else:
            client_id = client_id.strip()

        sender_name = pick_field(data, "senderName", "sender_name") or ""
        if not isinstance(sender_name, str):
            self._reject(400, "senderName لازم نص")
            return
        sender_name = " ".join(sender_name.split())[:MAX_SENDER_NAME]
        if not sender_name:
            member = batch_member_row(conn, cohort_id, uid)
            sender_name = (member["display_name"] if member is not None else "") or "طالب"

        allowed, wait = rate_check("msg:" + uid)
        if not allowed:
            self._reject(429, "بعّتت كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return

        with _DB_LOCK:
            conn = db()
            if client_id:
                existing = conn.execute(
                    "SELECT * FROM messages WHERE client_id = ?", (client_id,)).fetchone()
                if existing is not None:
                    if existing["room"] != cohort_id:
                        self._reject(409, "client_id مستخدم في دفعة تانية")
                        return
                    items = cohort_messages_json(conn, [existing], cohort_id, uid, role)
                    human_json(self, {"ok": True, "duplicate": True, "id": str(existing["id"]),
                                      "message": items[0] if items else None})
                    return
            if reply_to is not None:
                parent = conn.execute(
                    "SELECT id, room FROM messages WHERE id = ?", (reply_to,)).fetchone()
                if parent is None or parent["room"] != cohort_id:
                    self._reject(400, "الرسالة المردود عليها مش في الدفعة دي")
                    return
            created_at, stamp = next_message_stamp(conn, cohort_id)
            cursor = conn.execute(
                "INSERT INTO messages (room, sender, sender_name, kind, body, file_path,"
                " created_at, updated_at, client_id, reply_to) VALUES (?,?,?,?,?,?,?,?,?,?)",
                (cohort_id, uid, sender_name, kind, text,
                 attachment["file_path"] if attachment else None,
                 created_at, stamp, client_id, reply_to),
            )
            message_id = cursor.lastrowid
            if attachment:
                conn.execute(
                    "INSERT INTO attachments (message_id, position, kind, file_path, thumb_path,"
                    " size, mime, duration, name, created_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    (message_id, 0, attachment["kind"], attachment["file_path"],
                     attachment["thumb_path"], attachment["size"], attachment["mime"],
                     attachment["duration"], attachment["name"], created_at),
                )
            saved = conn.execute("SELECT * FROM messages WHERE id = ?", (message_id,)).fetchone()
            items = cohort_messages_json(conn, [saved], cohort_id, uid, role)
        human_json(self, {"ok": True, "duplicate": False, "id": str(message_id),
                          "message": items[0] if items else None})

    def handle_batch_message_react(self, query, cohort_id, message_id):
        """POST /batch/<id>/messages/<mid>/react {emoji} — رياكشن واحد لكل عضو (نفسه تاني = إزالة)."""
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        uid = self._batch_uid_body(data)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        row, role = self._cohort_chat_member(uid, cohort_id)
        if row is None:
            return
        emoji = pick_field(data, "emoji") or ""
        emoji = emoji.strip() if isinstance(emoji, str) else ""
        if not emoji or len(emoji) > 16 or any(ch.isspace() for ch in emoji):
            self._reject(400, "emoji لازم إيموجي واحد")
            return
        with _DB_LOCK:
            conn = db()
            message = conn.execute(
                "SELECT id, room, deleted_at FROM messages WHERE id = ?", (message_id,)).fetchone()
            if message is None or message["room"] != cohort_id or message["deleted_at"]:
                self._reject(404, "الرسالة مش موجودة")
                return
            existing = conn.execute(
                "SELECT emoji FROM reactions WHERE message_id = ? AND sender = ?",
                (message_id, uid)).fetchone()
            if existing is not None and existing["emoji"] == emoji:
                conn.execute("DELETE FROM reactions WHERE message_id = ? AND sender = ?",
                             (message_id, uid))
                mine_now = ""
            else:
                conn.execute(
                    "INSERT INTO reactions (message_id, sender, emoji, created_at) VALUES (?,?,?,?)"
                    " ON CONFLICT(message_id, sender) DO UPDATE SET emoji = excluded.emoji,"
                    " created_at = excluded.created_at",
                    (message_id, uid, emoji, int(time.time() * 1000)),
                )
                mine_now = emoji
            bump_message_updated(conn, cohort_id, message_id)
            counts = {}
            for react in conn.execute(
                "SELECT emoji, COUNT(*) AS n FROM reactions WHERE message_id = ? GROUP BY emoji",
                (message_id,),
            ):
                counts[react["emoji"]] = react["n"]
            stamp = conn.execute(
                "SELECT COALESCE(updated_at, created_at) AS s FROM messages WHERE id = ?",
                (message_id,)).fetchone()["s"]
        human_json(self, {"ok": True, "cohort": cohort_id, "messageId": str(message_id),
                          "reactions": counts, "myReaction": mine_now,
                          "updatedAt": int(stamp or 0)})

    def handle_batch_message_delete(self, query, cohort_id, message_id):
        """DELETE /batch/<id>/messages/<mid> — صاحب الرسالة أو مشرف (مسح ناعم)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        # الأدمن العام (admin_uids) بيمسح في أي دفعة من غير ما يكون عضو فيها
        if uid in self._admin_uids():
            with _DB_LOCK:
                row = db().execute("SELECT * FROM cohorts WHERE id = ?",
                                   (cohort_id,)).fetchone()
            if row is None:
                self._reject(404, "الدفعة مش موجودة")
                return
            role = "ADMIN"
        else:
            row, role = self._cohort_chat_member(uid, cohort_id)
            if row is None:
                return
        paths_to_remove = []
        with _DB_LOCK:
            conn = db()
            message = conn.execute(
                "SELECT * FROM messages WHERE id = ?", (message_id,)).fetchone()
            if message is None or message["room"] != cohort_id:
                self._reject(404, "الرسالة مش موجودة")
                return
            if message["sender"] != uid and role not in ("CREATOR", "SUPERVISOR", "ADMIN"):
                self._reject(403, "تقدر تمسح رسالتك بس")
                return
            if not message["deleted_at"]:
                conn.execute("UPDATE messages SET deleted_at = ? WHERE id = ?",
                             (int(time.time() * 1000), message_id))
                bump_message_updated(conn, cohort_id, message_id)
                # مسح الرسالة معناه مسح مرفقاتها كمان — مش تسييبها متاحة برابطها
                _rows = conn.execute(
                    "SELECT file_path, thumb_path FROM attachments WHERE message_id = ?",
                    (message_id,)).fetchall()
                _cand = []
                for _row in _rows:
                    for _key in ("file_path", "thumb_path"):
                        if _row[_key]:
                            _cand.append(_row[_key])
                if message["file_path"]:
                    _cand.append(message["file_path"])
                conn.execute("DELETE FROM attachments WHERE message_id = ?", (message_id,))
                for _rel in _cand:
                    _still = conn.execute(
                        "SELECT 1 FROM attachments WHERE file_path = ? LIMIT 1",
                        (_rel,)).fetchone()
                    if _still is None:
                        paths_to_remove.append(_rel)
        for _rel in paths_to_remove:
            drop_stored_file(_rel)
        human_json(self, {"ok": True, "cohort": cohort_id, "deleted": str(message_id)})

    def handle_batch_messages_poll(self, query, cohort_id):
        """GET /batch/<id>/messages/poll — long-poll: رسايل جديدة + تغييرات (رياكشن/مسح)."""
        uid = self._batch_uid(query)
        if not uid:
            self._reject(401, "محتاج توثيق مستخدم (Firebase أو جلسة)")
            return
        row, role = self._cohort_chat_member(uid, cohort_id)
        if row is None:
            return
        since_id, error = self._int_param(query, "since_id", 0)
        if error:
            self._reject(400, error)
            return
        since_updated, error = self._int_param(query, "since_updated", 0)
        if error:
            self._reject(400, error)
            return
        wait, error = self._int_param(query, "wait", CALL_WAIT_DEFAULT)
        if error:
            self._reject(400, error)
            return
        wait = max(0, min(wait, CALL_WAIT_MAX))
        limit = 100
        initial = since_id <= 0 and since_updated <= 0
        typing_seen = typing_snapshot(cohort_id, uid)
        typing_now = typing_seen
        _wait_slot_held = self._wait_slot()
        if not _wait_slot_held:
            wait = 0
        try:
            deadline = time.time() + wait
            while True:
                with _DB_LOCK:
                    conn = db()
                    if initial:
                        rows = conn.execute(
                            "SELECT * FROM messages WHERE room = ? ORDER BY id DESC LIMIT ?",
                            (cohort_id, 50),
                        ).fetchall()
                        rows = list(reversed(rows))
                    else:
                        rows = conn.execute(
                            "SELECT * FROM messages WHERE room = ? AND"
                            " (id > ? OR COALESCE(updated_at, created_at) > ?)"
                            " ORDER BY id ASC LIMIT ?",
                            (cohort_id, since_id, since_updated, limit),
                        ).fetchall()
                    messages = cohort_messages_json(conn, rows, cohort_id, uid, role)
                typing_now = typing_snapshot(cohort_id, uid)
                if messages or typing_now != typing_seen or time.time() >= deadline:
                    break
                time.sleep(CALL_POLL_STEP)
        finally:
            if _wait_slot_held:
                self._wait_release()
        last_id = since_id
        last_updated = since_updated
        for row in rows:
            last_id = max(last_id, int(row["id"]))
            last_updated = max(last_updated, int(row["updated_at"] or row["created_at"]))
        human_json(self, {
            "ok": True,
            "cohort": cohort_id,
            "messages": messages,
            "count": len(messages),
            "last_id": last_id,
            "last_updated": last_updated,
            "initial": initial,
            "wait": wait,
            "typing": typing_now,
        })

    def handle_batch_import(self, query):
        """POST /admin/import/firestore — استيراد الدفعات من فايربيز (idempotent)."""
        if not self._internal_ok():
            self._reject(401, "محتاج السر الداخلي")
            return
        data, error = self._read_json()
        if error and error != "الطلب فاضي":
            self._reject(400, error)
            return
        data = data or {}
        dry_run = bool(data.get("dry_run"))
        report = {"ok": True, "dry_run": dry_run, "cohorts": 0, "members": 0,
                  "requests": 0, "messages": 0, "cohort_bans": 0, "bans": 0, "skipped": 0}
        status, documents = admin_list_docs("cohorts")
        if status != 200:
            self._reject(502, "قراءة الدفعات من فايربيز فشلت (%s)" % status)
            return
        now = int(time.time() * 1000)
        conn = db()
        with _DB_LOCK:
            for document in documents:
                cohort_id = short_doc_id(document["path"])
                fields = document["fields"]
                if not cohort_id or not ID_RE.match(cohort_id):
                    report["skipped"] += 1
                    continue
                creator = fs_string(fields, "creatorUid")
                if not creator:
                    report["skipped"] += 1
                    continue
                created = parse_fs_ts((fields.get("createdAt") or {}).get("timestampValue")) * 1000 or now
                updated = parse_fs_ts((fields.get("updatedAt") or {}).get("timestampValue")) * 1000 or created
                grade_field = fields.get("gradeYear") or {}
                grade = int_or_none(grade_field.get("integerValue")) or int_or_none(
                    grade_field.get("stringValue")) or 0
                flag = fields.get("approvalRequired") or {}
                approval = 0 if flag.get("booleanValue") is False else 1
                upload_value = (fs_string(fields, "uploadPermission") or "ADMIN_ONLY").upper()
                if upload_value not in UPLOAD_PERMISSIONS:
                    upload_value = "ADMIN_ONLY"
                subjects = fs_array(fields, "subjectNames")
                image_path = ""
                image_b64 = fs_string(fields, "imageBase64")
                if image_b64 and not dry_run:
                    image_path = self._batch_cover_from_base64(cohort_id, image_b64)
                report["cohorts"] += 1
                report["members"] += self._batch_import_members(conn, cohort_id, dry_run)
                report["requests"] += self._batch_import_requests(conn, cohort_id, dry_run)
                report["messages"] += self._batch_import_messages(conn, cohort_id, dry_run)
                report["cohort_bans"] += self._batch_import_cohort_bans(conn, cohort_id, dry_run)
                if dry_run:
                    continue
                conn.execute(
                    "INSERT INTO cohorts (id, title, stage, grade_year, creator_uid, visibility,"
                    " approval_required, pinned_notice, image_path, subject_names, code,"
                    " upload_permission, created_at, updated_at, rev)"
                    " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,1)"
                    " ON CONFLICT(id) DO UPDATE SET title=excluded.title, stage=excluded.stage,"
                    " grade_year=excluded.grade_year, creator_uid=excluded.creator_uid,"
                    " visibility=excluded.visibility, approval_required=excluded.approval_required,"
                    " pinned_notice=excluded.pinned_notice,"
                    " image_path=CASE WHEN excluded.image_path <> '' THEN excluded.image_path"
                    " ELSE cohorts.image_path END,"
                    " subject_names=excluded.subject_names, code=excluded.code,"
                    " upload_permission=excluded.upload_permission,"
                    " updated_at=excluded.updated_at",
                    (cohort_id, fs_string(fields, "title") or "دفعة",
                     fs_string(fields, "educationalStage"), grade, creator,
                     fs_string(fields, "visibility") or "PRIVATE", approval,
                     fs_string(fields, "pinnedNotice"), image_path,
                     json.dumps(subjects, ensure_ascii=False) if subjects else "",
                     fs_string(fields, "code"), upload_value, created, updated))
            report["bans"] = self._batch_import_bans(conn, dry_run)
        if not dry_run:
            report["local"] = local_batch_stats()
        human_json(self, report)

    def _batch_cover_from_base64(self, cohort_id, raw):
        """صورة غلاف الدفعة: base64 → ملف batches/<id>/cover.jpg (بحد 400 كيلو)."""
        try:
            blob = base64.b64decode(raw, validate=False)
        except Exception:  # noqa: BLE001
            return ""
        if not blob or len(blob) > 400 * 1024:
            return ""
        relative = "batches/%s/cover.jpg" % cohort_id
        target = os.path.join(DATA_DIR, relative)
        os.makedirs(os.path.dirname(target), exist_ok=True)
        with open(target, "wb") as handle:
            handle.write(blob)
        return relative

    def _batch_import_members(self, conn, cohort_id, dry_run=False):
        status, documents = admin_list_docs("cohorts/%s/members" % cohort_id)
        if status != 200:
            return 0
        count = 0
        for document in documents:
            uid = short_doc_id(document["path"])
            if not uid or not ID_RE.match(uid):
                continue
            fields = document["fields"]
            role = "SUPERVISOR" if fs_string(fields, "role").upper() == "SUPERVISOR" else "STUDENT"
            joined = parse_fs_ts((fields.get("joinedAt") or {}).get("timestampValue")) * 1000
            if dry_run:
                count += 1
                continue
            conn.execute(
                "INSERT INTO cohort_members (cohort_id, uid, role, display_name, grade_year, joined_at)"
                " VALUES (?,?,?,?,?,?) ON CONFLICT(cohort_id, uid) DO UPDATE SET"
                " role=excluded.role, display_name=excluded.display_name",
                (cohort_id, uid, role, fs_string(fields, "displayName"), 0,
                 joined or int(time.time() * 1000)))
            count += 1
        return count

    def _batch_import_media(self, cohort_id, doc_id, kind, encoded):
        """base64 قديم من فايربيز → ملف على السيرفر (الرسايل القديمة اللي ملهاش URL)."""
        try:
            raw = base64.b64decode(encoded, validate=False)
        except Exception:  # noqa: BLE001
            return None
        if not raw or len(raw) > 4 * 1024 * 1024:
            return None
        extension = {"voice": "m4a", "image": "jpg"}.get(kind, "bin")
        relative = safe_rel_path("batches/%s/import/%s.%s" % (cohort_id, doc_id, extension))
        if relative is None:
            return None
        absolute = os.path.join(DATA_DIR, relative)
        try:
            os.makedirs(os.path.dirname(absolute), exist_ok=True)
            with open(absolute, "wb") as handle:
                handle.write(raw)
        except OSError:
            return None
        return relative

    def _batch_import_messages(self, conn, cohort_id, dry_run=False):
        """رسايل شات الدفعة من cohorts/<id>/messages — idempotent بـclient_id = fs:<docId>."""
        status, documents = admin_list_docs("cohorts/%s/messages" % cohort_id)
        if status != 200:
            return 0
        rows = []
        for document in documents:
            doc_id = short_doc_id(document["path"])
            if not doc_id:
                continue
            fields = document["fields"]
            created = parse_fs_ts((fields.get("createdAt") or {}).get("timestampValue")) * 1000
            rows.append((created or 0, doc_id, fields))
        rows.sort(key=lambda item: item[0])
        count = 0
        ids_by_doc = {}
        replies = []
        for created, doc_id, fields in rows:
            client_id = "fs:%s:%s" % (cohort_id, doc_id)
            existing = conn.execute(
                "SELECT id, room FROM messages WHERE client_id = ?", (client_id,)).fetchone()
            if existing is not None:
                ids_by_doc[doc_id] = existing["id"]
                continue
            raw_type = (fs_string(fields, "attachmentType") or "NONE").upper()
            kind = CHAT_KIND_BY_TYPE.get(raw_type, "text")
            text = (fs_string(fields, "text") or "")[:COHORT_TEXT_MAX]
            if kind == "text" and not text.strip():
                continue
            if dry_run:
                count += 1
                continue
            duration = int_or_none((fields.get("audioDurationSec") or {}).get("integerValue")) or 0
            file_path = server_path_from_url(fs_string(fields, "attachmentUrl"))
            mime = fs_string(fields, "attachmentMime") or {
                "voice": "audio/mp4", "image": "image/jpeg"}.get(kind)
            if kind != "text" and file_path is None:
                preview = fs_string(fields, "attachmentPreviewBase64")
                if preview:
                    file_path = self._batch_import_media(cohort_id, doc_id, kind, preview)
                if file_path is None:
                    kind = "text"
                    mime = None
            sender = fs_string(fields, "senderUid") or "unknown"
            sender_name = (fs_string(fields, "senderName") or "")[:MAX_SENDER_NAME]
            stamp = created or int(time.time() * 1000)
            cursor = conn.execute(
                "INSERT INTO messages (room, sender, sender_name, kind, body, file_path,"
                " created_at, updated_at, client_id, reply_to) VALUES (?,?,?,?,?,?,?,?,?,NULL)",
                (cohort_id, sender, sender_name, kind, text, file_path, stamp, stamp, client_id),
            )
            message_id = cursor.lastrowid
            ids_by_doc[doc_id] = message_id
            if file_path:
                absolute = os.path.join(DATA_DIR, file_path)
                size = os.path.getsize(absolute) if os.path.isfile(absolute) else 0
                conn.execute(
                    "INSERT INTO attachments (message_id, position, kind, file_path, thumb_path,"
                    " size, mime, duration, name, created_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    (message_id, 0, kind, file_path, None, size, mime,
                     max(0, duration) if kind == "voice" else 0,
                     (fs_string(fields, "attachmentName") or None), stamp),
                )
            for emoji, total in fs_map(fields, "reactions").items():
                if not emoji or total <= 0:
                    continue
                for index in range(min(int(total), 200)):
                    conn.execute(
                        "INSERT INTO reactions (message_id, sender, emoji, created_at)"
                        " VALUES (?,?,?,?) ON CONFLICT(message_id, sender) DO NOTHING",
                        (message_id, "import:%d" % index, emoji[:16], stamp),
                    )
            reply_doc = fs_string(fields, "replyToId")
            if reply_doc:
                replies.append((message_id, reply_doc))
            count += 1
        for message_id, reply_doc in replies:
            target = ids_by_doc.get(reply_doc)
            if target:
                conn.execute("UPDATE messages SET reply_to = ? WHERE id = ?", (target, message_id))
        return count

    def _batch_import_requests(self, conn, cohort_id, dry_run=False):
        status, documents = admin_list_docs("cohorts/%s/requests" % cohort_id)
        if status != 200:
            return 0
        count = 0
        for document in documents:
            uid = short_doc_id(document["path"])
            if not uid or not ID_RE.match(uid):
                continue
            fields = document["fields"]
            state = (fs_string(fields, "status") or "PENDING").upper()
            if state not in ("PENDING", "APPROVED", "REJECTED"):
                state = "PENDING"
            requested = parse_fs_ts((fields.get("requestedAt") or {}).get("timestampValue")) * 1000
            decided = parse_fs_ts((fields.get("decidedAt") or {}).get("timestampValue")) * 1000
            if dry_run:
                count += 1
                continue
            conn.execute(
                "INSERT INTO cohort_requests (cohort_id, uid, display_name, status, note,"
                " requested_at, decided_at, decided_by) VALUES (?,?,?,?,?,?,?,?)"
                " ON CONFLICT(cohort_id, uid) DO UPDATE SET status=excluded.status,"
                " display_name=excluded.display_name, decided_at=excluded.decided_at,"
                " decided_by=excluded.decided_by",
                (cohort_id, uid, fs_string(fields, "displayName"), state,
                 fs_string(fields, "note"), requested or int(time.time() * 1000),
                 decided or None, fs_string(fields, "decidedBy") or None))
            count += 1
        return count

    def _batch_import_cohort_bans(self, conn, cohort_id, dry_run=False):
        """حظر الدفعة الواحدة: cohorts/<id>/bans/<uid> → cohort_bans."""
        status, documents = admin_list_docs("cohorts/%s/bans" % cohort_id)
        if status != 200:
            return 0
        count = 0
        for document in documents:
            uid = short_doc_id(document["path"])
            if not uid:
                continue
            fields = document["fields"]
            if dry_run:
                count += 1
                continue
            created = parse_fs_ts((fields.get("bannedAt") or {}).get("timestampValue")) * 1000
            conn.execute(
                "INSERT INTO cohort_bans (cohort_id, uid, reason, created_by, created_at)"
                " VALUES (?,?,?,?,?) ON CONFLICT(cohort_id, uid) DO UPDATE SET"
                " reason = excluded.reason, created_by = excluded.created_by",
                (cohort_id, uid, fs_string(fields, "reason") or None,
                 fs_string(fields, "bannedBy") or None, created or int(time.time() * 1000)))
            conn.execute("DELETE FROM cohort_members WHERE cohort_id = ? AND uid = ?",
                         (cohort_id, uid))
            count += 1
        return count

    def _batch_import_bans(self, conn, dry_run=False):
        status, documents = admin_list_docs("bans")
        if status != 200:
            return 0
        count = 0
        for document in documents:
            uid = short_doc_id(document["path"])
            if not uid:
                continue
            fields = document["fields"]
            if dry_run:
                count += 1
                continue
            conn.execute(
                "INSERT INTO bans (uid, reason, until, created_at) VALUES (?,?,?,?)"
                " ON CONFLICT(uid) DO UPDATE SET reason=excluded.reason",
                (uid, fs_string(fields, "reason"), None, int(time.time() * 1000)))
            count += 1
        return count

    def handle_room_token(self, query):
        """POST /call/room/token — توكن دخول غرفة جماعية (LiveKit) لعضو الدفعة بس."""
        data, error = self._read_json()
        if error and error != "الطلب فاضي":
            self._reject(400, error)
            return
        data = data or {}
        room = self._clean_id(data.get("room") or (query.get("room") or [""])[0])
        if room is None:
            self._reject(400, "room مطلوب")
            return
        key, secret, url = livekit_settings()
        if not key or not secret or not url:
            self._reject(503, "سيرفر المكالمات الجماعية مش متظبط "
                              "(livekit-keys ناقص أو livekit_public_url مش معروف)")
            return
        uid = self.uid
        if uid is None:
            uid = self._clean_id(data.get("uid") or (query.get("uid") or [""])[0])
        if uid is None:
            self._reject(400, "محتاج جلسة أو uid")
            return
        if not self._allow_room(room):
            return
        ttl = int(current_config().get("livekit_token_ttl") or 7200)
        ttl = max(60, min(ttl, 43200))
        name = user_display_name(uid)
        token = livekit_token(key, secret, uid, name, room, ttl)
        LOG.info("توكن غرفة %s لـ%s", room, uid)
        human_json(self, {"ok": True, "url": url, "room": room, "identity": uid,
                          "name": name, "token": token, "expires_in": ttl})

    def handle_call_start(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        room = self._clean_id(data.get("room"))
        callee = self._clean_id(data.get("to"))
        caller = self._call_party(data)
        if room is None or callee is None or caller is None:
            self._reject(400, "room و to و sender مطلوبين")
            return
        if callee == caller:
            self._reject(400, "مينفعش تتصل بنفسك")
            return
        if not self._allow_room(room):
            return
        client_id = data.get("client_id")
        if client_id in (None, ""):
            client_id = None
        elif not isinstance(client_id, str) or not CLIENT_ID_RE.match(client_id.strip()):
            self._reject(400, "client_id غير صالح")
            return
        else:
            client_id = client_id.strip()

        allowed, wait = rate_check("call:" + caller, 20)
        if not allowed:
            self._reject(429, "مكالمات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return

        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            expire_calls(conn, now)
            if client_id:
                existing = conn.execute(
                    "SELECT * FROM calls WHERE client_id = ?", (client_id,)
                ).fetchone()
                if existing is not None:
                    human_json(self, {"ok": True, "call_id": existing["id"],
                                      "duplicate": True, "call": call_dict(existing)})
                    return
            busy = conn.execute(
                """
                SELECT * FROM calls
                WHERE state IN ('RINGING', 'ACTIVE')
                  AND (caller IN (?, ?) OR callee IN (?, ?))
                ORDER BY id DESC LIMIT 1
                """,
                (caller, callee, caller, callee),
            ).fetchone()
            if busy is not None:
                self._reject(409, "مشغول في مكالمة تانية", extra={"busy": True, "call_id": busy["id"]})
                return
            try:
                conn.execute("BEGIN IMMEDIATE")
                cursor = conn.execute(
                    "INSERT INTO calls (room, caller, callee, state, created_at, client_id)"
                    " VALUES (?, ?, ?, 'RINGING', ?, ?)",
                    (room, caller, callee, now, client_id),
                )
                call_id = cursor.lastrowid
                conn.execute(
                    "INSERT INTO call_signals (call_id, sender, type, payload, created_at)"
                    " VALUES (?, ?, 'invite', ?, ?)",
                    (call_id, caller, json.dumps({"room": room}, ensure_ascii=False), now),
                )
                conn.execute("COMMIT")
            except sqlite3.IntegrityError:
                conn.execute("ROLLBACK")
                existing = conn.execute(
                    "SELECT * FROM calls WHERE client_id = ?", (client_id,)
                ).fetchone() if client_id else None
                if existing is None:
                    self._reject(500, "فشل بدء المكالمة")
                    return
                human_json(self, {"ok": True, "call_id": existing["id"], "duplicate": True,
                                  "call": call_dict(existing)})
                return
            except Exception as error:  # noqa: BLE001
                conn.execute("ROLLBACK")
                LOG.warning("بدء مكالمة فشل: %s", error)
                self._reject(500, "فشل بدء المكالمة")
                return
            row = conn.execute("SELECT * FROM calls WHERE id = ?", (call_id,)).fetchone()

        LOG.info("مكالمة %d في %s: %s → %s", call_id, room, caller, callee)
        human_json(self, {"ok": True, "call_id": call_id, "duplicate": False, "call": call_dict(row)})
        # بعد الرد (مش قبله): إشعار للمستلم في الخلفية — الرد ما يتأخرش لو FCM بطيء
        try:
            threading.Thread(target=notify_call_ring, args=(callee, caller, call_id, room),
                             daemon=True).start()
        except Exception as error:  # noqa: BLE001
            LOG.warning("إشعار مكالمة فشل: %s", error)

    def handle_call_signal(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        call_id = int_or_none(data.get("call_id"))
        if not call_id:
            self._reject(400, "call_id لازم يكون رقم صحيح")
            return
        raw_type = data.get("type")
        kind = raw_type.strip().lower() if isinstance(raw_type, str) else ""
        if kind not in CALL_TYPES:
            self._reject(400, "type لازم يكون واحد من: " + ", ".join(CALL_TYPES))
            return
        sender = self._call_party(data)
        if sender is None:
            self._reject(400, "sender مطلوب")
            return
        payload = data.get("payload")
        payload_text = None
        if payload is not None:
            try:
                payload_text = json.dumps(payload, ensure_ascii=False)
            except (TypeError, ValueError):
                self._reject(400, "payload مش JSON صالح")
                return
            if len(payload_text) > 32 * 1024:
                self._reject(400, "payload أكبر من ٣٢ كيلو")
                return

        allowed, wait = rate_check("sig:" + sender, 300)
        if not allowed:
            self._reject(429, "إشارات كتير — استنى %d ثانية" % wait,
                         extra={"retry_after": wait}, headers={"Retry-After": str(wait)})
            return

        now = int(time.time() * 1000)
        with _DB_LOCK:
            conn = db()
            expire_calls(conn, now)
            row = conn.execute("SELECT * FROM calls WHERE id = ?", (call_id,)).fetchone()
            if row is None:
                self._reject(404, "المكالمة مش موجودة")
                return
            if sender not in (row["caller"], row["callee"]):
                self._reject(403, "مش طرف في المكالمة")
                return
            if row["state"] == "ENDED":
                human_json(self, {"ok": True, "closed": True, "signal_id": None, "call": call_dict(row)})
                return
            was_ringing = row["state"] == "RINGING"
            if kind == "accept":
                if sender != row["callee"]:
                    self._reject(403, "القبول من اللي بيتصل بيه بس")
                    return
                conn.execute("UPDATE calls SET state = 'ACTIVE', answered_at = ? WHERE id = ?",
                             (now, call_id))
            elif kind in ("reject", "busy"):
                if sender != row["callee"]:
                    self._reject(403, "الرفض من اللي بيتصل بيه بس")
                    return
                conn.execute(
                    "UPDATE calls SET state = 'ENDED', ended_at = ?, ended_reason = ? WHERE id = ?",
                    (now, kind, call_id))
            elif kind == "hangup":
                conn.execute(
                    "UPDATE calls SET state = 'ENDED', ended_at = ?, ended_reason = 'hangup' WHERE id = ?",
                    (now, call_id))
            cursor = conn.execute(
                "INSERT INTO call_signals (call_id, sender, type, payload, created_at)"
                " VALUES (?, ?, ?, ?, ?)",
                (call_id, sender, kind, payload_text, now),
            )
            signal_id = cursor.lastrowid
            if kind in ("reject", "busy", "hangup"):
                record_call_message(conn, call_id, now)
            row = conn.execute("SELECT * FROM calls WHERE id = ?", (call_id,)).fetchone()

        human_json(self, {"ok": True, "closed": row["state"] == "ENDED", "signal_id": signal_id,
                          "call": call_dict(row)})
        # قفل قبل الرد → وقّف الرنين على جهاز اللي بيتصل بيه (من غير إشعار)
        if kind == "hangup" and was_ringing:
            try:
                threading.Thread(target=notify_call_cancel, args=(row["callee"], call_id, "hangup"),
                                 daemon=True).start()
            except Exception as error:  # noqa: BLE001
                LOG.warning("إلغاء إشعار مكالمة فشل: %s", error)

    def handle_call_poll(self, query):
        call_id, error = self._int_param(query, "call_id", None)
        if error or not call_id:
            self._reject(400, "call_id مطلوب")
            return
        since_id, error = self._int_param(query, "since_id", 0)
        if error:
            self._reject(400, error)
            return
        wait, error = self._int_param(query, "wait", CALL_WAIT_DEFAULT)
        if error:
            self._reject(400, error)
            return
        wait = max(0, min(wait, CALL_WAIT_MAX))
        sender = self.uid if self.uid is not None else self._clean_id(query.get("sender", [""])[0])
        if sender is None:
            self._reject(400, "sender مطلوب")
            return
        _wait_slot_held = self._wait_slot()
        if not _wait_slot_held:
            wait = 0
        try:
            deadline = time.time() + wait
            row = None
            signals = []
            while True:
                with _DB_LOCK:
                    conn = db()
                    expire_calls(conn, int(time.time() * 1000))
                    row = conn.execute("SELECT * FROM calls WHERE id = ?", (call_id,)).fetchone()
                    if row is None:
                        self._reject(404, "المكالمة مش موجودة")
                        return
                    if sender not in (row["caller"], row["callee"]):
                        self._reject(403, "مش طرف في المكالمة")
                        return
                    signals = conn.execute(
                        "SELECT * FROM call_signals WHERE call_id = ? AND id > ? AND sender <> ?"
                        " ORDER BY id ASC LIMIT 50",
                        (call_id, since_id, sender),
                    ).fetchall()
                if signals or row["state"] == "ENDED" or time.time() >= deadline:
                    break
                time.sleep(CALL_POLL_STEP)
        finally:
            if _wait_slot_held:
                self._wait_release()

        items = []
        for signal in signals:
            try:
                body = json.loads(signal["payload"]) if signal["payload"] else None
            except (TypeError, ValueError):
                body = None
            items.append({
                "id": signal["id"],
                "sender": signal["sender"],
                "type": signal["type"],
                "payload": body,
                "created_at": signal["created_at"],
            })
        human_json(self, {
            "ok": True,
            "call": call_dict(row),
            "signals": items,
            "last_id": items[-1]["id"] if items else since_id,
        })

    def handle_call_incoming(self, query):
        callee = self.uid if self.uid is not None else self._clean_id(query.get("callee", [""])[0])
        if callee is None:
            self._reject(400, "callee مطلوب")
            return
        wait, error = self._int_param(query, "wait", CALL_WAIT_DEFAULT)
        if error:
            self._reject(400, error)
            return
        wait = max(0, min(wait, CALL_WAIT_MAX))
        _wait_slot_held = self._wait_slot()
        if not _wait_slot_held:
            wait = 0
        try:
            deadline = time.time() + wait
            row = None
            while True:
                with _DB_LOCK:
                    conn = db()
                    expire_calls(conn, int(time.time() * 1000))
                    row = conn.execute(
                        "SELECT * FROM calls WHERE callee = ? AND state = 'RINGING'"
                        " ORDER BY id DESC LIMIT 1", (callee,)
                    ).fetchone()
                if row is not None or time.time() >= deadline:
                    break
                time.sleep(CALL_POLL_STEP)
            last = None
            if row is None:
                with _DB_LOCK:
                    conn = db()
                    last = conn.execute(
                        "SELECT * FROM calls WHERE callee = ? ORDER BY id DESC LIMIT 1",
                        (callee,)
                    ).fetchone()
        finally:
            if _wait_slot_held:
                self._wait_release()
        # peek مش pop: المكالمة بتفضل RINGING لحد ما تتقبل أو تتلغي أو تنتهي، فإعادة
        # النداء بترجّع نفس المكالمة (مفيش مكالمة بتضيع لو الرد اتقطع في الشبكة).
        # last_call بيقول للتطبيق إيه آخر مكالمة للرقم ده وحالتها، عشان null ما يبقاش ملتبس.
        human_json(self, {"ok": True, "mode": "peek",
                          "call": call_dict(row) if row else None,
                          "last_call": call_dict(last) if last else None,
                          "waited_ms": int((time.time() - (deadline - wait)) * 1000)})

    def handle_read(self, query):
        data, error = self._read_json()
        if error:
            self._reject(400, error)
            return
        room = self._clean_id(data.get("room"))
        sender = self.uid if self.uid is not None else self._clean_id(data.get("sender"))
        if room is None or sender is None:
            self._reject(400, "room و sender مطلوبين")
            return
        if not self._allow_room(room):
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
    def do_PATCH(self):
        path, query = self._split()
        self._reset_auth()
        if not self._auth(query):
            self._reject(401, "توكن غلط أو ناقص")
            return
        parts = [item for item in path.split("/") if item]
        if len(parts) == 2 and parts[0] == "videos":
            video_id = int_or_none(parts[1])
            if not video_id:
                self._reject(400, "معرّف فيديو غير صالح")
                return
            self.handle_video_patch(query, video_id)
            return
        if len(parts) == 2 and parts[0] == "msg":
            message_id = int_or_none(parts[1])
            if not message_id:
                self._reject(400, "معرّف رسالة غير صالح")
                return
            self.handle_msg_edit(message_id)
            return
        if len(parts) == 2 and parts[0] == "batch":
            cohort_id = self._clean_id(parts[1])
            if cohort_id is None:
                self._reject(400, "معرّف دفعة غير صالح")
                return
            self.handle_batch_patch(query, cohort_id)
            return
        if len(parts) == 4 and parts[0] == "batch" and parts[2] == "members":
            cohort_id = self._clean_id(parts[1])
            target = self._clean_id(parts[3])
            if cohort_id is None or target is None:
                self._reject(400, "معرّف غير صالح")
                return
            self.handle_batch_member_patch(query, cohort_id, target)
            return
        self._reject(404, "مسار مش موجود")

    def do_PUT(self):
        path, query = self._split()
        self._reset_auth()
        if not self._auth(query):
            self._reject(401, "توكن غلط أو ناقص")
            return
        if path == "/schedule":
            self.handle_schedule_put(query)
            return
        if path == "/study":
            self.handle_study_put(query)
            return
        if path.startswith("/progress/"):
            module = path[len("/progress/"):].strip("/").lower()
            if module not in PROGRESS_MODULES:
                self._reject(404, "module لازم يكون واحد من: " + ", ".join(PROGRESS_MODULES))
                return
            self.handle_progress_put(module)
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
        # العزل قبل قراءة أي بايت من الـbody
        if not self._allow_file(relative):
            return
        # صلاحية الرفع: «المشرف بس» معناها ممنوع على الطلبة، حتى على PUT /f
        if self._is_real_user():
            _head, _ident = path_scope(relative)
            if _head == "batches" and _ident:
                _ok, _why = batch_upload_allowed(self.uid, _ident)
                if not _ok:
                    self._reject(403, _why)
                    return
        # لو العميل ساب الرفع في النص، الاتصال يتقفل بدل ما يفضل ماسك thread
        try:
            self.connection.settimeout(UPLOAD_IDLE_TIMEOUT)
        except OSError:
            pass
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
            self._body_read = True
            if written != length:
                raise IOError("الرفع ناقص: %d من %d" % (written, length))
            os.replace(temp, target)
        except socket.timeout:
            try:
                if os.path.exists(temp):
                    os.remove(temp)
            except OSError:
                pass
            LOG.warning("رفع اتقطع (timeout) %s بعد %d بايت", relative, written)
            self._reject(408, "الرفع وقف — مفيش بيانات من العميل")
            return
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
        self._reset_auth()
        if path.startswith("/videos/"):
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            video_id = int_or_none(path[len("/videos/"):].strip("/"))
            if not video_id:
                self._reject(400, "معرّف فيديو غير صالح")
                return
            self.handle_video_delete(query, video_id)
            return
        if path.startswith("/msg/"):
            if not self._auth(query):
                self._reject(401, "توكن غلط أو ناقص")
                return
            message_id = int_or_none(path[len("/msg/"):].strip("/"))
            if not message_id:
                self._reject(400, "معرّف رسالة غير صالح")
                return
            self.handle_msg_delete(message_id)
            return
        if path == "/admin/cohorts" or path.startswith("/admin/cohorts/"):
            if not self._admin_gate(path):
                return
            parts = [part for part in path.split("/") if part]
            if len(parts) != 3:
                LOG.info("admin %s from %s -> 404", path, self.address_string())
                self._reject(404, "مسار مش موجود")
                return
            cohort = parts[2]
            if not ID_RE.match(cohort):
                LOG.info("admin %s from %s -> 400 (معرّف غير صالح)", path, self.address_string())
                self._reject(400, "معرّف دفعة غير صالح")
                return
            data, error = self._read_json()
            if error and error != "الطلب فاضي":
                LOG.info("admin %s from %s -> 400", path, self.address_string())
                self._reject(400, error)
                return
            data = data or {}
            if str(data.get("confirm") or "") != "delete":
                LOG.info("admin %s from %s -> 400 (مفيش confirm)", path, self.address_string())
                self._reject(400, "محتاج تأكيد صريح: confirm=delete")
                return
            existed, counts = admin_delete_cohort(cohort)
            LOG.warning("admin مسح دفعة %s: %s — موجودة=%s", cohort, counts, existed)
            LOG.info("admin %s from %s -> 200", path, self.address_string())
            human_json(self, {"ok": True, "cohort": cohort, "existed": existed,
                              "deleted": counts})
            return
        if path == "/admin/bans" and self._internal_ok():
            self.handle_bans_admin(query)
            return
        if path == "/notify/token":
            self.handle_notify_token_register(query)
            return
        if not self._auth(query):
            self._reject(401, "توكن غلط أو ناقص")
            return
        parts = [item for item in path.split("/") if item]
        if len(parts) == 2 and parts[0] == "batch":
            cohort_id = self._clean_id(parts[1])
            if cohort_id is None:
                self._reject(400, "معرّف دفعة غير صالح")
                return
            self.handle_batch_delete(query, cohort_id)
            return
        if len(parts) == 4 and parts[0] == "batch":
            cohort_id = self._clean_id(parts[1])
            target = self._clean_id(parts[3])
            if cohort_id is None or target is None:
                self._reject(400, "معرّف غير صالح")
                return
            if parts[2] == "members":
                self.handle_batch_member_delete(query, cohort_id, target)
                return
            if parts[2] == "requests":
                self.handle_batch_request_delete(query, cohort_id, target)
                return
            if parts[2] == "bans":
                self.handle_batch_ban(query, cohort_id, target)
                return
            if parts[2] == "messages":
                message_id = int_or_none(target)
                if not message_id:
                    self._reject(400, "معرّف رسالة غير صالح")
                    return
                self.handle_batch_message_delete(query, cohort_id, message_id)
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
        if not self._allow_file(relative):
            return
        # ملكية الحذف: أي عضو كان يقدر يمسح ملفات أي حد
        if self._is_real_user():
            _head, _ident = path_scope(relative)
            if _head == "batches" and _ident:
                _ok, _why = batch_file_delete_allowed(self.uid, _ident, relative)
                if not _ok:
                    self._reject(403, _why)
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


def export_batch_json():
    """تصدير بيانات الدفعات JSON في backups/ — طبقة نسخ تانية فوق نسخة chat.db اليومية."""
    conn = db()
    stamp = datetime.now(timezone.utc).strftime("%Y%m%d-%H%M%S")
    target = os.path.join(BASE_DIR, "backups", "batch-%s.json" % stamp)
    os.makedirs(os.path.dirname(target), exist_ok=True)
    cohorts = [dict(row) for row in conn.execute("SELECT * FROM cohorts ORDER BY id").fetchall()]
    members = [dict(row) for row in conn.execute("SELECT * FROM cohort_members ORDER BY cohort_id, uid").fetchall()]
    requests = [dict(row) for row in conn.execute("SELECT * FROM cohort_requests ORDER BY cohort_id, uid").fetchall()]
    bans = [dict(row) for row in conn.execute("SELECT * FROM bans ORDER BY uid").fetchall()]
    cohort_bans = [dict(row) for row in conn.execute(
        "SELECT * FROM cohort_bans ORDER BY cohort_id, uid").fetchall()]
    messages = [dict(row) for row in conn.execute(
        "SELECT m.* FROM messages m JOIN cohorts c ON c.id = m.room ORDER BY m.id").fetchall()]
    payload = {"exported_at": int(time.time() * 1000), "cohorts": cohorts,
               "members": members, "requests": requests, "bans": bans,
               "cohort_bans": cohort_bans, "messages": messages}
    with open(target, "w", encoding="utf-8") as handle:
        json.dump(payload, handle, ensure_ascii=False)
    os.chmod(target, 0o600)
    return {"ok": True, "path": target, "cohorts": len(cohorts), "members": len(members),
            "requests": len(requests), "bans": len(bans),
            "cohort_bans": len(cohort_bans), "messages": len(messages)}


def run_import_cli(dry_run=False):
    """استيراد الدفعات من Firestore من غير HTTP — أمر CLI على اللابتوب."""
    report = {"ok": True, "dry_run": dry_run, "cohorts": 0, "members": 0,
              "requests": 0, "messages": 0, "cohort_bans": 0, "bans": 0, "skipped": 0}
    status, documents = admin_list_docs("cohorts")
    if status != 200:
        report["ok"] = False
        report["error"] = "قراءة الدفعات من فايربيز فشلت (%s)" % status
        report["firestore_error"] = _LAST_FS_ERROR.get("text", "")[:400]
        return report
    handler = Handler.__new__(Handler)
    now = int(time.time() * 1000)
    conn = db()
    for document in documents:
        cohort_id = short_doc_id(document["path"])
        fields = document["fields"]
        if not cohort_id or not ID_RE.match(cohort_id):
            report["skipped"] += 1
            continue
        creator = fs_string(fields, "creatorUid")
        if not creator:
            report["skipped"] += 1
            continue
        created = parse_fs_ts((fields.get("createdAt") or {}).get("timestampValue")) * 1000 or now
        updated = parse_fs_ts((fields.get("updatedAt") or {}).get("timestampValue")) * 1000 or created
        grade_field = fields.get("gradeYear") or {}
        grade = int_or_none(grade_field.get("integerValue")) or int_or_none(
            grade_field.get("stringValue")) or 0
        flag = fields.get("approvalRequired") or {}
        approval = 0 if flag.get("booleanValue") is False else 1
        upload_value = (fs_string(fields, "uploadPermission") or "ADMIN_ONLY").upper()
        if upload_value not in UPLOAD_PERMISSIONS:
            upload_value = "ADMIN_ONLY"
        subjects = fs_array(fields, "subjectNames")
        image_path = ""
        image_b64 = fs_string(fields, "imageBase64")
        if image_b64 and not dry_run:
            image_path = handler._batch_cover_from_base64(cohort_id, image_b64)
        report["cohorts"] += 1
        report["members"] += handler._batch_import_members(conn, cohort_id, dry_run)
        report["requests"] += handler._batch_import_requests(conn, cohort_id, dry_run)
        report["messages"] += handler._batch_import_messages(conn, cohort_id, dry_run)
        report["cohort_bans"] += handler._batch_import_cohort_bans(conn, cohort_id, dry_run)
        if dry_run:
            continue
        conn.execute(
            "INSERT INTO cohorts (id, title, stage, grade_year, creator_uid, visibility,"
            " approval_required, pinned_notice, image_path, subject_names, code,"
            " upload_permission, created_at, updated_at, rev)"
            " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,1)"
            " ON CONFLICT(id) DO UPDATE SET title=excluded.title, stage=excluded.stage,"
            " grade_year=excluded.grade_year, creator_uid=excluded.creator_uid,"
            " visibility=excluded.visibility, approval_required=excluded.approval_required,"
            " pinned_notice=excluded.pinned_notice,"
            " image_path=CASE WHEN excluded.image_path <> '' THEN excluded.image_path"
            " ELSE cohorts.image_path END,"
            " subject_names=excluded.subject_names, code=excluded.code,"
            " upload_permission=excluded.upload_permission,"
            " updated_at=excluded.updated_at",
            (cohort_id, fs_string(fields, "title") or "دفعة",
             fs_string(fields, "educationalStage"), grade, creator,
             fs_string(fields, "visibility") or "PRIVATE", approval,
             fs_string(fields, "pinnedNotice"), image_path,
             json.dumps(subjects, ensure_ascii=False) if subjects else "",
             fs_string(fields, "code"), upload_value, created, updated))
    report["bans"] = handler._batch_import_bans(conn, dry_run)
    if not dry_run:
        report["local"] = local_batch_stats()
    return report


def local_cohort_creator(cohort):
    """creator_uid من الداتابيز المحلية، أو "" لو الدفعة مش موجودة محليًا."""
    try:
        with _DB_LOCK:
            row = db().execute("SELECT creator_uid FROM cohorts WHERE id = ?",
                               (cohort,)).fetchone()
    except Exception as error:  # noqa: BLE001 - القراءة المحلية ما تكسرش المسار
        LOG.warning("local_cohort_creator(%s) failed: %s", cohort, error)
        return ""
    if row is None:
        return ""
    try:
        return str(row["creator_uid"] or "")
    except (IndexError, KeyError):
        return ""


def local_batch_stats():
    """أعداد الداتابيز المحلية — للمصالحة بعد الاستيراد."""
    conn = db()
    def one(sql, args=()):
        return conn.execute(sql, args).fetchone()[0]
    return {
        "cohorts": one("SELECT COUNT(*) FROM cohorts"),
        "members": one("SELECT COUNT(*) FROM cohort_members"),
        "requests_pending": one("SELECT COUNT(*) FROM cohort_requests WHERE status = 'PENDING'"),
        "requests_all": one("SELECT COUNT(*) FROM cohort_requests"),
        "cohort_bans": one("SELECT COUNT(*) FROM cohort_bans"),
        "account_bans": one("SELECT COUNT(*) FROM bans"),
        "messages": one("SELECT COUNT(*) FROM messages m JOIN cohorts c ON c.id = m.room"),
    }


def ascii_out(text):
    """نص آمن للترمينال: أي حرف مش ASCII بيتحوّل '?' (الترمينال عند المستخدم بيعكس العربي)."""
    return "".join(ch if 32 <= ord(ch) < 127 else "?" for ch in str(text or ""))


def run_batch_members_cli(cohort_id):
    """طبع أعضاء الدفعة من الداتابيز المحلية (uid, دور, اسم, وقت الانضمام) + صاحبها."""
    conn = db()
    row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
    if row is None:
        print("not_found cohort=%s (no local row)" % cohort_id)
        return 1
    members = conn.execute(
        "SELECT uid, role, display_name, joined_at FROM cohort_members"
        " WHERE cohort_id = ? ORDER BY joined_at, uid", (cohort_id,)).fetchall()
    requests = conn.execute(
        "SELECT uid, status, requested_at FROM cohort_requests WHERE cohort_id = ?",
        (cohort_id,)).fetchall()
    print("cohort=%s creatorUid=%s approvalRequired=%s rev=%s members=%d pending=%d"
          % (cohort_id, row["creator_uid"] or "-", "true" if row["approval_required"] else "false",
             row["rev"], len(members), len(requests)))
    for item in members:
        print("member uid=%s role=%s joinedAt=%s name=%s"
              % (item["uid"], item["role"], item["joined_at"], ascii_out(item["display_name"])))
    for item in requests:
        print("request uid=%s status=%s requestedAt=%s"
              % (item["uid"], item["status"], item["requested_at"]))
    return 0


def run_add_member_cli(cohort_id, uid, name="", role="STUDENT", title=""):
    """يضيف عضو معتمد للدفعة في الداتابيز المحلية (لو الدفعة مش موجودة بيعملها)."""
    role = (role or "STUDENT").upper()
    if role not in BATCH_ROLES:
        print("error=bad_role allowed=CREATOR,SUPERVISOR,STUDENT")
        return 1
    now = int(time.time() * 1000)
    with _DB_LOCK:
        conn = db()
        row = conn.execute("SELECT * FROM cohorts WHERE id = ?", (cohort_id,)).fetchone()
        created_cohort = False
        if row is None:
            conn.execute(
                "INSERT INTO cohorts (id, title, stage, grade_year, creator_uid, visibility,"
                " approval_required, pinned_notice, image_path, subject_names, code,"
                " created_at, updated_at, rev) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,1)",
                (cohort_id, title or "دفعة", "", 0,
                 uid if role == "CREATOR" else "", "PRIVATE", 0, "", "", "", "", now, now),
            )
            created_cohort = True
        conn.execute(
            "INSERT INTO cohort_members (cohort_id, uid, role, display_name, grade_year, joined_at)"
            " VALUES (?,?,?,?,?,?) ON CONFLICT(cohort_id, uid) DO UPDATE SET"
            " role=excluded.role,"
            " display_name=CASE WHEN excluded.display_name <> '' THEN excluded.display_name"
            " ELSE cohort_members.display_name END",
            (cohort_id, uid, role, name, 0, now),
        )
        # الطلب المعلق بيتشال: العضو بقى معتمد
        conn.execute("DELETE FROM cohort_requests WHERE cohort_id = ? AND uid = ?",
                     (cohort_id, uid))
        if role == "CREATOR":
            conn.execute("UPDATE cohorts SET creator_uid = ? WHERE id = ?", (uid, cohort_id))
        batch_bump_rev(conn, cohort_id)
        batch_event_add(conn, cohort_id, "member_joined",
                        {"uid": uid, "displayName": name}, uid)
        total = conn.execute(
            "SELECT COUNT(*) AS n FROM cohort_members WHERE cohort_id = ?", (cohort_id,)).fetchone()["n"]
    print("ok cohort=%s uid=%s role=%s name=%s cohortCreated=%s members=%d"
          % (cohort_id, uid, role, ascii_out(name), "true" if created_cohort else "false", total))
    return 0


def main():
    if "--import-firestore" in sys.argv:
        dry = "--dry-run" in sys.argv
        report = run_import_cli(dry_run=dry)
        print(json.dumps(report, ensure_ascii=False, indent=2), flush=True)
        return 0 if report.get("ok") else 1
    if "--batch-members" in sys.argv:
        index = sys.argv.index("--batch-members")
        if index + 1 >= len(sys.argv):
            print("usage: python3 server.py --batch-members <cohort_id>")
            return 2
        return run_batch_members_cli(sys.argv[index + 1].strip())
    if "--add-member" in sys.argv:
        index = sys.argv.index("--add-member")
        if index + 2 >= len(sys.argv):
            print('usage: python3 server.py --add-member <cohort_id> <uid>'
                  ' [--name "QA Caller"] [--role STUDENT] [--title "Batch"]')
            return 2
        cohort_arg = sys.argv[index + 1].strip()
        uid_arg = sys.argv[index + 2].strip()
        name_arg = title_arg = ""
        role_arg = "STUDENT"
        if "--name" in sys.argv:
            name_arg = sys.argv[sys.argv.index("--name") + 1]
        if "--title" in sys.argv:
            title_arg = sys.argv[sys.argv.index("--title") + 1]
        if "--role" in sys.argv:
            role_arg = sys.argv[sys.argv.index("--role") + 1]
        if not ID_RE.match(cohort_arg) or not ID_RE.match(uid_arg):
            print("error=bad_id")
            return 1
        return run_add_member_cli(cohort_arg, uid_arg, name_arg, role_arg, title_arg)
    if "--export-batch" in sys.argv:
        report = export_batch_json()
        print(json.dumps(report, ensure_ascii=False, indent=2), flush=True)
        return 0
    if "--backup" in sys.argv:
        return run_backup()
    if "--speedtest" in sys.argv:
        return run_speedtest()
    if "--notify-prune" in sys.argv:
        days = None
        dry = "--dry-run" in sys.argv
        for index, value in enumerate(sys.argv):
            if value == "--days" and index + 1 < len(sys.argv):
                try:
                    days = int(sys.argv[index + 1])
                except ValueError:
                    days = None
        report = prune_push_tokens(days=days, dry_run=dry)
        print(json.dumps(report, ensure_ascii=False, indent=2), flush=True)
        return 0 if report.get("ok") else 1
    if "--wipe-batches" in sys.argv:
        os.makedirs(DATA_DIR, exist_ok=True)
        report = wipe_files(dry_run="--dry-run" in sys.argv)
        print(json.dumps(report, ensure_ascii=False, indent=2), flush=True)
        return 0 if report.get("ok") else 1
    if "--wipe-chatdb" in sys.argv:
        init_chat_db()
        report = wipe_chatdb(dry_run="--dry-run" in sys.argv)
        print(json.dumps(report, ensure_ascii=False, indent=2), flush=True)
        return 0 if report.get("ok") else 1
    os.makedirs(DATA_DIR, exist_ok=True)
    init_chat_db()
    internal_secret()  # عشان الملف يتولّد مع بدء الخدمة (البوت بيقراه)
    LOG.info("tts: gemini %s | edge-tts %s",
             "مفتاح موجود" if tts_gemini_key() else "مفتاح مش موجود — صوت Instinct مش هيشتغل",
             "متسطّب" if tts_edge_ready() else "مش متسطّب — البديل المحلي بس")
    harden_files()     # chmod 600 على الملفات الحساسة
    start_notify_watcher()  # مراقبة طلبات الانضمام + إشعارات FCM (بتشتغل لما المفتاح يكون موجود)
    start_auto_update()     # تحديث ذاتي من فرع server-auto (توقيع RSA إلزامي)
    media_report = probe_media()
    if not media_report.get("ok"):
        LOG.warning("MEDIA DIR missing or empty: %s exists=%s files=%s"
                    " - media requests will 404",
                    MEDIA_DIR, media_report.get("exists"), media_report.get("files"))
    else:
        LOG.info("media ready: %s files=%s bytes=%s", MEDIA_DIR,
                 media_report.get("files"), media_report.get("bytes"))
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
