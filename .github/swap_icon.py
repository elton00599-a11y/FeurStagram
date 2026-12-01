"""Swap the launcher icon images inside an APK without recompiling resources.

Usage: python3 swap_icon.py <in.apk> <aapt2-dump-resources.txt> <source.png> <out.apk>

Instagram's resources do not survive a decode/rebuild round trip, so instead
every image file behind the launcher icon resources is overwritten in place
(same path, same pixel size, same format) and resources.arsc is left alone.
"""
import io
import re
import sys
import zipfile

from PIL import Image

in_apk, dump_path, source_path, out_apk = sys.argv[1:5]

# Resource name -> what to draw in its image files.
TARGETS = {
    "mipmap/icon": "image",                    # legacy (pre-Android 8) icon
    "mipmap/ig_launcher_foreground": "image",  # adaptive icon foreground
    "mipmap/ig_launcher_background": "black",  # adaptive icon background
}

source = Image.open(source_path).convert("RGB")

files = {}  # path in the APK -> kind
current = None
for line in open(dump_path, encoding="utf-8", errors="replace"):
    m = re.match(r"\s*resource 0x[0-9a-f]+ (\S+)", line)
    if m:
        current = m.group(1)
        continue
    if current in TARGETS:
        f = re.search(r"\(file\) (\S+)", line)
        if f:
            files[f.group(1)] = (current, TARGETS[current])

if not files:
    sys.exit("No icon files found in the resource dump")


def render(original: bytes, kind: str, path: str) -> bytes:
    old = Image.open(io.BytesIO(original))
    size = old.size
    if kind == "black":
        img = Image.new("RGB", size, (0, 0, 0))
    else:
        img = source.resize(size, Image.LANCZOS)
    out = io.BytesIO()
    if path.endswith(".webp"):
        img.save(out, "WEBP", lossless=True)
    else:
        img.save(out, "PNG", optimize=True)
    return out.getvalue()


replaced = 0
with zipfile.ZipFile(in_apk) as zin, zipfile.ZipFile(out_apk, "w") as zout:
    for info in zin.infolist():
        name = info.filename
        # Drop the old signature: the APK is signed again afterwards.
        if name.startswith("META-INF/") and re.search(r"\.(SF|RSA|DSA|EC|MF)$", name):
            continue
        data = zin.read(name)
        if name in files:
            res, kind = files[name]
            if name.endswith((".png", ".webp")) and not name.endswith(".9.png"):
                data = render(data, kind, name)
                replaced += 1
                print(f"replaced {name} ({res}, {kind})")
            else:
                print(f"skipped {name} ({res}): not a bitmap")
        new = zipfile.ZipInfo(name, date_time=info.date_time)
        new.compress_type = info.compress_type
        new.external_attr = info.external_attr
        zout.writestr(new, data)

if replaced == 0:
    sys.exit("No icon image was replaced")
print(f"{replaced} icon images replaced")
