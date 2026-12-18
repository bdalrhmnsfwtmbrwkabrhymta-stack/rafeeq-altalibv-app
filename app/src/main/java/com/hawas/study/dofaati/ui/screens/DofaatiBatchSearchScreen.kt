package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.background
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
import com.hawas.study.dofaati.BatchAccessState
import com.hawas.study.dofaati.DofaatiViewModel
import com.hawas.study.dofaati.JoinByCodeResult
import com.hawas.study.dofaati.models.DofaatiBatch
import com.hawas.study.dofaati.ui.theme.DofaatiColors

/**
 * البحث عن دفعة بالاسم أو الكود. النتيجة بتظهر باسمها ومشرفها، والضغط عليها
 * بيفتحها لو الطالب عضو، أو يقول له إنه مستني موافقة المشرف أو إن المشرف رفضه،
 * من غير أي وصول للمحتوى قبل الموافقة.
 */
@Composable
fun DofaatiBatchSearchScreen(
    viewModel: DofaatiViewModel,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onOpenBatch: (String) -> Unit
) {
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val members by viewModel.batchMembers.collectAsStateWithLifecycle()
    val joinRequests by viewModel.joinRequests.collectAsStateWithLifecycle()
    val attempted by viewModel.joinAttemptedBatchIds.collectAsStateWithLifecycle()
    val myName by viewModel.currentUserName.collectAsStateWithLifecycle()

    var notice by remember { mutableStateOf<String?>(null) }
    var noticeIsError by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val cleaned = myName.trim()
    val results = remember(batches, query) { viewModel.searchBatches(query) }

    fun stateOf(batch: DofaatiBatch): BatchAccessState {
        if (members.any { it.batchId == batch.id && it.name.trim() == cleaned }) return BatchAccessState.MEMBER
        if (joinRequests.any { it.batchId == batch.id && it.studentName.trim() == cleaned }) return BatchAccessState.PENDING
        if (attempted.contains(batch.id)) return BatchAccessState.REFUSED
        return BatchAccessState.NONE
    }

    fun openOrExplain(batch: DofaatiBatch) {
        when (stateOf(batch)) {
            BatchAccessState.MEMBER -> {
                notice = null
                onOpenBatch(batch.id)
            }
            BatchAccessState.PENDING -> {
                noticeIsError = false
                notice = "طلبك في «${batch.name}» لسه عند المشرف. استنى موافقته قبل ما تشوف المحتوى."
            }
            BatchAccessState.REFUSED -> {
                noticeIsError = true
                notice = "المشرف بتاع «${batch.name}» ما قبلش طلبك، فمش هتقدر تشوف محتوى الدفعة."
            }
            BatchAccessState.NONE -> {
                when (viewModel.requestJoinBatch(batch.id)) {
                    JoinByCodeResult.REQUEST_SENT -> {
                        noticeIsError = false
                        notice = "بعتنالك طلب انضمام لـ«${batch.name}». استنى موافقة المشرف."
                    }
                    JoinByCodeResult.JOINED -> {
                        noticeIsError = false
                        notice = "اتقبلت في «${batch.name}» على طول."
                        onOpenBatch(batch.id)
                    }
                    JoinByCodeResult.ALREADY_IN_BATCH -> {
                        noticeIsError = false
                        onOpenBatch(batch.id)
                    }
                    JoinByCodeResult.CODE_NOT_FOUND -> {
                        noticeIsError = true
                        notice = "مش قادر أوصل للدفعة دي دلوقتي. جرّب تاني."
                    }
                }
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
                        text = "ابحث عن دفعة",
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
                            text = "اسم الدفعة",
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

        if (query.isBlank()) {
            SearchHint("اكتب أول حروف من اسم الدفعة، أو الـ ٨ أرقام بتاع الكود.")
        } else if (results.isEmpty()) {
            SearchHint("مفيش دفعة بالاسم ده. اتأكد من الاسم أو جرّب الكود.")
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("batch_search_results"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(results, key = { it.id }) { batch ->
                    val state = stateOf(batch)
                    BatchSearchResultRow(
                        batch = batch,
                        state = state,
                        onClick = { openOrExplain(batch) }
                    )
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
    batch: DofaatiBatch,
    state: BatchAccessState,
    onClick: () -> Unit
) {
    val label = when (state) {
        BatchAccessState.MEMBER -> "عضو"
        BatchAccessState.PENDING -> "مستني موافقة المشرف"
        BatchAccessState.REFUSED -> "المشرف ما قبلش"
        BatchAccessState.NONE -> "اطلب الانضمام"
    }
    val tint = when (state) {
        BatchAccessState.MEMBER -> Color(0xFF15803D)
        BatchAccessState.PENDING -> Color(0xFFB45309)
        BatchAccessState.REFUSED -> Color(0xFFB42318)
        BatchAccessState.NONE -> DofaatiColors.RoyalBlue
    }
    val icon = when (state) {
        BatchAccessState.MEMBER -> Icons.Default.CheckCircle
        BatchAccessState.PENDING -> Icons.Default.HourglassTop
        BatchAccessState.REFUSED -> Icons.Default.Lock
        BatchAccessState.NONE -> Icons.Default.Groups
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("batch_search_result_${batch.id}")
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
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(21.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = batch.name,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = DofaatiColors.NavyInk
                )
                Text(
                    text = "المشرف: ${batch.adminName} · ${batch.studentsCount} طالب",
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
