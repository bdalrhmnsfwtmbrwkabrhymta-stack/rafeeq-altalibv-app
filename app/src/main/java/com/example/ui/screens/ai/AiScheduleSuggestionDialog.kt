package com.example.ui.screens.ai

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.ui.theme.AlexandriaFontFamily

private val DialogCardSurface = Color(0xFFFFFFFF)
private val DialogSecondarySurface = Color(0xFFF0F1F6)
private val DialogPrimaryBlue = Color(0xFF0C64EA)
private val DialogTextPrimary = Color(0xFF101828)
private val DialogTextSecondary = Color(0xFF667085)

@Composable
fun AiScheduleSuggestionDialog(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val userSettings by viewModel.userSettings.collectAsState()
    val isEnglish = userSettings.appLanguage == "en"

    var studyGoalInput by remember { mutableStateOf("") }
    var availableHours by remember { mutableIntStateOf(4) }
    var isGenerating by remember { mutableStateOf(false) }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (isEnglish) LayoutDirection.Ltr else LayoutDirection.Rtl
    ) {
        AlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(18.dp),
            containerColor = DialogCardSurface,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(DialogSecondarySurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = DialogPrimaryBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = if (isEnglish) "AI Schedule Optimizer" else "المقترح الذكي لجدول المذاكرة",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = DialogTextPrimary
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (isEnglish)
                            "Enter your target exam or study goals to get an optimized daily schedule from Gemini:"
                        else
                            "أدخل أهدافك الدراسية أو مواد الاختبارات ليقوم الذكاء الاصطناعي بتنظيم وتوزيع جلسات المذاكرة والراحة:",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = DialogTextSecondary
                    )

                    OutlinedTextField(
                        value = studyGoalInput,
                        onValueChange = { studyGoalInput = it },
                        textStyle = TextStyle(
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 14.sp,
                            color = DialogTextPrimary
                        ),
                        label = {
                            Text(
                                text = if (isEnglish) "Target Goal / Exam Focus" else "الهدف أو المواد المراد مراجعتها",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp
                            )
                        },
                        placeholder = {
                            Text(
                                text = if (isEnglish) "Enter your study goal or subjects to review" else "اكتب هدفك الدراسي أو المواد المطلوب مراجعتها",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp,
                                color = DialogTextSecondary
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = DialogPrimaryBlue,
                            unfocusedBorderColor = DialogSecondarySurface,
                            focusedLabelColor = DialogPrimaryBlue,
                            unfocusedLabelColor = DialogTextSecondary,
                            cursorColor = DialogPrimaryBlue,
                            focusedContainerColor = DialogCardSurface,
                            unfocusedContainerColor = DialogCardSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_schedule_input"),
                        shape = RoundedCornerShape(14.dp),
                        minLines = 2
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = DialogSecondarySurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isEnglish) "Available hours today: $availableHours h" else "الساعات المتاحة اليوم: $availableHours ساعات",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = DialogTextPrimary
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = { if (availableHours > 1) availableHours-- },
                                    shape = CircleShape,
                                    color = DialogCardSurface,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "-",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = DialogTextPrimary
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { if (availableHours < 16) availableHours++ },
                                    shape = CircleShape,
                                    color = DialogCardSurface,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "+",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = DialogPrimaryBlue
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (studyGoalInput.isNotBlank()) {
                            isGenerating = true
                            val prompt = if (isEnglish) {
                                "Create an optimized study schedule for $availableHours hours focusing on: $studyGoalInput. Include pomodoro intervals and prayer breaks."
                            } else {
                                "اقترح لي جدول مذاكرة مخصص لمدة $availableHours ساعات مع أوقات راحة بومودورو وأوقات الصلوات، مع التركيز على: $studyGoalInput"
                            }
                            viewModel.sendMessageToAi(prompt)
                            Toast.makeText(
                                context,
                                if (isEnglish) "Generating study schedule..." else "جارٍ إعداد الجدول الدراسي بالذكاء الاصطناعي...",
                                Toast.LENGTH_SHORT
                            ).show()
                            onDismiss()
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DialogPrimaryBlue,
                        contentColor = Color.White,
                        disabledContainerColor = DialogSecondarySurface,
                        disabledContentColor = DialogTextSecondary
                    ),
                    modifier = Modifier.testTag("confirm_ai_schedule_button"),
                    enabled = studyGoalInput.isNotBlank() && !isGenerating
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isEnglish) "Generate Schedule" else "توليد الجدول",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DialogSecondarySurface),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = DialogSecondarySurface,
                        contentColor = DialogTextSecondary
                    )
                ) {
                    Text(
                        text = if (isEnglish) "Cancel" else "إلغاء",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }
        )
    }
}
