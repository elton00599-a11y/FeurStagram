"""Build every launcher icon image from one photo of a round subject.

Usage: python3 make_icons.py <photo>

Finds the bright round subject in the photo (the app icon is a full moon on
black), then writes:
  .github/icon/source.png             legacy square icon, used by rebrand_apk.py
  .github/icon/source_foreground.png  adaptive icon foreground (safe-zone sized)
  .github/icon/source_monochrome.png  Android 13+ themed icon layer (alpha only)
  patches/src/main/resources/feurstagram/icon/ic_<density>.png, ic_foreground.png,
  ic_monochrome.png                   the same, at the sizes Custom icon bundles
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter, ImageOps

ROOT = Path(__file__).resolve().parent.parent
WORKFLOW_DIR = ROOT / ".github" / "icon"
PATCH_DIR = ROOT / "patches" / "src" / "main" / "resources" / "feurstagram" / "icon"

LEGACY = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
ADAPTIVE = 432  # 108dp at xxxhdpi

# Share of the canvas the subject's diameter takes up.
LEGACY_FILL = 0.78      # legacy icons are shown whole
FOREGROUND_FILL = 0.58  # adaptive layers are masked to the central 72dp of 108dp


def find_subject(photo: Image.Image):
    lum = np.asarray(photo.convert("L"), dtype=np.float32)
    ys, xs = np.nonzero(lum > 150)
    if len(xs) == 0:
        sys.exit("No bright subject found in the photo")
    cx, cy = (xs.min() + xs.max()) / 2, (ys.min() + ys.max()) / 2
    radius = max(xs.max() - xs.min(), ys.max() - ys.min()) / 2
    return cx, cy, radius


def crop(photo, cx, cy, radius, fill, size):
    """Square crop centred on the subject, padded with black where it runs out."""
    half = radius / fill
    box = (round(cx - half), round(cy - half), round(cx + half), round(cy + half))
    canvas = Image.new("RGB", (box[2] - box[0], box[3] - box[1]), (0, 0, 0))
    canvas.paste(photo.crop(box), (0, 0))
    return canvas.resize((size, size), Image.LANCZOS)


def monochrome(photo, cx, cy, radius, fill, size):
    """White disc whose alpha follows the surface, so the maria stay visible."""
    gray = crop(photo, cx, cy, radius, fill, size).convert("L")
    yy, xx = np.mgrid[0:size, 0:size]
    r = radius / (radius / fill) * size / 2
    disc = ((xx - size / 2 + 0.5) ** 2 + (yy - size / 2 + 0.5) ** 2) <= (r * 0.985) ** 2
    lum = np.asarray(gray, dtype=np.float32)
    inside = lum[disc]
    lo, hi = np.percentile(inside, 2), np.percentile(inside, 98)
    shade = np.clip((lum - lo) / max(hi - lo, 1), 0, 1)
    alpha = np.where(disc, 150 + 105 * shade, 0).astype(np.uint8)
    mask = Image.fromarray(alpha).filter(ImageFilter.GaussianBlur(size / 512))
    out = Image.new("RGBA", (size, size), (255, 255, 255, 0))
    out.putalpha(mask)
    return out


def save(img, path: Path):
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path, "PNG", optimize=True)
    print(f"wrote {path.relative_to(ROOT)} {img.size[0]}x{img.size[1]}")


def main():
    photo = ImageOps.exif_transpose(Image.open(sys.argv[1])).convert("RGB")
    cx, cy, radius = find_subject(photo)

    save(crop(photo, cx, cy, radius, LEGACY_FILL, 1024), WORKFLOW_DIR / "source.png")
    save(crop(photo, cx, cy, radius, FOREGROUND_FILL, 1024), WORKFLOW_DIR / "source_foreground.png")
    save(monochrome(photo, cx, cy, radius, FOREGROUND_FILL, 1024), WORKFLOW_DIR / "source_monochrome.png")

    for density, px in LEGACY.items():
        save(crop(photo, cx, cy, radius, LEGACY_FILL, px), PATCH_DIR / f"ic_{density}.png")
    save(crop(photo, cx, cy, radius, FOREGROUND_FILL, ADAPTIVE), PATCH_DIR / "ic_foreground.png")
    save(monochrome(photo, cx, cy, radius, FOREGROUND_FILL, ADAPTIVE), PATCH_DIR / "ic_monochrome.png")


if __name__ == "__main__":
    main()
