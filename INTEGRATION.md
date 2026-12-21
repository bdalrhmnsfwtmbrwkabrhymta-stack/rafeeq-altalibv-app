# دمج: أسئلة الألعاب من نطاق الوحدة (المرحلة أ)

الحزمة دي **إضافية بالكامل**: مفيش ملف موجود اتعدّل. اللي محتاج تعديل ملفين موجودين مكتوب تحت
بالمكان بالظبط.

## ١) الملفات

```
app/src/main/java/com/app/games/curriculum/
  CurriculumModels.kt          نماذج خريطة المنهج (Moshi)
  CurriculumRepository.kt      تحميل map.json + نطاقات الوحدات من assets
  UnitScope.kt                 نموذج نطاق الوحدة + مراجعه (voc:/rule:/fact:/obj:)
  GradeBands.kt                قواعد الصف (طول السؤال/الاختيار + مزيج الصعوبة)
  StageKind.kt                 مراحل الوحدة الستة (مفردات/قواعد/قراءة/تحدي/مراجعة/زعيم)
  PackModels.kt                نماذج الأسئلة والردود
  QuestionPromptBuilder.kt     بناء أوامر التوليد والتحقق (دوال نقية)
  QuestionPackGenerator.kt     توليد + تحليل JSON
  QuestionVerifier.kt          مدقق مستقل + دمج
  DeterministicQc.kt           الفحص الحتمي (بدون AI)
  QuestionPackStore.kt         تخزين محلي + منع التكرار
  UnitQuestionService.kt       التنسيق: مخزون ← توليد ← تحقق ← فحص ← تخزين
  LlmClient.kt                 واجهة على FirebaseAiLogicClient
  CurriculumGameBridge.kt      تحويل لـ GameQuestion
app/src/main/assets/curriculum/map.json
app/src/main/assets/curriculum/units/*.json
app/src/test/java/com/app/games/curriculum/*.kt     (٥ ملفات اختبار)
tools/build_curriculum.py      بناء الخريطة والنطاقات من كتب الوزارة (CI)
tools/qa_games.py              اختبار جودة التوليد لكل صف
tools/curriculum/books_index.json   ١٥١ كتاب رسمي (صف/ترم/مادة/رابط)
docs/adr/0005-curriculum-grounded-games.md
docs/curriculum-coverage.md   حالة كل كتاب في الفحص المبدئي (معاينات) — يوضح اللي محتاج نص كامل في CI
```

## ٢) جرادل

مفيش اعتماديات جديدة: Moshi + KSP موجودين، وJUnit/Robolectric موجودين للاختبارات.

## ٣) تعديل `GamesHubViewModel.kt`

```kotlin
// أعلى الكلاس
private val curriculumRepository = CurriculumRepository(application)
private val questionStore = QuestionPackStore(application)
private val questionService = UnitQuestionService(curriculumRepository, questionStore)

// في GamesHubUiState أضف
val gradeId: String = "sec3",
val subjectId: String = "PHYSICS",
val unitId: String? = null,
val unitTitle: String = "",
val stageIndex: Int = 1

// بدل الاعتماد على selectedChapter:
fun loadCurriculum(gradeId: String, subjectId: String) {
    _uiState.update { it.copy(gradeId = gradeId, subjectId = subjectId,
        unitId = curriculumRepository.units(gradeId, subjectId).firstOrNull()?.unitId) }
}

fun startUnitStage(unitId: String, stageIndex: Int) {
    val unit = curriculumRepository.unitById(unitId) ?: return
    viewModelScope.launch {
        _uiState.update { it.copy(isGeneratingQuestions = true, showPreGameSetupDialog = false) }
        val deck = questionService.deckFor(unit, StageKind.forIndex(stageIndex))
        val questions = CurriculumGameBridge.toGameQuestions(deck.items, unit, StageKind.forIndex(stageIndex))
        if (questions.size < 3) {
            _uiState.update { it.copy(isGeneratingQuestions = false,
                statusBannerMessage = deck.message.ifBlank { "الأسئلة مش جاهزة، جرّب تاني." }) }
            return@launch
        }
        questionService.markPlayed(unit, deck.items)
        _uiState.update {
            it.copy(isGeneratingQuestions = false, unitId = unitId, stageIndex = stageIndex,
                activeRunStageNumber = stageIndex, activeRunSessionId = it.activeRunSessionId + 1,
                activeRunQuestions = questions)
        }
    }
}
```

`startStage()` و`generateAiQuestionsAndStartStage()` الحاليين يفضلوا كـfallback للمراحل القديمة
(٢٠ مرحلة) لحد ما شاشة المسار تتغير في المرحلة ب.

## ٤) تعديل `GamesCenterScreen.kt`

- في `PreGameCurriculumAiSetupDialog`: بدل شرائح «الفصل الأول/الثاني» اعرض وحدات حقيقية:
  `curriculumRepository.units(gradeId, subjectId).map { it.title }`.
- في `StageProgressionMapTab`: اعرض مسار الوحدة (٦ عقد) بدل ٢٠ مرحلة عامة، وكل عقدة تنادي
  `startUnitStage(unitId, stageIndex)`.
- أي مادة مالهاش كتب في `map.json` متظهرش في القايمة (المواد الفاضية تتشال).

## ٥) CI

في `.github/workflows/build-apk.yml` قبل خطوة `assembleDebug`:

```yaml
- name: Build curriculum assets
  run: |
    sudo apt-get update && sudo apt-get install -y poppler-utils
    python3 tools/build_curriculum.py --out app/src/main/assets/curriculum
  env:
    GEMINI_API_KEY: ${{ secrets.GEMINI_API_KEY }}   # اختياري: --enrich
```

مع `actions/cache` على `.curriculum_cache` عشان ما ينزّلش ١٥١ كتاب كل بناء.
`build_curriculum.py` بيحل محل `map.json` وملفات `units/` ببيانات مستخرجة من الكتاب الكامل،
فالملفات المشحونة هنا seed (مفردات إنجليزي أول إعدادي من جدول Scope and Sequence الرسمي).

## ٦) الاختبار

```bash
./gradlew test --tests "com.app.games.curriculum.*"
python3 tools/qa_games.py --dry-run --map app/src/main/assets/curriculum/map.json   # فحص الربط
GEMINI_API_KEY=... python3 tools/qa_games.py --min-pass 0.95                        # فحص الجودة
```

## ٧) المعروف والناقص

- **مثبت محليًا**: بناء الأوامر لكل صف، الفحص الحتمي، دمج المدقق، تحليل JSON، خريطة ١٥١ كتاب،
  استخراج وحدات ٥٣ وحدة، QA dry-run بيمشي على الصفوف الستة.
- **غير مثبت**: التوليد الفعلي بـGemini (محتاج مفتاح/CI)، تشغيل Kotlin tests (محتاج Gradle)،
  وتغطية الوحدات لكل مادة (مستخرجة حاليًا لبعض الكتب فقط — الباقي `unitsSource: pending`
  ويتحل في CI بالنص الكامل).
- **محتاج قرار مستخدم**: موافقة الموك أب قبل تغيير شاشة المسار (المرحلة ب).

---

# المرحلة ب: مسار الوحدات + النجوم + كارت فهيم

## ١) ملفات جديدة (إضافية)

```
app/src/main/java/com/app/games/curriculum/
  UnitProgress.kt         نجوم المرحلة + إتقان المهارة + أفضل نتيجة (منطق نقي)
  UnitProgressStore.kt    تخزين تقدم كل وحدة في filesDir/curriculum_progress
  UnitPathScreen.kt       شاشة مسار الوحدة (٦ مراحل، نجوم، قفل، حلقة إتقان، CTA)
  FahimGameCard.kt        نموذج كارت اللعبة في الشات
  FahimGameCardView.kt    عرض الكارت
app/src/test/java/com/app/games/curriculum/UnitProgressTest.kt
tools/kt_syntax_check.py  فحص بنيوي سريع لكل ملفات Kotlin
```

## ٢) ربط الشاشة

```kotlin
// في GamesHubViewModel
private val progressStore = UnitProgressStore(application)

val progress: StateFlow<UnitProgress> = uiState
    .map { progressStore.load(it.unitId ?: "") }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UnitProgress(""))

// بعد انتهاء الجولة (نفس مكان finishRunAndPersist)
progressStore.recordRun(
    unitId = unit.unitId,
    stageIndex = stageIndex,
    victory = summary.victory,
    correct = summary.correctAnswers,
    wrong = summary.wrongAnswers,
    score = summary.score
)
```

```kotlin
// في الـnavigation: مسار جديد
composable("unit_path/{unitId}") { entry ->
    val unitId = entry.arguments?.getString("unitId").orEmpty()
    val unit = curriculumRepository.unitById(unitId)
    val progress by viewModel.progress.collectAsState()
    UnitPathScreen(
        unitTitle = unit?.title.orEmpty(),
        subjectTitle = unit?.subjectTitle.orEmpty(),
        gradeTitle = unit?.gradeTitle.orEmpty(),
        progress = progress,
        isPreparing = uiState.isGeneratingQuestions,
        preparingMessage = uiState.statusBannerMessage,
        onPlayStage = { stage -> viewModel.startUnitStage(unitId, stage) },
        onBack = { navController.popBackStack() }
    )
}
```

## ٣) كارت اللعبة في فهيم

```kotlin
// في FahimChatMessage أضف حقل واحد
val gameCard: FahimGameCard? = null

// في FahimAiService: لما الطلب يكون «عايز ألعب» رجّع كارت جاهز بدل نص
// (بيتبني من CurriculumRepository: أضعف وحدة أو وحدة خطة النهاردة)
FahimChatMessage(isUser = false, text = "تمام! جهزتلك جولة 👇", gameCard = card)

// في AiScreen جوه رسم رسالة فهيم
message.gameCard?.let { card ->
    FahimGameCardView(
        card = card,
        onStart = { onOpenUnitPath(card.unitId, card.nextStageIndex) },
        onOtherUnit = { onPickUnit() }
    )
}
```

## ٤) الجرافيك الواقعي

الخطة التفصيلية في `docs/graphics-realism.md`. المحرك الحالي `RunnerWorld3DRenderer` رسم إسقاطي
على Canvas (مش OpenGL)، فرفع الجودة بيتم بأربع حزم: سماء متدرجة + ضباب مسافي، ظلال تلامس،
لمعة/انعكاس على البوابات والعوائق، وتفاصيل سطح المسار. كلها إعدادات بصرية داخل نفس المحرك،
بدون محرك جديد وبدون تغيير منطق اللعب.
