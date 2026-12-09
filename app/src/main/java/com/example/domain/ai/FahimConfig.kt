package com.example.domain.ai

/**
 * ملف إعدادات فهيم المركزي.
 * يدعم Firebase AI Logic (`gemini-4-hydrogen` / `gemini-3.5-flash-lite`) بالإضافة لقراءة `GEMINI_API_KEY` من Secrets / BuildConfig عند توفره.
 */
object FahimConfig {
    const val DEFAULT_GEMINI_API_KEY: String = ""
    const val PRIMARY_MODEL: String = FirebaseAiLogicClient.PRIMARY_MODEL
    const val FALLBACK_MODEL: String = FirebaseAiLogicClient.FALLBACK_MODEL
    const val GEMINI_MODEL: String = PRIMARY_MODEL

    const val PIPER_TTS_URL: String = ""
    const val COQUI_TTS_URL: String = ""
    const val DEVELOPER_CONTROL_PIN: String = "2026"

    fun cleanApiKey(rawKey: String?): String =
        rawKey.orEmpty()
            .trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .replace("\r", "")
            .replace("\n", "")
            .trim()

    fun resolveGeminiApiKey(savedDeveloperKey: String = ""): String {
        val saved = cleanApiKey(savedDeveloperKey)
        if (saved.isNotBlank() && saved != "MY_GEMINI_API_KEY") return saved

        val embedded = cleanApiKey(DEFAULT_GEMINI_API_KEY)
        if (embedded.isNotBlank() && embedded != "MY_GEMINI_API_KEY") return embedded

        val legacyAiStudio = cleanApiKey(FahimAiConfig.AI_STUDIO_GEMINI_API_KEY)
        if (legacyAiStudio.isNotBlank() && legacyAiStudio != "MY_GEMINI_API_KEY") return legacyAiStudio

        return ""
    }

    fun resolvePiperTtsUrl(savedUrl: String = ""): String =
        savedUrl.trim().ifBlank { PIPER_TTS_URL.trim().ifBlank { FahimAiConfig.VOICE_TTS_ENDPOINT.trim() } }

    fun resolveCoquiTtsUrl(savedUrl: String = ""): String =
        savedUrl.trim().ifBlank { COQUI_TTS_URL.trim() }
}
