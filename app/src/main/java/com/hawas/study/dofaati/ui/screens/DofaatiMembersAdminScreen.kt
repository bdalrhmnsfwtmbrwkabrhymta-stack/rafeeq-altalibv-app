package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hawas.study.dofaati.ui.theme.DofaatiColors

/** صف واحد في قايمة أعضاء الدفعة. */
data class DofaatiMemberRow(
    val uid: String,
    val name: String,
    val gradeYear: String = "",
    val isAdmin: Boolean = false,
    val isBanned: Boolean = false
)

/**
 * إدارة أعضاء الدفعة للمشرف: قايمة الأعضاء + حظر/رفع حظر + إزالة + صلاحية الإرسال.
 * الشاشة دي عرض بس — كل إجراء بيطلع للـViewModel عن طريق الـcallbacks.
 */
@Composable
fun DofaatiMembersAdminScreen(
    batchTitle: String,
    members: List<DofaatiMemberRow>,
    uploadAdminOnly: Boolean,
    onBack: () -> Unit,
    onBan: (DofaatiMemberRow) -> Unit,
    onUnban: (DofaatiMemberRow) -> Unit,
    onRemove: (DofaatiMemberRow) -> Unit,
    onUploadAdminOnlyChange: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "أعضاء «$batchTitle»",
                color = DofaatiColors.NavyInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "رجوع",
                color = DofaatiColors.RoyalBlue,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onBack() }
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "الإرسال للمشرف فقط",
                    color = DofaatiColors.NavyInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (uploadAdminOnly) "الطلبة مش هيقدروا يرفعوا ملفات أو تسجيلات — الرسائل النصية متاحة" else "كل الأعضاء يقدروا يرفعوا ويبعتوا",
                    color = DofaatiColors.SlateMuted,
                    fontSize = 11.sp
                )
            }
            Switch(checked = uploadAdminOnly, onCheckedChange = onUploadAdminOnlyChange)
        }
        // نفس الطالب ممكن يظهر مرتين لو عنده أكتر من وثيقة عضوية، فبنعرضه مرة واحدة
        val uniqueMembers = members.distinctBy { "${it.name.trim()}|${it.gradeYear}".lowercase() }
        if (uniqueMembers.isEmpty()) {
            Text(
                text = "مفيش أعضاء لسه",
                color = DofaatiColors.SlateMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 24.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                items(uniqueMembers, key = { it.uid }) { member ->
                    MemberCard(
                        member = member,
                        onBan = { onBan(member) },
                        onUnban = { onUnban(member) },
                        onRemove = { onRemove(member) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberCard(
    member: DofaatiMemberRow,
    onBan: () -> Unit,
    onUnban: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFF8FAFC),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = member.name.ifBlank { "طالب" },
                    color = DofaatiColors.NavyInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                val subtitle = buildString {
                    if (member.isAdmin) append("مشرف الدفعة")
                    if (member.gradeYear.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(member.gradeYear)
                    }
                    if (member.isBanned) {
                        if (isNotEmpty()) append(" · ")
                        append("محظور")
                    }
                }
                if (subtitle.isNotBlank()) {
                    Text(text = subtitle, color = DofaatiColors.SlateMuted, fontSize = 11.sp)
                }
            }
            if (!member.isAdmin) {
                if (member.isBanned) {
                    SmallAction("رفع الحظر", Color(0xFF10B981), onUnban)
                } else {
                    SmallAction("حظر", Color(0xFFDC2626), onBan)
                }
                Box(Modifier.padding(start = 6.dp)) {
                    SmallAction("إزالة", DofaatiColors.SlateMuted, onRemove)
                }
            }
        }
    }
}

@Composable
private fun SmallAction(label: String, color: Color, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(9.dp), color = color.copy(alpha = 0.16f)) {
        Text(
            text = label,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable { onClick() }.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
