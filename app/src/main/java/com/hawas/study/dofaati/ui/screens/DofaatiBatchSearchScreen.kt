package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.ReadexProFontFamily
import com.hawas.study.dofaati.DofaatiViewModel
import com.hawas.study.dofaati.data.CloudBatch
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * البحث عن دفعة بالاسم أو الكود. البيانات بتيجي من فهرس البحث على السيرفر،
 * والحالة (مستني الموافقة / مرفوض / عضو) بتيجي من حالة الطلب على السيرفر،
 * مش من تخمين على الجهاز. المحتوى نفسه مقفول بالقواعد لحد الموافقة.
 */
@Composable
fun DofaatiBatchSearchScreen(
    viewModel: DofaatiViewModel,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onOpenBatch: (String) -> Unit
) {
    val cloud = viewModel.cloud
    val signedIn = cloud.isSignedIn
    val myName by viewModel.currentUserName.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var notice by remember { mutableStateOf<String?>(null) }
    var noticeIsError by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var statuses by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val focusRequester = remember { FocusRequester() }

    val resultsFlow = remember(query, signedIn) {
        if (signedIn) cloud.searchByName(query) else flowOf(emptyList())
    }
    val resultsState by resultsFlow.collectAsStateWithLifecycle(initialValue = null)
    val results = resultsState.orEmpty()
    val loading = resultsState == null && signedIn && query.isNotBlank()
    // آخر استعلام اتنفذ فعليًا (بعد تأخير بسيط). من غيره الشاشة كانت بتعرض
    // «مفيش دفعة بالاسم ده» قبل أي بحث — رسالة خطأ على شاشة فاضية.
    var searchedQuery by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        if (query.isBlank()) {
            searchedQuery = ""
        } else {
            kotlinx.coroutines.delay(350)
            searchedQuery = query
        }
    }
    var stage by remember { mutableStateOf(STAGE_ALL) }
    val filtered = remember(results, stage) {
        if (stage == STAGE_ALL) results else results.filter { normalizeStageLabel(it.educationalStage) == stage }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    // حالة كل نتيجة من السيرفر: MEMBER أو PENDING أو APPROVED أو REJECTED أو NONE
    LaunchedEffect(results.map { it.batchId }, signedIn) {
        if (!signedIn) return@LaunchedEffect
        val map = mutableMapOf<String, String>()
        results.forEach { batch ->
            map[batch.batchId] = if (cloud.isMemberOnce(batch.batchId)) {
                "MEMBER"
            } else {
                cloud.getMyRequestOnce(batch.batchId)?.status ?: "NONE"
            }
        }
        statuses = map
    }

    fun openOrExplain(batch: CloudBatch) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val state = if (cloud.isMemberOnce(batch.batchId)) "MEMBER" else cloud.getMyRequestOnce(batch.batchId)?.status ?: "NONE"
                when (state) {
                    "MEMBER" -> {
                        viewModel.mirrorApprovedCloudBatch(batch)
                        notice = null
                        onOpenBatch(batch.batchId)
                    }
                    "APPROVED" -> {
                        if (viewModel.isLeftCohort(batch.batchId)) {
                            runCatching { cloud.deleteMyJoinRequest(batch.batchId) }
                            val res = cloud.requestJoin(batch.batchId, myName)
                            if (res.isSuccess) {
                                viewModel.clearLeftCohort(batch.batchId)
                                viewModel.watchRequestInSession(batch.batchId)
                                statuses = statuses + (batch.batchId to "PENDING")
                                noticeIsError = false
                                notice = "تم إرسال طلب انضمامك إلى «${batch.title}» من جديد بانتظار موافقة المشرف."
                            } else {
                                noticeIsError = true
                                notice = "مش قادر أبعت طلب جديد — طلبك القديم لسه معتمد على السيرفر. اطلب من المشرف يشيل الطلب القديم الأول."
                            }
                        } else {
                            val healed = cloud.healMembershipIfApproved(
                                batchId = batch.batchId,
                                displayName = myName,
                                gradeYear = batch.gradeYear,
                                maxAttempts = 3
                            )
                            if (healed) {
                                viewModel.mirrorApprovedCloudBatch(batch)
                                noticeIsError = false
                                notice = "طلبك في «${batch.title}» اتعمد. جاري فتح الدفعة."
                                onOpenBatch(batch.batchId)
                            } else {
                                noticeIsError = true
                                notice = "تمت الموافقة على طلبك، لكن تعذّر تفعيل العضوية الآن. جرّب تاني."
                            }
                        }
                    }
                    "PENDING" -> {
                        viewModel.watchRequestInSession(batch.batchId)
                        noticeIsError = false
                        notice = "طلبك في «${batch.title}» لسه عند المشرف. المحتوى بيفتح بعد موافقته."
                    }
                    "REJECTED" -> {
                        noticeIsError = true
                        notice = "المشرف رفض طلبك في «${batch.title}»، فمش هتقدر تشوف محتواها."
                    }
                    else -> {
                        viewModel.clearLeftCohort(batch.batchId)
                        val res = cloud.requestJoin(batch.batchId, myName)
                        if (res.isSuccess) {
                            viewModel.watchRequestInSession(batch.batchId)
                            statuses = statuses + (batch.batchId to "PENDING")
                            noticeIsError = false
                            notice = "انت مش عضو في «${batch.title}» لسه — تم إرسال طلب انضمامك بانتظار موافقة المشرف."
                        } else {
                            noticeIsError = true
                            notice = res.exceptionOrNull()?.message ?: "مش قادر أبعت الطلب دلوقتي. جرّب تاني."
                        }
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("dofaati_batch_search_screen")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                .background(DofaatiColors.HeroGradient)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 22.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        text = "لقي دفعتك",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        color = Color.White
                    )
                }
                Text(
                    text = "اكتب اسم الدفعة أو كودها",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color.White,
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 14.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = DofaatiColors.RoyalBlue,
                    modifier = Modifier.size(20.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "اسم الدفعة أو الكلية أو المدرسة…",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 14.sp,
                            color = DofaatiColors.SlateMuted
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        textStyle = TextStyle(
                            fontFamily = ReadexProFontFamily,
                            fontSize = 15.sp,
                            color = DofaatiColors.NavyInk
                        ),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag("batch_search_input")
                    )
                }
            }
        }

        if (signedIn && query.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 12.dp)
                    .testTag("batch_search_stage_chips"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                STAGE_FILTERS.forEach { label ->
                    val active = stage == label
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (active) DofaatiColors.NavyInk else Color.White,
                        border = BorderStroke(1.dp, if (active) DofaatiColors.NavyInk else Color(0xFFE2E8F0)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { stage = label }
                            .testTag("stage_chip_$label")
                    ) {
                        Text(
                            text = label,
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (active) Color.White else DofaatiColors.SlateBody,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        notice?.let { text ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (noticeIsError) Color(0xFFFDECEC) else Color(0xFFEFF6FF),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 12.dp)
                    .testTag("batch_search_notice")
            ) {
                Text(
                    text = text,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    color = if (noticeIsError) Color(0xFFB42318) else DofaatiColors.RoyalBlue,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }

        when {
            !signedIn -> SearchHint("البحث في الدفعات المشتركة محتاج تسجيل دخول بحساب Google.")
            query.isBlank() -> SearchHint("اكتب كود الدفعة أو اسمها…")
            loading || searchedQuery.isBlank() -> SearchHint("بيدوّر…")
            results.isEmpty() -> SearchHint("مفيش دفعة بالاسم ده. اتأكد من الاسم أو جرّب الكود.")
            filtered.isEmpty() -> SearchHint("مفيش نتائج بالمرحلة دي. جرّب «$STAGE_ALL».")
            else -> {
                if (results.size >= MANY_RESULTS) {
                    Text(
                        text = "نتائج كتير — كمّل كتابة الاسم",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = DofaatiColors.SlateMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .padding(top = 10.dp)
                            .testTag("batch_search_many_hint")
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("batch_search_results"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.batchId }) { batch ->
                        BatchSearchResultRow(
                            batch = batch,
                            status = statuses[batch.batchId] ?: "",
                            onClick = { openOrExplain(batch) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = ReadexProFontFamily,
            fontSize = 13.sp,
            color = DofaatiColors.SlateMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun BatchSearchResultRow(
    batch: CloudBatch,
    status: String,
    onClick: () -> Unit
) {
    // «اطلب» على الحالة المعتمدة كانت بتلبّس الطالب: هو عضو مقبول، وبيشوف
    // «اطلب» فيفتكر إنه لسه محتاج يطلب تاني. المعتمد والعضو زرهم «دخول».
    val label = when (status) {
        "MEMBER" -> "دخول"
        "PENDING" -> "مستني موافقة المشرف"
        "APPROVED" -> "دخول"
        "REJECTED" -> "الطلب مرفوض"
        else -> "اطلب"
    }
    val tint = when (status) {
        "MEMBER" -> Color(0xFF15803D)
        "PENDING" -> Color(0xFFB45309)
        "APPROVED" -> DofaatiColors.RoyalBlue
        "REJECTED" -> Color(0xFFB42318)
        else -> DofaatiColors.RoyalBlue
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("batch_search_result_${batch.batchId}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = batch.title.trim().take(1),
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = tint
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = batch.title,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = DofaatiColors.NavyInk
                )
                Text(
                    text = "${batch.studentsCount} طالب · ${batch.subjectNames.size} مادة",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 11.sp,
                    color = DofaatiColors.SlateMuted
                )
            }
            Text(
                text = label,
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = tint
            )
        }
    }
}

/** «الكل» + مراحل المرجع. الترتيب زي الشاشة. */
private const val STAGE_ALL = "الكل"

/** لما النتائج توصل العدد ده بنقول للمستخدم يكمّل كتابة الاسم. */
private const val MANY_RESULTS = 20

private val STAGE_FILTERS = listOf(
    STAGE_ALL, "جامعة", "ثانوي", "بكالوريا", "إعدادي", "أزهر", "فني", "تمريض"
)

/**
 * تطبيع نص المرحلة لقيمة من شيبس المرحلة.
 *
 * السيرفر لسه بيرجّع المرحلة نص حر (بند ٣.٣ في المواصفات)، فلحد ما يبقى فيه enum
 * على السيرفر، الشيبس بتطابق أشهر الصيغ. اللي مالوش صيغة معروفة بيرجع زي ما هو،
 * فمش بيظهر تحت أي شيب غير «الكل» — من غير تخمين.
 */
internal fun normalizeStageLabel(raw: String): String {
    val text = raw.trim()
    if (text.isEmpty()) return ""
    val lower = text.lowercase()
    STAGE_ALIASES.forEach { (label, keys) ->
        if (keys.any { lower == it || lower.contains(it) }) return label
    }
    return text
}

private val STAGE_ALIASES = listOf(
    "بكالوريا" to listOf("بكالوريا", "baccalaureate"),
    "جامعة" to listOf("جامعة", "جامعي", "كلية", "university", "college"),
    "ثانوي" to listOf("ثانوي", "ثانوى", "ثانوية", "secondary", "high school"),
    "إعدادي" to listOf("إعدادي", "اعدادي", "إعدادى", "اعدادى", "preparatory", "middle school"),
    "أزهر" to listOf("أزهر", "ازهر", "azhar"),
    "فني" to listOf("فني", "فنى", "technical", "vocational"),
    "تمريض" to listOf("تمريض", "nursing")
)
