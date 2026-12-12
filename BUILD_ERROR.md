# Release build failure report

Commit: 87179f094638124986d40a8f27590f64e5432d0e

```
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/chess/ChessPieceRenderer.kt:51:43 Cannot infer type for this parameter. Specify it explicitly.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/chess/ChessPieceRenderer.kt:52:9 Cannot infer type for this parameter. Specify it explicitly.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/chess/ChessPieceRenderer.kt:52:9 Not enough information to infer type argument for 'R'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/chess/ChessPieceRenderer.kt:53:44 Cannot infer type for this parameter. Specify it explicitly.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/chess/ChessPieceRenderer.kt:53:44 Not enough information to infer type argument for 'R'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/chess/ChessPieceRenderer.kt:55:22 Cannot infer type for this parameter. Specify it explicitly.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/chess/ChessPieceRenderer.kt:55:22 Not enough information to infer type argument for 'R'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/chess/ChessPieceRenderer.kt:55:55 Unresolved reference 'asImageBitmap'.
e: file:///home/runner/work/rafeeq-altalibv-app/rafeeq-altalibv-app/app/src/main/java/com/example/ui/screens/chess/ChessPieceRenderer.kt:61:22 Argument type mismatch: actual type is 'Any', but 'ImageBitmap' was expected.
> Task :app:compileReleaseKotlin FAILED
* What went wrong:
Execution failed for task ':app:compileReleaseKotlin'.
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileReleaseKotlin'.
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
```
