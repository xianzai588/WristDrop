#!/usr/bin/env python3
"""
Builds the Xiaomi Smart Band 7 companion mini-app `腕落存储` (WristDrop Storage)
into `dist/wristdrop-storage.bin` matching zmake's exact Zepp OS 1.0 format:
- DeviceRuntimeCore.App / DeviceRuntimeCore.Page registration via __$$hmAppManager$$__
- 100x100 circular matte-graphite icon on opaque black corners (Band 7 standard)
- Zepp OS Dialog TGA-P (type 1, 256-entry BGRA palette + SOMH ID header)
"""
import json
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parent
BUILD = ROOT / "build"
DIST = ROOT / "dist"
OUT_BIN = DIST / "wristdrop-storage.bin"


def generate_icon_tga_palette(dest: Path) -> None:
    """Draws a crisp 100x100 circular Band 7 icon and encodes as Dialog TGA-P (type 1)."""
    from PIL import Image, ImageDraw
    scale = 4
    size = 100
    s = size * scale

    # Opaque pure black canvas (matches ZeppOS-Toolbox 100x100 Band 7 icon convention)
    img = Image.new("RGBA", (s, s), (0, 0, 0, 255))
    draw = ImageDraw.Draw(img)

    # Matte graphite circle with subtle rim
    draw.ellipse([12, 12, s - 12, s - 12], fill=(28, 28, 32, 255), outline=(56, 56, 62, 255), width=6)

    # Three clean pill-shaped storage bars (blue=watchfaces, orange=apps, gray=system)
    x1, x2 = 96, s - 96
    draw.rounded_rectangle([x1, 114, x2, 158], radius=22, fill=(91, 155, 213, 255))
    draw.rounded_rectangle([x1, 178, x2 - 44, 222], radius=22, fill=(255, 106, 26, 255))
    draw.rounded_rectangle([x1, 242, x2 - 102, 286], radius=22, fill=(142, 142, 147, 255))

    icon = img.resize((size, size), Image.Resampling.LANCZOS).convert("RGBA")
    icon.save(ROOT / "icon_preview.png")

    # Quantize to <= 256 RGBA colors preserving crisp palette (matching zmake TGA-P)
    quant = icon.quantize(colors=256, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.NONE)
    rgba = quant.convert("RGBA")
    pixels = list(rgba.get_flattened_data())
    colors = rgba.getcolors(maxcolors=256)
    if colors is None:
        raise RuntimeError("Quantized icon exceeded 256 colors")

    palette = [val for _, val in colors]
    color_to_idx = {val: idx for idx, val in enumerate(palette)}
    while len(palette) < 256:
        palette.append((0, 0, 0, 255))

    # Build exact zmake Dialog TGA-P (type 1, 256 BGRA entries, SOMH header)
    w, h = rgba.size
    data = bytearray()
    data.append(46)                       # ID length
    data.append(1)                        # Has color map
    data.append(1)                        # Uncompressed color-mapped (TGA-P)
    data.extend(b"\x00\x00")              # Color map origin
    data.extend(len(palette).to_bytes(2, "little"))  # Palette length (256)
    data.append(32)                       # Palette entry depth (32 bits BGRA)
    data.extend(b"\x00\x00\x00\x00")      # X/Y origin
    data.extend(w.to_bytes(2, "little"))  # Width
    data.extend(h.to_bytes(2, "little"))  # Height
    data.append(8)                        # Index depth (8 bits)
    data.append(32)                       # Descriptor (top-left origin)

    # SOMH Zepp OS ID header (46 bytes)
    data.extend(b"SOMH")
    data.extend(w.to_bytes(2, "little"))
    data.extend(b"\x00" * 40)

    # Dialog mode BGRA palette
    for r, g, b, a in palette:
        data.extend((b, g, r, a))

    # Palette index pixels
    for px in pixels:
        data.append(color_to_idx[px])

    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_bytes(data)


def process_app_json(dest: Path) -> None:
    app_json = json.loads((ROOT / "app.json").read_text(encoding="utf-8"))
    app_json["app"]["version"] = {"code": 5, "name": "1.1.0"}
    target = app_json["targets"]["band-7"]
    app_json["platforms"] = target["platforms"]
    app_json["designWidth"] = target["designWidth"]
    app_json["module"] = target["module"]
    del app_json["targets"]
    app_json["packageInfo"] = {
        "mode": "preview",
        "timeStamp": round(time.time()),
        "expiredTime": 157680000,
        "zpm": "2.6.6",
        "zmake": "v1.9.2",
    }
    dest.write_text(json.dumps(app_json, ensure_ascii=False, indent=2), encoding="utf-8", newline="\n")


def inject_and_check_js(src: Path, dest: Path, helper_code: str) -> None:
    content = src.read_text(encoding="utf-8")
    if "// @inject utils/fs.js" in content:
        content = content.replace("// @inject utils/fs.js", helper_code)
    wrapped = "(() => {\n" + content + "\n})();\n"
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(wrapped, encoding="utf-8", newline="\n")

    subprocess.run(["node", "--check", str(dest)], check=True)


def verify_bundle() -> None:
    """Stdlib-only integrity & JS syntax verification for CI (no Pillow required)."""
    if not OUT_BIN.is_file():
        raise RuntimeError(f"Missing companion binary: {OUT_BIN}")

    # 1) Syntax-check all source JS files
    for src_js in sorted(ROOT.glob("*.js")) + sorted((ROOT / "utils").glob("*.js")) + sorted((ROOT / "page").glob("*.js")):
        subprocess.run(["node", "--check", str(src_js)], check=True)

    # 2) Verify built archive contents, manifest, LF line endings, and bundled JS syntax
    with ZipFile(OUT_BIN, "r") as zf:
        names = set(zf.namelist())
        for req in ("app.json", "app.js", "assets/icon.png"):
            if req not in names:
                raise RuntimeError(f"{OUT_BIN.name} missing required entry: {req}")

        manifest = json.loads(zf.read("app.json").decode("utf-8"))
        pages = manifest.get("module", {}).get("page", {}).get("pages", [])
        if not pages:
            raise RuntimeError("app.json declares no pages")

        with tempfile.TemporaryDirectory() as td:
            td_path = Path(td)
            js_entries = ["app.js"] + [f"{p}.js" for p in pages]
            for entry in js_entries:
                if entry not in names:
                    raise RuntimeError(f"{OUT_BIN.name} missing page script: {entry}")
                raw = zf.read(entry)
                if b"\r\n" in raw:
                    raise RuntimeError(f"{entry} in {OUT_BIN.name} contains CRLF line endings")
                tmp_file = td_path / entry
                tmp_file.parent.mkdir(parents=True, exist_ok=True)
                tmp_file.write_bytes(raw)
                subprocess.run(["node", "--check", str(tmp_file)], check=True)

    print(f"Verified {OUT_BIN} ({OUT_BIN.stat().st_size} bytes, {len(pages)} pages)")


def main() -> None:
    if "--verify" in sys.argv[1:]:
        verify_bundle()
        return

    if BUILD.exists():
        shutil.rmtree(BUILD)
    DIST.mkdir(parents=True, exist_ok=True)
    (BUILD / "page").mkdir(parents=True, exist_ok=True)
    (BUILD / "assets").mkdir(parents=True, exist_ok=True)

    process_app_json(BUILD / "app.json")
    generate_icon_tga_palette(BUILD / "assets" / "icon.png")

    helper = (ROOT / "utils" / "fs.js").read_text(encoding="utf-8")
    inject_and_check_js(ROOT / "app.js", BUILD / "app.js", "")
    for page_name in ("index.js", "scan.js", "storage.js", "apps.js", "watchfaces.js"):
        inject_and_check_js(ROOT / "page" / page_name, BUILD / "page" / page_name, helper)

    with ZipFile(OUT_BIN, "w", ZIP_DEFLATED) as zf:
        for file in sorted(BUILD.rglob("*")):
            if file.is_file():
                rel = file.relative_to(BUILD).as_posix()
                zf.write(file, rel)

    print(f"Built {OUT_BIN} ({OUT_BIN.stat().st_size} bytes)")
    verify_bundle()


if __name__ == "__main__":
    main()
