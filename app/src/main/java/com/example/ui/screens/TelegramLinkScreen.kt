package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.domain.server.ServerStorageClient
import com.example.domain.server.TelegramLinkCodeResponse
import com.example.domain.server.TelegramLinkStatus
import com.example.ui.MainViewModel
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.EmeraldPrimary
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import com.hawas.study.dofaati.data.CloudErrorMessages

private val TelegramBlue = Color(0xFF0088CC)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramLinkScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val userSettings by viewModel.userSettings.collectAsState()
    val firebaseUser by viewModel.firebaseUser.collectAsState()

    var isLoading by remember { mutableStateOf(false) }
    var linkResult by remember { mutableStateOf<TelegramLinkCodeResponse?>(null) }
    var codeRequestedAtMs by remember { mutableStateOf<Long?>(null) }
    var linkStatus by remember { mutableStateOf<TelegramLinkStatus?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun buildClient(): ServerStorageClient {
        val baseUrl = userSettings.serverBaseUrl.ifBlank { BuildConfig.SERVER_BASE_URL }
        return ServerStorageClient(
            baseUrl = baseUrl,
            token = userSettings.serverToken,
            firebaseIdTokenProvider = {
                runCatching {
                    FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                }.getOrNull()
            }
        )
    }

    // فحص مبدئي عند فتح الشاشة: لو 404 أو خطأ شبكة نتجاهله ومش بنعرض «متصل».
    LaunchedEffect(firebaseUser?.uid, userSettings.serverBaseUrl) {
        val uid = firebaseUser?.uid?.takeIf { it.isNotBlank() }
            ?: runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: return@LaunchedEffect
        if (uid.isBlank()) return@LaunchedEffect
        buildClient().fetchLinkStatus().onSuccess { status ->
            if (status.linked) {
                linkStatus = status
            }
        }
    }

    // Polling كل ٤ ثواني أثناء وجود المستخدم على الشاشة فقط، ويتوقف عند linked=true أو انتهاء صلاحية الكود.
    LaunchedEffect(linkResult?.code, codeRequestedAtMs, linkStatus?.linked) {
        val activeCode = linkResult ?: return@LaunchedEffect
        if (linkStatus?.linked == true) return@LaunchedEffect
        val issuedAt = codeRequestedAtMs ?: System.currentTimeMillis()
        val deadlineMs = issuedAt + (activeCode.expiresInSec.toLong() * 1000L)
        while (System.currentTimeMillis() < deadlineMs) {
            delay(4_000L)
            if (System.currentTimeMillis() >= deadlineMs) break
            val res = buildClient().fetchLinkStatus()
            val status = res.getOrNull()
            if (status != null && status.linked) {
                linkStatus = status
                break
            }
        }
    }

    fun requestCode() {
        if (isLoading) return
        val uid = firebaseUser?.uid?.takeIf { it.isNotBlank() }
            ?: runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()?.takeIf { it.isNotBlank() }
        if (uid.isNullOrBlank()) {
            errorMessage = "سجّل الدخول بحسابك أولًا عشان تقدر تربط تليجرام."
            return
        }
        isLoading = true
        errorMessage = null
        scope.launch {
            val result = buildClient().requestLinkCode(uid)
            isLoading = false
            result.onSuccess { response ->
                linkStatus = null
                linkResult = response
                codeRequestedAtMs = System.currentTimeMillis()
                errorMessage = null
            }.onFailure { err ->
                errorMessage = CloudErrorMessages.forThrowableOr(err, "تعذّر توليد كود الربط. جرّب تاني.")
            }
        }
    }

    Scaffold(
        containerColor = BackgroundLight,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "ربط تليجرام",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("btn_telegram_link_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = Color(0xFF0F172A),
                    navigationIconContentColor = Color(0xFF0F172A)
                )
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .testTag("telegram_link_screen"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            val isLinked = linkStatus?.linked == true

            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background((if (isLinked) EmeraldPrimary else TelegramBlue).copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isLinked) Icons.Default.CheckCircle else Icons.Default.Send,
                    contentDescription = null,
                    tint = if (isLinked) EmeraldPrimary else TelegramBlue,
                    modifier = Modifier.size(34.dp)
                )
            }

            if (isLinked) {
                val status = linkStatus!!
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.35f)),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("telegram_linked_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "متصل بتليجرام",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = EmeraldPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("telegram_linked_badge")
                        )
                        Text(
                            text = "حسابك مربوط ببوت مُتعلِّم، وستصلك التذكيرات والواجبات على تليجرام.",
                            fontSize = 13.5.sp,
                            color = Color(0xFF475569),
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                        if (status.phone.isNotBlank()) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = status.phone,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF0F172A)
                                )
                            }
                        } else if (status.chatId.isNotBlank()) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = "ID: ${status.chatId}",
                                    fontSize = 13.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                        }
                        TextButton(
                            onClick = { requestCode() },
                            enabled = !isLoading,
                            modifier = Modifier.testTag("btn_relink_telegram")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isLoading) "جاري التوليد..." else "إعادة الربط بكود جديد",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "اربط حسابك ببوت مُتعلِّم على تليجرام",
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = Color(0xFF0F172A),
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "اضغط «ربط تليجرام» لتوليد كود ربط مكوّن من ٨ حروف صالح لمدة ١٠ دقائق ولاستخدام واحد فقط، ثم افتح البوت أو انسخ الكود وأرسله له.",
                    fontSize = 13.5.sp,
                    color = Color(0xFF475569),
                    textAlign = TextAlign.Center,
                    lineHeight = 21.sp
                )

                if (linkResult == null) {
                    Button(
                        onClick = { requestCode() },
                        enabled = !isLoading,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("btn_request_telegram_link")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("جاري توليد الكود...", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        } else {
                            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("ربط تليجرام", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                } else {
                    val res = linkResult!!
                    val openUrl = res.deepLink.ifBlank {
                        if (res.botUsername.isNotBlank()) "https://t.me/${res.botUsername}?start=${res.code}" else ""
                    }
                    val expiryMinutes = (res.expiresInSec / 60).coerceAtLeast(1)

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, TelegramBlue.copy(alpha = 0.25f)),
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "كود الربط الخاص بك",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF64748B)
                            )

                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = res.code,
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 4.sp,
                                    color = TelegramBlue,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.testTag("telegram_link_code")
                                )
                            }

                            Text(
                                text = "صالح لمدة $expiryMinutes دقائق • استخدام واحد فقط",
                                fontSize = 12.sp,
                                color = EmeraldPrimary,
                                fontWeight = FontWeight.Medium
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("telegram_link_code", res.code))
                                        Toast.makeText(context, "تم نسخ الكود ${res.code}", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, TelegramBlue.copy(alpha = 0.5f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TelegramBlue),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("btn_copy_telegram_code")
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("نسخ", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }

                                Button(
                                    onClick = {
                                        if (openUrl.isBlank()) {
                                            Toast.makeText(context, "انسخ الكود وأرسله لبوت تليجرام", Toast.LENGTH_SHORT).show()
                                        } else {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(openUrl)))
                                            }.onFailure {
                                                Toast.makeText(context, "تعذّر فتح تليجرام — انسخ الكود وأرسله للبوت", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("btn_open_telegram_bot")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("فتح تليجرام", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                            }

                            TextButton(
                                onClick = { requestCode() },
                                enabled = !isLoading,
                                modifier = Modifier.testTag("btn_refresh_telegram_code")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isLoading) "جاري التحديث..." else "توليد كود جديد",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFFEE2E2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("telegram_link_error")
                ) {
                    Text(
                        text = errorMessage.orEmpty(),
                        color = Color(0xFFB91C1C),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
            }
        }
    }
}
