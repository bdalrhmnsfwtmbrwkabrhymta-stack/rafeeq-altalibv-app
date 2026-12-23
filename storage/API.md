# ربط التطبيق بسيرفر متعلم — ورقة واحدة

**الرابط:** `https://2009.tail8bfb3b.ts.net` (Tailscale Funnel) — كل الطلبات والردود JSON UTF-8.
**التخزين:** على لابتوب المستخدم، `~/rafiq-server/data` — الملفات بتتخزن **أصلية زي ما هي، مفيش أي ضغط ولا معالجة على السيرفر**.

## التوثيق

- **التطبيق (الطريقة الجديدة):** `POST /auth/session` مرة كل ~١٠ دقايق → يرجّع **جلسة قصيرة (١٥ دقيقة)** مربوطة بالـ`uid` وبالدفعات اللي هو عضو فيها. بعد كده كل طلب فيه `Authorization: Bearer <session>`.
- **توكن Firebase الخام** (`Authorization: Bearer <Firebase ID token>`) لسه مقبول — مفيد أول مرة أو لو الجلسة انتهت.
- **التجربة الداخلية:** `X-Token: <التوكن المشترك>` (من `~/rafiq-server/token`، مش في الكود). شغال لو `auth_mode` = `shared` أو `both`، **وبيوصل لكل المسارات** (فترة انتقالية + الـCI).
- **مسارات البوت الداخلية** (٣ بس): `X-Internal: <السِر>` — مقبولة **لوحدها** من غير توكن التطبيق. السِر في `~/rafiq-server/internal.secret` (صلاحية `600`، ٤٨ حرف). أي مسار تاني بـ`X-Internal` بس = 401.
- **`GET /health` هو المسار الوحيد من غير أي توثيق** — مناسب لفحص الاتصال من التطبيق.
- **روابط التنزيل الموقّعة:** `GET /f/<path>?sig=<hmac>&exp=<ts>&u=<uid>` — من غير أي هيدر، وبتنتهي بعد ١٠ دقايق.
- الإعدادات في `~/rafiq-server/config.json` وبتتقرا من غير restart: `auth_mode` = `shared` | `firebase` | `both`، `membership_check` (عضوية الشات)، `file_scope` = `cohort` | `open`، `file_membership` (تحقق العضوية قبل أي ملف)، `session_ttl`، `signed_url_ttl`.

**الأخطاء:** `{"ok": false, "error": "..."}` — 400 مدخلات، 401 توثيق، 403 مش عضو/مسار مش مسموح، 404 مش موجود، 408 الرفع وقف، 409 مشغول/مستخدم، 413 أكبر من الحد، 429 زيادة معدل (`retry_after` بالثواني)، 500 سيرفر.

**اسم الغرفة = معرّف الدفعة نفسه** (`cohorts/{id}` أو `groups/{id}`) من غير بادئة — عشان السيرفر يتأكد من العضوية في Firestore.

---

## ٠) خريطة سريعة

| المسار | النوع | التوثيق |
|---|---|---|
| `GET /health` | فحص + أرقام آخر قياس سرعة | مفتوح |
| `POST /auth/session` | جلسة قصيرة (١٥ دقيقة) مربوطة بالـuid والدفعات | Firebase |
| `GET /whoami` | يتأكد من التوكن ويرجّع `uid` والدفعات (`?path=` للفحص) | تطبيق |
| `PUT /f/<path>` · `GET /f/<path>` · `DELETE /f/<path>` | رفع/تنزيل/حذف ملف (معزول لكل دفعة) | تطبيق |
| `POST /f/sign` | رابط تنزيل موقّع بينتهي | تطبيق |
| `GET /f/<path>?sig=&exp=&u=` | تنزيل بالرابط الموقّع | التوقيع نفسه |
| `GET /list?prefix=` | قايمة ملفات (المسموح له بس) | تطبيق |
| `POST /msg` · `GET /msgs` · `GET /rooms` | الشات | تطبيق |
| `POST /read` · `GET /unread` · `POST /react` · `POST /forward` | قراءة/رياكشن/تحويل | تطبيق |
| `POST /call/start` · `/call/signal` · `GET /call/poll` · `/call/incoming` · `/call/ice` | المكالمات | تطبيق |
| `POST /link/code` · `PUT /schedule` | ربط تليجرام + رفع الجدول | تطبيق |
| `PUT /study` · `POST /study/session` | واجبات + امتحانات + ساعات | تطبيق |
| `POST /notify` · `POST /notify/watch` · `GET /notify/status` | إشعارات FCM | تطبيق (أو المشترك) |
| `POST /link/claim` · `GET /link/lookup` · `GET /schedule?uid=` · `GET /study?uid=` | البوت بس | `X-Internal` |

---

## ١) العزل: جلسة قصيرة + رابط موقّع (كل دفعة لوحدها)

**المشكلة اللي بيحلها:** التوكن المشترك بيبقى جوّه التطبيق على جهاز كل طالب — اللي يستخرجه يقرا ويكتب ملفات **دفعات تانية**. الحل: التوكن المشترك لوحده مابقيش كافي، والوصول لكل ملف بيتأكد من **عضوية الطالب في الدفعة** اللي في المسار.

### قواعد المسارات (مهمة)

| المسار | مين يقدر | إيه اللي يرجع |
|---|---|---|
| `batches/<cohortId>/…` | عضو متحقق في `<cohortId>` | 200 / **403** `مش عضو في <cohortId>` |
| `groups/<groupId>/…` | عضو في مجموعة `<groupId>` | 200 / **403** `مش عضو في <groupId>` |
| `users/<uid>/…` | `<uid>` نفسه بس (أفاتار/ملفات شخصية) | 200 / **403** `المسار ده مش بتاعك` |
| أي مسار تاني (`test/…`, `misc/…`) | التوكن المشترك بس | 200 / **403** `المسار ده للسيرفر بس` |

- العضوية بتتحقق من Firestore: `cohorts/<id>/members/<uid>`، ولو مش موجودة: `groups/<id>.memberUids`.
- `X-Token` المشترك لسه **على كل المسارات** — للتجربة والـCI (فترة انتقالية، بيتشال في `auth_mode: firebase`).
- العزل ده بيتطبق على `PUT` و`GET` و`DELETE` و`/list` و`/f/sign` كلهم — مش على الرفع بس.
- الرفض بيحصل **قبل** قراءة أي بايت من الملف — مش بيتبلّع ٥٠٠ ميجا عشان يرفض.

### ١.١) `POST /auth/session`

```
POST /auth/session
Authorization: Bearer <Firebase ID token>
{"cohorts": ["<cohortId>", "<groupId>", ...]}      // الدفعات اللي التطبيق شايف إنه عضو فيها
```

```json
{
  "ok": true,
  "session": "s1.eyJ2MTA...",
  "uid": "firebase-uid",
  "expires_in": 900,
  "expires_at": 1798012114,
  "cohorts": ["<اللي اتحقق منه بس>"],
  "rejected_cohorts": ["<اللي ادّعاه ومش عضو فيه>"],
  "file_scope": "cohort",
  "signed_url_ttl": 600
}
```

- **الجلسة ١٥ دقيقة** (`session_ttl`) ومربوطة بالـ`uid` + الدفعات المتحققة. موقّعة HMAC-SHA256 بسِر على السيرفر (`~/rafiq-server/session.secret`, `600`) — مفيش أي تخزين في قاعدة بيانات.
- التطبيق يبعت **كل الدفعات اللي هو عضو فيها**؛ السيرفر بيتحقق من كل واحدة في Firestore، واللي مش عضو فيه بيتشال (وبيرجع في `rejected_cohorts`).
- الجلسة **مابتتقريش على Firestore** بعد كده — الرفع والتنزيل بيقارنوا المسار بقايمة الدفعات اللي جوّه الجلسة. يعني لو حد اتشال من دفعة، بياخد ١٥ دقيقة كحد أقصى وهو لسه شايفها.
- **قايمة الدفعات مش شرط:** لو التطبيق مبعتهاش (أو باعت قايمة فاضية)، أو الدفعة اتعملت **بعد** إنشاء الجلسة، السيرفر بيسأل Firestore بنفسه بمفتاح الخدمة (`cohorts/<id>/members/<uid>` وبعدها `groups/<id>.memberUids`) — يعني الجلسة الفاضية مش بتمنع العضو الحقيقي من الرفع، وبتتخزن في كاش ٦٠ ثانية. غير العضو لسه بياخد **403** بنفس الرسالة.
- **مش مربوطة بـdevice** — أي حد معاه الجلسة يقدر يستخدمها لحد ما تنتهي (زي أي bearer token).
- أخطاء: **401** لو توكن Firebase غلط/منتهي أو جلسة، **400** لو `cohorts` مش قايمة، **429** زيادة معدل.

**التطبيق إمتى يعمل جلسة؟** أول ما يفتح، وكل ~١٠ دقايق، وأول ما أي طلب يرجّع 401 `الجلسة انتهت — اعمل /auth/session من جديد`.

### ١.٢) `POST /f/sign`

```
POST /f/sign
Authorization: Bearer <session>     // أو Firebase ID token أو X-Token
{"path": "batches/<cohortId>/voice/x.m4a", "ttl": 600}      // ttl اختياري
```

```json
{
  "ok": true,
  "url": "/f/batches/<cohortId>/voice/x.m4a?sig=<hex>&exp=1798012114&u=<uid>",
  "absolute_url": "https://2009.tail8bfb3b.ts.net/f/...",
  "path": "batches/<cohortId>/voice/x.m4a",
  "expires_in": 600,
  "expires_at": 1798012114
}
```

- التوقيع مربوط بـ**المسار + صاحب الرابط + وقت الانتهاء** — تبديل المسار أو تعديل `exp` يلغي التوقيع (403).
- `ttl` افتراضي ٦٠٠ ثانية، وأقصى ٣٦٠٠.
- 403 بنفس قواعد المسارات فوق.

### ١.٣) التنزيل

ثلاث طرق، كلها بترجع `application/octet-stream` + `Content-Disposition`:

| الطريقة | الشكل |
|---|---|
| **الموصى بيها** | `GET /f/<path>?sig=<hex>&exp=<ts>&u=<uid>` — من غير أي هيدر (مناسبة للـintents والـplayer) |
| توكن في الهيدر | `GET /f/<path>` + `Authorization: Bearer <session>` |
| انتقالي (قديم) | `GET /f/<path>?token=<التوكن المشترك>` |

أخطاء الرابط الموقّع: **403** `الرابط انتهى — اطلب رابط جديد` / `توقيع الرابط غلط`.

### ١.٤) `/msgs` و`/list` بيحترموا العزل

- **`/msgs`:** لما الطالب داخل بجلسة/Firebase، `file_url` و`attachments[].file_url` بيرجعوا **روابط موقّعة** جاهزة (٦٠٠ ثانية) — التطبيق مابيضيفش توكن ولا يعمل `/f/sign` لوحده. لو داخل بالتوكن المشترك، بيرجعوا المسار العادي `/f/<path>` (زي الأول).
- **`/list`:** بيرجّع بس الملفات اللي الطالب مسموح له بيها.
- **`GET /whoami?path=batches/<id>/x`:** بيرجّع `allowed` و`reason` — أسرع طريقة نشخّص بيها "الطالب ده ليه بياخد 403؟".
- **رسالة الـ403 الحقيقية في اللوج:** كل رفض ملف بيتسجل سطر `رفض ملف <المسار> لـ<uid>: <السبب>` في `~/rafiq-server/server.log`. التطبيق بيحوّل أي 403 لنص عام («مش مسموح ترفع المسار ده») ومش بيعرض السبب — فالتشخيص من اللوج أو من `/whoami`.

### ١.٥) إعدادات السيرفر (`~/rafiq-server/config.json`)

| المفتاح | الافتراضي | معناه |
|---|---|---|
| `file_scope` | `cohort` | `cohort` = العزل شغال. `open` = السلوك القديم (كل مستخدم Firebase لكل المسارات) |
| `file_membership` | `true` | يتحقق من العضوية في Firestore. `false` = بيثق في الدفعات اللي التطبيق بيعلنها (مش آمن) |
| `session_ttl` | `900` | عمر الجلسة (٦٠–٣٦٠٠) |
| `signed_url_ttl` | `600` | عمر الرابط الموقّع |
| `signed_url_max_ttl` | `3600` | أقصى عمر لو التطبيق طلب `ttl` أكبر |

> **تحذير تشغيلي:** لو `file_membership: true` والدفعات **مش متسجلة** في `cohorts/<id>/members/<uid>`، الطالب هياخد **403** على الرفع. قبل ما تشغّل العزل: اتأكد إن العضوية متسجلة، أو خلي `file_membership: false` مؤقتًا (بيقلّل الأمان).

---

## ٢) رفع الملفات

```
PUT /f/<path>
Authorization: Bearer <session>        // من /auth/session (أو Firebase ID token، أو X-Token للتجربة)
Content-Length: <حجم الملف بالبايت>
<body خام — مش multipart>
```
- **العزل إجباري:** المسار لازم يبدأ بـ`batches/<cohortId>/` أو `groups/<groupId>/` أو `users/<uid>/`، وإلا **403** (شوف بند ١).
- **أقصى حجم للملف: ٥٠٠ ميجا** (`524288000` بايت). أكبر → 413.
- **مش مجزّأ (no chunked/resumable):** لازم `Content-Length` كامل والملف كله في طلب واحد. لو الاتصال قطع، الرفع يبدأ من الأول.
- **مهلة السكون ١٢٠ ثانية:** لو مفيش بايتات لمدة دقيقتين السيرفر بيقطع ويرجّع **408** (`الرفع وقف`). على خط رفع ٥ ميجا، ٥٠٠ ميجا بتاخد ~١٣ دقيقة **متواصلة** — أنسب حاجة للملفات الكبيرة إن التطبيق يقسّمها لملفات أصغر أو يرفعها في الخلفية مع إعادة محاولة.
- الرد: `{"ok": true, "path": "batches/<room>/voice/<uuid>.m4a", "size": 12345, "sha256": "..."}`.
- المسار لازم يكون **percent-encoded** لو فيه عربي أو مسافات (`%D9%85...`)، وإلا الطلب نفسه بيفشل عند العميل.
- مسارات مقترحة (أي مسار آمن تحت الجذر، بشرط مفيش `..`):
  - صوت: `batches/<room>/voice/<uuid>.m4a`
  - صورة: `batches/<room>/img/<uuid>.jpg` (والمصغّرة يعملها التطبيق ويرفعها لوحده: `batches/<room>/img/thumb/<uuid>.jpg`)
  - ملف/PDF: `batches/<room>/files/<uuid>.pdf`
- **التنزيل:** `GET /f/<path>?sig=&exp=&u=` (رابط موقّع من `/f/sign`، من غير هيدر) أو `GET /f/<path>` بهيدر `Authorization`. بيرجع `application/octet-stream` مع `Content-Disposition`.
- **الحذف:** `DELETE /f/<path>` → `{"ok":true,"deleted":true}` — بنفس قواعد العزل.
- **القايمة:** `GET /list?prefix=batches/<room>/` → `[{path,size,mtime}]` — بس اللي الطالب مسموح له بيه.

**`GET /link/status`** — هل الحساب مربوط بتليجرام؟ (بيانات صاحب التوكن بس)
```
Authorization: Bearer <session | Firebase ID token>
```
```json
{"ok": true, "linked": true, "chat_id": 555000111, "linked_at": 1798015833, "phone": null}
{"ok": true, "linked": false}
```
- **401** لو مفيش توثيق مستخدم (التوكن المشترك مش كفاية — لازم uid).
- **مابيرجّعش بيانات حد تاني أبدًا**: القراءة بـ`uid` من التوكن، فحساب تاني بيرجّع `linked: false` حتى لو غيره مربوط.
- بعد الربط: البوت بيبعت الجدول والواجبات على التليجرام، والتطبيق بيقدر يعرض «متصل ✅».

**الترتيب:** اعمل جلسة (`/auth/session`) → ارفع الملف → خد `path` من الرد → ابعته في الرسالة (`file_path` أو جوه `attachments`). لو الملف مرفوع والرسالة فشلت، أعد إرسال الرسالة بنفس `client_id` (مش لازم ترفع تاني).

**كود جاهز:** `storage/ServerStorageClient.kt.txt` — كلاس كامل (جلسة أوتوماتيك + إعادة محاولة عند 401 + رفع streaming + رابط موقّع). التطبيق ينسخه حرفيًا.

---

## ٣) الشات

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

## ٤) المكالمات (signaling)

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

### ٤.١) إشعار المكالمة (FCM) — عشان يرن والتطبيق مش مفتوح

`/call/start` بيبعت **إشعار FCM** للمستلم في الخلفية بعد ما يرد على الطلب (الرد ما بيتأخرش):
```json
{"title": "مكالمة من أ. محمد",
 "body": "مكالمة صوتية جاية — افتح التطبيق للرد",
 "data": {"type": "call_ring", "route": "dofaati", "callId": "17",
          "batchId": "c1", "room": "c1", "fromUid": "uid-sup",
          "fromName": "أ. محمد", "kind": "audio", "group": "0"}}
```
- `android.priority = HIGH`، `collapse_key = call_<id>`، `ttl = 60s` (مكالمة فاتت ما توصلش متأخرة)، والقناة `call_notify_channel` (افتراضي `mutaalim_push_v1`).
- **الإلغاء:** لو المتصل قفل قبل الرد، بيتبعت `{"type":"call_cancel","callId":"17","reason":"hangup"}` — **رسالة بيانات بس من غير `notification`** (مفيش أي حاجة في شريط الإشعارات، مجرد إشارة للتطبيق يوقف النغمة)، بنفس `collapse_key`.
- `fromName` من `users/<uid>.displayName` (كاش ٥ دقايق) — لو مش موجود يبقى «طالب».
- **اللي التطبيق لازم يعمله:** يستقبل `call_ring` في `FirebaseMessagingService`، يعرض إشعار كامل الشاشة (`setFullScreenIntent`) على قناة فيها نغمة رنين، ويشغّل/يوقف الرنين، ويوقف كل ده لما يجيله `call_cancel`. بعد ما يعمل القناة (`mutaalim_call_v1` مثلاً) السيرفر يتحوّل عليها بمفتاح `call_notify_channel` — مش محتاج كود.
- **حدود FCM:** تطبيق متوقف Force stop مابيوصلهوش حاجة، وشاومي/أوبو محتاجين «Autostart» + استثناء البطارية، و«عدم الإزعاج» بيسكّت الصوت.

### ٤.٢) `POST /call/room/token` — توكن دخول غرفة جماعية (LiveKit)

```
POST /call/room/token
Authorization: Bearer <session | Firebase ID token>     // أو X-Token للاختبار
{"room": "<cohortId>"}
```

```json
{"ok": true, "url": "ws://<IP العام>:7880", "room": "c1", "identity": "<uid>",
 "name": "أ. محمد", "token": "eyJhbGci...", "expires_in": 7200}
```
- السيرفر بيتأكد إن صاحب الطلب **عضو في الدفعة** (نفس فحص الملفات) قبل ما يطلّع توكن.
- التوكن JWT بـ**HS256**: `iss` = API key، `sub` = uid، `video.room` = معرّف الدفعة، `roomJoin/canPublish/canSubscribe/canPublishData` كلها `true`، والصلاحية ٢ ساعات (`livekit_token_ttl`). **السر مايطلعش للتطبيق أبدًا** — هو بس بيوقّع.
- المفاتيح بتتقرأ من `~/rafiq-server/livekit-keys` (اللي `install-livekit.sh` بيكتبه: `API_KEY`, `API_SECRET`, `PUBLIC_IP`)، أو من `config.json` (`livekit_api_key`, `livekit_api_secret`, `livekit_public_url`). مفيش مفاتيح → **503**.
- **مهم للتطبيق:** العنوان `ws://` مش `wss://` (LiveKit على 7880 من غير TLS)، فأندرويد محتاج `usesCleartextTraffic` أو `network-security-config` يسمح بالاتصال بالـIP ده. لو اتحل HTTPS بعدين، `livekit_public_url` في `config.json` بيتغيّر لوحده.
- `identity` = uid بتاع الحساب، و`name` من `users/<uid>.displayName` (للعرض في الغرفة).

### ٤.٣) المكالمة الجماعية (ميش) — `/call/room/*`

**الصوت بس، لحد ٦ مشاركين (المايسترو + ٥)، ومن غير أي فتح بورتات.** كل واحد بيعمل اتصال WebRTC مباشر مع كل واحد تاني، والـsignaling كله على السيرفر ده (نفس اللي بيشغّل الفردية).

| المسار | الشكل |
|---|---|
| `POST /call/room/start` | `{"room":"<cohortId>","members":["uid",…]}` → `{ok, call_id, call:{id,room,host,state,group:true}, members:[{uid,state,name}], ringing:[uid…]}` |
| `POST /call/room/join` | `{"call_id":N}` → `{ok, call, members}` — أول اتنين ينضموا يخلوا الحالة `ACTIVE` |
| `POST /call/room/signal` | `{"call_id":N,"target":"<uid>","type":"offer|answer|ice|hangup|reject|busy","payload":{…}}` |
| `GET /call/room/poll` | `?call_id=N&since_id=X&wait=20` → `{ok, closed, call, members, signals:[{id,sender,type,payload}], last_id}` |
| `POST /call/room/leave` | `{"call_id":N}` → `{ok, closed, call, members}` |

- `members` في `start` اختياري: لو مش مبعوت، السيرفر بياخد **كل أعضاء الدفعة** من Firestore ما عدا المايسترو.
- **كل رسالة إشارة موجّهة لشخص واحد بس** (`target`) — يعني ٤ مشاركين = ٤ اتصالات، وكل واحد بيبعت offer/answer/ice لكل واحد تاني لوحده.
- `state` لكل عضو: `INVITED` (اتعزم) · `JOINED` (داخل) · `BUSY` (كان في مكالمة فردية وقت البدء، فمااتعزمش) · `LEFT`.
- **مفيش قاعدة «مشغول» بين المشاركين** — ده اللي بيخلي الميش يشتغل. القيد الوحيد: مكالمة جماعية واحدة شغالة في الدفعة في نفس الوقت (**409** ومعاها `call_id` بتاعها)، والمايسترو نفسه مايكونش في مكالمة فردية.
- **الرنين:** كل مدعو بيوصله إشعار FCM زي مكالمة الفردية بالظبط + `groupCall: "1"` + `members` (عدد المشاركين)، وبمفتاح دمج مختلف (`call_g<id>`) عشان مايتلخبطش مع مكالمة فردية.
- **القفل:** لو المايسترو خرج (`host_left`) أو فضل واحد بس (`left`) أو عدّى ٤٥ ثانية من غير اتنين (`missed`) → المكالمة `ENDED`، وبيتبعت `call_cancel` (رسالة بيانات بس) لكل الباقي عشان الرنين والشاشة يقفلوا.
- **الفردية زي ما هي بالحرف** — مفيش أي تغيير في `/call/start|signal|poll|incoming`، ولا في قاعدة «مشغول» بينهم.

**اللي التطبيق محتاجه:** خريطة اتصالات (PeerConnection لكل مشارك، مش واحدة) + شاشة بأسماء الأعضاء من `members`. الصوت بيتخلط لوحده في WebRTC.

### ٤.٤) LiveKit — متوقف على المزوّد، مش على الكود

السيرفر جاهز لتوليد توكن الغرف (`/call/room/token` فوق)، و`livekit.yaml` و`install-livekit.sh` في الريبو. اللي وقّف الخطة إن **خط المستخدم مابيستقبلش اتصالات من بره** (اتأكد من ١٢ عقدة خارجية: كل البورتات المفتوحة بترجع timeout، والـIP العام مااتغيّرش) — يعني فتح البورتات على الراوتر مش كفاية عند المزوّد ده. أول ما يبقى فيه VPS أو مزوّد بيسمح بالدخول، التسطيب والتشغيل مش محتاجين كود جديد: `install-livekit.sh` + `/call/room/token`.

**تسلسل التطبيق:** المتصل `/call/start` → الطرف التاني `/call/incoming` → `/call/signal accept` → المتصل `/call/signal offer` → المستلم `/call/poll` يستلم offer ويبعت `answer` → الاتنين يتبادلوا `ice` عبر `/call/signal` + `/call/poll` → أي طرف `hangup`.

---

## ٥) ربط تليجرام وجدول المذاكرة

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

## ٦) الواجبات والامتحانات والساعات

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

## ٧) المسارات الداخلية (البوت بس)

دي مش للتطبيق. كلها بتتقبل بـ`X-Internal` لوحده:

```
POST /link/claim   {code, chat_id, phone?}  → {ok, uid}
GET  /link/lookup  ?chat_id=                → {ok, uid, phone, linked_at}
GET  /schedule     ?uid=                    → {ok, sessions, updated_at}
```
- لو الكود غلط/منتهي/مستخدم: 404 / 400 / 409 بالتوضيح.
- `GET /schedule` لمستخدم من غير جدول → `{ok, sessions: []}` (مش 404).

---

## ٨) الإشعارات (FCM) — السيرفر هو اللي بيبعت

**التطبيق مش محتاج أي تعديل.** هو بيسجّل توكن الجهاز في `push_tokens/{token}` (`MutaalimPush.kt`) ويعرض الإشعار بنفسه (قناة `mutaalim_push_v1`)، والسيرفر بس بيقرا التوكنات ويبعت. مفيش Cloud Functions ومفيش خدمة مدفوعة.

### ٨.١) إزاي السيرفر بيلاحظ الطلبات

- **Firestore Listen (watch) مش متاح في REST** — الـListen عبارة عن gRPC stream bidirectional، والـREST API بيقول حرفيًا إنه مش متاح. فمفيش watch في Python القياسي.
- **البديل اللي شغال:** ثريد في الخلفية كل `notify_poll_seconds` (افتراضي **٦٠ ثانية**):
  1. استعلام واحد collection-group: `requests` where `status == PENDING` → كل طلب جديد (لسه ما اتبعتش عنه) → **إشعار لمشرفي الدفعة**.
  2. لكل طلب شفناه ولسه `PENDING`: قراءة واحدة للمستند (`admin_get`) → لو الحالة بقت `APPROVED`/`REJECTED` → **إشعار لصاحب الطلب**، وبنسجّله عشان ما يتكررش أبدًا.
  3. استعلام collection-group واحد: `messages` where `createdAt > <آخر مرة>` → كل رسالة جديدة في شات دفعة أو مجموعة → **إشعار لكل الأعضاء ما عدا اللي بعت**. الأعمدة المقروءة ٧ بس (`senderUid`, `senderName`, `text`, `attachmentType`, `attachmentName`, `cohortId`, `createdAt`) — عمدًا من غير `attachmentPreviewBase64` (مستند واحد فيه معاينة ممكن يوصل ٧٠٠ ك.ب).
- **التكلفة:** دورة واحدة ≈ قراية للطلبات المعلقة (غالبًا ٠–٥) + قراية لكل طلب معلق. يعني **~١٤٤٠ قراية/يوم في السكون** — أقل من ٣٪ من الحد المجاني اليومي (٥٠ ألف). مفيش فهرسة مركّبة مطلوبة (فلتر واحد بس).
- **مفيش تكرار:** حالة كل طلب متسجلة في `notify_state` (SQLite) — إشعار واحد للانضمام وإشعار واحد للقرار، خلاص. وكل رسالة شات بتتسجل في `notify_seen` بنفس الطريقة، والسؤال بيمسك آخر ثانية كمان (`since - 1000ms`) عشان رسالتين في نفس المللي ثانية ما يضيعش واحدة.
- **الإشعار بيوصل مرتين لو التطبيق نادى `/notify` كمان؟** لأ — الاتنين بيمروا على `notify_seen`، فأول واحد بس بيبعت والتاني بيرجع `duplicate: true`.

### ٨.٢) `POST /notify` (يدوي/للاختبار)

```
POST /notify
Authorization: Bearer <session | Firebase ID token>     // أو X-Token المشترك للاختبار
```

**أ) حدث جاهز** — النص بيتكتب في السيرفر، فمستحيل حد يزوّر «تم القبول»:
```json
{"event": "join_request", "cohort": "<cohortId>"}
{"event": "join_approved", "cohort": "<cohortId>", "to_uid": "<uid>"}
{"event": "join_rejected", "cohort": "<cohortId>", "to_uid": "<uid>"}
{"event": "chat_message", "cohort": "<cohortId>", "message_id": "<docId>"}
{"event": "chat_message", "cohort": "<groupId>", "message_id": "<docId>", "group": true}
```

| الحدث | مين يبعته | بيتحقق من إيه | بيروح لمين |
|---|---|---|---|
| `join_request` | صاحب الطلب نفسه | لازم عنده `cohorts/<id>/requests/<uid>` بحالة **PENDING** | `creatorUid` + الأعضاء `role=SUPERVISOR` |
| `join_approved` | مشرف الدفعة | لازم يكون مشرف + حالة الطلب في Firestore **APPROVED** | صاحب الطلب |
| `join_rejected` | مشرف الدفعة | لازم يكون مشرف + الحالة **REJECTED** | صاحب الطلب |
| `chat_message` | اللي بعت الرسالة | لازم `senderUid` في الرسالة = صاحب الجلسة (المستند بيتقرأ من Firestore، مش من كلام التطبيق) | باقي أعضاء الدفعة/المجموعة **ما عدا المرسل** |

**`chat_message`** هو اللي بيخلي الإشعار فوري بدل ما يستنى دورة المراقب (٦٠ ثانية). التطبيق بينادي `/notify` بعد ما يكتب الرسالة في Firestore، والسيرفر بيقرأ المستند بنفسه فمستحيل حد يزوّر اسم مرسل أو نص. من غير النداء ده الرسالة هتتنبّه برضه — بس في الدورة اللي بعدها.

**ب) إشعار حر:**
```json
{"to_uid": "<uid>"}                       // أو "to_uids": ["<uid>", ...] — أقصى ٥٠
{"title": "تذكير", "body": "الحصة بكرة ٨", "data": {"route": "dofaati", "batchId": "c1"}}
```
- مسموح **بس** لمشرف → عضو في دفعة بيشرف عليها، أو لحد يبعت لنفسه. غير كده **403**.
- `title` ≤ ١٠٠ حرف، `body` ≤ ٢٠٠، `data` أقصاها ١٠ مفاتيح وقيم نصية ≤ ٢٠٠ حرف.

**الرد (في الحالتين):**
```json
{"ok": true, "event": "join_request", "recipients": 1, "tokens": 2,
 "sent": 2, "failed": 0, "removed": 0, "errors": [],
 "message_ids": ["projects/…/messages/0:1798…%fcm"]}
```
- `message_ids` = **أسماء الرسايل اللي جوجل رجّعتها** (أول ٣) — دليل إن جوجل قبلت الطلب، وبتتسجل عشان أي تتبّع مع دعم جوجل.

### ٨.٣) `POST /notify/watch`
بينفّذ **دورة مراقبة واحدة فورًا** وبيرجّع نفس أرقام الدورة: `{ok, new_requests, decided, sent, failed, removed, skipped}` — وبيزود `chat_messages` لو فيه رسايل شات اتبعتت عنها إشعارات في الدورة دي. للتشخيص وللاختبار — مش محتاج تناديه في الإنتاج.

### ٨.٤) `GET /notify/status`
```json
{"ok": true, "configured": true, "key_file": "~/rafiq-server/fcm-service-account.json",
 "project_id": "gen-lang-client-0819404609", "client_email": "...@...iam.gserviceaccount.com",
 "enabled": true, "watch": true, "poll_seconds": 60,
 "stats": {"last_run": 1798012114, "runs": 12, "sent": 3, "last_error": ""},
 "watching": 2, "recent": [{"ts": 1798012114, "sender": "watch", "event": "join_request", "recipient": "uid", "sent": 1, "failed": 0, "removed": 0}]}
```
مابيسرّبش المفتاح ولا الـ`private_key` — بس اسم الملف والإيميل والمشروع.

**`GET /notify/tokens`** — مين عنده أجهزة مسجلة (للتشخيص وأول اختبار حقيقي):
```json
{"ok": true, "count": 12, "unique_uids": 4, "oldest": "2026-11-02T…", "newest": "2026-12-23T…",
 "devices": [{"uid": "…", "platform": "android", "updated_at": "2026-12-23T07:56:00Z", "token_tail": "…AbC123"}]}
```
- `count` = عدد **التوكنات**، `unique_uids` = عدد **الحسابات** الفريدة، والقايمة نفسها أول ٥٠ بس.
- التوكن **مقصوص** (آخر ٦ حروف بس) — مش بيطلع كامل ولا بيتسجل في أي رد.

**`POST /notify/prune`** — تنضيف التوكنات (`{"days": 7, "dry_run": true}` اختياري):
```json
{"ok": true, "dry_run": false, "days": 7, "total": 12, "unique_uids": 4, "kept": 9,
 "deleted_dead_account": 2, "deleted_stale": 1, "deleted_no_uid": 0, "failed": 0}
```
- بيتشال: توكن **حسابه اتحذف من Firebase Auth** (`accounts:lookup` — أدق من إننا نبص على مستند `users/{uid}` اللي مش مضمون وجوده لحساب شغال)، أو توكن **أقدم من `days`** (`notify_prune_days`، افتراضي ٧).
- `dry_run: true` بيعد بس من غير ما يحذف. حد ٣ مرات كل ٥ دقايق.
- من غير HTTP خالص: `python3 server.py --notify-prune [--days 7] [--dry-run]` — مناسب لـcron أو يدوي.

### ٨.٤ب) `POST /batch/<cohortId>/purge` — مسح دفعة كاملة

```json
{"confirm": "delete", "dry_run": true}
```
```json
{"ok": true, "cohort": "c1", "dry_run": false, "files": 12, "bytes": 3456789,
 "chat_messages": 0, "removed": true}
```
- **صاحب الدفعة بس** (`cohorts/<id>.creatorUid` = المستخدم اللي بيبعت). أي حد تاني — حتى مشرف — **403**.
- **`dry_run: true`** بيعد الملفات والبایتات من غير ما يمسح — للشاشة اللي بتقول «مفيش رجوع».
- بيمسح **كل حاجة تحت `batches/<id>/`** (صوت/صور/ملفات/مصغّرات) + رسايل الغرفة اللي اسمها = معرّف الدفعة لو موجودة.
- **الترتيب إجباري:** التطبيق ينادي السيرفر **قبل** ما يمسح مستند الدفعة من Firestore — لأن التحقق من الملكية بيقرا `creatorUid` من المستند. لو المستند اتمسح الأول → **403** برسالة واضحة.
- **الطالب اللي بيغادر الدفعة: مفيش أي مسح ملفات** — العضوية بس في Firestore. الملفات اللي رفعها تفضل للباقي.
- idempotent: المسح التاني بيرجع `files: 0` و`ok: true`.

### ٨.٤ج) إدارة حسابات Firebase Auth (أدوات أدمن)

**`GET /admin/accounts[?suffix=example.com][&summary=1]`** — قراءة بس:
```json
{"ok": true, "total": 103, "returned": 103,
 "by_domain": {"example.com": 100, "gmail.com": 2, "hotmail.com": 1},
 "accounts": [{"uid": "…", "email": "…", "created_at": 1798000000000,
               "last_login_at": 1798000100000, "providers": ["password"], "disabled": false}]}
```
- **مابيرجّعش أي هاش ولا كلمة سر** (اتأكدت باختبار: `passwordHash` و`salt` مش موجودين في الرد خالص).
- `summary=1` بيرجّع الأرقام بس من غير قايمة.

**`POST /admin/accounts/purge`** — حذف حسابات نطاق واحد:
```json
{"confirm": "delete", "dry_run": true}                  // example.com بس
{"confirm": "delete", "uids": ["uid1","uid2"]}           // ناس محددة (نفس الحاجز)
{"confirm": "delete", "all": true, "dry_run": true}      // كل الحسابات — بموافقة صريحة
{"confirm": "delete", "all": true}                       // تنفيذ
```
```json
{"ok": true, "dry_run": false, "only_domain": "example.com", "deleted": 3, "failed": 0,
 "refused_other_domain": [], "tokens_removed": 3, "deleted_uids": ["…"]}
```
- **حاجز أمان ثابت:** أي حساب نطاقه مش `purge_only_domain` (افتراضي `example.com`) **بيترفض** حتى لو الـuid اتبعت صريح — وبيرجع في `refused_other_domain`.
- **`"all": true` بيتجاوز الحاجز** ويحذف كل الحسابات بلا استثناء (بما فيها حساب صاحب المشروع). مش بيتفعّل غير لما المفتاح ده يتبعت صريح — من غيره الحاجز شغال زي ما هو.
- بعد الحذف بيشيل توكنات الأجهزة بتاعتهم من `push_tokens` تلقائيًا.
- `dry_run: true` بيوريك العدد والـuids من غير أي حذف. **مفيش رجوع بعد الحذف.**

### ٨.٤د) المسح الشامل (بداية نضيفة)

ثلاث مسارات، كلها بنفس الشكل: `{"dry_run": true}` للعدّ، و`{"confirm": "wipe"}` للتنفيذ.

| المسار | بيمسح إيه |
|---|---|
| `POST /admin/firestore/wipe` | **كل** كوليكشنز التطبيق: `users` · `cohorts` · `groups` · `chats` · `batch_index` · `cohort_codes` · `group_invites` · `bans` · `admins` · `reports` · `publicChat` · `push_tokens` — **مع الكوليكشنز الفرعية** (`members`, `requests`, `messages`, `tasks`, `notes`, `exam_attempts`, `english`, `computer`, …) |
| `POST /admin/files/wipe` | كل الملفات المرفوعة تحت `data/` (بما فيها `batches/`) — **قاعدة الشات مستثناة** |
| `POST /admin/chatdb/wipe` | بيانات `chat.db` كلها (رسايل، مرفقات، رياكشنات، مكالمات، ربط تليجرام، مذاكرة، سجل إشعارات) — **الجداول بتفضل، البيانات بتمسح** |

```json
{"ok": true, "dry_run": false, "collections": {"users": 3, "cohorts": 2, …},
 "documents": 41, "subcollections": 6, "deleted": 41, "failed": 0,
 "leftovers": [], "extra_top": [], "extra_subs": []}
```
- **`extra_top` / `extra_subs`**: أي كوليكشن أو كوليكشن فرعي مش في القايمة المعروفة — بيتلقط تلقائيًا بـ`listCollectionIds` (عشان ما يبقاش فيه حاجة منسية).
- **`leftovers`**: تحقق بعد الحذف — أي مستند فاضل بيظهر هنا. لو فاضي، يبقى نضيف فعلًا.
- المسح بيتم بالتوازي (٨ مسارات) عشان ما ياخدش دقايق.
- من غير HTTP: `python3 server.py --wipe-batches [--dry-run]` و`--wipe-chatdb`.

### ٨.٥) اللي لازم يكون على السيرفر

1. **`~/rafiq-server/fcm-service-account.json`** (صلاحية `600`) — من Firebase Console → Project Settings → Service accounts → Generate new private key. **مش في git ولا في أي رد.** السيرفر بيفكّ مفتاح PKCS#8 وبيوقّع بنفسه (`pow()` — مفيش pip).
2. التوكنات بتتقرا من `push_tokens/{token}` (اللي التطبيق بيكتبها).

### ٨.٦) تنضيف التوكنات الميتة
لو FCM رجّع `UNREGISTERED` أو `INVALID_ARGUMENT` أو `SENDER_ID_MISMATCH` → **مستند `push_tokens/{token}` بيتحذف فورًا**، وباقي التوكنات بتكمّل في نفس الطلب (`removed` في الرد).

### ٨.٧) شكل الإشعار الواصل للتليفون

**أ) طلب انضمام:**
```json
{"title": "طلب انضمام جديد", "body": "أحمد محمود عايز ينضم لدفعة الثالث الثانوي",
 "data": {"type": "join_request", "route": "dofaati", "batchId": "c1", "requesterUid": "uid"}}
```

**ب) رسالة/ملف في شات دفعة:**
```json
{"title": "أحمد محمود · الثالث الثانوي",
 "body": "السلام عليكم يا شباب",
 "data": {"type": "chat_message", "route": "dofaati", "batchId": "c1",
          "messageId": "m1", "kind": "text",
          "senderUid": "uid-stu", "senderName": "أحمد محمود", "group": "0"}}
```
- `kind` واحد من: `text` | `image` | `voice` | `file` | `link` (بيتحدد من `attachmentType`: `NONE`/`IMAGE`/`AUDIO`/`FILE`/`LINK`).
- `body` بيتكتب في السيرفر: `📷 صورة` / `🎤 رسالة صوتية` / `📎 ملف: <اسم>` / `🔗 رابط` / نص الرسالة نفسه (أول ١٨٠ حرف).
- `group` = `"1"` لو مجموعة و`"0"` لو دفعة، و`batchId` هو الـid في الحالتين. (مفتاح `group` نصي زي باقي الـdata — FCM ما بيقبلش غير نص.)
- كل القيم نصية، والـ`data` ٨ مفاتيح — تحت حد ٤ ك.ب بكتير.

**مفتاح فتح الشاشة الصح:** `route` + `batchId` + `messageId` + `group`. `MutaalimPush.show` بيقرا `route` و`batchId` دلوقتي؛ عشان يفتح **الرسالة نفسها** محتاج كمان `messageId` و`group` (وتفضل `kind` للعرض). لو `messageId` مش موجود (إشعارات قديمة أو طلب انضمام) يفتح الشات العادي.

- القناة `mutaalim_push_v1` و`android.priority = HIGH`. عشان الصوت يشتغل والتطبيق مقفول: القناة `IMPORTANCE_HIGH` (هي كده) + إذن `POST_NOTIFICATIONS` ممنوح + التطبيق مش مقفول بالكامل (Force stop على شاومي/أندرويد بيقفل الإشعارات لحد ما يفتح تاني) + استثناء البطارية.

### ٨.٨) الأخطاء

| الحالة | الكود |
|---|---|
| مش متوّثق | **401** |
| مش مسموح (مش مشرف / مش في الدفعة) | **403** |
| الطلب مش موجود / event غلط / `cohort` ناقص | **404** / **400** |
| `chat_message` من حد مش صاحب الرسالة | **403** |
| `chat_message` والرسالة مش موجودة في Firestore | **404** |
| حالة الطلب في Firestore مش مطابقة للحدث | **409** (وفيه `status` الحالي) |
| زيادة الحد (٣٠/دقيقة لكل مرسل، ١٠/دقيقة للمراقب) | **429** |
| السيرفر مش متظبط (مفيش مفتاح) | **503** |

### ٨.٩) إعدادات

| المفتاح | الافتراضي | معناه |
|---|---|---|
| `notify_enabled` | `true` | الإرسال متاح |
| `notify_watch` | `true` | المراقب في الخلفية شغال |
| `notify_poll_seconds` | `60` | كل قد إيه يبص (أقل حاجة ١٥) |
| `notify_max_per_poll` | `50` | أقصى إشعارات في الدورة |
| `notify_daily_cap` | `2000` | حد يومي للسيرفر |
| `notify_prune_days` | `7` | التوكنات الأقدم من كده بتتشال في التنضيف |
| `notify_messages` | `true` | إشعارات رسايل الشات من المراقب (النداء المباشر `/notify` شغال برضه لو ده مقفول) |
| `notify_calls` | `true` | إشعار مكالمة جاية عند `/call/start` |
| `call_notify_channel` | `""` | قناة الرنين في التطبيق (فاضية = `mutaalim_push_v1`) |
| `notify_shared_full` | `true` | التوكن المشترك يبعت إشعار حر لأي حد — **يتقفل في الإنتاج** |

> **حد أمني مهم:** الإشعار الحر بجلسة مستخدم **مقيّد** (مشرف → عضو في دفعته، أو لنفسه). لكن **التوكن المشترك بيتجاوز القيد** لأنه أصلاً صلاحية أدمن على السيرفر كله. طول ما التطبيق بيشيل التوكن المشترك جوّاه، أي حد يستخرجه يقدر يبعت إشعارات لأي طالب — والقفل الحقيقي هو تحويل التطبيق للجلسات و`auth_mode: firebase`. وقتها حط `notify_shared_full: false` كمان.

---

## ٩) /health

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

## ١٠) الحدود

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

## ١١) الاختبارات (على السيرفر نفسه)

| الملف | بيغطي | النتيجة |
|---|---|---|
| `test_chat.py` | رسايل، مرفقات، رياكشن، رد، تحويل، WAL | ٦٩/٦٩ |
| `test_auth.py` | توكن، Firebase، CORS، نسخ احتياطي | ٢٩/٢٩ |
| `test_calls.py` | signaling، long-poll، مهلة الرنين | ٢٢/٢٢ |
| `test_link.py` | كود الربط + الجدول + السِر الداخلي لوحده | ٢٢/٢٢ |
| `test_health.py` | /health وتقدير المكالمات بالافتراضين | ١٢/١٢ |
| `test_study.py` | الواجبات/الامتحانات/الساعات + منع التكرار | ٢٠/٢٠ |
| `test_bot.py` | البوت نفسه (تليجرام مزيّف) | ٥٩/٥٩ |
| `test_bot_e2e.py` | البوت ضد السيرفر الحقيقي | ١٧/١٧ |
| `test_upload.py` | رفع ١٥٠ ميجا + sha256 + حالات الفشل | ١٢/١٢ |
| `test_calls_load.py` | حمل على /call/* (٨ متصلين) | ٨/٨ |
| `test_isolation.py` | جلسات + عزل + روابط موقّعة + حالة الربط | ٤٨/٤٨ |
| `test_notify.py` | إشعارات + تنضيف + مسح (دفعة/حسابات/Firestore/ملفات/قاعدة) | ٧٠/٧٠ |

**الإجمالي: ٣٨٨ فحص، كلهم خضر.**
