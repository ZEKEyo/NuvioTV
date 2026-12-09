# Sift handoff (read this first)

Context for any developer or AI agent picking up Sift. Last updated 2026-12-09.

Sift is an unofficial fork of Nuvio. It adds family-friendly viewing to Nuvio.
- **This repo (`ZEKEyo/NuvioTV-Sift`, branch `dev`)** is the Android TV app and the hub for every platform.
- **`ZEKEyo/NuvioMobile-Sift`, branch `cmp-rewrite`,** is the iPhone app. See its own `HANDOFF.md`.

## Flagship features
1. **Profanity filter.** Censors subtitle text and mutes swears in the audio, with word-exact muting from on-device speech recognition. Shipped on Android TV.
2. **Dubtitles.** Finds the English subtitle file that matches the English *dub* audio, not the original-language script. Early, shipped on Android TV.
3. **Nudity and sex scene skipping.** Planned, not started.

## Working rules (from the owner)
- **Batch, then push.** Keep fixes batched into one build locally. Commit and push only when the owner says "push".
- **Always keep `HANDOFF.md` updated in GitHub** whenever state, rules, or priorities change.
- **Docs need no build.** README and docs-only commits are pushed with `[skip ci]` in the message.
- **Every push to `dev` without `[skip ci]` builds a release.**
- **Don't say "CleanStream" or "Clean Stream" anywhere.** That was the old name. The GitHub repo description still says Clean Stream, and the owner has to change it by hand.
- **Testing is done by the owner** on an Android TV box and an iPhone 17 Pro. The owner saves player logs and shares them; read them to diagnose issues.
- ADB over the owner's computer link with scrcpy has been used for testing on the box. Ask before using it.
- The owner prefers plain language and short answers.

## Repo layout (Sift-specific parts)
**Profanity filter engine:** `app/src/main/java/com/nuvio/tv/ui/screens/player/sift/`
- Matching and cleanup: `SiftEngine`, `ProfanityMatcher`, `CleanCue`.
- Muting: `MuteSchedule`, `PcmMuter`, `MuteBufferRouter`, `SiftAudio`.
- Word timing: `WordLocator`, `HeardWord`, `SpeechBursts`, `EdgeSnapper`.

**Speech and timing (sherpa-onnx speech model, VAD, subtitle-to-audio alignment):** `ui/screens/player/audiosync/`.
- `AudioSubtitleSyncController.kt` drives scoring, embedded tracks, the progress meter and switching.
- `AudioSyncFallback.kt` holds `listenForDubtitles`.

**Dubtitles:** `ui/screens/player/dubtitle/`
- `DubtitleScorer.java` does offset voting and is unit tested.
- `DubtitleStatus.kt` holds scores, progress and the hunting flag.
- `DubtitleMemory.kt` remembers the pick per episode.
- `AutoDubtitle.kt` builds live captions from what the speech model heard.
- `DubtitleMeter.kt` is the small on-player meter.
- Raw ASS/SRT/VTT text for built-in tracks comes from `autosync/AutoSyncExtractorsFactory.kt`. `EmbeddedSubtitleCueStore` stores it.

**Source ordering:**
- `ui/screens/stream/SourceEpisodeMatcher.java` floats only the correct show and episode. It is unit tested.
- `StreamProviderGrouping.kt` holds `siftDubScore` (prefers "dual audio" and dub sources for anime) and floats the last used source.

**Last used (source and subtitle, carried episode to episode):** `core/sift/LastUsedMatcher.java` and `SiftLastUsed.kt` (SharedPreferences).

**UI and settings:**
- `SubtitleSelectionOverlay.kt` shows match %, "Last used", live labels and the progress line.
- `PlayerRuntimeControllerSift.kt` handles head start, version logging and `selectAutoDubtitle`.
- Settings live in `PlayerSettingsDataStore`, `PlaybackSettingsViewModel` and `PlaybackSubtitleSettings`: `siftDubtitles`, `siftDubtitleAutoSwitch`, `siftHeadStart`, `siftPreferDubSources`, `siftLastUsed`, and a double-check setting (off by default, which warns that it adds buffering on every seek).

**About screen:** shows the Nuvio fork version plus the Sift build and commit (`SIFT_BUILD` and `SIFT_COMMIT` buildConfigFields).

**Tests:** `app/src/test/java/com/nuvio/tv/...`. They cover `dubtitle/DubtitleScorerTest`, `core/sift/LastUsedMatcherTest`, `FilenameEpisodeMatcherTest`, `ServerMatcherTest` and the `audiosync/` tests.

**Sift addon (Stremio-style subtitle addon, Vercel project `sift-nuvio`):** `sift-addon/`
- `lib/home.js` is the site front page at https://sift-nuvio.vercel.app/, with a Get Sift table for every platform.
- `/configure` is the configure page.
- `lib/addon.js` maps Kitsu ids to IMDb through anime-kitsu.strem.fun.
- `lib/profanity.js` and `lib/clean.js` clean the subtitles.
- To deploy, use the Vercel MCP `create_deployment` with inline files. Changed files must be sent inline.

## CI and builds
- **Workflow:** `.github/workflows/sift-build.yml`, which runs on push to `dev` unless the message has `[skip ci]`.
- **Main APK:** the **full** flavor (`:app:assembleFullRelease`, lint and sentry tasks skipped), published as `nuvio-sift.apk`. A sed in the workflow sets the full flavor's `applicationId = "com.nuvio.app"` (installs as `com.nuvio.app.sift`) and `GITHUB_REPO` to NuvioTV-Sift.
- **Backup APK:** after the main release, the Play Store flavor builds as `playstore-backup-nuvio-sift.apk`. That step is continue-on-error, and the two editions build one after the other because both at once ran out of memory.
- **Releases:** tagged `sift-N`. Obtainium users get `nuvio-sift.apk`.
- **Session limits seen from Claude sessions:**
  - GitHub REST works. GraphQL (`gh release list` and similar) is blocked, so use `gh api repos/...`.
  - Repo settings writes and release edits were refused.

## Current state (2026-12-09)
- **Android TV: `sift-18` is the latest release** (built and succeeded on `dev`; nothing unpushed). Since `sift-17` it added:
  - Repo cleanup: removed tracked Kotlin compiler crash logs (`.kotlin/errors/*`) and stray compiled `org/libtorrent4j/swig/byte_vector.class`; added `*.class` to `.gitignore`.
  - Sift audio & engine speedups: lock-free zero-alloc `MuteSchedule` (`volatile long[]` binary search on the audio thread), cached `ProfanityMatcher.standard()` singleton, and sorted early-exit scans in `SiftEngine`.
- **iPhone: `ios-sift-6` is building/latest on `cmp-rewrite`** in `NuvioMobile-Sift` (`ios-sift-5` failed on a missing Kotlin/Native import `platform.Foundation.firstMatchInString`, fixed in `ios-sift-6`). Since `ios-sift-4` it added:
  - Native iOS `NSRegularExpression` fix for the stream badge stack-overflow crash + fast whitespace normalization.
  - **iPhone Sift step 1:** Remove Profanity setting (Settings + in-player panel), pre-censored addon subtitles, and line-by-line censored embedded subtitles (including ASS/SSA).
  - Target bundle IDs fixed in `project.pbxproj` (`com.nuvio.app.sift$(TEAM_ID)`), plus SwiftPM & native dependency caching in CI.
  - SideStore source: https://github.com/ZEKEyo/NuvioMobile-Sift/releases/latest/download/sidestore.json.
- **The README** is the hub: flagship features, a Get Sift table (Android TV, iPhone test builds, Apple TV planned, addon), extra features and a planned list.

## Next priorities, in order
1. **Test `ios-sift-6` on iPhone:** verify playback and Remove Profanity censoring (addon + embedded subtitles), and fix anything found.
2. **iPhone Sift, step 2:** muting. Whole-line first, then word-exact using the English speech model already in NuvioMobile's iOS `audiosync`.
3. **iPhone Sift, step 3:** dubtitles and Last used.
4. **Deeper cleanup & optimization pass** across both `NuvioTV-Sift` and `NuvioMobile-Sift`.
5. **Optional:** mirror iPhone releases to this repo's releases page. This needs a PAT secret from the owner, with a walkthrough when asked.

## Paused (don't start unless the owner asks)
- **Porting Nuvio Arc features into the current Sift.** The owner chose to port them rather than rebase on Arc. The list:
  - Audio fallback to in-app decoding.
  - A memory-sized buffer.
  - Amlogic decoder fixes.
  - Dead-link skip.
  - Auto speed-up.
  - Device assessment.
  - Seek thumbnails, including thumbnails from a second copy.

  These are why Arc runs well on weak boxes.
- **Scene skipping** (flagship feature 3).
- **Apple TV.** The owner has no Apple TV to test on.
- **Dual subtitles, and playback work for budget boxes.**
