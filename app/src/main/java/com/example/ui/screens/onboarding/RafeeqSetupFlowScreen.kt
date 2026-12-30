package com.example.ui.screens.onboarding

import androidx.compose.runtime.Composable
import com.example.data.preferences.UserSettings
import com.example.ui.MainViewModel

/**
 * شاشة الإعداد الأولى — بتحوّل على تدفّق أسترا الحالي.
 *
 * كان هنا تدفّق قديم كامل (٤ خطوات + زرار «تخطي للتجربة ⚡») اسمه
 * `LegacyRafeeqSetupFlowScreen` — ١٦٣٠ سطر مش بيتنادى من أي مكان، ومعاه
 * ٦ كومبوزابل مساعدة. اتشالوا كلهم: الكود الميت بيكبّر الحزمة وبيضلّل
 * أي حد بيقرا المشروع.
 */
@Composable
fun RafeeqSetupFlowScreen(
    viewModel: MainViewModel,
    userSettings: UserSettings,
    onFinishSetup: () -> Unit
) {
    AstraOnboardingFlowScreen(
        viewModel = viewModel,
        userSettings = userSettings,
        onFinishSetup = onFinishSetup
    )
}
