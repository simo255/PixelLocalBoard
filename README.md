<div align="center">

<img src="docs/images/icon.png" width="128" alt="LocalPixelBoard icon" />

# LocalPixelBoard

**On-device proofreading and rewriting for Gboard — no cloud call for local AI writing requests.**

<img src="docs/images/banner.png" alt="LocalPixelBoard — based on PixelBoard by Akshay Kadam" />

<a href="https://github.com/simo255/PixelLocalBoard/releases/tag/local-llm-v1"><img alt="Release" src="https://img.shields.io/badge/release-local--llm--v1-2b5fe8" /></a>
<img alt="Package" src="https://img.shields.io/badge/package-com.simo255.localpixelboard-2b5fe8" />
<img alt="Android" src="https://img.shields.io/badge/Android-10%2B%20arm64--v8a-3ddc84" />
<img alt="License" src="https://img.shields.io/badge/license-GPLv3-blue" />

</div>

> **Attribution:** LocalPixelBoard is a fork of **PixelBoard** by **Akshay Kadam** ([@Akshayykadam](https://github.com/Akshayykadam)). The original project and its contributors did the foundational work; this fork keeps that credit and is released under the same GPLv3 license. See [Credits & attribution](#credits--attribution).

---

## What is LocalPixelBoard?

LocalPixelBoard is a renamed, local-first build of PixelBoard, the Gboard enhancement mod. It keeps the PixelBoard features (Material 3 Expressive keyboard, Rambler voice typing, clipboard tools, custom themes, spell checker, OCR, and more) and adds a complete **on-device LLM bridge for Gboard AI Writing Tools**.

- **Package:** `com.simo255.localpixelboard`
- **App name:** LocalPixelBoard
- **Launcher icon label:** LPB
- **Architecture:** arm64-v8a
- **No root required** — installs alongside stock Gboard

Proofread, Rephrase, Professional, Casual, Concise and Emotive requests can be answered by a GGUF model loaded inside Gboard. After the model is downloaded, no cloud service, HTTP server or internet connection is needed for those requests.

> **Scope of “offline” and privacy:** With **Use local LLM** enabled and a model selected, Gboard’s Proofread / Rephrase / tone requests are answered by llama.cpp inside the app and do not use the network. The app still carries Gboard’s `INTERNET` permission: model downloads, in-app updates, Rambler voice typing, Translate, and other Gboard features can still use the network. This fork does not disable Gboard’s other network activity or telemetry, so “offline/private” applies to the local AI writing requests, not to every feature of the keyboard.

---

## Downloads

Release: **[local-llm-v1](https://github.com/simo255/PixelLocalBoard/releases/tag/local-llm-v1)**

| File | Purpose |
| :--- | :--- |
| [`localPixelBoard-local-llm.apk`](https://github.com/simo255/PixelLocalBoard/releases/download/local-llm-v1/localPixelBoard-local-llm.apk) | Ready-to-install APK, package `com.simo255.localpixelboard` |
| [`localPixelBoard-local-llm.mpp`](https://github.com/simo255/PixelLocalBoard/releases/download/local-llm-v1/localPixelBoard-local-llm.mpp) | Morphe patch bundle for the same localPixelBoard package |
| [`PixelBoard-local-llm.apk`](https://github.com/simo255/PixelLocalBoard/releases/download/local-llm-v1/PixelBoard-local-llm.apk) | Legacy main package `com.akshaykadam.pixelboard` |
| [`PixelBoard.mpp`](https://github.com/simo255/PixelLocalBoard/releases/download/local-llm-v1/PixelBoard.mpp) | Legacy patch bundle for `com.akshaykadam.pixelboard` |

The APK is signed with the fork test key. The `.mpp` bundle can be used with Morphe Manager on a stock Gboard bundle/split APKM.

---

## Install

### Option A — Install the APK (easiest)

1. Download `localPixelBoard-local-llm.apk` on the phone.
2. Tap it and allow installation from that source if Android asks.
3. Enable **LocalPixelBoard** in **Settings → System → Languages & input → On-screen keyboard**.
4. Open **LocalPixelBoard Settings → Advanced settings → LLM local**.
5. Enable **Use local LLM**, then tap **Download Gemma 3 1B IT (~806 MB, recommended for French)** or pick a GGUF file already on the phone.
6. Tap **Test local model**, then type in any app and open **Writing Tools → Proofread** or a tone.

### Option B — Patch with Morphe Manager

1. Use Morphe Manager with a stock Gboard 18.6.10, 18.8.3 or 18.8.4 arm64-v8a bundle/split APKM.
2. Load `localPixelBoard-local-llm.mpp` as the patch source.
3. Select the local AI / AI Writing Tools patches (and the other PixelBoard patches you want), keep **Package Rename** enabled, and patch.
4. Install the patched result and enable it as the keyboard.

> If you previously installed `com.simo255.pixellocalboard` or `com.akshaykadam.pixelboard`, Android treats `com.simo255.localpixelboard` as a new app. Data is not migrated automatically; reconfigure the local LLM and re-download the model. Uninstall the old package if you no longer need it.

---

## Local LLM setup

### Requirements

- LocalPixelBoard APK (arm64-v8a).
- A GGUF model file; the settings screen offers these downloads:

| Model | Size | Notes |
| :--- | ---: | :--- |
| **Gemma 3 1B IT Q4_K_M** | ~806 MB | **Recommended for French**; best tested balance of speed and corrections |
| Qwen3.5 0.8B IQ4_NL | ~507 MB | Fast recent model; Apache 2.0; can miss some French homophones |
| Ternary-Bonsai 2B Q2_0 | ~547 MB | Recent ternary model; Apache 2.0; slower and misses some French homophones |
| LFM2.5 350M Q4_K_M | ~229 MB | Fastest/lightest fallback; weaker French corrections |

You can also select any compatible `.gguf` file from the phone. Models are stored in the app's private storage.

### Engine

- Inference runs on the phone CPU through **`net.ladenthin:llama-android:6.0.0`** (llama.cpp, arm64-v8a), with the full Jinja chat template and reasoning disabled for writing tasks.
- The engine supports recent architectures including Qwen3.5, Gemma 4 GGUF and `Q2_0`; the settings screen includes Qwen3.5 0.8B and Ternary-Bonsai 2B.
- **Gemma 4 E2B LiteRT-LM is not included in this release.** It needs a second runtime (`litertlm-android`) and a ~2.48 GB `.litertlm` file; the ~0.8 GB figure is its weight footprint in memory, not the download size.
- French input is detected automatically by a weighted French-vs-English scorer and uses a French few-shot proofreading/style prompt; English (or a non-French device locale) remains the fallback. See [Proofread quality and language detection](#proofread-quality-and-language-detection).

### Notes

- Keep **AI Processing Backend** on `GBOARD_SERVER` (the default); the local bridge intercepts Gboard's server GenAI client. On-device AICore/Astrea backends bypass it.
- Only Proofread and Rephrase/tone requests are rerouted; Gboard's generic prompt-template call stays on the stock path.
- First request after selecting a model includes model load time. Subsequent requests reuse the loaded model.

### Proofread quality and language detection

- **Language detection:** input is scored by a weighted French-vs-English scorer (French accents, French/English word weights, elisions such as `j'`, `c'`, `qu'`). When scores tie or there are no clues it falls back to the device locale: French locale → French prompt, otherwise English. Heavily misspelled French such as `sqlut comlent ca va` still routes to the French prompt.
- **French prompt:** benchmark-winning design with explicit homophone/agreement rules (`c'est`/`s'est`/`ces`, `sa`/`ça`, `a`/`à`, `ou`/`où`), 13 targeted few-shot examples, and explicit instructions not to copy faults, not to drop words, and not to use the examples as the answer.
- **Output validation:** `ProofreadOutputValidator` sanitizes model output before it is shown — strips code fences, surrounding quotes and labels like `Texte corrigé :`, extracts the body after lead-ins such as `Here is the corrected text:` / `Voici le texte corrigé :`, strips trailing note lines, and rejects explanation-like output (returning the original text). It never invents grammar fixes.
- **PC benchmark** (Gemma 3 1B Q4_K_M, 28 sentences: 23 faulty French, 3 correct French, 2 English): old prompt 19/28 exact (14/23 faulty French); new prompt 23/28 exact (18/23 faulty French; 5/5 correct/English preserved).
- **Remaining limits:** very heavy typos like `sqlut comlent ca va` still come back unchanged; `C'est livres sont à moi` may stay wrong; small local models are not dedicated grammar checkers.
- **Emulator verification:** tested on the PC emulator (Pixel_9 x86_64, Gemma 3 1B, llama-android 6.0.0) with a test harness, which confirmed French routing for `sqlut comlent ca va` and corrections for typical sentences. A physical phone is not required for validation.

---

## PixelBoard features kept in this fork

- **Rambler natural voice typing** — filler-word cleanup, self-correction handling, punctuation, and in-draft voice edits on supported Gboard versions.
- **AI Writing Tools** — Proofread, Rephrase, Professional, Casual, Concise, Emotive; now optionally powered by the local LLM.
- **Material 3 Expressive look** — rounded keycaps, expressive toolbar, Google Sans Flex typography, sunburst buttons.
- **Custom themes** — import Rboard `.pack`/`.zip` themes from the native Theme screen.
- **Clipboard tools** — extended retention, quick clear, clipboard translate preview, Samsung/Vivo history sync.
- **Emoji and suggestion improvements** — frequent emoji sorting, emoji search, Super Insert, undo in the suggestion strip.
- **Spell checker and grammar chips** — native red underlines and interactive suggestions.
- **Scan Text (camera OCR)** — capture text from the camera into the current field.
- **In-app updater and APK sharing** — retained from PixelBoard; release links in this README point to this fork.

---

## Compatibility

| Property | Requirement |
| :--- | :--- |
| Target base | Stock Gboard `com.google.android.inputmethod.latin` |
| Tested base versions | 18.6.10, 18.8.3, 18.8.4 (arm64-v8a) |
| Architecture | arm64-v8a |
| Android | Android 10 (API 29) through Android 17 |
| Root | Not required |
| Output package | `com.simo255.localpixelboard` |

---

## Build from source

Requirements: JDK 21, Android SDK, and the Gradle wrapper in `pixelboard-patches/`.

```bash
cd pixelboard-patches
./gradlew :patches:test :patches:buildAndroid
```

The patch bundle is written to `pixelboard-patches/patches/build/libs/patches-1.4.3.mpp`. To build the localPixelBoard package variant, set `GBOARD_PATCHED_PACKAGE_NAME` in `pixelboard-patches/patches/src/main/kotlin/com/akshaykadam/pixelboard/patches/shared/Constants.kt` to `com.simo255.localpixelboard`, build, then restore it to `com.akshaykadam.pixelboard` for the main package. The app name is chosen with the **App Name** option (`LocalPixelBoard`).

`build.sh` in the repository root contains the full merge/patch/sign pipeline used for local APK builds. Do not commit `*.apkm` or build output directories.

---

## Credits & attribution

**LocalPixelBoard is based on PixelBoard by Akshay Kadam.**

- Original project: **[Akshayykadam/PixelBoard](https://github.com/Akshayykadam/PixelBoard)**
- Original author/maintainer: **Akshay Kadam** — [@Akshayykadam](https://github.com/Akshayykadam)
- License: **GNU General Public License v3.0** (same as the original project)

The original PixelBoard project and its contributors made this work possible. Their credits include (non-exhaustive): Sergei Khvostov, Francisco Valentim Castilho, Brantley-Wyche, AnhDuck, Akash Mahedy, Animesh Ahilya, AbdulAziz Hatem, Mohamed Technology, Andrew Matten, Benestin, Paolo Del Casale, Alin Cornel, JasonWu, and the ReVanced/Morphe open-source communities. The full upstream acknowledgement list is maintained in the original repository.

LocalPixelBoard-specific changes in this fork:
- Package rename to `com.simo255.localpixelboard` and LocalPixelBoard / LPB branding.
- Upgraded local engine to `net.ladenthin:llama-android:6.0.0`.
- Added Qwen3.5 0.8B, Ternary-Bonsai 2B Q2_0 and Gemma 3 1B model downloads.
- Improved French proofread behavior: weighted French-vs-English language detection with locale fallback, a benchmark-winning French prompt with explicit homophone/agreement rules and 13 few-shot examples, and output validation that strips wrappers/lead-ins and rejects explanations.
- New LocalPixelBoard icon and documentation.

---

## Licenses and disclaimer

- LocalPixelBoard and the inherited PixelBoard patches are licensed under **GPLv3**.
- The bundled native engine is llama.cpp via java-llama.cpp `llama-android` (MIT).
- Model licenses: **Gemma 3 1B IT** is subject to the Gemma Terms of Use; **LFM2.5 350M** uses the LFM Open License v1.0; **Qwen3.5 0.8B** and **Ternary-Bonsai 2B** use Apache 2.0. Check each model license before redistribution.
- This is an independent, non-commercial modification for personal/experimental use. It is not affiliated with, sponsored by, or endorsed by Google LLC. Google, Gboard, Pixel, Android and Gemini are trademarks of Google LLC.
- The software is provided **AS IS**, without warranty; use at your own risk and comply with local laws and third-party terms.

<div align="center">
  <sub>LocalPixelBoard — a local-first fork of PixelBoard by Akshay Kadam.</sub>
</div>
