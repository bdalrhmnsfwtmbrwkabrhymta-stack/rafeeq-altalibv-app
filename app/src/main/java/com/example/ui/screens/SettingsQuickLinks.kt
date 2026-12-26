package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * مدخل الشاشات التلاتة اللي في المرجع: الشكل والخط، الصوت، ويدجتس الشاشة الرئيسية.
 */
@Composable
fun LookSoundWidgetsCard(
    isEnglish: Boolean,
    onOpenLook: () -> Unit,
    onOpenSound: () -> Unit,
    onOpenWidgets: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column {
            SettingsQuickRow(
                icon = Icons.Default.Palette,
                title = if (isEnglish) "Look & font" else "الشكل والخط",
                subtitle = if (isEnglish) {
                    "Theme, app font, font size and less motion"
                } else {
                    "المظهر، خط التطبيق، حجم الخط وحركة أقل"
                },
                onClick = onOpenLook
            )
            SettingsQuickRow(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                title = if (isEnglish) "Sound" else "الصوت",
                subtitle = if (isEnglish) {
                    "Explanation voice, reading speed, tone and encouragement"
                } else {
                    "صوت الشرح، سرعة القراءة، النغمة والتشجيع"
                },
                onClick = onOpenSound
            )
            SettingsQuickRow(
                icon = Icons.Default.Widgets,
                title = if (isEnglish) "Home screen widgets" else "ويدجتس الشاشة الرئيسية",
                subtitle = if (isEnglish) {
                    "Daily tools, quick view and today's tasks on the home screen"
                } else {
                    "أدواتك اليومية، عرض سريع ومهام النهارده على الهوم سكرين"
                },
                onClick = onOpenWidgets
            )
        }
    }
}

@Composable
private fun SettingsQuickRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
