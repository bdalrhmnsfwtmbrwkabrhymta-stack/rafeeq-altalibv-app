# Build failure report

Commit: 5e0af5cce21027c6d736bfe5263cb7c4246c0cf0

```
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/RecoveredScreens.kt:110:5 Functions which invoke @Composable functions must be marked with the @Composable annotation
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/RecoveredScreens.kt:114:29 @Composable invocations can only happen from the context of a @Composable function
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/RecoveredScreens.kt:115:23 @Composable invocations can only happen from the context of a @Composable function
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/RecoveredScreens.kt:116:21 @Composable invocations can only happen from the context of a @Composable function
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/RecoveredScreens.kt:117:32 @Composable invocations can only happen from the context of a @Composable function
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/RecoveredScreens.kt:119:5 @Composable invocations can only happen from the context of a @Composable function
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/RecoveredScreens.kt:121:31 @Composable invocations can only happen from the context of a @Composable function
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/RecoveredScreens.kt:192:9 @Composable invocations can only happen from the context of a @Composable function
> Task :app:compileDebugKotlin FAILED
* What went wrong:
Execution failed for task ':app:compileDebugKotlin'.
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileDebugKotlin'.
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
```
