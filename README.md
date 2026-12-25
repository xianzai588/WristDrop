<div align="center">

<img src="docs/icon.png" width="108" height="108" alt="MiBand7Box 米环7工具箱图标" />

# MiBand7Box · 米环7工具箱

**Xiaomi Smart Band 7 Watchface & Mini-App Installer for Android — No AuthKey, Zero XiaoAI Conflict**

**小米手环 7 表盘 / 小程序 / 固件蓝牙直装与管理工具 · 共存直连 · 免登录免密钥 · 不影响官方设置与小爱同学**

[**🇨🇳 简体中文**](README.md) · [**🇬🇧 English**](README_EN.md) · [**⬇️ 下载最新 APK**](https://github.com/xianzai588/MiBand7Box/releases/latest) · [**📝 兼容性汇报**](https://github.com/xianzai588/MiBand7Box/issues/new?template=compatibility_report.yml)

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

## 为什么选择 MiBand7Box（米环7工具箱）？

很多第三方手环工具连上小米手环 7 后，会在共享 BLE 链路上**强行重新执行 `0x0082` 密钥握手**，覆盖官方 App（小米运动健康 / Zepp Life）的加密会话，导致官方页面**能读到电量但设置不生效、小爱同学无法唤醒**。

**MiBand7Box** 从协议层和交互层彻底解决这个痛点：

| 对比维度 | **MiBand7Box（米环7工具箱）** | 抢占握手类第三方工具 | 文件替换法（Zepp Life） | 官方 App |
| :--- | :---: | :---: | :---: | :---: |
| **不影响官方设置 & 小爱同学** | ✅ **默认共存直连（`0xD2`）** | ❌ 常覆盖会话导致失效 | ⚠️ 仅部分版本可用 | ✅ |
| **无需提取 AuthKey / 登录账号** | ✅ **开箱即用** | ❌ 多数需抓包/登录 | ⚠️ 需翻找深层目录 | — |
| **支持小米运动健康 + Zepp Life** | ✅ 双 App 通用 | ⚠️ 视工具而定 | ❌ 仅 Zepp Life | 各自独立 |
| **支持 `.bin` / `.zip` / `.zab` / 固件** | ✅ 自动识别与中文预览 | ⚠️ 格式支持不一 | ❌ 仅替换表盘 | ❌ |
| **只扫描手环 7（过滤耳机/手表）** | ✅ 精准过滤 | ❌ 设备列表杂乱 | — | — |
| **开源免费 / 无广告 / 无后端上报** | ✅ MIT 开源 | ⚠️ 闭源或含广告 | — | 闭源 |

> **一句话总结**：保持官方 App 在后台连接手环，打开 **米环7工具箱** → 点一下搜索连接 → 选 `.bin` / `.zip` / `.zab` 直接安装，**不掉小爱、不输密码、不折腾抓包**。

---

## 界面预览

| 手环（浅色） | 安装（浅色） | 管理（浅色） | 手环（深色） |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home-light.png" width="210" alt="手环页浅色" /> | <img src="docs/screenshots/install-light.png" width="210" alt="安装页浅色" /> | <img src="docs/screenshots/manage-light.png" width="210" alt="管理页浅色" /> | <img src="docs/screenshots/home-dark.png" width="210" alt="手环页深色" /> |

---

## 核心特性

### 1. 共存直连，保护小爱同学与官方设置
- 连接时先执行 `0xD2` 会话探测（失败自动间隔 `400ms` 重试一次），复用官方 App 已建立的认证状态，跳过 `0x0082` 握手。
- 严格按请求端点过滤 `0017` 通知的 `ACK`，断开时绝不关闭远端 CCCD 通知，不误伤官方通道。
- 高级兜底：在「连接设置」内保留默认关闭的 **「无官方 App 时独立连接」** 开关，适配未安装官方 App 的玩家。

### 2. 专为小米手环 7 打造的蓝牙扫描与型号识别
- 仅保留手环 7 名称特征（`band 7` / `手环 7` / `M2129` / `M2130` / `L66`）及华米专属特征（`0xFEE0` / `0x0157`），自动屏蔽耳机、手表、体脂秤、电视与其他代际手环。
- 已修正华米 `deviceSource` 型号映射：
  - `260` / `M2130B1` → 小米手环 7 NFC 版（国行）
  - `261` → 小米手环 7 NFC 版（海外）
  - `262` / `M2129B1` → 小米手环 7（标准版，国行）
  - `263` → 小米手环 7（海外标准版）

### 3. 自动识别安装与进度流控
- 自动识别 `.bin`（含 ZIP 结构编译包）、`.zip` 包装包、`.zab` 应用包和 UIHH 固件包（刷固件强制二次确认）。
- 自动读取 `app.json` / `manifest.json` 中的 `i18n["zh-CN"]` 中文名称、描述、作者、版本号、ID 与图标预览。
- 协商高 MTU（`247`，失败回退 `23`），按手环 `0x10 0xD0` 返回分块和 `0x10 0xD4 <offset>` 驱动写入，支持随时取消。
- 内置精选资源站入口（[米坛社区手环 7 专区](https://www.bandbbs.cn/resources/categories/90/)、[AmazfitWatchfaces 手环 7](https://amazfitwatchfaces.com/mi-band-7/fresh)、[mmk.pw](https://mmk.pw/)）。

### 4. 管理与卸载：本地记录 + 手动标注归类
- 自动记录通过本 App 安装的名称、类型、描述、作者、图标与时间。
- 对于更早通过其他工具或替换法安装的旧内容，支持手动 **「标注类型」/ 编辑**，归类为 **小程序** 或 **表盘** 并备注名称与型号，持久化保存。

### 5. 原生 Material 3 与双主题
- Kotlin 2.2 + Jetpack Compose + Material 3 原生构建，完整适配浅色与 OLED 深色模式，支持 Android 13+ `<monochrome>` 单色桌面图标。

---

## 快速上手（3 步）

1. 保持手机上的 **「小米运动健康」** 或 **「Zepp Life」** 在后台连着小米手环 7。
2. 前往 [**Releases 页面**](https://github.com/xianzai588/MiBand7Box/releases/latest) 下载安装最新 APK，打开 **米环7工具箱** → 点击 **「搜索并连接手环 7」**。
3. 切到 **「安装」** 选择 `.bin` / `.zip` / `.zab` 文件即可一键安装；切到 **「管理」** 查看、标注或卸载。

> 如极少数情况下无法直接共存连接，可在首页展开 **「无法直连？其他绑定方式（可选）」**，按需使用手动 MAC、Zepp Life 授权/邮箱或日志包提取密钥。

---

## 常见问题（FAQ）

<details>
<summary><b>Q1. 支持小米手环 7 Pro 或手环 8 / 9 / 10 吗？</b></summary>

不支持。目前仅面向 **小米手环 7 标准版与 NFC 版（国行 / 海外，Zepp OS）**，扫描阶段会主动过滤 `7 Pro` 与其他代际，防止误刷变砖。
</details>

<details>
<summary><b>Q2. 需要 Root、抓包或提取 AuthKey 吗？</b></summary>

日常使用**不需要**。只要官方 App（小米运动健康或 Zepp Life）在后台正常连接手环，工具默认通过共存探测直接复用会话。
</details>

<details>
<summary><b>Q3. 会影响账号安全或上传数据吗？</b></summary>

本应用**无自建后端、无广告、无数据上报**，所有代码 MIT 开源，核心功能完全离线通过蓝牙完成。可选登录入口仅用于需要独立 AuthKey 的极少数场景。
</details>

<details>
<summary><b>Q4. 安装后想回退或卸载怎么办？</b></summary>

切到 **「管理」** 页即可查看并一键卸载小程序或表盘；如果旧内容无法识别名称，可手动标注或通过 ID 卸载。
</details>

---

## 兼容性列表（欢迎提交实测）

| 手环型号 | `deviceSource` | 伴侣 App | 状态 |
| :--- | :---: | :--- | :---: |
| 小米手环 7 NFC 国行 (`M2130B1`) | `260` | 小米运动健康 / Zepp Life | 欢迎补充 |
| 小米手环 7 NFC 海外 | `261` | Mi Fitness / Zepp Life | 欢迎补充 |
| 小米手环 7 标准版 国行 (`M2129B1`) | `262` | 小米运动健康 / Zepp Life | 欢迎补充 |
| 小米手环 7 标准版 海外 | `263` | Mi Fitness / Zepp Life | 欢迎补充 |

用过之后欢迎花 10 秒提交 [**机型兼容性汇报**](https://github.com/xianzai588/MiBand7Box/issues/new?template=compatibility_report.yml)，帮助更多玩家避坑！

---

## 路线图（Roadmap）

- [x] 共存优先 BLE 直连（`0xD2` 探测，保护小爱同学与官方设置）
- [x] 手环 7 专属扫描过滤与正确 `deviceSource` 映射
- [x] `.bin` / `.zip` / `.zab` / 固件自动识别、中文 `i18n` 与图标预览
- [x] 浅色 / OLED 深色双主题 + 新版 MiBand7Box 品牌图标与 CI 构建
- [ ] **完整英文界面本地化**（`values-en/strings.xml`）
- [ ] **表盘 / 小程序本地收藏夹与批量安装**
- [ ] **分享到米环7工具箱**（从文件管理器/微信/浏览器直接唤起安装）
- [ ] **更丰富的真机已连接态截图与操作 GIF**

想第一时间收到新版本更新？点击右上角 **Watch → Custom → Releases** 即可！

---

## 架构与二次开发（欢迎 Fork）

协议层采用**纯 Kotlin 零 Android 依赖**设计，非常适合二次开发或研究 Huami 2021 / Zepp OS 蓝牙协议：

```text
app/src/main/java/com/band7/installer/
├── MainActivity.kt               # Compose 宿主、SAF 文件选择器与权限申请
├── XiaomiLoginActivity.kt        # 可选小米账号 OAuth 登录页（含浏览器兜底）
├── model/Models.kt               # UI 状态与数据模型
├── data/
│   ├── HuamiCloudClient.kt       # 可选 Zepp Life 云端拉取与正确 deviceSource 映射
│   ├── DeviceStore.kt            # 已保存设备与偏好设置持久化
│   ├── AppRegistryStore.kt       # 安装记录、自定义分类标注与图标缓存
│   └── Band7ResourceCatalog.kt   # 小米手环 7 资源站导航
├── ble/
│   ├── BlePermissions.kt         # Android 8–16 蓝牙运行时权限工具
│   ├── BleScanner.kt             # 仅小米手环 7 的 BLE 扫描与已配对过滤
│   └── BleClient.kt              # 共存优先 GATT 串行队列、传输与列表查询
├── protocol/                     # 纯 Kotlin 协议核心（零 Android 依赖，JVM 可测）
│   ├── HuamiConstants.kt         # UUID、端点与指令常量
│   ├── ByteUtils.kt              # 大小端编解码、MAC/AuthKey 规范化、CRC32
│   ├── EcdhB163.kt               # NIST B-163 ECDH 实现
│   ├── AesCrypto.kt              # AES-128-ECB/NoPadding
│   ├── Huami2021Codec.kt         # 2021 分片编解码（含端点识别，防误回 ACK）
│   ├── Huami2021Auth.kt          # ECDH-B163 + AuthKey 状态机
│   ├── TransferProtocol.kt       # 0xD0..0xD6 传输控制与偏移量切片
│   ├── WatchfaceProtocol.kt      # 0x0023 表盘列表与内置表盘识别
│   ├── DisplayItemsProtocol.kt   # 0x0026 应用菜单解析与分类合并
│   ├── ZeppOsAppsProtocol.kt     # 0x00A0 应用列表与卸载指令
│   ├── PackageParser.kt          # .bin/.zip/.zab/UIHH 解析与中文 i18n 提取
│   └── AuthKeyLogParser.kt       # 文本与 .zip 日志包密钥提取
└── ui/
    ├── theme/Theme.kt            # 统一浅色 / 深色配色与字号体系
    ├── components/Band7Visual.kt # 手环 7 胶囊图示
    ├── InstallerViewModel.kt     # 状态编排
    ├── InstallerApp.kt           # 导航栏与弹窗宿主
    └── screens/                  # BindScreen / InstallScreen / UninstallScreen / LogScreen
```

本地构建与测试（JDK 21 / Android SDK `compileSdk 36` / Gradle 8.14）：

```powershell
gradle testDebugUnitTest assembleDebug
```

详见 [CONTRIBUTING.md](CONTRIBUTING.md)。

---

## 致谢与免责声明

- [sky130/Suiteki](https://github.com/sky130/Suiteki) — 小米手环 BLE 共存探测与安装协议思路参考
- [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) — Zepp OS / Huami 2021 协议研究参考
- [米坛社区（BandBBS）](https://www.bandbbs.cn/resources/categories/90/) — 小米手环 7 中文玩家社区

> 本项目为非官方开源工具，与小米（Xiaomi）/ 华米（Zepp Health）无隶属关系。刷写第三方小程序、表盘或固件存在一定风险，刷写固件（`0xFD`）前请务必确认型号匹配且电量充足。

如果 **MiBand7Box（米环7工具箱）** 帮你保住了小爱同学、省掉了抓包提取密钥的麻烦，欢迎点个 **Star ⭐** 让更多手环 7 玩家看到它！

## License

[MIT License](LICENSE)
