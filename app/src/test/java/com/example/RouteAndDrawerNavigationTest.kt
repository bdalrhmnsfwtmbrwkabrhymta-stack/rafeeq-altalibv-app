package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.preferences.UserSettings
import com.example.ui.components.APP_DRAWER_ITEMS
import com.example.ui.components.AppDrawerContent
import com.example.ui.components.RafiqBottomBar
import com.example.ui.components.RafiqNavigationRail
import com.example.ui.components.RafiqTab
import com.example.ui.components.isRafiqTabSelected
import com.example.ui.navigation.AppDestination
import com.example.ui.navigation.AppRouteRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RouteAndDrawerNavigationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun everyRafiqTabMapsToItsOwnDistinctDestinationAndHighlightsOnlyItself() {
        val expectedTabDestinations = mapOf(
            RafiqTab.HOME to AppDestination.HOME,
            RafiqTab.ACCOUNT to AppDestination.ACCOUNT,
            RafiqTab.EXAM to AppDestination.EXAM_SIMULATOR,
            RafiqTab.QURAN to AppDestination.QURAN,
            RafiqTab.PAYMENTS to AppDestination.DOFAAT,
            RafiqTab.AFKAR to AppDestination.AFKAR_MUTALLIM
        )

        assertEquals(
            "Every RafiqTab entry must be explicitly verified",
            RafiqTab.entries.toSet(),
            expectedTabDestinations.keys
        )

        val seenDestinations = mutableSetOf<AppDestination>()

        RafiqTab.entries.forEach { tab ->
            val route = AppRouteRegistry.targetRouteForTab(tab)
            val resolved = AppRouteRegistry.resolveKnownDestinationOrNull(route)
            assertNotNull("Bottom tab ${tab.name} route '$route' must be registered", resolved)
            assertEquals("Bottom tab ${tab.name} mapped to wrong destination", expectedTabDestinations[tab], resolved)
            assertTrue("Bottom tab ${tab.name} collided with another tab destination", seenDestinations.add(resolved!!))
            assertTrue("Bottom tab route '$route' must display main navigation", route in AppRouteRegistry.mainNavRoutes)

            // Regression guard: Exam tab must NEVER map to Home or Quests
            if (tab == RafiqTab.EXAM) {
                assertNotEquals(AppDestination.HOME, resolved)
                assertNotEquals(AppDestination.QUESTS, resolved)
            }

            // Highlight guard: ONLY this tab is highlighted for its own route
            assertEquals(tab, AppRouteRegistry.selectedTabForRoute(route))
            RafiqTab.entries.forEach { candidate ->
                if (candidate == tab) {
                    assertTrue("Tab ${tab.name} should be selected for route '$route'", isRafiqTabSelected(candidate, route))
                } else {
                    assertFalse("Tab ${candidate.name} must NOT be selected for route '$route'", isRafiqTabSelected(candidate, route))
                }
            }
        }
    }

    @Test
    fun tappingEveryRafiqBottomBarTabRendersItsMatchingDestination() {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    var currentRoute by remember { mutableStateOf("home") }
                    val destination = AppRouteRegistry.resolveDestination(currentRoute)
                    val selectedTab = AppRouteRegistry.selectedTabForRoute(currentRoute)

                    Column(modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = "SCREEN:${destination.name}",
                            modifier = Modifier.testTag("active_screen_${destination.name}")
                        )
                        Text(
                            text = "TAB:${selectedTab?.name ?: "NONE"}",
                            modifier = Modifier.testTag("highlighted_tab_${selectedTab?.name ?: "NONE"}")
                        )
                        RafiqBottomBar(
                            currentRoute = currentRoute,
                            onTabSelected = { tab ->
                                currentRoute = AppRouteRegistry.targetRouteForTab(tab)
                            }
                        )
                    }
                }
            }
        }

        val expectedPairs = listOf(
            RafiqTab.ACCOUNT to AppDestination.ACCOUNT,
            RafiqTab.EXAM to AppDestination.EXAM_SIMULATOR,
            RafiqTab.QURAN to AppDestination.QURAN,
            RafiqTab.PAYMENTS to AppDestination.DOFAAT,
            RafiqTab.AFKAR to AppDestination.AFKAR_MUTALLIM,
            RafiqTab.HOME to AppDestination.HOME
        )

        expectedPairs.forEach { (tab, expectedDestination) ->
            composeTestRule.onNodeWithTag("bottom_tab_${tab.route}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("active_screen_${expectedDestination.name}").assertIsDisplayed()
            composeTestRule.onNodeWithTag("highlighted_tab_${tab.name}").assertIsDisplayed()
        }
    }

    @Test
    fun tappingEveryRafiqNavigationRailTabRendersItsMatchingDestination() {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    var currentRoute by remember { mutableStateOf("home") }
                    val destination = AppRouteRegistry.resolveDestination(currentRoute)

                    Column(modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = destination.name,
                            modifier = Modifier.testTag("rail_active_screen_${destination.name}")
                        )
                        RafiqNavigationRail(
                            currentRoute = currentRoute,
                            onTabSelected = { tab ->
                                currentRoute = AppRouteRegistry.targetRouteForTab(tab)
                            }
                        )
                    }
                }
            }
        }

        val expectedPairs = listOf(
            RafiqTab.EXAM to AppDestination.EXAM_SIMULATOR,
            RafiqTab.QURAN to AppDestination.QURAN,
            RafiqTab.PAYMENTS to AppDestination.DOFAAT,
            RafiqTab.AFKAR to AppDestination.AFKAR_MUTALLIM,
            RafiqTab.ACCOUNT to AppDestination.ACCOUNT,
            RafiqTab.HOME to AppDestination.HOME
        )

        expectedPairs.forEach { (tab, expectedDestination) ->
            composeTestRule.onNodeWithTag("rail_tab_${tab.route}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("rail_active_screen_${expectedDestination.name}").assertIsDisplayed()
        }
    }

    @Test
    fun everyAppDrawerItemMapsToExactKnownDestinationAndTriggersNavigation() {
        val expectedDrawerDestinations = mapOf(
            "home" to AppDestination.HOME,
            "exam_simulator" to AppDestination.EXAM_SIMULATOR,
            "library" to AppDestination.LIBRARY,
            "educational_games_hub" to AppDestination.EDUCATIONAL_GAMES_HUB,
            "games" to AppDestination.GAMES,
            "plans" to AppDestination.PLANS,
            "tools" to AppDestination.TOOLS,
            "community" to AppDestination.COMMUNITY,
            "afkar_mutallim" to AppDestination.AFKAR_MUTALLIM,
            "quran" to AppDestination.QURAN,
            "prayer" to AppDestination.PRAYER,
            "ai" to AppDestination.AI,
            "rafid" to AppDestination.RAFID,
            "pdf_studio" to AppDestination.PDF_STUDIO,
            "account" to AppDestination.ACCOUNT
        )

        assertEquals(
            "All APP_DRAWER_ITEMS must be covered by route verification",
            expectedDrawerDestinations.keys,
            APP_DRAWER_ITEMS.map { it.id }.toSet()
        )

        APP_DRAWER_ITEMS.forEach { item ->
            val resolved = AppRouteRegistry.resolveKnownDestinationOrNull(item.id)
            assertNotNull("Drawer item '${item.id}' must resolve without fallback", resolved)
            assertEquals("Drawer item '${item.id}' mapped to wrong destination", expectedDrawerDestinations[item.id], resolved)
            assertTrue("Drawer item '${item.id}' should be marked selected when active", AppRouteRegistry.isDrawerItemSelected(item.id, item.id))
        }

        val navigatedRoutes = mutableListOf<String>()
        var closeCount = 0

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    AppDrawerContent(
                        userSettings = UserSettings(userName = "ضيف"),
                        currentRoute = "home",
                        onNavigate = { route -> navigatedRoutes.add(route) },
                        onCloseDrawer = { closeCount++ }
                    )
                }
            }
        }

        // Verify clicking visible drawer items emits exact route and closes drawer
        val sampleClickedIds = listOf("home", "exam_simulator", "library", "educational_games_hub", "games", "plans")
        sampleClickedIds.forEach { routeId ->
            composeTestRule.onNodeWithTag("drawer_item_$routeId").performClick()
            composeTestRule.waitForIdle()
        }

        assertEquals(sampleClickedIds, navigatedRoutes)
        assertEquals(sampleClickedIds.size, closeCount)
    }

    @Test
    fun internalHomeShortcutsAndSubToolsResolveWithoutSilentFallback() {
        val expectedInternalRoutes = mapOf(
            "tasks" to AppDestination.TASKS,
            "shantaty" to AppDestination.SHANTATY,
            "ai" to AppDestination.AI,
            "fahim_whiteboard" to AppDestination.FAHIM_WHITEBOARD,
            "afkar_mutallim" to AppDestination.AFKAR_MUTALLIM,
            "study_tools" to AppDestination.STUDY_TOOLS,
            "study_timer" to AppDestination.STUDY_TIMER,
            "study_inheritance" to AppDestination.STUDY_INHERITANCE,
            "study_irab" to AppDestination.STUDY_IRAB,
            "study_dictionary" to AppDestination.STUDY_DICTIONARY,
            "study_scanner" to AppDestination.STUDY_SCANNER,
            "study_files" to AppDestination.STUDY_FILES,
            "study_translator" to AppDestination.STUDY_TRANSLATOR,
            "study_gpa" to AppDestination.STUDY_GPA,
            "azkar" to AppDestination.AZKAR,
            "qibla" to AppDestination.QIBLA,
            "documents" to AppDestination.DOCUMENTS,
            "dictionary" to AppDestination.DICTIONARY,
            "pomodoro" to AppDestination.POMODORO,
            "settings" to AppDestination.SETTINGS,
            "app_theme" to AppDestination.APP_THEME,
            "exam_simulator" to AppDestination.EXAM_SIMULATOR,
            "exam" to AppDestination.EXAM_SIMULATOR,
            "dofaat" to AppDestination.DOFAAT,
            "quran" to AppDestination.QURAN,
            "quran_audio" to AppDestination.QURAN_AUDIO,
            "prayer" to AppDestination.PRAYER,
            "study_schedule_ai" to AppDestination.STUDY_SCHEDULE_AI
        )

        expectedInternalRoutes.forEach { (route, expectedDest) ->
            val resolved = AppRouteRegistry.resolveKnownDestinationOrNull(route)
            assertNotNull("Internal route '$route' must not silently fall back to Home", resolved)
            assertEquals("Internal route '$route' resolved to wrong destination", expectedDest, resolved)
        }

        // Regression guard: legacy broken quick-command route strings are unrecognized
        assertNull(AppRouteRegistry.resolveKnownDestinationOrNull("inheritance"))
        assertNull(AppRouteRegistry.resolveKnownDestinationOrNull("arabic_irab"))

        // Sub-screens with dedicated back buttons should not hijack bottom-tab selection
        assertFalse("quests" in AppRouteRegistry.mainNavRoutes)
        assertFalse("zakat" in AppRouteRegistry.mainNavRoutes)
        assertNull(AppRouteRegistry.selectedTabForRoute("quests"))
        assertNull(AppRouteRegistry.selectedTabForRoute("zakat"))
    }
}
