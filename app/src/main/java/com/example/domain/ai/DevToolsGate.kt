package com.example.domain.ai

import com.example.BuildConfig

/**
 * أدوات المطوّر (لوحة مفاتيح Gemini وروابط الصوت والسيرفر) — موجودة في بناء التطوير بس.
 *
 * السبب: اللوحة كانت بتظهر في نسخة المتجر ورا PIN ثابت مكتوب في الكود ("2026")،
 * وأي طالب كان يقدر يفتحها من مدخلين مخفيين ويغيّر مفتاح Gemini أو يوجّه التطبيق
 * لسيرفر تاني. القفل دلوقتي على مستوى البناء نفسه: في أي نسخة release أو نسخة متجر
 * الكود ده بيرجع false، فالمدخلين مش بيتفعّلوا أصلًا واللوحة مش بتترسم.
 */
object DevToolsGate {
    val enabled: Boolean = BuildConfig.DEBUG && !BuildConfig.STORE_BUILD
}
