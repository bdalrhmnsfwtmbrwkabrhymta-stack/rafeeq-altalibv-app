# Release build failure report

Commit: 94391edd41933362d09823345718cc79f9c16642

```
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/app/games/GamesCenterScreen.kt:416:1 This annotation is not repeatable.
> Task :app:compileReleaseKotlin FAILED
* What went wrong:
Execution failed for task ':app:compileReleaseKotlin'.
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileReleaseKotlin'.
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
```
