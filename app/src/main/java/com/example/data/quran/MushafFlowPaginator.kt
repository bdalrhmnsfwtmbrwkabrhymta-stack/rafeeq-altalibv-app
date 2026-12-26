package com.example.data.quran

/**
 * ترقيم شاشة القراءة في وضع التدفّق (FLOW).
 *
 * صفحة المصحف المطبوعة ثابتة (٦٠٤)، لكن حجم خط الشاشة بيتغيّر، فلو خلّينا «الصفحة» ثابتة
 * هيحصل واحد من اتنين: إما نقصّ النص، أو نصغّر الخط من غير علم المستخدم. الاتنين مش مصحف.
 * الحل: الشاشة تبقى وحدة العرض، ورقم الصفحة المطبوعة يفضل **مرجع** بيتحسب من أول آية فيها
 * بـ[MushafPagePagination.findPageForSurahAyah]، وشريط التقدم بيتقاس على ٦٠٤.
 *
 * الترقيم هنا حسابي بحت: القياس (كام سطر محتاج الآية) بيتحسب بره ويتسلّم كـ[linesFor]،
 * عشان الحساب يبقى قابل للاختبار من غير Compose.
 */
data class MushafFlowAyah(
    val surahNumber: Int,
    val surahNameAr: String,
    val surahAyahCount: Int,
    val revelationType: String,
    val ayahNumberInSurah: Int,
    val text: String,
    val juzNumber: Int,
    val isSurahStart: Boolean,
    val showBismillahHeader: Boolean
) {
    val key: String get() = "$surahNumber:$ayahNumberInSurah"
}

data class MushafScreen(
    val index: Int,
    val ayahs: List<MushafFlowAyah>,
    /** رقم الصفحة في مصحف الـ٦٠٤ — مرجع مطبوع، مش فهرس الشاشة. */
    val printedPage: Int,
    val juzNumber: Int,
    val primarySurahNumber: Int,
    val primarySurahNameAr: String,
    val startsSurah: Boolean,
    val showBismillahHeader: Boolean,
    /** الآية الأولى في الشاشة مكمّلة لآية بدأت في الشاشة اللي قبلها. */
    val continuedFromPrevious: Boolean = false,
    /** الآية الأخيرة في الشاشة أطول من الشاشة وبتكمل في اللي بعدها. */
    val continuesNext: Boolean = false
)

object MushafFlowPaginator {

    /** عدد أسطر الشاشة من ارتفاعها وحجم سطر الخط. */
    fun maxLinesFor(areaHeightPx: Int, fontSp: Float): Int {
        if (areaHeightPx <= 0 || fontSp <= 0f) return 1
        val lineHeightPx = fontSp * LINE_HEIGHT_MULTIPLIER
        return (areaHeightPx / lineHeightPx).toInt().coerceAtLeast(1)
    }

    /** ارتفاع السطر في المصحف: Amiri محتاج مساحة للحركات. */
    const val LINE_HEIGHT_MULTIPLIER = 2.15f

    /**
     * يبني شاشات القراءة.
     *
     * - كل آية بتظهر مرة واحدة بالظبط.
     * - مفيش شاشة فاضية.
     * - الآية اللي أطول من شاشة كاملة تاخد شاشة لوحدها وتتعلّم `continuesNext` (النص مايتقصّش).
     * - بداية كل سورة تاخد شاشة جديدة، والبسملة تظهر مع أول آية في السورة (غير الفاتحة والتوبة).
     */
    fun paginate(
        surahs: List<SurahDetail>,
        printedPages: List<MushafPage>,
        allSurahInfo: List<SurahInfo>,
        juzList: List<JuzInfo>,
        maxLines: Int,
        /** لو الآية اللي بعدها مش داخلة، نضمّها برضه ونخلي الصفحة تسكرول بدل ما تفضل نصها فاضي. */
        allowOverflowAyah: Boolean = false,
        linesFor: (MushafFlowAyah) -> Int
    ): List<MushafScreen> {
        val safeMaxLines = maxLines.coerceAtLeast(1)
        val flat = flatten(surahs, juzList)
        if (flat.isEmpty()) return emptyList()

        val pageOfAyah: (Int, Int) -> Int = { surah, ayah ->
            MushafPagePagination.findPageForSurahAyah(surah, ayah, printedPages, allSurahInfo)
        }

        val screens = ArrayList<MushafScreen>(flat.size / 8 + 8)
        var current = ArrayList<MushafFlowAyah>()
        var linesLeft = safeMaxLines
        var continuedFromPrevious = false
        var overflowNext = false

        fun flush() {
            if (current.isEmpty()) return
            val first = current.first()
            screens.add(
                MushafScreen(
                    index = screens.size,
                    ayahs = current.toList(),
                    printedPage = pageOfAyah(first.surahNumber, first.ayahNumberInSurah),
                    juzNumber = first.juzNumber,
                    primarySurahNumber = first.surahNumber,
                    primarySurahNameAr = first.surahNameAr,
                    startsSurah = first.isSurahStart,
                    showBismillahHeader = first.showBismillahHeader,
                    continuedFromPrevious = continuedFromPrevious,
                    continuesNext = overflowNext
                )
            )
            current = ArrayList()
            linesLeft = safeMaxLines
            continuedFromPrevious = false
            overflowNext = false
        }

        flat.forEach { ayah ->
            // ٠ مسموح: الآية القصيرة ممكن تشارك سطرها مع اللي بعدها (زي المطبوع).
            // لما كنا بنجبر كل آية على سطر كامل على الأقل، صفحة الفاتحة كانت
            // بتتقفل بعد ٦ آيات والبقية فراغ.
            val needed = linesFor(ayah).coerceAtLeast(0)
            val startsNewSurah = ayah.isSurahStart && ayah.surahNumber != 1

            // السورة الجديدة **مش** بتفتح صفحة جديدة: بتكمّل في نفس الصفحة لو فيه
            // مكان (زي المصحف المطبوع). الراسم بيعرض عنوان السورة والبسملة جوّه
            // الصفحة عند أول آية منها. القطع الإجباري كان بيسيب صفحات نصها فاضي.
            // (بنحسب سطرين إضافيين لعنوان السورة + البسملة عند بدايتها.)
            if (startsNewSurah && current.isNotEmpty()) {
                val headerLines = if (ayah.showBismillahHeader) 2 else 1
                if (headerLines > linesLeft) flush() else linesLeft -= headerLines
            }

            if (needed > linesLeft && current.isNotEmpty()) {
                if (allowOverflowAyah) {
                    // الصفحة فيها مساحة صغيرة والباقي مش كفاية لآية كاملة (زي البقرة
                    // اللي آياتها طويلة). بدل ما نسيب نص الصفحة فاضي، بنضم الآية
                    // ونسيبه يتسكرول جوه الإطار — نفس إحساس المصحف المتصل.
                    current.add(ayah)
                    overflowNext = true
                    flush()
                    return@forEach
                }
                // الآية مش داخلة في الباقي: اقفل الشاشة وابدأ واحدة جديدة.
                flush()
            }

            if (needed > safeMaxLines && current.isEmpty()) {
                // آية أطول من شاشة كاملة: تاخد شاشة لوحدها، والنص بيكمل بالتمرير مش بالقصّ.
                current.add(ayah)
                overflowNext = true
                flush()
                return@forEach
            }

            current.add(ayah)
            linesLeft -= needed
        }
        flush()
        return screens
    }

    /** يبني قائمة الآيات المسطّحة مع رقم الجزء وبداية السورة والبسملة. */
    fun flatten(surahs: List<SurahDetail>, juzList: List<JuzInfo>): List<MushafFlowAyah> {
        val result = ArrayList<MushafFlowAyah>(6236)
        val juzStarts = juzList
            .sortedBy { it.number }
            .map { Triple(it.startSurahNumber, it.startAyahNumber, it.number) }

        surahs.sortedBy { it.info.number }.forEach { surah ->
            surah.ayahs.sortedBy { it.numberInSurah }.forEach { ayah ->
                val juz = juzFor(surah.info.number, ayah.numberInSurah, juzStarts)
                val isStart = ayah.numberInSurah == 1
                result.add(
                    MushafFlowAyah(
                        surahNumber = surah.info.number,
                        surahNameAr = surah.info.nameAr,
                        surahAyahCount = surah.info.numberOfAyahs,
                        revelationType = surah.info.revelationType,
                        ayahNumberInSurah = ayah.numberInSurah,
                        text = ayah.text,
                        juzNumber = juz,
                        isSurahStart = isStart,
                        showBismillahHeader = isStart && surah.info.number != 1 && surah.info.number != 9
                    )
                )
            }
        }
        return result
    }

    private fun juzFor(surah: Int, ayah: Int, juzStarts: List<Triple<Int, Int, Int>>): Int {
        var current = 1
        for ((s, a, number) in juzStarts) {
            val started = surah > s || (surah == s && ayah >= a)
            if (started) current = number else break
        }
        return current
    }

    /** فهرس الشاشة اللي فيها آية معيّنة — للحفظ والرجوع بعد تغيير الخط. */
    fun findScreenForAyah(screens: List<MushafScreen>, surahNumber: Int, ayahNumber: Int): Int {
        if (screens.isEmpty()) return 0
        val exact = screens.indexOfFirst { screen ->
            screen.ayahs.any { it.surahNumber == surahNumber && it.ayahNumberInSurah == ayahNumber }
        }
        if (exact >= 0) return exact
        // أقرب آية بعدها، وإلا آخر شاشة.
        val later = screens.indexOfFirst { screen ->
            screen.ayahs.any { it.surahNumber > surahNumber || (it.surahNumber == surahNumber && it.ayahNumberInSurah > ayahNumber) }
        }
        return if (later >= 0) later else screens.lastIndex
    }

    /** أول آية في شاشة رقم معيّن — تُستخدم لحفظ الموضع قبل إعادة الترقيم. */
    fun firstAyahOf(screens: List<MushafScreen>, screenIndex: Int): MushafFlowAyah? =
        screens.getOrNull(screenIndex)?.ayahs?.firstOrNull()
}
