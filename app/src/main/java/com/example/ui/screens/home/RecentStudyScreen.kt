package com.example.ui.screens.home

import android.content.Context

/** Only a known screen key is stored on-device. No file, student or text content is saved here. */
internal object RecentStudyScreen {
    private val titles = mapOf(
        "book_trainer" to "درب على كتابك", "ai" to "فهيم", "flashcards" to "بطاقات المراجعة",
        "study_timer" to "مؤقت المذاكرة", "study_dictionary" to "قاموس الكلمات",
        "study_translator" to "الترجمة", "exam_simulator" to "محاكي الامتحان",
        "notes" to "ملاحظاتي", "courses" to "الدورات", "study_scanner" to "صور الورق PDF",
        "study_irab" to "الإعراب", "study_gpa" to "المعدل والوحدات",
        "calculator" to "الآلة الحاسبة العلمية", "whiteboard" to "السبورة التفاعلية",
    )
    private fun prefs(context: Context) = context.getSharedPreferences("recent_study_screen", Context.MODE_PRIVATE)

    fun record(context: Context, profile: String, route: String) {
        if (route in titles) prefs(context).edit().putString(profile, route).apply()
    }

    fun last(context: Context, profile: String): Pair<String, String>? {
        val route = prefs(context).getString(profile, null) ?: return null
        return titles[route]?.let { route to it }
    }
}
