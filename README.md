<div align="center">
  <img src="docs/icon.png" width="120" alt="SayType Logo" />
  <h1>SayType</h1>
  <p><strong>100% offline, ultra-fast neural voice typing for Android, Windows, macOS &amp; Linux — with Floating Orb &amp; smart punctuation (? ! , .)</strong></p>

  <p>
    <a href="README.md"><img src="https://img.shields.io/badge/English-Default-2481CC?style=for-the-badge" alt="English" /></a>
    <a href="README.fa.md"><img src="https://img.shields.io/badge/Persian%20(Farsi)-README-16a34a?style=for-the-badge" alt="Persian README" /></a>
  </p>

  <p>
    <sub>می‌توانید نسخه کامل راهنما را به زبان فارسی هم بخوانید: <a href="README.fa.md"><strong>مشاهده README فارسی 🇮🇷</strong></a></sub>
  </p>

  <p>
    <a href="https://github.com/CyberRhythm/SayType/releases/latest"><img src="https://img.shields.io/github/v/release/CyberRhythm/SayType?style=flat-square&amp;label=Release&amp;color=2481CC" alt="Release" /></a>
    <a href="https://github.com/CyberRhythm/SayType/stargazers"><img src="https://img.shields.io/github/stars/CyberRhythm/SayType?style=flat-square&amp;label=Stars&amp;color=f59e0b" alt="GitHub Stars" /></a>
    <a href="https://github.com/CyberRhythm/SayType/releases"><img src="https://img.shields.io/github/downloads/CyberRhythm/SayType/total?style=flat-square&amp;label=Downloads&amp;color=16a34a" alt="Total Downloads" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-475569?style=flat-square" alt="GPL-3.0" /></a>
  </p>

  <p>
    <a href="https://github.com/CyberRhythm/SayType/releases/latest"><img src="https://img.shields.io/badge/Android-APK-3DDC84?style=for-the-badge&amp;logo=android&amp;logoColor=white" alt="Android APK" /></a>
    <a href="https://github.com/CyberRhythm/SayType/releases/latest"><img src="https://img.shields.io/badge/Windows-Setup-0078D4?style=for-the-badge" alt="Windows" /></a>
    <a href="https://github.com/CyberRhythm/SayType/releases/latest"><img src="https://img.shields.io/badge/macOS-Universal-E11D48?style=for-the-badge&amp;logo=apple&amp;logoColor=white" alt="macOS" /></a>
    <a href="https://github.com/CyberRhythm/SayType/releases/latest"><img src="https://img.shields.io/badge/Linux-AppImage%20%2F%20Deb-EA580C?style=for-the-badge&amp;logo=linux&amp;logoColor=white" alt="Linux" /></a>
  </p>
</div>

---

### Why SayType?

Most voice typing tools require constant internet access, stream your audio to remote cloud servers, and still dump an unpunctuated wall of text in languages like Persian. **SayType** runs **100% locally on your device** — now available both as a full **Android Voice & Text Keyboard** and as a native **Desktop App (Windows, macOS Apple Silicon & Intel, Linux)**.

Download a compact offline speech model once (38+ languages, including dedicated Persian `fa` and bilingual Persian-English `en-fa`) and dictate live into Telegram, browsers, VS Code, Word, WhatsApp, or any app — completely offline, even in airplane mode.

---

> [!IMPORTANT]
> ## SayType's Killer Features: Real Punctuation ( `?` `!` `,` `.` ) + Desktop Floating Orb
>
> - **Smart Auto-Punctuation & 3-Brain Core:** Powered by [`tinyasr`](https://github.com/dkaraush/tinyasr) v10 alongside [**Silero VAD**](https://github.com/snakers4/silero-vad), **TinyLID** (auto language detection), and **TinyPar** (smart punctuation & paragraphing) to place periods, commas, question marks (`?`/`؟`), and exclamation marks (`!`) naturally.
> - **Dedicated One-Tap Punctuation Bar (Android):** All four essential punctuation keys (`,`/`،`, `?`/`؟`, `.`, `!`) sit right on the voice pad and adapt automatically to your active language (RTL/LTR).
> - **Non-Focus-Stealing Floating Orb (Desktop):** A sleek, transparent always-on-top orb on Windows, macOS, and Linux that types directly into whichever window you're using — right alongside your physical keyboard.

---

## How SayType Compares

| Feature | **SayType** | Gboard | Samsung Keyboard | Cloud Voice Tools |
| :--- | :---: | :---: | :---: | :---: |
| **100% Offline Voice Typing (38+ Languages incl. Persian)** | ✅ Full (`tinyasr` v10) | ⚠️ Limited offline accuracy | ❌ Mostly online | ❌ Cloud-only |
| **Cross-Platform (Android + Windows / macOS / Linux)** | ✅ **Mobile + Desktop + Orb** | ❌ Mobile only | ❌ Samsung only | ⚠️ Mostly web/cloud |
| **Smart Punctuation (`?` `!` `,` `.`) + Direct Keys** | ✅ **Auto + Dedicated Keys** | ❌ Weak in Persian | ❌ Missing in Persian | ⚠️ Server-dependent |
| **True Privacy (Zero Audio Uploads, Zero Telemetry)** | ✅ **100% Local + Open Source** | ❌ Cloud processing | ❌ Cloud processing | ❌ Third-party servers |
| **4 Live UI Themes & Custom Keyboard Height** | ✅ **Original / Bento / Cockpit / Atelier** | ⚠️ Basic color themes | ⚠️ Basic themes | ❌ None |
| **Hold-to-Talk, Swipe-Left Cancel & `Select All`** | ✅ Built-in | ❌ No | ❌ No | ❌ Rare |
| **Personal Dictionary + Context Biasing** | ✅ Voice + Text + System | ⚠️ Text only | ⚠️ Text only | ❌ Rare |
| **System `RecognitionService` for HeliBoard/Apps** | ✅ Built-in | ❌ Locked | ❌ Locked | ⚠️ Online only |
| **Open Source, Free & Ad-Free** | ✅ GPL-3.0 | ❌ Proprietary | ❌ Proprietary | ❌ Paid / Ads |

---

### Key Highlights

- 🖥️ **Native Desktop Edition (Windows, macOS Universal & Linux):** Built with **Rust + [Tauri v2](https://v2.tauri.app/)** for ultra-fast local inference (`opt-level = 3`), featuring both a **Built-In Live Dictation Workspace** and a transparent **Floating Orb** that types into any active app without stealing focus.
- 🧠 **Upgraded `tinyasr` v10 Engine & Live Model Sync:** Access **38+ offline speech models** (including dedicated Persian `fa`, bilingual `en-fa`, Arabic, Turkish, Russian, English, German, French, Spanish, and more) with automatic 3-Brain Core management (`Silero VAD`, `TinyLID`, `TinyPar`) and 1-click upstream model updates.
- 🎨 **4 Live UI Architectures & 3-Step Onboarding Wizard:** Switch the entire app and keyboard design live between **Original**, **Bento Dock**, **Cockpit**, and **Atelier** with interactive mini-previews, customizable keyboard height presets, and 8 localized UI languages with full RTL support.
- 🎙️ **Ergonomic Android Voice & Text Keyboard:** Supports **Hold-to-Talk** recording, optional **Default Text Mode** (so ambient audio never interrupts you), Telegram-style **Swipe-Left to Cancel**, one-tap **`Select All`**, full Persian (32 letters + dedicated **ZWNJ**) & English QWERTY layers, emoji picker, 15-item clipboard history, and spacebar cursor control.
- 📚 **Personal Dictionary & Context Biasing:** Add custom words, names, and replacement rules to boost speech accuracy and auto-fix phrases across voice typing, text typing, and Android's system `RecognitionService` (compatible with **HeliBoard** and **FlorisBoard**).

---

### Quick Setup

#### Android
1. Download the APK matching your phone (`arm64-v8a` for most modern phones, or `universal` for all devices) from the **[Releases page](https://github.com/CyberRhythm/SayType/releases/latest)** — existing users can update directly over previous releases without uninstalling or losing models.
2. Open **SayType** and follow the **3-step onboarding wizard** (choose language, pick your UI theme, and let the 3 required neural cores finish syncing).
3. Grant microphone permission, enable & select SayType as your keyboard, download your preferred model (e.g., **Persian** or **Persian & English**), and test offline right on the Home screen.

#### Desktop (Windows, macOS & Linux)
1. Grab the installer for your OS from the **[Releases page](https://github.com/CyberRhythm/SayType/releases/latest)**:
   - **Windows:** `.exe` Setup or `.msi` Installer
   - **macOS (Apple Silicon & Intel):** Universal `.dmg`
   - **Linux:** `.AppImage` or `.deb` package
2. Launch **SayType**, pick your language & theme, and download your offline voice model once.
3. Dictate directly inside the app or toggle the **Floating Orb** to voice-type into any desktop application.

*Every release includes `SHA256SUMS.txt` for cryptographic verification.*

---

### Powered By (Open-Source Core)

- **[`tinyasr`](https://github.com/dkaraush/tinyasr)** — Fast Rust neural ASR engine (Zipformer2), offline speech models, `TinyLID`, and `TinyPar`.
- **[`Silero VAD`](https://github.com/snakers4/silero-vad)** — Lightweight on-device voice activity detection.
- **[`Tauri v2`](https://v2.tauri.app/)** — Native cross-platform desktop framework.

---

### Support & License

If SayType saves you time, dropping a **Star ⭐** on this repository helps others discover it. Found a bug or have an idea? Open an [Issue](https://github.com/CyberRhythm/SayType/issues).

Licensed under **GNU GPL-3.0** — see [LICENSE](LICENSE).