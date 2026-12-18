package com.example.ui.components

fun validateEgyptianPhone(phone: String): Pair<Boolean, String> {
    val clean = phone.trim().replace(" ", "").replace("-", "")
    if (clean.isBlank()) {
        return Pair(false, "يرجى كتابة رقم الهاتف (11 رقمًا)")
    }
    if (!clean.all { it.isDigit() }) {
        return Pair(false, "❌ خطأ: رقم الهاتف يجب أن يتكون من أرقام فقط بدون أحرف أو رموز.")
    }
    if (clean.length < 11) {
        return Pair(false, "❌ خطأ: رقم الهاتف غير مكتمل (أنت أدخلت ${clean.length} أرقام فقط). يجب أن يتكون من 11 رقمًا ويبدأ بـ 01 (مثال: 01012345678).")
    }
    if (clean.length > 11) {
        return Pair(false, "❌ خطأ: رقم الهاتف تجاوز 11 رقمًا (${clean.length} رقمًا). يرجى كتابة الرقم الصحيح.")
    }
    if (!clean.startsWith("01")) {
        return Pair(false, "❌ خطأ: يجب أن يبدأ رقم الهاتف بـ 01 (مثل: 010 أو 011 أو 012 أو 015).")
    }
    return Pair(true, "✓ رقم هاتف صحيح ومكتمل (11 رقمًا)")
}

/**
 * Validates student full name.
 * Must contain at least 2 words (e.g., "أحمد محمد").
 */
fun validateFullName(name: String): Pair<Boolean, String> {
    val trimmed = name.trim()
    if (trimmed.isBlank()) {
        return Pair(false, "يرجى كتابة الاسم بالكامل")
    }
    val words = trimmed.split("\\s+".toRegex()).filter { it.isNotBlank() }
    if (words.size < 2) {
        return Pair(false, "❌ خطأ: يرجى كتابة الاسم بالكامل (الاسم الثنائي أو الثلاثي على الأقل مثل: أحمد علي).")
    }
    if (words.any { it.length < 2 }) {
        return Pair(false, "❌ خطأ: يرجى كتابة مقاطع الاسم بشكل كامل.")
    }
    return Pair(true, "✓ الاسم بالكامل مكتمل وموثق")
}
