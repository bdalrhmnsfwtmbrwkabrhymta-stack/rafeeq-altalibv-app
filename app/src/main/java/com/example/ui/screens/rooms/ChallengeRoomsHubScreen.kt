package com.example.ui.screens.rooms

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.launch
import com.hawas.study.dofaati.data.CloudErrorMessages

private val HubPurple = Color(0xFF5E35B1)
private val HubGold = Color(0xFFD9A441)

/**
 * مدخل «قاعة التحديات»: بانر «مذاكرة جماعية» بزرين، كارت القاعة، وقسم «مع صحابك».
 *
 * «ادخل بكود» بيدخل القعدة فعليًا (`POST /rooms/join`) — ولو الكود غلط أو القعدة
 * مقفولة، الرسالة بتظهر جوه نفس الشاشة من غير ما تقفل.
 */
@Composable
fun ChallengeRoomsHubScreen(
    repository: RoomRepository,
    userName: String,
    character: StudyCharacter,
    onBack: () -> Unit,
    onOpenWizard: () -> Unit,
    onRoomJoined: (StudyRoom) -> Unit
) {
    val scope = rememberCoroutineScope()
    var showJoinDialog by remember { mutableStateOf(false) }
    var joinCode by remember { mutableStateOf("") }
    var joining by remember { mutableStateOf(false) }
    var joinError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF7F7FA))
    ) {
        RoomHeader(title = "قاعة التحديات", subtitle = "مذاكرة جماعية على السطوح", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
        // البانر
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(listOf(Color(0xFF2A1B4D), Color(0xFF4A2F86))),
                    RoundedCornerShape(22.dp)
                )
                .padding(18.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(HubGold.copy(alpha = 0.2f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Groups, contentDescription = null, tint = HubGold, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        "قاعة التحديات",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = Color.White
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "مذاكرة جماعية — ذاكر مع صحابك بالصوت على سطوح واحد",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    color = Color(0xFFD9D3EC)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(HubGold, RoundedCornerShape(14.dp))
                            .clickable { onOpenWizard() }
                            .padding(vertical = 12.dp)
                            .testTag("btn_create_room"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "اعمل قعدة",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color(0xFF1B1B1B)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                            .clickable { showJoinDialog = true; joinError = null }
                            .padding(vertical = 12.dp)
                            .testTag("btn_join_room"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "ادخل بكود",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            "مع صحابك",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = Color(0xFF111111)
        )
        Spacer(modifier = Modifier.height(10.dp))

        HubRowCard(
            title = "تحدي أصدقائك",
            subtitle = "اعمل تحدي أو ادخل بكود",
            icon = Icons.Default.Lightbulb,
            onClick = { showJoinDialog = true; joinError = null }
        )
        Spacer(modifier = Modifier.height(10.dp))
            HubRowCard(
                title = "اعمل تحدي",
                subtitle = "قعدة جديدة على السطوح",
                icon = Icons.Default.Groups,
                onClick = { onOpenWizard() }
            )
        }
    }

    if (showJoinDialog) {
        AlertDialog(
            onDismissRequest = { if (!joining) showJoinDialog = false },
            title = { Text("ادخل بكود", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = joinCode,
                        onValueChange = { if (it.length <= 6) { joinCode = it.filter { c -> c.isDigit() }; joinError = null } },
                        label = { Text("كود القعدة", fontFamily = ReadexProFontFamily) },
                        placeholder = { Text("٦ أرقام", fontFamily = ReadexProFontFamily, fontSize = 13.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().testTag("input_join_code")
                    )
                    joinError?.let {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(it, fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = Color(0xFFB71C1C))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !joining && joinCode.length >= 4,
                    onClick = {
                        scope.launch {
                            joining = true
                            joinError = null
                            try {
                                repository.joinRoom(joinCode, userName, character.toJson())
                                    .onSuccess { room ->
                                        joining = false
                                        showJoinDialog = false
                                        onRoomJoined(room)
                                    }
                                    .onFailure { err ->
                                        joining = false
                                        joinError = CloudErrorMessages.forThrowableOr(err, "مش قادر أدخل القعدة.")
                                    }
                            } catch (t: Throwable) {
                                joining = false
                                joinError = CloudErrorMessages.forThrowableOr(t, "مش قادر أدخل القعدة.")
                            }
                        }
                    },
                    modifier = Modifier.testTag("btn_join_confirm")
                ) {
                    Text(if (joining) "بندخل..." else "دخول", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showJoinDialog = false }, enabled = !joining) {
                    Text("إلغاء", fontFamily = ReadexProFontFamily)
                }
            }
        )
    }
}

@Composable
private fun HubRowCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(HubPurple.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = HubPurple, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF111111))
            Text(subtitle, fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = Color(0xFF6B6B6B))
        }
        Icon(Icons.Default.Keyboard, contentDescription = null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(18.dp))
    }
}
