package com.example.ui.screens.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import com.app.games.GameShopRepository
import com.app.games.GameShopState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.gamification.GamificationEngine
import com.example.ui.MainViewModel
import com.example.ui.screens.QuestsScreen
import com.example.ui.theme.*
import com.example.data.prayer.arabicDigits

internal data class FeaturePreview(val title: String, val state: String, val actions: List<String> = emptyList())

@Composable
internal fun FeaturePreviewPane(preview: FeaturePreview, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var showStatus by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("رجوع", fontFamily = AppFontFamily) }
        StudySectionTitle(preview.title)
        ReferencePanel {
            Text(preview.state, fontFamily = AppFontFamily)
            Text("معاينة للواجهة. الميزة نفسها لسه مش متاحة.", fontFamily = AppFontFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            preview.actions.forEach { action ->
                OutlinedButton(onClick = { showStatus = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(action, fontFamily = AppFontFamily)
                }
            }
        }
    }
    if (showStatus) AlertDialog(onDismissRequest = { showStatus = false },
        title = { Text(preview.title, fontFamily = AppFontFamily) },
        text = { Text("الإجراء ده لسه مش متاح في النسخة دي.", fontFamily = AppFontFamily) },
        confirmButton = { TextButton(onClick = { showStatus = false }) { Text("تمام", fontFamily = AppFontFamily) } })
}

@Composable
internal fun ReferencePanel(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(23.dp), color = color, tonalElevation = 1.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
    }
}

@Composable
internal fun ReferenceCopy(text: String) {
    Text(text, fontFamily = AppFontFamily, color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp, lineHeight = 18.sp)
}

@Composable
internal fun ReferenceButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, modifier = modifier) { Text(label, fontFamily = AppFontFamily, fontWeight = FontWeight.Bold) }
}

private val challengePreviews = mapOf(
    "room" to FeaturePreview("مذاكرة جماعية", "لسه مفيش قعدة صوتية.", listOf("اعمل قعدة", "ادخل بكود")),
    "friends" to FeaturePreview("تحدّى أصحابك", "لسه ملعبتش مباريات.", listOf("اعمل تحدي", "ادخل بكود")),
    "kingdom" to FeaturePreview("مملكة المذاكرة", "لسه مفيش مملكة مذاكرة.", listOf("ضيف محاضرة")),
    "leaderboard" to FeaturePreview("المتصدرين", "الترتيب حسب نقاط التطبيق من الأعلى للأقل. لسه مفيش ترتيب متاح للعرض."),
)

@Composable
fun ChallengesTab(viewModel: MainViewModel, onNavigate: (String) -> Unit) {
    val settings by viewModel.userSettings.collectAsState()
    val sessions by viewModel.pomodoroLogs.collectAsState()
    val context = LocalContext.current
    val shop = remember(context) { GameShopRepository(context.applicationContext) }
    val wallet by shop.shopStateFlow.collectAsState(initial = null as GameShopState?)
    val level = remember(settings.playerXp) { GamificationEngine.calculateLevelInfo(settings.playerXp) }
    val badges = listOf(sessions.any { it.sessionType == "FOCUS" }, settings.bestGlobalStreak >= 3, settings.bestGlobalStreak >= 7)
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    if (detail == "quests") {
        BackHandler { detail = null }
        QuestsScreen(viewModel, onNavigateBack = { detail = null })
        return
    }
    detail?.let(challengePreviews::get)?.let { preview ->
        FeaturePreviewPane(preview) { detail = null }
        return
    }
    if (detail == "wallet") {
        BackHandler { detail = null }
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { detail = null }) { Text("رجوع", fontFamily = AppFontFamily) }
            StudySectionTitle("محفظة العملات")
            ReferencePanel {
                ReferenceCopy(wallet?.let { "رصيد ألعاب المذاكرة: ${it.coins} عملة" } ?: "جاري تحميل الرصيد…")
                ReferenceButton("افتح ألعاب المذاكرة", { onNavigate("educational_games_hub") })
            }
        }
        return
    }
    val showBadges = detail == "badges"
    if (showBadges) BackHandler { detail = null }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp)
        .testTag("home_challenges_content"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showBadges) {
            TextButton(onClick = { detail = null }) { Text("رجوع", fontFamily = AppFontFamily) }
            StudySectionTitle("إنجازاتي")
            ChallengeBadges(badges)
            return@Column
        }
        ReferencePanel(color = MaterialTheme.colorScheme.tertiaryContainer) {
            ReferenceCopy("تحدي اليوم")
            StudySectionTitle("تحدّي نفسك")
            ReferenceCopy("اعمل امتحان من مادة بتذاكرها، أو كمّل مهام التحدي اليومية.")
            ReferenceButton("اعمل امتحان", { onNavigate("exam_simulator") }, Modifier.fillMaxWidth())
            TextButton(onClick = { detail = "quests" }) { Text("مهام التحدي اليومية", fontFamily = AppFontFamily) }
        }
        ReferencePanel(color = MaterialTheme.colorScheme.inverseSurface) {
            Text("مذاكرة جماعية", color = MaterialTheme.colorScheme.inverseOnSurface,
                fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text("بالصوت مع أصحابك · معاينة", color = MaterialTheme.colorScheme.inverseOnSurface, fontFamily = AppFontFamily)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReferenceButton("اعمل قعدة", { detail = "room" }, Modifier.weight(1f))
                ReferenceButton("ادخل بكود", { detail = "room" }, Modifier.weight(1f))
            }
        }
        ReferencePanel {
            StudyCardGrid(listOf(
                StudyCard("points", "${settings.studentPoints}", "نقطة", Icons.Default.Star, PastelYellow, ToolsOrangePrimary),
                StudyCard("streak", arabicDigits(settings.currentGlobalStreak), "أيام ورا بعض", Icons.Default.LocalFireDepartment, PastelPink, GamesCrimsonPrimary),
                StudyCard("coins", wallet?.coins?.toString() ?: "المحفظة", "عملة من الألعاب", Icons.Default.Savings, PastelMint, EmeraldPrimary),
            ), 3) { detail = if (it.id == "coins") "wallet" else "quests" }
            ReferenceCopy(level.rank.titleAr)
            LinearProgressIndicator(progress = {
                (level.currentLevelXp.toFloat() / level.xpRequiredForNextLevel.coerceAtLeast(1)).coerceIn(0f, 1f)
            }, modifier = Modifier.fillMaxWidth())
        }
        StudySectionTitle("مع صحابك")
        ReferencePanel(color = MaterialTheme.colorScheme.errorContainer) {
            StudySectionTitle("تحدّى أصحابك")
            ReferenceCopy("لسه مفيش مباريات أصحاب. تقدر تفتح مسابقات دفعتك دلوقتي.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReferenceButton("اعمل تحدي", { detail = "friends" }, Modifier.weight(1f))
                ReferenceButton("ادخل بكود", { detail = "friends" }, Modifier.weight(1f))
            }
            TextButton(onClick = { onNavigate("dofaati") }) { Text("مسابقات الدفعة", fontFamily = AppFontFamily) }
        }
        StudySectionTitle("العب وذاكر")
        val games = StudyCard("subject_games", "ألعاب من المادة", "ألعاب حسب صفك وفرعك", Icons.Default.SportsEsports, PastelPink, GamesCrimsonPrimary)
        val kingdom = StudyCard("kingdom", "مملكة المذاكرة", "معاينة", Icons.Default.Castle, PastelYellow, ToolsOrangePrimary)
        StudyCardView(games, { onNavigate("educational_games_hub") }, Modifier.fillMaxWidth(), wide = true)
        StudyCardView(kingdom, { detail = "kingdom" }, Modifier.fillMaxWidth(), wide = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            StudySectionTitle("إنجازاتي")
            TextButton(onClick = { detail = "badges" }) { Text("الكل", fontFamily = AppFontFamily) }
        }
        ChallengeBadges(badges)
        StudySectionTitle("المتصدرين")
        ReferencePanel {
            ReferenceCopy("لسه مفيش ترتيب متاح للعرض.")
            ReferenceCopy("نقاطك: ${settings.studentPoints} · مركزك لسه مش متاح")
            TextButton(onClick = { detail = "leaderboard" }) { Text("شوف ترتيبك", fontFamily = AppFontFamily) }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun ChallengeBadges(earned: List<Boolean>) {
    ReferenceCopy("${arabicDigits(earned.count { it })} من ${arabicDigits(earned.size)}")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        listOf("أول خطوة", "ثلاثة على التوالي", "أسبوع كامل").forEachIndexed { idx, title ->
            Surface(Modifier.weight(1f), color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.heightIn(min = 115.dp).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
                    Icon(listOf(Icons.Default.Eco, Icons.Default.LocalFireDepartment, Icons.Default.Bolt)[idx],
                        contentDescription = null, tint = if (earned[idx]) EmeraldPrimary else MaterialTheme.colorScheme.outline)
                    Text(title, fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    ReferenceCopy(if (earned[idx]) "اتحقق" else "لسه")
                }
            }
        }
    }
}
