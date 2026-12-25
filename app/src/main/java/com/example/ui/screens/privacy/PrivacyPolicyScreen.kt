package com.example.ui.screens.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

private data class PolicySection(val title: String, val body: String)

// النص مطابق لسياسة الخصوصية المنشورة على:
// https://bdalrhmnsfwtmbrwkabrhymta-stack.github.io/rafeeq-altalibv-app/privacy-policy.html
private val POLICY_SECTIONS = listOf(
    PolicySection(
        "مين إحنا وإزاي تتواصل معانا",
        "تطبيق «متعلم» أداة مذاكرة لطلبة المدارس والجامعات، طوّره عبد الرحمن صفوت. لأي سؤال عن الخصوصية أو لطلب بياناتك أو حذفها: bdalrhmnsfwtmbrwkabrhymta@gmail.com."
    ),
    PolicySection(
        "البيانات اللي بنجمعها",
        "١) بيانات الحساب: الاسم والبريد الإلكتروني وصورة الحساب من تسجيل الدخول بجوجل، ورقم الموبايل اللي بتكتبه بنفسك، وكلمة المرور لو أنشأت حسابًا برقم الموبايل (متخزّنة مشفّرة عند مزوّد المصادقة ولا نراها). ٢) بيانات دراستك: الصف والمواد والخطة والنتائج والملاحظات والبطاقات والمهام اللي بتضيفها. ٣) المحتوى اللي بتكتبه أو ترفعه: رسايل «دفعات»، رسايل «أفكار متعلم»، التسجيلات الصوتية، الصور، ملفات PDF والواجبات. ٤) الصوت والميكروفون: لما تسجّل رسالة صوتية أو تسجّل محاضرة أو تتكلم مع فهيم. ٥) الكاميرا: لما تمسح ورقة أو باركود أو تصوّر صورة للدفعة. ٦) الموقع: لإحساس مواقيت الصلاة واتجاه القبلة، وبيتبعت لإحداثيات الموقع لمزوّد المواقيت لحسابها. ٧) بيانات الاستخدام على الجهاز: إحصاءات استخدام التطبيقات وإمكانية الوصول، وبتُستخدم محليًا فقط لقفل التطبيقات المشتتة أثناء المذاكرة. ٨) بيانات تقنية: نوع الجهاز وإصدار أندرويد ورمز الإشعارات (FCM token) وسجلات الأخطاء اللازمة لتشغيل التطبيق."
    ),
    PolicySection(
        "إحنا بنستخدم بياناتك ليه",
        "تشغيل الميزات اللي طلبتها (المذاكرة، الدفعات، المحاضرات، فهيم، المواقيت)، وحفظ تقدمك بين الأجهزة، وإرسال إشعارات الدفعات والمهام، والرد على بلاغاتك، وتأمين التطبيق من إساءة الاستخدام. مفيش استخدام لأغراض إعلانية، ومفيش بيع للبيانات."
    ),
    PolicySection(
        "مين بيشوف بياناتك",
        "أنت فقط، وأعضاء الدفعة اللي بتنشر فيها (رسايل الدفعة بيشوفها أعضاء الدفعة)، وأي حد بيشوف «أفكار متعلم» وهي مساحة عامة. الإدارة (المشرف) تقدر تراجع المحتوى وترفضه أو تحذفه لو خالف الشروط. مفيش مشاركة مع أطراف تالتة غير المزوّدين التقنيين المذكورين تحت."
    ),
    PolicySection(
        "المزوّدون التقنيون",
        "جوجل وفايربيز (Firebase): تسجيل الدخول وقاعدة البيانات والإشعارات — خوادم جوجل. Google Gemini: لتوليد شرح فهيم وملخصات التفريغ؛ سؤالك بيتبعت للموديل عشان يجاوب. AlAdhan.com: لحساب مواقيت الصلاة من إحداثيات موقعك. EveryAyah وAlQuran Cloud: لبث التلاوات القرآنية. خادم التطبيق الخاص: لتخزين ملفات وتسجيلات الدفعات. في المكالمات الصوتية، الصوت بيتبعت مباشرة للطرف اللي بتكلمه عبر WebRTC."
    ),
    PolicySection(
        "التخزين والأمان",
        "البيانات بتتخزّن على خوادم جوجل (Firebase) وعلى خادم التطبيق، والاتصالات مشفّرة أثناء النقل (TLS). بيانات الدخول الحساسة على الجهاز متخزّنة مشفّرة. مش بنطلب منك بيانات دفع، ومفيش أي بيانات بطاقات في التطبيق."
    ),
    PolicySection(
        "مدة الاحتفاظ",
        "بيانات حسابك ومحتواك بتفضل محفوظة طول ما حسابك شغّال. لو طلبت حذف الحساب، بنحذف بياناتك خلال ٣٠ يومًا كحد أقصى، ماعدا اللي القانون بيلزمنا نحتفظ بيه أو نسخ النسخ الاحتياطي اللي بتتمسح خلال دورة النسخ."
    ),
    PolicySection(
        "حقوقك",
        "تقدر تعدّل بياناتك من شاشة الحساب، وتطلب نسخة من بياناتك، وتحذف حسابك. الحذف من داخل التطبيق: «شخصي» ← «حذف الحساب»، أو من صفحة الويب: https://bdalrhmnsfwtmbrwkabrhymta-stack.github.io/rafeeq-altalibv-app/delete-account.html"
    ),
    PolicySection(
        "الأطفال",
        "التطبيق موجّه لطلبة من ١٣ سنة أو أكبر. مش بنجمع بيانات من الأطفال تحت ١٣ سنة عن قصد، ولو عرفنا إن فيه حساب كده بنحذفه."
    ),
    PolicySection(
        "الإعلانات",
        "نسخة المتجر مفيش فيها إعلانات، ومفيش تتبّع إعلاني ولا بيع بيانات لمعلنين."
    ),
    PolicySection(
        "الأذونات وليه كل واحدة",
        "الميكروفون: الرسايل الصوتية وتسجيل المحاضرات وفهيم. الكاميرا: المسح الضوئي وصور الدفعات. الموقع: مواقيت الصلاة والقبلة. الإشعارات: تنبيهات الدفعات والمهام والمواقيت. إحصاءات الاستخدام وإمكانية الوصول: قفل التطبيقات المشتتة في وضع المذاكرة الصارم، وبتقدر تقفلها من إعدادات الجهاز في أي وقت. كل إذن بيُطلب لحظة استخدام الميزة، ورفضه بيقفل الميزة لوحدها مش التطبيق."
    ),
    PolicySection(
        "التغييرات على السياسة",
        "لو غيّرنا السياسة بننشر النسخة الجديدة على نفس الرابط مع تاريخ السريان الجديد، ولو التغيير جوهري بنبلغك داخل التطبيق."
    ),
    PolicySection(
        "قانون وسلطة قضائية",
        "السياسة دي محكومة بقوانين جمهورية مصر العربية، من غير إخلال بحقوقك اللي بيمنحها لك قانون بلدك."
    ),
)

@Composable
fun PrivacyPolicyScreen(onNavigateBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PastelBlue, Color.White)))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "سياسة الخصوصية",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { onNavigateBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = TextPrimary)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, bottom = 28.dp)
        ) {
            Text(
                text = "سارية من ٢٥ ديسمبر ٢٠٢٦",
                fontSize = 12.sp,
                color = TextSecondary,
                modifier = Modifier.padding(bottom = 10.dp)
            )
            POLICY_SECTIONS.forEach { section ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .padding(14.dp)
                ) {
                    Text(
                        text = section.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = section.body,
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}
