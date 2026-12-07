<div align="center">
  <img src="docs/icon.png" width="120" alt="SayType Logo" />
  <h1>SayType</h1>
  <p><strong>A fast, 100% offline, private voice &amp; text keyboard for Android — with smart punctuation (? ! , .)</strong></p>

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
    <a href="https://github.com/CyberRhythm/SayType/releases/latest">
      <img src="https://img.shields.io/badge/Download%20Latest%20APK-Releases-2e7d32?style=for-the-badge&amp;logo=android&amp;logoColor=white" alt="Download Latest APK" />
    </a>
  </p>
</div>

---

### Why SayType?

Most voice keyboards require constant internet access, stream your voice to remote cloud servers, and still dump an unpunctuated wall of text when dictating in languages like Persian. **SayType** runs completely on your phone — combining a fast offline voice pad with a clean, everyday Persian & English text keyboard.

Download a compact ~29 MB model once (Persian + English together in a single pack) and dictate or type live into any app — completely offline, even in airplane mode.

---

> [!IMPORTANT]
> ## SayType's Killer Feature: Real Punctuation ( `?` `!` `,` `.` ) — Automatic & One-Tap!
>
> One of the biggest frustrations with mainstream voice keyboards (especially in Persian and bilingual dictation) is getting raw text with **zero question marks, exclamation marks, commas, or periods**.
>
> **SayType solves this on two levels:**
> - **Smart Auto-Punctuation:** Neural speech models recognize natural pauses and intonation to place periods, commas, question marks (`?`/`؟`), and exclamation marks (`!`) automatically.
> - **Dedicated One-Tap Punctuation Bar:** All four essential punctuation keys (`,`/`،`, `?`/`؟`, `.`, `!`) sit right on the voice pad and automatically adapt to your active language (RTL/LTR) — no switching keyboards just to add a `?` or `!`.

---

## How SayType Compares

| Feature | **SayType** | Gboard | Samsung Keyboard | Cloud Voice Keyboards |
| :--- | :---: | :---: | :---: | :---: |
| **100% Offline Voice Typing (incl. Persian)** | ✅ Full (~29 MB pack) | ⚠️ Limited offline accuracy | ❌ Mostly online | ❌ Cloud-only |
| **Smart Punctuation (`?` `!` `,` `.`) + Direct Keys** | ✅ **Auto + Dedicated Keys** | ❌ Weak in Persian | ❌ Missing in Persian | ⚠️ Server-dependent |
| **True Privacy (Zero Audio Uploads)** | ✅ **On-device + Open Source** | ❌ Cloud processing | ❌ Cloud processing | ❌ Third-party servers |
| **Built-In Text Keyboard + Emoji + Clipboard** | ✅ Full FA/EN + ZWNJ | ✅ Yes | ✅ Yes | ❌ Usually voice-only |
| **Personal Dictionary Auto-Replace (Voice + Text)** | ✅ All languages | ⚠️ Text only | ⚠️ Text only | ❌ Rare |
| **System `RecognitionService` for HeliBoard/Apps** | ✅ Built-in | ❌ Locked | ❌ Locked | ⚠️ Online only |
| **Bilingual Auto-Switch (e.g. FA + EN)** | ✅ Single unified model | ⚠️ Manual switching | ⚠️ Manual switching | ⚠️ Limited |
| **App Footprint** | ✅ Tiny (~5 MB) | ⚠️ Heavy (>150 MB) | ⚠️ Heavy | ⚠️ Medium–Heavy |
| **Open Source, Free & Ad-Free** | ✅ GPL-3.0 | ❌ Proprietary | ❌ Proprietary | ❌ Paid / Ads |

---

### Key Highlights

- **Fast On-Device Rust Engine:** Powered by open-source [`tinyasr`](https://github.com/dkaraush/tinyasr) (Zipformer2) and `Silero VAD` — low latency, zero accounts, zero tracking, zero audio uploads.
- **Built-In Persian & English Text Keyboard:** Switch between Voice and Text with one tap. Includes all 32 Persian letters, a dedicated **ZWNJ (half-space)** key, long-press variants (`آ`, `ئ`, `ؤ`, `ة`), English QWERTY with Shift/CapsLock, numbers & symbols layers, and smart auto-switching for phone, number, email, and password fields.
- **Emoji Panel, Clipboard History & Spacebar Cursor:** Lightweight categorized emoji picker, 15-item clipboard history with a one-tap quick-paste chip in the toolbar, and smooth cursor control by swiping across the spacebar.
- **Personal Dictionary & Auto-Replace:** Define custom word or phrase fixes across any language — applied automatically during voice dictation, text typing, and system speech recognition.
- **System `RecognitionService` & Quick Return to Previous Keyboard:** Use SayType as the offline Android voice engine in open-source keyboards like **HeliBoard** and **FlorisBoard**, or return to **Gboard** with one tap (or automatically after sending).
- **15+ Voice Languages & 8 UI Languages:** Beyond the unified **Persian + English (`en-fa`)** model with inline `Auto` language switching, download Arabic, Turkish, Russian, Ukrainian, Spanish, Italian, Portuguese, French, German, Chinese, Hindi, and Urdu packs directly inside the app. Light & Dark themes with full RTL support.
- **Quick Test Sandbox & Update Checker:** Test voice and text directly inside the app and check for new GitHub releases anytime.

---

### Quick Setup

1. Grab the right APK for your device (`arm64-v8a` for most modern phones) from the **[Releases page](https://github.com/CyberRhythm/SayType/releases/latest)** — VirusTotal links and `SHA256SUMS.txt` are included with every release.
2. Open **SayType** and follow the 3-step **Quick Setup** (microphone permission, enable keyboard, select keyboard).
3. Download your preferred voice model once (e.g., **Persian & English**).
4. Try voice and text immediately in the **Quick Test** box inside the app — completely offline.

---

### Support & License

If SayType saves you time, dropping a **Star ⭐** on this repository helps others discover it. Found a bug or have an idea? Open an [Issue](https://github.com/CyberRhythm/SayType/issues).

Licensed under **GNU GPL-3.0** — see [LICENSE](LICENSE).