#!/usr/bin/env python3
"""Vyu's icon artwork, every file of it, from the one geometry below.

    Scripts/make-icon-art.py            write every file
    Scripts/make-icon-art.py --check    write nothing; exit 1 if any file would change

The mark is two windows and a pointer ("two windows", the direction chosen on 2026-12-23): a
translucent window behind, a solid white window in front of it, and the pointer of the Mac you are
viewing in that front window, on a coral gradient. Nothing here is drawn by hand: the Mac icon, the
small and legacy art, the menu bar states, the Android adaptive icon and the iOS icon are all this
file's geometry, so moving a window moves it everywhere at once. design/README.md says which file
goes where; Sources/VyuMenuBar/StatusGlyph.swift draws the menu bar mark from the same numbers and
its `--check` holds that file to them.

PNGs are rendered with Quick Look (`qlmanage -t`), which is on every Mac. The two icons that may
carry no alpha (the iOS icon and the 1024 reference) are written again as RGB here, with no
dependency beyond zlib.
"""
import os
import subprocess
import sys
import tempfile
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CHECK = "--check" in sys.argv[1:]
problems = []

# MARK: The geometry, on the 1024 grid

CORAL_TOP, CORAL_BOTTOM = "#FF8A5C", "#D92E62"
SQUIRCLE = 229                      # the corner radius of a 1024 icon, where art masks itself
BACK = (150, 226, 560, 430, 84)     # x, y, width, height, corner radius
FRONT = (314, 368, 560, 430, 84)
BACK_OPACITY = 0.42
POINTER = [(500, 478), (590, 712), (634, 612), (734, 568)]
POINTER_STROKE = 34                 # round joins, the same colour as the fill: a soft-cornered arrow
# The mark's own bounds: x 150–874, y 226–798, so 724 x 572 centred on the canvas.
ART = (BACK[0], BACK[1], FRONT[0] + FRONT[2] - BACK[0], FRONT[1] + FRONT[3] - BACK[1])

# The simplified mark for 16 and 32 px: the windows larger and less offset, the back one more
# opaque, the pointer fatter. At 32 px the pointer still reads as a pointer; at 16 px it is the
# dark wedge that tells Vyu from any other two rectangles.
SMALL_BACK = (150, 238, 620, 478, 96)
SMALL_FRONT = (254, 346, 620, 478, 96)
SMALL_OPACITY = 0.55
SMALL_POINTER = [(452, 494), (556, 760), (608, 644), (724, 592)]
SMALL_POINTER_STROKE = 62
SMALL_INSET = 64                    # the pre-masked tile's margin on the 1024 grid


def gradient(ident, top=CORAL_TOP, bottom=CORAL_BOTTOM):
    return (f'<linearGradient id="{ident}" x1="0" y1="0" x2="0" y2="1">'
            f'<stop offset="0" stop-color="{top}"/><stop offset="1" stop-color="{bottom}"/></linearGradient>')


def num(v):
    """A number as short as it can be written, so the files diff cleanly."""
    s = f"{float(v):.4f}".rstrip("0").rstrip(".")
    return s if s not in ("", "-0") else "0"


def rrect(x, y, w, h, r, **attrs):
    extra = "".join(f' {k.replace("_", "-")}="{v}"' for k, v in attrs.items())
    return f'<rect x="{num(x)}" y="{num(y)}" width="{num(w)}" height="{num(h)}" rx="{num(r)}"{extra}/>'


def rrect_path(x, y, w, h, r):
    """The same rounded rectangle as a path, for Android's VectorDrawable (which has no rect)."""
    return (f"M{num(x + r)},{num(y)}h{num(w - 2 * r)}a{num(r)},{num(r)} 0 0 1 {num(r)},{num(r)}"
            f"v{num(h - 2 * r)}a{num(r)},{num(r)} 0 0 1 {num(-r)},{num(r)}"
            f"h{num(-(w - 2 * r))}a{num(r)},{num(r)} 0 0 1 {num(-r)},{num(-r)}"
            f"v{num(-(h - 2 * r))}a{num(r)},{num(r)} 0 0 1 {num(r)},{num(-r)}z")


def pointer_path(points):
    head = f"M{num(points[0][0])} {num(points[0][1])}"
    rest = " ".join(f"{num(x)} {num(y)}" for x, y in points[1:])
    return f"{head} {rest}Z"


def pointer_svg(points, stroke, colour=CORAL_BOTTOM):
    return (f'<path d="{pointer_path(points)}" fill="{colour}" stroke="{colour}" '
            f'stroke-width="{num(stroke)}" stroke-linejoin="round"/>')


def scaled(points, s, dx, dy):
    return [(x * s + dx, y * s + dy) for x, y in points]


# MARK: The Mac's icon

def mark(back=BACK, front=FRONT, opacity=BACK_OPACITY, points=POINTER, stroke=POINTER_STROKE,
         groups=False):
    """The mark alone, with no background."""
    b = rrect(*back, fill="#fff", fill_opacity=num(opacity))
    f = rrect(*front, fill="#fff")
    p = pointer_svg(points, stroke)
    if groups:
        return f'<g id="back">{b}</g><g id="front">{f}</g><g id="pointer">{p}</g>'
    return b + f + p


def svg(body, width=1024, height=1024, defs=""):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{num(width)}" height="{num(height)}" '
            f'viewBox="0 0 {num(width)} {num(height)}">{defs}{body}</svg>')


def mac_master():
    """The Icon Composer master: the full square, groups named for its layers. macOS 26 and later
    mask and light it themselves, so nothing here is rounded."""
    body = f'<g id="background"><rect width="1024" height="1024" fill="url(#bg)"/></g>' + mark(groups=True)
    return svg(body, defs=f"<defs>{gradient('bg')}</defs>")


def mac_small():
    """16 and 32 px: pre-masked, since an .icns carries its own shape."""
    side = 1024 - 2 * SMALL_INSET
    r = round(side * SQUIRCLE / 1024)
    tile = rrect(SMALL_INSET, SMALL_INSET, side, side, r, fill="url(#bg)")
    clip = (f'<clipPath id="sq">{rrect(SMALL_INSET, SMALL_INSET, side, side, r)}</clipPath>')
    art = mark(SMALL_BACK, SMALL_FRONT, SMALL_OPACITY, SMALL_POINTER, SMALL_POINTER_STROKE)
    return svg(f'<g clip-path="url(#sq)">{tile}{art}</g>',
               defs=f"<defs>{gradient('bg')}{clip}</defs>")


def mac_legacy():
    """macOS 14 and 15: the squircle with its own shadow, 824 inside the 1024 grid, as every icon
    of that era draws itself."""
    inset, side, r = 100, 824, 185
    s = side / 1024
    clip = f'<clipPath id="sq">{rrect(inset, inset, side, side, r)}</clipPath>'
    shadow = ('<filter id="lift" x="-10%" y="-10%" width="120%" height="125%">'
              '<feDropShadow dx="0" dy="12" stdDeviation="14" flood-color="#000000" flood-opacity="0.32"/></filter>')
    body = (f'<g filter="url(#lift)">{rrect(inset, inset, side, side, r, fill="#000000")}</g>'
            f'<g clip-path="url(#sq)"><g transform="translate({inset} {inset}) scale({num(s)})">'
            f'<rect width="1024" height="1024" fill="url(#bg)"/>{mark()}</g></g>'
            f'{rrect(inset + 0.75, inset + 0.75, side - 1.5, side - 1.5, r - 0.5, fill="none", stroke="#ffffff", stroke_opacity="0.16", stroke_width="1.5")}')
    return svg(body, defs=f"<defs>{gradient('bg')}{clip}{shadow}</defs>")


def ios_master():
    """The iOS app's and the README's icon: the full square, which iOS masks itself."""
    body = f'<g id="background"><rect width="1024" height="1024" fill="url(#bg)"/></g>' + mark(groups=True)
    return ('<?xml version="1.0" encoding="UTF-8"?>\n'
            '<!-- Vyu\'s icon on the 1024 grid, full square: iOS and the README mask it themselves.\n'
            '     Four groups, which are Icon Composer\'s layers: background, back, front, pointer.\n'
            '     Written by Scripts/make-icon-art.py; edit the geometry there, not this file. -->\n'
            + svg(body, defs=f"<defs>{gradient('bg')}</defs>") + "\n")


# MARK: The menu bar mark (21 x 18 pt, template)

GLYPH = (21, 18)
GLYPH_ART_WIDTH = 19.0
GS = GLYPH_ART_WIDTH / ART[2]                       # the icon grid to points
GLYPH_ORIGIN = (1.0, (GLYPH[1] - ART[3] * GS) / 2)  # centred in the 21 x 18 box


def g(x, y):
    return (GLYPH_ORIGIN[0] + (x - ART[0]) * GS, GLYPH_ORIGIN[1] + (y - ART[1]) * GS)


GLYPH_BACK = (*g(BACK[0], BACK[1]), BACK[2] * GS, BACK[3] * GS, BACK[4] * GS)
GLYPH_FRONT = (*g(FRONT[0], FRONT[1]), FRONT[2] * GS, FRONT[3] * GS, FRONT[4] * GS)
GLYPH_RING = 1.5                                    # the back window is an outline, so it stays crisp
GLYPH_MIDDLE = (GLYPH_FRONT[0] + GLYPH_FRONT[2] / 2, GLYPH_FRONT[1] + GLYPH_FRONT[3] / 2)
GLYPH_DOT = 1.9                                     # connected: a dot cut out of the front window
GLYPH_PICTURE = (7.0, 4.6, 1.0)                     # streaming: a window cut out of it
# attention: a badge at the lower right, with a gap notched out of the window around it. The
# icon's pointer is no mark here: at 18 pt it is six pixels across and reads as noise.
GLYPH_BADGE = (GLYPH_FRONT[0] + GLYPH_FRONT[2] - 3.0, GLYPH_FRONT[1] + GLYPH_FRONT[3] - 2.3, 3.0)
GLYPH_BADGE_GAP = 1.0


def ring_path(x, y, w, h, r, thickness):
    """An outlined rounded rectangle as one even-odd path: the outer rectangle, then the inner."""
    inner_r = max(r - thickness, 0.2)
    return rrect_path(x, y, w, h, r) + rrect_path(x + thickness, y + thickness,
                                                  w - 2 * thickness, h - 2 * thickness, inner_r)


def circle_path(cx, cy, r):
    return (f"M{num(cx - r)},{num(cy)}a{num(r)},{num(r)} 0 1 0 {num(2 * r)},0"
            f"a{num(r)},{num(r)} 0 1 0 {num(-2 * r)},0z")


def glyph_svg(state):
    """One state as a template image: black on nothing. The front window is solid and each state's
    mark is cut out of it, so nothing is added beside the mark and every state keeps its shape."""
    back = f'<path d="{ring_path(*GLYPH_BACK, GLYPH_RING)}" fill="#000000" fill-rule="evenodd"/>'
    front = rrect_path(*GLYPH_FRONT)
    cx, cy = GLYPH_MIDDLE
    if state == "idle":
        return svg(back + f'<path d="{front}" fill="#000000"/>', *GLYPH)
    if state == "connected":
        cut = circle_path(cx, cy, GLYPH_DOT)
    elif state == "streaming":
        w, h, r = GLYPH_PICTURE
        cut = rrect_path(cx - w / 2, cy - h / 2, w, h, r)
    else:                                   # attention
        bx, by, r = GLYPH_BADGE
        cut = circle_path(bx, by, r + GLYPH_BADGE_GAP)
    body = back + f'<path d="{front} {cut}" fill="#000000" fill-rule="evenodd"/>'
    if state == "attention":
        bx, by, r = GLYPH_BADGE
        body += f'<circle cx="{num(bx)}" cy="{num(by)}" r="{num(r)}" fill="#000000"/>'
    return svg(body, *GLYPH)


# MARK: Android

AND = 108.0                 # the adaptive icon's grid, in dp
AND_ART_WIDTH = 50.0        # every corner inside the 66 dp safe circle
AS = AND_ART_WIDTH / ART[2]
AND_ORIGIN = ((AND - ART[2] * AS) / 2, (AND - ART[3] * AS) / 2)


def a(x, y):
    return (AND_ORIGIN[0] + (x - ART[0]) * AS, AND_ORIGIN[1] + (y - ART[1]) * AS)


AND_BACK = (*a(BACK[0], BACK[1]), BACK[2] * AS, BACK[3] * AS, BACK[4] * AS)
AND_FRONT = (*a(FRONT[0], FRONT[1]), FRONT[2] * AS, FRONT[3] * AS, FRONT[4] * AS)
AND_POINTER = [a(x, y) for x, y in POINTER]
AND_POINTER_STROKE = POINTER_STROKE * AS


def android_foreground_body(back_fill, back_alpha, front_fill, pointer_fill):
    return (f'<path d="{rrect_path(*AND_BACK)}" fill="{back_fill}" fill-opacity="{num(back_alpha)}"/>'
            f'<path d="{rrect_path(*AND_FRONT)}" fill="{front_fill}"/>'
            f'<path d="{pointer_path(AND_POINTER)}" fill="{pointer_fill}" stroke="{pointer_fill}" '
            f'stroke-width="{num(AND_POINTER_STROKE)}" stroke-linejoin="round"/>')


def android_background():
    return svg(f'<rect width="108" height="108" fill="url(#bg)"/>', AND, AND,
               defs=f"<defs>{gradient('bg')}</defs>")


def android_foreground():
    return svg(android_foreground_body("#ffffff", BACK_OPACITY, "#ffffff", CORAL_BOTTOM), AND, AND)


def android_monochrome():
    """One colour, which the system tints: the back window lighter, the pointer cut out of the
    front one (even-odd), so all three parts still read."""
    stroked = (f'<path d="{pointer_path(AND_POINTER)}" fill="#000" stroke="#000" '
               f'stroke-width="{num(AND_POINTER_STROKE)}" stroke-linejoin="round"/>')
    return svg(f'<path d="{rrect_path(*AND_BACK)}" fill="#000000" fill-opacity="0.45"/>'
               f'<mask id="m"><path d="{rrect_path(*AND_FRONT)}" fill="#fff"/>{stroked}</mask>'
               f'<path d="{rrect_path(*AND_FRONT)}" fill="#000000" mask="url(#m)"/>', AND, AND)


def android_notification():
    """24 dp, white on nothing: the menu bar mark, scaled."""
    s = 24 / GLYPH[0]
    body = glyph_svg("idle").split(">", 1)[1].rsplit("</svg>", 1)[0].replace("#000000", "#ffffff")
    return svg(f'<g transform="scale({num(s)})">{body}</g>', 24, 24)


def android_preview():
    return svg(f'<rect width="108" height="108" fill="url(#bg)"/>'
               + android_foreground_body("#ffffff", BACK_OPACITY, "#ffffff", CORAL_BOTTOM),
               AND, AND, defs=f"<defs>{gradient('bg')}</defs>")


MASKS_SIZE = (880, 360)


def android_masks():
    """The adaptive icon under the three masks a launcher may use, for the design review. A
    launcher shows the middle 72 dp of the 108 dp grid, which is where the mask falls."""
    shapes = [("circle", '<circle cx="54" cy="54" r="36"/>'),
              ("squircle", rrect(18, 18, 72, 72, 20)),
              ("rounded square", rrect(18, 18, 72, 72, 10))]
    cell, pad = 240, 40
    width, height = MASKS_SIZE
    scale = cell / 72
    out = [f'<rect width="{width}" height="{height}" fill="#f3f4f6"/>']
    defs = gradient("bg")
    inner = android_preview().split(">", 1)[1].rsplit("</svg>", 1)[0]
    for i, (name, shape) in enumerate(shapes):
        x = pad + i * (cell + pad)
        defs += f'<clipPath id="c{i}">{shape}</clipPath>'
        out.append(f'<g transform="translate({num(x - 18 * scale)} {num(pad - 18 * scale)}) scale({num(scale)})">'
                   f'<g clip-path="url(#c{i})">{inner}</g></g>')
        out.append(f'<text x="{num(x + cell / 2)}" y="{pad + cell + 36}" text-anchor="middle" '
                   f'font-family="Helvetica Neue" font-size="20" fill="#15171c">{name}</text>')
    return svg("".join(out), width, height, defs=f"<defs>{defs}</defs>")


# MARK: Android's VectorDrawables, from the same paths

def vector_drawable(comment, paths, grid=AND):
    out = ['<?xml version="1.0" encoding="utf-8"?>', comment,
           '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
           f'    android:width="{num(grid)}dp"', f'    android:height="{num(grid)}dp"',
           f'    android:viewportWidth="{num(grid)}"', f'    android:viewportHeight="{num(grid)}">']
    out += paths
    out.append("</vector>")
    return "\n".join(out) + "\n"


def vd_path(data, colour=None, alpha=None, fill_type=None, note=None):
    out = []
    if note:
        out.append(f"    <!-- {note} -->")
    out.append("    <path")
    if colour:
        out.append(f'        android:fillColor="{colour}"')
    if alpha is not None:
        out.append(f'        android:fillAlpha="{num(alpha)}"')
    if fill_type:
        out.append(f'        android:fillType="{fill_type}"')
    out.append(f'        android:pathData="{data}" />')
    return "\n".join(out)


def stroked_pointer_outline(points, stroke):
    """The pointer with its round-joined stroke, as one filled path: a VectorDrawable has no
    stroke-linejoin that matches, and a hole must be one subpath. The arrow is convex but for its
    notch, so each corner becomes an arc of radius stroke/2 around the point."""
    import math
    r = stroke / 2
    n = len(points)
    out = []
    for i in range(n):
        prev, cur, nxt = points[i - 1], points[i], points[(i + 1) % n]

        def unit(p, q):
            dx, dy = q[0] - p[0], q[1] - p[1]
            d = math.hypot(dx, dy)
            return (dx / d, dy / d)

        a_in = unit(prev, cur)
        a_out = unit(cur, nxt)
        # The outward normal of each edge, for a path wound clockwise on a y-down grid.
        left = (-a_in[1], a_in[0])
        right = (-a_out[1], a_out[0])
        cross = a_in[0] * a_out[1] - a_in[1] * a_out[0]
        p1 = (cur[0] + left[0] * r, cur[1] + left[1] * r)
        p2 = (cur[0] + right[0] * r, cur[1] + right[1] * r)
        if not out:
            out.append(f"M{num(p1[0])},{num(p1[1])}")
        else:
            out.append(f"L{num(p1[0])},{num(p1[1])}")
        sweep = 1 if cross > 0 else 0
        out.append(f"A{num(r)},{num(r)} 0 0 {sweep} {num(p2[0])},{num(p2[1])}")
    out.append("z")
    return "".join(out)


# MARK: PNG

def quicklook(svg_text, width, height, source):
    """One Quick Look render, in pixels. It writes a square thumbnail and never draws one larger
    than the SVG's own width and height, so the art is centred in a square canvas whose size is the
    pixels wanted, rendered, and cropped back. `source` is the art's size in its own units."""
    sw, sh = source
    units, side = max(sw, sh), max(width, height)
    body = svg_text.split(">", 1)[1].rsplit("</svg>", 1)[0]
    # Quick Look lays the SVG out in a page of its own and scales the page down to the size asked
    # for, so an SVG smaller than that page comes back shrunk inside it (a 21-point glyph asked for
    # at 42 px arrived 6 px wide). The wrapper is always at least 1024 points, whatever the art's
    # units, and Quick Look scales it down.
    page = max(side, 1024)
    square = (f'<svg xmlns="http://www.w3.org/2000/svg" width="{page}" height="{page}" '
              f'viewBox="0 0 {num(units)} {num(units)}">'
              f'<g transform="translate({num((units - sw) / 2)} {num((units - sh) / 2)})">{body}</g></svg>')
    with tempfile.TemporaryDirectory() as tmp:
        src = os.path.join(tmp, "art.svg")
        with open(src, "w") as f:
            f.write(square)
        subprocess.run(["qlmanage", "-t", "-s", str(side), "-o", tmp, src],
                       check=True, capture_output=True)
        made = os.path.join(tmp, "art.svg.png")
        if not os.path.exists(made):
            raise SystemExit("Quick Look rendered nothing")
        if (width, height) != (side, side):
            subprocess.run(["sips", "-c", str(height), str(width), made, "--out", made],
                           check=True, capture_output=True)
        return read_png_rgba(open(made, "rb").read())


def render_png(svg_text, width, height, path, source=(1024, 1024), opaque=False):
    """An SVG as a PNG, alpha and all.

    Quick Look flattens every thumbnail onto white, so art with transparency (the legacy icon's
    corners and its shadow, the menu bar's template images) would come back as white. Rendering it
    twice, once on white and once on black, gives that back exactly: a pixel drawn with coverage a
    reads `c·a + (1-a)` on white and `c·a` on black, so a = 1 - (white - black) and c·a is the
    black pass itself. An icon that may carry no alpha at all is rendered once, on white.
    """
    body = svg_text.split(">", 1)[1].rsplit("</svg>", 1)[0]
    sw, sh = source

    def on(colour):
        return svg(f'<rect x="{num(-sw)}" y="{num(-sh)}" width="{num(3 * sw)}" height="{num(3 * sh)}" '
                   f'fill="{colour}"/>{body}', sw, sh)

    if opaque:
        w, h, rows = quicklook(on("#ffffff"), width, height, source)
        write(path, encode_png(w, h, rows, alpha=False), binary=True)
        return
    w, h, white = quicklook(on("#ffffff"), width, height, source)
    _, _, black = quicklook(on("#000000"), width, height, source)
    out = []
    for wr, br in zip(white, black):
        row = bytearray(w * 4)
        for x in range(w):
            i = x * 4
            a = 0
            for c in range(3):
                a += 255 - (wr[i + c] - br[i + c])
            a = min(255, max(0, round(a / 3)))
            row[i + 3] = a
            for c in range(3):                      # the black pass is the colour premultiplied
                row[i + c] = min(255, round(br[i + c] * 255 / a)) if a else 0
        out.append(bytes(row))
    write(path, encode_png(w, h, out, alpha=True), binary=True)


def read_png_rgba(data):
    """Enough of PNG to read what Quick Look writes: 8-bit RGBA, no interlace."""
    assert data[:8] == b"\x89PNG\r\n\x1a\n", "not a PNG"
    pos, idat, width = 8, b"", None
    while pos < len(data):
        length = int.from_bytes(data[pos:pos + 4], "big")
        kind = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        if kind == b"IHDR":
            width = int.from_bytes(body[0:4], "big")
            height = int.from_bytes(body[4:8], "big")
            depth, colour, _, _, interlace = body[8:13]
            assert (depth, colour, interlace) == (8, 6, 0), f"PNG is {depth}-bit type {colour}"
        elif kind == b"IDAT":
            idat += body
        elif kind == b"IEND":
            break
        pos += 12 + length
    raw = zlib.decompress(idat)
    stride = width * 4
    rows, prev = [], bytearray(stride)
    pos = 0
    for _ in range(height):
        filt = raw[pos]
        line = bytearray(raw[pos + 1:pos + 1 + stride])
        pos += 1 + stride
        for i in range(stride):
            left = line[i - 4] if i >= 4 else 0
            up = prev[i]
            upleft = prev[i - 4] if i >= 4 else 0
            if filt == 1:
                line[i] = (line[i] + left) & 0xFF
            elif filt == 2:
                line[i] = (line[i] + up) & 0xFF
            elif filt == 3:
                line[i] = (line[i] + (left + up) // 2) & 0xFF
            elif filt == 4:
                p = left + up - upleft
                pa, pb, pc = abs(p - left), abs(p - up), abs(p - upleft)
                pred = left if (pa <= pb and pa <= pc) else (up if pb <= pc else upleft)
                line[i] = (line[i] + pred) & 0xFF
        rows.append(bytes(line))
        prev = line
    return width, height, rows


def encode_png(width, height, rows, alpha):
    """8-bit RGBA or, where an app icon may carry no alpha channel at all, RGB on white."""
    out = bytearray()
    for row in rows:
        out.append(1)       # filter 1 (left): these are flat shapes and smooth gradients
        if alpha:
            line = bytearray(row)
            step = 4
        else:
            line = bytearray(width * 3)
            for x in range(width):
                a = row[x * 4 + 3]
                for c in range(3):
                    value = row[x * 4 + c]
                    line[x * 3 + c] = value if a == 255 else (value * a + 255 * (255 - a)) // 255
            step = 3
        for i in range(len(line) - 1, step - 1, -1):
            line[i] = (line[i] - line[i - step]) & 0xFF
        out += line

    def chunk(kind, body):
        return (len(body).to_bytes(4, "big") + kind + body
                + zlib.crc32(kind + body).to_bytes(4, "big"))

    ihdr = width.to_bytes(4, "big") + height.to_bytes(4, "big") + bytes([8, 6 if alpha else 2, 0, 0, 0])
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
            + chunk(b"IDAT", zlib.compress(bytes(out), 9)) + chunk(b"IEND", b""))


# MARK: Writing

def write(relative, content, binary=False):
    path = os.path.join(ROOT, relative)
    data = content if binary else content.encode()
    old = open(path, "rb").read() if os.path.exists(path) else None
    if old == data:
        return
    if CHECK:
        problems.append(relative)
        return
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)
    print(f"wrote {relative}")


def remove(relative):
    path = os.path.join(ROOT, relative)
    if not os.path.exists(path):
        return
    if CHECK:
        problems.append(f"{relative} (should be gone)")
        return
    os.remove(path)
    print(f"removed {relative}")


def main():
    # The Mac
    write("design/icons/mac/mac_icon.svg", mac_master() + "\n")
    write("design/icons/mac/mac_icon_small.svg", mac_small() + "\n")
    write("design/icons/mac/mac_icon_legacy.svg", mac_legacy() + "\n")
    render_png(mac_master(), 1024, 1024, "design/icons/mac/mac_icon_1024.png", opaque=True)
    render_png(mac_legacy(), 1024, 1024, "design/icons/mac/mac_icon_legacy_1024.png")
    for size, name in [(16, "mac_icon_16.png"), (32, "mac_icon_16@2x.png"),
                       (32, "mac_icon_32.png"), (64, "mac_icon_32@2x.png")]:
        render_png(mac_small(), size, size, f"design/icons/mac/{name}")

    # Icon Composer's document: the layers macOS 26 and later light and mask themselves.
    write("Packaging/AppIcon.icon/Assets/back.svg", svg(rrect(*BACK, fill="#fff", fill_opacity=num(BACK_OPACITY))) + "\n")
    write("Packaging/AppIcon.icon/Assets/front.svg", svg(rrect(*FRONT, fill="#fff")) + "\n")
    write("Packaging/AppIcon.icon/Assets/pointer.svg", svg(pointer_svg(POINTER, POINTER_STROKE)) + "\n")
    remove("Packaging/AppIcon.icon/Assets/pane.svg")
    remove("Packaging/AppIcon.icon/Assets/sill.svg")
    write("Packaging/AppIcon.icon/icon.json", icon_json())

    # The menu bar, four states (StatusGlyph.swift draws them from the same numbers)
    for state in ("idle", "connected", "streaming", "attention"):
        art = glyph_svg(state)
        write(f"design/icons/mac/menubar/menubar_{state}.svg", art + "\n")
        render_png(art, GLYPH[0], GLYPH[1], f"design/icons/mac/menubar/menubar_{state}.png", source=GLYPH)
        render_png(art, GLYPH[0] * 2, GLYPH[1] * 2, f"design/icons/mac/menubar/menubar_{state}@2x.png",
                   source=GLYPH)
    # The four states on a bar were four more PNGs to keep in step; `VyuMenuBar -VyuRenderPreviews`
    # writes glyphs.png from the code that actually draws them.
    for name in ("menubar_check_dark@1x.png", "menubar_check_dark@2x.png",
                 "menubar_check_light@1x.png", "menubar_check_light@2x.png"):
        remove(f"design/icons/mac/menubar/{name}")

    # iOS and the README
    write("design/AppIcon.svg", ios_master())
    render_png(ios_master(), 1024, 1024, "iOSClient/Assets.xcassets/AppIcon.appiconset/AppIcon.png",
               opaque=True)

    # Android
    write("design/icons/android/android_icon_background.svg", android_background() + "\n")
    write("design/icons/android/android_icon_foreground.svg", android_foreground() + "\n")
    write("design/icons/android/android_icon_monochrome.svg", android_monochrome() + "\n")
    write("design/icons/android/android_notification.svg", android_notification() + "\n")
    write("design/icons/android/android_icon.svg", android_preview() + "\n")
    render_png(android_preview(), 512, 512, "design/icons/android/android_icon_512.png", source=(AND, AND))
    render_png(android_masks(), *MASKS_SIZE, "design/icons/android/android_icon_masks.png",
               source=MASKS_SIZE)
    write_android_drawables()

    check_status_glyph()

    if CHECK and problems:
        print("out of date: " + ", ".join(problems))
        return 1
    if CHECK:
        print("every icon file is what the geometry says")
    return 0


def check_status_glyph():
    """Sources/VyuMenuBar/StatusGlyph.swift draws the menu bar mark rather than loading a PNG, so
    it carries these numbers itself. If the geometry here moves, that file has to move with it."""
    source = open(os.path.join(ROOT, "Sources/VyuMenuBar/StatusGlyph.swift")).read()
    wanted = [
        (f"CGRect(x: {num(BACK[0])}, y: {num(BACK[1])}, width: {num(BACK[2])}, height: {num(BACK[3])})",
         "the window behind"),
        (f"CGRect(x: {num(FRONT[0])}, y: {num(FRONT[1])}, width: {num(FRONT[2])}, height: {num(FRONT[3])})",
         "the window in front"),
        (f"iconCorner: CGFloat = {num(BACK[4])}", "the corner"),
        (f"scale = {num(GLYPH_ART_WIDTH)} / iconMark.width", "the mark's width in the box"),
        (f"NSSize(width: {num(GLYPH[0])}, height: {num(GLYPH[1])})", "the box"),
        (f"ring: CGFloat = {num(GLYPH_RING)}", "the outline"),
        (f"dotRadius: CGFloat = {num(GLYPH_DOT)}", "connected's dot"),
        (f"CGSize(width: {num(GLYPH_PICTURE[0])}, height: {num(GLYPH_PICTURE[1])})", "streaming's picture"),
        (f"pictureCorner: CGFloat = {num(GLYPH_PICTURE[2])}", "its corner"),
        (f"badgeRadius: CGFloat = {num(GLYPH_BADGE[2])}", "the badge"),
        (f"badgeGap: CGFloat = {num(GLYPH_BADGE_GAP)}", "its gap"),
    ]
    missing = [why for text, why in wanted if text not in source]
    if missing:
        problems.append("StatusGlyph.swift no longer says " + ", ".join(missing))
        print("StatusGlyph.swift no longer says " + ", ".join(missing))


def icon_json():
    def srgb(hex_colour):
        r, g_, b = (int(hex_colour[i:i + 2], 16) / 255 for i in (1, 3, 5))
        return f'"srgb:{r:.5f},{g_:.5f},{b:.5f},1.00000"'
    return ("{\n"
            '  "fill" : {\n'
            '    "linear-gradient" : [\n'
            f"      {srgb(CORAL_TOP)},\n"
            f"      {srgb(CORAL_BOTTOM)}\n"
            "    ],\n"
            '    "orientation" : {\n'
            '      "start" : { "x" : 0.5, "y" : 0 },\n'
            '      "stop" : { "x" : 0.5, "y" : 1 }\n'
            "    }\n"
            "  },\n"
            '  "groups" : [\n'
            '    { "layers" : [ { "image-name" : "back.svg", "name" : "back window" } ] },\n'
            '    { "layers" : [ { "image-name" : "pointer.svg", "name" : "pointer" },\n'
            '                   { "image-name" : "front.svg", "name" : "front window" } ] }\n'
            "  ],\n"
            '  "supported-platforms" : { "squares" : [ "macOS" ] }\n'
            "}\n")


def write_android_drawables():
    res = "AndroidClient/app/src/main/res"
    write(f"{res}/drawable/ic_launcher_background.xml",
          '<?xml version="1.0" encoding="utf-8"?>\n'
          "<!-- design/icons/android/android_icon_background.svg: the adaptive icon's background, the\n"
          f"     coral gradient of the app icon ({CORAL_TOP} down to {CORAL_BOTTOM}), on the 108 dp grid.\n"
          "     Written by Scripts/make-icon-art.py. -->\n"
          '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
          '    xmlns:aapt="http://schemas.android.com/aapt"\n'
          '    android:width="108dp"\n'
          '    android:height="108dp"\n'
          '    android:viewportWidth="108"\n'
          '    android:viewportHeight="108">\n'
          '    <path android:pathData="M0,0h108v108h-108z">\n'
          '        <aapt:attr name="android:fillColor">\n'
          "            <gradient\n"
          '                android:type="linear"\n'
          '                android:startX="0"\n'
          '                android:startY="0"\n'
          '                android:endX="0"\n'
          '                android:endY="108"\n'
          f'                android:startColor="#FF{CORAL_TOP[1:]}"\n'
          f'                android:endColor="#FF{CORAL_BOTTOM[1:]}" />\n'
          "        </aapt:attr>\n"
          "    </path>\n"
          "</vector>\n")

    pointer = stroked_pointer_outline(AND_POINTER, AND_POINTER_STROKE)
    write(f"{res}/drawable/ic_launcher_foreground.xml", vector_drawable(
        "<!-- design/icons/android/android_icon_foreground.svg: a window behind, the window you are\n"
        "     viewing in front of it, and that Mac's pointer in it. Every corner is inside the 66 dp\n"
        "     safe circle of the 108 dp grid. Written by Scripts/make-icon-art.py. -->",
        [vd_path(rrect_path(*AND_BACK), "#FFFFFFFF", BACK_OPACITY, note="The window behind."),
         vd_path(rrect_path(*AND_FRONT), "#FFFFFFFF", note="The window in front."),
         vd_path(pointer, f"#FF{CORAL_BOTTOM[1:]}", note="The pointer, its corners already rounded.")]))

    write(f"{res}/drawable/ic_launcher_monochrome.xml", vector_drawable(
        "<!-- design/icons/android/android_icon_monochrome.svg: one colour, which the system tints.\n"
        "     The window behind at 45 %, the pointer cut out of the one in front (even-odd), so all\n"
        "     three parts read. Written by Scripts/make-icon-art.py. -->",
        [vd_path(rrect_path(*AND_BACK), "#FF000000", 0.45),
         vd_path(rrect_path(*AND_FRONT) + " " + pointer, "#FF000000", fill_type="evenOdd")]))

    s = 24 / GLYPH[0]
    def scale_path(path_data, factor):
        # Every number in these paths is a length or a coordinate, so one factor scales them all.
        import re
        return re.sub(r"-?\d+(?:\.\d+)?", lambda m: num(float(m.group()) * factor), path_data)
    write(f"{res}/drawable/ic_stat_vyu.xml", vector_drawable(
        "<!-- design/icons/android/android_notification.svg: the status bar's icon, white on nothing:\n"
        "     the menu bar mark. Unused until the app posts its \"connected to ‹Mac›\" notification.\n"
        "     Written by Scripts/make-icon-art.py. -->",
        [vd_path(scale_path(ring_path(*GLYPH_BACK, GLYPH_RING), s), "#FFFFFFFF", fill_type="evenOdd"),
         vd_path(scale_path(rrect_path(*GLYPH_FRONT), s), "#FFFFFFFF")], grid=24))


if __name__ == "__main__":
    sys.exit(main())
