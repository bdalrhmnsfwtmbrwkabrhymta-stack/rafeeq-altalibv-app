package com.example.ui.prayer

import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.prayer.AdhanCatalogDownloadManager
import com.example.domain.prayer.AdhanCatalogItem
import com.example.domain.prayer.AdhanCatalogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.outlined.Info
import com.example.data.prayer.arabicDigits

/**
 * شاشة اختيار صوت الأذان — بتقرا الكتالوج المرخّص من الشبكة.
 *
 * بتعرض لكل صوت: الاسم، المكان، المدة، الجودة الحقيقية (من معدل البت)،
 * الرخصة والمصدر، وحالة الأوفلاين مع تقدّم التنزيل وإلغائه.
 */
@Composable
fun AdhanCatalogSelectorScreen(
    selectedVoiceId: String,
    onSelectVoice: (String) -> Unit,
    onBack: (() -> Unit)? = null,
    embedded: Boolean = false
) {
    val context = LocalContext.current
    val downloadManager = remember { AdhanCatalogDownloadManager(context) }
    val progress by downloadManager.progress.collectAsState()

    var items by remember { mutableStateOf<List<AdhanCatalogItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableStateOf(0) }
    var previewId by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    // شيت الإسناد الكامل: الترخيص برابطه والمصدر برابطه والمؤلف — ده اللي
    // بيلزمه CC BY، واللي بيخلي المستخدم يقدر يتأكد بنفسه قبل التنزيل.
    var creditItem by remember { mutableStateOf<AdhanCatalogItem?>(null) }

    LaunchedEffect(refreshKey) {
        val openedAt = System.currentTimeMillis()
        // ١) اللي على الجهاز فورًا — الشاشة تفتح على قائمة حقيقية مش على لودر.
        val fast = withContext(Dispatchers.IO) { AdhanCatalogRepository.loadFast(context) }
        android.util.Log.i("AdhanCatalog", "screen open: ${fast.size} voices in ${System.currentTimeMillis() - openedAt}ms")
        if (fast.isNotEmpty()) {
            items = fast
            loading = false
        } else {
            loading = true
        }
        // ٢) تحديث الشبكة في الخلفية، والقائمة بتتحدث لما يوصل.
        val fresh = withContext(Dispatchers.IO) { AdhanCatalogRepository.refresh(context) }
        if (!fresh.isNullOrEmpty()) {
            items = fresh
            failed = false
        } else if (items.isEmpty()) {
            failed = true
        }
        loading = false
    }

    DisposableEffect(Unit) {
        onDispose {
            player?.release()
            player = null
        }
    }

    fun stopPreview() {
        player?.runCatching { stop(); release() }
        player = null
        previewId = null
    }

    fun togglePreview(item: AdhanCatalogItem) {
        if (previewId == item.id) {
            stopPreview()
            return
        }
        stopPreview()
        val localFile = downloadManager.fileFor(item.id)
        val source = if (localFile.exists()) localFile.absolutePath else item.primaryUrl
        runCatching {
            val mp = MediaPlayer()
            mp.setDataSource(source)
            mp.setOnPreparedListener { it.start() }
            mp.setOnCompletionListener { stopPreview() }
            mp.setOnErrorListener { _, _, _ -> stopPreview(); true }
            mp.prepareAsync()
            player = mp
            previewId = item.id
        }.onFailure { stopPreview() }
    }

    Surface(
        modifier = Modifier
            .then(if (embedded) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
            .background(Color(0xFFF8FAFC)),
        color = Color(0xFFF8FAFC)
    ) {
        Column(
            modifier = Modifier
                // جوه شاشة بتتمرر رأسيًا (embedded) الارتفاع بيبقى لانهائي،
                // فـfillMaxSize هنا معناه «خد الطول كله» — بنستخدم عرض بس.
                .then(if (embedded) Modifier.fillMaxWidth() else Modifier.fillMaxSize().safeDrawingPadding())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onClick = { stopPreview(); onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text("أصوات الأذان", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "كل صوت مرخّص للاستخدام، والمصدر والرخصة مكتوبين تحت كل واحد",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )
                }
                if (items.isNotEmpty()) {
                    Text(arabicDigits("${items.size} صوت"), fontSize = 12.sp, color = Color(0xFF64748B))
                }
                // مؤشر صغير وقت تحديث الشبكة — الشاشة بتفضل معروضة، مفيش سبينر بيغطيها.
                if (loading && items.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = Color(0xFF0D47A1)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("بيتحدّث…", fontSize = 11.sp, color = Color(0xFF64748B))
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            when {
                // اللودر الكامل بس لما مفيش أي حاجة نعرضها (أول تشغيل بلا كاش ولا asset).
                loading && items.isEmpty() -> Box(
                    if (embedded) Modifier.fillMaxWidth().height(160.dp) else Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }

                failed -> Column(
                    if (embedded) Modifier.fillMaxWidth().height(200.dp) else Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("مش قادر أجيب قائمة الأصوات دلوقتي", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("اتأكد من الاتصال وجرّب تاني", fontSize = 12.sp, color = Color(0xFF64748B))
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF0D47A1),
                        onClick = { refreshKey++ }
                    ) {
                        Text(
                            "إعادة المحاولة",
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }

                else -> {
                    val voiceRow: @Composable (AdhanCatalogItem) -> Unit = { item ->
                        val downloaded = downloadManager.isDownloaded(item.id)
                        val pct = progress[item.id]
                        val selected = item.id == selectedVoiceId

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) Color(0xFFE8F0FE) else Color.White,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                        Text(
                                            "${item.place} · ${item.durationLabel} · ${item.qualityLabel}",
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            Icons.Filled.CheckCircle,
                                            contentDescription = "مختار",
                                            tint = Color(0xFF0D47A1)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "الرخصة: ${item.license} · المؤلف: ${item.author} · المصدر: ${item.source}",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                                // كان نص 11sp بـ2dp حشو — مساحة لمس ~15px، فالضغطة
                                // كانت بتضيع والشيت ما بيفتحش. بقى صف كامل بـtestTag.
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 40.dp)
                                        .clickable { creditItem = item }
                                        .testTag("adhan_credit_link")
                                ) {
                                    Icon(
                                        Icons.Outlined.Info,
                                        contentDescription = null,
                                        tint = Color(0xFF1D4ED8),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "الترخيص والمصدر",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF1D4ED8)
                                    )
                                }
                                Text(
                                    "الحجم: ${item.sizeLabel} · ${item.channels} قناة · ${item.sampleRateHz / 1000} كيلوهرتز",
                                    fontSize = 11.sp,
                                    color = Color(0xFF94A3B8)
                                )

                                Spacer(Modifier.height(8.dp))

                                if (pct != null) {
                                    LinearProgressIndicator(
                                        progress = { pct / 100f },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("بينزّل… $pct٪", fontSize = 11.sp, color = Color(0xFF64748B))
                                        Text(
                                            "إلغاء",
                                            fontSize = 12.sp,
                                            color = Color(0xFFB91C1C),
                                            modifier = Modifier.padding(6.dp)
                                        )
                                        IconButton(onClick = { downloadManager.cancel(item.id) }) {
                                            Icon(
                                                Icons.Filled.Stop,
                                                contentDescription = "إلغاء التنزيل",
                                                tint = Color(0xFFB91C1C)
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (downloaded) {
                                            Text(
                                                "محفوظ على الجهاز · يشتغل بدون نت",
                                                fontSize = 11.sp,
                                                color = Color(0xFF15803D),
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(onClick = { downloadManager.delete(item.id) }) {
                                                Icon(
                                                    Icons.Filled.Delete,
                                                    contentDescription = "حذف",
                                                    tint = Color(0xFF64748B)
                                                )
                                            }
                                        } else {
                                            Text(
                                                "مش محفوظ · ${item.sizeLabel}",
                                                fontSize = 11.sp,
                                                color = Color(0xFF64748B),
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(onClick = { downloadManager.download(item) }) {
                                                Icon(
                                                    Icons.Filled.Download,
                                                    contentDescription = "تنزيل",
                                                    tint = Color(0xFF0D47A1)
                                                )
                                            }
                                        }

                                        IconButton(onClick = { togglePreview(item) }) {
                                            Icon(
                                                if (previewId == item.id) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                                contentDescription = "تجربة",
                                                tint = Color(0xFF0D47A1)
                                            )
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (selected) Color(0xFF0D47A1) else Color(0xFFE2E8F0),
                                            onClick = { if (!selected) { stopPreview(); onSelectVoice(item.id) } }
                                        ) {
                                            Text(
                                                if (selected) "مختار" else "اختيار",
                                                fontSize = 12.sp,
                                                color = if (selected) Color.White else Color(0xFF0F172A),
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val footer: @Composable () -> Unit = {
                        Text(
                            "كل التسجيلات مرخّصة (CC0 / CC BY / CC BY-SA / Public Domain). " +
                                "الأسماء والروابط الكاملة في كتالوج المكتبة، وممكن تفتح الرخصة من مصدرها.",
                            fontSize = 11.sp,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.padding(vertical = 14.dp)
                        )
                    }
                    if (embedded) {
                        // LazyColumn جوه Column(Modifier.verticalScroll) بيتقاس بارتفاع
                        // لانهائي ويرمي IllegalStateException — ده كان كراش فتح شاشة
                        // الأذان في نسخة 960. جوه الشاشة الأم بنعرض عمود عادي
                        // (١٣ صوت، مفيش داعي لقائمة lazy).
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items.forEach { voiceRow(it) }
                            footer()
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(items, key = { it.id }) { voiceRow(it) }
                            item { footer() }
                        }
                    }

                    creditItem?.let { it ->
                        AlertDialog(
                            onDismissRequest = { creditItem = null },
                            confirmButton = {
                                TextButton(onClick = { creditItem = null }) { Text("إغلاق") }
                            },
                            title = { Text("الترخيص والمصدر — ${it.title}", fontSize = 15.sp) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("المؤلف: ${it.author}", fontSize = 12.5.sp)
                                    Text("الترخيص: ${it.license}", fontSize = 12.5.sp)
                                    Text(it.licenseUrl, fontSize = 11.sp, color = Color(0xFF1D4ED8))
                                    Text("المصدر: ${it.source}", fontSize = 12.5.sp)
                                    Text(it.sourceUrl, fontSize = 11.sp, color = Color(0xFF1D4ED8))
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
