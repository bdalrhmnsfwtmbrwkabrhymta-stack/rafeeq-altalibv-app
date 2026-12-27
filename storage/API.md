# API.md — عقد الـAPI الكامل (سيرفر متعلم)

مرجع واحد لكل المسارات: الـbody والرد بالحرف. الباني والمدقق يقرأوا من هنا بدل ما يسألوا.
- تفاصيل نموذج بيانات الدفعة (الأدوار، الصلاحيات، المراحل): `storage/BATCH-API.md`
- تفاصيل الصوت: `storage/TTS-API.md`
- الكود نفسه: `storage/server.py` (كل مسار له دالة `handle_*` بنفس الاسم)

**النسخة:** `BUILD_TAG = 2026-12-27.1` — قارنها بـ`GET /health` → `build`.

---

## ٠) قواعد عامة

**الأساس:** `https://2009.tail8bfb3b.ts.net` (Tailscale Funnel — HTTPS بس، مفيش UDP).

**المصادقة** — السيرفر بياخد الهوية من الهيدر بس:
```
Authorization: Bearer <Firebase ID token>     ← التطبيق
Authorization: Bearer <s1.…>                  ← جلسة من POST /auth/session (١٥ دقيقة)
X-Token: <التوكن المشترك>                      ← أدوات داخلية بس
```
- أي `uid`/`sender` في الـbody **بيتجاهل** لو فيه توكن. مستحيل حد يكتب باسم حد تاني.
- التوكن المشترك (`X-Token`) بيسمح بـ`?uid=` في الـquery — للاختبار الداخلي بس، ومتقفل في الإنتاج بـ`auth_mode: firebase`.

**شكل الأخطاء** (كلها بنفس الشكل، والحالة في الـHTTP status):
```json
{"ok": false, "error": "نص عربي للمستخدم"}
```
- `401` توكن غلط/ناقص · `400` مدخلات غلط · `403` مش مسموح · `404` مش موجود · `409` تعارض/مشغول · `413` أكبر من الحد · `429` كتير أوي.
- مسارات الدفعات بترجّع `403` برسالة موحّدة + `reason`:
```json
{"ok": false, "error": "الحساب مش عضو في الدفعة دي", "reason": "not_member", "cohort": "<id>"}
```
(`reason`: `no_batch` أو `not_member` — عشان التطبيق يفرّق بين «مش موجودة» و«مش عضو» من غير ما يتسرب وجود الدفعات).

**الترقيم (pagination):** `since_id` (الأحدث من) و`before_id` (الأقدم من) و`limit` (افتراضي ٣٠، أقصى ١٠٠). الرد فيه `last_id` و`has_more`.

**الـlong-poll:** `wait` ثواني (أقصى ٢٥). بيرجع فورًا لو فيه جديد، أو بعد `wait` لو مفيش.
⚠️ **مهم للباني:** `GET /batch/<id>/messages/poll` بيصحى كمان لما **إشارة كتابة** تظهر أو تختفي — مش بس لما تيجي رسالة. يعني ممكن يرجع `count: 0` و`messages: []` ومعاه `typing: [...]`. **متعتبرهاش رسالة فاضية ولا خطأ.**

**بصمة النشر:** `GET /health` فيه `build_hash` = sha256 للملف الشغال و`build_bytes` حجمه — بيهم تعرف النسخة المنشورة فعلًا.

---

## ١) صحة وهوية

### `GET /health` (بدون توثيق)
```json
{"ok": true, "uptime": 5269.4, "build": "2026-12-27.1",
 "build_hash": "5c680980…", "build_bytes": 573761, "build_mtime": 1798354168,
 "features": ["files","chat","calls","study","sessions","notify","batch","batch-chat","tts"],
 "tts": {...}, "notify": {...}, "speedtest": {...}}
```

### `GET /whoami` (توثيق)
```json
{"ok": true, "auth": "firebase", "uid": "<uid>", "aud": "<project>", "exp": 1798363190,
 "session_exp": null, "cohorts": [], "file_scope": "cohort", "file_membership": true}
```

### `POST /auth/session`
Body: `{"cohorts": ["<id>", …]}` (حتى ٥٠) — السيرفر بيتحقق من العضوية.
```json
{"ok": true, "session": "s1.…", "uid": "<uid>", "expires_in": 900, "expires_at": 1798363190,
 "cohorts": ["<id>"], "rejected_cohorts": [], "file_scope": "cohort", "signed_url_ttl": 3600}
```

---

## ٢) ملفات

### `POST /f/sign`
Body: `{"path": "batches/<id>/x.pdf", "ttl": 3600}` →
```json
{"ok": true, "url": "/f/…?sig=…&exp=…&u=…", "absolute_url": "https://…", "path": "…",
 "expires_in": 3600, "expires_at": 1798363190}
```

### `PUT /f/<path>` — رفع (body خام، مش JSON)
```json
{"ok": true, "path": "batches/<id>/x.pdf", "size": 12345, "sha256": "…"}
```

### `GET /f/<path>` — تنزيل
إما `Authorization: Bearer …` أو رابط موقّع `?sig=&exp=&u=`. بيرجّع الملف نفسه (streaming).
الملفات بتتخزن **أصلية** (مفيش ضغط للصور ولا الفيديو).

### `DELETE /f/<path>` → `{"ok": true, "path": "…"}`

### `GET /list?prefix=batches/<id>/`
```json
{"ok": true, "files": [{"path": "…", "size": 123, "mtime": 1798354168}]}
```

---

## ٣) شات الغرف (العام)

| المسار | Body | الرد |
|---|---|---|
| `POST /msg` | `{"room","sender","sender_name","kind","body","file_path","client_id"}` | `{"ok","id","created_at","duplicate","message"}` |
| `GET /msgs?room=&since_id=&before_id=&limit=` | — | `{"ok","room","messages":[…],"count","last_id","has_more"}` |
| `GET /rooms` | — | `{"ok","rooms":[{"room","count","last_id","last"}],"count"}` |
| `POST /read` | `{"room","sender","last_id"}` | `{"ok","room","sender","last_id"}` |
| `GET /unread?room=&sender=` | — | `{"ok","unread","last_id"}` أو `{"ok","rooms":[{"room","unread","last_id"}]}` |
| `POST /react` | `{"message_id","sender","emoji"}` | `{"ok","message_id","removed","my_reaction","reactions"}` |
| `PATCH /msg/<id>` | `{"body"}` | الرسالة المعدّلة (صاحبها بس، 409 لو ممسوحة) |
| `DELETE /msg/<id>` | — | مسح ناعم (صاحبها أو `admin_uids`) |
| `POST /forward` | `{"room","sender","sender_name","message_id","client_id"}` | زي `/msg` |
| `POST /report` | `{"room","message_id","reason"}` | بلاغ (١٠/الساعة للحساب) |

`/msgs` بيرجّع كمان لكل رسالة: `attachments[]`, `reactions[]`, `reply_preview`, `forwarded_preview`.

---

## ٤) الدفعات

> التفاصيل الكاملة (الأدوار، الصلاحيات، الحقول، الحظر) في **`storage/BATCH-API.md`**. هنا الخلاصة:

| المسار | Body | الرد (أهم الحقول) |
|---|---|---|
| `GET /batch` | — | `{"ok","count","batches":[{…,"role","unread"}]}` |
| `POST /batch` | `{"title","educationalStage","gradeYear","approvalRequired","subjectNames":[],"code"?}` | `{"ok","id","code","cohort":{…,"role","code","studentsCount"}}` |
| `GET /batch/<id>` | — | `{"ok","cohort":{…,"unread"},"me":{"uid","role","canSend","canManage","canModerate","banned"},"counts":{"members","pending"}}` |
| `PATCH /batch/<id>` | `{"title"?,"pinnedNotice"?,"subjectNames"?,"approvalRequired"?,"uploadPermission"?,"imageBase64"?}` | الدفعة المعدّلة |
| `DELETE /batch/<id>` | `{"confirm":"delete"}` | `{"ok","cohort","deleted":{"members","requests","events","messages","attachments","reactions","reads","calls","notify_state","files","bytes"}}` |
| `POST /batch/join-by-code` | `{"code"}` | `{"ok","state":"JOINED"｜"PENDING","cohort"}` |
| `POST /batch/<id>/join` | — | نفس الشكل |
| `GET /batch/search?q=&limit=` | — | نتائج بالاسم/الكود (من غير كشف الأعضاء) |
| `GET /batch/<id>/members` | — | الأعضاء + الأدوار |
| `GET /batch/<id>/requests` | — | طلبات الانضمام (مشرف) |
| `POST /batch/<id>/requests/<uid>` | `{"approve":true｜false}` | قرار الطلب |
| `GET /batch/<id>/request/me?wait=20` | — | حالة طلبي أنا (long-poll اختياري) |
| `GET /batch/<id>/bans` · `POST/DELETE /batch/<id>/bans/<uid>` | — | المحظورين (مشرف) |
| `GET /batch/<id>/permissions` | — | صلاحيات الإرسال |
| `POST /batch/<id>/purge` | `{"confirm":"delete"}` | مسح ملفات الدفعة (صاحبها) |
| `GET /batch/<id>/events/poll` | — | long-poll لأحداث الدفعة (طلبات/تغييرات) |

**مهم:** `GET /batch` فيه **`unread`** لكل دفعة — التطبيق يحسب رقم الإشعارات على الأيقونة من غير ما ينزّل الرسايل.

---

## ٥) شات الدفعة

### `GET /batch/<id>/messages?since_id=&before_id=&limit=`
```json
{"ok": true, "cohort": "<id>", "messages": [ … ], "count": 30,
 "last_id": 51, "last_updated": 1798359602766, "has_more": false,
 "me": {"uid": "…", "role": "STUDENT", "canSend": true, "canModerate": false, "banned": false}}
```

### `POST /batch/<id>/messages`
Body: `{"text","attachmentType","attachmentPath","audioDurationSec","replyToId","client_id"}`
```json
{"ok": true, "duplicate": false, "id": "51",
 "message": {"id":"51","cohortId":"…","senderUid":"…","senderName":"…","senderInitial":"…",
             "text":"…","replyToId":null,"attachmentType":"NONE","attachments":[],"reactions":[]}}
```

### `GET /batch/<id>/messages/poll?since_id=&since_updated=&wait=20`
```json
{"ok": true, "cohort": "<id>", "messages": [ … ], "count": 3,
 "last_id": 51, "last_updated": 1798359602766, "initial": false, "wait": 20,
 "typing": [{"uid":"<uid>","name":"مشرف الدفعة","state":"typing","expires_in":4.2}]}
```
- `initial: true` لما `since_id` و`since_updated` الاتنين صفر — بيرجّع آخر ٥٠ رسالة.
- **`count: 0` مع `typing` غير فاضية = إشارة كتابة، مش رسالة.** رجّع الواجهة زي ما هي وكمّل الـpoll.

### `POST /batch/<id>/typing`
Body: `{"state": "typing" | "recording" | "stopped"}` (`stopped` = وقف فورًا؛ بيقبل كمان `stop`/`idle`)
```json
{"ok": true, "cohort": "<id>", "state": "typing", "expires_in": 5.0}
```
- **في الرام بس** — مفيش أي كتابة على الديسك.
- **العمر ٥ ثواني**: التطبيق يبعت `typing` كل ~٣ ثواني طول ما المستخدم بيكتب، و`stopped` أول ما يقف أو يبعت.
- الإشارة بترجع لباقي الأعضاء في `/poll` بس، ومش بترجع لصاحبها.

### `POST /batch/<id>/messages/<mid>/read`
بدون body.
```json
{"ok": true, "cohort": "<id>", "message_id": 51, "already": false, "unread": 0}
```
- صف واحد لكل (رسالة، مستخدم) — النداء التاني بيرجع `"already": true` وبينجح عادي (idempotent).
- بحدّث كمان مؤشر قراية الدفعة، فـ`unread` في `GET /batch` بيتأثر فورًا.
- رسالة مش في الدفعة → `404`.

### `POST /batch/<id>/read-all`
بدون body. قراية الدفعة كلها بنداء واحد.
```json
{"ok": true, "cohort": "<id>", "last_id": 51, "marked": 7, "unread": 0}
```
- `marked` = عدد صفوف القراية اللي اتسجلت (حد أقصى ٥٠٠٠ في النداء) — بيرجّع 0 لو كنت قاري كل حاجة.
- **الاستخدام من التطبيق:** افتح الدفعة → `read-all` مرة واحدة. للرسايل الفردية (شاشة مقفولة/إشعار) → `/read`.

### `POST /batch/<id>/messages/<mid>/react`
Body: `{"emoji": "👍"}` — نفس الإيموجي تاني = إزالة.
```json
{"ok": true, "message_id": 51, "removed": false, "my_reaction": "👍", "reactions": [ … ]}
```

### `DELETE /batch/<id>/messages/<mid>`
مسح ناعم — صاحب الرسالة أو مشرف.

---

## ٦) المكالمات (WebRTC)

### `GET /call/ice` (توثيق)
```json
{"ok": true,
 "ice_servers": [
   {"urls": ["stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"]},
   {"urls": ["turns:global.relay.metered.ca:443?transport=tcp",
             "turn:global.relay.metered.ca:443",
             "turn:global.relay.metered.ca:80"],
    "username": "…", "credential": "…"}
 ]}
```
- أول عنصر STUN (من غير credentials)، والتاني TURN (فيه `username` + `credential`).
- الشكل ثابت مهما كان مزوّد الـTURN (API مزوّد / TURN REST / credentials ثابتة) — **مفيش أي تغيير مطلوب في التطبيق لو المزوّد اتغيّر**.
- الـTURN على ٤٤٣ (TLS/TCP) + ٤٤٣ UDP + ٨٠ UDP — عشان يعدّي الشبكات المقفولة.

| المسار | Body | الرد |
|---|---|---|
| `POST /call/start` | `{"room","to","client_id"}` | `{"ok","call_id","duplicate","call":{…}}` — `409` لو مشغول |
| `POST /call/signal` | `{"call_id","type","payload"}` — `type`: `accept｜reject｜busy｜offer｜answer｜ice｜hangup` | `{"ok","signal_id","call":{…}}` |
| `GET /call/poll?call_id=&since_id=&wait=20` | — | `{"ok","call":{…},"signals":[…],"last_id"}` |
| `GET /call/incoming` | — | مكالمة داخلة دلوقتي (peek) |

مكالمات الغرف (٦ أفراد كحد أقصى): `/call/room/start`, `/call/room/join`, `/call/room/signal`, `/call/room/leave`.

---

## ٧) إشعارات

| المسار | Body | الرد |
|---|---|---|
| `POST /notify` | `{"event","cohort",…}` أو `{"to_uid","title","body"}` | إشعار FCM |
| `POST /notify/token` | `{"token","platform"}` | تسجيل جهاز (محلي، من غير Firestore) |
| `DELETE /notify/token` | `{"token"}` | إلغاء التسجيل |
| `GET /notify/status` | — | متظبط؟ شغال؟ (مش بيسرّب المفتاح) |
| `POST /notify/prune` | — | تنضيف توكنات قديمة/محذوفة |

---

## ٨) صوت

| المسار | ملاحظات |
|---|---|
| `GET /tts?text=&voice=achird｜salma｜shakir&rate=` | بيرجّع الصوت نفسه (WAV من Gemini، وMP3 من edge-tts كبديل). التفاصيل في `TTS-API.md` |
| `GET /tts/voices` | `{"ok","default","max_chars","engine","engines","gemini","edge_ready","edge_enabled","cache","fallback","fallbacks","voices":[…]}` |

---

## ٩) الأدمن (`X-Admin-Token`)

كل مسارات `/admin/*` محتاجة `X-Admin-Token: <admin_token>`. لو `admin_token` فاضي في `config.json` كلها بترجع **404** (كأنها مش موجودة). **مفيش أي مسار تنفيذ أوامر.**

| المسار | بيعمل إيه |
|---|---|
| `GET /admin/build` · `GET /admin/db-stats` · `GET /admin/sysinfo` · `GET /admin/watchdog` | قراية حالة |
| `GET /admin/setup-status` | آخر تثبيت + آخر ٤٠ سطر لوج |
| `GET /admin/cohorts` · `DELETE /admin/cohorts/<id>` | إدارة الدفعات |
| `POST /admin/deploy` | `{"sha","sha256","confirm":"deploy"}` — ينزّل `storage/server.py` من كوميت، يتأكد من sha256، نسخة احتياطية، استبدال ذرّي، restart (ولو الـrestart فشل بيرجّع القديم) |
| `POST /admin/setup` | `{"name","sha","confirm":"run"}` — يشغّل `setup-<name>.sh` من الكوميت (الاسم من whitelist بس) |
| `POST /admin/call-turn` | `{"confirm":"run","urls","username","credential"}` أو `{"confirm":"run","api_url","api_key"}` — بيكتب مفاتيح الـTURN في `config.json` (صلاحية ٦٠٠)، والرد بوليانز وأطوال بس |
| `POST /admin/accounts/purge` | `{"confirm":"delete"}` — حذف حسابات example.com |

---

## ١٠) ملاحظات للباني

1. **الـlong-poll** بيرجع `count: 0` + `typing: [...]` من غير رسالة — ده طبيعي.
2. **الكتابة:** `typing` كل ~٣ ثواني، والعمر ٥ ثواني. لو النت قطع، الإشارة بتختفي لوحدها — مش محتاج تنضيف.
3. **القراية:** `read-all` عند فتح الدفعة، و`/messages/<mid>/read` للرسايل اللي تظهر في إشعار أو شاشة مقفولة.
4. **`unread`** في `GET /batch` هو المصدر الوحيد لرقم الإشعارات — مش محتاج تنزّل رسايل.
5. **الهوية من التوكن بس** — أي `sender`/`uid` في الـbody بيتجاهل.
6. **الملفات أصلية** — مفيش ضغط. ارفع زي ما هو، والحد الأقصى في `PUT /f/`.
7. **`409`** في `/call/start` = مشغول في مكالمة تانية.
