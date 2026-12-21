package com.app.games.curriculum

/** طلب تشغيل جولة من فهيم: بيحدد الصف والمادة والوحدة والمرحلة من كلام الطالب. */
data class FahimGameLaunch(
    val unitId: String,
    val stageIndex: Int,
    val unitTitle: String
)

/** زرار رد سريع: اللي بيتعرض واللي بيتبعت لما الطالب يدوس. */
data class FahimQuickReply(val label: String, val sendText: String)

sealed interface PlayResolution {
    /** كل حاجة اتحددت — ندخل على مسار الوحدة ونبدأ المرحلة على طول. */
    data class Ready(val launch: FahimGameLaunch, val reply: String) : PlayResolution

    /** محتاج سؤال واحد قصير بأقرب اختيارين/تلاتة. */
    data class NeedChoice(val question: String, val options: List<FahimQuickReply>) : PlayResolution

    /** مفيش إشارة كافية (زي «عايز ألعب» لوحدها) — نرجّع كارت اللعبة كخطة بديلة. */
    data object None : PlayResolution
}

/**
 * بيفهم «عايز ألعب الدرس الأول» / «الوحدة التانية انجليزي» / «عايز ألعب فيزيا الدرس ٣»
 * ويحوّلها لوحدة حقيقية من خريطة المنهج. مش بيخمّن: لو مش قادر يحدد بيسأل سؤال واحد بأزرار.
 */
object FahimPlayIntent {

    private val PLAY_WORDS = listOf(
        "عايز ألعب", "عايز العب", "عاوز ألعب", "عاوز العب", "ألعب", "العب", "لعبة", "لعبه",
        "جولة", "يلا نلعب", "ابدأ اللعب", "play", "game", "لعب"
    )

    private val ORDINALS = linkedMapOf(
        "الاول" to 1, "اول" to 1, "اولى" to 1, "الاولى" to 1, "1" to 1,
        "التاني" to 2, "الثاني" to 2, "تانية" to 2, "التانية" to 2, "الثانية" to 2, "2" to 2,
        "التالت" to 3, "الثالث" to 3, "تالتة" to 3, "التالتة" to 3, "الثالثة" to 3, "3" to 3,
        "الرابع" to 4, "رابعة" to 4, "الرابعة" to 4, "4" to 4,
        "الخامس" to 5, "خامسة" to 5, "الخامسة" to 5, "5" to 5,
        "السادس" to 6, "سادسة" to 6, "السادسة" to 6, "6" to 6
    )

    /** نفس الأرقام بس بمفاتيح موحّدة الحروف (بعد normalize). */
    private val ORDINALS_NORMALIZED: Map<String, Int> by lazy {
        ORDINALS.entries.associate { normalize(it.key) to it.value }
    }

    private val SUBJECT_KEYWORDS = mapOf(
        "ENGLISH" to listOf("انجليزي", "انجلش", "إنجليزي", "english", "انجليزى"),
        "PHYSICS" to listOf("فيزيا", "فيزياء", "physics"),
        "CHEMISTRY" to listOf("كيميا", "كيمياء", "chemistry"),
        "BIOLOGY" to listOf("احياء", "أحياء", "الأحياء", "biology", "bio"),
        "MATH" to listOf("رياضة", "رياضيات", "ماث", "math", "جبر", "هندسة", "تفاضل"),
        "ARABIC" to listOf("عربي", "عربية", "عربى", "arabic", "نحو", "بلاغة"),
        "HISTORY" to listOf("تاريخ", "history"),
        "GEOGRAPHY" to listOf("جغرافيا", "جغرافية", "geography"),
        "PHILOSOPHY" to listOf("فلسفة", "فلسفه", "philosophy"),
        "PSYCHOLOGY" to listOf("علم نفس", "نفس", "اجتماع", "psychology"),
        "FRENCH" to listOf("فرنساوي", "فرنساوى", "french"),
        "GERMAN" to listOf("الماني", "ألماني", "german"),
        "STATISTICS" to listOf("احصاء", "إحصاء", "statistics"),
        "SCIENCE" to listOf("علوم", "science"),
        "SOCIAL" to listOf("دراسات", "اجتماعيات")
    )

    private val EXPLAIN_WORDS = listOf(
        "اشرح", "فسر", "فسّر", "لخص", "لخّص", "وضح", "وضّح", "حل", "علل", "قارن", "عرف", "معنى", "امتحان", "مراجعة"
    )

    fun isPlayIntent(text: String): Boolean {
        val clean = normalize(text)
        if (PLAY_WORDS.any { clean.contains(normalize(it)) }) return true
        // «الوحدة التانية انجليزي» — إشارة وحدة/درس + مادة ومن غير فعل شرح = طلب لعب
        val hasUnitSignal = numberAfter(clean, listOf("الوحدة", "وحده", "unit", "الدرس", "درس")) != null
        val hasSubject = SUBJECT_KEYWORDS.values.any { keys -> keys.any { clean.contains(normalize(it)) } }
        val asksExplanation = EXPLAIN_WORDS.any { clean.contains(normalize(it)) }
        return hasUnitSignal && hasSubject && !asksExplanation
    }

    fun resolve(text: String, gradeTitle: String, repo: CurriculumRepository): PlayResolution {
        val clean = normalize(text)
        val grade = gradeOf(clean, gradeTitle, repo)
            ?: return PlayResolution.NeedChoice(
                question = "أي صف تحب نلعب منه؟",
                options = repo.grades().take(3).map {
                    FahimQuickReply(label = it.title, sendText = "عايز ألعب ${it.title}")
                }
            )

        val available = grade.subjects.filter { repo.units(grade.id, it.id).isNotEmpty() }
        if (available.isEmpty()) {
            return PlayResolution.NeedChoice(
                question = "محتوى ${grade.title} لسه بيتجهز — تحب نلعب من صف تاني؟",
                options = repo.grades().filter { it.id != grade.id }.take(3).map {
                    FahimQuickReply(label = it.title, sendText = "عايز ألعب ${it.title}")
                }
            )
        }

        val wantedSubject = available.firstOrNull { subject ->
            keywordsFor(subject.id).any { clean.contains(normalize(it)) } ||
                normalize(subject.title).let { title -> title.isNotBlank() && clean.contains(title) }
        }

        if (wantedSubject == null) {
            // مفيش أي إشارة مادة/وحدة/درس؟ نرجّع كارت اللعبة كخطة بديلة بدل ما نسأل
            val hasSignal = numberAfter(clean, listOf("الوحدة", "وحده", "unit", "الدرس", "درس")) != null
            if (!hasSignal) return PlayResolution.None
            if (available.size == 1) {
                return buildReady(grade, available.first(), clean, repo)
            }
            return PlayResolution.NeedChoice(
                question = "أي مادة تحب نلعب منها؟",
                options = available.take(3).map {
                    FahimQuickReply(label = it.title, sendText = "عايز ألعب ${it.title}")
                }
            )
        }
        return buildReady(grade, wantedSubject, clean, repo)
    }

    private fun buildReady(
        grade: GradeNode,
        subject: SubjectNode,
        clean: String,
        repo: CurriculumRepository
    ): PlayResolution {
        val units = repo.units(grade.id, subject.id)
        val wantedUnit = numberAfter(clean, listOf("الوحدة", "وحده", "unit"))
        val byTitle = units.firstOrNull {
            val title = normalize(it.title)
            title.isNotBlank() && clean.contains(title)
        }
        val unit = when {
            byTitle != null -> byTitle
            wantedUnit != null -> units.firstOrNull { it.number == wantedUnit }
            units.size == 1 -> units.first()
            else -> null
        }
        if (unit == null) {
            return PlayResolution.NeedChoice(
                question = "أي وحدة في ${subject.title}؟",
                options = units.take(3).map {
                    FahimQuickReply(
                        label = it.title,
                        sendText = "عايز ألعب ${subject.title} ${it.title}"
                    )
                }
            )
        }
        val stage = numberAfter(clean, listOf("الدرس", "درس", "stage", "المرحلة"))?.coerceIn(1, 6) ?: 1
        val reply = buildString {
            append("تمام، ${grade.title} — ${subject.title} ${ordinalLabel(unit.number)}.")
            if (stage > 1) append(" هبدأ من المرحلة $stage.")
            append(" بجهّز الأسئلة")
        }
        return PlayResolution.Ready(
            launch = FahimGameLaunch(unitId = unit.unitId, stageIndex = stage, unitTitle = unit.title),
            reply = reply
        )
    }

    private fun gradeOf(clean: String, gradeTitle: String, repo: CurriculumRepository): GradeNode? {
        val direct = repo.grades().firstOrNull { normalize(it.title) == normalize(gradeTitle) }
        if (direct != null) return direct
        return repo.grades().firstOrNull { g ->
            normalize(gradeTitle).contains(normalize(g.title)) || clean.contains(normalize(g.title))
        }
    }

    private fun keywordsFor(subjectId: String): List<String> =
        SUBJECT_KEYWORDS[subjectId.uppercase()].orEmpty()

    /** رقم الوحدة/الدرس بعد كلمة مفتاحية زي «الوحدة» أو «الدرس». */
    private fun numberAfter(clean: String, markers: List<String>): Int? {
        for (marker in markers) {
            var index = clean.indexOf(normalize(marker))
            while (index >= 0) {
                val tail = clean.substring(index + normalize(marker).length).trim()
                val words = tail.split(" ").filter { it.isNotBlank() }.take(3)
                for (word in words) {
                    ORDINALS_NORMALIZED[word]?.let { return it }
                }
                index = clean.indexOf(normalize(marker), index + 1)
            }
        }
        return null
    }

    private fun ordinalLabel(n: Int): String = when (n) {
        1 -> "الوحدة الأولى"
        2 -> "الوحدة التانية"
        3 -> "الوحدة التالتة"
        4 -> "الوحدة الرابعة"
        5 -> "الوحدة الخامسة"
        6 -> "الوحدة السادسة"
        else -> "الوحدة $n"
    }

    /** توحيد الحروف والأرقام عشان المقارنة تبقى سهلة. */
    fun normalize(text: String): String = buildString {
        for (ch in text.lowercase()) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> append('ا')
                'ى' -> append('ي')
                'ة' -> append('ه')
                '٠', '۰' -> append('0')
                '١', '۱' -> append('1')
                '٢', '۲' -> append('2')
                '٣', '۳' -> append('3')
                '٤', '۴' -> append('4')
                '٥', '۵' -> append('5')
                '٦', '۶' -> append('6')
                'ـ' -> Unit
                else -> if (ch in '\u064B'..'\u065F') Unit else append(ch)
            }
        }
    }.trim()
}
