<p>
  <img src="docs/icon.png" width="72" height="72" align="left" alt="WristDrop" />
  <strong>WristDrop（腕落）</strong><br />
  Android installer for Xiaomi Smart Band 7 watchfaces and mini-apps. Reuses the official app's BLE session so settings and XiaoAI keep working.<br />
  <a href="https://github.com/xianzai588/MiBand7Box/releases/latest">Download APK</a> · <a href="README.md">中文</a> · <a href="https://github.com/xianzai588/MiBand7Box/issues">Issues</a>
</p>

<br clear="left" />

## Screenshots

<p>
  <img src="docs/screenshots/home-light.png" width="210" alt="Home light" />
  <img src="docs/screenshots/install-light.png" width="210" alt="Install light" />
  <img src="docs/screenshots/manage-light.png" width="210" alt="Manage light" />
  <img src="docs/screenshots/home-dark.png" width="210" alt="Home dark" />
</p>

## Usage

1. Keep **Mi Fitness** or **Zepp Life** connected to your Xiaomi Smart Band 7 in the background.
2. Open **WristDrop** and connect to your band.
3. Pick a `.bin`, `.zip`, or `.zab` file (or share/open it directly into WristDrop from your browser or file manager), preview it, and push it to the band.

No login or AuthKey extraction is required for normal use. An optional standalone AuthKey mode exists under settings if you don't run the official app.

*(The Android UI is currently Simplified Chinese; PRs adding `values-en/` strings are welcome.)*

## Why it doesn't break the official app

Many third-party installers run a fresh `0x0082` ECDH handshake over the shared BLE link, replacing the session key held by Mi Fitness / Zepp Life. Because the link never drops, the official app still shows battery level while settings and XiaoAI silently stop working.

WristDrop probes the existing session via `0xD2` first (retrying once after `400ms`), skips `0x0082` when already authenticated, only ACKs `0017` frames for its own active endpoints, and never turns off remote CCCD notifications on disconnect. Scanning is restricted strictly to Band 7 signatures (`260`/`261` NFC, `262`/`263` Standard).

## Preview & management

- Decodes both standard PNG/JPG/WebP and Zepp OS proprietary TGA assets (`TGA-P`, `TGA-RLP`, `TGA-16`, `TGA-32`, `SOMH` width crop, plus nested `device.zip`) and renders previews inside a Band 7 screen bezel before flashing.
- Caches icons and previews locally for the Manage tab (with pull-to-refresh). Older third-party items can be tagged and renamed manually.
- In standalone mode, queries the active watchface over `0x0023` and displays it on the Home screen.

## Limitations

- Only supports **Xiaomi Smart Band 7** (Standard & NFC, Zepp OS). Band 7 Pro and Band 8/9/10 are filtered out.
- The band doesn't report names or images for pre-existing third-party items (and replacement installs keep the original official ID).
- Flashing firmware (`0xFD`) can brick the device if mismatched. Double-check model and battery before proceeding.
- No backend, no ads, no analytics.

## Build

Requires JDK 21, Android SDK (`compileSdk 36`, `minSdk 26`), Gradle 8.14.

```bash
gradle testDebugUnitTest assembleDebug
```

Everything under `app/src/main/java/com/band7/installer/protocol/` is pure Kotlin with no Android dependencies.

## Credits

- [Suiteki](https://github.com/sky130/Suiteki) — session probe & transfer protocol reference
- [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) — Huami 2021 / Zepp OS documentation
- [zmake](https://github.com/melianmiko/zmake) — Zepp OS TGA format reference
- [BandBBS](https://www.bandbbs.cn/resources/categories/90/) — Xiaomi Smart Band 7 community
- Typefaces: [Inter](https://rsms.me/inter/) and [JetBrains Mono](https://www.jetbrains.com/lp/mono/) (SIL OFL)

Unofficial project, not affiliated with Xiaomi or Zepp Health. [MIT License](LICENSE).
