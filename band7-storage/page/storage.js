// @inject utils/fs.js

function getStorageDirHint(name, isDir) {
  var low = String(name || "").toLowerCase();
  if (low === "js_apps") return "第三方小程序 · 点此查看";
  if (low === "js_watchfaces") return "第三方表盘 · 点此查看";
  if (low === "data") return "系统/运行数据";
  if (low === "res" || low === "resource" || low === "resources") return "系统资源";
  if (low === "log" || low === "logs") return "系统日志";
  if (low === "tmp" || low === "temp" || low === "cache") return "临时/缓存";
  if (low === "music" || low === "audio") return "音频文件";
  if (low === "sport" || low === "health" || low === "db") return "健康运动数据";
  if (low === "watchface" || low === "watchfaces" || low === "dial") return "系统表盘资源";
  if (low === "font" || low === "fonts") return "系统字体";
  return isDir ? "系统目录 · 只读" : "根文件 · 只读";
}

function loadStorageRoot() {
  resetProbeLog();
  var rootRes = fsListDetailed("/storage", true);
  if (!rootRes.ok || !rootRes.entries) return null;

  // Prime stat using js_apps if available
  var appRes = fsListDetailed("/storage/js_apps", false);
  var statOk = isStatVerified(appRes.ok ? appRes.entries : null);

  var entries = rootRes.entries;
  var items = [];
  var totalBytes = 0;
  var anyTruncated = false;

  for (var i = 0; i < entries.length; i++) {
    var name = entries[i];
    if (!name || name === "." || name === "..") continue;
    var fullPath = "/storage/" + name;
    var isDir = statOk ? fsIsDir(fullPath) : true;
    var sizeInfo = statOk ? fsDirSizeInfo(fullPath, 300) : { bytes: 0, truncated: false };
    totalBytes += sizeInfo.bytes;
    if (sizeInfo.truncated) anyTruncated = true;

    items.push({
      name: name,
      path: fullPath,
      isDir: isDir,
      hint: getStorageDirHint(name, isDir),
      bytes: sizeInfo.bytes,
      truncated: sizeInfo.truncated
    });
  }

  items.sort(function (a, b) {
    return b.bytes - a.bytes;
  });

  return {
    items: items,
    statOk: statOk,
    totalBytes: totalBytes,
    anyTruncated: anyTruncated
  };
}

function renderStorage() {
  hmUI.setStatusBarVisible(false);
  hmUI.setLayerScrolling(true);
  bindBackGesture();
  keepScreenAwake(60);

  var y = 34;
  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 28,
    color: CLR_TEXT,
    text_size: 20,
    align_h: hmUI.align.CENTER_H,
    text: "全盘目录"
  });
  y += 34;

  var result = loadStorageRoot();
  if (!result) {
    renderDiagView(y, "无法读取 /storage 目录\n以下为实测诊断信息");
    return;
  }

  var items = result.items;
  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 36,
    color: CLR_SUB,
    text_size: 12,
    text_style: hmUI.text_style.WRAP,
    align_h: hmUI.align.CENTER_H,
    text: "/storage 共 " + items.length + " 项\n" + (result.statOk
      ? ("已统计 " + formatBytes(result.totalBytes) + (result.anyTruncated ? "+" : ""))
      : "只读查看 · 无法读大小")
  });
  y += 42;

  var maxShow = items.length > 24 ? 24 : items.length;
  for (var i = 0; i < maxShow; i++) {
    var it = items[i];
    var low = String(it.name).toLowerCase();
    var jumpUrl = low === "js_apps" ? "page/apps" : (low === "js_watchfaces" ? "page/watchfaces" : null);

    var bg = hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: 54,
      radius: 12,
      color: CLR_CARD
    });

    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 6,
      w: 88,
      h: 22,
      color: jumpUrl ? CLR_BLUE : CLR_TEXT,
      text_size: 14,
      text: it.name
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 94,
      y: y + 6,
      w: CONTENT_W - 104,
      h: 22,
      color: i === 0 && result.statOk ? CLR_ORANGE : CLR_TEXT,
      text_size: 13,
      align_h: hmUI.align.RIGHT,
      text: result.statOk ? formatSizeInfo(it) : "未知"
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 30,
      w: CONTENT_W - 20,
      h: 18,
      color: CLR_SUB,
      text_size: 11,
      text: it.hint
    });

    if (jumpUrl) {
      (function (targetUrl) {
        bg.addEventListener(hmUI.event.CLICK_UP, function () {
          hmApp.gotoPage({ url: targetUrl });
        });
      })(jumpUrl);
    }

    y += 62;
  }

  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y + 4,
    w: CONTENT_W,
    h: 48,
    color: CLR_SUB,
    text_size: 12,
    text_style: hmUI.text_style.WRAP,
    align_h: hmUI.align.CENTER_H,
    text: "系统目录仅只读展示\n不改动系统与蓝牙\n带+号表示文件较多已截断"
  });
  drawSpacer(y + 58, 36);
}

var __$$app$$__ = __$$hmAppManager$$__.currentApp;
var __$$module$$__ = __$$app$$__.current;
__$$module$$__.module = DeviceRuntimeCore.Page({
  onInit: function () {
    try {
      renderStorage();
    } catch (e) {
      try {
        hmUI.createWidget(hmUI.widget.TEXT, {
          x: PAD_X, y: 60, w: CONTENT_W, h: 220,
          color: CLR_RED, text_size: 14, text_style: hmUI.text_style.WRAP,
          align_h: hmUI.align.CENTER_H, text: "运行出错:\n" + String(e)
        });
      } catch (ignore) {}
    }
  },
  onDestroy: function () {
    releaseScreenAwake();
    unbindBackGesture();
  }
});
