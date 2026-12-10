<div align="center">

  <img src="assets/brand/nuvio-sift.png" alt="Nuvio Sift" width="480" />

  <p>
    <a href="https://nuvio.tv">Nuvio</a> with a built-in family profanity filter and Dubtitles, for Android TV / Google TV and iPhone — by <strong>ZEKEyo</strong>.
    <br />
    It censors profanity in any subtitle and mutes only the profanity word in the audio, so you can watch with family,
    <br />
    and finds the English subtitles that match what a dub actually says.
  </p>

  **[Profanity filter](#1-profanity-filter) · [Dubtitles](#2-dubtitles-early-in-progress) · [Scene skipping (planned)](#3-scene-skipping-planned) · [Extras](#extra-features)**

  [Get Sift](#get-sift) · [Sift website](https://sift-nuvio.vercel.app) · [Sift subtitles addon](https://sift-nuvio.vercel.app/configure) · [Original Nuvio](https://nuvio.tv)

</div>

> This is an unofficial community fork. It is not made or supported by the Nuvio team. Please report problems with Sift here, not to Nuvio.

## Get Sift

This page is the home of Sift on every platform. Each app is built from its own fork of the official Nuvio app, so it can keep taking Nuvio's updates.

| Platform | Status | Download | Updates | Code |
|---|---|---|---|---|
| **Android TV / Google TV** | Available | [`nuvio-sift.apk`](https://github.com/ZEKEyo/NuvioTV-Sift/releases/latest) ([install guide](#install)) | [Obtainium](#1-install-the-app) | this repository |
| **iPhone / iPad** | Available (full feature parity) | [`nuvio-sift.ipa`](https://github.com/ZEKEyo/NuvioMobile-Sift/releases/latest), sideload with LiveContainer, SideStore, AltStore or Sideloadly | SideStore / AltStore source: `https://github.com/ZEKEyo/NuvioMobile-Sift/releases/latest/download/sidestore.json` | [NuvioMobile-Sift](https://github.com/ZEKEyo/NuvioMobile-Sift) |
| **Apple TV** | Planned (looking for a tester with an Apple TV) | | | |
| **Any Nuvio app or Stremio** | Available | [Sift subtitles addon](#optional-the-sift-subtitles-addon): censored subtitles, no muting | Automatic | [`sift-addon/`](./sift-addon) |

## Flagship features

### 1. Profanity filter

- **Censors subtitles:** profanity in any subtitle (built-in tracks, addon subtitles, or the Sift addon) shows as `****`.
- **Mutes only the profanity word:** the app listens to the audio a few seconds ahead of playback, recognizes the speech on the TV itself, and silences just the word, with a short fade so there's no click.
- **Never lets profanity slip through:** if a word can't be placed exactly, the line around it is muted instead.
- **Catches profanity the subtitles leave out** (optional "listen to everything" mode), and works with subtitles turned off.
- **Disable profanity filter for anime (optional):** turns off profanity censoring and muting on anime while keeping AudioSync and Dubtitles active.
- **Private:** speech recognition runs on your device. No audio leaves your device.

### 2. Dubtitles *(early, in progress)*

Watching an English dub, most English subtitles are translations of the original audio and don't match what's said. Sift finds the ones that do:

- **Scores every English subtitle** against the dub: from every subtitle addon you have, the subtitles built into the video file, and other sources' subtitles. The list shows *Dubtitle: matches 91%* / *Subtitle: matches 38%*, with the best match first and marked ★.
- **Switches and syncs on its own** when one matches 85%+ and clearly beats the subtitle showing (you can always pick another).
- **Fast start:** samples dialogue from across the episode right after you press play, tries subtitles named like your file first, and remembers each episode's result.
- **Shows its progress:** a small *Finding dubtitle… 40%* meter in the corner of the player, then *Dubtitle found* or *No dubtitle for this episode*.
- **Auto-generated dubtitle:** when nothing matches, subtitles written live from what the speech model hears (censored like any other).
- **Dub sources first for anime:** in the source list, Dual Audio / Dub releases of the episode you opened come first, captioned streaming web rips (Hulu, Funimation…) first of all, since they usually carry the dub's own captions inside. Other shows and episodes are never floated.

Still being tuned: how fast the first result arrives, and switching to a built-in dubtitle on its own. Planned: **dual subtitles**, e.g. the dubtitle together with a *Signs & Songs* track so on-screen Japanese text is still translated.

### 3. Scene skipping *(planned)*

Skip or black out nudity and sex scenes, with a Skip button, the dialogue you'd miss shown on screen, and optionally a short summary. Scene times from community skip files (MovieContentFilter, VideoSkip) and subtitle cues, optionally on-device visual detection.

## Extra features

- **Your account works:** sign in with your normal Nuvio account; your addons, history and sync come with you. It installs as a separate app, **Nuvio Sift**, next to official Nuvio.
- **Full Nuvio edition:** plugins, in-app trailers and in-app updates (from this fork's releases) are all there.
- **Version info** in **Settings → About**: the Nuvio version it's based on and the Sift build.
- **Subtitles per addon & wrong-episode filtering:** cap how many subtitles each addon lists per language (badge shows *25/50*), hide presumed-incorrect episode subtitles with a quick toggle, and float Sift subtitles to the top when profanity filtering is on.
- **Head start (optional):** after a seek, waits a few seconds so the filter has heard what's next.
- **Last used, episode to episode:** the release you played last for a show (same addon, release group and quality) and the subtitle you picked are listed first on the next episode, marked *★ Last used*, so every episode plays from the same source.
- *Planned:* playback tuning for big files on budget boxes (Onn 4K and similar).

## Install

You need an Android TV / Google TV device and, for the first install, a PC on the same Wi-Fi.

### 1. Install the app

**Easiest, with automatic updates (Obtainium):**
1. Install [Obtainium](https://github.com/ImranR98/Obtainium/releases) on your TV (`app-arm64-v8a-release.apk`; use `armeabi-v7a` if that fails). See "Installing an APK with adb" below.
2. In Obtainium, choose **Add App**, enter `https://github.com/ZEKEyo/NuvioTV-Sift`, then **Add** and **Install**.
3. New versions show up in Obtainium; select **Update** to install them.

**Or install the APK directly:** download `nuvio-sift.apk` from [the latest release](https://github.com/ZEKEyo/NuvioTV-Sift/releases/latest) and install it with adb (below).

Each release has two files: `nuvio-sift.apk` (the full edition, recommended) and `playstore-backup-nuvio-sift.apk` (the Play Store edition: no plugins, trailers open outside the app). They install over each other, keeping your settings.

### 2. Set it up
1. Open **Nuvio Sift** and sign in with the QR code (your Nuvio account), or continue without an account.
2. Go to **Settings → Playback → Subtitles** and turn on **Auto Sync Subtitles** and **Sync subtitles to audio**, then select **English speech model → Download** (about 74 MB, one time).
3. Go to **Settings → Nuvio Sift** and select **Use recommended settings**.
4. Optional, for the best results: add the [Sift subtitles addon](#optional-the-sift-subtitles-addon) and pick a **Sift** subtitle when you play something.

The **Remove Profanity** switch is also in the player's subtitle style panel.

## Settings added by Nuvio Sift

All Sift controls live in one unified **Settings → Nuvio Sift** tab divided into **Quick Setup**, **Profanity Filter**, **Dubtitles & Subtitles**, **Sources & Memory**, and **Diagnostics**. **Use recommended settings** sets them all to the recommended value at once.

<p><img src="assets/screenshots/sift-settings-1.png" width="49%" alt="Sift settings, part 1" /> <img src="assets/screenshots/sift-settings-2.png" width="49%" alt="Sift settings, part 2" /></p>

| Setting | What it does | Recommended | Load |
|---|---|---|---|
| **Remove Profanity** | Shows profanity in any subtitle as `****` and mutes it in the audio. On its own it mutes the whole subtitle line. | On | Light |
| **Listen to the audio** | Listens a few seconds ahead, on the TV itself, and mutes only the profanity word instead of the whole line. Needs the English speech model. | On | Moderate |
| **Listen to everything** | Transcribes all dialogue, so it also mutes profanity the subtitles leave out and works with subtitles turned off. | Off (on only if you need it) | **Heavy**: may stutter on 2 GB devices |
| **Listen for expected profanity** | Tells the speech model which profanity the subtitle says is coming, so shouted or noisy words are still caught. Applies from the next video. | On | Moderate (turn off if playback struggles) |
| **Play it safe in noisy scenes** | When a crowd or loud music hides exactly where profanity lands, mutes the whole short line so nothing slips through. Off: mutes a best guess, which keeps more words but can miss. | On | Light |
| **Double-check mutes** | Listens again to every muted spot with the mute applied: profanity that still comes through gets muted, and a neighbouring word that got cut off is kept. | Off | **Very heavy**: doubles the speech work; can fall behind in profanity-heavy films on 2–3 GB devices |
| **Give Sift a head start** | After you press play, skip or seek, waits up to 8 s so Sift has heard the next few lines and profanity right after a jump is caught. Adds that wait every time you move around. | Off | Light (but adds waiting) |
| **Disable profanity filter for anime** | Turns off profanity censoring and muting on anime while keeping AudioSync and Dubtitles active. | Optional | Light |
| **Find dubtitles** | With English audio, scores every English subtitle against what's said and labels them *Dubtitle: X%*. Needs the English speech model. | On | Moderate (first minute of a video) |
| **Only match dubtitles on anime** | Skips dubtitle hunting and the corner progress meter on live-action movies and non-anime shows. | On | Light |
| **Auto-switch to best dubtitle** | Switches to a subtitle that matches the dub at 85%+ and clearly beats the one showing, and fixes its timing. | On | Light |
| **Subtitles per addon** | How many subtitles each addon may list per language (1–10 or All), best first. Built-in, Sift, Last used, and matched dubtitles always show. | 3 | Light |
| **Show presumed incorrect subtitles** | Off by default: hides addon subtitles whose episode or season does not appear to match the playing episode. | Off | Light |
| **Prefer English dub sources for anime** | Lists the opened episode's Dual Audio / Dub sources first in the source list. Only changes the order. | On | Light |
| **Remember last used source and subtitle** | For each show, lists the release and subtitle you used last first on the next episode, marked *Last used*. | On | Light |
| **Copy Sift diagnostics** | Copies recent audio tracks, anime detection, dubtitle scores, and filter state to the clipboard. | — | None |

**Weaker devices** (2 GB of RAM or less): keep **Listen to everything** and **Double-check mutes** off. If playback still stutters, turn off **Listen for expected profanity**, then **Listen to the audio** (whole lines are muted instead).

**Large 4K files on Wi-Fi:** see [Known issues](#known-issues) for buffer settings that help.

## Installing an APK with adb
1. On the TV: **Settings → System → About**, select **Android TV OS build** 7 times. Then **Settings → System → Developer options**: turn on **USB debugging** (and **Wireless debugging** if it's there).
2. On your PC, download [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools), unzip it, and open a terminal in that folder.
3. Connect:
   - Newer Google TVs: **Developer options → Wireless debugging → Pair device with pairing code**, then run `adb pair IP:PORT` (enter the code), then `adb connect IP:PORT` using the port on the main Wireless debugging screen.
   - Older TVs: `adb connect TV-IP` and approve the prompt on the TV.
4. `adb install path/to/the-app.apk`

## Optional: the Sift subtitles addon

Works in **any** Nuvio app (including the official one, iPhone and desktop) and in Stremio. It gives you OpenSubtitles subtitles with the swears censored, and marks each swear so this app can mute it even without listening.

Open **https://sift-nuvio.vercel.app/configure**, choose your options, copy the URL, and add it in Nuvio under **Settings → Addons**. The addon's code is in [`sift-addon/`](./sift-addon).

## Make your own copy

Everything builds on GitHub; you don't need Android Studio.
1. **Fork** this repository.
2. In your fork, open **Actions** and enable workflows.
3. Push any change to `dev` (or open **Actions → Build Sift APK → Run workflow**). In about 25 minutes, the APK appears under **Releases** (the Play Store backup follows a few minutes later).
4. Point Obtainium at your fork's URL instead.

Notes:
- Builds are signed with the key in `.github/sift-signing.jks` so updates install over each other. It's public, which is fine for personal use. For your own fork, you can replace it with your own key (`keytool -genkeypair ...`) and update the passwords in `.github/workflows/sift-build.yml`.
- Sign-in uses Nuvio's official server with its public ("publishable") app key, like other Nuvio forks.

## Known issues

- **Huge 4K remuxes (60+ GB) can stall on Wi-Fi**, in this app and official Nuvio alike: they need 60–70 Mbps or more. In **Settings → Playback → Buffer & Network**, turn on **ExoPlayer Native Memory**, **Custom Playback Buffers** (Target Buffer Size about 300 MB on a 3 GB box) and **Custom Network → Parallel Connections** (4). Or pick a smaller source (under about 40 GB).
- **Lossless audio** (DTS-HD MA, TrueHD) takes more processing to listen to. Sift uses a lighter track or the DTS core where it can.
- **Picture-based subtitles** (PGS/VobSub) can't be censored on screen; use **listen to everything** to still mute swears.
- The speech model is **English only**.
- Passthrough audio to a soundbar/receiver can't be edited sample-by-sample; turn passthrough off if swears get through.

## Planned

- [ ] **Better muting accuracy** in fast, dense dialogue (tuning with real playback logs; in progress)
- [ ] **Pre-buffer to storage** for huge files, so playback can get minutes ahead without using RAM
- [ ] **Dubtitles** (in the app, early): faster first result, switching to a built-in dubtitle on its own, and an opt-in shared result so the next viewer of an episode gets its dubtitle instantly
- [ ] **Dual subtitles**: two subtitle tracks at once, e.g. the (auto-generated) dubtitle plus a Signs & Songs track
- [ ] **Smoother playback of huge files on budget boxes** (Onn 4K Plus and similar), learning from other Nuvio forks
- [ ] **Scene skipping** for nudity and sex scenes (flagship feature 3): skip or black out flagged scenes with a Skip button, show the dialogue you missed, and optionally a short summary
- [ ] **Sift server addon**, so the official Nuvio apps (including iPhone) can use the filter through an addon URL
- [ ] **Windows version**, built on Nuvio Desktop
- [ ] **Contribute Sift to official Nuvio**

## How it works (for developers)

The decision logic is plain Java with unit tests in `app/src/main/java/com/nuvio/tv/ui/screens/player/sift/`:
- `ProfanityMatcher`: finds swears, including already-masked ones (`f**k`, `****`).
- `WordLocator`: aligns a subtitle line's words with the words heard, to find when each swear is actually spoken, even if the recognizer mishears it.
- `SiftEngine`: decides what to mute and when (exact word, or a fallback), and logs every decision (`adb logcat -s Sift`).
- `PcmMuter` / `MuteBufferRouter`: silence the audio sample-accurately in ExoPlayer's audio output.
- `DubtitleScorer` (`player/dubtitle/`): scores a subtitle against heard words by offset voting, and finds its timing offset.
- `SourceEpisodeMatcher` (`stream/`): reads a source's names to tell whether it's the opened show and episode.

The Android side (`SiftListener.kt`, `SiftAudio.kt`, `PlayerRuntimeControllerSift.kt`) reuses Nuvio's audio-sync pieces: the look-ahead audio copy, the Silero voice detector, and the on-device sherpa-onnx recognizer.

## Credits and license

Built on [Nuvio TV](https://github.com/NuvioMedia/NuvioTV) by the Nuvio team. Licensed under the [GNU General Public License v3.0](./LICENSE), like Nuvio.
