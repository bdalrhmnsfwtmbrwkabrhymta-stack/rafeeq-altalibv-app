# Release build failure report

Commit: 4c99acdac1f3f7ae17f75f45af83a50774dd8ec5

```
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/chess/ChessPieceRenderer.kt:57:81 Unresolved reference 'asImageBitmap'.
> Task :app:compileReleaseKotlin FAILED
* What went wrong:
Execution failed for task ':app:compileReleaseKotlin'.
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileReleaseKotlin'.
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
```
