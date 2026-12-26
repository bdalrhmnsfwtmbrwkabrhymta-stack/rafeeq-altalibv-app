package com.example.ui.screens

/**
 * صيغ الجمع العربية للعدادات — نفس منطق عدد الآيات.
 *
 * ٠ و٣–١٠ «أيام» · ١ «يوم واحد» · ٢ «يومان» · ١١+ «يومًا».
 * كان مكتوب «0 يوم متواصل» في الرئيسية و«1 يوم متواصل» في الأذكار.
 */
fun streakLabel(count: Int): String = when (count) {
    1 -> "يوم واحد متواصل"
    2 -> "يومان متواصلان"
    in 0..10 -> "${formatArabicDigits(count)} أيام متواصلة"
    else -> "${formatArabicDigits(count)} يومًا متواصلًا"
}

/** «٣ دقائق» / «دقيقة واحدة» / «دقيقتان» / «١١ دقيقة». */
fun minutesLabel(count: Int): String = when (count) {
    1 -> "دقيقة واحدة"
    2 -> "دقيقتان"
    in 0..10 -> "${formatArabicDigits(count)} دقائق"
    else -> "${formatArabicDigits(count)} دقيقة"
}

/** «٣ مهام» / «مهمة واحدة» / «مهمتان» / «١١ مهمة». */
fun tasksLabel(count: Int): String = when (count) {
    1 -> "مهمة واحدة"
    2 -> "مهمتان"
    in 0..10 -> "${formatArabicDigits(count)} مهام"
    else -> "${formatArabicDigits(count)} مهمة"
}
