#!/usr/bin/env python3
"""Draw the 640x480 boot-splash background (Golden Gate sunset) used by both
the BIOS syslinux menu and the UEFI GRUB theme. Pure Pillow, no external art."""
from PIL import Image, ImageDraw, ImageFilter
import math, os, sys

W, H = 640, 480
out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "splash.png")

def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))

# Sky: indigo -> violet -> rose -> amber -> peach at the horizon
stops = [
    (0.00, (24, 26, 74)),
    (0.22, (58, 44, 112)),
    (0.42, (128, 62, 128)),
    (0.58, (224, 104, 110)),
    (0.70, (255, 158, 92)),
    (0.78, (255, 214, 150)),
]
HORIZON = 318
img = Image.new("RGB", (W, H))
px = img.load()
for y in range(H):
    if y <= HORIZON:
        t = y / HORIZON
        for i in range(len(stops) - 1):
            a, b = stops[i], stops[i + 1]
            if a[0] <= t <= b[0]:
                c = lerp(a[1], b[1], (t - a[0]) / (b[0] - a[0]))
                break
        else:
            c = stops[-1][1]
    else:
        t = (y - HORIZON) / (H - HORIZON)
        c = lerp((236, 138, 120), (40, 28, 88), t ** 0.7)
    for x in range(W):
        # subtle horizontal warm band near the sun
        px[x, y] = c

d = ImageDraw.Draw(img, "RGBA")

# Sun glow + disc
sun_x, sun_y, sun_r = 392, 264, 40
for r in range(150, 40, -6):
    a = int(38 * (1 - (r - 40) / 110))
    d.ellipse([sun_x - r, sun_y - r, sun_x + r, sun_y + r], fill=(255, 226, 170, max(0, a)))
d.ellipse([sun_x - sun_r, sun_y - sun_r, sun_x + sun_r, sun_y + sun_r], fill=(255, 240, 200, 235))

# Bay hills (left and right) on the horizon
d.polygon([(0, HORIZON), (0, 286), (70, 268), (150, 290), (230, 302), (300, 312), (300, HORIZON)],
          fill=(66, 42, 96, 235))
d.polygon([(640, HORIZON), (640, 282), (560, 274), (480, 296), (400, 308), (340, HORIZON)],
          fill=(58, 36, 88, 235))

# Water overlay below horizon (translucent so sky color shows through)
d.rectangle([0, HORIZON, W, H], fill=(44, 30, 92, 70))
# Sun reflection shimmer on the water
for i, y in enumerate(range(HORIZON + 6, H, 9)):
    wdt = 26 + i * 5
    off = int(10 * math.sin(i * 1.7))
    d.rounded_rectangle([sun_x - wdt // 2 + off, y, sun_x + wdt // 2 + off, y + 3],
                        radius=2, fill=(255, 206, 150, max(20, 150 - i * 7)))

# Bridge silhouette: deck, towers, cables, suspenders
ink = (30, 18, 56, 255)
deck_y = 306
lw = 5
d.rectangle([0, deck_y, W, deck_y + 5], fill=ink)
d.rectangle([0, deck_y - 10, W, deck_y - 8], fill=(30, 18, 56, 150))
tower_top = 150
for tx in (170, 470):
    d.rectangle([tx - 4, tower_top, tx + 4, HORIZON + 4], fill=ink)
    d.rectangle([tx - 9, tower_top - 4, tx + 9, tower_top + 4], fill=ink)
    d.rectangle([tx - 9, 232, tx + 9, 238], fill=ink)
# main cables: left cable from tower tops dipping to deck
def cable(x0, y0, x1, y1, sag, steps=60):
    pts = []
    for i in range(steps + 1):
        t = i / steps
        x = x0 + (x1 - x0) * t
        y = y0 + (y1 - y0) * t + sag * 4 * t * (1 - t)
        pts.append((x, y))
    return pts
left = cable(170, tower_top, -30, deck_y, 96)
mid = cable(170, tower_top, 470, tower_top, 92)
right = cable(470, tower_top, 670, deck_y, 96)
for pts in (left, mid, right):
    d.line(pts, fill=ink, width=3)
    for i in range(4, len(pts), 5):
        x, y = pts[i]
        if y < deck_y:
            d.line([(x, y), (x, deck_y)], fill=(30, 18, 56, 190), width=1)

# Soft vignette for a cinematic boot screen
vig = Image.new("L", (W, H), 0)
vd = ImageDraw.Draw(vig)
vd.ellipse([-120, -110, W + 120, H + 90], fill=255)
vig = vig.filter(ImageFilter.GaussianBlur(70))
dark = Image.new("RGB", (W, H), (10, 8, 24))
img = Image.composite(img, dark, vig)

# Thin glass-like bottom bar (suggesting the dock) without text
d2 = ImageDraw.Draw(img, "RGBA")
d2.rounded_rectangle([150, H - 44, W - 150, H - 18], radius=13, fill=(255, 255, 255, 46),
                     outline=(255, 255, 255, 90), width=1)
img = img.convert("RGBA")
img.save(out, "PNG")
print("wrote", out, img.size)
