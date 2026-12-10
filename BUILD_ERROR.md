# Build failure report

Commit: a8b64691f082503b2cd88ad7205cac760fb1ae5d

```
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:114:29 Unresolved reference 'EnglishCurriculumRepository'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:964:20 Cannot infer type for this parameter. Specify it explicitly.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:964:42 Unresolved reference 'EnglishCurriculumRepository'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1006:36 Function invocation 'size(...)' expected.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1024:44 Unresolved reference 'frontText'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1031:48 Unresolved reference 'mistakeCount'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1037:33 Unresolved reference 'arabicExplanation'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1040:44 Unresolved reference 'arabicExplanation'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1045:33 Unresolved reference 'userSpeechLog'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1048:69 Unresolved reference 'userSpeechLog'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1056:68 Unresolved reference 'frontText'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1065:33 Unresolved reference 'EnglishCurriculumRepository'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1065:92 Unresolved reference 'id'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1124:31 Argument type mismatch: actual type is 'List<Pair<String, Boolean>>', but 'List<Pair<Boolean, String>>' was expected.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1220:61 Unresolved reference. None of the following candidates is applicable because of a receiver type mismatch:
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:2004:25 Unresolved reference 'EnglishCurriculumRepository'.
> Task :app:compileDebugKotlin FAILED
* What went wrong:
Execution failed for task ':app:compileDebugKotlin'.
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileDebugKotlin'.
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
```
