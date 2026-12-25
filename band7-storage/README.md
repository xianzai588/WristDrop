# 腕落存储（WristDrop Storage）

配套 **小米手环 7（Zepp OS 1.0）** 的轻量端侧小程序，用于在不恢复出厂设置、不动蓝牙配对和系统组件的前提下：

1. **查看真实剩余空间**：调用 `hmSetting.getDiskInfo()` 显示总容量、真实剩余空间、表盘/小程序/系统/其他缓存占用。
2. **安全扫描残留文件**：检查 `/storage/js_apps/*.del`、`/storage/js_watchfaces/*.del` 与孤立的 `/storage/js_apps/data/<ID>`（对应小程序目录已不存在时才判定为孤立数据）。默认只读展示，点击「清理全部残留 → 确认清理」后才执行删除，绝不碰系统目录或已安装小程序。
3. **小程序占用排行**：读取 `/storage/js_apps/` 下各应用名称与总大小（程序 + 数据），按从大到小排序，方便回手机端「腕落」管理页卸载占用大的软件。

## 构建

```powershell
python band7-storage/build.py
```

输出文件：`band7-storage/dist/wristdrop-storage.bin`（直接用腕落选择安装即可）。

> 注：不同固件版本对 `hmFS.readdir` 跨目录访问权限可能不同；若某固件禁止跨目录读取，首页 `getDiskInfo()` 真实容量仍可正常显示，扫描与排行页会提示当前固件未开放权限。
