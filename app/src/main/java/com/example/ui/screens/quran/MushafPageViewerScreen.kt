package com.example.ui.screens.quran

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.quran.JuzInfo
import com.example.data.quran.MushafFlowAyah
import com.example.data.quran.MushafFlowPaginator
import com.example.data.quran.MushafPage
import com.example.data.quran.MushafPagePagination
import com.example.data.quran.MushafScreen
import com.example.data.quran.SurahDetail
import com.example.data.quran.SurahInfo
import com.example.ui.components.AutoSizeText
import com.example.ui.components.MushafAttributionDialog
import com.example.ui.screens.formatArabicDigits
import com.example.ui.screens.ayahCountLabel
import com.example.ui.theme.AmiriQuranFontFamily
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * شاشة قراءة المصحف.
 *
 * القراءة تدفّق (reflow): الترقيم بيتحسب من حجم الخط ومقاس منطقة النص
 * ([MushafFlowPaginator])، ورقم الصفحة المطبوع (١..٦٠٤) يفضل مرجع في الشريط والفوتر،
 * وشريط التقدم بيتقاس على ٦٠٤ مش على عدد الشاشات.
 *
 * ٣ ثيمات: كلاسيكي ورقي / حديث أزرق / ليلي داكن، والألوان كلها من [MushafPalette].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MushafPageViewerScreen(
    pages: List<MushafPage>,
    surahs: List<SurahDetail>,
    allSurahInfoList: List<SurahInfo>,
    allJuzList: List<JuzInfo>,
    initialPageNumber: Int,
    bookmarkedSurahNumber: Int,
    bookmarkedAyahNumber: Int,
    preferredFontSizeSp: Int,
    mushafThemePreference: String,
    isEnglish: Boolean,
    currentPlayingTitle: String?,
    isAudioPlaying: Boolean,
    isAudioLoading: Boolean,
    audioProgressMs: Int,
    audioDurationMs: Int,
    onPlaySurah: (surahNumber: Int, surahNameAr: String) -> Unit,
    onToggleAudioPlayPause: () -> Unit,
    onStopAudio: () -> Unit,
    onSaveBookmark: (surahNumber: Int, surahNameAr: String, ayahNumber: Int) -> Unit,
    onMarkPageRead: () -> Unit,
    onChangeFontSize: (Int) -> Unit,
    onChangeTheme: (MushafTheme) -> Unit,
    onExit: () -> Unit
) {
    BackHandler { onExit() }

    val mushafTheme = rememberResolvedMushafTheme(mushafThemePreference)
    val palette = mushafPaletteFor(mushafTheme)
    val fontSp = MushafFontSizes.normalize(preferredFontSizeSp).toFloat()

    val coroutineScope = rememberCoroutineScope()

    var targetScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(stiffness = 500f),
        label = "mushafZoomScale"
    )

    var showIndexSheet by remember { mutableStateOf(false) }
    var showAudioBar by remember { mutableStateOf(false) }
    var bookmarkSavedToast by remember { mutableStateOf(false) }
    var showMushafSource by remember { mutableStateOf(false) }

    // الموضع محفوظ بالآية مش بفهرس الشاشة، عشان تغيير الخط ما يضيّعش القارئ.
    var anchor by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    LaunchedEffect(bookmarkSavedToast) {
        if (bookmarkSavedToast) {
            kotlinx.coroutines.delay(1800)
            bookmarkSavedToast = false
        }
    }

    LaunchedEffect(currentPlayingTitle) {
        if (currentPlayingTitle != null) showAudioBar = true
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.screenTop, palette.screenBottom)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("mushaf_viewer_root")
    ) {
        // منطقة النص داخل الإطار: ١٠dp هامش + ١٨.٧dp حشو داخلي على كل جنب.
        val textAreaWidthDp = (maxWidth - 28.7.dp * 2).coerceAtLeast(80.dp)
        val textAreaHeightDp = (maxHeight - 190.dp).coerceAtLeast(120.dp)

        // القياس بقى من الخط نفسه مش من تقدير «حرف × ٠٫٤٦». التقدير كان بيقول إن
        // السطر بياخد ١٦ حرف، والحقيقة على الشاشة ~٤٠ حرف، فالآية القصيرة كانت
        // بتتحسب ٢-٣ سطور وهي سطر واحد، والصفحة كانت بتطلع نصها فاضي.
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val ayahStyle = remember(fontSp) {
            TextStyle(
                fontFamily = AmiriQuranFontFamily,
                fontSize = fontSp.sp,
                lineHeight = (fontSp * MushafFlowPaginator.LINE_HEIGHT_MULTIPLIER).sp
            )
        }
        val textAreaWidthPx = with(density) { textAreaWidthDp.roundToPx() }
        val lineHeightPx = remember(ayahStyle, textAreaWidthPx) {
            measurer.measure(
                text = AnnotatedString("ب"),
                style = ayahStyle,
                constraints = Constraints(maxWidth = textAreaWidthPx)
            ).size.height.coerceAtLeast(1)
        }
        val maxLines = (with(density) { textAreaHeightDp.roundToPx() } / lineHeightPx)
            .coerceAtLeast(1)

        val screens = remember(surahs, pages, fontSp, maxLines, textAreaWidthPx) {
            // الراسم بيحط آيات السورة في **نص واحد** متبربر، فالسطر بيتكسر بين
            // الآيات. قياس كل آية لوحدها كان بيدّيها سطر كامل على الأقل، فمجموع
            // السطور يطلع أكبر من الحقيقة والصفحة تتقفل بدري وتبقى فاضية.
            // الحل: نقيس السورة كلها مرة واحدة (دقيق)، وبنوزّع سطورها على آياتها
            // بنسبة عدد الحروف. ١١٤ قياس بس، مش ٦٢٣٦.
            val linesByAyah = HashMap<String, Int>(8192)
            surahs.forEach { surah ->
                val ordered = surah.ayahs.sortedBy { it.numberInSurah }
                val texts = ordered.map { it.text }
                if (texts.isEmpty()) return@forEach
                val totalLines = measurer.measure(
                    text = AnnotatedString(texts.joinToString(" ")),
                    style = ayahStyle,
                    constraints = Constraints(maxWidth = textAreaWidthPx)
                ).lineCount.coerceAtLeast(1)
                val weights = texts.map { it.length.coerceAtLeast(1) }
                val weightSum = weights.sum().coerceAtLeast(1)
                // توزيع تراكمي: آية قصيرة تاخد ٠ سطر لما تشارك سطرها مع اللي بعدها.
                // (التوزيع اللي كان بيجبر كل آية على سطر كان بيضخّم مجموع السطور.)
                var cumulative = 0.0
                var assigned = 0
                texts.forEachIndexed { i, _ ->
                    cumulative += totalLines.toDouble() * weights[i] / weightSum
                    val throughHere = if (i == texts.lastIndex) totalLines
                    else Math.round(cumulative).toInt()
                    val lines = (throughHere - assigned).coerceAtLeast(0)
                    assigned = throughHere
                    linesByAyah["${surah.info.number}:${ordered[i].numberInSurah}"] = lines
                }
            }
            MushafFlowPaginator.paginate(
                surahs = surahs,
                printedPages = pages,
                allSurahInfo = allSurahInfoList,
                juzList = allJuzList,
                maxLines = maxLines,
                allowOverflowAyah = true,
                linesFor = { ayah ->
                    (linesByAyah[ayah.key] ?: 1) + if (ayah.showBismillahHeader) 1 else 0
                }
            )
        }

        val safeCount = screens.size.coerceAtLeast(1)
        val initialIndex = remember(screens, initialPageNumber) {
            val byPage = screens.indexOfFirst { it.printedPage >= initialPageNumber }
            if (byPage >= 0) byPage else (screens.size - 1).coerceAtLeast(0)
        }
        val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { safeCount })

        // بعد إعادة الترقيم (تغيير الخط) نرجع لنفس الآية.
        LaunchedEffect(screens, anchor) {
            val target = anchor ?: return@LaunchedEffect
            val idx = MushafFlowPaginator.findScreenForAyah(screens, target.first, target.second)
            if (idx != pagerState.currentPage) pagerState.scrollToPage(idx)
            anchor = null
        }

        val currentScreen = screens.getOrNull(pagerState.currentPage)
        val currentPrintedPage = currentScreen?.printedPage ?: initialPageNumber
        val currentSurahInfo = currentScreen?.primarySurahNumber?.let { num ->
            allSurahInfoList.firstOrNull { it.number == num }
        }
        val currentJuzNum = currentScreen?.juzNumber ?: 1

        val isCurrentScreenBookmarked = currentScreen?.ayahs?.any {
            it.surahNumber == bookmarkedSurahNumber && it.ayahNumberInSurah == bookmarkedAyahNumber
        } == true

        fun jumpToPrintedPage(pageNumber: Int) {
            val targetIdx = screens.indexOfFirst { it.printedPage >= pageNumber }
            targetScale = 1f
            panOffset = Offset.Zero
            coroutineScope.launch {
                pagerState.animateScrollToPage(if (targetIdx >= 0) targetIdx else (screens.size - 1).coerceAtLeast(0))
            }
        }

        fun changeFont(delta: Int) {
            val first = currentScreen?.ayahs?.firstOrNull()
            anchor = first?.let { it.surahNumber to it.ayahNumberInSurah }
            val next = (fontSp.toInt() + delta).let {
                if (delta > 0) MushafFontSizes.largerThan(fontSp.toInt()) else MushafFontSizes.smallerThan(fontSp.toInt())
            }
            if (next != fontSp.toInt()) onChangeFontSize(next)
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(modifier = Modifier.fillMaxSize()) {

                // ===== الشريط العلوي بلون الثيم =====
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = palette.paperTop.copy(alpha = 0.97f),
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onExit,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("mushaf_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = if (isEnglish) "Back" else "رجوع",
                                tint = palette.ink,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        val headerText = if (currentSurahInfo != null) {
                            "سورة ${currentSurahInfo.nameAr} • الجزء ${formatArabicDigits(currentJuzNum)} • صفحة ${formatArabicDigits(currentPrintedPage)}"
                        } else {
                            "المصحف الشريف • صفحة ${formatArabicDigits(currentPrintedPage)}"
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 2.dp)
                        ) {
                            AutoSizeText(
                                text = headerText,
                                maxFontSize = 14.5.sp,
                                minFontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = ReadexProFontFamily,
                                color = palette.ink,
                                textAlign = TextAlign.Start,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mushaf_top_title")
                            )
                        }

                        // تبديل الثيم: كلاسيكي ← حديث ← ليلي
                        IconButton(
                            onClick = {
                                val next = when (mushafTheme) {
                                    MushafTheme.CLASSIC -> MushafTheme.MODERN
                                    MushafTheme.MODERN -> MushafTheme.NIGHT
                                    MushafTheme.NIGHT -> MushafTheme.CLASSIC
                                }
                                onChangeTheme(next)
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("mushaf_theme_button")
                        ) {
                            Icon(
                                imageVector = if (mushafTheme == MushafTheme.NIGHT) Icons.Default.LightMode else Icons.Default.DarkMode,
                                contentDescription = if (isEnglish) "Change reading theme" else "تغيير ثيم القراءة",
                                tint = palette.frameOuter,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = { showMushafSource = true },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("mushaf_source_info_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = if (isEnglish) "Text source and license" else "مصدر النص وترخيصه",
                                tint = palette.frameOuter,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = { showIndexSheet = true },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("mushaf_index_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = if (isEnglish) "Index & Page Jump" else "فهرس السور والأجزاء والصفحات",
                                tint = palette.frameOuter,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                val firstAyah = currentScreen?.ayahs?.firstOrNull()
                                if (firstAyah != null) {
                                    onSaveBookmark(
                                        firstAyah.surahNumber,
                                        firstAyah.surahNameAr,
                                        firstAyah.ayahNumberInSurah
                                    )
                                    bookmarkSavedToast = true
                                }
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("mushaf_bookmark_button")
                        ) {
                            Icon(
                                imageVector = if (isCurrentScreenBookmarked || bookmarkSavedToast) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = if (isEnglish) "Bookmark" else "حفظ علامة مرجعية",
                                tint = palette.frameOuter,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                if (currentPlayingTitle != null) {
                                    showAudioBar = !showAudioBar
                                } else if (currentSurahInfo != null) {
                                    showAudioBar = true
                                    onPlaySurah(currentSurahInfo.number, currentSurahInfo.nameAr)
                                }
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("mushaf_audio_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Headphones,
                                contentDescription = if (isEnglish) "Play Surah Audio" else "تشغيل التلاوة الصوتية",
                                tint = palette.frameOuter,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showAudioBar && (currentPlayingTitle != null || isAudioLoading),
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    QuranMiniAudioPlayer(
                        title = currentPlayingTitle ?: "سورة ${currentSurahInfo?.nameAr ?: "الفاتحة"}",
                        isPlaying = isAudioPlaying,
                        isLoading = isAudioLoading,
                        progressMs = audioProgressMs,
                        durationMs = audioDurationMs,
                        onTogglePlayPause = onToggleAudioPlayPause,
                        onStop = {
                            onStopAudio()
                            showAudioBar = false
                        }
                    )
                }

                // ===== منطقة القراءة =====
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .onSizeChanged { viewportSize = it }
                ) {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = targetScale <= 1.02f,
                        beyondViewportPageCount = 1,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("mushaf_horizontal_pager")
                    ) { pageIndex ->
                        val screen = screens.getOrNull(pageIndex)
                        if (screen != null) {
                            val isActive = pageIndex == pagerState.currentPage
                            val pageScale = if (isActive) animatedScale else 1f
                            val pageOffset = if (isActive) panOffset else Offset.Zero

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(isActive) {
                                        if (!isActive) return@pointerInput
                                        detectTapGestures(
                                            onDoubleTap = {
                                                if (targetScale > 1.05f) {
                                                    targetScale = 1f
                                                    panOffset = Offset.Zero
                                                } else {
                                                    targetScale = 1.8f
                                                }
                                            }
                                        )
                                    }
                                    .pointerInput(isActive) {
                                        if (!isActive) return@pointerInput
                                        awaitEachGesture {
                                            awaitFirstDown(requireUnconsumed = false)
                                            do {
                                                val event = awaitPointerEvent()
                                                val pointerCount = event.changes.count { it.pressed }
                                                val zoomChange = event.calculateZoom()
                                                val panChange = event.calculatePan()
                                                val isPinching = pointerCount > 1 && abs(zoomChange - 1f) > 0.002f
                                                val isZoomedPan = targetScale > 1.02f

                                                if (isPinching || (pointerCount > 1 && event.calculateCentroidSize() > 0f)) {
                                                    val nextScale = (targetScale * zoomChange).coerceIn(1f, 2f)
                                                    targetScale = nextScale
                                                    panOffset = if (nextScale <= 1.02f) {
                                                        Offset.Zero
                                                    } else {
                                                        clampPanOffset(panOffset + panChange, nextScale, viewportSize)
                                                    }
                                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                                } else if (isZoomedPan) {
                                                    panOffset = clampPanOffset(panOffset + panChange, targetScale, viewportSize)
                                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                                }
                                            } while (event.changes.any { it.pressed })
                                        }
                                    }
                                    .graphicsLayer {
                                        scaleX = pageScale
                                        scaleY = pageScale
                                        translationX = pageOffset.x
                                        translationY = pageOffset.y
                                    }
                            ) {
                                MushafFlowScreenCanvas(
                                    screen = screen,
                                    palette = palette,
                                    fontSp = fontSp,
                                    isEnglish = isEnglish
                                )
                            }
                        }
                    }

                    // شريط التقدم + رقم الصفحة المطبوع (مرجع ٦٠٤)
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showIndexSheet = true }
                            .testTag("mushaf_page_indicator"),
                        shape = RoundedCornerShape(20.dp),
                        color = palette.buttonBackground,
                        border = BorderStroke(1.dp, palette.buttonBorder),
                        shadowElevation = 3.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "صفحة ${formatArabicDigits(currentPrintedPage)}",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = palette.buttonText
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .width(72.dp)
                                    .height(2.3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(palette.buttonBorder)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(((pagerState.currentPage + 1f) / safeCount).coerceIn(0.01f, 1f))
                                        .background(palette.frameOuter)
                                )
                            }
                        }
                    }

                    val zoomPercent = (targetScale * 100f).roundToInt()
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 10.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                targetScale = 1f
                                panOffset = Offset.Zero
                            }
                            .testTag("mushaf_zoom_badge"),
                        shape = RoundedCornerShape(20.dp),
                        color = palette.buttonBackground,
                        border = BorderStroke(1.dp, if (targetScale > 1.02f) palette.frameOuter else palette.buttonBorder),
                        shadowElevation = 3.dp
                    ) {
                        Text(
                            text = "${formatArabicDigits(zoomPercent)}%",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = if (targetScale > 1.02f) palette.frameOuter else palette.buttonText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = bookmarkSavedToast,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 16.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = palette.primaryBackground,
                            shadowElevation = 4.dp
                        ) {
                            Text(
                                text = "تم حفظ العلامة المرجعية في صفحة ${formatArabicDigits(currentPrintedPage)}",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = palette.primaryText,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // ===== شريط سفلي: حجم الخط − أ + =====
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = palette.paperTop.copy(alpha = 0.97f),
                    shadowElevation = 3.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = palette.buttonBackground,
                                border = BorderStroke(1.dp, palette.buttonBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(
                                        onClick = { changeFont(-1) },
                                        enabled = MushafFontSizes.canShrink(fontSp.toInt()),
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("mushaf_font_minus")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Remove,
                                            contentDescription = if (isEnglish) "Smaller text" else "تصغير الخط",
                                            tint = palette.buttonText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = "أ",
                                        fontFamily = AmiriQuranFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = palette.ink
                                    )
                                    // اسم الحجم المقروء (مريح، كبير…) بدل رقم مجرد:
                                    // «٤٣» لوحدها مكانت مفهومة للمستخدم.
                                    Text(
                                        text = MushafFontSizes.label(fontSp.toInt(), isEnglish),
                                        fontFamily = ReadexProFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = palette.ink,
                                        modifier = Modifier.padding(horizontal = 6.dp)
                                    )
                                    IconButton(
                                        onClick = { changeFont(1) },
                                        enabled = MushafFontSizes.canGrow(fontSp.toInt()),
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("mushaf_font_plus")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = if (isEnglish) "Larger text" else "تكبير الخط",
                                            tint = palette.buttonText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                        }

                        TextButton(
                            onClick = onMarkPageRead,
                            colors = ButtonDefaults.textButtonColors(contentColor = palette.frameOuter)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isEnglish) "Mark read" else "تسجيل قراءة",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            if (showIndexSheet) {
                MushafQuickIndexBottomSheet(
                    currentPageNumber = currentPrintedPage,
                    allSurahInfoList = allSurahInfoList,
                    allJuzList = allJuzList,
                    onJumpToPage = { pageNum ->
                        showIndexSheet = false
                        jumpToPrintedPage(pageNum)
                    },
                    onMarkPageRead = {
                        onMarkPageRead()
                        showIndexSheet = false
                    },
                    onDismiss = { showIndexSheet = false }
                )
            }

            if (showMushafSource) {
                MushafAttributionDialog { showMushafSource = false }
            }
        }
    }
}

/**
 * صفحة واحدة في وضع التدفّق: إطار بلون الثيم، شريط السورة، البسملة، الآيات على سطور متبربرة
 * بوردة رقم في نهاية كل آية، وفوتر فيه الجزء ورقم الصفحة المطبوع.
 */
@Composable
private fun MushafFlowScreenCanvas(
    screen: MushafScreen,
    palette: MushafPalette,
    fontSp: Float,
    isEnglish: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        MushafOrnamentalFrame(palette = palette, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.7.dp, vertical = 14.dp)
            ) {
                if (screen.startsSurah) {
                    MushafSurahHeaderBanner(
                        surahNameAr = screen.primarySurahNameAr,
                        surahNumber = screen.primarySurahNumber,
                        revelationType = screen.ayahs.first().revelationType,
                        ayahCount = screen.ayahs.first().surahAyahCount,
                        palette = palette
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (screen.showBismillahHeader) {
                    Text(
                        text = "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ",
                        fontFamily = AmiriQuranFontFamily,
                        fontSize = (fontSp - 2f).coerceAtLeast(14f).sp,
                        color = palette.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                    )
                }

                val medallionSize = (fontSp * 1.05f).sp
                val inlineMap = remember(screen.index, fontSp, palette) {
                    screen.ayahs.associate { ayah ->
                        val id = "ayah_${ayah.surahNumber}_${ayah.ayahNumberInSurah}"
                        id to InlineTextContent(
                            Placeholder(
                                width = medallionSize,
                                height = medallionSize,
                                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                            )
                        ) {
                            AyahEndMedallion(
                                ayahNumber = ayah.ayahNumberInSurah,
                                palette = palette
                            )
                        }
                    }
                }

                // الصفحة ممكن تحتوي أكتر من سورة (زي المصحف المطبوع)، فبنرسم
                // عنوان وبسملة كل سورة جوّه الصفحة عند أول آية منها.
                val segments = remember(screen.index) {
                    screen.ayahs.groupBy { it.surahNumber }.values.toList()
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("mushaf_screen_text_${screen.index}")
                ) {
                    segments.forEachIndexed { segIndex, seg ->
                        val firstAyah = seg.first()
                        if (segIndex > 0 && firstAyah.isSurahStart) {
                            Spacer(modifier = Modifier.height(6.dp))
                            MushafSurahHeaderBanner(
                                surahNameAr = firstAyah.surahNameAr,
                                surahNumber = firstAyah.surahNumber,
                                revelationType = firstAyah.revelationType,
                                ayahCount = firstAyah.surahAyahCount,
                                palette = palette
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        if (segIndex > 0 && firstAyah.showBismillahHeader) {
                            Text(
                                text = "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ",
                                fontFamily = AmiriQuranFontFamily,
                                fontSize = (fontSp - 2f).coerceAtLeast(14f).sp,
                                color = palette.ink,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp)
                            )
                        }
                        val annotated = buildAnnotatedString {
                            seg.forEach { ayah ->
                                append(ayah.text)
                                append(" ")
                                appendInlineContent(
                                    id = "ayah_${ayah.surahNumber}_${ayah.ayahNumberInSurah}",
                                    alternateText = "۝${formatArabicDigits(ayah.ayahNumberInSurah)}"
                                )
                                append(" ")
                            }
                        }
                        Text(
                            text = annotated,
                            inlineContent = inlineMap,
                            fontFamily = AmiriQuranFontFamily,
                            fontSize = fontSp.sp,
                            lineHeight = (fontSp * MushafFlowPaginator.LINE_HEIGHT_MULTIPLIER).sp,
                            color = palette.ink,
                            textAlign = TextAlign.Justify,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // فوتر الصفحة: الجزء · رقم الصفحة المطبوع · نوع السورة وعدد آياتها
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val first = screen.ayahs.first()
                    Text(
                        text = "الجزء ${formatArabicDigits(screen.juzNumber)}",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 8.7.sp,
                        color = palette.inkSecondary
                    )
                    Text(
                        text = "صفحة ${formatArabicDigits(screen.printedPage)}",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.7.sp,
                        color = palette.pageLabel
                    )
                    Text(
                        text = "${first.revelationType} • ${formatArabicDigits(first.surahAyahCount)} ${ayahCountLabel(first.surahAyahCount)}",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 8.7.sp,
                        color = palette.inkSecondary
                    )
                }
            }
        }
    }
}

private fun clampPanOffset(
    current: Offset,
    scale: Float,
    viewport: IntSize
): Offset {
    if (scale <= 1.02f || viewport.width <= 0 || viewport.height <= 0) {
        return Offset.Zero
    }
    val maxX = ((viewport.width * (scale - 1f)) / 2f).coerceAtLeast(0f)
    val maxY = ((viewport.height * (scale - 1f)) / 2f).coerceAtLeast(0f)
    return Offset(
        x = current.x.coerceIn(-maxX, maxX),
        y = current.y.coerceIn(-maxY, maxY)
    )
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MushafQuickIndexBottomSheet(
    currentPageNumber: Int,
    allSurahInfoList: List<SurahInfo>,
    allJuzList: List<JuzInfo>,
    onJumpToPage: (Int) -> Unit,
    onMarkPageRead: () -> Unit,
    onDismiss: () -> Unit
) {
    var sheetTab by remember { mutableIntStateOf(0) } // 0 = Surahs, 1 = Juz, 2 = Page Slider
    var sliderPage by remember { mutableFloatStateOf(currentPageNumber.toFloat()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "فهرس المصحف الشريف",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = QuranPalette.NavyInk
                )

                TextButton(
                    onClick = onMarkPageRead,
                    colors = ButtonDefaults.textButtonColors(contentColor = QuranPalette.RoyalBlue)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "+ تسجيل قراءة صفحة",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("السور (١١٤)", "الأجزاء (٣٠)", "رقم الصفحة").forEachIndexed { idx, label ->
                    val active = sheetTab == idx
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { sheetTab = idx },
                        shape = RoundedCornerShape(12.dp),
                        color = if (active) QuranPalette.RoyalBlue else QuranPalette.Background,
                        border = if (active) null else BorderStroke(1.dp, QuranPalette.Border)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                            Text(
                                text = label,
                                fontFamily = ReadexProFontFamily,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.5.sp,
                                color = if (active) Color.White else QuranPalette.SlateBody,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (sheetTab) {
                0 -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(allSurahInfoList, key = { it.number }) { surah ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onJumpToPage(surah.page) },
                                shape = RoundedCornerShape(12.dp),
                                color = QuranPalette.Background,
                                border = BorderStroke(1.dp, QuranPalette.Border)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(QuranPalette.RoyalBlue),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = formatArabicDigits(surah.number),
                                                fontFamily = ReadexProFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = Color.White
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = "سورة ${surah.nameAr}",
                                                fontFamily = ReadexProFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                                color = QuranPalette.NavyInk
                                            )
                                            Text(
                                                text = "${formatArabicDigits(surah.numberOfAyahs)} ${ayahCountLabel(surah.numberOfAyahs)} • ${surah.revelationType}",
                                                fontFamily = ReadexProFontFamily,
                                                fontSize = 11.5.sp,
                                                color = QuranPalette.SlateMuted
                                            )
                                        }
                                    }

                                    Text(
                                        text = "ص ${formatArabicDigits(surah.page)}",
                                        fontFamily = ReadexProFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = QuranPalette.RoyalBlue
                                    )
                                }
                            }
                        }
                    }
                }
                1 -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(allJuzList, key = { it.number }) { juz ->
                            val range = MushafPagePagination.getJuzPageRange(juz.number, allJuzList)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onJumpToPage(juz.startPage) },
                                shape = RoundedCornerShape(12.dp),
                                color = QuranPalette.Background,
                                border = BorderStroke(1.dp, QuranPalette.Border)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(QuranPalette.RoyalBlue),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = formatArabicDigits(juz.number),
                                                fontFamily = ReadexProFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = Color.White
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = juz.nameAr,
                                                fontFamily = ReadexProFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = QuranPalette.NavyInk
                                            )
                                            Text(
                                                text = "صفحة ${formatArabicDigits(range.first)} إلى ${formatArabicDigits(range.last)}",
                                                fontFamily = ReadexProFontFamily,
                                                fontSize = 11.5.sp,
                                                color = QuranPalette.SlateMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "الانتقال إلى صفحة ${formatArabicDigits(sliderPage.roundToInt())} من ٦٠٤",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = QuranPalette.RoyalBlue
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Slider(
                            value = sliderPage,
                            onValueChange = { sliderPage = it },
                            valueRange = 1f..604f,
                            colors = SliderDefaults.colors(
                                thumbColor = QuranPalette.RoyalBlue,
                                activeTrackColor = QuranPalette.RoyalBlue,
                                inactiveTrackColor = QuranPalette.RoyalBlueTint
                            )
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { onJumpToPage(sliderPage.roundToInt()) },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = QuranPalette.RoyalBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "فتح الصفحة ${formatArabicDigits(sliderPage.roundToInt())}",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
