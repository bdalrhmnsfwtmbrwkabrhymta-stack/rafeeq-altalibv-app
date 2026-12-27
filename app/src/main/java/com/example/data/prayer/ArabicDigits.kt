package com.example.data.prayer

private val ARABIC_INDIC = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

/**
 * يحوّل أي أرقام لاتينية في النص لأرقام عربية-هندية (٠١٢٣…).
 *
 * الشاشات كانت بتخلط: «٥:١٧ ص» جنب «6:49 ص»، و«٠ أيام» جنب «المستوى 1».
 * السبب إن بعض النصوص بتيجي من SimpleDateFormat بلوكيل عربي وبعضها من
 * String.format بلوكيل إنجليزي أو من قوالب نص فيها أرقام ثابتة. التحويل هنا
 * مش بيعتمد على أي لوكيل، فمهما كان مصدر الرقم النتيجة واحدة.
 */
fun arabicDigits(text: String): String {
    var needsConversion = false
    for (ch in text) {
        if (ch in '0'..'9') { needsConversion = true; break }
    }
    if (!needsConversion) return text
    val out = StringBuilder(text.length)
    for (ch in text) {
        out.append(if (ch in '0'..'9') ARABIC_INDIC[ch - '0'] else ch)
    }
    return out.toString()
}

fun arabicDigits(number: Int): String = arabicDigits(number.toString())

/** نسخة بشرط — تستخدمها الشاشات اللي بتظهر عربي أو إنجليزي. */
fun arabicDigitsIf(condition: Boolean, text: String): String =
    if (condition) arabicDigits(text) else text
