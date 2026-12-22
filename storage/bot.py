#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""بوت متعلم (@motaaalim_helper_bot) — Python stdlib بس، من غير أي pip.

    python3 ~/rafiq-server/bot.py

بيشتغل بـ long polling على تليجرام، وبيتكلم مع سيرفر متعلم على 127.0.0.1:8088
بالسِر الداخلي (~/rafiq-server/internal.secret). مبياخدش أي رقم تليفون من حد:
الربط بكود لمرة واحدة بيتولّد من التطبيق.

الملفات:
    ~/rafiq-server/telegram.token   توكن البوت (0600)
    ~/rafiq-server/internal.secret  السر الداخلي مع السيرفر (0600)
    ~/rafiq-server/bot.db           حالة البوت (SQLite)
    ./content/*.txt                 نصوص القرآن (الكهف، آية الكرسي، المعوذات)

التوقيت: بيحسب بتوقيت القاهرة من zoneinfo، مش بتوقيت الجهاز.
"""

import json
import logging
import logging.handlers
import os
import sqlite3
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timedelta

try:
    from zoneinfo import ZoneInfo
    TZINFO = ZoneInfo("Africa/Cairo")
except Exception:  # noqa: BLE001
    TZINFO = None

HERE = os.path.dirname(os.path.abspath(__file__))
BASE_DIR = os.environ.get("RAFIQ_HOME") or os.path.join(os.path.expanduser("~"), "rafiq-server")
TOKEN_FILE = os.environ.get("RAFIQ_BOT_TOKEN_FILE") or os.path.join(BASE_DIR, "telegram.token")
SECRET_FILE = os.environ.get("RAFIQ_INTERNAL_SECRET_FILE") or os.path.join(BASE_DIR, "internal.secret")
DB_FILE = os.environ.get("RAFIQ_BOT_DB") or os.path.join(BASE_DIR, "bot.db")
LOG_FILE = os.environ.get("RAFIQ_BOT_LOG") or os.path.join(BASE_DIR, "bot.log")
CONTENT_DIR = os.environ.get("RAFIQ_BOT_CONTENT") or os.path.join(HERE, "content")
ASSETS_DIR = os.environ.get("RAFIQ_BOT_ASSETS") or os.path.join(HERE, "assets")
SERVER = os.environ.get("RAFIQ_SERVER", "http://127.0.0.1:8088").rstrip("/")
API_BASE = os.environ.get("RAFIQ_TELEGRAM_API", "https://api.telegram.org")
POLL_TIMEOUT = 25
TICK_SECONDS = 30
NAG_EVERY = 20 * 60
NAG_MAX = 6
BOT_NOW = None          # للاختبارات: ثواني epoch
SCHEDULE_TTL = 300

# مواعيد ثابتة بتوقيت القاهرة
MORNING_AT = (7, 0)
EVENING_AT = (17, 0)
SALAWAT_AT = ((5, 30), (12, 30), (18, 0))
FRIDAY_KAHF_AT = (8, 0)
READY_AT = (9, 0)

LOG = logging.getLogger("mutaalim-bot")


def setup_logging():
    os.makedirs(BASE_DIR, exist_ok=True)
    LOG.setLevel(logging.INFO)
    handler = logging.handlers.RotatingFileHandler(
        LOG_FILE, maxBytes=2 * 1024 * 1024, backupCount=2, encoding="utf-8")
    handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(message)s"))
    LOG.addHandler(handler)
    return LOG


def read_file(path):
    try:
        with open(path, "r", encoding="utf-8") as handle:
            return handle.read().strip()
    except OSError:
        return ""


TOKEN = read_file(TOKEN_FILE)
SECRET = read_file(SECRET_FILE)


def now():
    if BOT_NOW:
        return datetime.fromtimestamp(BOT_NOW, TZINFO) if TZINFO else datetime.now()
    return datetime.now(TZINFO) if TZINFO else datetime.now()


def today_key(moment=None):
    return (moment or now()).strftime("%Y-%m-%d")


def app_day(moment):
    """١=السبت … ٧=الجمعة (نفس ترتيب جدول التطبيق)."""
    return ((moment.weekday() - 5) % 7) + 1


# ---------------- قاعدة بيانات البوت ----------------
_DB_LOCK = threading.Lock()
_DB = {"conn": None}

SCHEMA = (
    """
    CREATE TABLE IF NOT EXISTS chats (
        chat_id   INTEGER PRIMARY KEY,
        uid       TEXT,
        phone     TEXT,
        linked_at INTEGER,
        paused    INTEGER NOT NULL DEFAULT 0,
        created_at INTEGER NOT NULL,
        last_seen  INTEGER
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS daily (
        chat_id INTEGER NOT NULL,
        day     TEXT    NOT NULL,
        kind    TEXT    NOT NULL,
        PRIMARY KEY (chat_id, day, kind)
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS nags (
        chat_id INTEGER NOT NULL,
        day     TEXT    NOT NULL,
        session TEXT    NOT NULL,
        count   INTEGER NOT NULL DEFAULT 0,
        last_at INTEGER NOT NULL DEFAULT 0,
        done    INTEGER NOT NULL DEFAULT 0,
        PRIMARY KEY (chat_id, day, session)
    )
    """,
    "CREATE TABLE IF NOT EXISTS kv (k TEXT PRIMARY KEY, v TEXT)",
)


def db():
    if _DB["conn"] is None:
        os.makedirs(BASE_DIR, exist_ok=True)
        conn = sqlite3.connect(DB_FILE, timeout=15, isolation_level=None, check_same_thread=False)
        conn.row_factory = sqlite3.Row
        conn.execute("PRAGMA journal_mode=WAL")
        conn.execute("PRAGMA busy_timeout=5000")
        for statement in SCHEMA:
            conn.execute(statement)
        _DB["conn"] = conn
    return _DB["conn"]


def kv_get(key, default=""):
    with _DB_LOCK:
        row = db().execute("SELECT v FROM kv WHERE k = ?", (key,)).fetchone()
    return row["v"] if row else default


def kv_set(key, value):
    with _DB_LOCK:
        db().execute("INSERT INTO kv (k, v) VALUES (?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v",
                     (key, str(value)))


def get_chat(chat_id):
    with _DB_LOCK:
        return db().execute("SELECT * FROM chats WHERE chat_id = ?", (chat_id,)).fetchone()


def upsert_chat(chat_id, uid=None, phone=None):
    stamp = int(time.time())
    with _DB_LOCK:
        conn = db()
        conn.execute(
            """
            INSERT INTO chats (chat_id, uid, phone, linked_at, paused, created_at, last_seen)
            VALUES (?, ?, ?, ?, 0, ?, ?)
            ON CONFLICT(chat_id) DO UPDATE SET
                uid = COALESCE(excluded.uid, chats.uid),
                phone = COALESCE(excluded.phone, chats.phone),
                linked_at = COALESCE(excluded.linked_at, chats.linked_at),
                last_seen = excluded.last_seen
            """,
            (chat_id, uid, phone, stamp if uid else None, stamp, stamp),
        )


def linked_chats():
    with _DB_LOCK:
        return db().execute(
            "SELECT * FROM chats WHERE uid IS NOT NULL AND uid <> '' AND paused = 0").fetchall()


def set_paused(chat_id, paused):
    with _DB_LOCK:
        db().execute("UPDATE chats SET paused = ? WHERE chat_id = ?", (1 if paused else 0, chat_id))


def once_per_day(chat_id, kind, moment=None):
    """بيرجّع True أول مرة في اليوم بس."""
    day = today_key(moment)
    with _DB_LOCK:
        conn = db()
        try:
            conn.execute("INSERT INTO daily (chat_id, day, kind) VALUES (?, ?, ?)", (chat_id, day, kind))
            return True
        except sqlite3.IntegrityError:
            return False


def nag_row(chat_id, day, session):
    with _DB_LOCK:
        return db().execute(
            "SELECT * FROM nags WHERE chat_id = ? AND day = ? AND session = ?",
            (chat_id, day, session)).fetchone()


def nag_create(chat_id, day, session):
    with _DB_LOCK:
        db().execute(
            "INSERT OR IGNORE INTO nags (chat_id, day, session, count, last_at, done) VALUES (?, ?, ?, 0, 0, 0)",
            (chat_id, day, session))


def nag_update(chat_id, day, session, count=None, last_at=None, done=None):
    sets, values = [], []
    if count is not None:
        sets.append("count = ?")
        values.append(count)
    if last_at is not None:
        sets.append("last_at = ?")
        values.append(last_at)
    if done is not None:
        sets.append("done = ?")
        values.append(done)
    if not sets:
        return
    values.extend([chat_id, day, session])
    with _DB_LOCK:
        db().execute("UPDATE nags SET %s WHERE chat_id = ? AND day = ? AND session = ?" % ", ".join(sets),
                     tuple(values))


def open_nags(chat_id, day):
    with _DB_LOCK:
        return db().execute(
            "SELECT * FROM nags WHERE chat_id = ? AND day = ? AND done = 0 ORDER BY session",
            (chat_id, day)).fetchall()


# ---------------- تليجرام ----------------
def tg(method, **params):
    """نداء Telegram API. بيرجّع النتيجة أو None."""
    if not TOKEN:
        LOG.warning("التوكن مش موجود — مش هبعت %s", method)
        return None
    url = "%s/bot%s/%s" % (API_BASE, TOKEN, method)
    payload = json.dumps(params, ensure_ascii=False).encode("utf-8") if params else b"{}"
    request = urllib.request.Request(url, data=payload, headers={"Content-Type": "application/json"},
                                     method="POST")
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            data = json.loads(response.read().decode("utf-8"))
        if not data.get("ok"):
            LOG.warning("تليجرام رفض %s: %s", method, data.get("description"))
            return None
        return data.get("result")
    except urllib.error.HTTPError as error:
        try:
            body = json.loads(error.read().decode("utf-8"))
            LOG.warning("تليجرام %s فشل: %s", method, body.get("description"))
        except Exception:  # noqa: BLE001
            LOG.warning("تليجرام %s فشل: %s", method, error.code)
        return None
    except Exception as error:  # noqa: BLE001
        LOG.warning("تليجرام %s فشل: %s", method, error)
        return None


def send(chat_id, text, buttons=None, photo=None, document=None):
    params = {"chat_id": chat_id}
    if photo:
        params["photo"] = photo
        params["caption"] = text[:1000]
    elif document:
        params["document"] = document
        params["caption"] = text[:1000]
    else:
        params["text"] = text[:4000]
    if buttons:
        params["reply_markup"] = {"inline_keyboard": buttons}
    method = "sendPhoto" if photo else ("sendDocument" if document else "sendMessage")
    return tg(method, **params)


def send_long(chat_id, text, chunk=3800):
    """نص طويل (زي سورة الكهف) على أجزاء."""
    parts = []
    while text:
        if len(text) <= chunk:
            parts.append(text)
            break
        cut = text.rfind("\n", 0, chunk)
        if cut < chunk // 2:
            cut = chunk
        parts.append(text[:cut])
        text = text[cut:].lstrip("\n")
    for index, part in enumerate(parts):
        send(chat_id, part)
        if index + 1 < len(parts):
            time.sleep(1.1)


def _multipart(fields, file_field, file_path):
    boundary = "----mutaalim" + os.urandom(10).hex()
    chunks = []
    for key, value in fields.items():
        chunks.append(("--%s\r\nContent-Disposition: form-data; name=\"%s\"\r\n\r\n%s\r\n"
                       % (boundary, key, value)).encode("utf-8"))
    name = os.path.basename(file_path)
    kind = "image/jpeg" if name.lower().endswith((".jpg", ".jpeg")) else "application/pdf"
    chunks.append(("--%s\r\nContent-Disposition: form-data; name=\"%s\"; filename=\"%s\"\r\n"
                   "Content-Type: %s\r\n\r\n" % (boundary, file_field, name, kind)).encode("utf-8"))
    with open(file_path, "rb") as handle:
        chunks.append(handle.read())
    chunks.append(("\r\n--%s--\r\n" % boundary).encode("utf-8"))
    return b"".join(chunks), "multipart/form-data; boundary=" + boundary


def tg_upload(method, chat_id, file_path, field="document", caption=""):
    """رفع ملف لتليجرام (multipart) — sendDocument/sendPhoto."""
    if not TOKEN:
        LOG.warning("التوكن مش موجود — مش هرفع %s", file_path)
        return None
    fields = {"chat_id": str(chat_id)}
    if caption:
        fields["caption"] = caption[:1000]
    body, content_type = _multipart(fields, field, file_path)
    url = "%s/bot%s/%s" % (API_BASE, TOKEN, method)
    request = urllib.request.Request(url, data=body, headers={"Content-Type": content_type},
                                     method="POST")
    try:
        with urllib.request.urlopen(request, timeout=180) as response:
            data = json.loads(response.read().decode("utf-8"))
        if not data.get("ok"):
            LOG.warning("تليجرام رفض رفع %s: %s", file_path, data.get("description"))
            return None
        return data.get("result")
    except Exception as error:  # noqa: BLE001
        LOG.warning("رفع %s فشل: %s", file_path, error)
        return None


def send_file(chat_id, file_path, caption="", cache_key=None, photo=False):
    """بيبعت ملف، وبيحفظ file_id بعد أول مرة عشان ما نرفعوش تاني."""
    method = "sendPhoto" if photo else "sendDocument"
    field = "photo" if photo else "document"
    stamp = "%s:%s" % (os.path.getsize(file_path), int(os.path.getmtime(file_path))) \
        if os.path.exists(file_path) else ""
    if cache_key and stamp:
        cached = kv_get("file_id:%s" % cache_key)
        if cached and kv_get("file_stamp:%s" % cache_key) == stamp:
            result = tg(method, chat_id=chat_id, **{field: cached, "caption": caption[:1000]})
            if result:
                LOG.info("اتبعت %s بالـfile_id المحفوظ", cache_key)
                return result
            LOG.warning("file_id المحفوظ مش شغال لـ%s — هرفع من جديد", cache_key)
    if not stamp:
        LOG.warning("الملف مش موجود: %s", file_path)
        return None
    result = tg_upload(method, chat_id, file_path, field=field, caption=caption)
    if result and cache_key:
        file_id = (result.get(field) or {}).get("file_id")
        if file_id:
            kv_set("file_id:%s" % cache_key, file_id)
            kv_set("file_stamp:%s" % cache_key, stamp)
            LOG.info("file_id جديد لـ%s: %s", cache_key, file_id)
    return result


# ---------------- سيرفر متعلم ----------------
def server_call(method, path, body=None):
    if not SECRET:
        LOG.warning("السر الداخلي مش موجود")
        return None
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    headers = {"X-Internal": SECRET}
    if data:
        headers["Content-Type"] = "application/json"
    request = urllib.request.Request(SERVER + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            return json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        try:
            return json.loads(error.read().decode("utf-8"))
        except Exception:  # noqa: BLE001
            return {"ok": False, "error": "HTTP %s" % error.code}
    except Exception as error:  # noqa: BLE001
        LOG.warning("سيرفر متعلم فشل: %s", error)
        return None


_SCHEDULE_CACHE = {}


def schedule_for(uid):
    cached = _SCHEDULE_CACHE.get(uid)
    stamp = time.time()
    if cached and stamp - cached[0] < SCHEDULE_TTL:
        return cached[1]
    payload = server_call("GET", "/schedule?uid=" + urllib.parse.quote(uid))
    sessions = (payload or {}).get("sessions") or []
    _SCHEDULE_CACHE[uid] = (stamp, sessions)
    return sessions


def claim_code(code, chat_id, phone=None):
    return server_call("POST", "/link/claim", {"code": code, "chat_id": chat_id, "phone": phone})


# ---------------- المحتوى ----------------
def content(name):
    return read_file(os.path.join(CONTENT_DIR, name))


MORNING = """🌅 أذكار الصباح — متعلم

أصبحنا وأصبح الملك لله، والحمد لله، لا إله إلا الله وحده لا شريك له.

اللهم بك أصبحنا، وبك أمسينا، وبك نحيا، وبك نموت، وإليك النشور.

اللهم أنت ربي لا إله إلا أنت، خلقتني وأنا عبدك، وأنا على عهدك ووعدك ما استطعت، أعوذ بك من شر ما صنعت، أبوء لك بنعمتك علي، وأبوء بذنبي فاغفر لي، فإنه لا يغفر الذنوب إلا أنت.

اللهم إني أسألك العفو والعافية في الدنيا والآخرة.

بسم الله الذي لا يضر مع اسمه شيء في الأرض ولا في السماء وهو السميع العليم. (ثلاث مرات)

حسبي الله لا إله إلا هو، عليه توكلت، وهو رب العرش العظيم. (سبع مرات)

رضيت بالله ربا، وبالإسلام دينا، وبمحمد ﷺ نبيا. (ثلاث مرات)"""

EVENING = """🌆 أذكار المساء — متعلم

أمسينا وأمسى الملك لله، والحمد لله، لا إله إلا الله وحده لا شريك له.

اللهم بك أمسينا، وبك أصبحنا، وبك نحيا، وبك نموت، وإليك المصير.

اللهم أنت ربي لا إله إلا أنت، خلقتني وأنا عبدك، وأنا على عهدك ووعدك ما استطعت، أعوذ بك من شر ما صنعت، أبوء لك بنعمتك علي، وأبوء بذنبي فاغفر لي، فإنه لا يغفر الذنوب إلا أنت.

اللهم إني أسألك العفو والعافية في الدنيا والآخرة.

بسم الله الذي لا يضر مع اسمه شيء في الأرض ولا في السماء وهو السميع العليم. (ثلاث مرات)

حسبي الله لا إله إلا هو، عليه توكلت، وهو رب العرش العظيم. (سبع مرات)"""

SALAWAT = """🌸 صلي على النبي ﷺ

اللهم صل وسلم وبارك على نبينا محمد وعلى آله وصحبه أجمعين.

﴿إِنَّ اللَّهَ وَمَلَائِكَتَهُ يُصَلُّونَ عَلَى النَّبِيِّ يَا أَيُّهَا الَّذِينَ آمَنُوا صَلُّوا عَلَيْهِ وَسَلِّمُوا تَسْلِيمًا﴾"""

READY = """⚡ جاهز يا بطل؟

يلا نبدأ مذاكرة — ٢٥ دقيقة تركيز وبعدها راحة قصيرة.
افتح التطبيق وسجّل جلستك، وأنا هسألك بعدين: ذاكرت ولا لأ؟"""

FRIDAY_INTRO = """🕌 جمعة مباركة — متعلم

النهاردة يوم الجمعة، ويوم الجمعة فيه ساعة إجابة، ومن أعظم سننه:
• الإكثار من الصلاة على النبي ﷺ
• قراءة سورة الكهف
• قراءة آية الكرسي

هبعتلك دلوقتي آية الكرسي وسورة الكهف. اقرأهم بهدوء، ولو عايز تحفظ جزء منهم ابدأ بأول ١٠ آيات."""


# ---------------- المنطق ----------------
def sessions_today(sessions, moment):
    day = app_day(moment)
    return [item for item in sessions if int(item.get("day") or 0) == day]


def session_key(item):
    return "%s|%s" % (item.get("start", ""), item.get("subject", ""))


def minutes_since_start(item, moment):
    try:
        hour, minute = [int(part) for part in str(item.get("start", "00:00")).split(":")]
    except (TypeError, ValueError):
        return None
    start = moment.replace(hour=hour, minute=minute, second=0, microsecond=0)
    return int((moment - start).total_seconds() // 60)


def handle_start(chat_id, code, full_name):
    if not code:
        upsert_chat(chat_id)
        row = get_chat(chat_id)
        if row and row["uid"]:
            send(chat_id, "أهلاً بيك تاني 👋\nحسابك مربوط بالفعل.")
        else:
            send(chat_id, "أهلاً بيك في بوت متعلم 🎓\n\n"
                          "علشان أبعتهولك تذكيرات مذاكرتك وأذكارك، لازم تربط حسابك:\n"
                          "افتح تطبيق متعلم ← الإعدادات ← «ربط تليجرام» ← وابعتلي الكود اللي هيظهرلك هنا.")
        return

    result = claim_code(code, chat_id)
    if result and result.get("ok"):
        upsert_chat(chat_id, uid=result.get("uid"))
        send(chat_id, "تم ربط حسابك ✅\n\n"
                      "من دلوقتي هبعتلك:\n"
                      "• تذكير بمواعيد مذاكرتك من جدولك في التطبيق\n"
                      "• أذكار الصباح والمساء\n"
                      "• الصلاة على النبي ﷺ ٣ مرات في اليوم\n"
                      "• سورة الكهف وآية الكرسي كل جمعة\n\n"
                      "اكتب /help لو عايز تعرف الأوامر.")
        LOG.info("ربط شات %s بالحساب %s", chat_id, result.get("uid"))
    else:
        error = (result or {}).get("error") or "الكود غلط"
        send(chat_id, "❌ مش قادر أربط الحساب: %s\n\n"
                      "اطلب كود جديد من التطبيق (الإعدادات ← ربط تليجرام) وجرب تاني." % error)


HELP = """📖 أوامر بوت متعلم

/today — مذاكرة النهاردة
/schedule — جدول الأسبوع
/athkar — أذكار الصباح والمساء
/friday — الكهف وآية الكرسي
/stop — إيقاف التذكيرات مؤقتًا
/resume — رجوع التذكيرات
/help — القائمة دي"""


def show_today(chat_id, row):
    if not row or not row["uid"]:
        send(chat_id, "محتاج تربط حسابك الأول — افتح التطبيق ← الإعدادات ← ربط تليجرام.")
        return
    moment = now()
    items = sessions_today(schedule_for(row["uid"]), moment)
    if not items:
        send(chat_id, "مفيش جلسات مذاكرة النهاردة في جدولك.\n"
                      "لو ده غلط، عدّل الجدول في التطبيق وهيتحدّث لوحده.")
        return
    lines = ["📅 مذاكرة النهاردة:"]
    for item in sorted(items, key=lambda entry: entry.get("start", "")):
        lines.append("• %s — %s (%s إلى %s)" % (item.get("subject"), item.get("start"),
                                                 item.get("start"), item.get("end")))
    send(chat_id, "\n".join(lines))


def show_schedule(chat_id, row):
    if not row or not row["uid"]:
        send(chat_id, "محتاج تربط حسابك الأول — افتح التطبيق ← الإعدادات ← ربط تليجرام.")
        return
    sessions = schedule_for(row["uid"])
    if not sessions:
        send(chat_id, "جدولك فاضي. اعمل جدول في التطبيق وهو هيتزامن معايا.")
        return
    names = {1: "السبت", 2: "الأحد", 3: "الاثنين", 4: "الثلاثاء", 5: "الأربعاء", 6: "الخميس", 7: "الجمعة"}
    lines = ["🗓 جدول الأسبوع:"]
    for day in range(1, 8):
        items = sorted([item for item in sessions if int(item.get("day") or 0) == day],
                       key=lambda entry: entry.get("start", ""))
        if not items:
            continue
        lines.append("\n%s:" % names[day])
        for item in items:
            lines.append("• %s — %s" % (item.get("start"), item.get("subject")))
    send(chat_id, "\n".join(lines))


def send_friday(chat_id):
    send(chat_id, FRIDAY_INTRO)
    time.sleep(0.5)
    kursi_image = os.path.join(ASSETS_DIR, "ayat_alkursi.jpg")
    if os.path.exists(kursi_image):
        send_file(chat_id, kursi_image, caption="آية الكرسي", cache_key="ayat_alkursi_img", photo=True)
    else:
        send(chat_id, content("ayat_alkursi.txt"))
    time.sleep(0.5)
    sura_pdf = os.path.join(ASSETS_DIR, "sura18.pdf")
    if os.path.exists(sura_pdf):
        send_file(chat_id, sura_pdf, caption="سورة الكهف — اقرأها بهدوء ☕",
                  cache_key="sura18_pdf")
    else:
        send_long(chat_id, content("alkahf.txt"))


def handle_update(update):
    """بيتعامل مع تحديث واحد من تليجرام."""
    if "callback_query" in update:
        query = update["callback_query"]
        data = (query.get("data") or "").strip()
        chat_id = ((query.get("message") or {}).get("chat") or {}).get("id")
        tg("answerCallbackQuery", callback_query_id=query.get("id"))
        if not chat_id:
            return
        moment = now()
        day = today_key(moment)
        if data.startswith("done:"):
            key = data[5:]
            nag_create(chat_id, day, key)
            nag_update(chat_id, day, key, done=1)
            send(chat_id, "الله ينور عليك 👏 سجّل جلستك في التطبيق كمان.")
        elif data.startswith("later:"):
            key = data[6:]
            nag_create(chat_id, day, key)
            nag_update(chat_id, day, key, last_at=int(time.time()))
            send(chat_id, "تمام، هفكّرك تاني بعد ٢٠ دقيقة ⏰")
        elif data == "athkar_morning":
            send(chat_id, MORNING)
            send(chat_id, content("ayat_alkursi.txt"))
            send(chat_id, content("muawwidhat.txt"))
        elif data == "athkar_evening":
            send(chat_id, EVENING)
        return

    message = update.get("message") or {}
    chat = message.get("chat") or {}
    chat_id = chat.get("id")
    if not chat_id:
        return
    if chat.get("type") != "private":
        return
    text = (message.get("text") or "").strip()
    full_name = " ".join(filter(None, [chat.get("first_name"), chat.get("last_name")])) or "صديقنا"

    if text.startswith("/start"):
        parts = text.split(maxsplit=1)
        code = parts[1].strip().upper() if len(parts) > 1 else ""
        handle_start(chat_id, code, full_name)
        return

    row = get_chat(chat_id)
    if text.startswith("/help"):
        send(chat_id, HELP)
    elif text.startswith("/today"):
        show_today(chat_id, row)
    elif text.startswith("/schedule"):
        show_schedule(chat_id, row)
    elif text.startswith("/athkar"):
        send(chat_id, MORNING, buttons=[[{"text": "🌆 أذكار المساء", "callback_data": "athkar_evening"}]])
        send(chat_id, content("ayat_alkursi.txt"))
        send(chat_id, content("muawwidhat.txt"))
    elif text.startswith("/friday"):
        send_friday(chat_id)
    elif text.startswith("/stop"):
        set_paused(chat_id, True)
        send(chat_id, "وقفت التذكيرات ⏸\nاكتب /resume لما تحب ترجعها.")
    elif text.startswith("/resume"):
        set_paused(chat_id, False)
        send(chat_id, "رجّعت التذكيرات ▶️")
    else:
        # كود ربط من غير /start
        if len(text) == 8 and text.upper().isalnum() and (not row or not row["uid"]):
            handle_start(chat_id, text.upper(), full_name)
        else:
            send(chat_id, "مش فاهم الرسالة 🤔\nاكتب /help لو عايز القائمة.")


def tick():
    """بيتنادى كل نص دقيقة تقريبًا: تذكيرات الجدول + الأذكار اليومية."""
    moment = now()
    day = today_key(moment)
    hh, mm = moment.hour, moment.minute
    weekday = app_day(moment)

    for row in linked_chats():
        chat_id = row["chat_id"]
        try:
            # أذكار الصباح
            if (hh, mm) >= MORNING_AT and once_per_day(chat_id, "morning", moment):
                send(chat_id, MORNING)
                send(chat_id, content("ayat_alkursi.txt"))
                send(chat_id, content("muawwidhat.txt"))
                yesterday = today_key(moment - timedelta(days=1))
                missed = [nag["session"].split("|")[-1] for nag in open_nags(chat_id, yesterday)
                          if nag["count"] >= NAG_MAX]
                if missed:
                    send(chat_id, "📌 امبارح ما ذاكرتش: " + "، ".join(missed[:5]) +
                         "\nالنهاردة يوم جديد — نبدأ صح؟")

            # أذكار المساء
            if (hh, mm) >= EVENING_AT and once_per_day(chat_id, "evening", moment):
                send(chat_id, EVENING)

            # الصلاة على النبي ﷺ
            for index, slot in enumerate(SALAWAT_AT):
                if (hh, mm) >= slot and once_per_day(chat_id, "salawat%d" % index, moment):
                    send(chat_id, SALAWAT)

            # الجمعة
            if weekday == 7 and (hh, mm) >= FRIDAY_KAHF_AT and once_per_day(chat_id, "friday", moment):
                send_friday(chat_id)

            sessions = sessions_today(schedule_for(row["uid"]), moment)

            # تذكير بمواعيد الجلسات
            for item in sessions:
                key = session_key(item)
                delta = minutes_since_start(item, moment)
                if delta is None or delta < 0 or delta > 2:
                    continue
                nag_create(chat_id, day, key)
                if once_per_day(chat_id, "rem:" + key, moment):
                    send(chat_id,
                         "⏰ معاد المذاكرة دلوقتي\n\n• %s — من %s إلى %s\n\n%s"
                         % (item.get("subject"), item.get("start"), item.get("end"), READY),
                         buttons=[[{"text": "ذاكرت ✅", "callback_data": "done:" + key},
                                   {"text": "بعد شوية ⏰", "callback_data": "later:" + key}]])

            # تنبيه لو مفيش جلسات النهاردة
            if not sessions and (hh, mm) >= READY_AT and once_per_day(chat_id, "ready", moment):
                send(chat_id, "مفيش جلسات في جدولك النهاردة.\nعايز تحدد جلسة؟ افتح التطبيق وحدّد موعد.")

            # النقّ المستمر لحد ما يقول ذاكرت
            stamp = int(time.time())
            for nag in open_nags(chat_id, day):
                if nag["count"] >= NAG_MAX:
                    continue
                if stamp - nag["last_at"] < NAG_EVERY:
                    continue
                subject = nag["session"].split("|")[-1]
                count = nag["count"] + 1
                nag_update(chat_id, day, nag["session"], count=count, last_at=stamp)
                if count >= NAG_MAX:
                    send(chat_id, "بنتكلم بجد 😅 %s لسه ما اتذاكرتش.\n"
                                  "مش هزنّ عليك تاني النهاردة — بس أنا فاكرها." % subject)
                else:
                    send(chat_id, "انت لسه ما ذاكرتش %s — قوم ذاكر 💪" % subject,
                         buttons=[[{"text": "ذاكرت ✅", "callback_data": "done:" + nag["session"]},
                                   {"text": "بعد شوية ⏰", "callback_data": "later:" + nag["session"]}]])
        except Exception as error:  # noqa: BLE001
            LOG.warning("خطأ في شات %s: %s", chat_id, error)


def poll_loop():
    offset = int(kv_get("update_offset", "0") or 0)
    while True:
        try:
            updates = tg("getUpdates", offset=offset, timeout=POLL_TIMEOUT,
                         allowed_updates=["message", "callback_query"])
            for update in updates or []:
                offset = int(update.get("update_id", offset)) + 1
                kv_set("update_offset", offset)
                try:
                    handle_update(update)
                except Exception as error:  # noqa: BLE001
                    LOG.warning("تحديث فشل: %s", error)
        except Exception as error:  # noqa: BLE001
            LOG.warning("polling فشل: %s", error)
            time.sleep(5)


def tick_loop():
    while True:
        try:
            tick()
        except Exception as error:  # noqa: BLE001
            LOG.warning("tick فشل: %s", error)
        time.sleep(TICK_SECONDS)


def main():
    setup_logging()
    if not TOKEN:
        print("التوكن مش موجود في %s — شغّل install-bot.sh الأول." % TOKEN_FILE, flush=True)
        return 1
    if not SECRET:
        print("السر الداخلي مش موجود في %s — شغّل install.sh للسيرفر الأول." % SECRET_FILE, flush=True)
        return 1
    db()
    # لو فيه webhook متسجل على نفس التوكن، getUpdates بيرجع 409 للأبد — بنشيله
    tg("deleteWebhook", drop_pending_updates=False)
    me = tg("getMe") or {}
    if not me.get("id"):
        print("تليجرام رفض التوكن — اتأكد منه في %s." % TOKEN_FILE, flush=True)
        return 1
    LOG.info("بدء البوت @%s (id=%s)", me.get("username"), me.get("id"))
    print("بوت متعلم شغال على @%s" % me.get("username"), flush=True)
    threading.Thread(target=tick_loop, daemon=True).start()
    poll_loop()
    return 0


if __name__ == "__main__":
    sys.exit(main())
