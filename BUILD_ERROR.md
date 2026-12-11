# Build failure report

Commit: 6528f90b7f78a673945591bed60bc842e9eaad3f

```
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/hawas/study/rafid/worker/RafidDownloadExecutor.kt:1062:80 Unresolved reference 'appContext'.
> Task :app:compileDebugKotlin FAILED
* What went wrong:
Execution failed for task ':app:compileDebugKotlin'.
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileDebugKotlin'.
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
```
