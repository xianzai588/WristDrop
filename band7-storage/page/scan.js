// @inject utils/fs.js

function scanLeftovers() {
  var found = [];
  var canAccessFs = false;

  // 1) Interrupted app uninstall leftovers (.del)
  var appEntries = fsList("/storage/js_apps");
  var installedSet = {};
  if (appEntries) {
    canAccessFs = true;
    for (var i = 0; i < appEntries.length; i++) {
      var name = appEntries[i];
      if (!name || name === "data" || name === "." || name === "..") continue;
      if (name.length > 4 && name.slice(-4) === ".del") {
        var delPath = "/storage/js_apps/" + name;
        if (isSafeJunkPath(delPath)) {
          found.push({
            path: delPath,
            label: name,
            kind: "卸载残留",
            size: fsDirSize(delPath, 0)
          });
        }
      } else {
        installedSet[name.toUpperCase()] = true;
      }
    }
  }

  // 2) Orphan mini-app data directories where app folder no longer exists
  var dataEntries = fsList("/storage/js_apps/data");
  if (dataEntries) {
    canAccessFs = true;
    for (var j = 0; j < dataEntries.length; j++) {
      var did = dataEntries[j];
      if (!did || did === "." || did === "..") continue;
      var upper = did.toUpperCase();
      if (upper === SELF_ID_HEX) continue;
      if (!installedSet[upper]) {
        var orphanPath = "/storage/js_apps/data/" + did;
        if (isSafeJunkPath(orphanPath)) {
          found.push({
            path: orphanPath,
            label: did,
            kind: "孤立数据",
            size: fsDirSize(orphanPath, 0)
          });
        }
      }
    }
  }

  // 3) Interrupted watchface uninstall leftovers (.del)
  var wfEntries = fsList("/storage/js_watchfaces");
  if (wfEntries) {
    canAccessFs = true;
    for (var k = 0; k < wfEntries.length; k++) {
      var wname = wfEntries[k];
      if (!wname || wname === "." || wname === "..") continue;
      if (wname.length > 4 && wname.slice(-4) === ".del") {
        var wfDel = "/storage/js_watchfaces/" + wname;
        if (isSafeJunkPath(wfDel)) {
          found.push({
            path: wfDel,
            label: wname,
            kind: "表盘残留",
            size: fsDirSize(wfDel, 0)
          });
        }
      }
    }
  }

  found.sort(function (a, b) {
    return b.size - a.size;
  });

  return {
    canAccessFs: canAccessFs,
    items: found
  };
}

function renderScan(confirmMode, cleanedMsg) {
  hmUI.setStatusBarVisible(false);
  hmUI.setLayerScrolling(true);
  bindBackGesture();

  var y = 34;

  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 28,
    color: CLR_TEXT,
    text_size: 20,
    align_h: hmUI.align.CENTER_H,
    text: "残留扫描"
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

  var res = scanLeftovers();
  var items = res.items;

  if (!res.canAccessFs) {
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X,
      y: y + 12,
      w: CONTENT_W,
      h: 96,
      color: CLR_SUB,
      text_size: 14,
      text_style: hmUI.text_style.WRAP,
      align_h: hmUI.align.CENTER_H,
      text: "当前固件限制了跨目录读取\n无法扫描其他软件残留\n\n可返回首页查看真实容量"
    });
    drawSpacer(y + 120, 40);
    return;
  }

  if (items.length === 0) {
    hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: 96,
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
      h: 38,
      color: CLR_SUB,
      text_size: 13,
      text_style: hmUI.text_style.WRAP,
      align_h: hmUI.align.CENTER_H,
      text: "未发现 .del 或孤立数据残留"
    });
    y += 110;

    hmUI.createWidget(hmUI.widget.BUTTON, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: 42,
      radius: 14,
      normal_color: CLR_CARD,
      press_color: CLR_BORDER,
      color: CLR_TEXT,
      text_size: 15,
      text: "返回",
      click_func: function () {
        hmApp.goBack();
      }
    });
    drawSpacer(y + 56, 36);
    return;
  }

  var totalSize = 0;
  for (var i = 0; i < items.length; i++) {
    totalSize += items[i].size;
  }

  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 40,
    color: CLR_ORANGE,
    text_size: 14,
    text_style: hmUI.text_style.WRAP,
    align_h: hmUI.align.CENTER_H,
    text: "发现 " + items.length + " 项可清理\n共 " + formatBytes(totalSize)
  });
  y += 46;

  if (confirmMode) {
    hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: 92,
      radius: 14,
      color: CLR_CARD
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 10,
      w: CONTENT_W - 20,
      h: 72,
      color: CLR_TEXT,
      text_size: 13,
      text_style: hmUI.text_style.WRAP,
      align_h: hmUI.align.CENTER_H,
      align_v: hmUI.align.CENTER_V,
      text: "仅删除以上 .del 和孤立数据目录，不触碰系统、表盘和已安装小程序。"
    });
    y += 104;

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
      h: 50,
      radius: 12,
      color: CLR_CARD
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 6,
      w: CONTENT_W - 20,
      h: 20,
      color: CLR_TEXT,
      text_size: 14,
      text: item.label
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 26,
      w: 84,
      h: 18,
      color: CLR_ORANGE,
      text_size: 12,
      text: item.kind
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 86,
      y: y + 26,
      w: CONTENT_W - 96,
      h: 18,
      color: CLR_SUB,
      text_size: 12,
      align_h: hmUI.align.RIGHT,
      text: formatBytes(item.size)
    });
    y += 58;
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
  drawSpacer(y + 62, 36);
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
    unbindBackGesture();
  }
});
