# BATCH-API.md — بيانات الدفعة على سيرفر اللابتوب (بدل فايربيز)

**الحالة:** **المرحلة ١ (قراية) منفّذة ومتختبرة** — شوف «المرحلة ١ — المنفّذ» في آخر الملف. المراحل ٢/٤/٣ لسه تصميم.

**ليه:** حصة فايربيز المجانية ٥٠ ألف قراية و٢٠ ألف كتابة في اليوم. اختبار يوم ٢٣ ديسمبر استهلكها، ودفعة فيها ٢٠ طالب هتعديها بسهولة. المستخدم رافض يدفع، فبيانات الدفعة تتنقل لسيرفر اللابتوب — زي الشات والملفات والرسايل الصوتية.

**اللي بيتنقل:** الدفعات نفسها (`cohorts`)، الأعضاء (`members`)، طلبات الانضمام (`requests`)، الحظر (`bans`)، وصلاحيات الإرسال.
**اللي بيفضل في فايربيز:** تسجيل الدخول وحساب جوجل بس.

---

## ١) المصادقة — نفس أسلوب الـAPI الموجود

```
Authorization: Bearer <session | Firebase ID token>
```
- **الجلسة** زي ما هي: `POST /auth/session` بترجّع `s1.…` مدتها ١٥ دقيقة ومربوطة بالـ`uid`.
- **السيرفر بياخد الهوية من التوكن بس** — أي `uid` أو `sender` في الـbody **بيتجاهل** لو فيه توكن (نفس قاعدة `/call/*`). يعني مستحيل حد يكتب باسم حد تاني.
- مفيش `X-Token` في المسارات دي خالص (التوكن المشترك للأدوات الداخلية بس، ومتقفل في الإنتاج بـ`auth_mode: firebase`).

**الأدوار (زي قواعد فايربيز بالحرف):**
| الدور | الشرط |
|---|---|
| `CREATOR` | `cohort.creatorUid == uid` |
| `SUPERVISOR` | `members[uid].role == SUPERVISOR` (أو CREATOR) |
| `STUDENT` | عضو موجود بدور STUDENT |
| `OUTSIDER` | مش عضو — يشوف بس العنوان/الصف لو `visibility` عامة |

**العزل:** كل مسار تحت `/batch/<cohortId>/…`، والسيرفر بيتأكد من العضوية **قبل** أي قراية أو كتابة. مسار دفعة مش عضو فيها = **403** برسالة واحدة موحّدة (مايفرقش بين «مش موجودة» و«مش بتاعتك» عشان مايتسربش وجود الدفعات).

**الحظر:** `bans/<uid>` عالمي. أي حساب محظور بياخد **403 `محظور`** على كل كتابة (رسايل، انضمام، إنشاء دفعة) — نفس `isNotBanned()` في القواعد.

---

## ٢) الـEndpoints (v1)

### الدفعة
| المسار | مين | بيعمل إيه |
|---|---|---|
| `GET /batch` | أي حساب | الدفعات اللي أنا عضو فيها: `[{id,title,stage,gradeYear,role,unread,updatedAt,rev}]` |
| `POST /batch` | أي حساب غير محظور | `{title, educationalStage, gradeYear, visibility, approvalRequired?}` → `{cohort}` |
| `GET /batch/<id>` | عضو | `{cohort, me:{role,canSend,canManage}, counts:{members,pending}}` |
| `PATCH /batch/<id>` | CREATOR: `title`, `pinnedNotice` · SUPERVISOR: `pinnedNotice` بس | تعديل |
| `DELETE /batch/<id>` | CREATOR | `{confirm:"delete"}` — مسح الدفعة وبياناتها |

### الأعضاء
| المسار | مين |
|---|---|
| `GET /batch/<id>/members` | عضو (قايمة الأعضاء بالأسماء والأدوار) |
| `PATCH /batch/<id>/members/<uid>` | SUPERVISOR — `{role:"SUPERVISOR"\|"STUDENT"}` بس |
| `DELETE /batch/<id>/members/<uid>` | نفسه (انسحاب) أو SUPERVISOR (إزالة) |

### طلبات الانضمام
| المسار | مين |
|---|---|
| `POST /batch/<id>/join` | الطالب نفسه — بينشئ طلب `PENDING` أو بينضم فورًا لو `approvalRequired == false` |
| `GET /batch/<id>/requests` | SUPERVISOR — المعلّق بس |
| `POST /batch/<id>/requests/<uid>` | SUPERVISOR — `{action:"approve"\|"reject"}` |
| `DELETE /batch/<id>/requests/<uid>` | صاحب الطلب (إلغاء) أو SUPERVISOR |

**قبول طلب = عمليتين في معاملة واحدة:** تحديث الطلب لـ`APPROVED` + إنشاء العضوية. مستحيل يحصل واحد من غير التاني.

### الصلاحيات والحظر
| المسار | بيرجّع |
|---|---|
| `GET /batch/<id>/permissions` | `{canSend, canManage, canModerate, canPostFiles, reason}` — التطبيق يخفي الزراير على أساسه بدل ما يجرّب ويفشل |
| `GET /bans/me` | `{banned, reason?}` |
| `POST /admin/bans` | أدمن بس (`X-Internal`) — `{uid, reason, until?}` |

### أكواد الدعوة
| المسار | مين |
|---|---|
| `POST /batch/<id>/code` | SUPERVISOR — يولّد/يبدّل كود ٦ حروف |
| `POST /batch/join-by-code` | `{code}` → `{cohortId, joined:true\|pending}` |

---

## ٣) الشكل والاصطلاحات (نفس أسلوب الـAPI الحالي)

```json
{"ok": true, "cohort": {"id":"c1","title":"الثالث الثانوي","stage":"ثانوي","gradeYear":3,
 "creatorUid":"uid-sup","visibility":"PRIVATE","approvalRequired":true,
 "pinnedNotice":"","createdAt":1798000000000,"updatedAt":1798030000000,"rev":7}}
```
- كل الأوقات **مللي ثانية** (`createdAt`, `joinedAt`, `requestedAt`, `decidedAt`) — زي اللي في فايربيز بالحرف، فالتطبيق مايغيّرش أي حاجة في العرض.
- `rev` رقم بيزيد مع كل تعديل على الدفعة أو عضويتها (شوف التزامن تحت).
- الأخطاء زي الموجود: `{ok:false, error:"…", code:409}` مع نفس الأكواد (400/401/403/404/409/429/503).

---

## ٤) التزامن (أهم جزء في التصميم)

- **السيرفر كاتب واحد:** SQLite + `BEGIN IMMEDIATE` تحت القفل اللي مستخدم في المكالمات أصلاً. كل كتابة بتتنفّذ بالترتيب، فمفيش تعارض داخلي.
- **قفل تفاؤلي للعميل:** كل عملية كتابة بتاخد `rev` اللي العميل شايفه (`If-Match` أو `"rev": 7` في الـbody). لو الرقم اتغيّر → **409** ومعاه النسخة الحالية، والتطبيق يعرض «حد عدّل الدفعة، حدّث وشوف».
- **idempotency:** كل عملية كتابة بتاخد `client_op_id` (UUID من التطبيق). نفس الـid مرتين = نفس النتيجة، من غير تكرار. ده اللي بيمنع «قبول» مرتين بدوسة مكررة أو إعادة محاولة بعد نت قطع.
- **قبول/رفض الطلبات:** معاملة واحدة، ولو الطلب اتقرر قبل كده → 409 `already decided`.

---

## ٥) لما اللابتوب يكون مقفول

| الحالة | اللي بيحصل |
|---|---|
| قراية | التطبيق بيعرض **آخر نسخة محفوظة محليًا** ومعاها شريط: «السيرفر مش متاح — دي آخر نسخة من ٣:٤٠م» |
| كتابة | تفشل **فورًا** برسالة واضحة («مش قادر أوصل لسيرفر الدفعة — جرّب لما يرجع») — **مفيش طابور كتابة مؤجل في v1** (طابور مؤجل معناه تعارضات وحلّها معقّد، ومش مستحقينه دلوقتي) |
| إشعارات | مابتتأثرش — الرنين/الرسايل بتيجي من FCM ومن المراقب على السيرفر |
| رجوع السيرفر | التطبيق بيعيد المحاولة تلقائيًا أول ما أي طلب ينجح (poll خفيف كل ٣٠ ثانية على `/health`) |

**قبول المستخدم:** لو اللابتوب قفل، شاشات الدفعة تقف — ده مقبول ومعلن.

---

## ٦) الهجرة من فايربيز

1. `POST /admin/import/firestore {dry_run:true}` — يقرا `cohorts` + `members` + `requests` + `bans` بمفتاح الخدمة ويكتب تقرير أعداد بس.
2. نفس النداء بـ`dry_run:false` — كتابة idempotent (upsert بالـid، والأوقات زي ما هي). يتنفّذ أكتر من مرة بأمان.
3. التطبيق يتنقل قراءة-كتابة للسيرفر بـfeature flag (`batchBackend = "server"`).
4. بعد ما يثبت: **قواعد فايربيز تتقفل للقراية بس** (أو تمنع الكتابة) عشان مفيش نسختين بيتكتبوا.
5. نسخة فايربيز تفضل أرشيف للقراية أسبوع، وبعدها تتشال.

---

## ٧) المخاطر بصراحة

| الخطر | الحجم | التخفيف |
|---|---|---|
| اللابتوب مقفول/الخط قطع | متوسط | مقبول من المستخدم. كاش محلي للقراية + رسالة واضحة. الكتابة بتفشل بسرعة، مش بتضيع |
| IP متغيّر عند المزوّد | منخفض | الاسم العام Tailscale Funnel ثابت؛ تغيّر الـIP مش بيأثر على العميل |
| تعارض تعديلين من مشرفين | منخفض | `rev` + 409 + إعادة تحميل. مش last-write-wins صامت |
| ضياع البيانات | **عالي لو مفيش نسخ** | `chat.db` عليه نسخة يومية بالفعل (systemd timer) — بيانات الدفعة هتقع في نفس الملف، فتتغطى تلقائيًا. أضيف تصدير JSON أسبوعي |
| التوكن المشترك في الـAPK | **عالي** | لازم `auth_mode: firebase` + شيل `SERVER_TOKEN` من البناء **قبل** ما الدفعات تتنقل، وإلا أي حد يستخرج التوكن يعدّل بيانات أي دفعة |
| فايربيز لسه بتتقرا من نسخة قديمة من التطبيق | متوسط | القواعد تتقفل للكتابة، والقراية تفضل شغالة لحد ما الكل يحدّث |
| **الشات لسه على فايربيز** | **عالي** | الرسايل هي أكبر مستهلك للقرايات (كل رسالة = كتابة + قراية لكل واحد فاتح الشات). **نقل الدفعات لوحده مش هيحل الحصة** — لازم الشات ينتقل كمان (المرحلة ٤) |

---

## ٨) المراحل (الأصغر المفيد الأول)

| المرحلة | المحتوى | التقدير |
|---|---|---|
| **١ — قراية** | الجداول + `GET /batch`, `GET /batch/<id>`, `/members` + استيراد من فايربيز + التطبيق يقرا من السيرفر بـflag (الكتابة لسه على فايربيز) | **٣–٤ ساعات** |
| **٢ — العضوية** | `/join`, `/requests`, approve/reject, إزالة عضو, تغيير دور, `/permissions`, `/bans/me` + إيقاف الكتابة في فايربيز | **٤–٥ ساعات** |
| **٣ — إدارة الدفعة** | إنشاء/تعديل/مسح دفعة + أكواد الدعوة + `/batch` index | **٣ ساعات** |
| **٤ — الشات** | رسايل + رياكشنز + مرفقات على السيرفر (المرفقات أصلًا هناك) | **٥–٦ ساعات** |

**الترتيب المقترح:** ١ ← ٢ ← ٤ ← ٣. الشات (٤) هو اللي بيوفّر الحصة فعلًا، فلو الحصة هي الدافع يتقدّم على ٣.

---

## ٩) اللي التطبيق محتاجه (ملخص للباني)

- `ServerBatchClient` جنب `ServerStorageClient` (نفس التوكن ونفس `baseUrl`).
- مفتاح `batchBackend` في الإعدادات: `firestore` (الحالي) أو `server` — للرجوع بضغطة لو حصلت مشكلة.
- كل قراية تتحفظ محليًا كآخر نسخة، وكل شاشة تعرض شريط «مش متصل» لو آخر طلب فشل.
- أي كتابة تاخد `rev` + `client_op_id`، وتتعامل مع **409** بإعادة تحميل مش بإعادة إرسال.


---

## ١٠) المرحلة ١ — المنفّذ (قراية + استيراد)

| المسار | بيرجّع |
|---|---|
| `GET /batch` | `{ok, count, batches:[{id,title,educationalStage,gradeYear,creatorUid,visibility,approvalRequired,pinnedNotice,subjectNames,imageUrl,createdAt,updatedAt,rev,role}]}` |
| `GET /batch/<id>` | `{ok, cohort:{…}, me:{uid,role,canSend,canManage,canModerate,banned}, counts:{members,pending}}` |
| `GET /batch/<id>/members` | `{ok, cohort, count, members:[{uid,userId,cohortId,displayName,gradeYear,role,joinedAt}]}` |
| `POST /admin/import/firestore` | `{dry_run?:true}` → `{ok, dry_run, cohorts, members, requests, bans, skipped}` — **X-Internal بس** |

- التوثيق: `Authorization: Bearer <session|Firebase ID token>`. التوكن المشترك مابيشتغلش على `/batch` (401) — للاختبار الداخلي بس `?uid=` مع `X-Token`.
- غير العضو → **403** «الدفعة مش متاحة للحساب ده» في كل الحالات (نفس الرسالة للدفعة المش موجودة كمان).
- الاستيراد **idempotent** (upsert بالـid) وبيحافظ على الأوقات الأصلية؛ `dry_run` بيعد من غير ما يكتب. صورة الغلاف (`imageBase64`) بتتحول لملف `batches/<id>/cover.jpg` (بحد ٤٠٠ كيلو) والرد بياخد `imageUrl`.
- **نسخة JSON إضافية:** `python3 ~/rafiq-server/server.py --export-batch` بيكتب `backups/batch-<timestamp>.json` فيه الدفعات والأعضاء والطلبات والحظر.
- **اختبارات:** ١٤ فحص في `test_notify.py` (استيراد تجريبي/حقيقي، عزل دفعة عن دفعة، دور كل واحد، الأعداد، idempotency، 401 من غير توكن).


---

## ١١) المرحلة ٢ — المنفّذ (العضوية + الطلبات + الحظر + long-poll)

### المسارات

| المسار | مين يقدر | بيرجّع |
|---|---|---|
| `POST /batch/<id>/join` | أي حساب مسجّل | `{ok, state:"JOINED"|"PENDING", cohort, request?}` |
| `GET /batch/<id>/requests` | مشرف/صاحب الدفعة | `{ok, cohort, count, requests:[{uid,status,requestedAt,displayName}]}` |
| `POST /batch/<id>/requests/<uid>` `{action:"approve"|"reject"}` | مشرف/صاحب | `{ok, status:"APPROVED"|"REJECTED", member}` |
| `DELETE /batch/<id>/requests/<uid>` | صاحب الطلب أو مشرف | `{ok, cohort, cancelled}` |
| `PATCH /batch/<id>/members/<uid>` `{role}` | مشرف/صاحب | `{ok, member}` |
| `DELETE /batch/<id>/members/<uid>` | نفسه (انسحاب) أو مشرف (إزالة) | `{ok, cohort, removed}` |
| `GET /batch/<id>/permissions` | عضو | `{ok, canSend, canManage, canModerate, canPostFiles, banned, reason}` |
| `GET /bans/me` | أي حساب | `{ok, banned, reason, until}` |
| `POST /admin/bans?uid=` `{reason?,until?}` | X-Internal بس | `{ok, uid, banned:true, reason, until}` |
| `DELETE /admin/bans?uid=` | X-Internal بس | `{ok, uid, banned:false}` |
| `GET /batch/<id>/events/poll?since=<id>&wait=<sec>` | عضو | `{ok, cohort, events:[{id,kind,payload,actor,rev,createdAt}], last_id, rev}` |

### السلوك بالتفصيل

- **`/join`** لو الدفعة `approvalRequired=false` → انضمام مباشر (`JOINED`) + حدث `member_joined`. لو `true` → طلب `PENDING` + حدث `request_new`. لو العضو موجود أصلًا → `JOINED` (مش خطأ). **المحظور → 403 «محظور»** قبل أي حاجة.
- **`client_op_id`** في أي كتابة: نفس الـid بيرجّع نفس الرد المحفوظ من غير ما ينفّذ تاني (جدول `op_log`). التطبيق يولّده مرة ويكرره لو الشبكة قطعت.
- **الطلب المتقرر مايتقررش تاني** → 409 مع الحالة الحالية. الرفض مش نهائي: صاحب الطلب يقدر يبعت طلب جديد.
- **الأدوار:** `CREATOR` (صاحب الدفعة) مايتغيّرش دوره ولا يتشالش (409). `SUPERVISOR` يقدر يقبل/يرفض/يرقّي/يشيل. `STUDENT` مايديرش (403) لكن ينسحب من نفسه.
- **`rev`** في `PATCH /members` اختياري: لو بعته وقديم → 409 و`rev` الحالي في الرد (نفس منطق المرحلة ١).
- **`/permissions`** موجودة عشان التطبيق يخفي الزراير من غير ما يجرّب ويفشل بـ403 — نداء واحد عند فتح الشاشة.
- **الحظر** جدول `bans` عام على مستوى الحساب مش الدفعة: المحظور ماينضمش لأي دفعة، و`canSend=false`.
- **`events/poll`**: long-poll بنفس أسلوب `/call/incoming` — يقعد لحد `wait` (افتراضي 20 ثانية، أقصى 25) وبيرجّع أول ما يبقى فيه حدث. `since` هو `last_id` من الرد السابق. الأحداث: `request_new`, `request_approved`, `request_rejected`, `request_cancelled`, `member_joined`, `member_left`, `member_removed`, `member_role`. كل حدث بياخد `rev` الدفعة بعد التغيير، فالتطبيق يعرف يعيد القراية لو محتاج.
- **الاستيراد من غير HTTP:** `python3 ~/rafiq-server/server.py --import-firestore [--dry-run]` — نفس منطق `/admin/import/firestore` بالظبط بس من غير سيرفر ولا توكن، للاستخدام على اللابتوب.
- **`--prune` مش مفعّل** لحد ما الكتابة تتقفل في فايربيز (قرار متفق عليه).
- **اختبارات:** ٢١ فحص جديد في `test_notify.py` (26a–26u) — انضمام مباشر/بموافقة، idempotency بالـ`client_op_id`، صلاحيات المشرف والطالب، قبول/رفض/409، ترقية/تنزيل دور، حماية دور الصاحب، `rev` قديم، انسحاب، حظر/رفع حظر، `/bans/me`، `/permissions`، long-poll والكورسور. **الإجمالي: 459 فحص في ١١ ملف، كلهم خضر.**

---

## ١٢) الـ17 listener في التطبيق — إيه اللي الـAPI بيغطيه وليه

الـlisteners دي كلها Firestore `addSnapshotListener`، ومعناها هنا **مفيش دفع لحظي من السيرفر**. الحل: **long-poll** للحاجات اللي لازم تظهر والشاشة مفتوحة، وقراية عادية (one-shot) للباقي. الأرقام من فرع التطبيق `antigravity-dofaati-fix`.

### دفعات (٦ listeners) — كلهم متغطيين بـlong-poll

| الـlistener | إيه اللي بيسمع له | التغطية |
|---|---|---|
| `observeJoinRequests` | طلبات الانضمام المعلقة | `GET /batch/<id>/events/poll` → `request_new` / `request_approved` / `request_rejected` |
| `observeMyRequest` | حالة طلبي أنا | نفس الـpoll → الأحداث اللي `payload.uid == أنا` |
| `observeMyMembership` | دوري في الدفعة | نفس الـpoll → `member_role` / `member_removed` / `member_left` |
| `observeMembers` | قايمة الأعضاء | نفس الـpoll → `member_joined` / `member_role` / `member_removed` / `member_left` + `GET /members` عند الحدث |
| `observeBatchImage` | صورة الغلاف | نفس الـpoll (`rev` بيتغيّر) + `GET /batch/<id>` |
| `observeMessages` | رسايل الشات | **poll للشات** (المرحلة ٤) — نفس الشكل، `since` بالـmessage id |

**النتيجة:** الستة كلهم بنداء واحد مفتوح لكل شاشة دفعة (`events/poll?since=<last_id>`)، مش ستة.

### شات عام (٢ listeners) — poll لوحده لو اتساب

| الـlistener | التغطية |
|---|---|
| `groups` (قايمة الجروبات العامة) | one-shot عند فتح الشاشة + poll خفيف كل ٦٠ ثانية لو الشاشة مفتوحة |
| `groups/<id>/messages` | poll بنفس شكل `/batch/<id>/events/poll` بس للجروب العام |

دول مش في نطاق الدفعات؛ لو الشات العام هيفضل على فايربيز مش مشكلة، ولو اتنقل ياخد نفس الـpoll.

### باقي الـlisteners (٩) — one-shot أو timer، مش long-poll

| الـlistener | إيه ده | التغطية |
|---|---|---|
| `batch_index` (بحث/قايمة الدفعات) | قايمة الدفعات بالعنوان | **one-shot** عند فتح الشاشة. مش محتاج لحظية |
| `PublicChatFirestoreRepository` | شات عام للأدمن | one-shot |
| `AdminRepository` — ٣ listeners | لوحة الأدمن (مستخدمين، تقارير، إعدادات) | one-shot عند فتح اللوحة + زر تحديث. الأدمن مش محتاج لحظية |
| `FirestorePersistenceRepository` | مزامنة تقدّم المذاكرة | **timer** كل ٥ دقايق (push) + قراية عند الفتح. كتابة مش قراية |
| listeners الإشعارات/التوكنات | FCM tokens | مش متأثر — الإشعارات بتيجي من السيرفر أصلًا |
| باقي الـlisteners (إعدادات/بروفايل) | بيانات الحساب | one-shot |

### القاعدة اللي التطبيق يمشي عليها

1. **افتح poll واحد لكل شاشة** (`events/poll`) بدل ما تفتح listeners متعددة.
2. `since` = `last_id` من آخر رد، محفوظ في الذاكرة بس (مش على القرص).
3. **الـpoll مايشتغلش والتطبيق في الخلفية** — يتقفل في `onStop` ويرجع في `onStart`. ده اللي يمنع استهلاك البطارية والبيانات.
4. أي حدث بيوصل: طبّق التغيير من `payload` لو كفاية، وإلا اقرا الـendpoint المختص مرة واحدة.
5. لو الـpoll رجع 403 (اتشلت من الدفعة أو اتحظرت) → اقفل الشاشة وارجع للقايمة.
6. **مفيش دفع حقيقي**: أقصى تأخير = عمر الطلب المفتوح (٢٠ ثانية). لو الشاشة مفتوحة والنت واقف، آخر محاولة بترجع بعد timeout والتطبيق يعيد.


---

## ١٣) المرحلة ٤ — الشات على السيرفر (المنفّذ)

الشات بقى على اللابتوب بالكامل: قراية وكتابة ورياكشنز وصور وتسجيلات وملفات. **Firestore مش في المسار** — العضوية بتتحقق من الداتابيز المحلية، والملفات أصلًا على السيرفر.

### المسارات

| المسار | بيرجّع |
|---|---|
| `GET /batch/<id>/messages?since_id=&before_id=&limit=` | `{ok, cohort, messages[], count, last_id, last_updated, has_more, me:{uid,role,canSend,canModerate,banned}}` |
| `POST /batch/<id>/messages` | `{ok, id, duplicate, message}` |
| `POST /batch/<id>/messages/<mid>/react` `{emoji}` | `{ok, messageId, reactions:{emoji:عدد}, myReaction, updatedAt}` |
| `DELETE /batch/<id>/messages/<mid>` | `{ok, cohort, deleted}` — صاحب الرسالة أو مشرف |
| `GET /batch/<id>/messages/poll?since_id=&since_updated=&wait=20` | `{ok, messages[], count, last_id, last_updated, initial, wait}` |

### شكل الرسالة (نفس أسماء حقول `CloudCohortMessage`)

```json
{
  "id": "42",
  "cohortId": "cb1",
  "senderUid": "uid-stu",
  "senderName": "أحمد محمود",
  "senderInitial": "أ",
  "text": "السلام عليكم",
  "replyToId": "41",
  "replyToPreview": "معاينة الرسالة الأصلية",
  "attachmentType": "NONE",
  "attachmentName": null,
  "attachmentPath": null,
  "attachmentUrl": null,
  "attachmentThumbUrl": null,
  "attachmentSize": 0,
  "attachmentMime": null,
  "audioDurationSec": 0,
  "reactions": {"❤": 2, "👍": 1},
  "myReaction": "❤",
  "createdAt": 1798035979962,
  "updatedAt": 1798035979962,
  "deleted": false,
  "mine": true,
  "canDelete": true
}
```

### الفروق اللي الباني لازم يعرفها (مهمة)

1. **`attachmentPreviewBase64` مابقتش موجودة.** مفيش base64 جوّه الرسالة خلاص: الملف نفسه على السيرفر، والتطبيق يستخدم `attachmentUrl` (رابط موقّع بينتهي) و`attachmentThumbUrl` للصورة المصغّرة. لو الحقل ناقص في الرد ده مقصود.
2. **مفيش ضغط.** الصور والتسجيلات تترفع أصلية (`PUT /f/batches/<id>/...`) وبعدين تتبعت `attachmentPath` في الرسالة. مفيش `compressImageUriForFirestore` في المسار الجديد.
3. **`createdAt`/`updatedAt` أرقام مللي ثانية** مش `Timestamp`. التطبيق يعمل `Timestamp(ms/1000, (ms%1000)*1_000_000)` لو محتاج النوع القديم.
4. **الرياكشنز:** الرد بيرجّع الخريطة كاملة بعد التغيير. التطبيق **مايحسبش العدد بنفسه** ولا يبعت `currentReactions` — يبعت الإيموجي بس ويستبدل الخريطة باللي رجع. نفس الإيموجي تاني = إزالة (toggle).
5. **المسح ناعم:** الرسالة الممسوحة تفضل في القايمة بـ`deleted:true` ونص فاضي، عشان اللي عنده نسخة قديمة يشوفها اتشالت بدل ما تفضل معلقة.
6. **`id` نص لرقم متزايد.** الترتيب بالـid = ترتيب زمني.
7. **حد النص ٥٠٠٠ حرف** (زي التطبيق).
8. **`attachmentType`:** `NONE | IMAGE | AUDIO | FILE | LINK`. `LINK` بيتخزن كـ`FILE`.
9. **`replyToPreview` بيتحسب على السيرفر** — التطبيق مايبعتش معاينة، بس `replyToId`.
10. **`client_id`** إلزامي عمليًا: نفس الـid بيرجّع نفس الرسالة بـ`duplicate:true` بدل ما يعمل نسخة تانية لما الشبكة تقطع.

### إزاي الشات يشتغل مع الـlong-poll

```kotlin
// أول مرة
val page = get("/batch/$id/messages?limit=50")
var sinceId = page.last_id
var sinceUpdated = page.last_updated
// بعد كده والشاشة مفتوحة (onStart → onStop)
while (active) {
    val r = get("/batch/$id/messages/poll?since_id=$sinceId&since_updated=$sinceUpdated&wait=20")
    // upsert كل رسالة بـid (جديدة أو متغيّرة: رياكشن/مسح)
    sinceId = r.last_id; sinceUpdated = r.last_updated
}
```
الـpoll بيرجّع الرسايل **الجديدة** والرسايل **اللي اتغيّرت** (رياكشن أو مسح) في نفس الرد، فنداء واحد يكفي لكل حاجة بتحصل في الشات. `since_updated` متزايد دايمًا في نفس الدفعة، فمفيش تغيير بيتفوّت.

### الرفع (صور/تسجيل/ملف)

1. `PUT /f/batches/<id>/voice/<name>.m4a` بالبايتس (نفس الـendpoint الموجود، العضوية محلية).
2. `POST /batch/<id>/messages` بـ`attachmentType:"AUDIO"` و`attachmentPath` اللي رجع من الرفع، و`audioDurationSec`.
3. لو الرفع فشل، الرسالة تفضل في التطبيق «مش مترسلة» وتتعاد بنفس `client_id`.

### العضوية بقت محلية

- `/auth/session` بقى يتحقق من العضوية في **الداتابيز المحلية** الأول، وبيسأل Firestore بس عن الدفعات اللي السيرفر مايعرفهاش (فترة انتقالية).
- رفع/تنزيل الملفات (`/f/batches/<id>/...`) بقى كذلك: لو الدفعة موجودة محليًا، القرار محلي. ده اللي بيخلي الشات يشتغل والفايربيز مقفولة.
- **اختبارات:** ٢٥ فحص في `test_notify.py` (27a–27u2) — إرسال نص/صوت، منع غير العضو، منع المحظور، idempotency، ردود، رياكشن وإزالته، مسح ناعم، long-poll (بيستنى، بيجيب الجديد، بيجيب تغيير قديم)، عزل بين دفعتين، وجلسة بتشتغل وFirestore مقفول. **الإجمالي دلوقتي: ٤٨٤ فحص في ١١ ملف، كلهم خضر.**
