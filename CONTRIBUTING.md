# Contributing to WristDrop (腕落)

[中文](#中文指南) | [English](#english-guide)

---

## 中文指南

欢迎参与 **WristDrop（腕落）** 的共建！无论你是提交 Bug、汇报机型兼容性、补充多语言文案、还是提交协议/UI 改进 PR，都非常欢迎。

### 最适合新手上手的方向（Good First Issues）
- **机型兼容性实测**：在 Issues 提交「机型兼容性汇报」，补充手环版本（标准版/NFC/海外版）、固件版本与官方 App（小米运动健康 / Zepp Life）组合。
- **英文界面本地化**：将 `app/src/main/res/values/strings.xml` 及各 Compose 页面的硬编码中文逐步抽离到资源文件，提供 `values-en/` 英文支持。
- **包元数据解析增强**：完善 `protocol/PackageParser.kt` 对更多 `.bin` / `.zip` / `.zab` 包结构和图标格式的识别。
- **无连接/已连接实机截图补充**：欢迎贡献更清晰的已连接状态、安装进度与管理页截图（注意打码隐私信息）。

### 本地开发与测试
环境要求：JDK 21、Android SDK（`compileSdk 36`，`minSdk 26`）、Gradle 8.14。

```powershell
# Windows PowerShell
gradle testDebugUnitTest assembleDebug

# 校验配套小程序 band7-storage（需 Node.js + Python 3）
python band7-storage/build.py --verify
```

核心协议模块位于 `app/src/main/java/com/band7/installer/protocol/`，**零 Android 依赖**，可直接在 JVM 单元测试中快速验证。

### 提交规范
1. Fork 本仓库并创建分支（如 `feat/en-localization` 或 `fix/scan-filter`）。
2. 确保 `gradle testDebugUnitTest assembleDebug` 全部通过。
3. 提交简洁清晰的 PR 说明改动原因、验证方式与截图（如涉及 UI）。

---

## English Guide

Contributions to **WristDrop** are warmly welcomed — whether bug reports, compatibility data, localization, protocol fixes, or UI improvements.

### Great Ways to Contribute
- **Compatibility Reports**: Open a `Compatibility Report` issue with your phone OS, Band 7 variant (Standard / NFC / Global), firmware version, and companion app (`Mi Fitness` / `Zepp Life`).
- **English UI Localization**: Extract hardcoded UI strings into `strings.xml` and add `values-en/` resources so international users can use the app natively.
- **Package Parser Improvements**: Extend `protocol/PackageParser.kt` to handle more community `.bin` / `.zip` / `.zab` layouts and icons.
- **Protocol & BLE Reliability**: The entire Huami 2021 / Zepp OS protocol layer in `app/src/main/java/com/band7/installer/protocol/` is **pure Kotlin with zero Android dependencies**, making it easy to unit test and fork for other Zepp OS experiments.

### Build & Test Locally
Requirements: JDK 21, Android SDK (`compileSdk 36`, `minSdk 26`), Gradle 8.14.

```bash
gradle testDebugUnitTest assembleDebug

# Verify bundled band7-storage companion mini-app (requires Node.js + Python 3)
python3 band7-storage/build.py --verify
```

### Pull Request Flow
1. Fork the repository and create a feature branch (e.g. `feat/english-ui`).
2. Verify that `gradle testDebugUnitTest assembleDebug` passes with 0 failures.
3. Open a Pull Request describing what changed, why, and attach screenshots for UI updates.
