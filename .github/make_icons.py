"""Build every icon and logo image from the app's artwork.

Usage: python3 make_icons.py   (needs pillow and cairosvg)

Reads .github/icon/artwork.jpg (the "Just a Game" tile on a dark backdrop) and
.github/icon/glyph.svg (the one-colour gamepad), then writes:
  .github/icon/source.png             legacy icon: the tile alone, transparent corners
  .github/icon/source_foreground.png  adaptive icon foreground: the whole artwork
  .github/icon/source_monochrome.png  Android 13+ themed icon layer (alpha only)
  patches/src/main/resources/feurstagram/icon/
      ic_<density>.png, ic_foreground.png, ic_monochrome.png
      brand/<res folder>/<name>.png   replacements for Instagram's own logos,
                                      named and sized like the originals
"""
import io
import shutil
from pathlib import Path

import cairosvg
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
WORKFLOW_DIR = ROOT / ".github" / "icon"
PATCH_DIR = ROOT / "patches" / "src" / "main" / "resources" / "feurstagram" / "icon"
FONT = ROOT / "design" / "fonts" / "GoogleSansFlex.ttf"

NAME = "Just a Game"
LEGACY = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
ADAPTIVE = 432  # 108dp at xxxhdpi

TILE = (147, 147, 877, 877)  # the rounded tile inside the 1024px artwork
TILE_RADIUS = 0.2            # its corner radius, as a share of its side

WHITE, BLACK = (255, 255, 255), (0, 0, 0)

# Instagram's own logos: (file, canvas size, what to draw, share of the canvas).
BRAND = [
    # Status bar icon of every notification, and of direct messages.
    ("drawable-xxhdpi/notification_icon", (72, 72), WHITE, 0.92),
    ("drawable-xxhdpi/direct_notification_icon", (72, 72), WHITE, 0.92),
    # Splash screen (colour and monochrome), QR card, about and survey screens.
    ("drawable-xxhdpi/instagram", (300, 300), "tile", 0.86),
    ("drawable-xxhdpi/instagram_black", (300, 300), BLACK, 0.86),
    ("drawable-xxhdpi/instagram_white", (300, 300), WHITE, 0.86),
    ("drawable-xxhdpi/nametag_card_glyph", (130, 130), WHITE, 1),
    ("drawable-xxhdpi/ig_logo", (288, 288), "tile", 1),
    ("drawable-xhdpi/survey_logo", (96, 96), "tile", 1),
    # Preview of the default icon in the in-app icon picker.
    ("mipmap-mdpi/project_aura_ig_logo_fg", (116, 116), "tile", 1),
    ("mipmap-hdpi/project_aura_ig_logo_fg", (232, 232), "tile", 1),
    ("mipmap-xhdpi/project_aura_ig_logo_fg", (232, 232), "tile", 1),
    ("mipmap-xxhdpi/project_aura_ig_logo_fg", (348, 348), "tile", 1),
    ("mipmap-xxxhdpi/project_aura_ig_logo_fg", (464, 464), "tile", 1),
    # Name in the home header (light and dark theme) and on the first-run page.
    ("drawable-xxhdpi/instagram_wordmark_ig_wordmark_r3_finalize_v1", (349, 99), ("name", BLACK), 1),
    ("drawable-night-xxhdpi/instagram_wordmark_ig_wordmark_r3_finalize_v1", (349, 99), ("name", WHITE), 1),
    ("drawable-xxhdpi/nux_dayone_landing_logo", (516, 150), ("name", WHITE), 1),
]


def tile(artwork):
    img = artwork.crop(TILE).convert("RGBA")
    side = img.size[0]
    mask = Image.new("L", (side * 4, side * 4), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, side * 4 - 1, side * 4 - 1), side * 4 * TILE_RADIUS, fill=255)
    img.putalpha(mask.resize(img.size, Image.LANCZOS))
    return img


def glyph(size, color):
    svg = (WORKFLOW_DIR / "glyph.svg").read_bytes()
    alpha = Image.open(io.BytesIO(cairosvg.svg2png(svg, output_width=size, output_height=size))).getchannel("A")
    return flat(alpha, color)


def name(size, color):
    """The app's name, as large as fits in size."""
    font = ImageFont.truetype(str(FONT), 200)
    font.set_variation_by_axes([900 if axis["name"] == b"Weight" else axis["default"] for axis in font.get_variation_axes()])
    left, top, right, bottom = font.getbbox(NAME)
    alpha = Image.new("L", (right - left, bottom - top), 0)
    ImageDraw.Draw(alpha).text((-left, -top), NAME, fill=255, font=font)
    scale = min(size[0] / alpha.width, size[1] / alpha.height)
    return flat(alpha.resize((round(alpha.width * scale), round(alpha.height * scale)), Image.LANCZOS), color)


def flat(alpha, color):
    img = Image.new("RGBA", alpha.size, color + (0,))
    img.putalpha(alpha)
    return img


def centred(img, size):
    canvas = Image.new("RGBA", size, img.getpixel((0, 0))[:3] + (0,))
    canvas.paste(img, ((size[0] - img.width) // 2, (size[1] - img.height) // 2))
    return canvas


def brand(size, kind, fill, app_tile):
    side = round(size[0] * fill)
    if kind == "tile":
        img = app_tile.resize((side, side), Image.LANCZOS)
    elif kind[0] == "name":
        img = name(size, kind[1])
    else:
        img = glyph(side, kind)
    return centred(img, size)


def save(img, path: Path):
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path, "PNG", optimize=True)
    print(f"wrote {path.relative_to(ROOT)} {img.size[0]}x{img.size[1]}")


def main():
    artwork = Image.open(WORKFLOW_DIR / "artwork.jpg").convert("RGB")
    app_tile = tile(artwork)
    # Themed icon layer: the gamepad across half of the 108dp canvas.
    mono = centred(glyph(512, WHITE), (1024, 1024))

    save(app_tile.resize((512, 512), Image.LANCZOS), WORKFLOW_DIR / "source.png")
    save(artwork, WORKFLOW_DIR / "source_foreground.png")
    save(mono, WORKFLOW_DIR / "source_monochrome.png")

    for density, px in LEGACY.items():
        save(app_tile.resize((px, px), Image.LANCZOS), PATCH_DIR / f"ic_{density}.png")
    save(artwork.resize((ADAPTIVE, ADAPTIVE), Image.LANCZOS), PATCH_DIR / "ic_foreground.png")
    save(mono.resize((ADAPTIVE, ADAPTIVE), Image.LANCZOS), PATCH_DIR / "ic_monochrome.png")

    shutil.rmtree(PATCH_DIR / "brand", ignore_errors=True)
    for file, size, kind, fill in BRAND:
        save(brand(size, kind, fill, app_tile), PATCH_DIR / "brand" / f"{file}.png")


if __name__ == "__main__":
    main()
