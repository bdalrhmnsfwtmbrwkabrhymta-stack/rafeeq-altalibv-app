# Play Console — دليل التنفيذ بالترتيب (نص للصق في نص ساعة)

الترتيب هنا هو ترتيب الشاشات في Play Console. كل بند فيه: الشاشة ← اللي تكتبه ← المصدر اللي تنسخ منه.
الحساب المعتمد: **`bdalrhmnsfwtmbrwkabrhymta@gmail.com`** (قرار المالك — حساب المطوّر مايتغيّرش بعد الإنشاء).

---

## قبل ما تبدأ (١٠ دقايق، مرة واحدة)

- [ ] الـAAB جاهز من `store-release.yml` (اسمه `app-store-release.aab`).
- [ ] GitHub Pages مفعّل والروابط الأربعة بتفتح.
- [ ] بصمتي SHA-1 وSHA-256 لمفتاح الرفع معاك (من `keytool -list -v`).

---

## ١) إنشاء حساب المطوّر

**الشاشة:** `play.google.com/console` ← اختار الحساب ← **Yourself** ← Get started.

| الحقل | القيمة |
|---|---|
| نوع الحساب | **Yourself** (فردي، مش منظمة — مفيش D-U-N-S) |
| الاسم | عبد الرحمن صفوت عطا |
| العنوان | عنوانك الحقيقي (بيتحققوا منه) |
| رقم الموبايل | رقمك + كود التحقق |
| الرسوم | **٢٥ دولار** مرة واحدة |
| التحقق من الهوية | بطاقة رقم قومي أو جواز + إثبات عنوان |

⏱️ المراجعة من ساعات لأيام. **ابدأ بيها الأول قبل أي حاجة تانية.**

---

## ٢) إنشاء التطبيق

**الشاشة:** Console ← **Create app**.

| الحقل | القيمة |
|---|---|
| App name | `متعلم — رفيق المذاكرة` |
| Default language | العربية (ar) |
| App or game | **App** |
| Free or paid | **Free** |
| Declarations | ✅ وافق على الاتنين |

---

## ٣) App content (أهم شاشة — كلها هنا)

**الشاشة:** القائمة الجانبية ← **Policy → App content**. املأ بالترتيب اللي بتظهر بيه:

| # | البند | اللي تكتبه | المصدر |
|---|---|---|---|
| ١ | **Privacy policy** | `https://bdalrhmnsfwtmbrwkabrhymta-stack.github.io/rafeeq-altalibv-app/privacy-policy.html` | — |
| ٢ | **App access** | «All functionality requires sign-in. Test account: [ايميل + باسورد حساب اختبار]» + خطوات | تحت |
| ٣ | **Ads** | **No, my app does not contain ads** | — |
| ٤ | **Content ratings** | املأ الاستبيان (تعليم، فيه تفاعل مستخدمين، مفيش عنف/جنس/قمار) | `listing-ar.md` قسم ٦ |
| ٥ | **Target audience** | ١٣ سنة وأكبر · مفيش استهداف أطفال | `listing-ar.md` قسم ٥ |
| ٦ | **News app** | No | — |
| ٧ | **Data safety** | الجدول النهائي | `PLAY-DECLARATIONS.md` قسم ٥ |
| ٨ | **Government apps** | No | — |
| ٩ | **Financial features** | None of the above | — |
| ١٠ | **Health apps** | No | — |
| ١١ | **Full-screen intent** | Yes — استمارة | `PLAY-DECLARATIONS.md` قسم ١ |
| ١٢ | **Foreground service (specialUse)** | استمارتين | `PLAY-DECLARATIONS.md` قسم ٤ |
| ١٣ | **Accessibility** | استمارة + فيديو | `PLAY-DECLARATIONS.md` قسم ٨ + `ACCESSIBILITY-VIDEO.md` |
| ١٤ | **Account deletion** | `…/delete-account.html` + المسار جوه التطبيق | — |

**حساب الاختبار لـApp access:** اعمل حساب واحد بإيميل جديد وباسورد معروف، وسجّله هنا. المراجع
بيدخل بيه. **متستخدمش حسابك الشخصي.**

---

## ٤) Store listing (صفحة المتجر)

**الشاشة:** **Grow → Store presence → Main store listing**.

| الحقل | القيمة | المصدر |
|---|---|---|
| App name | `متعلم — رفيق المذاكرة` | `listing-ar.md` قسم ١ |
| Short description | الوصف القصير (٧٧ حرف) | `listing-ar.md` قسم ٢ |
| Full description | الوصف الكامل | `listing-ar.md` قسم ٣ |
| App icon | 512×512 | `icon-512.png` |
| Feature graphic | 1024×500 | `feature-graphic-1024x500.png` |
| Phone screenshots | ٨ صور 1080×2400 | جولة التصوير (`screenshots/SPEC.md`) |

**الشاشة:** **Store settings**.

| الحقل | القيمة |
|---|---|
| App category | Education |
| Tags | Education |
| Email | bdalrhmnsfwtmbrwkabrhymta@gmail.com |
| Website | `https://bdalrhmnsfwtmbrwkabrhymta-stack.github.io/rafeeq-altalibv-app/` |

---

## ٥) أول رفع → Internal testing

**الشاشة:** **Test and release → Testing → Internal testing → Create new release**.

1. ارفع `app-store-release.aab`.
2. Play App Signing: **استخدم مفتاح جوجل** (الافتراضي) — مش هتحتاج ترفع مفتاح توقيع.
3. Release notes من `listing-ar.md` قسم ٩.
4. **Start rollout**.
5. **بعد الرفع فورًا:** **Setup → App signing** ← انسخ **SHA-1** و**SHA-256**.

---

## ٦) Firebase (بعد الرفع — ٥ دقايق)

**الشاشة:** Firebase Console ← Project settings ← تطبيق `com.aistudio.rafiqaltalib.app.tlzqbp` ← Add fingerprint.

- ضيف **SHA-1** و**SHA-256** من الخطوة ٥.
- نزّل `google-services.json` الجديد، وابعته لخليفة يحدّثه في المستودع.
- ⚠️ **من غير الخطوة دي:** تسجيل الدخول بجوجل هيفشل لكل مستخدم مثبّت من Play.

---

## ٧) الاختبار المغلق (١٤ يوم)

**الشاشة:** **Test and release → Testing → Closed testing → Create track**.

1. ضيف ١٢ إيميل على الأقل.
2. انشر النسخة، وابعتلهم رابط الانضمام.
3. **١٢ مستخدم متصلين متواصلين ١٤ يوم** — لو حد خرج، العدّاد بيتأثر.
4. راقب **Crashes and ANRs** و**Pre-launch report** طول الفترة.

---

## ٨) طلب الإنتاج

**الشاشة:** **Dashboard → Apply for production** بعد ما الـ١٤ يوم يخلصوا.

الأسئلة المتوقعة وإجاباتها:
- «إيه اللي التطبيق بيعمله؟» → تطبيق مذاكرة عربي للطلبة.
- «إزاي اختبرتوه؟» → اختبار مغلق بـ١٢ مستخدم، واختبارات آلية على المحاكي.
- «إيه اللي ممكن يكون مش واضح للمستخدم؟» → اشرح الأذونات (أذان، إمكانية الوصول للوضع الصارم).

---

## ٩) النشر

**الشاشة:** **Production → Create new release** بنفس الـAAB (أو أحدث) ← **Start rollout to Production**.

⏱️ المراجعة من ساعات لأيام. لو اترفض، الرسالة بتقول السبب، ونصلحه ونرفع تاني.

---

## قايمة سريعة: إيه اللي ممكن يوقفك

| العائق | الحل |
|---|---|
| الحساب لسه بيتحقق | استنى — مفيش رفع قبله |
| استمارة إمكانية الوصول مرفوضة | الفيديو + الإفصاح هما الحل، والميزة تتعرض كـ«قفل تطبيقات» مش «تحكم في الجهاز» |
| استمارة الشاشة الكاملة مرفوضة | التطبيق بيطلب الإذن من المستخدم، فمفيش كسر — اذكر ده في الرد |
| Data safety مش مطابق | أي SDK جديد لازم يتحدّث قبل الرفع |
| الأذونات المخفية من المكتبات | البناء بيفحصها ويطلّع تحذير — راجعها قبل الرفع |
