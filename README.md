<div align="center">

# Phonon TTS by Silver

**A fast, natural-sounding text-to-speech engine for Android that runs entirely on your phone.**

No internet · no account · no permissions · speech starts about 0.1 seconds after an app asks

[![Latest release](https://img.shields.io/github/v/release/silversurfernova/phonon-tts-by-silver?label=download&color=4c8bf5)](https://github.com/silversurfernova/phonon-tts-by-silver/releases/latest)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3ddc84)
![Works offline](https://img.shields.io/badge/works-offline-555)
![License](https://img.shields.io/badge/license-MIT%20%2F%20Apache--2.0-blue)

<img src="https://github.com/silversurfernova/phonon-tts-by-silver/releases/download/v1.0.0/screenshot-main.png" width="200" alt="Main screen: try it, default voice, speed">&nbsp;
<img src="https://github.com/silversurfernova/phonon-tts-by-silver/releases/download/v1.0.0/screenshot-voices.png" width="200" alt="Voice list with descriptions and preview buttons">&nbsp;
<img src="https://github.com/silversurfernova/phonon-tts-by-silver/releases/download/v1.0.0/screenshot-characters.png" width="200" alt="Character voices">&nbsp;
<img src="https://github.com/silversurfernova/phonon-tts-by-silver/releases/download/v1.0.0/screenshot-search.png" width="200" alt="Searching voices by style">

</div>

---

Phonon TTS by Silver installs as an Android **system speech engine**, so every app that reads text aloud can use it: navigation, e-book and news readers, screen readers, accessibility tools, Termux scripts and more. It runs **Phonon**, the small open speech model made by [Gradium](https://github.com/gradium-ai/xn-ptts), and comes with **160 voices**.

## ✨ Highlights

| | |
|---|---|
| ⚡ **Fast** | Speech starts about **110–170 ms** after an app asks, and is made 2× faster than real time. [Numbers below](#-speed). |
| 📴 **Fully offline** | The model and voices are inside the app. It asks for **no permissions at all**, not even internet. |
| 🗣️ **160 voices** | British and American English, English with 15 other accents, and 12 character voices. |
| 🔎 **Easy to choose** | Search by name or style ("calm", "deep", "young"), filter by accent, and tap ▶ to hear any voice first. |
| 🎚️ **One speed for every app** | A 0.5×–2× speed setting that keeps the voice natural instead of chipmunk-like. |
| 💾 **Try, share, save** | Type text and hear it, share it as an audio file, or save it to `Music/Phonon`. |

## 📥 Download

Get it from the **[latest release](https://github.com/silversurfernova/phonon-tts-by-silver/releases/latest)**. Not sure which file? Take **arm64-v8a**.

| File | For |
|---|---|
| `phonon-tts-by-silver-1.0.0-arm64-v8a.apk` | ✅ Almost every phone from 2018 on |
| `phonon-tts-by-silver-1.0.0-armeabi-v7a.apk` | Older 32-bit phones, and 64-bit phones from before about 2018 ([why](#-requirements)) |
| `phonon-tts-by-silver-1.0.0-x86_64.apk` | Android emulators, and x86 tablets or PCs (BlissOS and others) |
| `phonon-tts-by-silver-1.0.0-x86.apk` | Old 32-bit x86 devices |
| `phonon-tts-by-silver-1.0.0-universal.apk` | All of the above in one file (larger download) |

### Set it up in a minute

1. Install the APK and open **Phonon TTS by Silver**. Wait until it shows **Ready · 160 voices**.
2. Tap **System text-to-speech settings** at the bottom of the app.
3. Choose **Phonon TTS by Silver** as the preferred engine.
4. Back in the app, pick your voice and speed. Every app uses them from now on.

## 🗣️ Voices

| Group | Voices |
|---|---|
| British English | 13 |
| American English | 12 |
| Characters: a pirate captain, a Victorian gravedigger, an ancient dragon, a demon, a young elf… | 12 |
| English with an accent: French, German, Spanish, Mexican Spanish, Brazilian Portuguese, Italian, Dutch, Swedish, Norwegian, Finnish, Polish, Arabic, Hindi, Japanese, Korean | 123 |

Every voice speaks English: the model is the English Phonon 31m. The accented voices give English a French, German, Japanese… accent.

## ⚡ Speed

Measured on a Redmi Note 11 Pro+ 5G (MediaTek Dimensity 920) with the default voice at normal speed:

| Text | Speech starts after | Whole sentence ready after | Length of speech |
|---|---|---|---|
| "Battery low." | 136 ms | 0.77 s | 1.6 s |
| "You have a new message from the office." | 111 ms | 1.13 s | 2.5 s |
| "Good evening. The time is 7:45 and it is 12 degrees." | 117 ms | 1.98 s | 4.6 s |
| "The meeting has been moved to Thursday at three in the afternoon, …" | 135 ms | 2.42 s | 5.6 s |
| "Turn left in two hundred meters, then continue straight …" | 168 ms | 2.54 s | 5.9 s |

Speech is made **2.1–2.3× faster than real time** on just 2 CPU cores, so it never falls behind what you hear.

### Why is it so fast?

Most of the speed comes from Gradium's model and engine. This app builds and tunes them for phones:

1. **A small model.** Phonon 31m has 31 million parameters, small enough for a phone's ordinary CPU. No GPU or NPU needed.
2. **8-bit weights.** The app uses the 8-bit (q8) version of the model, 62 MB. On 64-bit ARM, the engine is compiled for the CPU's int8 dot-product and fp16 instructions (ARMv8.2), so it uses the phone's fastest math.
3. **Streaming.** Audio comes out in small pieces while the rest of the sentence is still being made, and Android plays the first piece right away. You wait only for that first piece, not for the whole sentence.
4. **Always ready.** The model loads once when the engine starts and stays in memory, so no sentence waits for loading.
5. **Two threads, not eight.** Phones mix fast and slow cores. Spreading the work over all of them is slower, because the fast cores end up waiting for the slow ones. Two threads measured fastest.
6. **Quick first start.** The model is stored uncompressed in the APK, so setting it up on first launch is a plain copy.

## 📋 Requirements

- Android 7.0 or newer
- About 250 MB of free space: the APK, plus the model it sets up on first launch
- **64-bit ARM phones need ARMv8.2** (int8 dot-product instructions). Almost every phone from 2018 on has them. On an older 64-bit phone (Snapdragon 835 or earlier, for example), the arm64 and universal APKs crash when they try to speak. Install the **armeabi-v7a** APK instead, which should run there too, just slower.

**Tested:** the arm64 and universal APKs on an Android 16 phone. The armeabi-v7a, x86_64 and x86 builds are made the same way but haven't been tried on a device yet. If one doesn't work for you, please [open an issue](https://github.com/silversurfernova/phonon-tts-by-silver/issues).

## 🔒 Privacy

The app has no internet permission, so it can't send anything anywhere. Your text is turned into speech on your phone and nowhere else. It has no ads, analytics or accounts.

## 🛠️ Build it yourself

You need JDK 17+ and the Android SDK. The speech engine (`libptts_ffi.so`) is already in the repo for all four CPU types.

```sh
./gradlew :app:assembleRelease
```

The APKs (one per CPU type, plus a universal one) are written to `app/build/outputs/apk/release/`. Without a key they're signed with the debug key. To use your own key, set `SIGNING_STORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` first.

<details>
<summary><b>Rebuilding the speech engine</b> (only if you change it)</summary>

Install Rust, [cargo-ndk](https://github.com/bbqsrc/cargo-ndk) and the Android NDK (set `ANDROID_NDK_HOME`), then run:

```sh
bash engine/build-engine.sh
```

The script downloads Gradium's [xn-ptts](https://github.com/gradium-ai/xn-ptts) at version 0.8.5 and applies [`engine/ptts-ffi.patch`](engine/ptts-ffi.patch). The patch adds one call, `ptts_set_condition`, which sets the model's own speaking-rate control. The script then builds the engine for arm64-v8a, armeabi-v7a, x86_64 and x86 into `app/src/main/jniLibs`.

</details>

<details>
<summary><b>Project layout</b></summary>

```
app/src/main/java/ai/gradium/phonon/tts/   engine service, settings screen, voices, sharing
app/src/main/java/ai/gradium/phonon/       PhononTTS.kt: the Kotlin wrapper around the engine (from Gradium)
app/src/main/java/sonic/                   Sonic: changes speed without changing pitch
app/src/main/assets/model/                 the Phonon 31m model and its 160 voices
app/src/main/jniLibs/                      the speech engine for 4 CPU types
engine/                                    the patch and script that build the engine
docs/screenshots/                          the screenshots above
```

</details>

## 🙏 Credits and license

- **[Gradium](https://github.com/gradium-ai/xn-ptts)** made Phonon: the model, the voices, the engine, and the Android app this one started from. Phonon builds on Pocket TTS and the Mimi codec by [Kyutai](https://kyutai.org).
- **[Sonic](https://github.com/waywardgeek/sonic)** by Bill Cox, for speed changes that keep the pitch.
- **[JNA](https://github.com/java-native-access/jna)**, for calling the engine from Kotlin.

The code is licensed **MIT OR Apache-2.0**, like the original ([LICENSE-MIT](LICENSE-MIT), [LICENSE-APACHE](LICENSE-APACHE)). The Phonon 31m model and the voices are Apache-2.0 ([LICENSE-phonon](app/src/main/assets/model/LICENSE-phonon)). [NOTICE](NOTICE) lists what this app changes from the original.

*Phonon TTS by Silver is an independent project. It isn't made, endorsed or supported by Gradium or Kyutai. Gradium's own Android app is called Phonon TTS.*
