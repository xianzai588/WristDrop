// Shared Zepp OS 1.0 (Xiaomi Smart Band 7) safe storage helpers.
// Injected inline by build.py so pages have zero runtime module dependencies.
//
// References verified against real Band 7 mini-apps:
// - ZeppOS-Toolbox: readdir/remove uses abs "/storage/..." on "Xiaomi Smart Band 7"
//   and "../../../..." elsewhere; stat_asset/open_asset uses "../../../...".
// - Band Manager Pro (环管Pro 4.6.1): readdir ALWAYS uses "/storage/...";
//   stat_asset/open uses "../../../../../..." (5x "../") and checks app.json.bak.

var SCREEN_W = 192;
var PAD_X = 12;
var CONTENT_W = SCREEN_W - PAD_X * 2;
var DEFAULT_SELF_ID_HEX = "0010AB31";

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

// Cached per-page resolved strategies so normal calls stay O(1).
var gSelfIdHex = null;
var gDeviceInfo = undefined;
var gListMode = null;
var gStatStrategy = null; // { fn: "stat_asset"|"stat", mode: string }
var gStatChecked = false;
var gOpenStrategy = null; // { fn: "open_asset"|"open", mode: string }
var gOpenChecked = false;
var gLastProbeLog = [];
var gWalkedStorage = false;
var gStorageRootEntries = null;

function getDeviceInfoSafe() {
  if (gDeviceInfo !== undefined) return gDeviceInfo;
  try {
    gDeviceInfo = hmSetting.getDeviceInfo() || null;
  } catch (e) {
    gDeviceInfo = null;
  }
  return gDeviceInfo;
}

function toHex8Upper(num) {
  var h = (Number(num) >>> 0).toString(16).toUpperCase();
  while (h.length < 8) h = "0" + h;
  return h;
}

function getSelfIdHex() {
  if (gSelfIdHex) return gSelfIdHex;
  try {
    var pkg = hmApp.packageInfo();
    if (pkg && pkg.appId) {
      gSelfIdHex = toHex8Upper(pkg.appId);
      return gSelfIdHex;
    }
  } catch (e) {}
  gSelfIdHex = DEFAULT_SELF_ID_HEX;
  return gSelfIdHex;
}

function isLikelyBand7() {
  var info = getDeviceInfoSafe();
  if (!info) return true;
  var src = Number(info.deviceSource);
  if (src >= 260 && src <= 266) return true;
  if (src >= 252 && src <= 254) return false; // Amazfit Band 7 uses relative paths
  var name = String(info.deviceName || "");
  if (
    name === "Xiaomi Smart Band 7" ||
    name.indexOf("Smart Band 7") !== -1 ||
    name.indexOf("Mi Band 7") !== -1 ||
    name.indexOf("小米手环") !== -1
  ) {
    return true;
  }
  return true;
}

function repeatUp(levels) {
  var s = "";
  for (var i = 0; i < levels; i++) {
    s += i === 0 ? ".." : "/..";
  }
  return s;
}

function stripTrailingSlash(p) {
  if (p.length > 1 && p.charAt(p.length - 1) === "/") {
    return p.substring(0, p.length - 1);
  }
  return p;
}

function pathForMode(absPath, mode) {
  var clean = stripTrailingSlash(absPath || "");
  if (mode === "abs") return clean;
  if (mode === "abs_slash") return clean === "/" ? "/" : clean + "/";
  if (mode === "abs_data") {
    if (clean === "/storage") return "/storage/data";
    if (clean.indexOf("/storage/") === 0) return "/storage/data/" + clean.substring(9);
    return clean;
  }
  if (mode === "rel3" || mode === "rel3_slash" || mode === "rel4" || mode === "rel5" || mode === "rel5_slash") {
    var lv = mode.indexOf("rel5") === 0 ? 5 : (mode === "rel4" ? 4 : 3);
    var up = repeatUp(lv);
    var rel;
    if (clean === "/storage") {
      rel = up;
    } else if (clean.indexOf("/storage/") === 0) {
      rel = up + "/" + clean.substring(9);
    } else {
      rel = clean;
    }
    if (mode.indexOf("_slash") !== -1 && rel.charAt(rel.length - 1) !== "/") {
      rel += "/";
    }
    return rel;
  }
  if (mode === "up_data_cwd") {
    // When readdir root is /storage/js_apps/data/<SELF_ID>
    if (clean === "/storage/js_apps/data") return "..";
    if (clean === "/storage/js_apps") return "../..";
    if (clean === "/storage") return "../../..";
    if (clean.indexOf("/storage/js_apps/data/") === 0) {
      return "../" + clean.substring("/storage/js_apps/data/".length);
    }
    if (clean.indexOf("/storage/js_apps/") === 0) {
      return "../../" + clean.substring("/storage/js_apps/".length);
    }
    if (clean.indexOf("/storage/") === 0) {
      return "../../../" + clean.substring(9);
    }
    return clean;
  }
  if (mode === "up_assets_cwd") {
    // When readdir root is /storage/js_apps/<SELF_ID>/assets
    if (clean === "/storage/js_apps") return "../..";
    if (clean === "/storage") return "../../..";
    if (clean.indexOf("/storage/js_apps/") === 0) {
      return "../../" + clean.substring("/storage/js_apps/".length);
    }
    if (clean.indexOf("/storage/") === 0) {
      return "../../../" + clean.substring(9);
    }
    return clean;
  }
  return clean;
}

function getReaddirModeOrder() {
  if (isLikelyBand7()) {
    return ["abs", "abs_slash", "rel3", "rel5", "rel3_slash", "rel5_slash", "up_data_cwd", "up_assets_cwd", "abs_data"];
  }
  return ["rel3", "rel5", "abs", "abs_slash", "rel3_slash", "rel5_slash", "up_data_cwd", "up_assets_cwd", "abs_data"];
}

function getStatModeOrder() {
  return ["rel3", "rel5", "abs", "rel4", "up_assets_cwd", "up_data_cwd"];
}

function getOpenModeOrder() {
  if (gStatStrategy && gStatStrategy.mode) {
    var list = [gStatStrategy.mode];
    var defaults = ["rel3", "rel5", "abs", "rel4", "up_assets_cwd", "up_data_cwd"];
    for (var i = 0; i < defaults.length; i++) {
      if (defaults[i] !== gStatStrategy.mode) list.push(defaults[i]);
    }
    return list;
  }
  return ["rel3", "rel5", "abs", "rel4", "up_assets_cwd", "up_data_cwd"];
}

function recordProbe(label, target, code) {
  if (gLastProbeLog.length >= 10) return;
  var shortTarget = String(target);
  if (shortTarget.length > 26) {
    shortTarget = shortTarget.substring(0, 11) + ".." + shortTarget.substring(shortTarget.length - 13);
  }
  gLastProbeLog.push(label + ":" + shortTarget + "->" + String(code));
}

function arrayContainsIgnoreCase(arr, target) {
  if (!arr || !target) return false;
  var low = String(target).toLowerCase();
  for (var i = 0; i < arr.length; i++) {
    if (String(arr[i] || "").toLowerCase() === low) return true;
  }
  return false;
}

function toArrayIfList(val) {
  if (!val || typeof val !== "object") return null;
  if (Array.isArray(val)) return val;
  if (typeof val.length === "number" && val.length >= 0) {
    var out = [];
    for (var i = 0; i < val.length; i++) out.push(val[i]);
    return out;
  }
  return null;
}

function isPlausibleDirEntries(absPath, entries, mode) {
  if (!entries || typeof entries.length !== "number") return false;
  // Relative cwd shortcuts can accidentally succeed on the wrong parent directory;
  // require unmistakable content markers before trusting them.
  if (mode === "up_data_cwd" || mode === "up_assets_cwd") {
    var selfId = getSelfIdHex();
    if (absPath === "/storage") {
      return arrayContainsIgnoreCase(entries, "js_apps") || arrayContainsIgnoreCase(entries, "js_watchfaces");
    }
    if (absPath === "/storage/js_apps") {
      return arrayContainsIgnoreCase(entries, selfId) || arrayContainsIgnoreCase(entries, "data");
    }
    if (absPath === "/storage/js_apps/data") {
      return !arrayContainsIgnoreCase(entries, "app.json") && !arrayContainsIgnoreCase(entries, "data") && arrayContainsIgnoreCase(entries, selfId);
    }
    if (absPath === "/storage/js_watchfaces") {
      return !arrayContainsIgnoreCase(entries, "js_apps") && !arrayContainsIgnoreCase(entries, "app.json");
    }
  }
  if (absPath === "/storage" && mode === "abs_data") {
    return arrayContainsIgnoreCase(entries, "js_apps") || arrayContainsIgnoreCase(entries, "js_watchfaces");
  }
  return true;
}

function fsListRaw(target) {
  try {
    var res = hmFS.readdir(target);
    if (!res) {
      return { ok: false, entries: null, code: String(res), target: target };
    }
    if (typeof res === "number") {
      return { ok: false, entries: null, code: res, target: target };
    }
    // Primary Zepp OS 1.0 format (verified against ZeppOS-Toolbox & Band Manager Pro 4.6.1):
    // hmFS.readdir(path) returns [entriesArray, status/meta].
    // Neither Toolbox nor Band Manager Pro requires res[1] === 0; on Band 7 res[1] can be non-zero
    // even when res[0] contains the real directory entries!
    var firstList = toArrayIfList(res[0]);
    if (firstList !== null) {
      if (firstList.length > 0) {
        return { ok: true, entries: firstList, code: 0, target: target };
      }
      // Empty array in res[0]: treat as error only on explicit negative error codes like -2 (ENOENT) / -13 (EACCES)
      if (typeof res[1] === "number" && res[1] <= -2) {
        return { ok: false, entries: null, code: "e0:" + res[1], target: target };
      }
      return { ok: true, entries: firstList, code: 0, target: target };
    }
    // Fallback: flat array of strings (e.g. ["data", "00008470"])
    var flat = toArrayIfList(res);
    if (flat !== null) {
      if (flat.length === 0 || typeof flat[0] === "string") {
        return { ok: true, entries: flat, code: 0, target: target };
      }
      return {
        ok: false,
        entries: null,
        code: typeof res[0] + "/" + String(res[1]),
        target: target
      };
    }
    return { ok: false, entries: null, code: typeof res, target: target };
  } catch (e) {
    return { ok: false, entries: null, code: "ex:" + String(e).slice(0, 18), target: target };
  }
}

function stepWalkStorageRoot() {
  if (gWalkedStorage) return gStorageRootEntries;
  gWalkedStorage = true;
  var modes = getReaddirModeOrder();
  for (var i = 0; i < modes.length; i++) {
    var mode = modes[i];
    var target = pathForMode("/storage", mode);
    var r = fsListRaw(target);
    if (r.ok && isPlausibleDirEntries("/storage", r.entries, mode)) {
      gStorageRootEntries = r.entries;
      if (!gListMode) gListMode = mode;
      return r.entries;
    }
    recordProbe("walk", target, r.code);
  }
  return null;
}

function fsListDetailed(absPath, allowProbe) {
  var clean = stripTrailingSlash(absPath || "");
  var shouldProbe = allowProbe !== false;

  // 1) Fast path using already-discovered mode
  if (gListMode) {
    var cachedTarget = pathForMode(clean, gListMode);
    var cachedRes = fsListRaw(cachedTarget);
    if (cachedRes.ok && isPlausibleDirEntries(clean, cachedRes.entries, gListMode)) {
      return { ok: true, entries: cachedRes.entries, mode: gListMode, code: 0 };
    }
    if (!shouldProbe) {
      return { ok: false, entries: null, mode: gListMode, code: cachedRes.code };
    }
  }

  if (!shouldProbe) {
    var defMode = isLikelyBand7() ? "abs" : "rel3";
    var defRes = fsListRaw(pathForMode(clean, defMode));
    if (defRes.ok) return { ok: true, entries: defRes.entries, mode: defMode, code: 0 };
    return { ok: false, entries: null, mode: defMode, code: defRes.code };
  }

  // 2) Try all direct & relative path styles
  var modes = getReaddirModeOrder();
  var lastCode = "none";
  for (var i = 0; i < modes.length; i++) {
    var m = modes[i];
    if (m === gListMode) continue;
    var tgt = pathForMode(clean, m);
    var r = fsListRaw(tgt);
    if (r.ok && isPlausibleDirEntries(clean, r.entries, m)) {
      if (!gListMode) gListMode = m;
      return { ok: true, entries: r.entries, mode: m, code: 0 };
    }
    lastCode = r.code;
    if (clean === "/storage/js_apps" || clean === "/storage/js_watchfaces") {
      recordProbe(m, tgt, r.ok ? "mismatch" : r.code);
    }
  }

  // 3) Step-by-step walk: touch parent "/storage" first, then step down into child
  if (clean.indexOf("/storage/") === 0 && clean !== "/storage") {
    var rootEntries = stepWalkStorageRoot();
    if (rootEntries && gListMode) {
      var parts = clean.substring("/storage/".length).split("/");
      var cur = "/storage";
      var curEntries = rootEntries;
      var okAll = true;
      for (var p = 0; p < parts.length; p++) {
        var seg = parts[p];
        if (!seg) continue;
        if (!arrayContainsIgnoreCase(curEntries, seg)) {
          okAll = false;
          lastCode = "miss:" + seg;
          break;
        }
        cur = cur + "/" + seg;
        var stepRes = fsListRaw(pathForMode(cur, gListMode));
        if (!stepRes.ok) {
          okAll = false;
          lastCode = stepRes.code;
          recordProbe("step", cur, stepRes.code);
          break;
        }
        curEntries = stepRes.entries;
      }
      if (okAll && isPlausibleDirEntries(clean, curEntries, gListMode)) {
        return { ok: true, entries: curEntries, mode: gListMode, code: 0 };
      }
    }
  }

  return { ok: false, entries: null, mode: null, code: lastCode };
}

function fsList(absPath) {
  var r = fsListDetailed(absPath, !gListMode);
  return r.ok ? r.entries : null;
}

function statRaw(fnName, target) {
  try {
    var res = fnName === "stat" ? hmFS.stat(target) : hmFS.stat_asset(target);
    if (res && res[0] && typeof res[0] === "object") {
      if (res[1] == 0 || res[1] === undefined || res[1] === null) {
        return res[0];
      }
    }
    if (res && typeof res === "object" && !Array.isArray(res) && (res.size !== undefined || res.mode !== undefined)) {
      return res;
    }
  } catch (e) {}
  return null;
}

function buildAppProbePaths(knownAppIds) {
  var selfId = getSelfIdHex();
  var probes = [
    "/storage/js_apps/" + selfId + "/app.json",
    "/storage/js_apps/" + selfId.toLowerCase() + "/app.json"
  ];
  if (knownAppIds && knownAppIds.length) {
    var added = 0;
    for (var i = 0; i < knownAppIds.length && added < 3; i++) {
      var id = knownAppIds[i];
      if (!id || id === "data" || id === "." || id === "..") continue;
      if (id.length > 4 && id.slice(-4) === ".del") continue;
      probes.push("/storage/js_apps/" + id + "/app.json");
      probes.push("/storage/js_apps/" + id + "/app.json.bak");
      added++;
    }
  }
  probes.push("/storage/js_apps/" + selfId);
  return probes;
}

function ensureStatStrategy(knownAppIds) {
  if (gStatStrategy !== null) return true;
  if (gStatChecked && (!knownAppIds || !knownAppIds.length)) return false;
  gStatChecked = true;
  var probes = buildAppProbePaths(knownAppIds);
  var modes = getStatModeOrder();
  var fns = ["stat_asset", "stat"];
  for (var fi = 0; fi < fns.length; fi++) {
    var fn = fns[fi];
    for (var mi = 0; mi < modes.length; mi++) {
      var mode = modes[mi];
      for (var pi = 0; pi < probes.length; pi++) {
        var st = statRaw(fn, pathForMode(probes[pi], mode));
        if (st) {
          gStatStrategy = { fn: fn, mode: mode };
          return true;
        }
      }
    }
  }
  return false;
}

function isStatVerified(knownAppIds) {
  return ensureStatStrategy(knownAppIds);
}

function fsStat(absPath) {
  if (!ensureStatStrategy()) {
    // Fallback probe for callers even before self-app.json verification succeeded
    var modes = getStatModeOrder();
    for (var i = 0; i < modes.length; i++) {
      var s1 = statRaw("stat_asset", pathForMode(absPath, modes[i]));
      if (s1) {
        gStatStrategy = { fn: "stat_asset", mode: modes[i] };
        return s1;
      }
    }
    return null;
  }
  return statRaw(gStatStrategy.fn, pathForMode(absPath, gStatStrategy.mode));
}

function fsExists(absPath) {
  return fsStat(absPath) !== null;
}

function fsIsDir(absPath) {
  var clean = stripTrailingSlash(absPath || "");
  if (clean === "/storage") return true;
  var st = fsStat(clean);
  if (!st) return false;
  if (typeof st.mode === "number" && st.mode !== 0) {
    return (st.mode & 32768) === 0;
  }
  return !(st.size > 0);
}

function fsIsFile(absPath) {
  var st = fsStat(absPath);
  if (!st) return false;
  if (typeof st.mode === "number" && st.mode !== 0) {
    return (st.mode & 32768) !== 0;
  }
  return st.size > 0;
}

function fsDirSize(absPath, depth, state) {
  var d = depth || 0;
  var s = state || { nodes: 0, maxNodes: 350, truncated: false };
  if (d > 6) {
    s.truncated = true;
    return 0;
  }
  if (s.nodes >= s.maxNodes) {
    s.truncated = true;
    return 0;
  }
  s.nodes++;
  var st = fsStat(absPath);
  if (!st) return 0;
  if (typeof st.mode === "number" && (st.mode & 32768) !== 0) {
    return st.size || 0;
  }
  if ((typeof st.mode !== "number" || st.mode === 0) && st.size > 0) {
    return st.size;
  }
  var res = fsListDetailed(absPath, false);
  if (!res.ok || !res.entries) return st.size || 0;
  var total = 0;
  for (var i = 0; i < res.entries.length; i++) {
    if (s.nodes >= s.maxNodes) {
      s.truncated = true;
      break;
    }
    var name = res.entries[i];
    if (!name || name === "." || name === "..") continue;
    total += fsDirSize(absPath + "/" + name, d + 1, s);
  }
  return total;
}

function fsDirSizeInfo(absPath, maxNodes) {
  var st = { nodes: 0, maxNodes: maxNodes || 350, truncated: false };
  var bytes = fsDirSize(absPath, 0, st);
  return { bytes: bytes, truncated: st.truncated };
}

function openRaw(fnName, target) {
  try {
    var fd = fnName === "open"
      ? hmFS.open(target, hmFS.O_RDONLY)
      : hmFS.open_asset(target, hmFS.O_RDONLY);
    if (typeof fd === "number" && fd >= 0) return fd;
  } catch (e) {}
  return -1;
}

function ensureOpenStrategy(knownAppIds) {
  if (gOpenStrategy !== null) return true;
  if (gOpenChecked && (!knownAppIds || !knownAppIds.length)) return false;
  gOpenChecked = true;
  var probes = buildAppProbePaths(knownAppIds);
  var modes = getOpenModeOrder();
  var fns = ["open_asset", "open"];
  for (var fi = 0; fi < fns.length; fi++) {
    var fn = fns[fi];
    for (var mi = 0; mi < modes.length; mi++) {
      var mode = modes[mi];
      for (var pi = 0; pi < probes.length; pi++) {
        var fd = openRaw(fn, pathForMode(probes[pi], mode));
        if (fd >= 0) {
          try { hmFS.close(fd); } catch (ignore) {}
          gOpenStrategy = { fn: fn, mode: mode };
          return true;
        }
      }
    }
  }
  return false;
}

function fsReadText(absPath, limit) {
  var maxLen = limit || 512;
  var st = fsStat(absPath);
  if (!st || !st.size) return "";
  var len = st.size < maxLen ? st.size : maxLen;
  if (!ensureOpenStrategy()) return "";
  var fd = -1;
  try {
    fd = openRaw(gOpenStrategy.fn, pathForMode(absPath, gOpenStrategy.mode));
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
    if (c === 0) break;
    if (c < 0x80) {
      out += String.fromCharCode(c);
    } else if ((c >> 5) === 0x06 && i < len) {
      var c2 = arr[i++];
      out += String.fromCharCode(((c & 0x1F) << 6) | (c2 & 0x3F));
    } else if ((c >> 4) === 0x0E && i + 1 < len) {
      var b2 = arr[i++];
      var b3 = arr[i++];
      out += String.fromCharCode(((c & 0x0F) << 12) | ((b2 & 0x3F) << 6) | (b3 & 0x3F));
    } else if ((c >> 3) === 0x1E && i + 2 < len) {
      i += 3;
    } else {
      i++;
    }
  }
  return out;
}

function normalizeNoSlashMode(mode) {
  if (mode === "abs_slash") return "abs";
  if (mode === "rel3_slash") return "rel3";
  if (mode === "rel5_slash") return "rel5";
  return mode;
}

function getRemoveModeOrder() {
  var order = [];
  if (gListMode) order.push(normalizeNoSlashMode(gListMode));
  var base = isLikelyBand7() ? ["abs", "rel3", "rel5"] : ["rel3", "rel5", "abs"];
  for (var i = 0; i < base.length; i++) {
    if (order.indexOf(base[i]) === -1) order.push(base[i]);
  }
  return order;
}

function fsRemoveSingle(absPath) {
  var modes = getRemoveModeOrder();
  var statReady = isStatVerified();
  for (var i = 0; i < modes.length; i++) {
    var target = pathForMode(absPath, modes[i]);
    try {
      var code = hmFS.remove(target);
      if (code === 0) return true;
      if (statReady && !fsExists(absPath)) return true;
    } catch (e) {}
  }
  return false;
}

function isBrokenAppShell(absPath) {
  if (!isStatVerified()) return false;
  if (!fsIsDir(absPath)) return false;
  if (fsExists(absPath + "/app.json")) return false;
  if (fsExists(absPath + "/app.json.bak")) return false;
  if (fsExists(absPath + "/app.js")) return false;
  if (fsExists(absPath + "/app.bin")) return false;
  return true;
}

function isSafeAppDataDir(absPath) {
  if (!absPath || absPath.indexOf("..") !== -1) return false;
  if (!/^\/storage\/js_apps\/data\/[0-9A-Za-z_-]+$/.test(absPath)) return false;
  var idPart = absPath.substring("/storage/js_apps/data/".length);
  if (idPart.toUpperCase() === getSelfIdHex()) return false;
  return true;
}

// Strict allow-list for automated leftover cleanup:
// Never touches system dirs, BLE/health data, active watchfaces, or working apps.
function isSafeJunkPath(absPath) {
  if (!absPath || absPath.indexOf("..") !== -1) return false;
  var selfId = getSelfIdHex();
  var up = absPath.toUpperCase();
  if (up === "/STORAGE/JS_APPS/" + selfId) return false;
  if (up === "/STORAGE/JS_APPS/DATA/" + selfId) return false;

  // 1) .del / .tmp leftovers in js_apps, js_watchfaces, and their data dirs
  if (/^\/storage\/js_apps\/[0-9A-Za-z_.-]+\.(del|tmp)$/i.test(absPath)) return true;
  if (/^\/storage\/js_watchfaces\/[0-9A-Za-z_.-]+\.(del|tmp)$/i.test(absPath)) return true;
  if (/^\/storage\/js_apps\/data\/[0-9A-Za-z_.-]+\.(del|tmp)$/i.test(absPath)) return true;
  if (/^\/storage\/js_watchfaces\/data\/[0-9A-Za-z_.-]+\.(del|tmp)$/i.test(absPath)) return true;

  // 2) Top-level .del / .tmp regular files in /storage root
  if (/^\/storage\/[0-9A-Za-z_.-]+\.(del|tmp)$/i.test(absPath)) {
    return isStatVerified() && fsIsFile(absPath);
  }

  // 3) Explicitly temporary .tmp / .del / .log regular files inside /storage/(tmp|temp|log|logs)
  if (/^\/storage\/(tmp|temp|log|logs)\/[0-9A-Za-z_.-]+\.(tmp|del|log)$/i.test(absPath)) {
    return isStatVerified() && fsIsFile(absPath);
  }

  // 4) Third-party toolbox preview temp images: js_apps/<ID>/assets/temp_*.png
  if (/^\/storage\/js_apps\/[0-9A-Za-z_-]+\/assets\/temp_[0-9A-Za-z_-]+\.png$/i.test(absPath)) {
    return isStatVerified() && fsIsFile(absPath);
  }

  // 5) Orphan mini-app data directory (only when app folder verified absent)
  if (/^\/storage\/js_apps\/data\/[0-9A-Fa-f]{4,8}$/.test(absPath)) {
    if (!isStatVerified()) return false;
    var idPart = absPath.substring("/storage/js_apps/data/".length);
    if (idPart.toUpperCase() === selfId) return false;
    if (fsExists("/storage/js_apps/" + idPart)) return false;
    if (fsExists("/storage/js_apps/" + idPart.toUpperCase())) return false;
    if (fsExists("/storage/js_apps/" + idPart.toLowerCase())) return false;
    return true;
  }

  // 6) Orphan watchface data directory (only when watchface folder verified absent)
  if (/^\/storage\/js_watchfaces\/data\/[0-9A-Za-z_-]+$/.test(absPath)) {
    if (!isStatVerified()) return false;
    var wfId = absPath.substring("/storage/js_watchfaces/data/".length);
    if (fsExists("/storage/js_watchfaces/" + wfId)) return false;
    if (fsExists("/storage/js_watchfaces/" + wfId.toUpperCase())) return false;
    if (fsExists("/storage/js_watchfaces/" + wfId.toLowerCase())) return false;
    return true;
  }

  // 7) Broken half-installed app shell: hex folder with no app.json/app.json.bak/app.js/app.bin
  if (/^\/storage\/js_apps\/[0-9A-Fa-f]{4,8}$/.test(absPath)) {
    var shellId = absPath.substring("/storage/js_apps/".length);
    if (shellId.toUpperCase() === selfId) return false;
    return isBrokenAppShell(absPath);
  }

  return false;
}

function fsRemoveTreeSafe(absPath, depth) {
  var d = depth || 0;
  if (d > 6) return false;
  if (fsIsDir(absPath)) {
    var res = fsListDetailed(absPath, false);
    if (res.ok && res.entries) {
      for (var i = 0; i < res.entries.length; i++) {
        var name = res.entries[i];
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

function formatSizeInfo(info) {
  if (!info) return "未知";
  return formatBytes(info.bytes) + (info.truncated ? "+" : "");
}

function renderDiagView(y, heading) {
  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X,
    y: y + 4,
    w: CONTENT_W,
    h: 48,
    color: CLR_ORANGE,
    text_size: 14,
    text_style: hmUI.text_style.WRAP,
    align_h: hmUI.align.CENTER_H,
    text: heading
  });
  y += 56;

  var diagText = getDiagSummaryText();
  hmUI.createWidget(hmUI.widget.FILL_RECT, {
    x: PAD_X,
    y: y,
    w: CONTENT_W,
    h: 196,
    radius: 12,
    color: CLR_CARD
  });
  hmUI.createWidget(hmUI.widget.TEXT, {
    x: PAD_X + 8,
    y: y + 8,
    w: CONTENT_W - 16,
    h: 180,
    color: CLR_TEXT,
    text_size: 12,
    text_style: hmUI.text_style.WRAP,
    text: diagText
  });
  y += 208;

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
  drawSpacer(y + 56, 40);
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
  var zhMatch = text.match(/"zh-CN"\s*:\s*\{[^}]*"appName"\s*:\s*"([^"]+)"/);
  if (zhMatch && zhMatch[1]) return zhMatch[1];
  var match = text.match(/"appName"\s*:\s*"([^"]+)"/);
  if (match && match[1]) return match[1];
  return fallback;
}

function getDiagSummaryText() {
  var info = getDeviceInfoSafe();
  var name = info && info.deviceName ? String(info.deviceName) : "unknown";
  var src = info && info.deviceSource !== undefined ? String(info.deviceSource) : "?";
  var lines = ["机型:" + name, "Src:" + src];
  lines.push("Stat:" + (gStatStrategy ? (gStatStrategy.fn + "/" + gStatStrategy.mode) : "fail"));
  if (gLastProbeLog.length > 0) {
    var limit = gLastProbeLog.length > 6 ? 6 : gLastProbeLog.length;
    for (var i = 0; i < limit; i++) {
      lines.push(gLastProbeLog[i]);
    }
  }
  return lines.join("\n");
}

function resetProbeLog() {
  gLastProbeLog = [];
}

function keepScreenAwake(seconds) {
  try {
    hmSetting.setBrightScreen(seconds || 60);
  } catch (e) {}
}

function releaseScreenAwake() {
  try {
    hmSetting.setBrightScreenCancel();
  } catch (e) {}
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
