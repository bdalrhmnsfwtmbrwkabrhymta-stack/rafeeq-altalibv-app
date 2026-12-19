package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.UserSettings
import com.example.ui.navigation.AppRouteRegistry
import com.example.ui.theme.*

private data class DrawerRowSpec(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val iconTint: Color,
    val tileColor: Color
)

private val DRAWER_PRIMARY_ROWS = listOf(
    DrawerRowSpec("tools", "الأدوات", Icons.Default.GridView, ToolsOrangePrimary, ToolsOrangeContainer),
    DrawerRowSpec("library", "مكتبتي", Icons.Default.MenuBook, LibraryBluePrimary, LibraryBlueContainer),
    DrawerRowSpec("account", "حسابي", Icons.Default.Person, EmeraldPrimary, EmeraldContainer)
)

private val DRAWER_SECONDARY_ROWS = listOf(
    DrawerRowSpec("idea_vault", "مخزن الأفكار", Icons.Default.Lightbulb, ToolsOrangePrimary, PastelYellow),
    DrawerRowSpec("god_names", "أسماء الله الحسنى", Icons.Default.Favorite, EmeraldPrimary, EmeraldContainer),
    DrawerRowSpec("zakat", "الدفعات والزكاة", Icons.Default.AccountBalanceWallet, LibraryBluePrimary, LibraryBlueContainer),
    DrawerRowSpec("settings", "الإعدادات", Icons.Default.Tune, EmeraldPrimary, EmeraldContainer),
    DrawerRowSpec("feedback", "مشكلة أو اقتراح", Icons.Default.ChatBubbleOutline, VibrantPurple, PastelPurple),
    DrawerRowSpec("subscription", "الباقات والاشتراك", Icons.Default.WorkspacePremium, ToolsOrangePrimary, PastelYellow),
    DrawerRowSpec("privacy", "سياسة الخصوصية", Icons.Default.Shield, LibraryBluePrimary, PastelBlue)
)

/**
 * AppDrawer:
 * Profile block on top, then two grouped row lists where every row carries a rounded-square icon
 * tile, and a red sign-out row at the bottom. Presentation only: every row maps to an existing route.
 */
@Composable
fun AppDrawerContent(
    userSettings: UserSettings,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    onCloseDrawer: () -> Unit,
    onSignOut: () -> Unit = {}
) {
    ModalDrawerSheet(
        modifier = Modifier.width(316.dp),
        drawerContainerColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 18.dp)
        ) {
            DrawerProfileBlock(userSettings = userSettings)

            Spacer(modifier = Modifier.height(18.dp))

            Column(modifier = Modifier.padding(horizontal = 10.dp)) {
                DRAWER_PRIMARY_ROWS.forEach { row ->
                    DrawerRowItem(
                        spec = row,
                        isSelected = AppRouteRegistry.isDrawerItemSelected(row.id, currentRoute),
                        onClick = {
                            onNavigate(row.id)
                            onCloseDrawer()
                        }
                    )
                }

                HorizontalDivider(
                    color = SurfaceBorder,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp)
                )

                DRAWER_SECONDARY_ROWS.forEach { row ->
                    DrawerRowItem(
                        spec = row,
                        isSelected = AppRouteRegistry.isDrawerItemSelected(row.id, currentRoute),
                        onClick = {
                            onNavigate(row.id)
                            onCloseDrawer()
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Column(modifier = Modifier.padding(horizontal = 10.dp)) {
                DrawerRowItem(
                    spec = DrawerRowSpec(
                        id = "logout",
                        title = "تسجيل الخروج",
                        icon = Icons.Default.Logout,
                        iconTint = GamesCrimsonPrimary,
                        tileColor = PastelPink
                    ),
                    isSelected = false,
                    labelColor = GamesCrimsonPrimary,
                    onClick = {
                        onCloseDrawer()
                        onSignOut()
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "</>",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = VibrantEmerald
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "تم التطوير بواسطة عبد الرحمن صفوت",
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
private fun DrawerProfileBlock(userSettings: UserSettings) {
    val displayName = userSettings.userName.ifBlank { "طالب متعلم" }
    val email = userSettings.userGmail.ifBlank { userSettings.phoneNumber.ifBlank { "" } }
    val initial = displayName.trim().firstOrNull()?.toString() ?: "م"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(EmeraldPrimary),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (email.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = email,
                    fontSize = 12.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DrawerRowItem(
    spec: DrawerRowSpec,
    isSelected: Boolean,
    labelColor: Color? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) EmeraldContainer.copy(alpha = 0.55f) else Color.Transparent)
            .testTag("drawer_item_${spec.id}")
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = spec.title,
                fontSize = 15.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = labelColor ?: if (isSelected) EmeraldPrimary else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(spec.tileColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = spec.icon,
                    contentDescription = spec.title,
                    tint = spec.iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
