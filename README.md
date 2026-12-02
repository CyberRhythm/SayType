<div align="center">
  <img src="docs/icon.png" width="120" alt="SayType Logo" />
  <h1>SayType</h1>
  <p><strong>A fast, 100% offline, private voice keyboard for Android — with smart punctuation (? ! , .)</strong></p>

  <p>
    <a href="README.md"><img src="https://img.shields.io/badge/English-Default-2481CC?style=for-the-badge" alt="English" /></a>
    <a href="README.fa.md"><img src="https://img.shields.io/badge/فارسی-خواندن%20راهنمای%20فارسی-16a34a?style=for-the-badge" alt="راهنمای فارسی" /></a>
  </p>

  <p>
    <sub>می‌توانید نسخه کامل راهنما را به زبان فارسی هم بخوانید: <a href="README.fa.md"><strong>مشاهده README فارسی 🇮🇷</strong></a></sub>
  </p>

  <p>
    <a href="https://github.com/CyberRhythm/SayType/releases/latest"><img src="https://img.shields.io/github/v/release/CyberRhythm/SayType?label=Latest%20Release&color=2481CC&style=flat-square" alt="Latest Release" /></a>
    <a href="https://github.com/CyberRhythm/SayType/stargazers"><img src="https://img.shields.io/github/stars/CyberRhythm/SayType?label=Stars&color=f59e0b&style=flat-square" alt="GitHub Stars" /></a>
    <a href="https://github.com/CyberRhythm/SayType/releases"><img src="https://img.shields.io/github/downloads/CyberRhythm/SayType/total?label=Downloads&color=16a34a&style=flat-square" alt="Total Downloads" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-475569?style=flat-square" alt="GPL-3.0" /></a>
  </p>

  <p>
    <a href="https://github.com/CyberRhythm/SayType/releases/latest">
      <img src="https://img.shields.io/badge/Download%20Latest%20APK-Releases-2e7d32?style=for-the-badge&logo=android&logoColor=white" alt="Download Latest APK" />
    </a>
  </p>
</div>

---

### Why SayType?

Most voice keyboards require constant internet access, stream your voice to remote cloud servers, and still dump an unpunctuated wall of text when dictating in languages like Persian. **SayType** runs completely on your phone.

Download a compact ~29 MB model once (Persian + English together in a single pack) and dictate live into any app — completely offline, even in airplane mode.

---

> [!IMPORTANT]
> ## SayType's Killer Feature: Real Punctuation ( `?` `!` `,` `.` ) — Automatic & One-Tap!
>
> One of the biggest frustrations with mainstream voice keyboards (especially in Persian and bilingual dictation) is getting raw text with **zero question marks, exclamation marks, commas, or periods**.
>
> **SayType solves this on two levels:**
> - **Smart Auto-Punctuation:** Neural speech models recognize natural pauses and intonation to place periods, commas, question marks (`?`/`؟`), and exclamation marks (`!`) automatically.
> - **Dedicated One-Tap Punctuation Bar:** All four essential punctuation keys (`,`/`،`, `?`/`؟`, `.`, `!`) sit right on the keyboard and automatically adapt to your active language (RTL/LTR) — no switching keyboards just to add a `?` or `!`.

---

## How SayType Compares

| Feature | **SayType** | Gboard | Samsung Keyboard | Cloud Voice Keyboards |
| :--- | :---: | :---: | :---: | :---: |
| **100% Offline Voice Typing (incl. Persian)** | ✅ Full (~29 MB pack) | ⚠️ Limited offline accuracy | ❌ Mostly online | ❌ Cloud-only |
| **Smart Punctuation (`?` `!` `,` `.`) + Direct Keys** | ✅ **Auto + Dedicated Keys** | ❌ Weak in Persian | ❌ Missing in Persian | ⚠️ Server-dependent |
| **True Privacy (Zero Audio Uploads)** | ✅ **On-device + Open Source** | ❌ Cloud processing | ❌ Cloud processing | ❌ Third-party servers |
| **Bilingual Auto-Switch (e.g. FA + EN)** | ✅ Single unified model | ⚠️ Manual switching | ⚠️ Manual switching | ⚠️ Limited |
| **Single-Char & Continuous Backspace** | ✅ Tap or hold | ✅ Yes | ✅ Yes | ⚠️ Often deletes whole phrase |
| **App Footprint** | ✅ Tiny (~5 MB) | ⚠️ Heavy (>150 MB) | ⚠️ Heavy | ⚠️ Medium–Heavy |
| **Open Source, Free & Ad-Free** | ✅ GPL-3.0 | ❌ Proprietary | ❌ Proprietary | ❌ Paid / Ads |

---

### Key Highlights

- **Fast On-Device Rust Engine:** Powered by open-source [`tinyasr`](https://github.com/dkaraush/tinyasr) (Zipformer2) and `Silero VAD` — low latency, zero accounts, zero tracking.
- **15+ Languages Supported:** Beyond the unified **Persian + English (`en-fa`)** model, download Arabic, Turkish, Russian, Ukrainian, Spanish, Italian, Portuguese, French, German, Chinese, Hindi, and Urdu packs right inside the app.
- **Clean, Native Design:** Subtle voice-reactive edge glow and organic microphone pulse animation, Light & Dark themes, and 8 UI languages with full RTL support.
- **Built-In Update Checker:** Check for the latest GitHub release directly from the app settings.

---

### Quick Setup

1. Grab the right APK for your device (`arm64-v8a` for most modern phones) from the **[Releases page](https://github.com/CyberRhythm/SayType/releases/latest)** — VirusTotal links and `SHA256SUMS.txt` are included with every release.
2. Open **SayType** and follow the 3-step **Quick Setup** (microphone permission, enable keyboard, select keyboard).
3. Download your preferred voice model once (e.g., **Persian & English**).
4. Tap the mic in any app and start speaking offline.

---

### Support & License

If SayType saves you time, dropping a **Star ⭐** on this repository helps others discover it. Found a bug or have an idea? Open an [Issue](https://github.com/CyberRhythm/SayType/issues).

Licensed under **GNU GPL-3.0** — see [LICENSE](LICENSE).