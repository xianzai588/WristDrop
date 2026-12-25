<div align="center">

<img src="docs/icon.png" width="108" height="108" alt="MiBand7Box Icon" />

# MiBand7Box (米环7工具箱)

**Coexistence-first Xiaomi Smart Band 7 Watchface & Mini-App Installer for Android**

No AuthKey · No Login · No Root · Keeps **Mi Fitness / Zepp Life** settings & **XiaoAI** intact

[**🇬🇧 English**](README_EN.md) · [**🇨🇳 简体中文**](README.md) · [**⬇️ Latest Release**](https://github.com/xianzai588/MiBand7Box/releases/latest) · [**📝 Compatibility Report**](https://github.com/xianzai588/MiBand7Box/issues/new?template=compatibility_report.yml)

<p>
  <a href="https://github.com/xianzai588/MiBand7Box/actions/workflows/ci.yml"><img src="https://github.com/xianzai588/MiBand7Box/actions/workflows/ci.yml/badge.svg" alt="Android CI" /></a>
  <a href="https://github.com/xianzai588/MiBand7Box/releases/latest"><img src="https://img.shields.io/github/v/release/xianzai588/MiBand7Box?label=Release&color=2563EB" alt="Latest Release" /></a>
  <a href="https://github.com/xianzai588/MiBand7Box/releases"><img src="https://img.shields.io/github/downloads/xianzai588/MiBand7Box/total?label=Downloads&color=10B981" alt="Downloads" /></a>
  <a href="https://github.com/xianzai588/MiBand7Box/stargazers"><img src="https://img.shields.io/github/stars/xianzai588/MiBand7Box?style=flat&color=FF6900" alt="Stars" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="MIT License" /></a>
</p>
<p>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026--36)-10B981?logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.2.20-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-2563EB?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Device-Xiaomi%20Smart%20Band%207-FF6900" alt="Xiaomi Smart Band 7" />
</p>

<img src="docs/social-preview.png" width="840" alt="MiBand7Box Preview Banner" />

</div>

---

## Why MiBand7Box?

Many third-party Mi Band 7 installers force a fresh `0x0082` handshake over the shared BLE link, overwriting the encrypted session held by **Mi Fitness** or **Zepp Life**. That leaves the official app able to read battery while silently breaking settings sync and XiaoAI.

**MiBand7Box** solves this at the protocol layer:

| Feature | **MiBand7Box** | Handshake-stealing tools | File-replacement hacks |
| :--- | :---: | :---: | :---: |
| **Preserves official app session & XiaoAI** | ✅ **Coexistence-first (`0xD2` probe)** | ❌ Often breaks session | ⚠️ Version dependent |
| **No AuthKey / account login needed** | ✅ **Works out of the box** | ❌ Usually required | ⚠️ Manual directory hunt |
| **Mi Fitness & Zepp Life compatible** | ✅ Both supported | ⚠️ Varies | ❌ Zepp Life only |
| **`.bin` / `.zip` / `.zab` / UIHH firmware** | ✅ Auto-detect + metadata preview | ⚠️ Limited | ❌ Watchfaces only |
| **Band 7-only BLE scanner** | ✅ Filters earbuds/scales/other bands | ❌ Noisy scan list | — |
| **Open-source, zero ads, zero telemetry** | ✅ MIT License | ⚠️ Often closed/ad-supported | — |

> **Note:** The Android UI is currently in Simplified Chinese (`zh-CN`). Contributions adding `values-en/` English strings are very welcome — see [CONTRIBUTING.md](CONTRIBUTING.md)!

---

## Screenshots

| Home (Light) | Install (Light) | Manage (Light) | Home (Dark) |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home-light.png" width="210" alt="Home Light" /> | <img src="docs/screenshots/install-light.png" width="210" alt="Install Light" /> | <img src="docs/screenshots/manage-light.png" width="210" alt="Manage Light" /> | <img src="docs/screenshots/home-dark.png" width="210" alt="Home Dark" /> |

---

## Key Features

- **Coexistence-first BLE**: Probes the existing authenticated session via `0xD2` (with automatic `400ms` retry), skips `0x0082` re-auth, filters `0017` ACKs strictly by endpoint, and never disables remote CCCD notifications on disconnect. Optional standalone AuthKey mode is available under settings for users without official companion apps.
- **Exact Band 7 detection & mapping**: Scans exclusively for Xiaomi Smart Band 7 signatures (`band 7`, `M2129`, `M2130`, `L66`, `0xFEE0` / `0x0157`), excluding Band 7 Pro and other generations. Fixed `deviceSource` mapping:
  - `260` / `M2130B1` — Band 7 NFC (CN)
  - `261` — Band 7 NFC (Global)
  - `262` / `M2129B1` — Band 7 Standard (CN)
  - `263` — Band 7 Standard (Global)
- **Smart package installation**: Auto-detects `.bin` (including ZIP-packaged builds), `.zip`, `.zab`, and UIHH firmware (extra confirmation prompt before flashing). Negotiates MTU `247` (fallback `23`) and follows `0x10 0xD0` / `0x10 0xD4 <offset>` flow control with cancel support.
- **Install registry & uninstall manager**: Tracks installed watchfaces/mini-apps locally and lets you manually label or categorize legacy items installed via other tools.
- **Built-in resource shortcuts**: Quick links to BandBBS (Band 7 section), AmazfitWatchfaces, and mmk.pw.
- **Pure Kotlin protocol core**: Everything under `app/src/main/java/com/band7/installer/protocol/` has **zero Android dependencies** and runs fast JVM unit tests — easy to fork for your own Zepp OS tooling.

---

## Quick Start

1. Keep **Mi Fitness** or **Zepp Life** connected to your Xiaomi Smart Band 7 in the background.
2. Download and install the latest APK from [**Releases**](https://github.com/xianzai588/MiBand7Box/releases/latest).
3. Open **MiBand7Box**, tap **Search & Connect Band 7**, then switch to **Install** to pick any `.bin` / `.zip` / `.zab` file.

---

## FAQ

- **Does it support Band 7 Pro or Band 8/9/10?** No — only Xiaomi Smart Band 7 Standard & NFC (CN/Global, Zepp OS). Other models are intentionally filtered out.
- **Do I need Root or an AuthKey?** Not for normal use. Standalone AuthKey mode is optional and off by default.
- **Does it send my data anywhere?** No backend, no ads, no analytics. MIT open source.

---

## Roadmap

- [x] Coexistence-first BLE (`0xD2` probe, zero XiaoAI conflict)
- [x] Band 7-only scanning & fixed `deviceSource` mapping
- [x] `.bin` / `.zip` / `.zab` / firmware auto-detection & metadata preview
- [x] Light/Dark Material 3 theme, new MiBand7Box branding & GitHub Actions CI
- [ ] Full English UI localization (`values-en/`)
- [ ] Favorites & batch install queue
- [ ] Android "Open with / Share to MiBand7Box" intent support

Watch this repo (**Watch → Custom → Releases**) to get notified on new builds!

---

## Build & Contribute

Requirements: JDK 21, Android SDK (`compileSdk 36`, `minSdk 26`), Gradle 8.14.

```bash
gradle testDebugUnitTest assembleDebug
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for architecture notes and good first issues.

---

## Credits & Disclaimer

- [sky130/Suiteki](https://github.com/sky130/Suiteki) — BLE coexistence & install protocol reference
- [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) — Zepp OS / Huami 2021 protocol reference
- [BandBBS (米坛社区)](https://www.bandbbs.cn/resources/categories/90/) — Xiaomi Smart Band 7 community

> Unofficial open-source tool, not affiliated with Xiaomi or Zepp Health. Flashing third-party mini-apps, watchfaces, or firmware carries inherent risk — double-check model compatibility and battery level before flashing firmware (`0xFD`).

If **MiBand7Box** helped you install watchfaces/mini-apps cleanly, consider giving it a **Star ⭐**!

## License

[MIT License](LICENSE)
