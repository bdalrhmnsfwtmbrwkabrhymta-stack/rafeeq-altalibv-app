# ربط التطبيق بسيرفر متعلم — ورقة واحدة

**الرابط:** `https://2009.tail8bfb3b.ts.net` (Tailscale Funnel) — كل الطلبات والردود JSON UTF-8.
**التخزين:** على لابتوب المستخدم، `~/rafiq-server/data` — الملفات بتتخزن **أصلية زي ما هي، مفيش أي ضغط ولا معالجة على السيرفر**.

## التوثيق

- **التطبيق:** `Authorization: Bearer <Firebase ID token>` — السيرفر بياخد الـ`uid` من التوكن وبيتجاهل أي `sender` جاي من التطبيق.
- **التجربة الداخلية:** `X-Token: <التوكن المشترك>` (من `~/rafiq-server/token`، مش في الكود). شغال لو `auth_mode` = `shared` أو `both`.
- **مسارات البوت الداخلية** (٣ بس): `X-Internal: <السِر>` — مقبولة **لوحدها** من غير توكن التطبيق. السِر في `~/rafiq-server/internal.secret` (صلاحية `600`، ٤٨ حرف). أي مسار تاني بـ`X-Internal` بس = 401.
- **`GET /health` هو المسار الوحيد من غير أي توثيق** — مناسب لفحص الاتصال من التطبيق.
- الإعدادات في `~/rafiq-server/config.json` وبتتقرا من غير restart: `auth_mode` = `shared` | `firebase` | `both`، و`membership_check` (عضوية الدفعة من Firestore).

**الأخطاء:** `{"ok": false, "error": "..."}` — 400 مدخلات، 401 توثيق، 403 مش عضو في الدفعة، 404 مش موجود، 408 الرفع وقف، 409 مشغول/مستخدم، 413 أكبر من الحد، 429 زيادة معدل (`retry_after` بالثواني)، 500 سيرفر.

**اسم الغرفة = معرّف الدفعة نفسه** (`cohorts/{id}` أو `groups/{id}`) من غير بادئة — عشان السيرفر يتأكد من العضوية في Firestore.

---

## ٠) خريطة سريعة

| المسار | النوع | التوثيق |
|---|---|---|
| `GET /health` | فحص + أرقام آخر قياس سرعة | مفتوح |
| `GET /whoami` | يتأكد من التوكن ويرجّع `uid` | تطبيق |
| `PUT /f/<path>` · `GET /f/<path>` · `DELETE /f/<path>` | رفع/تنزيل/حذف ملف | تطبيق |
| `GET /list?prefix=` | قايمة ملفات | تطبيق |
| `POST /msg` · `GET /msgs` · `GET /rooms` | الشات | تطبيق |
| `POST /read` · `GET /unread` · `POST /react` · `POST /forward` | قراءة/رياكشن/تحويل | تطبيق |
| `POST /call/start` · `/call/signal` · `GET /call/poll` · `/call/incoming` · `/call/ice` | المكالمات | تطبيق |
| `POST /link/code` · `PUT /schedule` | ربط تليجرام + رفع الجدول | تطبيق |
| `PUT /study` · `POST /study/session` | واجبات + امتحانات + ساعات | تطبيق |
| `POST /link/claim` · `GET /link/lookup` · `GET /schedule?uid=` · `GET /study?uid=` | البوت بس | `X-Internal` |

---

## ١) رفع الملفات

```
PUT /f/<path>
Content-Length: <حجم الملف بالبايت>
<body خام — مش multipart>
```
- **أقصى حجم للملف: ٥٠٠ ميجا** (`524288000` بايت). أكبر → 413.
- **مش مجزّأ (no chunked/resumable):** لازم `Content-Length` كامل والملف كله في طلب واحد. لو الاتصال قطع، الرفع يبدأ من الأول.
- **مهلة السكون ١٢٠ ثانية:** لو مفيش بايتات لمدة دقيقتين السيرفر بيقطع ويرجّع **408** (`الرفع وقف`). على خط رفع ٥ ميجا، ٥٠٠ ميجا بتاخد ~١٣ دقيقة **متواصلة** — أنسب حاجة للملفات الكبيرة إن التطبيق يقسّمها لملفات أصغر أو يرفعها في الخلفية مع إعادة محاولة.
- الرد: `{"ok": true, "path": "batches/<room>/voice/<uuid>.m4a", "size": 12345, "sha256": "..."}`.
- المسار لازم يكون **percent-encoded** لو فيه عربي أو مسافات (`%D9%85...`)، وإلا الطلب نفسه بيفشل عند العميل.
- مسارات مقترحة (أي مسار آمن تحت الجذر، بشرط مفيش `..`):
  - صوت: `batches/<room>/voice/<uuid>.m4a`
  - صورة: `batches/<room>/img/<uuid>.jpg` (والمصغّرة يعملها التطبيق ويرفعها لوحده: `batches/<room>/img/thumb/<uuid>.jpg`)
  - ملف/PDF: `batches/<room>/files/<uuid>.pdf`
- **التنزيل:** `GET /f/<path>` (نفس التوثيق، أو `?token=`). بيرجع `application/octet-stream` مع `Content-Disposition`.
- **الحذف:** `DELETE /f/<path>` → `{"ok":true,"deleted":true}`.
- **القايمة:** `GET /list?prefix=batches/<room>/` → `[{path,size,mtime}]`.

**الترتيب:** ارفع الملف → خد `path` من الرد → ابعته في الرسالة (`file_path` أو جوه `attachments`). لو الملف مرفوع والرسالة فشلت، أعد إرسال الرسالة بنفس `client_id` (مش لازم ترفع تاني).

---

## ٢) الشات

**إرسال رسالة** — `POST /msg`
```json
{"room":"<cohortId>","sender":"<uid>","sender_name":"أحمد","kind":"text","body":"السلام عليكم","client_id":"<uuid>"}
```
- `kind`: `text` | `voice` | `image` | `file` (لو فيه `attachments` بأنواع مختلفة، السيرفر بيخليها `file`).
- **رد:** `reply_to: <id>` (لازم نفس الغرفة).
- **مرفقات:** `attachments: [{kind, file_path, thumb_path?, width?, height?, size?, mime?, duration?}]` — لحد ١٠.
- **صوت:** `kind:"voice"` + `file_path` + `duration` (مللي ثانية).
- `client_id` إلزامي عمليًا: نفس القيمة تاني = نفس الرسالة (`duplicate: true`) ومفيش تكرار.
- الرد: `{"ok":true,"id":12,"created_at":1797973643742,"duplicate":false,"message":{...}}`

**قراءة** — `GET /msgs?room=<id>&since_id=<آخر id>&limit=100&sender=<uid>`
- بيرجع `{messages: [... تصاعدي], count, last_id, has_more}`. `since_id` = آخر id عندك.
- أول فتح: من غير `since_id`. للرسايل الأقدم: `before_id`. أقصى `limit` = ١٠٠.
- `sender` بيخلي `mine` في الرياكشنات تتحسب صح.

**شكل الرسالة:** `{id, room, sender, sender_name, kind, body, file_path, file_url, created_at, client_id, reply_to, forwarded_from, forwarded_room, attachments[], reactions[], reply_preview, forwarded_preview}` — وكل مرفق فيه `file_url` و`thumb_url` نسبيين.

**باقي المسارات:**
- `GET /rooms` → `{ok, rooms:[{room, count, last_id, last}]}`
- `POST /read {room, sender, last_id}` → `{ok, room, sender, last_id}`
- `GET /unread?room=&sender=` → `{ok, unread, last_id}`، ومن غير `room` → `{ok, rooms:[{room, unread, last_id}]}`
- `POST /react {message_id, sender, emoji}` — **رياكشن واحد لكل عضو**؛ نفس الإيموجي تاني = إزالة.
- `POST /forward {room, sender, sender_name, message_id, client_id}`
- `GET /whoami` → `{ok, auth:"firebase"|"shared", uid, aud, exp}`

---

## ٣) المكالمات (signaling)

```
POST /call/start   {room, to, sender, client_id}      → {ok, call_id, call}
GET  /call/incoming?callee=<uid>&wait=20              → {ok, call|null}   long-poll
POST /call/signal  {call_id, sender, type, payload}   → {ok, call, signal_id, closed}
GET  /call/poll?call_id=&sender=&since_id=&wait=20    → {ok, call, signals[], last_id}
GET  /call/ice                                        → {ok, ice_servers[]}
```
- `type`: `accept` (من اللي بيتصل بيه بس) · `reject` · `busy` · `offer` · `answer` · `ice` · `hangup`.
- `payload` أي JSON (SDP أو candidate) لحد ٣٢ كيلو.
- **long-poll:** السيرفر بيمسك الطلب لحد `wait` ثانية (أقصى ٢٥) وبيرد **لحظة** ما يجيله إشارة — التأخير RTT واحد، مش دورة polling.
- المكالمة بتتقفل لوحدها `missed` بعد **٤٥ ثانية** رنين، وبتتسجل في الشات كرسالة `kind:"call"` جواها `{call_id, status, duration}`.
- `409` لو الطرف التاني مشغول في مكالمة.
- `ice_servers` جاهزة للـ`RTCPeerConnection`:
  - **STUN افتراضي مجاني** (Google) بيرجع على طول حتى لو `config.json` فاضي — من غيره الـP2P مش بيشتغل من ورا NAT عادي.
  - **TURN** بيظهر بس لو `turn_url` + `turn_secret` متظبطين في `config.json` (بيانات مؤقتة بنظام TURN REST بصلاحية ساعة). **السر على السيرفر بس.**
- **مكالمة ١:١** بتشتغل P2P بـSTUN على طول. لو الطرفين ورا NAT متماثل (شبكات موبايل كتير) لازم TURN.
- **مكالمة جماعية** محتاجة سيرفر ميديا (LiveKit) على جهاز بـUDP مفتوح للنت — اللابتوب ورا راوتر، فالـUDP محتاج فتح بورتات على الراوتر أو VPS. Signaling بتاعنا جاهز، الناقص هو مسار الميديا بس.

**تسلسل التطبيق:** المتصل `/call/start` → الطرف التاني `/call/incoming` → `/call/signal accept` → المتصل `/call/signal offer` → المستلم `/call/poll` يستلم offer ويبعت `answer` → الاتنين يتبادلوا `ice` عبر `/call/signal` + `/call/poll` → أي طرف `hangup`.

---

## ٤) ربط تليجرام وجدول المذاكرة

**ربط الحساب بالبوت** (التطبيق هو اللي بيولّد الكود — البوت مبياخدش رقم لوحده أبدًا):
```
POST /link/code   {sender:"<uid>"}   → {ok, code, deep_link, expires_in:600, bot_username}
```
- كود **٨ حروف** من أبجدية من غير `0/O/1/I` (عشان يتقري بسهولة)، صلاحية **١٠ دقايق**، **استخدام واحد**، وبعد **٥ محاولات غلط** الكود بيتقفل.
- التطبيق يعرض `deep_link` (أو الكود نفسه) للمستخدم. المستخدم يفتح الرابط → البوت يبعت الكود للسيرفر بالسِر الداخلي → الربط يتم.
- **مفيش أي مسار بياخد رقم تليفون أو uid من غير كود** — أي محاولة زي دي مرفوضة.

**رفع جدول المذاكرة** (من التطبيق):
```
PUT /schedule  {sender:"<uid>", sessions:[
   {"day":1..7, "subject":"عربي", "start":"17:00", "end":"18:00", "note":"", "room":""}
]}   → {ok, count, updated_at}
```
- `day`: ١=السبت … ٧=الجمعة (نفس ترتيب التطبيق).
- أقصى **١٠٠** جلسة، و`start`/`end` لازم `HH:MM`. الرفع بيستبدل الجدول كله، وقايمة فاضية = مسح.
- التطبيق يرفعه لما الجدول يتغير ولما يفتح — البوت بيقراه وقت التذكير (بيعمله cache ٥ دقايق).

---

## ٥) الواجبات والامتحانات والساعات

**السيرفر هو مصدر الحقيقة للساعات.** مفيش نسخة تانية للبيانات: التطبيق يرفع snapshot، والبوت يقرا منه، وأي جلسة بتتسجل مرة واحدة بس.

**رفع snapshot (من التطبيق):**
```
PUT /study  {sender:"<uid>",
  subjects:[{"id":"ar","name":"عربي","target_weekly_hours":6}],
  tasks:[{"id":"t1","subject_id":"ar","title":"واجب النحو","due_at":<ms>,"priority":"HIGH","done":false}],
  exams:[{"id":"e1","subject_id":"ar","title":"امتحان الشهر","at":<ms>,"location":"","total_topics":10,"studied_topics":4}],
  sessions:[{"subject_id":"ar","minutes":25,"started_at":<ms>}]
}  → {ok, subjects, tasks, exams, sessions, updated_at}
```
- `subjects` و`tasks` و`exams` **بيستبدلوا كله** كل مرة (زي `/schedule`). `sessions` بتتضاف **مرة واحدة بس**: المفتاح `started_at + subject_id + minutes`، فإعادة الرفع ما بتكررش الساعات.
- الحدود: ٦٠ مادة، ٥٠٠ واجب، ١٠٠ امتحان، ٣٠٠٠ جلسة في الطلب، ٣٠ رفع/دقيقة.
- التواريخ كلها **ميلي ثانية** (`due_at`, `at`, `started_at`).
- `done: true` = الواجب خلص (مش بيرجع للبوت).

**تسجيل جلسة واحدة** (البوت، أو التطبيق لو حب):
```
POST /study/session  {uid|sender, subject_id?, minutes, started_at?, key?}
   → {ok, inserted:true|false, key, source:"bot"|"app"}
```
- `minutes` من ١ لـ٦٠٠. `inserted:false` يعني الجلسة كانت مسجلة قبل كده (مش خطأ).
- بيقبل `X-Internal` (البوت) أو توكن التطبيق.

**قراءة (البوت بس، `X-Internal`):**
```
GET /study?uid=<uid>
→ {ok, uid, now, week_start, day_start, subjects[], tasks[], exams[],
   today:{minutes,hours,sessions,by_subject}, week:{...}, recent[]}
```
- `tasks` بيرجّع المفتوح بس (حد ٢٠٠). `exams` بيرجّع اللي لسه ما فاتش (حد ٥٠).
- الأسبوع الدراسي **يبدأ السبت ٠٠:٠٠ بتوقيت القاهرة**، والنهاردة من منتصف ليل القاهرة كمان.

---

## ٦) المسارات الداخلية (البوت بس)

دي مش للتطبيق. كلها بتتقبل بـ`X-Internal` لوحده:

```
POST /link/claim   {code, chat_id, phone?}  → {ok, uid}
GET  /link/lookup  ?chat_id=                → {ok, uid, phone, linked_at}
GET  /schedule     ?uid=                    → {ok, sessions, updated_at}
```
- لو الكود غلط/منتهي/مستخدم: 404 / 400 / 409 بالتوضيح.
- `GET /schedule` لمستخدم من غير جدول → `{ok, sessions: []}` (مش 404).

---

## ٧) /health

```
GET /health   (من غير أي توثيق)
→ {"ok": true, "uptime": 12345.6, "speedtest": {...}}
```
`speedtest` بيظهر بعد أول قياس (مؤقت يومي على السيرفر):
```json
{
  "at": 1797978045,
  "line_down_mbps": 23.95,
  "line_up_mbps": 5.53,
  "relayed_calls_estimate": 41,
  "relayed_calls_estimate_kbps": 80,
  "relayed_calls_comfort": 22,
  "relayed_calls_comfort_kbps": 150,
  "relayed_calls_assumption": "٦٠٪ من سرعة الرفع للمكالمات، من غير فيديو"
}
```
الرقمين هما نفس الخط بافتراضين مختلفين لجودة الصوت: **٨٠ كيلوبت** (اقتصادي) و**١٥٠ كيلوبت** (مريح). الافتراض مكتوب معاهم عشان ما يبقاش رقم مبهم.

---

## ٨) الحدود

| الحاجة | الحد |
|---|---|
| نص الرسالة | ٤٠٠٠ حرف |
| `room` / `sender` | ٦٤ حرف، `A-Z a-z 0-9 _ - . : @` |
| `sender_name` | ٨٠ حرف |
| `client_id` | ١٢٨ حرف، نفس الحروف الآمنة |
| مرفقات الرسالة | ١٠ |
| حجم الملف | ٥٠٠ ميجا (ومهلة سكون ١٢٠ ثانية) |
| جسم طلب JSON | ٦٤ كيلو |
| رسايل | ٥٠/دقيقة لكل مرسل |
| رياكشنات | ٢٠٠/دقيقة |
| مكالمات جديدة | ٢٠/دقيقة |
| إشارات مكالمة | ٣٠٠/دقيقة |
| أكواد ربط | ١٠/دقيقة لكل مستخدم |
| رفع جدول | ٣٠/دقيقة لكل مستخدم |

**التحديث:** مفيش websocket/push — polling كل ٣ ثواني بـ`since_id` وانت فاتح الشات، وكل ١٥–٣٠ ثانية للبادج.

---

## ٩) الاختبارات (على السيرفر نفسه)

| الملف | بيغطي | النتيجة |
|---|---|---|
| `test_chat.py` | رسايل، مرفقات، رياكشن، رد، تحويل، WAL | ٦٩/٦٩ |
| `test_auth.py` | توكن، Firebase، CORS، نسخ احتياطي | ٢٩/٢٩ |
| `test_calls.py` | signaling، long-poll، مهلة الرنين | ٢١/٢١ |
| `test_link.py` | كود الربط + الجدول + السِر الداخلي لوحده | ٢٢/٢٢ |
| `test_health.py` | /health وتقدير المكالمات بالافتراضين | ٩/٩ |
| `test_study.py` | الواجبات/الامتحانات/الساعات + منع التكرار | ٢٠/٢٠ |
| `test_bot.py` | البوت نفسه (تليجرام مزيّف) | ٥٩/٥٩ |
| `test_bot_e2e.py` | البوت ضد السيرفر الحقيقي | ١٧/١٧ |
