"""Give a built APK a new launcher icon and app name without recompiling resources.

Usage: python3 rebrand_apk.py <aapt2> <android.jar> <in.apk> <icon-dir> <app-name> <out.apk>
                             [<old-package> <new-package>]

Instagram's resources do not survive a decode/rebuild round trip, so the APK is
edited in place:
  * Icons: the manifest's android:icon / android:roundIcon are resolved with
    aapt2 down to their image files (through adaptive-icon and inset XMLs), and
    each image is redrawn at its own size and format: legacy and round icons and
    adaptive foregrounds from the new icon, backgrounds in its backdrop colour, and Android 13
    monochrome layers from the themed silhouette. A monochrome layer that is a
    vector XML (Instagram's is) is swapped for a compiled vector of the new
    icon's outline, built with aapt2.
  * Logos: Instagram's own status bar, splash and header logos are replaced by
    the images of the same resource name in the Custom icon patch's brand/ folder.
  * Name: the binary AndroidManifest.xml gets a literal android:label on
    <application> and on every launcher entry, and "Instagram" is replaced as a
    whole word in every string of resources.arsc (Settings > Accounts, widgets,
    share targets, permission texts).
  * Package: with the last two arguments, the package name is replaced in the
    manifest and resource table. The dex files need the same change:
    see extension/SwapExtension.java.
The old signature is dropped: the APK must be aligned and signed afterwards.
"""
import io
import re
import struct
import subprocess
import sys
import zipfile
from pathlib import Path

from PIL import Image

OLD_NAME = "Instagram"

BRAND_DIR = Path(__file__).resolve().parent.parent / "patches/src/main/resources/feurstagram/icon/brand"

ANDROID_NS = "http://schemas.android.com/apk/res/android"
ATTR_LABEL = 0x01010001
ATTR_ICON = 0x01010002
ATTR_NAME = 0x01010003
ATTR_ROUND_ICON = 0x0101052C
ATTR_DRAWABLE = 0x01010199

RES_STRING_POOL = 0x0001
RES_TABLE = 0x0002
RES_XML = 0x0003
RES_XML_START_ELEMENT = 0x0102
RES_XML_RESOURCE_MAP = 0x0180
UTF8_FLAG = 1 << 8
SORTED_FLAG = 1 << 0
TYPE_STRING = 0x03


# --- string pools ----------------------------------------------------------

class StringPool:
    """A ResStringPool chunk that can be edited and written back."""

    def __init__(self, data: bytes, offset: int):
        (_, header_size, size, count, style_count, flags,
         strings_start, styles_start) = struct.unpack_from("<HHIIIIII", data, offset)
        self.flags = flags
        self.utf8 = bool(flags & UTF8_FLAG)
        self.size = size
        base = offset + header_size
        string_offsets = struct.unpack_from(f"<{count}I", data, base)
        self.style_offsets = struct.unpack_from(f"<{style_count}I", data, base + 4 * count)
        self.strings = [self._read(data, offset + strings_start + o) for o in string_offsets]
        self.styles = data[offset + styles_start: offset + size] if style_count else b""

    def _read(self, data, pos):
        if self.utf8:
            _, pos = self._len8(data, pos)        # length in UTF-16 units
            n, pos = self._len8(data, pos)        # length in bytes
            return data[pos:pos + n].decode("utf-8", errors="surrogatepass")
        n, pos = self._len16(data, pos)
        return data[pos:pos + 2 * n].decode("utf-16-le", errors="surrogatepass")

    @staticmethod
    def _len8(data, pos):
        n = data[pos]
        if n & 0x80:
            return ((n & 0x7F) << 8) | data[pos + 1], pos + 2
        return n, pos + 1

    @staticmethod
    def _len16(data, pos):
        n = struct.unpack_from("<H", data, pos)[0]
        if n & 0x8000:
            return ((n & 0x7FFF) << 16) | struct.unpack_from("<H", data, pos + 2)[0], pos + 4
        return n, pos + 2

    def _encode(self, s: str) -> bytes:
        if self.utf8:
            raw = s.encode("utf-8", errors="surrogatepass")
            units = len(s.encode("utf-16-le", errors="surrogatepass")) // 2

            def ln(n):
                return bytes([n]) if n < 0x80 else bytes([0x80 | (n >> 8), n & 0xFF])
            return ln(units) + ln(len(raw)) + raw + b"\0"
        raw = s.encode("utf-16-le", errors="surrogatepass")
        n = len(raw) // 2
        ln = struct.pack("<H", n) if n < 0x8000 else struct.pack("<HH", 0x8000 | (n >> 16), n & 0xFFFF)
        return ln + raw + b"\0\0"

    def add(self, s: str) -> int:
        self.strings.append(s)
        return len(self.strings) - 1

    def build(self) -> bytes:
        body, offsets = bytearray(), []
        for s in self.strings:
            offsets.append(len(body))
            body += self._encode(s)
        while len(body) % 4:
            body += b"\0"
        header_size = 28
        strings_start = header_size + 4 * (len(self.strings) + len(self.style_offsets))
        styles_start = strings_start + len(body) if self.style_offsets else 0
        size = strings_start + len(body) + len(self.styles)
        # Strings were appended or changed: the pool is no longer sorted.
        flags = self.flags & ~SORTED_FLAG
        out = struct.pack("<HHIIIIII", RES_STRING_POOL, header_size, size, len(self.strings),
                          len(self.style_offsets), flags, strings_start, styles_start)
        out += struct.pack(f"<{len(offsets)}I", *offsets)
        out += struct.pack(f"<{len(self.style_offsets)}I", *self.style_offsets)
        return out + bytes(body) + self.styles


# --- binary XML --------------------------------------------------------------

class Element:
    def __init__(self, name, offset, attrs, parent):
        self.name, self.offset, self.attrs, self.parent = name, offset, attrs, parent
        self.children = []


def parse_xml(data: bytes):
    """Returns (pool, resource ids by string index, root elements)."""
    assert struct.unpack_from("<H", data, 0)[0] == RES_XML, "not a binary XML file"
    pos = struct.unpack_from("<H", data, 2)[0]
    pool, res_ids, roots, stack = None, [], [], []
    while pos < len(data):
        ctype, hsize, csize = struct.unpack_from("<HHI", data, pos)
        if ctype == RES_STRING_POOL:
            pool = StringPool(data, pos)
        elif ctype == RES_XML_RESOURCE_MAP:
            res_ids = list(struct.unpack_from(f"<{(csize - hsize) // 4}I", data, pos + hsize))
        elif ctype == RES_XML_START_ELEMENT:
            ext = pos + hsize
            _, name, attr_start, attr_size, attr_count = struct.unpack_from("<iIHHH", data, ext)
            attrs = []
            for i in range(attr_count):
                a = ext + attr_start + i * attr_size
                _, aname, raw, _, _, dtype, value = struct.unpack_from("<iIiHBBI", data, a)
                rid = res_ids[aname] if aname < len(res_ids) else 0
                attrs.append({"res": rid, "name": pool.strings[aname], "raw": raw,
                              "type": dtype, "data": value})
            el = Element(pool.strings[name], pos, attrs, stack[-1] if stack else None)
            (stack[-1].children if stack else roots).append(el)
            stack.append(el)
        elif ctype == 0x0103:  # end element
            stack.pop()
        pos += csize
    return pool, res_ids, roots


def walk(elements):
    for el in elements:
        yield el
        yield from walk(el.children)


def attr(el, res_id):
    return next((a for a in el.attrs if a["res"] == res_id), None)


def is_launcher(el, pool):
    for child in walk(el.children):
        if child.name == "category":
            a = attr(child, ATTR_NAME)
            if a and a["raw"] >= 0 and pool.strings[a["raw"]] == "android.intent.category.LAUNCHER":
                return True
    return False


def relabel_manifest(data: bytes, label: str) -> bytes:
    pool, res_ids, roots = parse_xml(data)
    targets = [el for el in walk(roots) if el.name == "application"
               or (el.name in ("activity", "activity-alias") and is_launcher(el, pool))]
    if not any(el.name == "application" for el in targets):
        sys.exit("AndroidManifest.xml has no <application>")

    # New strings go at the end of the pool so existing indices stay valid; the
    # label attribute name is only added when some element lacks one.
    value_index = pool.add(label)
    label_name_index = next((i for i, r in enumerate(res_ids) if r == ATTR_LABEL), None)
    ns_index = pool.strings.index(ANDROID_NS)
    if label_name_index is None and any(attr(el, ATTR_LABEL) is None for el in targets
                                        if el.name == "application"):
        sys.exit("Cannot add android:label: the manifest's resource map has no entry for it")

    header_size = struct.unpack_from("<H", data, 2)[0]
    out = bytearray(data[:header_size])
    pos = header_size
    edited = {el.offset: el for el in targets}
    while pos < len(data):
        ctype, hsize, csize = struct.unpack_from("<HHI", data, pos)
        chunk = bytearray(data[pos:pos + csize])
        if ctype == RES_STRING_POOL:
            chunk = bytearray(pool.build())
        elif ctype == RES_XML_START_ELEMENT and pos in edited:
            chunk = set_label(chunk, hsize, res_ids, value_index, label_name_index, ns_index,
                              add=edited[pos].name == "application")
        out += chunk
        pos += csize
    struct.pack_into("<I", out, 4, len(out))
    return bytes(out)


def rename_package(data: bytes, old: str, new: str) -> bytes:
    """Replaces the package name, also as a prefix of authorities and permissions."""
    pool_at = struct.unpack_from("<H", data, 2)[0]
    pool = StringPool(data, pool_at)
    count = sum(old in s for s in pool.strings)
    pool.strings = [s.replace(old, new) for s in pool.strings]
    out = bytearray(data[:pool_at]) + pool.build() + data[pool_at + pool.size:]
    struct.pack_into("<I", out, 4, len(out))
    print(f"renamed the package in {count} manifest string(s)")
    return bytes(out)


def rename_table_package(data: bytes, old: str, new: str) -> bytes:
    """Renames the package in resources.arsc: a fixed field of 128 UTF-16 units."""
    old_field, new_field = (n.encode("utf-16-le").ljust(256, b"\0") for n in (old, new))
    if data.count(old_field) != 1:
        sys.exit(f"resources.arsc does not hold exactly one package {old}")
    return data.replace(old_field, new_field)


def set_label(chunk, hsize, res_ids, value_index, label_name_index, ns_index, add):
    ext = hsize
    attr_start, attr_size, attr_count = struct.unpack_from("<HHH", chunk, ext + 8)
    first = ext + attr_start
    for i in range(attr_count):
        a = first + i * attr_size
        name = struct.unpack_from("<I", chunk, a + 4)[0]
        if name < len(res_ids) and res_ids[name] == ATTR_LABEL:
            struct.pack_into("<iHBBI", chunk, a + 8, value_index, 8, 0, TYPE_STRING, value_index)
            return chunk
    if not add:
        return chunk  # a launcher entry without a label shows the application's
    # Insert android:label, keeping attributes sorted by resource id.
    insert_at = attr_count
    for i in range(attr_count):
        name = struct.unpack_from("<I", chunk, first + i * attr_size + 4)[0]
        rid = res_ids[name] if name < len(res_ids) else 0xFFFFFFFF
        if rid > ATTR_LABEL:
            insert_at = i
            break
    new = struct.pack("<iIiHBBI", ns_index, label_name_index, value_index, 8, 0, TYPE_STRING, value_index)
    new += b"\0" * (attr_size - len(new))
    at = first + insert_at * attr_size
    chunk = chunk[:at] + new + chunk[at:]
    struct.pack_into("<H", chunk, ext + 12, attr_count + 1)
    # id/class/style attribute indices are 1-based positions: shift those after it.
    for off in (14, 16, 18):
        idx = struct.unpack_from("<H", chunk, ext + off)[0]
        if idx and idx - 1 >= insert_at:
            struct.pack_into("<H", chunk, ext + off, idx + 1)
    struct.pack_into("<I", chunk, 4, len(chunk))
    return chunk


def manifest_icons(data: bytes):
    """Resource ids of every icon the launcher may show."""
    _, _, roots = parse_xml(data)
    ids = set()
    for el in walk(roots):
        if el.name in ("application", "activity", "activity-alias"):
            for rid in (ATTR_ICON, ATTR_ROUND_ICON):
                a = attr(el, rid)
                if a and a["type"] == 0x01:  # reference
                    ids.add(a["data"])
    return ids


def drawable_refs(data: bytes):
    """(layer, resource id) for each drawable an adaptive-icon / inset XML points at."""
    _, _, roots = parse_xml(data)
    refs = []
    for el in walk(roots):
        a = attr(el, ATTR_DRAWABLE)
        if a and a["type"] == 0x01:
            layer = el.name if el.name in ("foreground", "background", "monochrome") else None
            if layer is None and el.parent is not None and el.parent.name in ("foreground", "background", "monochrome"):
                layer = el.parent.name
            refs.append((layer, a["data"]))
    return refs


# --- resources.arsc ------------------------------------------------------------

def rename_strings(data: bytes, old: str, new: str):
    ctype, hsize, _, _ = struct.unpack_from("<HHII", data, 0)
    assert ctype == RES_TABLE, "not a resource table"
    pool = StringPool(data, hsize)
    count = 0
    # Also with a Slavic or Finnic case ending, and glued to non-Latin script.
    word = re.compile(rf"(?<![A-Za-z0-9_]){re.escape(old)}(?:u|i|in|owi)?(?![A-Za-z0-9_])")
    for i, s in enumerate(pool.strings):
        # Styled strings come first in the pool; their spans index into the text.
        if i >= len(pool.style_offsets) and word.search(s):
            pool.strings[i] = word.sub(lambda _: new, s)
            print(f"  {s!r} -> {pool.strings[i]!r}")
            count += 1
    if not count:
        return data, 0
    out = bytearray(data[:hsize]) + pool.build() + data[hsize + pool.size:]
    struct.pack_into("<I", out, 4, len(out))
    return bytes(out), count


# --- icons -----------------------------------------------------------------------

def resource_files(aapt2: str, apk: str):
    """From `aapt2 dump resources`: resource id -> list of file paths, and
    "<type>-<config>/<name>" (e.g. drawable-xxhdpi/ig_logo) -> file path."""
    dump = subprocess.run([aapt2, "dump", "resources", apk], capture_output=True, text=True,
                          errors="replace", check=True).stdout
    files, names, current = {}, {}, None
    for line in dump.splitlines():
        m = re.match(r"\s*resource (0x[0-9a-f]+) (\S+)", line)
        if m:
            current, (kind, _, name) = int(m.group(1), 16), m.group(2).partition("/")
            continue
        f = re.search(r"\((\S*)\) \(file\) (\S+)", line)
        if f and current is not None:
            files.setdefault(current, []).append(f.group(2))
            names[f"{kind}-{f.group(1)}/{name}"] = f.group(2)
    return files, names


def brand_images(names):
    """Image path in the APK -> replacement logo."""
    images = {}
    for source in sorted(BRAND_DIR.glob("*/*.png")):
        name = f"{source.parent.name}/{source.stem}"
        if name in names:
            images[names[name]] = Image.open(source).convert("RGBA")
        else:
            print(f"warning: this APK has no {name}")
    if not images:
        sys.exit("None of Instagram's logos was found")
    return images


def icon_targets(apk_zip, files, icon_ids):
    """Image path in the APK -> kind ("legacy", "foreground", "background", "monochrome")."""
    targets = {}

    def visit(rid, kind, depth=0):
        if depth > 4:
            return
        for path in files.get(rid, []):
            if path.endswith(".xml"):
                refs = drawable_refs(apk_zip.read(path))
                for layer, ref in refs:
                    visit(ref, layer or kind, depth + 1)
                if not refs and kind != "legacy":
                    targets[path] = kind  # a leaf drawable: vector or shape
            else:
                targets[path] = kind

    for rid in icon_ids:
        visit(rid, "legacy")
    return targets


def monochrome_vector(icon_dir: str) -> str:
    """The themed icon layer: glyph.svg's path across half of the 108dp canvas."""
    path = re.search(r' d="([^"]+)"', Path(icon_dir, "glyph.svg").read_text()).group(1)
    return f"""<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <group android:translateX="27" android:translateY="27" android:scaleX="2.25" android:scaleY="2.25">
        <path android:fillColor="#FFFFFFFF" android:fillType="evenOdd" android:pathData="{path}"/>
    </group>
</vector>
"""


def compiled_vector(aapt2: str, android_jar: str, source: str) -> bytes:
    """Compiles a drawable XML with aapt2 and returns its binary form."""
    import os
    import tempfile
    with tempfile.TemporaryDirectory() as tmp:
        res = os.path.join(tmp, "res", "drawable")
        os.makedirs(res)
        with open(os.path.join(res, "d.xml"), "w") as f:
            f.write(source)
        with open(os.path.join(tmp, "AndroidManifest.xml"), "w") as f:
            f.write('<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="x.y"/>')
        subprocess.run([aapt2, "compile", "--dir", os.path.join(tmp, "res"), "-o", os.path.join(tmp, "r.zip")],
                       check=True)
        subprocess.run([aapt2, "link", "-I", android_jar, "--manifest", os.path.join(tmp, "AndroidManifest.xml"),
                        "--min-sdk-version", "26", "-o", os.path.join(tmp, "o.apk"), os.path.join(tmp, "r.zip")],
                       check=True)
        with zipfile.ZipFile(os.path.join(tmp, "o.apk")) as z:
            name = next(n for n in z.namelist() if n.startswith("res/") and n.endswith(".xml"))
            return z.read(name)


def render(original: bytes, kind: str, path: str, icons) -> bytes | None:
    if path.endswith(".xml"):
        return icons["monochrome_xml"] if kind == "monochrome" else None
    if path.endswith(".9.png") or not path.endswith((".png", ".webp", ".jpg")):
        return None
    old = Image.open(io.BytesIO(original))
    size = old.size
    if kind == "background":
        img = Image.new("RGB", size, icons["foreground"].getpixel((0, 0)))
    elif kind == "monochrome":
        img = icons["monochrome"].resize(size, Image.LANCZOS)
    elif kind == "foreground":
        img = icons["foreground"].resize(size, Image.LANCZOS)
    else:
        img = icons["legacy"].resize(size, Image.LANCZOS)
    return encode(img, path)


def encode(img, path: str) -> bytes:
    out = io.BytesIO()
    if path.endswith(".webp"):
        img.save(out, "WEBP", lossless=True)
    elif path.endswith(".jpg"):
        img.convert("RGB").save(out, "JPEG", quality=95)
    else:
        img.save(out, "PNG", optimize=True)
    return out.getvalue()


def main():
    aapt2, android_jar, in_apk, icon_dir, app_name, out_apk = sys.argv[1:7]
    packages = sys.argv[7:9]
    icons = {
        "monochrome_xml": compiled_vector(aapt2, android_jar, monochrome_vector(icon_dir)),
        "legacy": Image.open(f"{icon_dir}/source.png").convert("RGBA"),
        "foreground": Image.open(f"{icon_dir}/source_foreground.png").convert("RGB"),
        "monochrome": Image.open(f"{icon_dir}/source_monochrome.png").convert("RGBA"),
    }

    files, names = resource_files(aapt2, in_apk)
    logos = brand_images(names)
    with zipfile.ZipFile(in_apk) as zin:
        manifest = zin.read("AndroidManifest.xml")
        targets = icon_targets(zin, files, manifest_icons(manifest))
        if not targets:
            sys.exit("No launcher icon image found")

        replaced = 0
        with zipfile.ZipFile(out_apk, "w") as zout:
            for info in zin.infolist():
                name = info.filename
                # Drop the old signature: the APK is signed again afterwards.
                if name.startswith("META-INF/") and re.search(r"\.(SF|RSA|DSA|EC|MF)$", name):
                    continue
                data = zin.read(name)
                if name == "AndroidManifest.xml":
                    data = relabel_manifest(data, app_name)
                    print(f"labelled {name} \"{app_name}\"")
                    if packages:
                        data = rename_package(data, *packages)
                elif name == "resources.arsc":
                    data, count = rename_strings(data, OLD_NAME, app_name)
                    print(f"renamed {count} \"{OLD_NAME}\" string(s) in {name}")
                    if packages:
                        data = rename_table_package(data, *packages)
                elif name in logos:
                    data = encode(logos[name], name)
                    print(f"replaced {name} (logo)")
                elif name in targets:
                    new = render(data, targets[name], name, icons)
                    if new is None:
                        print(f"skipped {name} ({targets[name]}): not a bitmap")
                    else:
                        data = new
                        replaced += 1
                        print(f"replaced {name} ({targets[name]})")
                out = zipfile.ZipInfo(name, date_time=info.date_time)
                out.compress_type = info.compress_type
                out.external_attr = info.external_attr
                zout.writestr(out, data)

    if replaced == 0:
        sys.exit("No icon image was replaced")
    print(f"{replaced} icon images replaced")


if __name__ == "__main__":
    main()
