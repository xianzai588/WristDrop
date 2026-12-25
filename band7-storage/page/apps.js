// @inject utils/fs.js

function loadAppsRanked() {
  var entries = fsList("/storage/js_apps");
  if (!entries) return null;

  var list = [];
  for (var i = 0; i < entries.length; i++) {
    var dirname = entries[i];
    if (!dirname || dirname === "data" || dirname === "." || dirname === "..") continue;
    if (dirname.length > 4 && dirname.slice(-4) === ".del") continue;

    var appPath = "/storage/js_apps/" + dirname;
    var dataPath = "/storage/js_apps/data/" + dirname;
    var appSize = fsDirSize(appPath, 0);
    var dataSize = fsExists(dataPath) ? fsDirSize(dataPath, 0) : 0;
    var jsonText = fsReadText(appPath + "/app.json", 2048);
    var name = extractAppNameFromJson(jsonText, dirname);

    list.push({
      id: dirname,
      name: name,
      appSize: appSize,
      dataSize: dataSize,
      total: appSize + dataSize
    });
  }

  list.sort(function (a, b) {
    return b.total - a.total;
  });
  return list;
}

function renderApps() {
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
    text: "占用排行"
  });
  y += 34;

  var apps = loadAppsRanked();
  if (!apps) {
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X,
      y: y + 16,
      w: CONTENT_W,
      h: 80,
      color: CLR_SUB,
      text_size: 14,
      text_style: hmUI.text_style.WRAP,
      align_h: hmUI.align.CENTER_H,
      text: "无法读取小程序目录\n当前固件可能未开放接口"
    });
    drawSpacer(y + 110, 36);
    return;
  }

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
    h: 20,
    color: CLR_SUB,
    text_size: 12,
    align_h: hmUI.align.CENTER_H,
    text: "共 " + apps.length + " 个 · 只读查看"
  });
  y += 26;

  var maxShow = apps.length > 20 ? 20 : apps.length;
  for (var i = 0; i < maxShow; i++) {
    var a = apps[i];
    hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: 56,
      radius: 12,
      color: CLR_CARD
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 6,
      w: CONTENT_W - 20,
      h: 22,
      color: CLR_TEXT,
      text_size: 15,
      text: a.name
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 30,
      w: 84,
      h: 18,
      color: CLR_SUB,
      text_size: 11,
      text: a.id
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 82,
      y: y + 30,
      w: CONTENT_W - 92,
      h: 18,
      color: i === 0 ? CLR_ORANGE : CLR_TEXT,
      text_size: 12,
      align_h: hmUI.align.RIGHT,
      text: formatBytes(a.total)
    });
    y += 64;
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
  onInit: function () {
    try {
      renderApps();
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
