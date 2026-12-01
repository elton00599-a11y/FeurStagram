"""Point a decoded APK's launcher icon at the bundled Feurstagram icon.

Usage: python3 set_icon.py <decoded-apk-dir> <icon-dir>
"""
import pathlib
import shutil
import sys
import xml.etree.ElementTree as ET

ANDROID = "http://schemas.android.com/apk/res/android"
ICON = "feurstagram_icon"
DENSITIES = ["mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"]

app_dir = pathlib.Path(sys.argv[1])
icons = pathlib.Path(sys.argv[2])
res = app_dir / "res"

for density in DENSITIES:
    target = res / f"mipmap-{density}"
    target.mkdir(parents=True, exist_ok=True)
    shutil.copy(icons / f"ic_{density}.png", target / f"{ICON}.png")

nodpi = res / "drawable-nodpi"
nodpi.mkdir(parents=True, exist_ok=True)
shutil.copy(icons / "ic_foreground.png", nodpi / f"{ICON}_foreground.png")

adaptive = res / "mipmap-anydpi-v26"
adaptive.mkdir(parents=True, exist_ok=True)
(adaptive / f"{ICON}.xml").write_text(
    '<?xml version="1.0" encoding="utf-8"?>\n'
    f'<adaptive-icon xmlns:android="{ANDROID}">\n'
    '    <background android:drawable="@android:color/black"/>\n'
    f'    <foreground android:drawable="@drawable/{ICON}_foreground"/>\n'
    "</adaptive-icon>\n"
)

# Keep every namespace prefix as apktool wrote it.
manifest_path = app_dir / "AndroidManifest.xml"
for _, (prefix, uri) in ET.iterparse(manifest_path, events=["start-ns"]):
    ET.register_namespace(prefix, uri)
tree = ET.parse(manifest_path)
root = tree.getroot()


def use_icon(element):
    element.set(f"{{{ANDROID}}}icon", f"@mipmap/{ICON}")
    element.set(f"{{{ANDROID}}}roundIcon", f"@mipmap/{ICON}")


application = root.find("application")
if application is None:
    sys.exit("AndroidManifest.xml has no <application>")
use_icon(application)

changed = 0
for tag in ("activity", "activity-alias"):
    for component in application.iter(tag):
        launcher = any(
            c.get(f"{{{ANDROID}}}name") == "android.intent.category.LAUNCHER"
            for c in component.iter("category")
        )
        if launcher:
            use_icon(component)
            changed += 1

tree.write(manifest_path, encoding="utf-8", xml_declaration=True)
print(f"Icon set on <application> and {changed} launcher entries")
