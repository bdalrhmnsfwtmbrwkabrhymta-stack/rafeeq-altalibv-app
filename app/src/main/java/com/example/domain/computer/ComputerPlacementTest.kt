package com.example.domain.computer

/**
 * اختبار تحديد المستوى في قسم الحاسوب.
 *
 * ٣ أسئلة من كل مستوى (١٥ سؤالًا). الدرجة بتحدد المستوى اللي يبدأ منه الطالب:
 * المستوى بيتقدم لو جاوب صح على سؤالين على الأقل من أسئلته، وبيقف عند أول مستوى ماعدّاه.
 */
data class ComputerPlacementQuestion(
    val id: String,
    val level: Int,
    val prompt: String,
    val choices: List<String>,
    val expectedAnswer: String,
    val explanation: String
)

data class ComputerPlacementResult(
    val determinedLevel: Int,
    val percentage: Int,
    val totalCorrect: Int,
    val totalQuestions: Int,
    val timestamp: Long
)

object ComputerPlacementTestData {

    val QUESTIONS: List<ComputerPlacementQuestion> = listOf(
        // ---------- المستوى الأول ----------
        ComputerPlacementQuestion(
            id = "c-pt-1",
            level = 1,
            prompt = "إيه وظيفة المعالج (CPU) في الجهاز؟",
            choices = listOf("تنفيذ الأوامر والعمليات", "عرض الصورة", "تخزين الملفات"),
            expectedAnswer = "تنفيذ الأوامر والعمليات",
            explanation = "المعالج هو اللي بينفذ العمليات. العرض شغل الشاشة، والتخزين شغل الهارد أو SSD."
        ),
        ComputerPlacementQuestion(
            id = "c-pt-2",
            level = 1,
            prompt = "إيه اللي بيفضل محفوظ بعد ما تقفل الجهاز؟",
            choices = listOf("الملفات على التخزين", "البرامج المفتوحة في الرام", "محتوى الذاكرة المؤقتة"),
            expectedAnswer = "الملفات على التخزين",
            explanation = "التخزين دائم، والرام مؤقتة بتتمسح مع القفل."
        ),
        ComputerPlacementQuestion(
            id = "c-pt-3",
            level = 1,
            prompt = "الجهاز بيهنج لما تفتح برامج كتير، إيه الأنسب؟",
            choices = listOf("تزود الرام", "تزود مساحة التخزين", "تغيّر الشاشة"),
            expectedAnswer = "تزود الرام",
            explanation = "البرامج المفتوحة بتستهلك رام، والتهنيج مع برامج كتير سببه الرام مش المساحة."
        ),

        // ---------- المستوى الثاني ----------
        ComputerPlacementQuestion(
            id = "c-pt-4",
            level = 2,
            prompt = "عايز تنقل ملف من مجلد لمجلد من غير نسخة زيادة، تعمل إيه؟",
            choices = listOf("قص ثم لصق", "نسخ ثم لصق", "تحذفه وتنزّله تاني"),
            expectedAnswer = "قص ثم لصق",
            explanation = "القص بينقل الملف، والنسخ بيسيب الأصل فتبقى عندك نسختين."
        ),
        ComputerPlacementQuestion(
            id = "c-pt-5",
            level = 2,
            prompt = "أنهي اسم مجلد هيرفضه ويندوز؟",
            choices = listOf("بحث/2026", "بحث 2026", "بحث-2026"),
            expectedAnswer = "بحث/2026",
            explanation = "الشرطة المائلة (/) ممنوعة في أسماء الملفات لأنها بتستخدم في المسارات."
        ),
        ComputerPlacementQuestion(
            id = "c-pt-6",
            level = 2,
            prompt = "مسحت ملف بالغلط بـ Delete، إزاي ترجعه؟",
            choices = listOf("من سلة المحذوفات", "من مدير المهام", "من إعدادات الشاشة"),
            expectedAnswer = "من سلة المحذوفات",
            explanation = "Delete بيحوّل الملف لسلة المحذوفات، والاستعادة بترجّعه لمكانه."
        ),

        // ---------- المستوى الثالث ----------
        ComputerPlacementQuestion(
            id = "c-pt-7",
            level = 3,
            prompt = "الدالة =SUM(B2:B10) بتعمل إيه؟",
            choices = listOf("بتجمع قيم النطاق", "بتعد الخلايا", "بتحسب المتوسط"),
            expectedAnswer = "بتجمع قيم النطاق",
            explanation = "SUM للجمع، COUNT للعد، AVERAGE للمتوسط."
        ),
        ComputerPlacementQuestion(
            id = "c-pt-8",
            level = 3,
            prompt = "عايز تسلّم بحث شكله ثابت على أي جهاز، تختار إيه؟",
            choices = listOf("PDF", "docx", "txt"),
            expectedAnswer = "PDF",
            explanation = "PDF بيثبت الشكل والخطوط على أي جهاز."
        ),
        ComputerPlacementQuestion(
            id = "c-pt-9",
            level = 3,
            prompt = "ظهرت #### في خلية إكسل، معناها إيه؟",
            choices = listOf("العمود ضيق والرقم مش ظاهر", "المعادلة غلط", "الملف اتلف"),
            expectedAnswer = "العمود ضيق والرقم مش ظاهر",
            explanation = "#### عرض مش خطأ حسابي، ووسّع العمود والرقم هيظهر."
        ),

        // ---------- المستوى الرابع ----------
        ComputerPlacementQuestion(
            id = "c-pt-10",
            level = 4,
            prompt = "إزاي تدور في جوجل على ملفات PDF بس؟",
            choices = listOf("filetype:pdf", "\"pdf\"", "site:pdf"),
            expectedAnswer = "filetype:pdf",
            explanation = "filetype:pdf بيحدد نوع الملف. site: بتحدد الموقع، والتنصيص للبحث الحرفي."
        ),
        ComputerPlacementQuestion(
            id = "c-pt-11",
            level = 4,
            prompt = "إيه الفرق بين الرد على الكل وإعادة التوجيه؟",
            choices = listOf(
                "الرد على الكل بيرد على الموجودين، وإعادة التوجيه بتبعت لشخص جديد",
                "الاتنين نفس الحاجة",
                "إعادة التوجيه بتمسح الرسالة"
            ),
            expectedAnswer = "الرد على الكل بيرد على الموجودين، وإعادة التوجيه بتبعت لشخص جديد",
            explanation = "Reply All بيرد على كل اللي في الرسالة، وForward بيبعت نسخة لحد جديد."
        ),
        ComputerPlacementQuestion(
            id = "c-pt-12",
            level = 4,
            prompt = "عايز تبعت رسالة لناس كتير من غير ما يبان إيميلاتهم لبعض؟",
            choices = listOf("BCC", "CC", "To"),
            expectedAnswer = "BCC",
            explanation = "النسخة المخفية (BCC) بتخفي العناوين عن بعض."
        ),

        // ---------- المستوى الخامس ----------
        ComputerPlacementQuestion(
            id = "c-pt-13",
            level = 5,
            prompt = "إيه أهم خطوة تحمي بيها حساب البريد؟",
            choices = listOf("التحقق بخطوتين", "تغيير الصورة الشخصية", "استخدام اسم مستخدم مختصر"),
            expectedAnswer = "التحقق بخطوتين",
            explanation = "التحقق بخطوتين بيمنع الدخول حتى لو كلمة السر اتكشفت."
        ),
        ComputerPlacementQuestion(
            id = "c-pt-14",
            level = 5,
            prompt = "في الرابط login.bank-secure-eg.com، إيه الدومين الحقيقي؟",
            choices = listOf("bank-secure-eg.com", "bank.com", "login.com"),
            expectedAnswer = "bank-secure-eg.com",
            explanation = "الدومين هو bank-secure-eg.com، وهو مش دومين البنك، والاسم الفرعي مستخدم للتخديع."
        ),
        ComputerPlacementQuestion(
            id = "c-pt-15",
            level = 5,
            prompt = "ليه تكرار نفس كلمة السر في كل الحسابات خطر؟",
            choices = listOf(
                "تسريب موقع واحد بيفتح كل حساباتك",
                "بيبطئ الجهاز",
                "بيخلي الكلمة أقصر"
            ),
            expectedAnswer = "تسريب موقع واحد بيفتح كل حساباتك",
            explanation = "التكرار بيعمم الخطر: كلمة واحدة مكشوفة تفتح كل الأبواب."
        )
    )

    /** Answers is question id -> chosen answer text. */
    fun evaluate(answers: Map<String, String>): ComputerPlacementResult {
        val correct = QUESTIONS.count { answers[it.id] == it.expectedAnswer }
        val percentage = if (QUESTIONS.isEmpty()) 0 else (correct * 100) / QUESTIONS.size
        var determined = 1
        for (level in 1..5) {
            val levelQuestions = QUESTIONS.filter { it.level == level }
            val levelCorrect = levelQuestions.count { answers[it.id] == it.expectedAnswer }
            val passed = levelQuestions.isNotEmpty() && levelCorrect * 2 >= levelQuestions.size
            if (passed) determined = level else break
        }
        return ComputerPlacementResult(
            determinedLevel = determined,
            percentage = percentage,
            totalCorrect = correct,
            totalQuestions = QUESTIONS.size,
            timestamp = System.currentTimeMillis()
        )
    }

    fun levelTitle(levelCode: Int): String = when (levelCode) {
        1 -> "المستوى الأول: أساسيات الحاسوب"
        2 -> "المستوى الثاني: ويندوز والملفات"
        3 -> "المستوى الثالث: وورد وإكسل"
        4 -> "المستوى الرابع: العروض والإنترنت"
        else -> "المستوى الخامس: الأمان والشبكات"
    }
}
