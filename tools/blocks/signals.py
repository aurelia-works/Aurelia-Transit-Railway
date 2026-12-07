#!/usr/bin/env python3
"""Traffic signal blocks (traffic lights brief): textures, Blockbench sources, models, blockstates, items and loot.

Run from anywhere: `python3 tools/blocks/signals.py`. It rewrites everything it owns and nothing else.

Modelled on street photos:
- UK: Siemens Helios 200 mm three-aspect heads, black with a white-bordered backboard and a hood over each lens; a puffin's
  red and green man box; the grey push-button unit with its red WAIT panel and the rotating tactile cone underneath; the
  light grey controller cabinet on its concrete plinth at the back of the footway.
- US: 12-inch polycarbonate heads in federal yellow with tunnel visors on a black backplate with a yellow reflective
  border; the 16-inch pedestrian head with the orange hand and white walking person; a black accessible pedestrian
  signal button with its push-button sign; the aluminium NEMA cabinet.

Every head is drawn facing north, through the pole at the middle of its block, so a column of pole, button box and heads
reads as one signal post.
"""
import math
import os
import random
import sys

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from bb import ASSETS, FACING_Y, ROOT, Box, Model, add_to_tag, blockstate, child, item, loot, texture  # noqa: E402

BLACK = (22, 23, 25)
YELLOW = (226, 178, 24)
WHITE = (236, 236, 232)
CABINET = (176, 180, 178)
ALUMINIUM = (186, 189, 192)

images = {}


def save(name, image):
    images[name] = image
    texture(name, image)


def noisy(colour, size=16, amount=5, seed=0):
    rng = random.Random(seed)
    image = Image.new("RGB", (size, size))
    pixels = image.load()
    for y in range(size):
        for x in range(size):
            d = rng.randint(-amount, amount)
            pixels[x, y] = tuple(max(0, min(255, c + d)) for c in colour)
    return image


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def lens(colour, on, surround, size=16):
    """A round lens on its door: lit, a bright centre fading to the rim with the LED grid showing; dark, the tinted
    cover with the LEDs a shade lighter behind it."""
    image = Image.new("RGB", (size, size), surround)
    pixels = image.load()
    c = (size - 1) / 2
    r = size / 2 - 0.6
    for y in range(size):
        for x in range(size):
            d = math.hypot(x - c, y - c)
            if d > r + 0.5:
                continue
            edge = max(0.0, min(1.0, r + 0.5 - d))
            if on:
                core = mix((255, 255, 255), colour, min(1.0, 0.35 + d / r * 0.8))
                led = (x + y) % 2 == 0
                px = mix(core, colour, 0.25) if led else core
            else:
                dark = mix((10, 10, 10), colour, 0.22)
                px = mix(dark, colour, 0.12) if (x % 2 == 0 and y % 2 == 0) else dark
                if x < c and y < c and d > r * 0.55 and d < r * 0.8:
                    px = mix(px, (255, 255, 255), 0.12)  # the cover's sheen, top left
            ring = d > r - 1.0
            if ring:
                px = mix(px, (40, 40, 40), 0.6)
            pixels[x, y] = mix(surround, px, edge)
    return image


RED_LAMP = (232, 28, 22)
AMBER_LAMP = (255, 150, 0)
GREEN_LAMP = (20, 220, 140)
HAND = (255, 120, 20)
PERSON = (240, 244, 255)


def bordered(inside, border, size=16, width=1):
    image = Image.new("RGB", (size, size), border)
    ImageDraw.Draw(image).rectangle([width, width, size - 1 - width, size - 1 - width], fill=inside)
    return image


def figure(draw, x0, y0, scale, colour, walking):
    """A pictogram man in a 10 by 16 cell at (x0, y0): standing (arms down, legs together) or walking."""
    s = scale

    def r(x1, y1, x2, y2):
        draw.rectangle([x0 + x1 * s, y0 + y1 * s, x0 + x2 * s - 1, y0 + y2 * s - 1], fill=colour)

    r(4, 0, 6, 2)  # head
    if walking:
        r(4, 3, 6, 9)
        r(2, 4, 4, 5)
        r(1, 5, 3, 7)  # arm back
        r(6, 4, 8, 6)
        r(7, 6, 9, 8)  # arm forward
        r(3, 9, 5, 12)
        r(2, 12, 4, 15)  # leg back
        r(5, 9, 7, 12)
        r(6, 12, 8, 15)  # leg forward
    else:
        r(3, 3, 7, 9)
        r(2, 3, 3, 9)
        r(7, 3, 8, 9)  # arms at the sides
        r(3, 9, 5, 15)
        r(5, 9, 7, 15)


def hand(draw, x0, y0, s, colour):
    def r(x1, y1, x2, y2):
        draw.rectangle([x0 + x1 * s, y0 + y1 * s, x0 + x2 * s - 1, y0 + y2 * s - 1], fill=colour)

    r(2, 0, 3, 7)
    r(4, -1, 5, 7)
    r(6, 0, 7, 7)
    r(8, 2, 9, 8)  # fingers
    r(2, 6, 9, 12)  # palm
    r(0, 5, 2, 9)  # thumb


def pedestrian_uk(state):
    """A puffin's pedestrian box: red man above green man behind a black screen, as one 32 px face."""
    image = Image.new("RGB", (32, 32), BLACK)
    draw = ImageDraw.Draw(image)
    draw.rectangle([0, 0, 31, 31], outline=(48, 48, 50))
    dim_red, dim_green = mix(BLACK, RED_LAMP, 0.22), mix(BLACK, GREEN_LAMP, 0.18)
    figure(draw, 11, 1, 1, RED_LAMP if state == "stop" else dim_red, False)
    figure(draw, 11, 16, 1, GREEN_LAMP if state == "walk" else dim_green, True)
    return image


def pedestrian_us(state):
    """A US pedestrian head: the hand on the left, the walking person on the right, each dark when off."""
    image = Image.new("RGB", (32, 32), BLACK)
    draw = ImageDraw.Draw(image)
    draw.rectangle([0, 0, 31, 31], outline=(48, 48, 50))
    hand(draw, 3, 10, 1, HAND if state == "stop" else mix(BLACK, HAND, 0.18))
    figure(draw, 18, 8, 1, PERSON if state == "walk" else mix(BLACK, PERSON, 0.14), True)
    return image


FONT = {  # 3 by 5
    "W": ["101", "101", "101", "111", "101"], "A": ["010", "101", "111", "101", "101"], "I": ["111", "010", "010", "010", "111"],
    "T": ["111", "010", "010", "010", "010"], "P": ["110", "101", "110", "100", "100"], "U": ["101", "101", "101", "101", "111"],
    "S": ["011", "100", "010", "001", "110"], "H": ["101", "101", "111", "101", "101"], "L": ["100", "100", "100", "100", "111"],
    "K": ["101", "110", "100", "110", "101"], "F": ["111", "100", "110", "100", "100"], "O": ["010", "101", "101", "101", "010"],
    "R": ["110", "101", "110", "101", "101"], "B": ["110", "101", "110", "101", "110"], "N": ["101", "111", "111", "111", "101"],
}


def text(draw, x, y, word, colour, scale=1):
    for ch in word:
        for row, bits in enumerate(FONT[ch]):
            for col, bit in enumerate(bits):
                if bit == "1":
                    draw.rectangle([x + col * scale, y + row * scale, x + col * scale + scale - 1, y + row * scale + scale - 1], fill=colour)
        x += 4 * scale


def button_uk(waiting):
    """The UK push-button unit's front: grey case, black panel with the round button, and the WAIT lamp above it."""
    image = noisy((150, 152, 150), 32, 3, 11)
    draw = ImageDraw.Draw(image)
    draw.rectangle([3, 3, 28, 11], fill=(16, 16, 18))
    text(draw, 8, 5, "WAIT", (255, 60, 40) if waiting else (70, 28, 24))
    draw.rectangle([3, 14, 28, 29], fill=(30, 30, 32))
    text(draw, 6, 15, "PUSH", (210, 210, 210))
    draw.ellipse([11, 21, 20, 28], fill=(200, 200, 196), outline=(90, 90, 90))
    return image


def button_us(waiting):
    """A US accessible pedestrian signal: black case, the round button with its raised arrow and the lamp above it."""
    image = noisy((34, 35, 37), 32, 3, 12)
    draw = ImageDraw.Draw(image)
    draw.ellipse([13, 3, 18, 8], fill=(255, 80, 40) if waiting else (60, 30, 26))
    draw.ellipse([7, 12, 24, 29], fill=(170, 172, 174), outline=(80, 80, 80))
    draw.polygon([(10, 20), (17, 15), (17, 18), (22, 18), (22, 23), (17, 23), (17, 26)], fill=(40, 40, 40))
    return image


def button_sign_us():
    image = Image.new("RGB", (32, 32), WHITE)
    draw = ImageDraw.Draw(image)
    draw.rectangle([0, 0, 31, 31], outline=(30, 30, 30))
    text(draw, 8, 3, "PUSH", (20, 20, 20))
    text(draw, 10, 10, "FOR", (20, 20, 20))
    figure(draw, 11, 16, 1, (20, 20, 20), True)
    draw.polygon([(3, 23), (8, 19), (8, 27)], fill=(20, 20, 20))
    return image


def cabinet_door(base, seed):
    image = noisy(base, 16, 4, seed)
    draw = ImageDraw.Draw(image)
    edge = mix(base, (40, 40, 40), 0.45)
    draw.rectangle([1, 1, 14, 14], outline=edge)  # the door's seam
    for y in (3, 4, 11, 12):
        draw.line([4, y, 11, y], fill=mix(base, (40, 40, 40), 0.3))  # louvres
    draw.rectangle([12, 7, 12, 8], fill=(60, 60, 60))  # lock
    return image


def textures():
    save("signal_housing_black", noisy(BLACK, 16, 3, 1))
    save("signal_housing_yellow", noisy(YELLOW, 16, 5, 2))
    save("signal_backboard_uk", bordered(BLACK, WHITE))
    save("signal_backboard_us", bordered(BLACK, YELLOW))
    for region, surround in (("uk", BLACK), ("us", YELLOW)):
        for colour, lamp in (("red", RED_LAMP), ("amber", AMBER_LAMP), ("green", GREEN_LAMP)):
            for on in (False, True):
                save(f"signal_lens_{region}_{colour}_{'on' if on else 'off'}", lens(lamp, on, surround))
    for state in ("stop", "walk", "off"):
        save(f"pedestrian_signal_uk_{state}", pedestrian_uk(state))
        save(f"pedestrian_signal_us_{state}", pedestrian_us(state))
    save("push_button_case_uk", noisy((150, 152, 150), 16, 3, 13))
    save("push_button_case_us", noisy((34, 35, 37), 16, 3, 14))
    for waiting in (False, True):
        save(f"push_button_uk_{'wait' if waiting else 'idle'}", button_uk(waiting))
        save(f"push_button_us_{'wait' if waiting else 'idle'}", button_us(waiting))
    save("push_button_sign_us", button_sign_us())
    save("push_button_cone", noisy((196, 198, 200), 16, 6, 15))
    save("signal_cabinet", noisy(CABINET, 16, 4, 16))
    save("signal_cabinet_door", cabinet_door(CABINET, 17))
    images["lighting_column"] = Image.open(os.path.join(ASSETS, "stratos/textures/block/lighting_column.png")).convert("RGB")
    images["kerb"] = Image.open(os.path.join(ASSETS, "stratos/textures/block/kerb.png")).convert("RGB")


FULL = [0, 0, 16, 16]


def pole(group="pole", base=False):
    """The tube through every part of a signal post. The lowest block's runs on down into the block below (BASE), so a
    post on a footway's thin top layer stands on the paving rather than floating a layer above it."""
    return Box("pole", [7, BASE if base else 0, 7], [9, 16, 9], "pole", group=group)


BASE = -14


def clamp(y):
    return Box(f"clamp {y}", [6.5, y, 6.75], [9.5, y + 1, 9.25], "housing", group="pole")


def front(name, frm, to, texture_var, side):
    """A box whose front (north) face carries the whole of `texture_var`, the rest `side`."""
    return Box(name, frm, to, side, faces={"north": texture_var}, uv={"north": FULL})


def lens_box(name, x1, y1, size, z, var):
    return Box(name, [x1, y1, z - 0.1], [x1 + size, y1 + size, z], var, faces={f: (var if f == "north" else None) for f in
                                                                              ("north", "east", "south", "west", "up", "down")},
               uv={"north": FULL}, group="lenses", shade=False)


def hood(x1, x2, top, depth_from, depth_to, drop):
    return [
        Box("hood top", [x1, top, depth_from], [x2, top + 0.5, depth_to], "housing", group="hoods"),
        Box("hood left", [x1, top - drop, depth_from], [x1 + 0.5, top, depth_to], "housing", group="hoods"),
        Box("hood right", [x2 - 0.5, top - drop, depth_from], [x2, top, depth_to], "housing", group="hoods"),
    ]


def vehicle_head(region):
    if region == "uk":
        housing, board = [5, 1, 2.5], [11, 15, 6.5]
        boxes = [pole(), clamp(3), clamp(12),
                 front("backboard", [2.5, 0.5, 6.5], [13.5, 15.5, 7], "backboard", "housing"),
                 Box("housing", housing, board, "housing", group="housing")]
        size, x, ys, visor = 4, 6, (10.33, 6, 1.67), 2.0
    else:
        boxes = [pole(), clamp(3), clamp(12),
                 front("backplate", [2, 0, 6.5], [14, 16, 7], "backboard", "housing"),
                 Box("housing", [4.5, 0.5, 2.5], [11.5, 15.5, 6.5], "housing", group="housing")]
        size, x, ys, visor = 4.5, 5.75, (10.5, 5.75, 1.0), 2.5
    for colour, y in zip(("red", "amber", "green"), ys):
        boxes.append(lens_box(f"{colour} lens", x, y, size, 2.5, colour))
        boxes += hood(x - 0.5, x + size + 0.5, y + size, 2.5 - visor, 2.5, size * 0.6)
    return boxes


def models():
    out = []
    for region in ("uk", "us"):
        name = f"traffic_signal_{region}"
        textures_ = {"pole": "lighting_column", "housing": f"signal_housing_{'black' if region == 'uk' else 'yellow'}",
                     "backboard": f"signal_backboard_{region}"}
        for colour in ("red", "amber", "green"):
            textures_[colour] = f"signal_lens_{region}_{colour}_off"
        model = Model(name, textures_, vehicle_head(region), particle=textures_["housing"])
        out.append(model)
        lit = {"red": ("red",), "red_amber": ("red", "amber"), "green": ("green",), "amber": ("amber",)}
        for aspect, colours in lit.items():
            if region == "us" and aspect == "red_amber":
                continue
            child(f"{name}_{aspect}", name, {c: f"signal_lens_{region}_{c}_on" for c in colours})

        ped = f"pedestrian_signal_{region}"
        if region == "uk":
            ped_boxes = [pole(), clamp(1), front("box", [4.5, 3, 3], [11.5, 13, 7], "face", "housing")]
            ped_boxes += hood(4.5, 11.5, 13, 1.5, 3, 2)
        else:
            ped_boxes = [pole(), clamp(1), front("box", [3.5, 3, 2.5], [12.5, 12, 7], "face", "housing")]
            ped_boxes += hood(3.5, 12.5, 12, 0.5, 2.5, 3)
        out.append(Model(ped, {"pole": "lighting_column", "housing": "signal_housing_black" if region == "uk" else "signal_housing_yellow",
                               "face": f"pedestrian_signal_{region}_off"}, ped_boxes, particle="signal_housing_black"))
        for state in ("stop", "walk"):
            child(f"{ped}_{state}", ped, {"face": f"pedestrian_signal_{region}_{state}"})

        button = f"push_button_{region}"
        if region == "uk":
            button_boxes = [pole(base=True), front("case", [5, 5, 4], [11, 13, 7], "face", "case"),
                            Box("tactile cone", [7.25, 4.25, 4.75], [8.75, 5, 6.25], "cone", group="cone")]
            button_textures = {"pole": "lighting_column", "case": "push_button_case_uk", "face": "push_button_uk_idle", "cone": "push_button_cone"}
        else:
            button_boxes = [pole(base=True), front("case", [5.5, 4, 4], [10.5, 9, 7], "face", "case"),
                            front("sign", [5, 9.5, 4.5], [11, 14.5, 5], "sign", "case")]
            button_textures = {"pole": "lighting_column", "case": "push_button_case_us", "face": "push_button_us_idle", "sign": "push_button_sign_us"}
        out.append(Model(button, button_textures, button_boxes, particle=button_textures["case"]))
        child(f"{button}_wait", button, {"face": f"push_button_{region}_wait"})

    out.append(Model("signal_pole", {"pole": "lighting_column"}, [pole()], particle="lighting_column"))
    out.append(Model("signal_pole_base", {"pole": "lighting_column"}, [pole(base=True)], particle="lighting_column"))
    out.append(Model("signal_controller", {"plinth": "kerb", "body": "signal_cabinet", "door": "signal_cabinet_door"}, [
        Box("plinth", [1.5, BASE, 3.5], [14.5, 1, 12.5], "plinth", group="plinth"),
        Box("cabinet", [2, 1, 4], [14, 14.5, 12], "body", faces={"north": "door", "south": "door"}, uv={"north": FULL, "south": FULL}, group="cabinet"),
        Box("roof", [1.75, 14.5, 3.75], [14.25, 15, 12.25], "body", group="cabinet"),
    ], particle="signal_cabinet"))
    return out


def states():
    variants = {}
    for facing, y in FACING_Y.items():
        for region in ("uk", "us"):
            for aspect in ("red", "red_amber", "green", "amber"):
                lit = "red" if region == "us" and aspect == "red_amber" else aspect
                variants[f"aspect={aspect},facing={facing},region={region}"] = (f"traffic_signal_{region}_{lit}", y)
    blockstate("traffic_signal", variants)
    variants = {}
    for facing, y in FACING_Y.items():
        for region in ("uk", "us"):
            for aspect in ("stop", "walk", "off"):
                model = f"pedestrian_signal_{region}" + ("" if aspect == "off" else "_" + aspect)
                variants[f"aspect={aspect},facing={facing},region={region}"] = (model, y)
    blockstate("pedestrian_signal", variants)
    variants = {}
    for facing, y in FACING_Y.items():
        for region in ("uk", "us"):
            for wait in ("false", "true"):
                variants[f"facing={facing},region={region},wait={wait}"] = (f"push_button_{region}" + ("_wait" if wait == "true" else ""), y)
    blockstate("push_button", variants)
    blockstate("signal_controller", {f"facing={facing}": ("signal_controller", y) for facing, y in FACING_Y.items()})
    blockstate("signal_pole", {"base=false": ("signal_pole", 0), "base=true": ("signal_pole_base", 0)})


IDS = ["signal_pole", "traffic_signal", "pedestrian_signal", "push_button", "signal_controller"]


def main():
    textures()
    for model in models():
        model.write(images)
    states()
    item("signal_pole", "signal_pole_base")
    item("traffic_signal", "traffic_signal_uk_red")
    item("pedestrian_signal", "pedestrian_signal_uk_walk")
    item("push_button", "push_button_uk")
    item("signal_controller", "signal_controller")
    for block_id in IDS:
        loot(block_id)
    add_to_tag(os.path.join(ROOT, "fabric/src/main/resources/data/minecraft/tags/blocks/mineable/pickaxe.json"), ["stratos:" + i for i in IDS])


if __name__ == "__main__":
    main()
