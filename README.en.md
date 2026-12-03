# sikboonge

[한국어](README.md) | [English](README.en.md)

sikboonge (싴붕이) is an Android app for extracting audio from local videos and videos received through your Telegram bot, then keeping the audio in an in-app library. Its mascot is a round, deadpan character wearing headphones. The interface is in Korean.

## What it does

- Connects to a Telegram bot from the phone to receive videos you forward to it. No separate server is required.
- Extracts audio from local videos selected in **Convert** or shared with the app. The selected video's name, size, and duration appear when available.
- Saves audio as **Original**, **WAV**, or **MP3**. Choose the global save format in **Settings**; it applies to conversion and bot saves, and saved audio is kept in an in-app library.
- Plays saved audio in the app and lets you share or export it to another folder.
- Creates saved **Playlists** containing both Library audio and Bot videos. Rename playlists, reorder items, or add the same item more than once.
- Keeps newly received Bot videos without the 50-item limit and searches titles and tags across the full saved catalog.
- Queues bot audio saves. **Sequential** processes one job at a time in Save-click order (FIFO); **Parallel** processes up to three jobs. Paused jobs are skipped. Resuming preserves the original queue rank and never preempts a running job.
- Pauses, resumes, and cancels downloads. If native audio extraction has already started, resuming restarts extraction from the prepared input. Individual progress and successful-save notifications are available when notifications are allowed.
- Adds tags to Bot and Library items and searches titles and tags, including Korean choseong queries such as `ㅎㄱ` and mixed Hangul/choseong queries such as `한ㄱ`. `#tag` searches tags only; ordinary search terms match both titles and tags.
- Offers **Light**, **Dark**, and **System** themes, a first-launch welcome guide, and offline access to bundled open-source licenses and notices in Settings.

The tabs appear in this order: **Bot**, **Convert**, **Library**, **Playlists**. The app opens on Bot. Bot media uses the network; conversion from a video already on the device runs locally.

### Audio formats

- **Original** copies a supported audio stream without re-encoding it. The output container or metadata can change. If the source codec cannot be copied to a supported output, choose WAV.
- **WAV** stores 32-bit float PCM. It avoids another lossy encode, but cannot restore information already lost in the source and creates larger files.
- **MP3** re-encodes audio with LAME at its highest VBR quality setting. This is lossy and can reduce quality further.

The selected format affects saved audio. Playback keeps the source audio as provided. No volume normalization or upsampling is applied.

## Telegram bot setup

Bot setup is optional. To receive videos through a bot, you need a Telegram bot token and Telegram app credentials:

1. In Telegram, open [@BotFather](https://t.me/BotFather), send `/newbot`, follow its prompts, and copy the token it gives you.
2. Sign in at [my.telegram.org](https://my.telegram.org/apps), register an app under **API development tools**, and note its `api_id` and `api_hash`.
3. In sikboonge's **Bot** tab, enter the bot token, `api_id`, and `api_hash`, then connect.
4. Open the bot chat from the app's setup flow and press **Start**. Forward a video message to the bot, then play it from the Bot tab.

Treat the token and `api_hash` as secrets. The app encrypts the saved credentials with Android Keystore on that device. The bot can only receive messages Telegram allows you to forward; protected messages cannot be forwarded this way. Bot setup uses a bot token, not your personal Telegram account login.

## Use the app

- To choose the output format, open **Settings** from the app menu and select **Original**, **WAV**, or **MP3** under audio save format.
- To convert a video on your device, open **Convert**, choose the video, then tap **Extract audio**. The global format setting is applied.
- To use a Telegram video, forward it to your configured bot. Play it from **Bot** or save its audio in the globally selected format.
- Share a local video from another app to open it in Convert with the file selected.
- Find saved results in **Library**. From there, play, share, or export a copy.

### Playlists

1. Open **Playlists** and tap **＋** to create a playlist.
2. Choose **Add** to select Library audio and Bot videos. You can also add items from their menus in Bot or Library.
3. Reorder or remove items, then use the play button to listen in sequence.

Under **Settings > Playlists**, choose whether playback starts from the beginning or resumes from the last position. The last position is retained even after closing the player. You can also choose whether to keep playlist entries or remove them when their original media is deleted.

A saved playlist can be opened again later. The **playback queue** contains the items currently lined up to play.

### Security

- Turn on **Settings > Security > App lock** to require an authentication method registered on the device when opening the app and returning from the background. It is off by default. Android 8 (API 26) uses the device screen lock; Android 9 and later use supported biometrics or the device screen lock.
- **System media thumbnail** controls artwork in playback notifications and the lock-screen media player. It is independent of app lock and off by default. Turning it off keeps artwork in the app.

## Build from source

The release application ID is `io.github.polarfox0317.sikboonge`, the minimum Android version is 8.0 (API 26), Android Gradle Plugin `9.2.1`, Gradle wrapper `9.9.1`, and Android SDK compile level `37`. The project targets 64-bit `arm64-v8a` and `x86_64` devices.

You need a JDK 17 or newer and an Android SDK installation with the SDK Platform and build tools for API 37. From the repository root in PowerShell, build the release app and the separate debug development app with the checked-in Gradle wrapper:

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:assembleRelease
```

The expected APK paths are `app/build/outputs/apk/release/app-release.apk` and `app/build/outputs/apk/debug/app-debug.apk`. Both variants in the public source launch the normal `MainActivity`. The public debug launcher label is `Sikboonge · Debug` (`싴붕이 · 개발용` in Korean). Local review screens and dummy media are excluded from the public source. Install the debug app on an emulator with ADB; this command describes installation and is not a release verification result:

```powershell
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug build uses the application ID `io.github.polarfox0317.sikboonge.debug`; release builds use `io.github.polarfox0317.sikboonge`. Release signing is optional for local source builds and is configured without committed secrets. Set all four `SIKBOONGE_RELEASE_STORE_FILE`, `SIKBOONGE_RELEASE_STORE_PASSWORD`, `SIKBOONGE_RELEASE_KEY_ALIAS`, and `SIKBOONGE_RELEASE_KEY_PASSWORD` environment variables, or their Gradle properties `sikboongeReleaseStoreFile`, `sikboongeReleaseStorePassword`, `sikboongeReleaseKeyAlias`, and `sikboongeReleaseKeyPassword`. If none are set, the release APK is unsigned; setting only some is an error. Keep the key and passwords outside the repository.

## Download

See the [latest GitHub release](https://github.com/Polarfox0317/sikboonge/releases/latest) for the Android APK.

Download the current FFmpegKit Audio 8.1.9 native library's corresponding source and build materials from the v1.1.4 [public download link](https://github.com/Polarfox0317/sikboonge/releases/download/v1.1.4/ffmpeg-kit-audio-8.1.9-corresponding-source.zip). SHA-256: `f563039dba6cf952c0b4de9bae0d19550f78404c6d060b76fc796e8706cbdde0`; size: `88,602,501` bytes. Earlier 8.1.7 materials remain available in their original release. A changed library binary requires matching source materials. See the [source and relinking notes](docs/THIRD_PARTY_SOURCE.md).

## Third-party software and licensing

See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md), the [`third-party source notes`](docs/THIRD_PARTY_SOURCE.md), and the `licenses/` directory for dependency provenance and included notices. The app uses FFmpegKit Audio, FFmpeg, LAME, TDLib Android Core, AndroidX, Compose, Media3, and Kotlin components.

The app-authored code, documentation, and project-owned branding assets of sikboonge are licensed under the [MIT License](LICENSE), Copyright (c) 2026 Polarfox0317. Third-party components retain their own licenses: Material icons and Gradle wrapper files are Apache-2.0; FFmpegKit Audio and its LGPL components, TDLib, and other dependencies remain subject to their respective terms. MIT does not replace those terms or the obligations when distributing a binary. The resolved FFmpegKit AAR matches the upstream release asset byte for byte; the corresponding-source bundle for its pinned FFmpegKit and audio components is available through the v1.1.4 download linked above and retained under `artifacts/third-party-source/`. A source rebuild and modified-library replacement/reinstallation have not been verified; see [third-party source notes](docs/THIRD_PARTY_SOURCE.md).
