#!/usr/bin/env python3
"""Generate the Armacy single-letter pixel-art icon ('A') and Omarchy TUI wallpaper."""
from pathlib import Path
from PIL import Image, ImageDraw

MAIN_RES = Path(__file__).resolve().parent.parent / "core" / "main" / "src" / "main" / "res"
SHARED_RES = Path(__file__).resolve().parent.parent / "core" / "resources" / "src" / "main" / "res"

BG_TOP = (10, 13, 20)      # #0A0D14
BG_BOT = (20, 26, 40)      # #141A28
CYAN = (125, 207, 255)     # #7DCFFF highlight
BLUE = (122, 162, 247)     # #7AA2F7 primary
MAUVE = (187, 154, 247)    # #BB9AF7 crossbar / accent
SHADOW = (48, 66, 112)     # #304270 pixel drop-shadow

# 16x16 pure pixel-art letter 'A'
# '.' = empty, 'C' = cyan, 'B' = blue, 'M' = mauve, 'S' = shadow
GRID_A = [
    "................",
    "......CCCC......",
    ".....CCCCCC.....",
    "....CCCSSCCC....",
    "...CCC....CCC...",
    "...BBB....BBB...",
    "..BBBB....BBBB..",
    "..BBBB....BBBB..",
    "..MMMMMMMMMMMM..",
    "..MMMMMMMMMMMM..",
    "..BBBB....BBBB..",
    "..BBBB....BBBB..",
    "..BBBB....BBBB..",
    "..BBBBS..BBBBS..",
    "................",
    "................",
]
N = 16

COLOR_MAP = {
    "C": CYAN,
    "B": BLUE,
    "M": MAUVE,
    "S": SHADOW,
}

SIZES = {
    "mdpi": (108, 48, 108),
    "hdpi": (162, 72, 162),
    "xhdpi": (216, 96, 216),
    "xxhdpi": (324, 144, 324),
    "xxxhdpi": (432, 192, 432),
}


def pixel_letter_a(mono: bool = False) -> Image.Image:
    img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    px = img.load()
    for y, row in enumerate(GRID_A):
        for x, ch in enumerate(row):
            if ch in COLOR_MAP:
                if mono:
                    if ch != "S":
                        px[x, y] = (255, 255, 255, 255)
                else:
                    r, g, b = COLOR_MAP[ch]
                    px[x, y] = (r, g, b, 255)
    return img


def make_bg(size: int) -> Image.Image:
    base = Image.new("RGB", (size, size))
    d = ImageDraw.Draw(base)
    for y in range(size):
        t = y / max(size - 1, 1)
        d.line(
            [(0, y), (size, y)],
            fill=tuple(round(BG_TOP[i] + (BG_BOT[i] - BG_TOP[i]) * t) for i in range(3)),
        )
    return base


def fit_cell(canvas: int, fill: float = 0.65) -> int:
    return max(int(canvas * fill // N), 2)


for density, (fg_sz, leg_sz, mono_sz) in SIZES.items():
    d = MAIN_RES / f"mipmap-{density}"
    d.mkdir(parents=True, exist_ok=True)

    make_bg(fg_sz).save(d / "ic_launcher_background.png")

    art = pixel_letter_a(False)
    cell = fit_cell(fg_sz, 0.58)
    scaled = art.resize((N * cell, N * cell), Image.NEAREST)
    fg = Image.new("RGBA", (fg_sz, fg_sz), (0, 0, 0, 0))
    off = (fg_sz - scaled.width) // 2
    fg.paste(scaled, (off, off), scaled)
    fg.save(d / "ic_launcher_foreground.png")

    mono_art = pixel_letter_a(True)
    mcell = fit_cell(mono_sz, 0.52)
    mscaled = mono_art.resize((N * mcell, N * mcell), Image.NEAREST)
    mono = Image.new("RGBA", (mono_sz, mono_sz), (0, 0, 0, 0))
    moff = (mono_sz - mscaled.width) // 2
    mono.paste(mscaled, (moff, moff), mscaled)
    mono.save(d / "ic_launcher_monochrome.png")

    leg = make_bg(leg_sz).convert("RGBA")
    lcell = fit_cell(leg_sz, 0.72)
    lscaled = art.resize((N * lcell, N * lcell), Image.NEAREST)
    loff = (leg_sz - lscaled.width) // 2
    leg.paste(lscaled, (loff, loff), lscaled)

    mask = Image.new("L", (leg_sz, leg_sz), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, leg_sz - 1, leg_sz - 1], radius=leg_sz // 5, fill=255)
    out = Image.new("RGBA", (leg_sz, leg_sz), (0, 0, 0, 0))
    out.paste(leg, (0, 0), mask)
    out.save(d / "ic_launcher.png")

    rmask = Image.new("L", (leg_sz, leg_sz), 0)
    ImageDraw.Draw(rmask).ellipse([0, 0, leg_sz - 1, leg_sz - 1], fill=255)
    rout = Image.new("RGBA", (leg_sz, leg_sz), (0, 0, 0, 0))
    rout.paste(leg, (0, 0), rmask)
    rout.save(d / "ic_launcher_round.png")

# ── Generate Omarchy dark pixel-grid wallpaper (drawable-nodpi/armacy_wallpaper.png) ──
wp_dir = SHARED_RES / "drawable-nodpi"
wp_dir.mkdir(parents=True, exist_ok=True)
W, H = 720, 1280
wp = Image.new("RGB", (W, H), (10, 13, 20))
wd = ImageDraw.Draw(wp)

# Vertical deep gradient
for y in range(H):
    t = y / (H - 1)
    r = round(10 + 10 * t)
    g = round(13 + 13 * t)
    b = round(20 + 18 * t)
    wd.line([(0, y), (W, y)], fill=(r, g, b))

# Subtle pixel dot-matrix grid
for y in range(16, H, 32):
    for x in range(16, W, 32):
        wd.rectangle([x, y, x + 1, y + 1], fill=(32, 40, 62))

# Subtle pixel-art watermark 'A' centered
wm_art = pixel_letter_a(False)
wm_cell = 18
wm_scaled = wm_art.resize((N * wm_cell, N * wm_cell), Image.NEAREST)
wm_layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
wm_layer.paste(wm_scaled, ((W - wm_scaled.width) // 2, (H - wm_scaled.height) // 2), wm_scaled)
# Fade watermark to very subtle 10% opacity so TUI text remains crisp
r, g, b, a = wm_layer.split()
a = a.point(lambda v: int(v * 0.10))
wm_layer = Image.merge("RGBA", (r, g, b, a))

wp_rgba = Image.alpha_composite(wp.convert("RGBA"), wm_layer).convert("RGB")
wp_rgba.save(wp_dir / "armacy_wallpaper.png", optimize=True)

print("done")
