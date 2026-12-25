# MiBand7Box 真实增长与推广物料包（可直接复制发布）

> GitHub Star、Watch、Fork 只能靠**精准触达真实用户 + 高转化仓库首页**获得，禁止刷星或脚本互粉。以下是为你准备好的即用文案和执行清单。

---

## 0. 你只需手动点 1 次的 GitHub 设置（最重要）

GitHub API 不支持直接上传仓库分享封面图，请花 10 秒手动完成：
1. 打开 `https://github.com/xianzai588/MiBand7Box/settings`
2. 找到 **Social preview** → 点击 **Edit** → **Upload an image...**
3. 上传仓库里的 **`docs/social-preview.png`**（1280×640，已按 GitHub 规范做好）
4. 保存后，任何人把你的链接发到微信、QQ、Telegram、Reddit、X、V2EX、米坛时，都会显示精美的预览卡片！

---

## 1. 米坛社区（BandBBS）手环 7 专区发帖文案

**建议板块**：小米手环 7 专区 / 工具资源
**标题**：
`[开源工具] 米环7工具箱：不用AuthKey、不掉小爱同学的蓝牙直装神器（表盘/小程序/卸载）`

**正文**：
```markdown
玩小米手环 7 的朋友应该都遇到过一个很烦的问题：
用某些第三方工具蓝牙装完表盘/小程序，回小米运动健康看能读电量，但**改设置不生效、小爱同学也唤醒不了了**。

原因是很多工具连上手环后强行重做 `0x0082` 密钥握手，把官方 App 的加密会话顶掉了。

所以我用原生 Kotlin + Jetpack Compose 写并开源了一个专门给小米手环 7 用的工具：**MiBand7Box（米环7工具箱）**

### 核心亮点
- **共存直连（默认不抢会话）**：先探测复用官方 App 已建立的 `0xD2` 会话，不干扰官方设置和小爱同学
- **免登录、免抓包、免 AuthKey**：保持「小米运动健康」或「Zepp Life」后台连着手环，打开点一下直接连
- **只认小米手环 7**：自动过滤耳机、手表、体脂秤和手环 7 Pro / 8 / 9 / 10，防止误连误刷
- **支持 `.bin` / `.zip` / `.zab` / 固件**：自动解析中文名称、作者、版本号和图标预览
- **管理与卸载**：安装自动记录，旧工具装的也支持手动标注归类
- **完全开源免费**：MIT 协议，无广告、无后台上报，原生浅色/OLED 深色双主题

### 下载与开源地址
- GitHub 仓库：https://github.com/xianzai588/MiBand7Box
- 最新 APK 下载：https://github.com/xianzai588/MiBand7Box/releases/latest

如果帮你保住了小爱同学，麻烦顺手点个 Star ⭐ 支持一下，也欢迎在 Issues 里提交你的手环固件/手机型号兼容性实测！
```

---

## 2. 酷安（Coolapk）图文动态文案

```text
#小米手环7 #开源软件 #工具推荐

做了一个开源免费、无广告的小米手环 7 原生 Android 安装工具「米环7工具箱 (MiBand7Box)」，专治装完表盘/小程序后「小爱同学失效、官方设置不生效」的痛点！

亮点速览：
✅ 共存直连，复用小米运动健康/Zepp Life 会话，不掉小爱
✅ 不用登录账号、不用折腾 AuthKey 提取
✅ 扫描自动过滤耳机/手表/其他代际，只认手环 7
✅ 自动识别 .bin / .zip / .zab / 固件并预览中文信息
✅ 支持查看、标注、卸载；MIT 开源零广告

项目地址：github.com/xianzai588/MiBand7Box
欢迎试用反馈，觉得好用求个 Star 支持~
```

---

## 3. V2EX（`/go/create` 或 `/go/android`）技术分享帖

**标题**：`开源了小米手环 7 原生安装工具 MiBand7Box：用 0xD2 共存探测避免抢占官方 BLE 会话`

**正文**：
```text
给小米手环 7 装第三方表盘/小程序时，不少工具会强行重跑 0x0082 握手，导致小米运动健康/Zepp Life 的加密会话失效（症状：能读电量，但设置不生效、小爱同学哑火）。

周末整理开源了 MiBand7Box（Kotlin + Jetpack Compose + Material 3）：
1. 默认先做 0xD2 会话探测复用官方连接，跳过 0x0082；按端点严格过滤 0017 ACK，断开不关闭远端 CCCD。
2. 华米 2021 / Zepp OS 协议层（protocol/）纯 Kotlin 零 Android 依赖，带 JVM 单元测试和 GitHub Actions CI。
3. 修正了 260/261/262/263 deviceSource 与 NFC/标准版映射。
4. 正在规划 values-en/ 英文界面和 Share Intent，欢迎有兴趣的朋友 Fork / PR。

仓库：https://github.com/xianzai588/MiBand7Box
```

---

## 4. Reddit (`r/miband`) 英文帖文案

**Title**：`[Open Source] MiBand7Box — Coexistence-first Xiaomi Smart Band 7 Watchface & Mini-App Installer (No AuthKey, Native Kotlin/Compose)`

**Body**：
```markdown
Hi everyone! I just open-sourced **MiBand7Box**, a native Android (Kotlin + Jetpack Compose) installer specifically for the **Xiaomi Smart Band 7** (Standard & NFC, CN/Global).

Why I built it:
Many third-party installers force a new `0x0082` handshake over the shared BLE link, breaking the official **Mi Fitness / Zepp Life** session (settings stop applying, XiaoAI breaks).

What MiBand7Box does differently:
- **Coexistence-first (`0xD2` probe)**: Reuses the active official app session — no AuthKey extraction, no account login, no root required.
- **Band 7-only BLE scanner**: Filters out earbuds, scales, Band 7 Pro, and newer generations.
- **Supports `.bin`, `.zip`, `.zab`, and UIHH firmware** with metadata preview & MTU 247 transfer flow control.
- **Pure Kotlin protocol core** under `protocol/` (zero Android dependencies, JVM unit tested).
- **MIT licensed**, zero ads, zero telemetry.

Caveat: the UI is currently in Simplified Chinese (`zh-CN`), and English localization (`values-en/`) is #1 on the roadmap — PRs are very welcome!

GitHub: https://github.com/xianzai588/MiBand7Box
```

---

## 5. B站 / 抖音 30 秒对比短视频脚本

- **0–3s（钩子）**：先拍“用普通工具装完表盘，对着手环喊小爱同学没反应”
- **3–10s（痛点）**：一句话解释“因为它把官方 App 的蓝牙会话顶掉了，还要你折腾 AuthKey”
- **10–22s（演示）**：打开 **米环7工具箱** → 点一下搜索只出来你的手环 7 → 选一个 `.bin` 小程序秒安装 → 小爱同学正常唤醒！
- **22–30s（转化）**：屏幕打出 `开源免费搜：MiBand7Box`，评论区置顶 GitHub Release 链接。

---

## 6. 持续积累 Star 的 3 个高回报动作

1. **补一张“已连接状态”真机截图 + 安装进度 GIF**（替换当前首页带红色权限条的截图，转化率能再涨一倍）。
2. **完成 `values-en/` 英文界面本地化**后，再发一次 Reddit `r/miband` 和 AmazfitWatchfaces 论坛，海外用户会明显增加。
3. **每次发新版本（哪怕小修复）**，把 Release 标题写清用户能感知到的变化，并在米坛原帖顶部更新日志——Watch 和复访会稳步上涨。
