package com.example.ui.navigation

import com.example.ui.components.RafiqTab

/**
 * Single source of truth mapping every navigation route string in the app to an exhaustive
 * [AppDestination]. [com.example.MainActivity] switches exhaustively on [resolveDestination],
 * guaranteeing at compile time that no bottom tab, drawer item, or internal shortcut can
 * drift or accidentally render the wrong screen.
 */
enum class AppDestination {
    HOME,
    LIBRARY,
    SHANTATY,
    BOOK_TRAINER,
    GAMES,
    EDUCATIONAL_GAMES_HUB,
    PLANS,
    TOOLS,
    ACCOUNT,
    TELEGRAM_LINK,
    IRAB,
    CALCULATOR,
    TASKS,
    QUESTS,
    HOME_CHALLENGES,
    SCHEDULE,
    STUDY_SCHEDULE_AI,
    POMODORO,
    CHEMISTRY,
    ENGLISH_LEARNING,
    COMPUTER_LEARNING,
    COURSES,
    FLASHCARDS,
    NOTES,
    WHITEBOARD,
    PDF_STUDIO,
    GRADE_SELECTION,
    PRAYER,
    QIBLA,
    AFKAR_MUTALLIM,
    DOFAATI,
    STUDY_TOOLS,
    LECTURES_SECTION,
    STUDY_TIMER,
    STUDY_INHERITANCE,
    STUDY_IRAB,
    STUDY_DICTIONARY,
    STUDY_SCANNER,
    STUDY_FILES,
    STUDY_TRANSLATOR,
    STUDY_GPA,
    ZAKAT,
    GOD_NAMES,
    AZKAR,
    QURAN,
    QURAN_AUDIO,
    AI,
    FAHIM_WHITEBOARD,
    COPY,
    DICTIONARY,
    NUMBERS,
    DOCUMENTS,
    BRAIN_GAMES,
    CHESS,
    HABITS,
    MEMORY_BOOK,
    IDEA_VAULT,
    IMAGE_OCR_SUMMARY,
    NOTIFICATION_RELIABILITY_CHECK,
    LOGIN_METHODS,
    SETTINGS,
    APP_THEME,
    APP_LOOK_FONT,
    APP_SOUND,
    APP_WIDGETS,
    ONBOARDING,
    EXAM_SIMULATOR,
    LOGIN,
    REGISTER,
    FEEDBACK,
    SUBSCRIPTION,
    PRIVACY,
    OPEN_SOURCE
}

object AppRouteRegistry {

    /**
     * Resolves a known route string to its exact [AppDestination], or `null` if the route is
     * unrecognized. Used by automated route-sweep tests to verify zero silent fallbacks.
     */
    fun resolveKnownDestinationOrNull(route: String): AppDestination? {
        return when (route.trim()) {
            "home" -> AppDestination.HOME
            "library" -> AppDestination.LIBRARY
            "shantaty" -> AppDestination.SHANTATY
            "lectures_section" -> AppDestination.LECTURES_SECTION
            "book_trainer" -> AppDestination.BOOK_TRAINER
            "games" -> AppDestination.GAMES
            "educational_games_hub" -> AppDestination.EDUCATIONAL_GAMES_HUB
            "plans" -> AppDestination.PLANS
            "tools" -> AppDestination.TOOLS
            "account" -> AppDestination.ACCOUNT
            "telegram_link" -> AppDestination.TELEGRAM_LINK
            "irab" -> AppDestination.IRAB
            "calculator" -> AppDestination.CALCULATOR
            "tasks" -> AppDestination.TASKS
            "home_challenges" -> AppDestination.HOME_CHALLENGES
            "quests" -> AppDestination.QUESTS
            "schedule" -> AppDestination.SCHEDULE
            "study_schedule_ai" -> AppDestination.STUDY_SCHEDULE_AI
            "pomodoro" -> AppDestination.POMODORO
            "chemistry" -> AppDestination.CHEMISTRY
            "english_learning" -> AppDestination.ENGLISH_LEARNING
            "computer_learning" -> AppDestination.COMPUTER_LEARNING
            "courses" -> AppDestination.COURSES
            "flashcards" -> AppDestination.FLASHCARDS
            "notes" -> AppDestination.NOTES
            "whiteboard" -> AppDestination.WHITEBOARD
            "pdf_studio" -> AppDestination.PDF_STUDIO
            "grade_selection" -> AppDestination.GRADE_SELECTION
            "prayer" -> AppDestination.PRAYER
            "qibla" -> AppDestination.QIBLA
            "afkar_mutallim" -> AppDestination.AFKAR_MUTALLIM
            "dofaati" -> AppDestination.DOFAATI
            "study_tools" -> AppDestination.STUDY_TOOLS
            "study_timer" -> AppDestination.STUDY_TIMER
            "study_inheritance" -> AppDestination.STUDY_INHERITANCE
            "study_irab" -> AppDestination.STUDY_IRAB
            "study_dictionary" -> AppDestination.STUDY_DICTIONARY
            "study_scanner" -> AppDestination.STUDY_SCANNER
            "study_files" -> AppDestination.STUDY_FILES
            "study_translator" -> AppDestination.STUDY_TRANSLATOR
            "study_gpa" -> AppDestination.STUDY_GPA
            "zakat" -> AppDestination.ZAKAT
            "god_names" -> AppDestination.GOD_NAMES
            "azkar" -> AppDestination.AZKAR
            "quran" -> AppDestination.QURAN
            "quran_audio" -> AppDestination.QURAN_AUDIO
            "ai" -> AppDestination.AI
            "fahim_whiteboard" -> AppDestination.FAHIM_WHITEBOARD
            "copy" -> AppDestination.COPY
            "dictionary" -> AppDestination.DICTIONARY
            "numbers" -> AppDestination.NUMBERS
            "documents" -> AppDestination.DOCUMENTS
            "brain_games" -> AppDestination.BRAIN_GAMES
            "chess" -> AppDestination.CHESS
            "habits" -> AppDestination.HABITS
            "memory_book" -> AppDestination.MEMORY_BOOK
            "idea_vault" -> AppDestination.IDEA_VAULT
            "image_ocr_summary" -> AppDestination.IMAGE_OCR_SUMMARY
            "notification_reliability_check" -> AppDestination.NOTIFICATION_RELIABILITY_CHECK
            "login_methods" -> AppDestination.LOGIN_METHODS
            "settings" -> AppDestination.SETTINGS
            "app_theme", "theme" -> AppDestination.APP_THEME
            "app_look", "look_font", "app_look_font" -> AppDestination.APP_LOOK_FONT
            "app_sound", "sound" -> AppDestination.APP_SOUND
            "app_widgets", "widgets" -> AppDestination.APP_WIDGETS
            "onboarding" -> AppDestination.ONBOARDING
            "exam_simulator", "exam" -> AppDestination.EXAM_SIMULATOR
            "login", "student_gateway" -> AppDestination.LOGIN
            "register" -> AppDestination.REGISTER
            "feedback" -> AppDestination.FEEDBACK
            "subscription" -> AppDestination.SUBSCRIPTION
            "privacy" -> AppDestination.PRIVACY
            "open_source", "licenses" -> AppDestination.OPEN_SOURCE
            else -> null
        }
    }

    /**
     * Resolves any route string to a concrete [AppDestination], safely falling back to
     * [AppDestination.HOME] only for truly unknown routes.
     */
    fun resolveDestination(route: String): AppDestination {
        return resolveKnownDestinationOrNull(route) ?: AppDestination.HOME
    }

    /**
     * Canonical route string navigated to when a user taps a [RafiqTab].
     */
    fun targetRouteForTab(tab: RafiqTab): String = tab.route

    /**
     * Returns the exact [RafiqTab] that owns [currentRoute], or `null` if [currentRoute] is not
     * owned by any bottom tab.
     */
    fun selectedTabForRoute(currentRoute: String): RafiqTab? {
        return when (resolveDestination(currentRoute)) {
            AppDestination.HOME,
            AppDestination.HOME_CHALLENGES,
            AppDestination.LIBRARY,
            AppDestination.PLANS,
            AppDestination.TOOLS,
            AppDestination.GAMES,
            AppDestination.SCHEDULE,
            AppDestination.TASKS -> RafiqTab.HOME

            AppDestination.ACCOUNT,
            AppDestination.TELEGRAM_LINK,
            AppDestination.SETTINGS,
            AppDestination.APP_LOOK_FONT,
            AppDestination.APP_SOUND,
            AppDestination.APP_WIDGETS,
            AppDestination.APP_THEME -> RafiqTab.ACCOUNT

            AppDestination.EXAM_SIMULATOR -> RafiqTab.EXAM

            AppDestination.QURAN,
            AppDestination.QURAN_AUDIO -> RafiqTab.QURAN

            AppDestination.DOFAATI -> RafiqTab.PAYMENTS

            AppDestination.AFKAR_MUTALLIM -> RafiqTab.AFKAR

            else -> null
        }
    }

    /**
     * Routes that display the main bottom bar / navigation rail when not in full-screen mode.
     * Sub-screens with dedicated back-button flows (like `quests`, `zakat`, `settings`, `ai`)
     * intentionally hide the bottom bar so no unrelated tab appears highlighted.
     */
    val mainNavRoutes: Set<String> = setOf(
        "home",
        "home_challenges",
        "account",
        "exam_simulator",
        "exam",
        "quran",
        "quran_audio",
        "dofaati",
        "afkar_mutallim",
        "library",
        "games",
        "plans",
        "tools",
        "schedule",
        "tasks"
    )

    fun isDrawerItemSelected(itemId: String, currentRoute: String): Boolean {
        val itemDest = resolveKnownDestinationOrNull(itemId) ?: return currentRoute == itemId
        val currentDest = resolveDestination(currentRoute)
        if (itemDest == currentDest) return true
        return when (itemDest) {
            AppDestination.QURAN -> currentDest == AppDestination.QURAN_AUDIO
            AppDestination.PRAYER -> currentDest == AppDestination.AZKAR || currentDest == AppDestination.QIBLA
            AppDestination.AI -> currentDest == AppDestination.FAHIM_WHITEBOARD
            AppDestination.ACCOUNT -> currentDest == AppDestination.SETTINGS || currentDest == AppDestination.APP_THEME
            else -> false
        }
    }
}
