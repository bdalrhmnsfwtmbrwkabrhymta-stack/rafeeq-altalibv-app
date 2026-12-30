package com.example.ui.screens.rooms

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.prayer.arabicDigits
import com.example.ui.theme.ReadexProFontFamily

/**
 * «كروم» قاعة التحديات — كل عناصر الواجهة اللي فوق الشاشة (اسم اللي في القعدة،
 * كبسولة الكود، شرايح الحالة، المؤقت) في ملف واحد، عشان أي تعديل تصميم يبقى في
 * مكان واحد ومش متفرّق في شاشة القعدة.
 *
 * المرجع البصري: صور المستخدم (٢٤ ديسمبر) — القعدة والمايك و«ابدأ تركيز» و«١ من ٥».
 */
object RoomChrome {
    val Gold = Color(0xFFD9A441)
    val GoldText = Color(0xFFF3B94A)
    val PanelBg = Color(0xCC0B1020)
    val Border = Color(0xFF2A3450)
    val Text = Color(0xFFEDEFF7)
    val Muted = Color(0xFF9EB0D6)
    val Red = Color(0xFFE53935)
    val OnGold = Color(0xFF1B1B1B)
}

/** الاسم الافتراضي لو مفيش اسم حساب (وضع الزائر). */
const val ROOM_GUEST_NAME = "ضيف"

/**
 * اسم اللي في القعدة: من الحساب المسجّل، مقصوص بـ«…» لو طويل، و«ضيف» لو فاضي.
 *
 * ممنوع نص ثابت زي «لي» اللي كان مكتوب في الشاشة قبل كده.
 */
fun roomDisplayName(raw: String?, maxChars: Int = 14): String {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return ROOM_GUEST_NAME
    if (clean.length <= maxChars) return clean
    return clean.take(maxChars).trimEnd() + "…"
}

/**
 * شريحة عدد الصفحات: «١ من ٥» = الصفحة الحالية من إجمالي صفحات المذاكرة.
 * لو مفيش صفحات مضافة بترجّع null (الشريحة تختفي) — ممنوع رقم مخترع.
 */
fun roomPagesLabel(currentIndex: Int, total: Int): String? {
    if (total <= 0) return null
    val shown = currentIndex.coerceIn(0, total - 1) + 1
    return "${arabicDigits(shown)} من ${arabicDigits(total)}"
}

/**
 * كود القعدة التشخيصية: بيفتح شاشة القعدة بحالة محلية كاملة من غير سيرفر،
 * عشان نقدر نشوفها ونصوّرها. **نسخة الـdebug بس** — في نسخة المتجر
 * `BuildConfig.DEBUG = false` فالفرع ده مستحيل يشتغل.
 */
const val DEBUG_LOCAL_ROOM_CODE = "DEBUGLOCAL"

/**
 * قعدة محلية للتشخيص: العضو الوحيد هو المستخدم نفسه (مفيش طلاب وهميين)،
 * صفحة واحدة عشان شريحة الصفحات تترسم من بيانات حقيقية الشكل، ومؤقت ٢٥ دقيقة.
 */
fun debugLocalRoom(
    uid: String,
    name: String,
    character: StudyCharacter
): StudyRoom = StudyRoom(
    code = "123456",
    status = "OPEN",
    title = "قعدة تشخيص",
    subject = "",
    seats = 1,
    ownerUid = uid,
    isOwner = true,
    focusMinutes = 25,
    focusSecondsLeft = 25 * 60,
    micLocked = false,
    members = listOf(
        StudyRoomMember(
            uid = uid,
            name = roomDisplayName(name),
            character = character.toJson(),
            mic = true,
            hand = false
        )
    ),
    pages = listOf(StudyRoomPage(id = 1, uid = uid, imagePath = "", imageUrl = "")),
    events = emptyList()
)

/** مؤقت التركيز بصيغة mm:ss بأرقام عربية. */
fun roomFocusLabel(secondsLeft: Int): String {
    val safe = secondsLeft.coerceAtLeast(0)
    val m = safe / 60
    val s = safe % 60
    return arabicDigits("%02d:%02d".format(m, s))
}

/**
 * الشريط العلوي: زر خروج + اسم اللي في القعدة + كبسولة «ادعي صاحبك · الكود».
 *
 * `code` بيتعرض زي ما هو (أرقام لاتينية) لأنه كود بيكتبه صاحبه، مش عدّاد.
 */
@Composable
fun RoomTopBar(
    displayName: String,
    code: String,
    onExit: () -> Unit,
    /** أنا صاحب القعدة؟ بيظهر بادج جنب الاسم. */
    isOwner: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(RoomChrome.PanelBg, CircleShape)
                .border(1.dp, RoomChrome.Border, CircleShape)
                .clickable { onExit() }
                .testTag("btn_room_exit"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.CallEnd,
                contentDescription = "خروج",
                tint = RoomChrome.Red,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = displayName,
            fontFamily = ReadexProFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = RoomChrome.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .testTag("txt_room_name")
        )

        if (isOwner) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .background(RoomChrome.Gold.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                    .border(1.dp, RoomChrome.Gold.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .testTag("badge_room_owner")
            ) {
                Text(
                    "صاحب القعدة",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = RoomChrome.GoldText
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            modifier = Modifier
                .background(RoomChrome.PanelBg, RoundedCornerShape(20.dp))
                .border(1.dp, RoomChrome.Border, RoundedCornerShape(20.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("capsule_invite"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.Face,
                contentDescription = null,
                tint = RoomChrome.Gold,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                "ادعي صحابك · $code",
                fontFamily = ReadexProFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = RoomChrome.Text
            )
        }
    }
}

/**
 * شرايح الحالة تحت الشريط: مؤقت التركيز (أو «ابدأ تركيز») وشريحة الصفحات.
 *
 * شريحة الصفحات مش بتترسم لو `pagesLabel` فاضي (مفيش صفحات مضافة).
 */
@Composable
fun RoomStatusChips(
    focusSecondsLeft: Int,
    pagesLabel: String?,
    onStartFocus: () -> Unit,
    /** صاحب القعدة بس اللي يشغّل المؤقت — السيرفر بيرفض غيره بـ٤٠٣. */
    canStartFocus: Boolean = true,
    /** اسم صاحب القعدة، عشان يبان مين المسؤول عن القاعة. */
    ownerLabel: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // المؤقت شغّال = عرض للكل. مش شغّال = الشريحة بتظهر لصاحب القعدة بس؛
        // لغيره بتختفي خالص بدل ما يدوس وياخد ٤٠٣ من السيرفر.
        val focusClickable = canStartFocus && focusSecondsLeft <= 0
        if (focusSecondsLeft > 0 || canStartFocus) {
        Box(
            modifier = Modifier
                .background(RoomChrome.PanelBg, RoundedCornerShape(14.dp))
                .border(1.dp, RoomChrome.Border, RoundedCornerShape(14.dp))
                .clickable(enabled = focusClickable) { onStartFocus() }
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("btn_start_focus")
        ) {
            Text(
                when {
                    focusSecondsLeft > 0 -> roomFocusLabel(focusSecondsLeft)
                    canStartFocus -> "ابدأ تركيز"
                    else -> "صاحب القعدة بس"
                },
                fontFamily = ReadexProFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = when {
                    focusSecondsLeft > 0 -> RoomChrome.GoldText
                    canStartFocus -> RoomChrome.Text
                    else -> RoomChrome.Muted
                }
            )
        }
        }

        if (ownerLabel != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .background(RoomChrome.PanelBg, RoundedCornerShape(14.dp))
                    .border(1.dp, RoomChrome.Border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("chip_room_owner")
            ) {
                Text(
                    ownerLabel,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = RoomChrome.GoldText
                )
            }
        }

        if (pagesLabel != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .background(RoomChrome.PanelBg, RoundedCornerShape(14.dp))
                    .border(1.dp, RoomChrome.Border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("chip_pages")
            ) {
                Text(
                    pagesLabel,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = RoomChrome.Text
                )
            }
        }
    }
}
