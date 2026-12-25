// @inject utils/fs.js

function loadWatchfacesRanked() {
  resetProbeLog();
  var wfRes = fsListDetailed("/storage/js_watchfaces", true);
  if (!wfRes.ok || !wfRes.entries) return null;

  var appRes = fsListDetailed("/storage/js_apps", false);
  var statOk = isStatVerified(appRes.ok ? appRes.entries : null);
  ensureOpenStrategy(appRes.ok ? appRes.entries : null);

  var dataMap = {};
  var dataRes = fsListDetailed("/storage/js_watchfaces/data", false);
  if (dataRes.ok && dataRes.entries) {
    for (var d = 0; d < dataRes.entries.length; d++) {
      var dn = dataRes.entries[d];
      if (!dn || dn === "." || dn === "..") continue;
      dataMap[String(dn).toUpperCase()] = dn;
    }
  }

  var entries = wfRes.entries;
  var list = [];
  var sumBytes = 0;
  for (var i = 0; i < entries.length; i++) {
    var name = entries[i];
    if (!name || name === "data" || name === "." || name === "..") continue;
    if (/\.(del|tmp)$/i.test(name)) continue;

    var wfPath = "/storage/js_watchfaces/" + name;
    var realDataDir = dataMap[String(name).toUpperCase()];
    var bodyInfo = statOk ? fsDirSizeInfo(wfPath, 300) : { bytes: 0, truncated: false };
    var dataInfo = (statOk && realDataDir)
      ? fsDirSizeInfo("/storage/js_watchfaces/data/" + realDataDir, 150)
      : { bytes: 0, truncated: false };

    var jsonText = fsReadText(wfPath + "/app.json", 2048);
    if (!jsonText) jsonText = fsReadText(wfPath + "/app.json.bak", 2048);
    var title = extractAppNameFromJson(jsonText, name);

    var total = bodyInfo.bytes + dataInfo.bytes;
    sumBytes += total;
    list.push({
      id: name,
      name: title,
      bodySize: bodyInfo.bytes,
      dataSize: dataInfo.bytes,
      total: total,
      truncated: bodyInfo.truncated || dataInfo.truncated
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

function renderWatchfaces() {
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
    text: "表盘排行"
  });
  y += 34;

  var result = loadWatchfacesRanked();
  if (!result) {
    renderDiagView(y, "无法读取表盘目录\n以下为实测诊断信息");
    return;
  }

  var items = result.list;
  if (items.length === 0) {
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X,
      y: y + 16,
      w: CONTENT_W,
      h: 60,
      color: CLR_SUB,
      text_size: 14,
      align_h: hmUI.align.CENTER_H,
      text: "未检测到第三方表盘"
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
    text: "共 " + items.length + " 个 · " + (result.statOk ? formatBytes(result.sumBytes) : "无法读大小")
  });
  y += 26;

  var maxShow = items.length > 20 ? 20 : items.length;
  for (var i = 0; i < maxShow; i++) {
    var wf = items[i];
    hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: PAD_X,
      y: y,
      w: CONTENT_W,
      h: 58,
      radius: 12,
      color: CLR_CARD
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 6,
      w: CONTENT_W - 20,
      h: 22,
      color: CLR_TEXT,
      text_size: 14,
      text: wf.name
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 10,
      y: y + 32,
      w: 84,
      h: 18,
      color: CLR_SUB,
      text_size: 11,
      text: wf.dataSize > 0 ? ("数据 " + formatBytes(wf.dataSize)) : wf.id
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 82,
      y: y + 32,
      w: CONTENT_W - 92,
      h: 18,
      color: i === 0 && result.statOk ? CLR_BLUE : CLR_TEXT,
      text_size: 12,
      align_h: hmUI.align.RIGHT,
      text: result.statOk ? (formatBytes(wf.total) + (wf.truncated ? "+" : "")) : "未知"
    });
    y += 66;
  }

  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y + 4,
    w: CONTENT_W,
    h: 44,
    color: CLR_SUB,
    text_size: 12,
    text_style: hmUI.text_style.WRAP,
    align_h: hmUI.align.CENTER_H,
    text: "如需删表盘请在手环\n或手机「腕落」操作"
  });
  drawSpacer(y + 54, 36);
}

var __$$app$$__ = __$$hmAppManager$$__.currentApp;
var __$$module$$__ = __$$app$$__.current;
__$$module$$__.module = DeviceRuntimeCore.Page({
  onInit: function () {
    try {
      renderWatchfaces();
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
