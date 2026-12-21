package com.app.games

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * نقطة الدخول المستقلة لقسم «مركز الألعاب التعليمية» ولعبة «ركض المتفوقين» (com.app.games.*).
 */
@Composable
fun GamesHubNavigation(
    onNavigateBackToApp: () -> Unit,
    onOpenChess: () -> Unit = {},
    onOpenBrainGames: () -> Unit = {},
    onOpenClassicGames: () -> Unit = {},
    autoLaunch: com.app.games.curriculum.FahimGameLaunch? = null,
    onAutoLaunchConsumed: () -> Unit = {},
    gamesViewModel: GamesHubViewModel = viewModel()
) {
    // طلب من فهيم: «عايز ألعب الدرس الأول» → مسار الوحدة والمرحلة على طول
    LaunchedEffect(autoLaunch) {
        val launch = autoLaunch ?: return@LaunchedEffect
        gamesViewModel.openUnitPath(launch.unitId)
        gamesViewModel.startUnitStage(launch.unitId, launch.stageIndex)
        onAutoLaunchConsumed()
    }

    val shopState by gamesViewModel.shopState.collectAsStateWithLifecycle()
    val uiState by gamesViewModel.uiState.collectAsStateWithLifecycle()

    val activeStage = uiState.activeRunStageNumber
    val unitProgress by gamesViewModel.unitProgress.collectAsStateWithLifecycle()
    if (uiState.unitPathVisible) {
        com.app.games.curriculum.UnitPathScreen(
            unitTitle = uiState.unitTitle,
            subjectTitle = uiState.unitSubjectTitle,
            gradeTitle = uiState.unitGradeTitle,
            progress = unitProgress,
            isPreparing = uiState.isGeneratingQuestions,
            preparingMessage = uiState.statusBannerMessage,
            onPlayStage = { stage -> gamesViewModel.startUnitStage(uiState.unitId.orEmpty(), stage) },
            onBack = gamesViewModel::closeUnitPath
        )
    } else if (activeStage != null) {
        androidx.compose.runtime.key(activeStage, uiState.activeRunSessionId) {
            StudyRunnerGameScreen(
                stageNumber = activeStage,
                runSessionId = uiState.activeRunSessionId,
                isEndlessMode = uiState.isEndlessMode,
                questions = uiState.activeRunQuestions,
                sourceNote = uiState.questionSourceNote,
                shopState = shopState,
                onQuestionShown = gamesViewModel::markQuestionAsked,
                onRunFinished = { stage, victory, trackCoins, score, correct, wrong, maxCombo ->
                    gamesViewModel.finishRunAndPersist(
                        stageNumber = stage,
                        victory = victory,
                        trackCoins = trackCoins,
                        score = score,
                        correctAnswers = correct,
                        wrongAnswers = wrong,
                        maxCombo = maxCombo
                    )
                },
                onAdvanceToStage = { nextStage ->
                    gamesViewModel.startStage(nextStage)
                },
                onRestartStage = { sameStage ->
                    // لو الجولة جاية من مسار الوحدة، «إعادة المحاولة» تفضل على نفس الوحدة
                    if (uiState.activeRunFromUnit && !uiState.unitId.isNullOrBlank()) {
                        gamesViewModel.startUnitStage(uiState.unitId.orEmpty(), sameStage)
                    } else {
                        gamesViewModel.startStage(sameStage)
                    }
                },
                onExitToHub = {
                    gamesViewModel.exitActiveRun()
                },
                onCoinCollectedImmediate = gamesViewModel::addCoinsLive,
                onConsumeHoverboard = gamesViewModel::consumeHoverboard
            )
        }
    } else {
        GamesCenterScreen(
            viewModel = gamesViewModel,
            onNavigateBackToApp = onNavigateBackToApp,
            onOpenChess = onOpenChess,
            onOpenBrainGames = onOpenBrainGames,
            onOpenClassicGames = onOpenClassicGames
        )
    }
}
