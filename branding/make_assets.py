"""
Renders Aside's Play Store assets from the same geometry as the adaptive icon
(app/src/main/res/drawable/ic_launcher_*.xml). Units are the 108x108 adaptive-icon grid.

    python3 branding/make_assets.py

Outputs (in branding/):
  play-icon-512.png        Google Play hi-res icon (512x512, full-bleed; Play applies the mask)
  feature-graphic.png      Google Play feature graphic (1024x500)
  icon-preview.png         how the icon looks with circle / squircle masks, for review

Fonts: the wordmark uses Pillow's bundled Aileron (SIL Open Font License).
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).parent
SS = 4  # supersampling for smooth edges

BG_TOP = (36, 29, 21)      # #241D15 warm charcoal
BG_BOTTOM = (13, 11, 9)    # #0D0B09
INK = (255, 244, 230)      # #FFF4E6 warm white
AMBER = (255, 194, 122)    # #FFC27A Aside accent
DIM = (255, 244, 230, 150)

# --- Mark geometry (108 grid), mirrored exactly in ic_launcher_foreground.xml ---
RING_C = (47.0, 59.0)
RING_OUTER = 17.0
RING_INNER = 10.0
STEM = (57.0, 42.0, 64.0, 76.0)    # x0, y0, x1, y1, fully rounded ends
SPARK_C = (71.0, 36.0)
SPARK_R = 8.5
SPARK_WAIST = 1.3                  # control-point offset: smaller = thinner points


def gradient(w, h, top, bottom):
    img = Image.new("RGB", (w, h), top)
    px = img.load()
    for y in range(h):
        t = y / max(1, h - 1)
        c = tuple(round(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        for x in range(w):
            px[x, y] = c
    return img


def quad(p0, p1, p2, n=24):
    return [
        ((1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t * t * p2[0],
         (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t * t * p2[1])
        for t in (i / n for i in range(n + 1))
    ]


def sparkle_points(cx, cy, r, w):
    top, right, bottom, left = (cx, cy - r), (cx + r, cy), (cx, cy + r), (cx - r, cy)
    pts = []
    pts += quad(top, (cx + w, cy - w), right)
    pts += quad(right, (cx + w, cy + w), bottom)
    pts += quad(bottom, (cx - w, cy + w), left)
    pts += quad(left, (cx - w, cy - w), top)
    return pts


def render_mark_layer(size_px, scale, ox, oy, ink=INK, amber=AMBER):
    """RGBA layer with the mark, inner ring hole properly cut (stem stays solid)."""
    layer = Image.new("RGBA", (size_px[0], size_px[1]), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    cx, cy = RING_C

    def P(x, y):
        return (ox + x * scale, oy + y * scale)

    # 1) ring as outer disc minus inner disc
    ring = Image.new("L", layer.size, 0)
    rd = ImageDraw.Draw(ring)
    rd.ellipse([*P(cx - RING_OUTER, cy - RING_OUTER), *P(cx + RING_OUTER, cy + RING_OUTER)], fill=255)
    rd.ellipse([*P(cx - RING_INNER, cy - RING_INNER), *P(cx + RING_INNER, cy + RING_INNER)], fill=0)
    # 2) stem
    rd.rounded_rectangle([*P(STEM[0], STEM[1]), *P(STEM[2], STEM[3])],
                         radius=(STEM[2] - STEM[0]) / 2 * scale, fill=255)
    layer.paste(Image.new("RGBA", layer.size, ink + (255,)), (0, 0), ring)
    # 3) sparkle
    d.polygon([P(x, y) for x, y in sparkle_points(*SPARK_C, SPARK_R, SPARK_WAIST)], fill=amber + (255,))
    return layer


def play_icon():
    size = 512 * SS
    # The visible part of an adaptive icon is the central 72x72 of the 108 grid.
    scale = size / 72
    off = -18 * scale
    img = gradient(size, size, BG_TOP, BG_BOTTOM).convert("RGBA")
    img.alpha_composite(render_mark_layer((size, size), scale, off, off))
    img = img.resize((512, 512), Image.LANCZOS).convert("RGB")
    img.save(OUT / "play-icon-512.png", optimize=True)
    return img


def feature_graphic():
    w, h = 1024 * SS, 500 * SS
    img = gradient(w, h, BG_TOP, BG_BOTTOM).convert("RGBA")
    # Mark on the left. Grid y 27.5..76 (sparkle top to stem bottom) centred vertically.
    scale = 4.3 * SS
    ox = 70 * SS - 30 * scale
    oy = h / 2 - 51.75 * scale
    img.alpha_composite(render_mark_layer((w, h), scale, ox, oy))

    # Text on its own layer so translucent colours blend instead of overwriting pixels.
    text = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(text)
    tx = 360 * SS
    max_w = w - tx - 56 * SS

    def fit(s, size):
        while size > 10:
            f = ImageFont.load_default(size=size * SS)
            if d.textlength(s, font=f) <= max_w:
                return f
            size -= 1
        return ImageFont.load_default(size=10 * SS)

    lines = [
        ("Aside", 128, INK + (255,), 128 * SS),
        ("Ask AI. Or set it aside.", 40, AMBER + (255,), 280 * SS),
        ("A calm, minimal launcher with instant notes.", 28, DIM, 338 * SS),
    ]
    for s_, size, color, y in lines:
        d.text((tx, y), s_, font=fit(s_, size), fill=color)
    img.alpha_composite(text)
    img = img.resize((1024, 500), Image.LANCZOS).convert("RGB")
    img.save(OUT / "feature-graphic.png", optimize=True)


def preview(icon):
    """Show the 512 icon under common launcher masks + a small size check."""
    tile = 220
    canvas = Image.new("RGB", (tile * 4 + 50, tile + 40), (245, 243, 240))
    masks = []
    for kind in ("circle", "squircle", "rounded"):
        m = Image.new("L", (tile * SS, tile * SS), 0)
        md = ImageDraw.Draw(m)
        if kind == "circle":
            md.ellipse([0, 0, tile * SS - 1, tile * SS - 1], fill=255)
        elif kind == "squircle":
            md.rounded_rectangle([0, 0, tile * SS - 1, tile * SS - 1], radius=tile * SS * 0.42, fill=255)
        else:
            md.rounded_rectangle([0, 0, tile * SS - 1, tile * SS - 1], radius=tile * SS * 0.18, fill=255)
        masks.append(m.resize((tile, tile), Image.LANCZOS))
    scaled = icon.resize((tile, tile), Image.LANCZOS)
    for i, m in enumerate(masks):
        canvas.paste(scaled, (20 + i * (tile + 10), 20), m)
    # tiny sizes (48px and 24px) to check legibility
    small = icon.resize((48, 48), Image.LANCZOS)
    tiny = icon.resize((24, 24), Image.LANCZOS)
    m48 = masks[0].resize((48, 48), Image.LANCZOS)
    m24 = masks[0].resize((24, 24), Image.LANCZOS)
    x = 20 + 3 * (tile + 10) + 20
    canvas.paste(small, (x, 60), m48)
    canvas.paste(tiny, (x + 70, 72), m24)
    canvas.save(OUT / "icon-preview.png")


if __name__ == "__main__":
    icon = play_icon()
    feature_graphic()
    preview(icon)
    print("wrote", *(p.name for p in sorted(OUT.glob("*.png"))))
