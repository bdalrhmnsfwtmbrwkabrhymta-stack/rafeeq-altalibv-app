package com.example.ui.screens.exam

import android.graphics.Bitmap
import android.net.Uri
import com.example.data.prayer.arabicDigits

enum class ExamSourceMode(val labelAr: String, val subtitleAr: String) {
    PDF_SOURCE(
        labelAr = "من ملف PDF",
        subtitleAr = "الامتحان يُبنى حصريًا من محتوى الملف المرفوع بدون أي معلومة من خارجه"
    ),
    TOPICS_INPUT(
        labelAr = "بكتابة المواضيع",
        subtitleAr = "اكتب الدروس أو الوحدات المطلوبة ليصوغ المعلم ورقة امتحان مطابقة للمنهج"
    )
}

enum class ExamEducationStage(
    val id: String,
    val labelAr: String,
    val fullNameAr: String,
    val gradesAr: List<String>,
    val subjectsAr: List<String>,
    val pedagogyGuidanceAr: String
) {
    PRIMARY(
        id = "primary",
        labelAr = "ابتدائي",
        fullNameAr = "المرحلة الابتدائية",
        gradesAr = listOf(
            "الصف الأول الابتدائي",
            "الصف الثاني الابتدائي",
            "الصف الثالث الابتدائي",
            "الصف الرابع الابتدائي",
            "الصف الخامس الابتدائي",
            "الصف السادس الابتدائي"
        ),
        subjectsAr = listOf(
            "اللغة العربية",
            "الرياضيات",
            "العلوم",
            "الدراسات الاجتماعية",
            "اللغة الإنجليزية",
            "التربية الدينية",
            "تكنولوجيا المعلومات"
        ),
        pedagogyGuidanceAr = "مستوى المرحلة الابتدائية: لغة عربية بسيطة وواضحة ومناسبة لعمر الطفل، أسئلة مباشرة وتطبيقات قريبة من حياته، أرقام صغيرة وخطوات قصيرة، وممنوع تمامًا استخدام مصطلحات جامعية أو تعقيدات المرحلة الثانوية."
    ),
    PREPARATORY(
        id = "preparatory",
        labelAr = "إعدادي",
        fullNameAr = "المرحلة الإعدادية",
        gradesAr = listOf(
            "الصف الأول الإعدادي",
            "الصف الثاني الإعدادي",
            "الصف الثالث الإعدادي"
        ),
        subjectsAr = listOf(
            "اللغة العربية",
            "الرياضيات",
            "العلوم",
            "الدراسات الاجتماعية",
            "اللغة الإنجليزية",
            "التربية الدينية",
            "الحاسب الآلي"
        ),
        pedagogyGuidanceAr = "مستوى المرحلة الإعدادية: صياغة علمية متوسطة وواضحة، أسئلة تقيس الفهم والتعليل والمقارنة والتطبيق العملي للقوانين والمسائل متوسطة الخطوات بما يناسب طلاب الصفوف الإعدادية."
    ),
    SECONDARY(
        id = "secondary",
        labelAr = "ثانوي",
        fullNameAr = "المرحلة الثانوية",
        gradesAr = listOf(
            "الصف الأول الثانوي",
            "الصف الثاني الثانوي",
            "الصف الثالث الثانوي"
        ),
        subjectsAr = listOf(
            "اللغة العربية",
            "الفيزياء",
            "الكيمياء",
            "الأحياء",
            "الرياضيات",
            "اللغة الإنجليزية",
            "التاريخ",
            "الجغرافيا",
            "الفلسفة والمنطق",
            "علم النفس والاجتماع",
            "الجيولوجيا"
        ),
        pedagogyGuidanceAr = "مستوى المرحلة الثانوية: دقة علمية ومنهجية عالية، أسئلة تحليل واستنتاج وربط ومسائل متعددة الخطوات بدقة قوانين ووحدات قياس، وخيارات متقاربة مدروسة تميّز الفهم العميق عن الحفظ السطحي."
    );

    companion object {
        fun fromStoredStage(raw: String): ExamEducationStage {
            val lower = raw.lowercase()
            return when {
                "primary" in lower || "ابتدائي" in raw -> PRIMARY
                "prep" in lower || "middle" in lower || "إعدادي" in raw || "اعدادي" in raw -> PREPARATORY
                else -> SECONDARY
            }
        }
    }
}

enum class ExamQuestionType(
    val schemaCode: String,
    val labelAr: String,
    val defaultSectionHeaderAr: String
) {
    MCQ(
        schemaCode = "MCQ",
        labelAr = "اختيار من متعدد",
        defaultSectionHeaderAr = "اختر الإجابة الصحيحة مما بين القوسين"
    ),
    TRUE_FALSE(
        schemaCode = "TRUE_FALSE",
        labelAr = "صح وخطأ",
        defaultSectionHeaderAr = "ضع علامة (✓) أمام العبارة الصحيحة وعلامة (✗) أمام العبارة الخطأ"
    ),
    SHORT_ANSWER(
        schemaCode = "SHORT_ANSWER",
        labelAr = "إجابة قصيرة",
        defaultSectionHeaderAr = "أجب بإجابة قصيرة ودقيقة عما يلي"
    ),
    ESSAY_PROBLEM(
        schemaCode = "ESSAY_PROBLEM",
        labelAr = "مقالي ومسائل",
        defaultSectionHeaderAr = "الأسئلة المقالية والمسائل التطبيقية"
    );

    companion object {
        fun fromCode(code: String): ExamQuestionType =
            entries.firstOrNull { it.schemaCode.equals(code.trim(), ignoreCase = true) } ?: SHORT_ANSWER
    }
}

enum class ExamPaperLength(
    val labelAr: String,
    val durationHintMinutes: Int,
    val promptGuidanceAr: String
) {
    COMPACT(
        labelAr = "مختصر",
        durationHintMinutes = 25,
        promptGuidanceAr = "امتحان قصير ودقيق: 2 إلى 3 أسئلة لكل نوع مُختار (بإجمالي تقريبي 8 إلى 10 أسئلة متقنة)."
    ),
    STANDARD(
        labelAr = "متوسط",
        durationHintMinutes = 45,
        promptGuidanceAr = "امتحان فصلي متوازن: 3 إلى 4 أسئلة اختيار من متعدد، 3 صح وخطأ، 2 إلى 3 إجابة قصيرة، و2 مقالي/مسائل (حسب الأنواع المختارة)."
    ),
    COMPREHENSIVE(
        labelAr = "شامل",
        durationHintMinutes = 60,
        promptGuidanceAr = "امتحان شامل على وحدة أو فصل كامل: 5 أسئلة اختيار من متعدد، 4 صح وخطأ، 3 إجابة قصيرة، و3 مقالي/مسائل (حسب الأنواع المختارة)."
    )
}

enum class PdfExtractionMode(val labelAr: String) {
    ON_DEVICE_TEXT("استخراج نص محلي من الـ PDF"),
    INLINE_PDF_MULTIMODAL("قراءة مباشرة لملف الـ PDF المصوّر"),
    RENDERED_PAGE_IMAGES("تحويل صفحات الـ PDF المصوّرة وقراءتها")
}

data class ExamPdfAttachment(
    val uri: Uri,
    val fileName: String,
    val pageCount: Int,
    val fileSizeBytes: Long,
    val extractedText: String,
    val extractionMode: PdfExtractionMode,
    val inlinePdfBytes: ByteArray? = null,
    val renderedPageBitmaps: List<Bitmap> = emptyList()
) {
    val sizeLabelAr: String
        get() = when {
            fileSizeBytes >= 1024 * 1024 -> String.format("%.1f م.ب", fileSizeBytes / (1024.0 * 1024.0))
            fileSizeBytes >= 1024 -> "${fileSizeBytes / 1024} ك.ب"
            else -> "$fileSizeBytes بايت"
        }

    val extractionSummaryAr: String
        get() = when (extractionMode) {
            PdfExtractionMode.ON_DEVICE_TEXT ->
                "تم استخراج النص محليًا • $pageCount صفحة • ${extractedText.length} حرف"
            PdfExtractionMode.INLINE_PDF_MULTIMODAL ->
                "ملف مصوّر (سكان) — سيُقرأ مباشرة • $pageCount صفحة ($sizeLabelAr)"
            PdfExtractionMode.RENDERED_PAGE_IMAGES ->
                "ملف مصوّر كبير — تم تجهيز ${arabicDigits(renderedPageBitmaps.size)} صفحات للقراءة"
        }
}

data class MarkSchemeCriterion(
    val criterionText: String,
    val marks: Int
)

data class ExamQuestionItem(
    val id: String,
    val numberInSection: Int,
    val type: ExamQuestionType,
    val questionText: String,
    val marks: Int,
    val options: List<String> = emptyList(),
    val correctOptionIndex: Int? = null,
    val correctBoolean: Boolean? = null,
    val modelAnswer: String,
    val markScheme: List<MarkSchemeCriterion>,
    val sourceReference: String = ""
)

data class ExamPaperSection(
    val sectionNumber: Int,
    val type: ExamQuestionType,
    val sectionTitle: String,
    val instructions: String,
    val questions: List<ExamQuestionItem>
) {
    val totalMarks: Int
        get() = questions.sumOf { it.marks }
}

data class GeneratedExamPaper(
    val examTitle: String,
    val subject: String,
    val stage: ExamEducationStage,
    val gradeLabel: String,
    val durationMinutes: Int,
    val generalInstructions: String,
    val sourceMode: ExamSourceMode,
    val sourceLabel: String,
    val sections: List<ExamPaperSection>,
    val modelUsed: String
) {
    val totalMarks: Int
        get() = sections.sumOf { it.totalMarks }

    val totalQuestions: Int
        get() = sections.sumOf { it.questions.size }

    val objectiveQuestionsCount: Int
        get() = sections.sumOf { section ->
            section.questions.count { it.type == ExamQuestionType.MCQ || it.type == ExamQuestionType.TRUE_FALSE }
        }
}

enum class ExamSimulatorPhase {
    SETUP,
    GENERATING,
    PAPER
}

enum class ExamPaperTab(val labelAr: String) {
    EXAM_SHEET("ورقة الامتحان"),
    MARK_SCHEME("نموذج الإجابة والدرجات")
}

fun formatArabicMarks(marks: Int): String = when (marks) {
    1 -> "درجة واحدة"
    2 -> "درجتان"
    in 3..10 -> "$marks درجات"
    else -> "$marks درجة"
}
