# Build failure report

Commit: 3fc68cfff2ba14d26ca048f3b8e687d553454856

```
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/MainActivity.kt:711:9 Unresolved reference 'SplashScreen'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/MainActivity.kt:722:9 Unresolved reference 'AdminLockdownScreen'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/MainActivity.kt:724:31 Cannot infer type for this parameter. Specify it explicitly.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/auth/LoginMethodsScreen.kt:55:23 Unresolved reference 'rememberSaveable'.
> Task :app:compileDebugKotlin FAILED
* What went wrong:
Execution failed for task ':app:compileDebugKotlin'.
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileDebugKotlin'.
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
```
