#!/usr/bin/env python3
"""
Generates the Put Together logo everywhere it's used, from one definition.

The logo: a mint puzzle piece with a tab out on every side, locked into its
four neighbours, which fade away and are cut off by the icon's edge (the
diagonal neighbours fade further).

Writes (paths relative to the repo root):
  app/src/main/res/drawable/ic_launcher_background.xml   adaptive icon background
  app/src/main/res/drawable/ic_launcher_foreground.xml   adaptive icon pieces
  app/src/main/res/drawable/ic_launcher_monochrome.xml   themed icon (Android 13+)
  app/src/main/res/drawable/logo.xml                     in-app logo (rounded tile)
  app/src/main/res/mipmap-*/ic_launcher(.png|_round.png) icons for Android 7.0-7.1
  docs/logo.svg, docs/logo.png                           README / sharing
  web/src/wasmJsMain/resources/favicon.svg, favicon.ico  the website's tab icon
  web/src/wasmJsMain/resources/apple-touch-icon.png      the website's home-screen icon
  ui/src/commonMain/kotlin/.../ui/brand/AppLogo.kt       in-app logo in the shared screens
                                                         (Android and the browser)

Run from anywhere: python3 tools/logo/make_logo.py   (needs Pillow and numpy)
"""
import os

import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
RES = os.path.join(ROOT, "app", "src", "main", "res")
WEB = os.path.join(ROOT, "web", "src", "wasmJsMain", "resources")
SHARED_UI = os.path.join(ROOT, "ui", "src", "commonMain", "kotlin", "com", "example", "puttogether", "ui")

# ── Design ───────────────────────────────────────────────────────────────
VIEW = 108.0             # adaptive icon canvas, dp
VISIBLE = (18.0, 90.0)   # what launchers show after masking (72 dp)
CELL = 28.0              # piece size
ORIGIN = 40.0            # the centre piece spans [40, 68] on both axes

MINT = "#A8DCCB"         # AppConfig.Palette.Accent
BG_INNER = "#232A34"     # radial background, centre
BG_OUTER = "#10141A"     # ...and edges (close to the app's backdrop)
GAP = "#151A21"          # thin line around the centre piece

ALPHA_SIDE = 0.30        # neighbours sharing an edge with the centre
ALPHA_CORNER = 0.11      # diagonal neighbours: fainter still

# Knob profile along an edge: u runs 0..1 along it, v is the bump height in
# edge lengths. Symmetric in u, so either traversal direction works.
KNOB = [
    ("L", [(0.38, 0.0)]),
    ("C", [(0.41, 0.0), (0.45, 0.03), (0.42, 0.08)]),
    ("C", [(0.32, 0.15), (0.35, 0.32), (0.50, 0.32)]),
    ("C", [(0.65, 0.32), (0.68, 0.15), (0.58, 0.08)]),
    ("C", [(0.55, 0.03), (0.59, 0.0), (0.62, 0.0)]),
    ("L", [(1.0, 0.0)]),
]


def x_of(i):
    return ORIGIN + CELL * i


def h_dir(row, col):
    """Bump of the horizontal edge on top of cell (row, col): +1 down, -1 up, 0 straight."""
    if (row, col) == (0, 0):
        return -1        # centre's top: out
    if (row, col) == (1, 0):
        return +1        # centre's bottom: out
    if row in (-1, 2):
        return 0         # outer edges are off-screen: keep them straight
    return +1 if (row + col) % 2 else -1


def v_dir(row, col):
    """Bump of the vertical edge left of cell (row, col): +1 right, -1 left, 0 straight."""
    if (row, col) == (0, 0):
        return -1
    if (row, col) == (0, 1):
        return +1
    if col in (-1, 2):
        return 0
    return +1 if (row + col) % 2 == 0 else -1


def edge(a, b, bump):
    """Path commands from a to b, with the knob pushed along `bump` (a unit vector times ±1)."""
    if bump == (0, 0):
        return [("L", [b])]
    ax, ay = a
    bx, by = b
    length = abs(bx - ax) + abs(by - ay)
    out = []
    for cmd, pts in KNOB:
        out.append((cmd, [(ax + u * (bx - ax) + v * length * bump[0],
                           ay + u * (by - ay) + v * length * bump[1]) for u, v in pts]))
    return out


def piece(row, col):
    """Closed outline of cell (row, col), clockwise from its top-left corner."""
    x0, x1 = x_of(col), x_of(col + 1)
    y0, y1 = x_of(row), x_of(row + 1)
    cmds = [("M", [(x0, y0)])]
    cmds += edge((x0, y0), (x1, y0), (0, h_dir(row, col)))
    cmds += edge((x1, y0), (x1, y1), (v_dir(row, col + 1), 0))
    cmds += edge((x1, y1), (x0, y1), (0, h_dir(row + 1, col)))
    cmds += edge((x0, y1), (x0, y0), (v_dir(row, col), 0))
    cmds.append(("Z", []))
    return cmds


NEIGHBOURS = [(r, c) for r in (-1, 0, 1) for c in (-1, 0, 1) if (r, c) != (0, 0)]


def alpha_of(r, c):
    return ALPHA_SIDE if r == 0 or c == 0 else ALPHA_CORNER


# ── Vector output ────────────────────────────────────────────────────────
def path_data(cmds, dx=0.0, dy=0.0):
    parts = []
    for cmd, pts in cmds:
        coords = " ".join(f"{x + dx:.2f},{y + dy:.2f}" for x, y in pts)
        parts.append(f"{cmd}{coords}" if pts else cmd)
    return " ".join(parts)


def vd_pieces(dx=0.0, dy=0.0, color=MINT, side=ALPHA_SIDE, corner=ALPHA_CORNER, gap=True):
    out = []
    for r, c in NEIGHBOURS:
        a = side if r == 0 or c == 0 else corner
        out.append(f'    <path android:fillColor="{color}" android:fillAlpha="{a}" '
                   f'android:pathData="{path_data(piece(r, c), dx, dy)}" />')
    centre = path_data(piece(0, 0), dx, dy)
    stroke = f' android:strokeColor="{GAP}" android:strokeWidth="1.4" android:strokeLineJoin="round"' if gap else ""
    out.append(f'    <path android:fillColor="{color}"{stroke} android:pathData="{centre}" />')
    return "\n".join(out)


def vector(body, size_dp, viewport, extra_ns=""):
    return (f'<?xml version="1.0" encoding="utf-8"?>\n'
            f'<!-- Generated by tools/logo/make_logo.py. Edit the script, not this file. -->\n'
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"{extra_ns}\n'
            f'    android:width="{size_dp}dp" android:height="{size_dp}dp"\n'
            f'    android:viewportWidth="{viewport}" android:viewportHeight="{viewport}">\n'
            f'{body}\n</vector>\n')


AAPT = '\n    xmlns:aapt="http://schemas.android.com/aapt"'


def gradient_rect(x, y, w, h, cx, cy, radius, clip=None):
    shape = clip or f"M{x},{y} h{w} v{h} h{-w} Z"
    return (f'    <path android:pathData="{shape}">\n'
            f'        <aapt:attr name="android:fillColor">\n'
            f'            <gradient android:type="radial" android:centerX="{cx}" android:centerY="{cy}"\n'
            f'                android:gradientRadius="{radius}"\n'
            f'                android:startColor="{BG_INNER}" android:endColor="{BG_OUTER}" />\n'
            f'        </aapt:attr>\n'
            f'    </path>')


def rounded_rect(x, y, w, h, r):
    return (f"M{x + r},{y} H{x + w - r} A{r},{r} 0 0 1 {x + w},{y + r} V{y + h - r} "
            f"A{r},{r} 0 0 1 {x + w - r},{y + h} H{x + r} A{r},{r} 0 0 1 {x},{y + h - r} "
            f"V{y + r} A{r},{r} 0 0 1 {x + r},{y} Z")


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        f.write(text)


def write_vectors():
    draw = os.path.join(RES, "drawable")
    write(os.path.join(draw, "ic_launcher_background.xml"),
          vector(gradient_rect(0, 0, VIEW, VIEW, 54, 54, 60), 108, VIEW, AAPT))
    write(os.path.join(draw, "ic_launcher_foreground.xml"), vector(vd_pieces(), 108, VIEW))
    # Themed icons use only alpha: faded neighbours stay faded, no gap needed.
    write(os.path.join(draw, "ic_launcher_monochrome.xml"),
          vector(vd_pieces(color="#FF000000", side=0.45, corner=0.2, gap=False), 108, VIEW))
    # In-app logo: the visible 72 dp of the icon as a rounded tile.
    lo, hi = VISIBLE
    size = hi - lo
    tile = rounded_rect(0, 0, size, size, 18)
    body = (f'    <clip-path android:pathData="{tile}" />\n'
            + gradient_rect(0, 0, size, size, size / 2, size / 2, size * 0.6, clip=tile) + "\n"
            + vd_pieces(dx=-lo, dy=-lo))
    write(os.path.join(draw, "logo.xml"), vector(body, 48, size, AAPT))


def write_svg():
    lo, hi = VISIBLE
    size = hi - lo
    tile = rounded_rect(0, 0, size, size, 18)
    paths = []
    for r, c in NEIGHBOURS:
        paths.append(f'  <path fill="{MINT}" fill-opacity="{alpha_of(r, c)}" d="{path_data(piece(r, c), -lo, -lo)}"/>')
    paths.append(f'  <path fill="{MINT}" stroke="{GAP}" stroke-width="1.4" stroke-linejoin="round" '
                 f'd="{path_data(piece(0, 0), -lo, -lo)}"/>')
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {size} {size}" width="512" height="512">\n'
           f'  <defs>\n'
           f'    <radialGradient id="bg" cx="50%" cy="50%" r="60%">\n'
           f'      <stop offset="0" stop-color="{BG_INNER}"/><stop offset="1" stop-color="{BG_OUTER}"/>\n'
           f'    </radialGradient>\n'
           f'    <clipPath id="tile"><path d="{tile}"/></clipPath>\n'
           f'  </defs>\n'
           f'  <g clip-path="url(#tile)">\n'
           f'  <rect width="{size}" height="{size}" fill="url(#bg)"/>\n'
           + "\n".join(paths) + "\n  </g>\n</svg>\n")
    write(os.path.join(ROOT, "docs", "logo.svg"), svg)
    write(os.path.join(WEB, "favicon.svg"), svg)


COMPOSE_TEMPLATE = """// Generated by tools/logo/make_logo.py. Edit the script, not this file.
package com.example.puttogether.ui.brand

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The Put Together logo: a mint piece locked into fading neighbours, on a rounded tile. */
val AppLogo: ImageVector by lazy {
    ImageVector.Builder("AppLogo", 48.dp, 48.dp, @SIZE@f, @SIZE@f)
        .addGroup(clipPathData = addPathNodes(TILE))
        .apply {
            piece(
                Brush.radialGradient(listOf(@BG_INNER@, @BG_OUTER@), center = Offset(@HALF@f, @HALF@f), radius = @RADIUS@f),
                TILE,
            )
@PIECES@
        }
        .clearGroup()
        .build()
}

private const val TILE = "@TILE@"

private fun ImageVector.Builder.piece(
    fill: Brush,
    pathData: String,
    fillAlpha: Float = 1f,
    stroke: Brush? = null,
) = addPath(
    pathData = addPathNodes(pathData),
    fill = fill,
    fillAlpha = fillAlpha,
    stroke = stroke,
    strokeLineWidth = if (stroke != null) 1.4f else 0f,
    strokeLineJoin = StrokeJoin.Round,
)
"""


def write_compose():
    """The in-app logo as a Compose ImageVector: the same tile as logo.xml."""
    lo, hi = VISIBLE
    size = hi - lo

    def color(hex_code):
        return f"Color(0xFF{hex_code.lstrip('#').upper()})"

    pieces = []
    for r, c in NEIGHBOURS:
        pieces.append(f'            piece(SolidColor({color(MINT)}), "{path_data(piece(r, c), -lo, -lo)}", '
                      f'fillAlpha = {alpha_of(r, c)}f)')
    pieces.append(f'            piece(SolidColor({color(MINT)}), "{path_data(piece(0, 0), -lo, -lo)}", '
                  f'stroke = SolidColor({color(GAP)}))')
    text = (COMPOSE_TEMPLATE
            .replace("@SIZE@", f"{size}")
            .replace("@HALF@", f"{size / 2}")
            .replace("@RADIUS@", f"{size * 0.6:.1f}")
            .replace("@BG_INNER@", color(BG_INNER))
            .replace("@BG_OUTER@", color(BG_OUTER))
            .replace("@TILE@", rounded_rect(0, 0, size, size, 18))
            .replace("@PIECES@", "\n".join(pieces)))
    write(os.path.join(SHARED_UI, "brand", "AppLogo.kt"), text)


# ── Raster output (legacy launcher icons, README PNG) ───────────────────
def flatten(cmds, scale, dx, dy, steps=24):
    pts = []
    cur = None
    for cmd, args in cmds:
        if cmd == "M":
            cur = args[0]
            pts.append(cur)
        elif cmd == "L":
            cur = args[0]
            pts.append(cur)
        elif cmd == "C":
            p0, (p1, p2, p3) = cur, args
            for k in range(1, steps + 1):
                t = k / steps
                u = 1 - t
                pts.append((u ** 3 * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t ** 3 * p3[0],
                            u ** 3 * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t ** 3 * p3[1]))
            cur = p3
    return [((x + dx) * scale, (y + dy) * scale) for x, y in pts]


def hex_rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def render(px, shape="square"):
    """The visible 72 dp of the icon at px × px, masked to a rounded square or a circle
    ("full": unmasked, for iOS, which rounds the corners itself)."""
    ss = 4
    n = px * ss
    lo, hi = VISIBLE
    scale = n / (hi - lo)
    # Radial background.
    yy, xx = np.mgrid[0:n, 0:n]
    d = np.sqrt((xx - n / 2) ** 2 + (yy - n / 2) ** 2) / (n * 0.6)
    d = np.clip(d, 0, 1)[..., None]
    inner = np.array(hex_rgb(BG_INNER), float)
    outer = np.array(hex_rgb(BG_OUTER), float)
    rgb = (inner * (1 - d) + outer * d).astype(np.uint8)
    img = Image.fromarray(np.dstack([rgb, np.full((n, n, 1), 255, np.uint8)]))
    mint = hex_rgb(MINT)
    for r, c in NEIGHBOURS:
        layer = Image.new("RGBA", (n, n), (0, 0, 0, 0))
        ImageDraw.Draw(layer).polygon(flatten(piece(r, c), scale, -lo, -lo), fill=mint + (int(255 * alpha_of(r, c)),))
        img = Image.alpha_composite(img, layer)
    centre = flatten(piece(0, 0), scale, -lo, -lo)
    dr = ImageDraw.Draw(img)
    dr.polygon(centre, fill=mint + (255,))
    dr.line(centre + [centre[0]], fill=hex_rgb(GAP) + (255,), width=max(1, round(1.4 * scale)), joint="curve")
    # Mask.
    mask = Image.new("L", (n, n), 0)
    md = ImageDraw.Draw(mask)
    if shape == "full":
        md.rectangle([0, 0, n - 1, n - 1], fill=255)
    elif shape == "circle":
        md.ellipse([0, 0, n - 1, n - 1], fill=255)
    else:
        md.rounded_rectangle([0, 0, n - 1, n - 1], radius=n * 0.22, fill=255)
    img.putalpha(Image.composite(img.getchannel("A"), Image.new("L", (n, n), 0), mask))
    return img.resize((px, px), Image.LANCZOS)


def write_rasters():
    sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for density, px in sizes.items():
        folder = os.path.join(RES, f"mipmap-{density}")
        os.makedirs(folder, exist_ok=True)
        for name in ("ic_launcher.webp", "ic_launcher_round.webp"):
            old = os.path.join(folder, name)
            if os.path.exists(old):
                os.remove(old)   # the template's icons; the PNGs below replace them
        render(px, "square").save(os.path.join(folder, "ic_launcher.png"), optimize=True)
        render(px, "circle").save(os.path.join(folder, "ic_launcher_round.png"), optimize=True)
    os.makedirs(os.path.join(ROOT, "docs"), exist_ok=True)
    render(512, "square").save(os.path.join(ROOT, "docs", "logo.png"), optimize=True)
    # The website: favicon.svg (from write_svg) for current browsers, favicon.ico for the
    # rest, and the icon iOS and Android use when the site is added to the home screen.
    render(48, "square").save(os.path.join(WEB, "favicon.ico"), sizes=[(16, 16), (32, 32), (48, 48)])
    render(180, "full").save(os.path.join(WEB, "apple-touch-icon.png"), optimize=True)


if __name__ == "__main__":
    write_vectors()
    write_svg()
    write_compose()
    write_rasters()
    print("Logo written.")
