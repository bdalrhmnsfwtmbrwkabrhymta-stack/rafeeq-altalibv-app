package com.example.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ReadexProFontFamily

/**
 * The four places the home screen can take you. The strip links these destinations,
 * so every tab has to land somewhere real: [route] is the existing route the app already knows.
 */
enum class HomeTab(val label: String, val route: String, val testTag: String) {
    MOST_IMPORTANT("الأهم", "home", "home_tab_most_important"),
    TOOLS("الأدوات", "tools", "home_tab_tools"),
    PLANS("خططي", "plans", "home_tab_plans"),
    CHALLENGES("تحدياتي", "home_challenges", "home_tab_challenges");

    val icon: ImageVector
        get() = when (this) {
            MOST_IMPORTANT -> Icons.Outlined.Home
            TOOLS -> Icons.Outlined.Handyman
            PLANS -> Icons.Outlined.CalendarMonth
            CHALLENGES -> Icons.Outlined.EmojiEvents
        }
}

private val StripTrackLight = Color(0xFFEDF0F8)
private val StripTrackDark = Color(0xFF1B2436)
private val StripIdleTextLight = Color(0xFF7A8296)
private val StripIdleTextDark = Color(0xFF9AA6BC)
private val StripBlueStart = Color(0xFF3C6FF6)
private val StripBlueEnd = Color(0xFF1F51DC)

/**
 * The segmented strip that sits under the welcome card. Selecting a tab either scrolls the home
 * back to the top (الأهم) or hands the route to the app's navigator.
 */
@Composable
fun HomeTabStrip(
    activeTab: HomeTab,
    onSelect: (HomeTab) -> Unit,
    isDarkTheme: Boolean = false,
    modifier: Modifier = Modifier
) {
    val trackColor = if (isDarkTheme) StripTrackDark else StripTrackLight
    val idleColor = if (isDarkTheme) StripIdleTextDark else StripIdleTextLight

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = trackColor,
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_tab_strip")
    ) {
        Row(
            modifier = Modifier.selectableGroup().padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HomeTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(21.dp))
                        .background(
                            if (selected) {
                                Brush.linearGradient(listOf(StripBlueStart, StripBlueEnd))
                            } else {
                                Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                            }
                        )
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(tab) })
                        .padding(vertical = 11.dp, horizontal = 2.dp)
                        .testTag(tab.testTag),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = if (selected) Color.White else idleColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = tab.label,
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) Color.White else idleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 3.dp)
                    )
                }
            }
        }
    }
}

/** Keeps the strip available when switching among the three inner destinations. */
@Composable
fun HomeTabDestination(activeTab: HomeTab, dark: Boolean, navigate: (String) -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        HomeTabStrip(activeTab, { if (it != activeTab) navigate(it.route) }, dark,
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}
