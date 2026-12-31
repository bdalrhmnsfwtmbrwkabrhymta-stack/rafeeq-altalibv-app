package com.app.games

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.UserPreferencesRepository
import com.app.games.curriculum.CurriculumGameBridge
import com.app.games.curriculum.CurriculumRepository
import com.app.games.curriculum.QuestionPackStore
import com.app.games.curriculum.StageKind
import com.app.games.curriculum.UnitProgress
import com.app.games.curriculum.UnitProgressStore
import com.app.games.curriculum.GradeSubjectQuestionService
import com.app.games.curriculum.UnitQuestionService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class GamesHubUiState(
    val selectedGrade: HighSchoolGrade = HighSchoolGrade.GRADE_3,
    val selectedSubject: HighSchoolSubject = HighSchoolSubject.PHYSICS,
    val selectedChapter: String = "المنهج كامل",
    val selectedStageNumber: Int = 1,
    val isEndlessMode: Boolean = true,
    val studentBranch: String = "علمي علوم",
    val customPdfTitle: String? = null,
    val customPdfQuestions: List<GameQuestion> = emptyList(),
    val isUsingCustomPdf: Boolean = false,
    val isGeneratingQuestions: Boolean = false,
    val statusBannerMessage: String? = null,
    val activeRunStageNumber: Int? = null,
    val activeRunSessionId: Long = 0L,
    val activeRunQuestions: List<GameQuestion> = emptyList(),
    val showPreGameSetupDialog: Boolean = false,
    val pendingStageToStart: Int = 1,
    val deepSeekApiKey: String = "",
    val studentAge: Int = 17,
    // مسار الوحدات (المرحلة ب)
    val gradeId: String = "sec3",
    val subjectId: String = "PHYSICS",
    val unitId: String? = null,
    val unitTitle: String = "",
    val unitSubjectTitle: String = "",
    val unitGradeTitle: String = "",
    val stageIndex: Int = 1,
    val unitPathVisible: Boolean = false,
    val questionSourceNote: String? = null,
    val showGradePicker: Boolean = false,
    /** الجولة الحالية جاية من مسار الوحدة؟ (عشان «إعادة المحاولة» ترجع لنفس الوحدة) */
    val activeRunFromUnit: Boolean = false
)

class GamesHubViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = GameShopRepository(application)
    private val userPrefsRepository = UserPreferencesRepository(application)

    val shopState: StateFlow<GameShopState> = repository.shopStateFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GameShopState()
    )

    private val _uiState = MutableStateFlow(GamesHubUiState())
    val uiState: StateFlow<GamesHubUiState> = _uiState.asStateFlow()

    private val askedPromptHistory = mutableSetOf<String>()

    private val curriculumRepository = CurriculumRepository(application)

    /** توليد أسئلة لكل (صف × مادة) — مش بس الصفوف اللي عندها محتوى مكتوب. */
    private val gradeSubjectQuestions = GradeSubjectQuestionService(application)
    private val questionStore = QuestionPackStore(application)
    private val questionService = UnitQuestionService(curriculumRepository, questionStore)
    private val progressStore = UnitProgressStore(application)

    val unitProgress: StateFlow<UnitProgress> = uiState
        .map { progressStore.load(it.unitId ?: "") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UnitProgress(""))

    init {
        viewModelScope.launch {
            try {
                userPrefsRepository.userSettingsFlow.collect { userSettings ->
                    val detectedGrade = HighSchoolGrade.fromStudentAgeOrText(
                        age = userSettings.studentAge,
                        gradeText = userSettings.studentGradeYear
                    )
                    val branch = userSettings.highSchoolBranch.ifBlank { "علمي علوم" }
                    val defaultSubject = when {
                        detectedGrade in listOf(
                            HighSchoolGrade.PREP_1,
                            HighSchoolGrade.PREP_2,
                            HighSchoolGrade.PREP_3
                        ) -> HighSchoolSubject.SCIENCE
                        branch.contains("رياض") -> HighSchoolSubject.MATH
                        branch.contains("أدب") || branch.contains("ادب") -> HighSchoolSubject.HISTORY
                        else -> HighSchoolSubject.PHYSICS
                    }
                    val savedScope = userSettings.selectedCurriculumScope.ifBlank { "المنهج كامل" }
                    _uiState.update { current ->
                        val chapterToUse = if (savedScope in defaultSubject.chapters) {
                            savedScope
                        } else {
                            defaultSubject.chapters.firstOrNull().orEmpty()
                        }
                        current.copy(
                            selectedGrade = detectedGrade,
                            studentBranch = branch,
                            selectedSubject = defaultSubject,
                            selectedChapter = chapterToUse,
                            studentAge = userSettings.studentAge
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }
        viewModelScope.launch {
            repository.deepSeekApiKeyFlow.collect { key ->
                _uiState.update { it.copy(deepSeekApiKey = key) }
            }
        }
        viewModelScope.launch {
            shopState.collect { shop ->
                _uiState.update { current ->
                    val clampedStage = current.selectedStageNumber.coerceIn(1, shop.unlockedStage)
                    current.copy(selectedStageNumber = if (current.selectedStageNumber == 1) shop.unlockedStage else clampedStage)
                }
            }
        }
    }

    fun toggleEndlessMode(enabled: Boolean) {
        _uiState.update { it.copy(isEndlessMode = enabled) }
    }

    fun selectGrade(grade: HighSchoolGrade) {
        _uiState.update { it.copy(selectedGrade = grade, isUsingCustomPdf = false) }
    }

    fun selectSubject(subject: HighSchoolSubject) {
        _uiState.update { current ->
            val keepCurrentScope = current.selectedChapter in listOf("المنهج كامل", "الفصل الأول", "الفصل الثاني", "الفصل الثالث") &&
                current.selectedChapter in subject.chapters
            current.copy(
                selectedSubject = subject,
                selectedChapter = if (keepCurrentScope) current.selectedChapter else subject.chapters.firstOrNull().orEmpty(),
                isUsingCustomPdf = false
            )
        }
    }

    fun selectChapter(chapter: String) {
        _uiState.update { it.copy(selectedChapter = chapter, isUsingCustomPdf = false) }
    }

    fun selectStage(stageNumber: Int) {
        val unlocked = shopState.value.unlockedStage
        if (stageNumber in 1..unlocked) {
            _uiState.update { it.copy(selectedStageNumber = stageNumber) }
        } else {
            showStatus("أكمل المرحلة ${stageNumber - 1} أولًا لفتح هذه المرحلة 🔒")
        }
    }

    fun openPreGameSetup(stageNumber: Int = _uiState.value.selectedStageNumber) {
        val unlocked = shopState.value.unlockedStage
        if (stageNumber !in 1..unlocked) {
            showStatus("أكمل المرحلة ${stageNumber - 1} أولًا لفتح هذه المرحلة 🔒")
            return
        }
        _uiState.update {
            it.copy(
                selectedStageNumber = stageNumber,
                pendingStageToStart = stageNumber,
                showPreGameSetupDialog = true
            )
        }
    }

    fun dismissPreGameSetup() {
        _uiState.update { it.copy(showPreGameSetupDialog = false) }
    }

    fun saveDeepSeekApiKey(apiKey: String) {
        _uiState.update { it.copy(deepSeekApiKey = apiKey) }
        viewModelScope.launch {
            repository.saveDeepSeekApiKey(apiKey)
            if (apiKey.isNotBlank()) {
                showStatus("تم حفظ مفتاح DeepSeek لتوليد أسئلة المنهج الذكية ✅")
            }
        }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    private fun showStatus(msg: String) {
        _uiState.update { it.copy(statusBannerMessage = msg) }
    }

    fun buyOrEquipCharacter(character: GameCharacterId) {
        viewModelScope.launch {
            val (_, message) = repository.purchaseOrEquipCharacter(character)
            showStatus(message)
        }
    }

    fun upgradePowerUp(type: PowerUpType) {
        viewModelScope.launch {
            val (_, message) = repository.upgradePowerUp(type)
            showStatus(message)
        }
    }

    fun buyHoverboardPack() {
        viewModelScope.launch {
            val (_, message) = repository.buyHoverboardPack()
            showStatus(message)
        }
    }

    fun consumeHoverboard() {
        viewModelScope.launch {
            repository.consumeHoverboard()
        }
    }

    fun addCoinsLive(amount: Int) {
        if (amount <= 0) return
        viewModelScope.launch {
            repository.addCoinsImmediately(amount)
        }
    }

    fun importPdfForGame(uri: Uri) {
        viewModelScope.launch {
            val fileTitle = resolveDisplayName(uri) ?: "ملف دراسي.pdf"
            _uiState.update {
                it.copy(
                    isGeneratingQuestions = true,
                    statusBannerMessage = "جارٍ تحليل «$fileTitle» وتجهيز بوابات الأسئلة..."
                )
            }
            val extracted = HighSchoolCurriculumBank.generateQuestionsFromPdf(
                context = getApplication(),
                pdfUri = uri,
                fileTitle = fileTitle
            )
            if (extracted.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        customPdfTitle = fileTitle,
                        customPdfQuestions = extracted,
                        isUsingCustomPdf = true,
                        isGeneratingQuestions = false,
                        statusBannerMessage = "تم استخراج ${extracted.size} أسئلة من «$fileTitle» — اضغط العب فورًا! 🚀"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isGeneratingQuestions = false,
                        statusBannerMessage = "تعذّر قراءة نص هذا الـ PDF (قد يكون مصوّرًا بدون نص). جرب ملفًا نصيًا أو العب من المنهج المدمج."
                    )
                }
            }
        }
    }

    fun clearCustomPdf() {
        _uiState.update {
            it.copy(
                isUsingCustomPdf = false,
                statusBannerMessage = "تم الرجوع إلى شجرة المناهج الدراسية المدمجة."
            )
        }
    }

    /**
     * يولّد أسئلة جديدة بالذكاء الاصطناعي (DeepSeek أو Gemini) قبل دخول السباق مباشرة حسب الصف والمادة المختارة!
     */
    fun generateAiQuestionsAndStartStage(stageNumber: Int = _uiState.value.pendingStageToStart) {
        val unlocked = shopState.value.unlockedStage
        val safeStage = stageNumber.coerceIn(1, unlocked)
        val state = _uiState.value

        if (state.isUsingCustomPdf && state.customPdfQuestions.isNotEmpty()) {
            _uiState.update { it.copy(showPreGameSetupDialog = false) }
            startStage(safeStage)
            return
        }

        viewModelScope.launch {
            val stageSpec = StageThemeEngine.stageFor(safeStage)
            // البنك الموثّق بس: مفيش أسئلة مولّدة بتمر على الطالب.
            val pool = HighSchoolCurriculumBank.getOfflineQuestions(
                grade = state.selectedGrade,
                subject = state.selectedSubject,
                chapter = state.selectedChapter
            )
            if (pool.size < stageSpec.standardGatesCount + 1) {
                _uiState.update {
                    it.copy(
                        isGeneratingQuestions = false,
                        showPreGameSetupDialog = false,
                        statusBannerMessage = "مفيش أسئلة كفاية لصفك في «${state.selectedSubject.titleAr}». اختار مادة تانية."
                    )
                }
                return@launch
            }
            val orderedPool = buildRunQuestionDeck(pool, stageSpec.standardGatesCount)
            val newSessionId = _uiState.value.activeRunSessionId + 1L
            _uiState.update {
                it.copy(
                    isGeneratingQuestions = false,
                    showPreGameSetupDialog = false,
                    statusBannerMessage = null,
                    selectedStageNumber = safeStage,
                    activeRunStageNumber = safeStage,
                    activeRunSessionId = newSessionId,
                    questionSourceNote = "الأسئلة دي من البنك الجاهز للمادة. توليد الذكاء الاصطناعي بيجهّز أسئلة جديدة للجولة الجاية.",
                    activeRunQuestions = orderedPool
                )
            }
        }
    }

    /**
     * يطلق المرحلة المحددة فورًا ببنك المنهج الأوفلاين (أو ملف الـ PDF) مع توليد أسئلة متجددة من الذكاء الاصطناعي في الخلفية!
     */
    fun startStage(stageNumber: Int = _uiState.value.selectedStageNumber) {
        val unlocked = shopState.value.unlockedStage
        val safeStage = stageNumber.coerceIn(1, unlocked)
        val state = _uiState.value

        val initialPool = if (state.isUsingCustomPdf && state.customPdfQuestions.isNotEmpty()) {
            state.customPdfQuestions
        } else {
            HighSchoolCurriculumBank.getOfflineQuestions(
                grade = state.selectedGrade,
                subject = state.selectedSubject,
                chapter = state.selectedChapter
            )
        }

        val stageSpec = StageThemeEngine.stageFor(safeStage)
        if (initialPool.size < stageSpec.standardGatesCount + 1) {
            _uiState.update {
                it.copy(
                    showPreGameSetupDialog = false,
                    statusBannerMessage = "مفيش أسئلة كفاية لصفك في «${state.selectedSubject.titleAr}». اختار مادة تانية."
                )
            }
            return
        }
        val orderedPool = buildRunQuestionDeck(initialPool, stageSpec.standardGatesCount)
        val newSessionId = state.activeRunSessionId + 1L
        // مفيش fallback صامت: لو الجولة دي شغالة على البنك الجاهز (مش توليد AI) لازم اللاعب يشوف ده.
        val sourceNote = if (state.isUsingCustomPdf && state.customPdfQuestions.isNotEmpty()) {
            "الأسئلة من الملف اللي رفعته."
        } else {
            "الأسئلة دي من البنك الجاهز للمادة. توليد الذكاء الاصطناعي بيجهّز أسئلة جديدة للجولة الجاية."
        }

        _uiState.update {
            it.copy(
                showPreGameSetupDialog = false,
                selectedStageNumber = safeStage,
                activeRunStageNumber = safeStage,
                activeRunSessionId = newSessionId,
                activeRunFromUnit = false,
                questionSourceNote = sourceNote,
                    activeRunQuestions = orderedPool
            )
        }


    }

    fun exitActiveRun() {
        _uiState.update { it.copy(activeRunStageNumber = null) }
    }

    suspend fun finishRunAndPersist(
        stageNumber: Int,
        victory: Boolean,
        trackCoins: Int,
        score: Int,
        correctAnswers: Int,
        wrongAnswers: Int,
        maxCombo: Int
    ): RunSummaryResult {
        val spec = StageThemeEngine.stageFor(stageNumber)
        val bossBonus = if (victory) spec.bossRewardCoins else 0
        val totalCoinsAdded = trackCoins + bossBonus

        val newlyUnlocked = repository.recordRunOutcome(
            stageNumber = stageNumber,
            victory = victory,
            totalCoinsAdded = totalCoinsAdded,
            alreadyPersistedTrackCoins = trackCoins,
            score = score,
            correctAnswers = correctAnswers,
            maxCombo = maxCombo
        )

        if (newlyUnlocked != null) {
            _uiState.update { it.copy(selectedStageNumber = newlyUnlocked) }
        }

        val currentUnitId = _uiState.value.unitId
        if (!currentUnitId.isNullOrBlank()) {
            progressStore.recordRun(
                unitId = currentUnitId,
                stageIndex = stageNumber,
                victory = victory,
                correct = correctAnswers,
                wrong = wrongAnswers,
                score = score
            )
        }

        return RunSummaryResult(
            stageNumber = stageNumber,
            victory = victory,
            coinsEarnedFromTrack = trackCoins,
            bossChestBonus = bossBonus,
            totalCoinsAdded = totalCoinsAdded,
            score = score,
            correctAnswers = correctAnswers,
            wrongAnswers = wrongAnswers,
            maxCombo = maxCombo,
            newlyUnlockedStage = newlyUnlocked,
            chestNameAr = spec.chestNameAr,
            bonusPowerUpGranted = if (victory) spec.bonusPowerUp else null
        )
    }

    /** يحمّل وحدات صف/مادة من خريطة المنهج. */
    fun loadCurriculum(gradeId: String, subjectId: String) {
        _uiState.update {
            it.copy(
                gradeId = gradeId,
                subjectId = subjectId,
                unitId = curriculumRepository.units(gradeId, subjectId).firstOrNull()?.unitId
            )
        }
    }

    /** يفتح أول وحدة في صف الطالب نفسه — لو الصف مش معروف بنعرض اختيار الصف بدل التخمين. */
    fun openFirstUnitPath() {
        // مفيش خريطة منهج (نسخة المتجر) → رسالة واضحة بدل مودال اختيار صف فاضي.
        if (curriculumRepository.grades().isEmpty()) {
            _uiState.update { it.copy(statusBannerMessage = "مسار المنهج مش متاح في النسخة دي.") }
            return
        }
        val gradeId = curriculumGradeIdFor(_uiState.value.selectedGrade)
        val unit = firstUnitIn(gradeId)
        if (unit != null) {
            openUnitPath(unit.unitId)
        } else {
            _uiState.update { it.copy(showGradePicker = true) }
        }
    }

    fun curriculumGrades(): List<com.app.games.curriculum.GradeNode> = curriculumRepository.grades()

    fun openUnitPathForGrade(gradeId: String) {
        val unit = firstUnitIn(gradeId)
        _uiState.update { current ->
            current.copy(
                showGradePicker = unit == null,
                statusBannerMessage = if (unit == null) "محتوى الصف ده لسه بيتجهز — جرّب صف تاني." else current.statusBannerMessage
            )
        }
        if (unit != null) openUnitPath(unit.unitId)
    }

    fun dismissGradePicker() {
        _uiState.update { it.copy(showGradePicker = false) }
    }

    private fun firstUnitIn(gradeId: String) =
        curriculumRepository.subjects(gradeId).asSequence()
            .flatMap { s -> curriculumRepository.units(gradeId, s.id).asSequence() }
            .firstOrNull()

    /** صف الطالب في البروفايل ← معرّف الصف في خريطة المنهج. */
    private fun curriculumGradeIdFor(grade: HighSchoolGrade): String = when (grade) {
        HighSchoolGrade.PRIMARY_1 -> "prim1"
        HighSchoolGrade.PRIMARY_2 -> "prim2"
        HighSchoolGrade.PRIMARY_3 -> "prim3"
        HighSchoolGrade.PRIMARY_4 -> "prim4"
        HighSchoolGrade.PRIMARY_5 -> "prim5"
        HighSchoolGrade.PRIMARY_6 -> "prim6"
        HighSchoolGrade.PREP_1 -> "prep1"
        HighSchoolGrade.PREP_2 -> "prep2"
        HighSchoolGrade.PREP_3 -> "prep3"
        HighSchoolGrade.GRADE_1 -> "sec1"
        HighSchoolGrade.GRADE_2 -> "sec2"
        HighSchoolGrade.GRADE_3 -> "sec3"
    }

    /** يفتح شاشة مسار الوحدة. */
    fun openUnitPath(unitId: String) {
        val unit = curriculumRepository.unitById(unitId)
        _uiState.update {
            it.copy(
                unitId = unitId,
                unitTitle = unit?.title.orEmpty(),
                unitSubjectTitle = unit?.subjectTitle.orEmpty(),
                unitGradeTitle = unit?.gradeTitle.orEmpty(),
                unitPathVisible = true
            )
        }
    }

    fun closeUnitPath() {
        _uiState.update { it.copy(unitPathVisible = false) }
    }

    /** يشغّل مرحلة من مسار الوحدة بأسئلة مبنية على نطاق الوحدة. */
    /**
     * يبدأ المرحلة **فورًا** بأسئلة من نطاق الوحدة (بدون أي انتظار للشبكة).
     * توليد الـAI بيشتغل في الخلفية بعد كده وبيخزّن ناتجه في الكاش للمرحلة الجاية —
     * فمفيش أي مسار ممكن يوقف الشاشة أو يعلّقها.
     */
    private companion object {
        /** أقصى انتظار لتوليد أسئلة الجولة قبل ما نرجع للبنك الجاهز. */
        const val AI_DECK_TIMEOUT_MS = 20_000L
    }

    /**
     * «العب» لازم يبدأ فورًا. مفيش انتظار شبكة قبل المرحلة:
     *  - لو فيه كيس مولّد جاهز في الكاش → بنستخدمه على طول.
     *  - غير كده بنبدأ بالبنك/الأوفلاين فورًا، والتوليد بيشتغل في الخلفية للجولة الجاية.
     * وبنقول للمستخدم صريح مصدر الأسئلة.
     */
    fun startUnitStage(unitId: String, stageIndex: Int) {
        val unit = curriculumRepository.unitById(unitId)
        if (unit == null) {
            android.util.Log.w("GamesQuestions", "startUnitStage: unit مش موجود unitId='$unitId'")
            _uiState.update { it.copy(statusBannerMessage = "الوحدة مش متاحة دلوقتي — افتح مسار الوحدة تاني.") }
            return
        }
        val kind = StageKind.forIndex(stageIndex)

        viewModelScope.launch {
            // ١) الكاش: من غير أي شبكة (allowGeneration = false)
            val cachedDeck = withContext(Dispatchers.IO) {
                runCatching { questionService.deckFor(unit, kind, allowGeneration = false) }.getOrNull()
            }
            val cachedQuestions = CurriculumGameBridge.toGameQuestions(cachedDeck?.items.orEmpty(), unit, kind)

            // ٢) البديل الفوري: بنك الوحدة/الأوفلاين
            val offlineDeck = if (cachedQuestions.size >= 3) null else
                runCatching { questionService.offlineDeck(unit, kind) }.getOrNull()
            val offlineQuestions = CurriculumGameBridge.toGameQuestions(offlineDeck?.items.orEmpty(), unit, kind)

            val useAi = cachedQuestions.size >= 3
            val questions = if (useAi) cachedQuestions else offlineQuestions

            android.util.Log.i(
                "GamesQuestions",
                "startUnitStage المصدر=${if (useAi) "ai_cache" else "bank"} unit=${unit.unitId} stage=$stageIndex " +
                    "items=${questions.size} cached=${cachedQuestions.size} bank=${offlineQuestions.size} " +
                    "cachedSource=${cachedDeck?.source}"
            )

            if (questions.size < 3) {
                _uiState.update {
                    it.copy(
                        isGeneratingQuestions = false,
                        statusBannerMessage = offlineDeck?.message?.takeIf { m -> m.isNotBlank() }
                            ?: "الأسئلة مش جاهزة دلوقتي — جرّب تاني بعد شوية أو العب وضع الاختبار العادي."
                    )
                }
                return@launch
            }

            val sourceNote = if (useAi) {
                "أسئلة مولّدة بالذكاء الاصطناعي للوحدة دي."
            } else {
                "الأسئلة دي من البنك الجاهز — والجديدة بتتجهّز للجولة الجاية."
            }

            _uiState.update {
                it.copy(
                    isGeneratingQuestions = false,
                    unitId = unitId,
                    unitTitle = unit.title,
                    unitSubjectTitle = unit.subjectTitle,
                    unitGradeTitle = unit.gradeTitle,
                    stageIndex = stageIndex,
                    unitPathVisible = false,
                    questionSourceNote = sourceNote,
                    statusBannerMessage = sourceNote,
                    activeRunStageNumber = stageIndex,
                    activeRunSessionId = it.activeRunSessionId + 1,
                    activeRunQuestions = questions,
                    activeRunFromUnit = true
                )
            }

            // ٣) توليد في الخلفية للجولة الجاية — من غير ما نوقف اللاعب.
            launch(Dispatchers.IO) {
                val aiDeck = withTimeoutOrNull(AI_DECK_TIMEOUT_MS) {
                    runCatching { questionService.deckFor(unit, kind) }.getOrNull()
                }
                android.util.Log.i(
                    "GamesQuestions",
                    "startUnitStage prefetch unit=${unit.unitId} stage=$stageIndex source=${aiDeck?.source} items=${aiDeck?.items?.size ?: 0}"
                )
                if ((aiDeck?.items?.size ?: 0) < 3) {
                    val gradeDeck = withTimeoutOrNull(AI_DECK_TIMEOUT_MS) {
                        runCatching {
                            gradeSubjectQuestions.deckFor(
                                grade = CurriculumGameBridge.gradeOf(unit.gradeId),
                                subject = CurriculumGameBridge.subjectOf(unit.subjectId),
                                topic = unit.title,
                                count = 12
                            )
                        }.getOrNull()
                    }
                    android.util.Log.i(
                        "GamesQuestions",
                        "startUnitStage صف+مادة unit=${unit.unitId} source=${gradeDeck?.source} items=${gradeDeck?.items?.size ?: 0}"
                    )
                }
            }
        }
    }

    /** توليد مسبق للكيس أول ما مسار الوحدة يفتح، عشان أول «العب» يلاقي أسئلة جاهزة. */
    fun prefetchUnitDeck(unitId: String?) {
        val id = unitId?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val unit = curriculumRepository.unitById(id) ?: return@launch
            val deck = withTimeoutOrNull(AI_DECK_TIMEOUT_MS) {
                runCatching { questionService.deckFor(unit, StageKind.forIndex(0)) }.getOrNull()
            }
            android.util.Log.i(
                "GamesQuestions",
                "prefetchUnitDeck unit=${unit.unitId} source=${deck?.source} items=${deck?.items?.size ?: 0}"
            )
        }
    }

    fun markQuestionAsked(prompt: String) {
        if (askedPromptHistory.size > 120) askedPromptHistory.clear()
        askedPromptHistory.add(prompt)
    }

    private fun buildRunQuestionDeck(raw: List<GameQuestion>, standardGatesCount: Int): List<GameQuestion> {
        val shuffledRaw = raw.map { HighSchoolCurriculumBank.shuffleQuestionOptions(it) }
        val normal = shuffledRaw.filterNot { it.isBossQuestion }.shuffled()
        val boss = shuffledRaw.filter { it.isBossQuestion }.shuffled()
        val fallbackNormal = if (normal.isEmpty()) shuffledRaw else normal
        val combined = mutableListOf<GameQuestion>()
        while (combined.size < standardGatesCount && fallbackNormal.isNotEmpty()) {
            combined.addAll(fallbackNormal.map { HighSchoolCurriculumBank.shuffleQuestionOptions(it) })
        }
        val firstStandard = combined.take(standardGatesCount)
        val bossQuestion = boss.firstOrNull()
            ?: fallbackNormal.lastOrNull()?.copy(isBossQuestion = true)
        return buildList {
            addAll(firstStandard)
            if (bossQuestion != null) add(HighSchoolCurriculumBank.shuffleQuestionOptions(bossQuestion))
            addAll(fallbackNormal.shuffled().map { HighSchoolCurriculumBank.shuffleQuestionOptions(it) })
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment?.substringAfterLast('/')
        }
    }
}
