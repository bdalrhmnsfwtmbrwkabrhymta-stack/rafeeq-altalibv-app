# Zajil engine, vendored

Source: https://github.com/motalim-ai/zajil-download-manager (GPL-3.0, copied verbatim).
The owner's decision on 11 Dec 2026: take their code, he is not shipping to a store, and the
GPL headers stay intact in every file. `LICENSE-ZAJIL-GPL-3.0.txt` is their license, kept here.

Why it is here: our own path uses io.github.junkfood02.youtubedl-android 0.18.1, whose
`YoutubeDL.init()` is the only thing that produces the failure message the user sees, and it
fails on his device before any download starts. Their engine calls yt-dlp directly, runs the
JavaScript runtime behind its own wrapper (`zajil-jsbox`), and verifies every tool before use.

What is vendored
- `zajil-core` — yt-dlp argument construction, the video runner, download/resume, file handling.
- `zajil-platform` — process handling and the sandbox the JS runtime runs in.
- `zajil-jsbox` — the wrapper yt-dlp is given as `--js-runtimes quickjs:<this program>`.
- `zajil-android` — their UniFFI surface for the Android app.

Not vendored yet: `zajil-grab`, `zajil-host`, `zajil-cli`, `zajil-i18n`, `zajil-testserver`.
They are not needed for a first bridge and would only add build time.

Bridge plan (nothing wired into the app build yet)
1. Build `zajil-android` for `aarch64-linux-android` and `armv7-linux-androideabi` with
   `cargo-ndk`, producing the UniFFI shared library.
2. Add the generated Kotlin bindings under `app/src/main/java/.../zajilbridge/`.
3. Implement one call behind our existing downloader interface: resolve + download a YouTube URL
   to a file, reporting progress through our existing callback.
4. Keep TikTok, Facebook, Instagram and Pinterest on our current resolver gateways; their engine
   does not cover those.
5. Ship the QuickJS-NG binary they use as a real executable in `jniLibs`, which is the piece our
   own path has never managed to run.

Deliberately not done: no Gradle wiring, no app code changes, no CI changes. This branch is a
staging ground; the integration gets its own reviewed change.

## The Kotlin call sites that would change

Everything that touches yt-dlp today, with what happens to it:

1. `app/src/main/java/com/example/download/core/resolver/AndroidResolverGateways.kt:57-100`
   `AndroidYtDlpGateway.ensureInitialized()` — the library init that produces the failure message
   the user sees. This is the first thing to replace: their engine has no separate init step and
   verifies tools on use instead.
2. `.../AndroidResolverGateways.kt:184-260` — the GitHub release updater (HEAD on
   `/releases/latest`, then the asset and `SHA2-256SUMS`). Replaced by their `zajil-core` tool
   installer, which pins a checksum and keeps only the verified file.
3. `.../AndroidResolverGateways.kt:425-460` — the resolver's `YoutubeDLRequest` builder, the
   `--dump-single-json` call that extracts formats. Becomes one call into their video runner.
4. `app/src/main/java/com/example/download/engine/YtDlpRunner.kt:25-140` — the download runner,
   its argument set and its stall watchdog. Their `VideoRunner` covers the run, progress and stop;
   our watchdog can stay in front of it.
5. `app/src/main/java/com/hawas/study/rafid/worker/RafidDownloadExecutor.kt:780-900` — the rafid
   HLS/DASH path, argument construction and `buildYtDlpStallError`. Same replacement as (4).
6. `app/src/main/java/com/example/download/core/media/MediaMergeEngine.kt:100-160` — where we
   resolve `libqjs.so` and decide whether to hand yt-dlp a runtime. Their `zajil-jsbox` replaces
   this entirely: it is a real executable that wraps QuickJS-NG, so there is no library-folder
   question at all.
7. `app/src/main/java/com/example/download/core/media/EngineDiagnostics.kt` — stays. It reports
   whichever engine is in use, which is what makes the next failure readable.

What does not change: `LinkExtractor`, `UniversalMediaExtractor`'s non-YouTube branches, the
TikTok/Facebook/Instagram/Pinterest adapters, the Room queue, the WorkManager wiring, and every
screen. The bridge sits behind the same callback shape we already pass around.
