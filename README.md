# Silver's Voice

**A fast, natural-sounding text-to-speech engine for Android that runs entirely on your phone.**
No internet, no account and no permissions. It starts speaking about **0.1 seconds** after an app asks it to.

Silver's Voice installs as a system speech engine. Any app that reads text aloud can use it: navigation, e-book readers, screen readers, accessibility tools, Termux scripts and so on. It runs [Phonon](https://github.com/gradium-ai/xn-ptts), Gradium's small open speech model, and comes with 160 voices.

<p align="center">
  <img src="docs/screenshots/main.png" width="260" alt="Main screen: try it, default voice, speed">
  <img src="docs/screenshots/voices.png" width="260" alt="Voice list with descriptions">
  <img src="docs/screenshots/characters.png" width="260" alt="Character voices">
</p>

## Features

- **Fully offline.** The model and voices are inside the app. It asks for no permissions at all, not even internet.
- **Quick to start speaking.** Audio starts about 110–170 ms after the request (see [Speed](#speed)).
- **160 voices:** British, American and many other accents, plus 12 character voices (a pirate captain, an old gravedigger, a demon, an elf…). Search them by name or style ("calm", "deep", "young"), and tap ▶ to hear one before you pick it.
- **One speed for every app.** A speed slider (0.5×–2×) that keeps the pitch natural.
- **Try it, share it, save it.** Type text and hear it, share it as an audio file, or save it to `Music/Silver's Voice`.
- **Works with every app** through Android's standard text-to-speech system.

## Download

Get the APK from the [latest release](../../releases/latest).

| File | For |
|---|---|
| `silvers-voice-1.0.0-arm64-v8a.apk` | Almost every phone from 2018 on. **Start with this one.** |
| `silvers-voice-1.0.0-armeabi-v7a.apk` | Older 32-bit phones. Also for 64-bit phones from before about 2018 (see [Requirements](#requirements)). |
| `silvers-voice-1.0.0-x86_64.apk` | Android emulators and x86 tablets or PCs (BlissOS and others) |
| `silvers-voice-1.0.0-x86.apk` | Old 32-bit x86 devices |
| `silvers-voice-1.0.0-universal.apk` | Any of the above. Larger download, and it picks the right engine by itself. |

The arm64 build has been tested on a phone. The other three are built the same way but haven't been tested on a device yet: please [open an issue](../../issues) if one doesn't work for you.

### Set it up

1. Install the APK and open **Silver's Voice**. Wait for **Ready · 160 voices**.
2. Tap **System text-to-speech settings** at the bottom of the app (or go to *Settings → System → Languages → Text-to-speech output*).
3. Choose **Silver's Voice** as the preferred engine.
4. Back in the app, pick a voice and a speed. Every app uses them from now on.

## Speed

All figures were measured on a Redmi Note 11 Pro+ 5G (MediaTek Dimensity 920) with the arm64 build, using the default voice at normal speed:

| Text | First audio | Total time | Audio length |
|---|---|---|---|
| "Battery low." | 136 ms | 0.77 s | 1.6 s |
| "You have a new message from the office." | 111 ms | 1.13 s | 2.5 s |
| "Good evening. The time is 7:45 and it is 12 degrees." | 117 ms | 1.98 s | 4.6 s |
| "The meeting has been moved to Thursday at three in the afternoon, …" | 135 ms | 2.42 s | 5.6 s |
| "Turn left in two hundred meters, then continue straight …" | 168 ms | 2.54 s | 5.9 s |

Speech is made **2.1–2.3× faster than real time**, using only 2 CPU cores.

### Why it's fast

Most of the speed comes from Gradium's model and runtime. This app builds and tunes them for phones:

- **A small model.** Phonon 31m has 31 million parameters, small enough to run on a phone's CPU without a GPU or NPU.
- **8-bit weights.** The app uses the q8 version of the model (62 MB). On arm64 the engine is compiled to use the CPU's int8 dot-product and fp16 instructions (ARMv8.2), which phones since about 2018 have.
- **Streaming.** Audio comes out in small pieces while the rest of the sentence is still being made. Android plays the first piece right away, so the wait before speech starts is the time to make that first piece, not the whole sentence.
- **The model stays loaded.** It loads once when the engine starts, and every sentence after that skips loading.
- **Two threads.** Phones mix fast and slow cores, and spreading the work over all of them makes it slower: the fast cores end up waiting for the slow ones. Two threads was the fastest setting measured.
- **Quick first start.** The model is stored uncompressed in the APK, so unpacking it on first start is a plain copy.

## Requirements

- Android 7.0 or newer.
- About 250 MB of free space (the APK, plus the model unpacked on first start).
- **arm64 phones need ARMv8.2** (int8 dot-product instructions), which almost every phone from 2018 on has. On an older 64-bit phone (for example Snapdragon 835 or earlier) the arm64 and universal APKs crash when they try to speak. Install the **armeabi-v7a** APK instead, which should run on those phones too, just slower.

## Build it yourself

You need JDK 17+ and the Android SDK. The speech engine (`libptts_ffi.so`) is already in `app/src/main/jniLibs` for all four CPU types.

```sh
./gradlew :app:assembleRelease
```

The APKs (one per CPU type and a universal one) are written to `app/build/outputs/apk/release/`. Without a signing key they are signed with the debug key. To sign with your own key, set `SIGNING_STORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` first.

### Rebuilding the speech engine

You only need this if you change the engine. Install Rust, [cargo-ndk](https://github.com/bbqsrc/cargo-ndk) and the Android NDK (set `ANDROID_NDK_HOME`), then:

```sh
bash engine/build-engine.sh
```

The script downloads Gradium's [xn-ptts](https://github.com/gradium-ai/xn-ptts) at version 0.8.5 and applies [`engine/ptts-ffi.patch`](engine/ptts-ffi.patch). The patch adds one call, `ptts_set_condition`, which sets the model's speaking-rate control. The script then builds the engine for all four CPU types.

## Project layout

```
app/src/main/java/ai/gradium/phonon/tts/   the engine service, settings screen, voices, sharing
app/src/main/java/ai/gradium/phonon/       PhononTTS.kt: the Kotlin wrapper around the engine (from Gradium)
app/src/main/java/sonic/                   Sonic: changes speed without changing pitch
app/src/main/assets/model/                 the Phonon 31m model and its 160 voices
app/src/main/jniLibs/                      the speech engine, built for 4 CPU types
engine/                                    the patch and script that build the engine
```

## Credits and license

- **[Gradium](https://github.com/gradium-ai/xn-ptts)** made Phonon, the model, the voices, the runtime and the Android engine this app started from. Phonon builds on Pocket TTS and the Mimi codec by [Kyutai](https://kyutai.org).
- **Sonic** by Bill Cox, for speed changes that keep the pitch.
- **JNA**, for calling the engine from Kotlin.

The code is licensed **MIT OR Apache-2.0**, like the original ([LICENSE-MIT](LICENSE-MIT), [LICENSE-APACHE](LICENSE-APACHE)). The Phonon 31m model and the voices are Apache-2.0 ([LICENSE-phonon](app/src/main/assets/model/LICENSE-phonon)). [NOTICE](NOTICE) lists everything this app changes from the original.

Silver's Voice is an independent project. It is not made, endorsed or supported by Gradium or Kyutai.
