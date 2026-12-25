<div align="center">

<img src="docs/icon.png" width="96" height="96" alt="手环7直装图标" />

# 手环7直装 · Band7Installer

**不影响官方 App 设置与小爱同学的小米手环 7 原生 Android 蓝牙直装工具**

默认 **共存直连** · 无需登录账号 · 无需提取密钥 · 自动过滤非手环设备 · 浅色 / 深色双主题

![Version](https://img.shields.io/badge/Release-v1.1.0-2563EB)
![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--36)-10B981?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.20-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-2563EB?logo=jetpackcompose&logoColor=white)
![Device](https://img.shields.io/badge/Device-Xiaomi%20Smart%20Band%207-FF6900)
![Tests](https://img.shields.io/badge/Unit%20Tests-23%20passed-10B981)
![License](https://img.shields.io/badge/License-MIT-blue.svg)

[下载最新 Release](https://github.com/xianzai588/Band7Installer/releases/latest) · [界面预览](#界面预览) · [核心特性](#核心特性) · [使用方式](#使用方式) · [构建与测试](#构建与测试)

</div>

---

## 为什么做「手环7直装」？

很多第三方工具连上小米手环 7 后，会在共享 BLE 链路上**强行重新执行 `0x0082` 密钥握手**，覆盖掉官方 App（小米运动健康 / Zepp Life）的加密会话，导致官方页面**能读到电量但设置不生效、手环小爱同学无法唤醒**。

**手环7直装** 从产品和协议两层彻底解决这个问题：

- **共存优先（默认永不抢占会话）**：先探测复用官方 App 已建立的认证会话（`0xD2`），跳过 `0x0082` 握手，**不干扰官方 App 设置、消息通知和小爱同学**。
- **只认小米手环 7**：扫描和已配对列表彻底屏蔽耳机、手表、体脂秤、电视、台灯等无关蓝牙设备，**点一下扫出来的手环直接连接**。
- **打开就能用，小白零门槛**：同时兼容「小米运动健康」与「Zepp Life」，首页不再堆砌账号授权/日志导入/密钥术语，日常使用只需保持官方 App 后台已连接。

---

## 界面预览

| 手环（浅色） | 安装（浅色） | 管理（浅色） | 手环（深色） |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home-light.png" width="210" alt="手环页浅色" /> | <img src="docs/screenshots/install-light.png" width="210" alt="安装页浅色" /> | <img src="docs/screenshots/manage-light.png" width="210" alt="管理页浅色" /> | <img src="docs/screenshots/home-dark.png" width="210" alt="手环页深色" /> |

---

## 核心特性

### 1. 共存直连，保护小爱同学与官方设置
- 连接时先执行 `0xD2` 会话探测（失败自动间隔 `400ms` 重试一次），复用官方 App 已建立的认证状态。
- 严格按请求端点过滤 `0017` 通知的 `ACK`，断开时绝不关闭远端 CCCD 通知，不误伤官方通道。
- 仅在「连接设置」内保留默认关闭的 **「无官方 App 时独立连接」** 开关，留给彻底未安装官方 App 的高级用户兜底。

### 2. 专为小米手环 7 打造的蓝牙扫描与识别
- 仅保留精确手环 7 名称特征（`band 7` / `手环 7` / `M2129` / `M2130` / `L66`）及华米手环专属特征（`0xFEE0` / `0x0157`），排除 `7 Pro`、手环 3–10 代及其他无关设备。
- **已修正华米 `deviceSource` 型号映射**：
  - `260` / `M2130B1` → 小米手环 7 NFC 版（国行）
  - `261` → 小米手环 7 NFC 版（海外）
  - `262` / `M2129B1` → 小米手环 7（标准版，国行）
  - `263` → 小米手环 7（海外标准版）

### 3. 自动识别安装与进度流控
- 自动识别 `.bin`（含 ZIP 结构编译包）、`.zip` 包装包、`.zab` 应用包和 UIHH 固件包（刷固件强制二次确认）。
- 自动读取 `app.json` / `manifest.json` 中的 `i18n["zh-CN"]` 中文名称、描述、作者、版本号、ID 与图标预览。
- 协商高 MTU（`247`，失败回退 `23`），按手环 `0x10 0xD0` 返回分块和 `0x10 0xD4 <offset>` 驱动写入，支持随时取消。
- 内置精选资源站入口（米坛社区手环 7 专区 `categories/90`、AmazfitWatchfaces 手环 7、mmk.pw）。

### 4. 管理与卸载：本地记录 + 手动标注归类
- 通过本 App 安装过的内容会自动记录名称、类型、描述、作者、图标与时间。
- 对于更早通过其他工具或替换法安装的旧内容（ID 可能仍为官方底包 ID），支持在卸载页直接点击 **「标注类型」/ 编辑**，手动归类为 **小程序** 或 **表盘** 并备注名称与型号，持久化保存。

### 5. 全套统一视觉与深色模式
- 钴蓝 `#2563EB` + 小米橙 `#FF6900` 极简配色体系，图标与 App 主视觉完全同源（含 Android 13+ `<monochrome>` 单色桌面图标）。
- 完整适配浅色与 OLED 深色模式，已在 Android 模拟器（Pixel 8）实机截图逐页核对字体、图标、对比度与换行。

---

## 使用方式

1. 保持手机上的 **「小米运动健康」** 或 **「Zepp Life」** 在后台连着小米手环 7。
2. 打开 **手环7直装** → 点击 **「搜索并连接手环 7」**（或直接点击已配对列表中的手环 7）。
3. 切到 **「安装」** 选择 `.bin` / `.zip` / `.zab` 文件即可一键直装；切到 **「管理」** 查看、标注或卸载内容。

> 如极少数情况下手环无法直接连接，可在首页展开 **「无法直连？其他绑定方式（可选）」**，按需使用手动 MAC、Zepp Life 授权/邮箱或小米运动健康日志包提取密钥。

---

## 架构与目录结构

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
    ├── components/Band7Visual.kt # 与桌面图标同源的手环 7 胶囊图示
    ├── InstallerViewModel.kt     # 状态编排
    ├── InstallerApp.kt           # 导航栏与弹窗宿主
    └── screens/                  # BindScreen / InstallScreen / UninstallScreen / LogScreen
```

---

## 构建与测试

环境要求：JDK 21、Android SDK（`compileSdk 36`，`minSdk 26`）、Gradle 8.14。

```powershell
$env:JAVA_HOME = "C:\KAIFA\tools\jdk-21"
$env:ANDROID_HOME = "C:\Users\Xianzai\AppData\Local\Android\Sdk"
gradle testDebugUnitTest assembleDebug
```

当前单元测试状态：**`23 / 23` 全部通过（`0` 失败）**。

---

## 致谢与免责声明

- [sky130/Suiteki](https://github.com/sky130/Suiteki) — 小米手环 BLE 共存探测与安装协议思路参考
- [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) — Zepp OS / Huami 2021 协议研究参考
- [米坛社区（BandBBS）](https://www.bandbbs.cn/resources/categories/90/) — 小米手环 7 中文玩家社区

> 本应用无任何自建后端与数据上报。刷写第三方小程序、表盘或固件存在一定风险，刷写固件（`0xFD`）前请务必确认型号匹配且电量充足。

## License

[MIT License](LICENSE)
