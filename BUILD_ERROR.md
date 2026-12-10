# Build failure report

Commit: d631cab2386055ebafec880dc08e02fae00a1083

```
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/AppDiagnosticsScreen.kt:204:33 Unresolved reference 'Firebase'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1855:23 No value passed for parameter 'onResult'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/EnglishLearningDashboardScreen.kt:1855:70 Assignment type mismatch: actual type is 'List<String>', but 'String?' was expected.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/english/EnglishInteractiveLessonScreen.kt:88:18 No value passed for parameter 'onResult'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/english/EnglishInteractiveLessonScreen.kt:89:32 Assignment type mismatch: actual type is 'List<String>', but 'String' was expected.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/english/EnglishInteractiveLessonScreen.kt:90:71 Argument type mismatch: actual type is 'List<String>', but 'String' was expected.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/english/EnglishInteractiveLessonScreen.kt:97:33 Argument type mismatch: actual type is 'List<String>', but 'String' was expected.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/english/EnglishModuleScreens.kt:566:18 No value passed for parameter 'onResult'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/english/EnglishModuleScreens.kt:566:60 Assignment type mismatch: actual type is 'List<String>', but 'String?' was expected.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/english/EnglishReviewDueScreen.kt:60:18 No value passed for parameter 'onResult'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/english/EnglishReviewDueScreen.kt:61:69 Argument type mismatch: actual type is 'List<String>', but 'String' was expected.
> Task :app:compileDebugKotlin FAILED
* What went wrong:
Execution failed for task ':app:compileDebugKotlin'.
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileDebugKotlin'.
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
```
