package com.example.ui.screens.ai

import androidx.compose.runtime.Composable
import com.example.data.preferences.UserSettings
import com.example.ui.MainViewModel

/**
 * نسخة الإصدار: **مفيش لوحة مطوّر**.
 *
 * التنفيذ الحقيقي موجود في `src/debug` بس، فالكود والنصوص (حقل مفتاح Gemini،
 * روابط الصوت، عنوان السيرفر) مش بتتجمّع في نسخة المتجر أصلًا — يعني مش مقفولة
 * بكلمة سر، هي مش موجودة في الـAPK. ده اللي بيتحقق منه ببحث الـdex.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun SecretDeveloperControlDialogs(
    showPanelDialog: Boolean,
    onDismissPanelDialog: () -> Unit,
    userSettings: UserSettings,
    viewModel: MainViewModel
) {
    // لا شيء عن قصد.
}
