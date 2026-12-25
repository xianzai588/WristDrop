// @inject utils/fs.js

function loadAppsRanked() {
  resetProbeLog();
  var appRes = fsListDetailed("/storage/js_apps", true);
  if (!appRes.ok || !appRes.entries) return null;

  var statOk = isStatVerified(appRes.entries);
  ensureOpenStrategy(appRes.entries);

  var dataMap = {};
  var dataRes = fsListDetailed("/storage/js_apps/data", true);
  if (dataRes.ok && dataRes.entries) {
    for (var d = 0; d < dataRes.entries.length; d++) {
      var dn = dataRes.entries[d];
      if (!dn || dn === "." || dn === "..") continue;
      if (/\.(del|tmp)$/i.test(dn)) continue;
      dataMap[String(dn).toUpperCase()] = dn;
    }
  }

  var entries = appRes.entries;
  var list = [];
  var sumBytes = 0;
  var selfId = getSelfIdHex();

  for (var i = 0; i < entries.length; i++) {
    var dirname = entries[i];
    if (!dirname || dirname === "data" || dirname === "." || dirname === "..") continue;
    if (/\.(del|tmp)$/i.test(dirname)) continue;

    var appPath = "/storage/js_apps/" + dirname;
    var upper = String(dirname).toUpperCase();
    var realDataDir = dataMap[upper] || null;
    var appInfo = statOk ? fsDirSizeInfo(appPath, 300) : { bytes: 0, truncated: false };
    var dataInfo = (statOk && realDataDir)
      ? fsDirSizeInfo("/storage/js_apps/data/" + realDataDir, 200)
      : { bytes: 0, truncated: false };

    var jsonText = fsReadText(appPath + "/app.json", 2048);
    if (!jsonText) {
      // Hidden apps (e.g. via Band Manager Pro) keep metadata in app.json.bak
      jsonText = fsReadText(appPath + "/app.json.bak", 2048);
    }
    var name = extractAppNameFromJson(jsonText, dirname);
    var total = appInfo.bytes + dataInfo.bytes;
    sumBytes += total;

    list.push({
      id: dirname,
      name: name,
      appSize: appInfo.bytes,
      dataSize: dataInfo.bytes,
      dataDir: realDataDir,
      canClearData: Boolean(realDataDir && upper !== selfId && (dataInfo.bytes > 0 || !statOk)),
      total: total,
      truncated: appInfo.truncated || dataInfo.truncated
    });
  }

  list.sort(function (a, b) {
    return b.total - a.total;
  });
  return {
    list: list,
    statOk: statOk,
    sumBytes: sumBytes
  };
}

function renderClearConfirm(dataDir, appName, dataBytes) {
  hmUI.setStatusBarVisible(false);
  hmUI.setLayerScrolling(true);
  bindBackGesture();
  keepScreenAwake(60);

  var y = 40;
  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 28,
    color: CLR_TEXT,
    text_size: 19,
    align_h: hmUI.align.CENTER_H,
    text: "清空软件数据"
  });
  y += 38;

  hmUI.createWidget(hmUI.widget.FILL_RECT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 122,
    radius: 14,
    color: CLR_CARD
  });
  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X + 10,
    y: y + 12,
    w: CONTENT_W - 20,
    h: 98,
    color: CLR_TEXT,
    text_size: 13,
    text_style: hmUI.text_style.WRAP,
    align_h: hmUI.align.CENTER_H,
    align_v: hmUI.align.CENTER_V,
    text: "仅清空「" + appName + "」的本地数据/缓存（约 " + formatBytes(dataBytes) + "），不会卸载小程序本体。"
  });
  y += 136;

  hmUI.createWidget(hmUI.widget.BUTTON, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 44,
    radius: 14,
    normal_color: CLR_RED,
    press_color: CLR_RED_DARK,
    color: CLR_TEXT,
    text_size: 15,
    text: "确认清空数据",
    click_func: function () {
      var target = "/storage/js_apps/data/" + dataDir;
      var ok = false;
      if (isSafeAppDataDir(target)) {
        ok = fsRemoveTreeSafe(target, 0);
      }
      hmApp.reloadPage({
        url: "page/apps",
        param: "cleared:" + (ok ? "1" : "0") + ":" + dataBytes + ":" + appName
      });
    }
  });
  y += 54;

  hmUI.createWidget(hmUI.widget.BUTTON, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 40,
    radius: 14,
    normal_color: CLR_CARD,
    press_color: CLR_BORDER,
    color: CLR_TEXT,
    text_size: 15,
    text: "取消",
    click_func: function () {
      hmApp.reloadPage({ url: "page/apps" });
    }
  });
  drawSpacer(y + 56, 36);
}

function renderApps(bannerMsg) {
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
    text: "小程序排行"
  });
  y += 34;

  if (bannerMsg) {
    hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: 66,
      radius: 14,
      color: CLR_CARD
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 8,
      w: CONTENT_W - 20,
      h: 50,
      color: CLR_GREEN,
      text_size: 13,
      text_style: hmUI.text_style.WRAP,
      align_h: hmUI.align.CENTER_H,
      align_v: hmUI.align.CENTER_V,
      text: bannerMsg
    });
    y += 78;
  }

  var result = loadAppsRanked();
  if (!result) {
    renderDiagView(y, "无法读取小程序目录\n以下为实测诊断信息");
    return;
  }

  var apps = result.list;
  if (apps.length === 0) {
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X,
      y: y + 16,
      w: CONTENT_W,
      h: 60,
      color: CLR_SUB,
      text_size: 14,
      align_h: hmUI.align.CENTER_H,
      text: "未检测到第三方小程序"
    });
    drawSpacer(y + 90, 36);
    return;
  }

  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 22,
    color: CLR_SUB,
    text_size: 12,
    align_h: hmUI.align.CENTER_H,
    text: "共 " + apps.length + " 个 · " + (result.statOk ? formatBytes(result.sumBytes) : "无法读大小")
  });
  y += 26;

  var maxShow = apps.length > 20 ? 20 : apps.length;
  for (var i = 0; i < maxShow; i++) {
    var a = apps[i];
    var cardH = a.canClearData ? 80 : 66;
    hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: cardH,
      radius: 12,
      color: CLR_CARD
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 6,
      w: 92,
      h: 22,
      color: CLR_TEXT,
      text_size: 14,
      text: a.name
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 96,
      y: y + 6,
      w: CONTENT_W - 106,
      h: 22,
      color: i === 0 && result.statOk ? CLR_ORANGE : CLR_TEXT,
      text_size: 12,
      align_h: hmUI.align.RIGHT,
      text: result.statOk ? (formatBytes(a.total) + (a.truncated ? "+" : "")) : "未知"
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 29,
      w: CONTENT_W - 20,
      h: 16,
      color: CLR_SUB,
      text_size: 11,
      text: result.statOk
        ? ("本体 " + formatBytes(a.appSize) + " · 数据 " + (a.dataSize > 0 ? formatBytes(a.dataSize) : "无"))
        : ("ID " + a.id)
    });

    if (a.canClearData) {
      hmUI.createWidget(hmUI.widget.TEXT, {
        x: PAD_X + 10,
        y: y + 52,
        w: 84,
        h: 18,
        color: CLR_SYSTEM,
        text_size: 10,
        text: a.id
      });
      (function (item) {
        hmUI.createWidget(hmUI.widget.BUTTON, {
          x: PAD_X + CONTENT_W - 64,
          y: y + 50,
          w: 56,
          h: 22,
          radius: 8,
          normal_color: CLR_BORDER,
          press_color: CLR_RED_DARK,
          color: CLR_ORANGE,
          text_size: 11,
          text: "清数据",
          click_func: function () {
            hmApp.reloadPage({
              url: "page/apps",
              param: "clear:" + item.dataDir + ":" + item.dataSize + ":" + item.name
            });
          }
        });
      })(a);
    } else {
      hmUI.createWidget(hmUI.widget.TEXT, {
        x: PAD_X + 10,
        y: y + 46,
        w: CONTENT_W - 20,
        h: 16,
        color: CLR_SYSTEM,
        text_size: 10,
        text: a.id
      });
    }

    y += cardH + 8;
  }

  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y + 4,
    w: CONTENT_W,
    h: 36,
    color: CLR_SUB,
    text_size: 12,
    text_style: hmUI.text_style.WRAP,
    align_h: hmUI.align.CENTER_H,
    text: "如需卸载请在手机\n「腕落」管理页操作"
  });
  drawSpacer(y + 46, 36);
}

var __$$app$$__ = __$$hmAppManager$$__.currentApp;
var __$$module$$__ = __$$app$$__.current;
__$$module$$__.module = DeviceRuntimeCore.Page({
  onInit: function (param) {
    try {
      if (param && param.indexOf("clear:") === 0) {
        var p1 = param.indexOf(":", 6);
        var p2 = p1 > 0 ? param.indexOf(":", p1 + 1) : -1;
        if (p1 > 0 && p2 > 0) {
          var dir = param.substring(6, p1);
          var bytes = Number(param.substring(p1 + 1, p2)) || 0;
          var name = param.substring(p2 + 1) || dir;
          renderClearConfirm(dir, name, bytes);
          return;
        }
      }
      var banner = "";
      if (param && param.indexOf("cleared:") === 0) {
        var c1 = param.indexOf(":", 8);
        var c2 = c1 > 0 ? param.indexOf(":", c1 + 1) : -1;
        if (c1 > 0 && c2 > 0) {
          var okFlag = param.substring(8, c1) === "1";
          var freed = Number(param.substring(c1 + 1, c2)) || 0;
          var cname = param.substring(c2 + 1) || "";
          banner = okFlag
            ? ("已清空「" + cname + "」数据\n约释放 " + formatBytes(freed))
            : ("未能清空「" + cname + "」数据");
        }
      }
      renderApps(banner);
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
