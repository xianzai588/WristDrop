# 腕落存储（WristDrop Storage）

配套 **小米手环 7（Zepp OS 1.0）** 的轻量端侧小程序，用于在不恢复出厂设置、不动蓝牙配对和系统组件的前提下：

1. **查看真实剩余空间**：调用 `hmSetting.getDiskInfo()` 显示总容量、真实剩余空间、表盘/小程序/系统/其他缓存占用。
2. **深度安全残留扫描**：覆盖 `/storage` 根目录、`/storage/js_apps`、`/storage/js_apps/data`、`/storage/js_watchfaces`、`/storage/js_watchfaces/data`、已安装小程序 `assets/temp_*.png` 预览图缓存，以及 `tmp`/`temp`/`log`/`logs`/`cache` 目录。仅对严格白名单项（`.del`/`.tmp`、已校验的孤立应用/表盘数据、无 `app.json`/`app.json.bak`/`app.js`/`app.bin` 的残缺安装壳、工具箱临时图缓存及日志/临时目录下明确 `.tmp`/`.del`/`.log` 文件）开放二次确认清理；系统缓存/日志其余项仅只读提示。
3. **全盘 `/storage` 目录透视（只读）**：列出 `/storage` 根目录下所有子目录及体积排行，快速看清“其他/缓存”占用来源，点击 `js_apps` / `js_watchfaces` 可直达对应排行页。
4. **小程序占用排行**：读取 `/storage/js_apps/` 下各应用名称（兼容 `app.json` 与 `app.json.bak`），拆开展示**本体大小**与**数据大小**，并支持对有本地数据的第三方小程序二次确认**仅清空数据/缓存**（不卸载本体）。
5. **表盘占用排行（只读）**：读取 `/storage/js_watchfaces/` 下各第三方表盘的名称与体积排行，方便回手环表盘列表或手机端「腕落」删除大表盘。

## 构建

```powershell
python band7-storage/build.py
```

输出文件：`band7-storage/dist/wristdrop-storage.bin`（直接用腕落选择安装即可）。
