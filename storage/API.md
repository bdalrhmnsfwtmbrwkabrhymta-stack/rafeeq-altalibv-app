# ربط التطبيق بسيرفر متعلم — ورقة واحدة

**الرابط:** `https://2009.tail8bfb3b.ts.net` — كل الطلبات والردود JSON UTF-8.
**التوثيق:** دلوقتي هيدر `X-Token: <التوكن>` (من شاشة الإعدادات، مش في الكود). لما نفعّل Firebase: `Authorization: Bearer <Firebase ID token>` بدل الـX-Token، والسيرفر بياخد الـuid من التوكن وبيتجاهل أي `sender` جاي من التطبيق.
**الخطأ:** `{"ok": false, "error": "..."}` — 400 مدخلات، 401 توثيق، 403 مش عضو في الدفعة، 404 مش موجود، 409 مشغول (مكالمات)، 429 زيادة معدل (`retry_after` بالثواني)، 500 سيرفر.
**اسم الغرفة = معرّف الدفعة نفسه** (`cohorts/{id}` أو `groups/{id}`) من غير بادئة — عشان السيرفر يتأكد من العضوية في Firestore.

---

## ١) رفع الملفات (اللي التطبيق محتاجه بكرة)

```
PUT /f/<path>
X-Token: <التوكن>
Content-Length: <حجم الملف بالبايت>
<body خام — مش multipart>
```
- **أقصى حجم للملف: ٥٠٠ ميجا** (`524288000` بايت). أكبر من كده → 413.
- **الرفع مش مجزّأ (no chunked/resumable):** لازم `Content-Length` كامل، والملف كله في الطلب الواحد. لو الاتصال قطع، الرفع يبدأ من الأول.
- الرد: `{"ok": true, "path": "batches/<room>/voice/<uuid>.m4a", "size": 12345, "sha256": "..."}`.
- مسارات مقترحة (أي مسار آمن تحت الجذر مقبول، بشرط مفيش `..`):
  - صوت: `batches/<room>/voice/<uuid>.m4a`
  - صورة: `batches/<room>/img/<uuid>.jpg` + مصغّرة `batches/<room>/img/thumb/<uuid>.jpg`
  - ملف/PDF: `batches/<room>/files/<uuid>.pdf`
- **التنزيل:** `GET /f/<path>` بنفس التوثيق (هيدر أو `?token=`). بيرجع الملف كـ`application/octet-stream` مع `Content-Disposition`.
- **الحذف:** `DELETE /f/<path>` (بيرجع `{"ok":true,"deleted":true}`).
- **القايمة:** `GET /list?prefix=batches/<room>/` → `[{path,size,mtime}]`.
- حجم الملف **مش** بيتحدد بالباقة؛ السيرفر بيحفظه على اللابتوب (٤١٦ جيجا فاضية) — الحد الوحيد ٥٠٠ ميجا للطلب الواحد.

**الترتيب:** ارفع الملف الأول → خد `path` من الرد → ابعته في الرسالة (`file_path` أو جوه `attachments`). لو الملف مرفوع والرسالة فشلت، أعد إرسال الرسالة بنفس `client_id` (مش لازم ترفع تاني).

---

## ٢) الشات

**إرسال رسالة** — `POST /msg`
```json
{"room":"<cohortId>","sender":"<uid>","sender_name":"أحمد","kind":"text","body":"السلام عليكم","client_id":"<uuid>"}
```
- `kind`: `text` | `voice` | `image` | `file` (لو فيه `attachments` وأنواعها مختلفة، السيرفر بيخليها `file`).
- **رد:** `reply_to: <id>` (لازم نفس الغرفة).
- **مرفقات:** `attachments: [{kind, file_path, thumb_path?, width?, height?, size?, mime?, duration?}]` — لحد ١٠.
- **صوت:** `kind:"voice"` + `file_path` + `duration` (مللي ثانية).
- `client_id` إلزامي عمليًا: نفس القيمة تاني = نفس الرسالة (`duplicate: true`) ومفيش تكرار.
- الرد: `{"ok":true,"id":12,"created_at":1797973643742,"duplicate":false,"message":{...}}`

**قراءة** — `GET /msgs?room=<id>&since_id=<آخر id>&limit=100&sender=<uid>`
- بيرجع `{messages: [... تصاعدي], count, last_id, has_more}`. `since_id` = آخر id عندك.
- أول فتح: من غير `since_id`. للرسايل الأقدم: `before_id`.
- `sender` بيخلي `mine` في الرياكشنات تتحسب صح.

**شكل الرسالة:** `{id, room, sender, sender_name, kind, body, file_path, file_url, created_at, client_id, reply_to, forwarded_from, forwarded_room, attachments[], reactions[], reply_preview, forwarded_preview}` — وكل مرفق فيه `file_url` و`thumb_url` نسبيين.

**باقي المسارات:** `GET /rooms` · `POST /read {room,sender,last_id}` · `GET /unread?room=&sender=` · `POST /react {message_id,sender,emoji}` · `POST /forward {room,sender,sender_name,message_id,client_id}` · `GET /whoami` (يتأكد من التوكن).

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
- المكالمة بتتقفل لوحدها `missed` بعد ٤٥ ثانية رنين، وبتتسجل في الشات كرسالة `kind:"call"` جواها `{call_id, status, duration}`.
- `ice_servers` جاهزة للـ`RTCPeerConnection` (STUN دائم + TURN مؤقت بصلاحية ساعة). **مفتاح TURN على السيرفر بس.**

**تسلسل التطبيق:** المتصل `/call/start` → الطرف التاني `/call/incoming` → `/call/signal accept` → المتصل `/call/signal offer` → المتصل بيه `/call/poll` يستلم offer ويبعت `answer` → الاتنين يتبادلوا `ice` عبر `/call/signal` + `/call/poll` → أي طرف `hangup`.

---

## ٤) ربط تليجرام وجدول المذاكرة

**ربط الحساب بالبوت** (التطبيق هو اللي بيولّد الكود — البوت مبياخدش رقم لوحده أبدًا):
```
POST /link/code   {sender:"<uid>"}          → {ok, code, deep_link, expires_in:600, bot_username}
```
- التطبيق يعرض `deep_link` (أو الكود نفسه) للمستخدم. صلاحية ١٠ دقايق، استخدام واحد.
- المستخدم يفتح الرابط → البوت يبعت الكود للسيرفر بالسِر الداخلي → الربط يتم.
- **مفيش أي مسار بياخد رقم تليفون أو uid من غير كود** — أي محاولة زي دي لازم تترفض.

**رفع جدول المذاكرة** (من التطبيق، موثّق):
```
PUT /schedule  {sender:"<uid>", sessions:[
   {"day":1..7, "subject":"عربي", "start":"17:00", "end":"18:00", "note":"", "room":""}
]}   → {ok, count, updated_at}
```
- `day`: ١=السبت … ٧=الجمعة (نفس ترتيب التطبيق).
- أقصى ١٠٠ جلسة، و`start`/`end` لازم `HH:MM`. الجدول بيتخزن كامل كل مرة (الرفع بيستبدل القديم، وقايمة فاضية = مسح).
- التطبيق يرفعه لما الجدول يتغير ولما يفتح — البوت بيقراه وقت التذكير.

**الحدود:** كود ربط ١٠/دقيقة لكل مستخدم، تحديث جدول ٣٠/دقيقة.

## ٤) الحدود

| الحاجة | الحد |
|---|---|
| نص الرسالة | ٤٠٠٠ حرف |
| `room` / `sender` | ٦٤ حرف، `A-Z a-z 0-9 _ - . : @` |
| `sender_name` | ٨٠ حرف |
| `client_id` | ١٢٨ حرف، نفس الحروف الآمنة |
| مرفقات الرسالة | ١٠ |
| حجم الملف | ٥٠٠ ميجا |
| جسم طلب JSON | ٦٤ كيلو |
| رسايل | ٥٠/دقيقة لكل مرسل |
| رياكشنات | ٢٠٠/دقيقة |
| مكالمات جديدة | ٢٠/دقيقة |

**التحديث:** مفيش websocket/push — polling كل ٣ ثواني بـ`since_id` وانت فاتح الشات، وكل ١٥–٣٠ ثانية للبادج.
