// Shared Zepp OS 1.0 (Xiaomi Smart Band 7) safe storage helpers.
// Injected inline by build.py so pages have zero runtime module dependencies.

var SCREEN_W = 192;
var PAD_X = 12;
var CONTENT_W = SCREEN_W - PAD_X * 2;
var SELF_ID_HEX = "0010AB31";

var CLR_BG = 0x000000;
var CLR_CARD = 0x161618;
var CLR_BORDER = 0x2E2E33;
var CLR_TEXT = 0xF5F5F7;
var CLR_SUB = 0x9E9EA6;
var CLR_ORANGE = 0xFF6A1A;
var CLR_ORANGE_DARK = 0xD9520E;
var CLR_BLUE = 0x5B9BD5;
var CLR_GREEN = 0x34C759;
var CLR_SYSTEM = 0x6E6E77;
var CLR_UNKNOWN = 0x48484F;
var CLR_RED = 0xFF453A;
var CLR_RED_DARK = 0xC62828;

function isBand7PathMode() {
  try {
    var info = hmSetting.getDeviceInfo();
    return info && info.deviceName === "Xiaomi Smart Band 7";
  } catch (e) {
    return true;
  }
}

function toRelStoragePath(absPath) {
  if (absPath.indexOf("/storage/") === 0) {
    return "../../../" + absPath.substring(9);
  }
  return absPath;
}

function fsStat(absPath) {
  try {
    var res = hmFS.stat_asset(toRelStoragePath(absPath));
    if (res && res[1] === 0 && res[0]) return res[0];
  } catch (e) {}
  return null;
}

function fsExists(absPath) {
  return fsStat(absPath) !== null;
}

function fsIsDir(absPath) {
  if (absPath === "/storage") return true;
  var st = fsStat(absPath);
  if (!st) return false;
  return (st.mode & 32768) === 0;
}

function fsList(absPath) {
  try {
    var target = isBand7PathMode() ? absPath : toRelStoragePath(absPath);
    var res = hmFS.readdir(target);
    if (res && res[1] === 0 && res[0]) {
      return res[0];
    }
  } catch (e) {}
  return null;
}

function fsDirSize(absPath, depth) {
  var d = depth || 0;
  if (d > 6) return 0;
  var st = fsStat(absPath);
  if (!st) return 0;
  if ((st.mode & 32768) !== 0) {
    return st.size || 0;
  }
  var entries = fsList(absPath);
  if (!entries) return 0;
  var total = 0;
  for (var i = 0; i < entries.length; i++) {
    var name = entries[i];
    if (!name || name === "." || name === "..") continue;
    total += fsDirSize(absPath + "/" + name, d + 1);
  }
  return total;
}

function fsReadText(absPath, limit) {
  var maxLen = limit || 512;
  var st = fsStat(absPath);
  if (!st || !st.size) return "";
  var len = st.size < maxLen ? st.size : maxLen;
  var rel = toRelStoragePath(absPath);
  var fd = -1;
  try {
    fd = hmFS.open_asset(rel, hmFS.O_RDONLY);
    if (fd < 0) return "";
    var buf = new ArrayBuffer(len);
    hmFS.read(fd, buf, 0, len);
    hmFS.close(fd);
    fd = -1;
    var view = new Uint8Array(buf);
    return decodeUtf8Simple(view);
  } catch (e) {
    if (fd >= 0) {
      try { hmFS.close(fd); } catch (ignore) {}
    }
    return "";
  }
}

function decodeUtf8Simple(arr) {
  var out = "";
  var i = 0;
  var len = arr.length;
  while (i < len) {
    var c = arr[i++];
    if (c < 0x80) {
      out += String.fromCharCode(c);
    } else if ((c >> 5) === 0x06 && i < len) {
      var c2 = arr[i++];
      out += String.fromCharCode(((c & 0x1F) << 6) | (c2 & 0x3F));
    } else if ((c >> 4) === 0x0E && i + 1 < len) {
      var b2 = arr[i++];
      var b3 = arr[i++];
      out += String.fromCharCode(((c & 0x0F) << 12) | ((b2 & 0x3F) << 6) | (b3 & 0x3F));
    } else {
      i++;
    }
  }
  return out;
}

function fsRemoveSingle(absPath) {
  try {
    var target = isBand7PathMode() ? absPath : toRelStoragePath(absPath);
    var code = hmFS.remove(target);
    return code === 0;
  } catch (e) {
    return false;
  }
}

// Strict allow-list: only confirmed .del leftovers or orphan js_apps/data/<ID>
function isSafeJunkPath(absPath) {
  if (!absPath || absPath.indexOf("..") !== -1) return false;
  if (absPath === "/storage/js_apps/" + SELF_ID_HEX) return false;
  if (absPath === "/storage/js_apps/data/" + SELF_ID_HEX) return false;

  if (/^\/storage\/js_apps\/[0-9A-Za-z_-]+\.del$/.test(absPath)) return true;
  if (/^\/storage\/js_watchfaces\/[0-9A-Za-z_-]+\.del$/.test(absPath)) return true;
  if (/^\/storage\/js_apps\/data\/[0-9A-Fa-f]{4,8}$/.test(absPath)) {
    var idPart = absPath.substring("/storage/js_apps/data/".length);
    if (idPart.toUpperCase() === SELF_ID_HEX) return false;
    return !fsExists("/storage/js_apps/" + idPart);
  }
  return false;
}

function fsRemoveTreeSafe(absPath, depth) {
  var d = depth || 0;
  if (d > 6) return false;
  if (fsIsDir(absPath)) {
    var entries = fsList(absPath);
    if (entries) {
      for (var i = 0; i < entries.length; i++) {
        var name = entries[i];
        if (!name || name === "." || name === "..") continue;
        fsRemoveTreeSafe(absPath + "/" + name, d + 1);
      }
    }
  }
  return fsRemoveSingle(absPath);
}

function formatBytes(bytes) {
  var v = Number(bytes) || 0;
  if (v < 0) v = 0;
  if (v >= 1024 * 1024) {
    return (Math.round((v / (1024 * 1024)) * 100) / 100).toFixed(2) + " MB";
  }
  if (v >= 1024) {
    return (Math.round((v / 1024) * 10) / 10).toFixed(1) + " KB";
  }
  return Math.round(v) + " B";
}

function extractAppNameFromJson(text, fallback) {
  if (!text) return fallback;
  try {
    var parsed = JSON.parse(text);
    if (parsed.i18n && parsed.i18n["zh-CN"] && parsed.i18n["zh-CN"].appName) {
      return parsed.i18n["zh-CN"].appName;
    }
    if (parsed.app && parsed.app.appName) {
      return parsed.app.appName;
    }
  } catch (e) {}
  var match = text.match(/"appName"\s*:\s*"([^"]+)"/);
  if (match && match[1]) return match[1];
  return fallback;
}

function bindBackGesture() {
  try {
    hmApp.registerGestureEvent(function (event) {
      if (event === hmApp.gesture.RIGHT) {
        hmApp.goBack();
        return true;
      }
      return false;
    });
  } catch (e) {}
}

function unbindBackGesture() {
  try {
    hmApp.unregisterGestureEvent();
  } catch (e) {}
}

function drawSpacer(y, h) {
  hmUI.createWidget(hmUI.widget.FILL_RECT, {
    x: 0,
    y: y,
    w: 1,
    h: h,
    color: CLR_BG
  });
}
