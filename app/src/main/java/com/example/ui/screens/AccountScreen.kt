package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.MainViewModel
import com.example.ui.components.CurvedHeader
import com.example.ui.components.Premium3DIcon
import com.example.ui.theme.*

@Composable
fun AccountScreen(
    viewModel: MainViewModel,
    onNavigate: (String) -> Unit,
    onOpenDrawer: () -> Unit
) {
    val userSettings by viewModel.userSettings.collectAsState()
    val firebaseUser by viewModel.firebaseUser.collectAsState()
    val displayPhotoUrl = userSettings.photoUrl.ifBlank { firebaseUser?.photoUrl?.toString().orEmpty() }
    val displayPhone = userSettings.phoneNumber.ifBlank { userSettings.whatsappNumber }
    val displayEmail = userSettings.userGmail.ifBlank { firebaseUser?.email.orEmpty() }
    var nameDraft by remember(userSettings.userName) { mutableStateOf(userSettings.userName) }

    Scaffold(
        containerColor = BackgroundLight
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            item {
                CurvedHeader(
                    title = "حسابي وإعداداتي 👤",
                    subtitle = "إدارة البيانات الدراسية، الأمان، والتخصيص",
                    gradientColors = listOf(Color(0xFF3B0764), NavPurple),
                    onMenuClick = onOpenDrawer,
                    extraContent = {
                        // User Profile Summary Card inside header
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_profile_summary_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.White.copy(alpha = 0.25f),
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (displayPhotoUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = displayPhotoUrl,
                                                contentDescription = "صورة الملف الشخصي",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(CircleShape)
                                            )
                                        } else {
                                            Text("🎓", fontSize = 26.sp)
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = userSettings.userName.ifBlank { "مستخدم" },
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    val gradeAndCity = listOf(userSettings.studentGradeYear, userSettings.cityLocation)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • ")
                                    if (gradeAndCity.isNotBlank()) {
                                        Text(
                                            text = gradeAndCity,
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.88f)
                                        )
                                    }
                                    if (displayPhone.isNotBlank()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.testTag("profile_phone_number")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Phone,
                                                contentDescription = "رقم الموبايل",
                                                tint = Color.White.copy(alpha = 0.9f),
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = displayPhone,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = Color.White.copy(alpha = 0.92f)
                                            )
                                        }
                                    }
                                    if (displayEmail.isNotBlank()) {
                                        Text(
                                            text = displayEmail,
                                            fontSize = 11.sp,
                                            color = Color.White.copy(alpha = 0.78f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                )
            }

            // Stats Cards
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AccountStatCard("النقاط", "⭐ ${userSettings.studentPoints}", PastelYellow, ToolsOrangePrimary, Modifier.weight(1f))
                    AccountStatCard("المستوى", "المستوى ${userSettings.playerLevel}", PastelMint, EmeraldPrimary, Modifier.weight(1f))
                    val streakText = if (userSettings.currentGlobalStreak > 0) "🔥 ${userSettings.currentGlobalStreak} يوم" else "0 يوم"
                    AccountStatCard("الاستمرار", streakText, PastelPurple, NavPurple, Modifier.weight(1f))
                }
            }

            item { AccountSectionTitle("الملف الشخصي") }

            item {
                AccountNameEditor(
                    draft = nameDraft,
                    onDraftChange = { nameDraft = it },
                    onSave = { viewModel.setUserName(nameDraft.trim()) }
                )
            }

            item {
                AccountInfoRow(
                    title = "رقم الموبايل",
                    value = displayPhone.ifBlank { "غير مسجل" },
                    icon = Icons.Default.Phone
                )
            }

            item {
                AccountInfoRow(
                    title = "البريد الإلكتروني (Gmail)",
                    value = displayEmail.ifBlank { "غير مسجل" },
                    icon = Icons.Default.Email
                )
            }

            // Settings sections
            item {
                AccountSectionTitle("الإعدادات الشخصية والدراسية")
            }

            item {
                AccountOptionCard(
                    title = "تعديل بيانات الطالب والمرحلة",
                    subtitle = "الاسم، العمر، السنة الدراسية، ورقم التليجرام",
                    icon = Icons.Default.Person,
                    color = EmeraldPrimary,
                    onClick = { onNavigate("onboarding") }
                )
            }

            item {
                AccountOptionCard(
                    title = "مواقيت الصلاة وتحديد الموقع 🧭",
                    subtitle = "المدينة: ${userSettings.cityLocation} - طريقة الحساب",
                    icon = Icons.Default.LocationOn,
                    color = Color(0xFF0284C7),
                    onClick = { onNavigate("prayer") }
                )
            }

            item {
                AccountOptionCard(
                    title = "ربط بوت التليجرام والتقارير 🤖",
                    subtitle = if (userSettings.isTelegramLinked) "تم ربط الحساب بنجاح ✓" else "ربط البوت لتلقي التقارير اليومية",
                    icon = Icons.Default.Send,
                    color = Color(0xFF0088CC),
                    onClick = {
                        val uid = viewModel.firebaseAuthRepo.currentUidOrNull() ?: ""
                        com.example.domain.telegram.DailyTelegramReportHelper.openTelegramBotForAccountLinking(
                            context = viewModel.getApplication(),
                            phone = userSettings.telegramNumber,
                            appUserId = uid
                        )
                    }
                )
            }

            item {
                AccountSectionTitle("المظهر والأمان")
            }

            item {
                AccountSwitchRow(
                    title = "الوضع الداكن",
                    subtitle = if (userSettings.isDarkMode == true) "مفعّل" else "غير مفعّل",
                    checked = userSettings.isDarkMode == true,
                    onCheckedChange = { viewModel.setDarkMode(it) }
                )
            }

            item {
                AccountDisabledRow(
                    title = "لغة التطبيق",
                    value = "العربية"
                )
            }

            item {
                AccountOptionCard(
                    title = "ألوان وثيمات التطبيق 🎨",
                    subtitle = "تخصيص ألوان الواجهة والوضع الداكن / الفاتح",
                    icon = Icons.Default.Palette,
                    color = NavPurple,
                    onClick = { onNavigate("app_theme") }
                )
            }

            item {
                AccountOptionCard(
                    title = "قفل التطبيق برمز PIN أو البصمة 🔒",
                    subtitle = "حماية ملاحظاتك وجداولك ودرجاتك برمز سري",
                    icon = Icons.Default.Lock,
                    color = ToolsOrangePrimary,
                    onClick = { onNavigate("settings") }
                )
            }

            item {
                AccountOptionCard(
                    title = "فحص موثوقية التنبيهات والإشعارات 🔔",
                    subtitle = "التأكد من دقة مواعيد المنبه حتى بعد إغلاق التطبيق",
                    icon = Icons.Default.NotificationsActive,
                    color = EmeraldPrimary,
                    onClick = { onNavigate("notification_reliability_check") }
                )
            }

            item {
                AccountSectionTitle("لغة الصوت والنطق")
            }

            item {
                Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    VoiceLanguageSettingsCard(
                        viewModel = viewModel,
                        userSettings = userSettings
                    )
                }
            }

            item {
                AccountSectionTitle("عن التطبيق")
            }

            item {
                AccountOptionCard(
                    title = "عن مُتعلِّم والمطور ℹ️",
                    subtitle = "تطوير: عبد الرحمن صفوت عطا • الإصدار 3.0",
                    icon = Icons.Default.Info,
                    color = TextSecondary,
                    onClick = { onNavigate("settings") }
                )
            }
        }
    }
}

@Composable
private fun AccountSectionTitle(title: String) {
    Text(
        text = title,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = TextSecondary,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
    )
}

@Composable
private fun AccountOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Premium3DIcon(
                icon = icon,
                primaryColor = color,
                containerSize = 42.dp,
                iconSize = 20.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = subtitle, fontSize = 11.5.sp, color = TextSecondary)
            }
            Icon(Icons.Default.ArrowBack, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun AccountStatCard(
    title: String,
    value: String,
    bgColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = title, fontSize = 11.sp, color = textColor.copy(alpha = 0.8f))
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textColor)
        }
    }
}

@Composable
private fun AccountInfoRow(
    title: String,
    value: String,
    icon: ImageVector
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Premium3DIcon(
                icon = icon,
                primaryColor = TextMuted,
                containerSize = 42.dp,
                iconSize = 20.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = value, fontSize = 12.sp, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun AccountSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Premium3DIcon(
                icon = Icons.Default.DarkMode,
                primaryColor = NavPurple,
                containerSize = 42.dp,
                iconSize = 20.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = subtitle, fontSize = 11.5.sp, color = TextSecondary)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
private fun AccountDisabledRow(
    title: String,
    value: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = BackgroundLight,
        border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Premium3DIcon(
                icon = Icons.Default.Language,
                primaryColor = TextMuted,
                containerSize = 42.dp,
                iconSize = 20.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = value, fontSize = 11.5.sp, color = TextMuted)
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = SurfaceBorder
            ) {
                Text(
                    text = "قريبًا",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun AccountNameEditor(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Premium3DIcon(
                    icon = Icons.Default.Badge,
                    primaryColor = EmeraldPrimary,
                    containerSize = 42.dp,
                    iconSize = 20.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "الاسم الظاهر",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                placeholder = { Text("اكتب اسمك", fontSize = 13.sp, color = TextMuted) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("account_display_name_field")
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onSave,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Text("حفظ الاسم", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}
