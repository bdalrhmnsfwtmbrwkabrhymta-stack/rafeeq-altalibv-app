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
