// @inject utils/fs.js

function showErrorOnScreen(err) {
  try {
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X,
      y: 60,
      w: CONTENT_W,
      h: 220,
      color: CLR_RED,
      text_size: 14,
      text_style: hmUI.text_style.WRAP,
      align_h: hmUI.align.CENTER_H,
      text: "运行出错:\n" + String(err)
    });
  } catch (ignore) {}
}

function renderHome() {
  hmUI.setStatusBarVisible(false);
  hmUI.setLayerScrolling(true);
  bindBackGesture();

  var disk = null;
  try {
    disk = hmSetting.getDiskInfo();
  } catch (e) {}

  var y = 34;

  // Header
  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 28,
    color: CLR_TEXT,
    text_size: 22,
    align_h: hmUI.align.CENTER_H,
    text: "腕落存储"
  });
  y += 34;

  if (!disk || !disk.total) {
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X,
      y: y + 20,
      w: CONTENT_W,
      h: 80,
      color: CLR_SUB,
      text_size: 16,
      text_style: hmUI.text_style.WRAP,
      align_h: hmUI.align.CENTER_H,
      text: "无法读取磁盘信息\n当前固件可能未开放接口"
    });
    return;
  }

  var total = disk.total || 0;
  var free = disk.free || 0;
  var sys = disk.system || 0;
  var wf = disk.watchface || 0;
  var app = disk.app || 0;
  var music = disk.music || 0;
  var unknown = total - free - sys - wf - app - music;
  if (unknown < 0) unknown = 0;

  // Big free space readout
  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 18,
    color: CLR_SUB,
    text_size: 14,
    align_h: hmUI.align.CENTER_H,
    text: "真实剩余空间"
  });
  y += 20;

  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 34,
    color: CLR_TEXT,
    text_size: 26,
    align_h: hmUI.align.CENTER_H,
    text: formatBytes(free)
  });
  y += 38;

  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 18,
    color: CLR_SUB,
    text_size: 13,
    align_h: hmUI.align.CENTER_H,
    text: "总容量 " + formatBytes(total)
  });
  y += 26;

  // Segmented horizontal bar
  var barX = PAD_X;
  var barW = CONTENT_W;
  var barH = 14;
  hmUI.createWidget(hmUI.widget.FILL_RECT, {
    x: barX,
    y: y,
    w: barW,
    h: barH,
    radius: 7,
    color: CLR_CARD
  });

  var segments = [
    { value: sys, color: CLR_SYSTEM },
    { value: wf, color: CLR_BLUE },
    { value: app, color: CLR_ORANGE },
    { value: music, color: 0xBF5AF2 },
    { value: unknown, color: CLR_UNKNOWN }
  ];
  var cursorX = barX;
  for (var s = 0; s < segments.length; s++) {
    var seg = segments[s];
    if (seg.value <= 0) continue;
    var w = Math.round((seg.value / total) * barW);
    if (w < 2) w = 2;
    if (cursorX + w > barX + barW) w = barX + barW - cursorX;
    if (w <= 0) break;
    hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: cursorX,
      y: y,
      w: w,
      h: barH,
      radius: 3,
      color: seg.color
    });
    cursorX += w;
  }
  y += 26;

  // Breakdown rows
  var rows = [
    { label: "表盘", value: wf, color: CLR_BLUE },
    { label: "小程序", value: app, color: CLR_ORANGE },
    { label: "系统", value: sys, color: CLR_SYSTEM }
  ];
  if (music > 0) {
    rows.push({ label: "音频", value: music, color: 0xBF5AF2 });
  }
  if (unknown > 0) {
    rows.push({ label: "其他/缓存", value: unknown, color: CLR_UNKNOWN });
  }

  var cardH = rows.length * 32 + 14;
  hmUI.createWidget(hmUI.widget.FILL_RECT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: cardH,
    radius: 14,
    color: CLR_CARD
  });

  var ry = y + 9;
  for (var i = 0; i < rows.length; i++) {
    var r = rows[i];
    hmUI.createWidget(hmUI.widget.FILL_RECT, {
      x: PAD_X + 10,
      y: ry + 9,
      w: 8,
      h: 8,
      radius: 4,
      color: r.color
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 24,
      y: ry,
      w: 68,
      h: 26,
      color: CLR_SUB,
      text_size: 14,
      align_h: hmUI.align.LEFT,
      align_v: hmUI.align.CENTER_V,
      text: r.label
    });
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: PAD_X + 86,
      y: ry,
      w: CONTENT_W - 96,
      h: 26,
      color: CLR_TEXT,
      text_size: 14,
      align_h: hmUI.align.RIGHT,
      align_v: hmUI.align.CENTER_V,
      text: formatBytes(r.value)
    });
    ry += 32;
  }
  y += cardH + 14;

  // Action buttons
  hmUI.createWidget(hmUI.widget.BUTTON, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 44,
    radius: 14,
    normal_color: CLR_ORANGE,
    press_color: CLR_ORANGE_DARK,
    color: CLR_TEXT,
    text_size: 16,
    text: "深度残留扫描",
    click_func: function () {
      hmApp.gotoPage({ url: "page/scan" });
    }
  });
  y += 52;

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
    text: "全盘目录透视",
    click_func: function () {
      hmApp.gotoPage({ url: "page/storage" });
    }
  });
  y += 50;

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
    text: "小程序占用排行",
    click_func: function () {
      hmApp.gotoPage({ url: "page/apps" });
    }
  });
  y += 50;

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
    text: "表盘占用排行",
    click_func: function () {
      hmApp.gotoPage({ url: "page/watchfaces" });
    }
  });
  y += 52;

  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 40,
    color: CLR_SUB,
    text_size: 12,
    text_style: hmUI.text_style.WRAP,
    align_h: hmUI.align.CENTER_H,
    text: "不改动系统与蓝牙\n左缘右滑返回"
  });
  drawSpacer(y + 44, 36);
}

var __$$app$$__ = __$$hmAppManager$$__.currentApp;
var __$$module$$__ = __$$app$$__.current;
__$$module$$__.module = DeviceRuntimeCore.Page({
  onInit: function () {
    try {
      renderHome();
    } catch (e) {
      showErrorOnScreen(e);
    }
  },
  onDestroy: function () {
    unbindBackGesture();
  }
});
