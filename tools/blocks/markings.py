#!/usr/bin/env python3
"""Road markings (road markings brief): the paint textures of the markings that aren't lines, and the Belisha beacon.

The markings are paint ATR draws over Stratos asphalt (PaintRenderer), not blocks, so they need textures only:

- Words and symbols, one picture each, 16 pixels to the block like the asphalt, read from the bottom (the reader's end):
  SLOW and STOP (UK diagram 1024, MUTCD 3B.20), BUS LANE (UK diagram 1048, red-surfaced lane), BUS ONLY (US, BUS nearest
  the driver as MUTCD reads), the give way triangle (UK diagram 1023, its point towards the traffic coming), and the turn
  arrows at a T junction's mouths (UK diagram 1014's ahead-and-left and ahead-and-right, and the stem's left-and-right).
  Painted white on clear, so only the paint shows (the cutout layer).
- The box junction's criss-cross hatching (UK diagram 1043), yellow on clear, laid by the world's grid in 4 by 4 blocks.
- Red bus lane surfacing, the anti-skid red of London's bus lanes.

The Belisha beacon (TSRGD 2016 schedule 14 diagram 4001, from photos of London and Manchester zebras): a pole banded black
and white, about 2.4 m, under a flashing amber globe about 330 mm across. Its globe's texture flashes once a second (the
regulations ask 60 to 90 flashes a minute). Two halves like a door, each with a sunk twin for a footway's one top layer.

    python3 tools/blocks/markings.py
"""
import copy
import json
import os
import random
import sys

from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from bb import ASSETS, ROOT, Box, Model, add_to_tag, blockstate, item, loot, texture  # noqa: E402

PX = 16  # pixels to a block
SINK = 14
PAINT = (233, 233, 227)
YELLOW = (231, 191, 49)
RED = (150, 46, 38)
BLACK = (24, 24, 26)
WHITE = (234, 234, 230)
AMBER = (255, 168, 28)
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

images = {}


def save(name, image):
    images[name] = image
    texture(name, image)


def noisy(colour, width=16, height=16, amount=5, seed=0):
    rng = random.Random(seed)
    image = Image.new("RGB", (width, height))
    pixels = image.load()
    for y in range(height):
        for x in range(width):
            d = rng.randint(-amount, amount)
            pixels[x, y] = tuple(max(0, min(255, c + d)) for c in colour)
    return image


def paint(mask, colour=PAINT, seed=0):
    """`mask` (L, white where painted) as paint on clear: full alpha or none, so the cutout layer keeps clean edges."""
    rng = random.Random(seed)
    out = Image.new("RGBA", mask.size, (0, 0, 0, 0))
    src = mask.load()
    dst = out.load()
    for y in range(mask.height):
        for x in range(mask.width):
            if src[x, y] >= 128:
                d = rng.randint(-4, 4)
                dst[x, y] = tuple(max(0, min(255, c + d)) for c in colour) + (255,)
    return out


def word_mask(text, width, height):
    """`text` stretched into a `width` by `height` box: road letters are elongated so they read when driven over."""
    font = ImageFont.truetype(FONT, 200)
    left, top, right, bottom = font.getbbox(text)
    canvas = Image.new("L", (right - left + 8, bottom - top + 8), 0)
    ImageDraw.Draw(canvas).text((4 - left, 4 - top), text, font=font, fill=255)
    canvas = canvas.crop(canvas.getbbox())
    return canvas.resize((width, height), Image.LANCZOS)


def lettering(lines, across, along, margin=5):
    """Words in `lines`, the first nearest the reader (bottom), each line as tall as fits."""
    mask = Image.new("L", (across * PX, along * PX), 0)
    rows = len(lines)
    gap = 8
    height = (along * PX - 2 * margin - gap * (rows - 1)) // rows
    for i, text in enumerate(lines):
        y = along * PX - margin - height - i * (height + gap)
        mask.paste(word_mask(text, across * PX - 2 * margin, height), (margin, y))
    return mask


def give_way():
    """Diagram 1023: an elongated triangle outline, its base at the junction (top) and its point towards the traffic."""
    w, h = 3 * PX, 4 * PX
    mask = Image.new("L", (w, h), 0)
    draw = ImageDraw.Draw(mask)
    outer = [(3, 3), (w - 3, 3), (w / 2, h - 3)]
    inner = [(10, 8), (w - 10, 8), (w / 2, h - 18)]
    draw.polygon(outer, fill=255)
    draw.polygon(inner, fill=0)
    return mask


def head(draw, tip, direction, length=22, width=20):
    """An arrowhead with its point at `tip`, pointing along unit `direction`."""
    dx, dy = direction
    bx, by = tip[0] - dx * length, tip[1] - dy * length
    nx, ny = -dy, dx
    draw.polygon([tip, (bx + nx * width / 2, by + ny * width / 2), (bx - nx * width / 2, by - ny * width / 2)], fill=255)


def stroke(draw, points, width):
    draw.line(points, fill=255, width=width, joint="curve")
    r = width / 2
    for x, y in points[1:-1]:
        draw.ellipse([x - r, y - r, x + r, y + r], fill=255)


def arrow(kind):
    """Diagram 1014's arrows, 3 by 6 blocks, pointing up the picture (away from the reader)."""
    w, h = 3 * PX, 6 * PX
    mask = Image.new("L", (w * 4, h * 4), 0)  # drawn large, then scaled down
    draw = ImageDraw.Draw(mask)
    s = 4
    shaft = 5 * s
    if kind == "left_right":
        cx = w * s / 2
        stroke(draw, [(cx, (h - 3) * s), (cx, 56 * s)], shaft)
        for side in (-1, 1):
            stroke(draw, [(cx, 58 * s), (cx + side * 12 * s, 40 * s)], shaft)
            head(draw, (cx + side * 21 * s, 22 * s), (side * 0.45, -0.89), length=22 * s, width=17 * s)
    else:
        side = -1 if kind == "ahead_left" else 1
        cx = w * s / 2 - side * 8 * s
        stroke(draw, [(cx, (h - 3) * s), (cx, 26 * s)], shaft)
        head(draw, (cx, 3 * s), (0, -1), length=24 * s, width=18 * s)
        stroke(draw, [(cx, 74 * s), (cx + side * 12 * s, 58 * s)], shaft)
        head(draw, (cx + side * 22 * s, 40 * s), (side * 0.5, -0.866), length=20 * s, width=16 * s)
    return mask.resize((w, h), Image.LANCZOS)


def box_hatching():
    """Diagram 1043's criss-cross, two blocks between lines each way, tiling every 4 blocks."""
    size = 4 * PX
    big = Image.new("L", (size * 4, size * 4), 0)
    draw = ImageDraw.Draw(big)
    for k in range(-2, 4):
        o = k * 2 * PX * 4
        draw.line([(o, 0), (o + size * 4, size * 4)], fill=255, width=3 * 4)
        draw.line([(o + size * 4, 0), (o, size * 4)], fill=255, width=3 * 4)
    return big.resize((size, size), Image.LANCZOS)


def textures():
    save("bus_lane_red", noisy(RED, amount=6, seed=31))
    save("yellow_box", paint(box_hatching(), YELLOW, seed=32))
    save("give_way_triangle", paint(give_way(), seed=33))
    save("marking_slow", paint(lettering(["SLOW"], 5, 4), seed=34))
    save("marking_stop", paint(lettering(["STOP"], 5, 4), seed=35))
    save("marking_bus_lane", paint(lettering(["BUS LANE"], 5, 4), seed=36))
    save("marking_bus_only", paint(lettering(["BUS", "ONLY"], 5, 8), seed=37))
    save("arrow_ahead_left", paint(arrow("ahead_left"), seed=38))
    save("arrow_ahead_right", paint(arrow("ahead_right"), seed=39))
    save("arrow_left_right", paint(arrow("left_right"), seed=40))
    # The beacon.
    pole = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            pole.putpixel((x, y), BLACK if (y // 4) % 2 == 0 else WHITE)
    save("belisha_pole", pole)
    globe = Image.new("RGB", (16, 32))
    for frame, (colour, shine) in enumerate([(AMBER, (255, 222, 150)), ((150, 92, 22), (190, 128, 56))]):
        for y in range(16):
            for x in range(16):
                c = shine if 3 <= x <= 6 and 3 <= y <= 5 else colour
                globe.putpixel((x, frame * 16 + y), c)
    save("belisha_globe", globe)
    path = os.path.join(ASSETS, "stratos/textures/block/belisha_globe.png.mcmeta")
    with open(path, "w", encoding="utf-8", newline="\n") as out:
        json.dump({"animation": {"frametime": 10}}, out, indent=2)
        out.write("\n")


def models():
    tex = {"pole": "belisha_pole", "globe": "belisha_globe"}
    lower = Model("belisha_beacon_lower", {"pole": "belisha_pole"}, [Box("pole", [7, 0, 7], [9, 16, 9], "pole", group="pole")])
    upper = Model("belisha_beacon_upper", tex, [
        Box("pole", [7, 0, 7], [9, 8, 9], "pole", faces={"up": None}, group="pole"),
        Box("globe", [5, 9, 5], [11, 13, 11], "globe", group="globe", shade=False),
        Box("globe cap", [6, 8, 6], [10, 14, 10], "globe", group="globe", shade=False),
    ], particle="belisha_pole")
    return [lower, upper]


def sunk(model):
    lowered = copy.deepcopy(model)
    lowered.name = model.name + "_sunk"
    for box in lowered.boxes:
        box.frm[1] -= SINK
        box.to[1] -= SINK
    return lowered


def main():
    textures()
    for model in models():
        model.write(images)
        sunk(model).write(images)
    variants = {}
    for half in ("lower", "upper"):
        variants[f"half={half},sunk=false"] = (f"belisha_beacon_{half}", 0)
        variants[f"half={half},sunk=true"] = (f"belisha_beacon_{half}_sunk", 0)
    blockstate("belisha_beacon", variants)
    item("belisha_beacon", "belisha_beacon_upper")
    loot("belisha_beacon")
    add_to_tag(os.path.join(ROOT, "fabric/src/main/resources/data/minecraft/tags/blocks/mineable/pickaxe.json"), ["stratos:belisha_beacon"])


if __name__ == "__main__":
    main()
