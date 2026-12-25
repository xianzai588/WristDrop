// @inject utils/fs.js

function scanAllLeftovers() {
  resetProbeLog();
  var found = [];
  var notices = [];
  var canAccessFs = false;
  var scannedDirs = 0;

  // 1) /storage/js_apps: .del / .tmp, broken install shells, and assets/temp_*.png preview cache
  var appRes = fsListDetailed("/storage/js_apps", true);
  var statOk = isStatVerified(appRes.ok ? appRes.entries : null);
  var installedApps = {};
  var activeAppFolders = [];
  var selfId = getSelfIdHex();

  if (appRes.ok && appRes.entries) {
    canAccessFs = true;
    scannedDirs++;
    var appEntries = appRes.entries;
    for (var i = 0; i < appEntries.length; i++) {
      var name = appEntries[i];
      if (!name || name === "data" || name === "." || name === "..") continue;
      var appPath = "/storage/js_apps/" + name;

      if (/\.(del|tmp)$/i.test(name)) {
        if (isSafeJunkPath(appPath)) {
          found.push({
            path: appPath,
            label: name,
            kind: "卸载/临时残留",
            size: statOk ? fsDirSize(appPath, 0) : 0
          });
        }
        continue;
      }

      var upper = String(name).toUpperCase();
      installedApps[upper] = true;

      if (statOk && upper !== selfId && /^[0-9A-Fa-f]{4,8}$/.test(name) && fsIsDir(appPath)) {
        if (isBrokenAppShell(appPath)) {
          if (isSafeJunkPath(appPath)) {
            found.push({
              path: appPath,
              label: name,
              kind: "残缺安装壳",
              size: fsDirSize(appPath, 0)
            });
          }
          continue;
        }
        if (!fsExists(appPath + "/app.json") && !fsExists(appPath + "/app.json.bak")) {
          notices.push({
            label: "js_apps/" + name,
            kind: "缺app.json · 建议核查",
            size: fsDirSize(appPath, 0)
          });
        }
      }
      activeAppFolders.push(name);
    }

    // Check assets/temp_*.png inside installed apps (e.g. Toolbox preview temp files)
    if (statOk) {
      for (var a = 0; a < activeAppFolders.length; a++) {
        var assetsPath = "/storage/js_apps/" + activeAppFolders[a] + "/assets";
        var assetsRes = fsListDetailed(assetsPath, false);
        if (!assetsRes.ok || !assetsRes.entries) continue;
        scannedDirs++;
        for (var t = 0; t < assetsRes.entries.length; t++) {
          var fname = assetsRes.entries[t];
          if (!fname || !/^temp_[0-9A-Za-z_-]+\.png$/i.test(fname)) continue;
          var tmpImg = assetsPath + "/" + fname;
          if (isSafeJunkPath(tmpImg)) {
            found.push({
              path: tmpImg,
              label: activeAppFolders[a] + "/" + fname,
              kind: "预览图缓存",
              size: fsDirSize(tmpImg, 0)
            });
          }
        }
      }
    }
  }

  // 2) /storage/js_apps/data: .del / .tmp + verified orphan app data
  var dataRes = fsListDetailed("/storage/js_apps/data", true);
  if (dataRes.ok && dataRes.entries) {
    canAccessFs = true;
    scannedDirs++;
    var dataEntries = dataRes.entries;
    for (var j = 0; j < dataEntries.length; j++) {
      var did = dataEntries[j];
      if (!did || did === "." || did === "..") continue;
      var dPath = "/storage/js_apps/data/" + did;

      if (/\.(del|tmp)$/i.test(did)) {
        if (isSafeJunkPath(dPath)) {
          found.push({
            path: dPath,
            label: "data/" + did,
            kind: "数据临时残留",
            size: statOk ? fsDirSize(dPath, 0) : 0
          });
        }
        continue;
      }

      if (appRes.ok && statOk) {
        var dUpper = String(did).toUpperCase();
        if (dUpper === selfId) continue;
        if (!installedApps[dUpper] && isSafeJunkPath(dPath)) {
          found.push({
            path: dPath,
            label: did,
            kind: "孤立应用数据",
            size: fsDirSize(dPath, 0)
          });
        }
      }
    }
  }

  // 3) /storage/js_watchfaces + /storage/js_watchfaces/data
  var wfRes = fsListDetailed("/storage/js_watchfaces", true);
  var installedWfs = {};
  if (wfRes.ok && wfRes.entries) {
    canAccessFs = true;
    scannedDirs++;
    var wfEntries = wfRes.entries;
    for (var k = 0; k < wfEntries.length; k++) {
      var wname = wfEntries[k];
      if (!wname || wname === "data" || wname === "." || wname === "..") continue;
      var wfPath = "/storage/js_watchfaces/" + wname;
      if (/\.(del|tmp)$/i.test(wname)) {
        if (isSafeJunkPath(wfPath)) {
          found.push({
            path: wfPath,
            label: wname,
            kind: "表盘残留",
            size: statOk ? fsDirSize(wfPath, 0) : 0
          });
        }
      } else {
        installedWfs[String(wname).toUpperCase()] = true;
      }
    }
  }

  var wfDataRes = fsListDetailed("/storage/js_watchfaces/data", false);
  if (wfDataRes.ok && wfDataRes.entries) {
    canAccessFs = true;
    scannedDirs++;
    var wfDataEntries = wfDataRes.entries;
    for (var wd = 0; wd < wfDataEntries.length; wd++) {
      var wdid = wfDataEntries[wd];
      if (!wdid || wdid === "." || wdid === "..") continue;
      var wdPath = "/storage/js_watchfaces/data/" + wdid;
      if (/\.(del|tmp)$/i.test(wdid)) {
        if (isSafeJunkPath(wdPath)) {
          found.push({
            path: wdPath,
            label: "wf/" + wdid,
            kind: "表盘临时残留",
            size: statOk ? fsDirSize(wdPath, 0) : 0
          });
        }
      } else if (wfRes.ok && statOk && !installedWfs[String(wdid).toUpperCase()] && isSafeJunkPath(wdPath)) {
        found.push({
          path: wdPath,
          label: wdid,
          kind: "孤立表盘数据",
          size: fsDirSize(wdPath, 0)
        });
      }
    }
  }

  // 4) /storage root: root .del/.tmp files + log/tmp/temp/cache directories
  var rootRes = fsListDetailed("/storage", false);
  if (rootRes.ok && rootRes.entries) {
    canAccessFs = true;
    scannedDirs++;
    var rootEntries = rootRes.entries;
    for (var r = 0; r < rootEntries.length; r++) {
      var rname = rootEntries[r];
      if (!rname || rname === "." || rname === "..") continue;
      var rPath = "/storage/" + rname;
      var rLow = String(rname).toLowerCase();

      if (/\.(del|tmp)$/i.test(rname) && isSafeJunkPath(rPath)) {
        found.push({
          path: rPath,
          label: rname,
          kind: "根目录临时文件",
          size: statOk ? fsDirSize(rPath, 0) : 0
        });
        continue;
      }

      if (rLow === "tmp" || rLow === "temp" || rLow === "log" || rLow === "logs" || rLow === "cache") {
        var subRes = fsListDetailed(rPath, false);
        if (!subRes.ok || !subRes.entries) continue;
        scannedDirs++;
        var nonCleanBytes = 0;
        var nonCleanCount = 0;
        for (var s = 0; s < subRes.entries.length; s++) {
          var sname = subRes.entries[s];
          if (!sname || sname === "." || sname === "..") continue;
          var sPath = rPath + "/" + sname;
          if (rLow !== "cache" && /\.(tmp|del|log)$/i.test(sname) && isSafeJunkPath(sPath)) {
            found.push({
              path: sPath,
              label: rname + "/" + sname,
              kind: rLow.indexOf("log") === 0 ? "日志残留" : "临时文件",
              size: statOk ? fsDirSize(sPath, 0) : 0
            });
          } else {
            nonCleanCount++;
            if (statOk) nonCleanBytes += fsDirSize(sPath, 0);
          }
        }
        if (nonCleanCount > 0) {
          notices.push({
            label: "/" + rname + " (" + nonCleanCount + "项)",
            kind: "系统缓存/日志 · 只读",
            size: nonCleanBytes
          });
        }
      }
    }
  }

  found.sort(function (a, b) {
    return b.size - a.size;
  });
  notices.sort(function (a, b) {
    return b.size - a.size;
  });

  return {
    canAccessFs: canAccessFs,
    scannedDirs: scannedDirs,
    statOk: statOk,
    items: found,
    notices: notices
  };
}

function renderScan(confirmMode, cleanedMsg) {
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
    text: "深度残留扫描"
  });
  y += 34;

  if (cleanedMsg) {
    hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: 74,
      radius: 14,
      color: CLR_CARD
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 12,
      w: CONTENT_W - 20,
      h: 52,
      color: CLR_GREEN,
      text_size: 15,
      text_style: hmUI.text_style.WRAP,
      align_h: hmUI.align.CENTER_H,
      align_v: hmUI.align.CENTER_V,
      text: cleanedMsg
    });
    y += 88;
  }

  var res = scanAllLeftovers();
  var items = res.items;
  var notices = res.notices;

  if (!res.canAccessFs) {
    renderDiagView(y, "未能读取存储目录\n以下为实测诊断信息");
    return;
  }

  if (items.length === 0) {
    hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: 112,
      radius: 14,
      color: CLR_CARD
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 14,
      w: CONTENT_W - 20,
      h: 28,
      color: CLR_GREEN,
      text_size: 18,
      align_h: hmUI.align.CENTER_H,
      text: "很干净"
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 46,
      w: CONTENT_W - 20,
      h: 54,
      color: CLR_SUB,
      text_size: 12,
      text_style: hmUI.text_style.WRAP,
      align_h: hmUI.align.CENTER_H,
      text: "已深度扫描 " + res.scannedDirs + " 个目录\n未发现可删的残留或孤立数据"
    });
    y += 126;
  } else {
    var totalSize = 0;
    for (var i = 0; i < items.length; i++) {
      totalSize += items[i].size;
    }

    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: 44,
      color: CLR_ORANGE,
      text_size: 13,
      text_style: hmUI.text_style.WRAP,
      align_h: hmUI.align.CENTER_H,
      text: "扫描 " + res.scannedDirs + " 个目录 · 发现 " + items.length + " 项\n可安全释放 " + (res.statOk ? formatBytes(totalSize) : "未知大小")
    });
    y += 50;

    if (confirmMode) {
      hmUI.createWidget(hmUI.widget.FILL_RECT, {
        x: PAD_X,
        y: y,
        w: CONTENT_W,
        h: 98,
        radius: 14,
        color: CLR_CARD
      });
      hmUI.createWidget(hmUI.widget.TEXT, {
        x: PAD_X + 10,
        y: y + 10,
        w: CONTENT_W - 20,
        h: 78,
        color: CLR_TEXT,
        text_size: 13,
        text_style: hmUI.text_style.WRAP,
        align_h: hmUI.align.CENTER_H,
        align_v: hmUI.align.CENTER_V,
        text: "仅清理白名单内的残留、孤立数据、残缺壳与临时图缓存，绝不触碰系统与蓝牙。"
      });
      y += 110;

      hmUI.createWidget(hmUI.widget.BUTTON, {
        x: PAD_X,
        y: y,
        w: CONTENT_W,
        h: 44,
        radius: 14,
        normal_color: CLR_RED,
        press_color: CLR_RED_DARK,
        color: CLR_TEXT,
        text_size: 16,
        text: "确认清理",
        click_func: function () {
          var removed = 0;
          var freed = 0;
          for (var m = 0; m < items.length; m++) {
            var it = items[m];
            if (isSafeJunkPath(it.path)) {
              if (fsRemoveTreeSafe(it.path, 0)) {
                removed++;
                freed += it.size;
              }
            }
          }
          hmApp.reloadPage({
            url: "page/scan",
            param: "done:" + removed + ":" + freed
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
          hmApp.reloadPage({ url: "page/scan" });
        }
      });
      drawSpacer(y + 56, 36);
      return;
    }

    var maxShow = items.length > 16 ? 16 : items.length;
    for (var n = 0; n < maxShow; n++) {
      var item = items[n];
      hmUI.createWidget(hmUI.widget.FILL_RECT, {
        x: PAD_X,
        y: y,
        w: CONTENT_W,
        h: 52,
        radius: 12,
        color: CLR_CARD
      });
      hmUI.createWidget(hmUI.widget.TEXT, {
        x: PAD_X + 10,
        y: y + 6,
        w: CONTENT_W - 20,
        h: 20,
        color: CLR_TEXT,
        text_size: 13,
        text: item.label
      });
      hmUI.createWidget(hmUI.widget.TEXT, {
        x: PAD_X + 10,
        y: y + 28,
        w: 92,
        h: 18,
        color: CLR_ORANGE,
        text_size: 11,
        text: item.kind
      });
      hmUI.createWidget(hmUI.widget.TEXT, {
        x: PAD_X + 94,
        y: y + 28,
        w: CONTENT_W - 104,
        h: 18,
        color: CLR_SUB,
        text_size: 12,
        align_h: hmUI.align.RIGHT,
        text: res.statOk ? formatBytes(item.size) : "未知"
      });
      y += 60;
    }

    hmUI.createWidget(hmUI.widget.BUTTON, {
      x: PAD_X,
      y: y + 4,
      w: CONTENT_W,
      h: 44,
      radius: 14,
      normal_color: CLR_RED,
      press_color: CLR_RED_DARK,
      color: CLR_TEXT,
      text_size: 16,
      text: "清理全部残留",
      click_func: function () {
        hmApp.reloadPage({ url: "page/scan", param: "confirm" });
      }
    });
    y += 58;
  }

  // Read-only advisory items (e.g., system cache/log folders or suspicious incomplete folders)
  if (notices.length > 0) {
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X,
      y: y + 4,
      w: CONTENT_W,
      h: 24,
      color: CLR_SUB,
      text_size: 12,
      align_h: hmUI.align.CENTER_H,
      text: "以下目录仅提示查看（不自动删）"
    });
    y += 30;

    var maxNotice = notices.length > 8 ? 8 : notices.length;
    for (var u = 0; u < maxNotice; u++) {
      var nc = notices[u];
      hmUI.createWidget(hmUI.widget.FILL_RECT, {
        x: PAD_X,
        y: y,
        w: CONTENT_W,
        h: 48,
        radius: 12,
        color: CLR_CARD
      });
      hmUI.createWidget(hmUI.widget.TEXT, {
        x: PAD_X + 10,
        y: y + 6,
        w: CONTENT_W - 20,
        h: 20,
        color: CLR_TEXT,
        text_size: 13,
        text: nc.label
      });
      hmUI.createWidget(hmUI.widget.TEXT, {
        x: PAD_X + 10,
        y: y + 26,
        w: 102,
        h: 16,
        color: CLR_SUB,
        text_size: 11,
        text: nc.kind
      });
      hmUI.createWidget(hmUI.widget.TEXT, {
        x: PAD_X + 104,
        y: y + 26,
        w: CONTENT_W - 114,
        h: 16,
        color: CLR_SUB,
        text_size: 11,
        align_h: hmUI.align.RIGHT,
        text: res.statOk ? formatBytes(nc.size) : "未知"
      });
      y += 56;
    }
  }

  hmUI.createWidget(hmUI.widget.BUTTON, {
    x: PAD_X,
    y: y + 4,
    w: CONTENT_W,
    h: 42,
    radius: 14,
    normal_color: CLR_CARD,
    press_color: CLR_BORDER,
    color: CLR_TEXT,
    text_size: 14,
    text: "全盘目录透视",
    click_func: function () {
      hmApp.gotoPage({ url: "page/storage" });
    }
  });
  drawSpacer(y + 58, 36);
}

var __$$app$$__ = __$$hmAppManager$$__.currentApp;
var __$$module$$__ = __$$app$$__.current;
__$$module$$__.module = DeviceRuntimeCore.Page({
  onInit: function (param) {
    var confirmMode = param === "confirm";
    var cleanedMsg = "";
    if (param && param.indexOf("done:") === 0) {
      var parts = param.split(":");
      var cnt = parts[1] || "0";
      var bytes = Number(parts[2]) || 0;
      cleanedMsg = "已清理 " + cnt + " 项\n约释放 " + formatBytes(bytes);
    }
    try {
      renderScan(confirmMode, cleanedMsg);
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
