#!/usr/bin/env python3
"""Station fittings and wall tiles: textures from headless Blender, and the models of the ticket machine, the tower clock, the service
counter and the hall's two great lamps.

Run from anywhere: `python3 tools/blocks/station_textures.py [texture...]`; Blender is $BLENDER, else `blender` on the path.
It rewrites the textures `station_textures_blender.py` models and the block and item models of those, nothing else.
"""
import math
import os
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from bb import ASSETS, Box, Model, blockstate, item, loot, texture, write_json  # noqa: E402

NS = "aurelia_transit_architecture"
SHRINK = 4
images = {}


def render(names):
    out = tempfile.mkdtemp(prefix="atr-textures-")
    script = os.path.join(os.path.dirname(os.path.abspath(__file__)), "station_textures_blender.py")
    subprocess.run([os.environ.get("BLENDER", "blender"), "-b", "--factory-startup", "--python-exit-code", "1", "-P", script, "--", out, *names], check=True, stdout=subprocess.DEVNULL)
    for file in sorted(os.listdir(out)):
        image = Image.open(os.path.join(out, file)).convert("RGB")
        image = image.resize((image.width // SHRINK, image.height // SHRINK), Image.BOX)
        if file == "tower_clock_dial.png":
            image = round_off(image)
        texture(file[:-4], image, NS)


def round_off(image):
    mask = Image.new("L", image.size, 0)
    ImageDraw.Draw(mask).ellipse((0, 0, image.width - 1, image.height - 1), fill=255)
    image.putalpha(mask)
    return image


FULL = [0, 0, 16, 16]
FLANK = {"east": FULL, "west": FULL}
TEXTURES = {"body": "tvm_body", "dark": "steel_dark", "trim": "steel", "screen": "tvm_screen", "header": "tvm_header", "pad": "tvm_keypad", "slot": "tvm_slot", "side": "tvm_side"}


def lower():
    """Plinth, cabinet, the tray, the shelf and the reader over it."""
    return [
        Box("plinth", [1.5, 0, 5.5], [14.5, 1.5, 16], "dark"),
        Box("cabinet", [1, 1.5, 4.5], [15, 16, 16], "body", faces={"east": "side", "west": "side"}, uv=FLANK),
        Box("door", [2, 2.25, 4.25], [14, 10, 4.5], "body", faces={"south": None}),
        Box("tray", [3.5, 3.5, 3.75], [12.5, 7, 4.25], "trim", faces={"north": "slot", "south": None}, uv={"north": [0, 4, 16, 12]}),
        Box("tray lip", [3.5, 3, 3], [12.5, 3.5, 4.25], "trim"),
        Box("shelf", [1, 10.25, 2.5], [15, 11, 4.5], "trim"),
        Box("reader", [2.5, 11.5, 3.75], [13.5, 15.5, 4.5], "dark", faces={"north": "pad", "south": None}, uv={"north": FULL}),
    ]


def upper(y=0):
    """The screen in a dark surround between two cheeks, under a lit sign."""
    return [
        Box("cabinet", [1, y, 4.5], [15, y + 14.5, 16], "body", faces={"east": "side", "west": "side"}, uv={f: [0, 11.2, 16, 16] for f in ("east", "west")}),
        Box("surround", [2, y + .5, 4], [14, y + 10.75, 4.5], "dark", faces={"south": None}),
        Box("screen", [2.5, y + 1, 3.9], [13.5, y + 10, 4], "dark", faces={"north": "screen", "south": None}, uv={"north": FULL}),
        Box("left cheek", [14, y, 3], [15, y + 11, 4.5], "body"),
        Box("right cheek", [1, y, 3], [2, y + 11, 4.5], "body"),
        Box("sign", [1, y + 11, 2.5], [15, y + 14.5, 4.5], "body", faces={"north": "header", "south": None}, uv={"north": FULL}),
    ]


def machine():
    for name in TEXTURES.values():
        images[name] = Image.open(os.path.join(ASSETS, NS, "textures/block", name + ".png")).convert("RGB")
    Model("ticket_vending_machine", TEXTURES, lower(), NS, particle="tvm_body").write(images)
    Model("ticket_vending_machine_upper", TEXTURES, upper(), NS, particle="tvm_body").write(images)
    whole = Model("ticket_vending_machine", TEXTURES, lower() + upper(16), NS, particle="tvm_body", display={
        "gui": {"rotation": [30, 225, 0], "translation": [0, -3, 0], "scale": [.4, .4, .4]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [.25, .25, .25]},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, -3, 0], "scale": [.4, .4, .4]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1, 0], "scale": [.3, .3, .3]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [.3, .3, .3]}}).json()
    write_json(os.path.join(ASSETS, NS, "models/item/ticket_vending_machine.json"), whole)


def tower_clock():
    """A round face three blocks wide on the wall behind its block, over a case stepped to the circle."""
    textures = {"dial": "tower_clock_dial", "case": "steel_dark"}
    for name in textures.values():
        images[name] = Image.open(os.path.join(ASSETS, NS, "textures/block", name + ".png"))
    boxes = [Box("dial", [-15, -15, 13], [31, 31, 13], "dial", faces={f: None for f in ("east", "south", "west", "up", "down")}, uv={"north": FULL})]
    for n, (x, y) in enumerate(((22.4, 4), (21, 9), (18.4, 13.4), (15, 17), (10.5, 19.8), (6, 21.8))):
        z = 13.1 + n * .02
        boxes.append(Box(f"case {n + 1}", [8 - x, 8 - y, z], [8 + x, 8 + y, 16], "case", faces={"south": None}))
    model = Model("station_tower_clock", textures, boxes, NS, particle="steel_dark", ambient=False)
    model.write(images)
    whole = Model("station_tower_clock", textures, boxes, NS, particle="steel_dark", display={
        "gui": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [.33, .33, .33]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [.2, .2, .2]},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [.33, .33, .33]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1, 0], "scale": [.2, .2, .2]},
        "firstperson_righthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [.2, .2, .2]}}).json()
    write_json(os.path.join(ASSETS, NS, "models/item/station_tower_clock.json"), whole)


def turned(name, frm, to, var, angle, **more):
    return Box(name, frm, to, var, rotation={"origin": [8, 3, 8], "axis": "y", "angle": angle} if angle else None, **more)


def great_lamp(name, metal, globes):
    """An eight-sided hoop three blocks wide on four stays from its rod, with globes under it or lit all along its lower edge."""
    textures = {"metal": metal, "glow": "pendant_glow"}
    for tex in textures.values():
        images[tex] = Image.open(os.path.join(ASSETS, NS, "textures/block", tex + ".png")).convert("RGB")
    boxes = [Box("hub", [6.5, 22, 6.5], [9.5, 25, 9.5], "metal"), Box("finial", [7, 14, 7], [9, 17, 9], "metal")]
    half = 20.8 * math.tan(math.pi / 8)
    glow = {} if globes else {"faces": {"down": "glow"}, "uv": {"down": FULL}}
    for angle in (0, 45):
        for side, (x0, z0, x1, z1) in {"south": (8 - half, 27.2, 8 + half, 28.8), "north": (8 - half, -12.8, 8 + half, -11.2), "east": (27.2, 8 - half, 28.8, 8 + half), "west": (-12.8, 8 - half, -11.2, 8 + half)}.items():
            boxes.append(turned(f"hoop {side} {angle}", [x0, 2, z0], [x1, 4.5, z1], "metal", angle, **glow))
            x, z = (x0 + x1) / 2, (z0 + z1) / 2
            if globes:
                boxes.append(turned(f"cup {side} {angle}", [x - 1.5, 1, z - 1.5], [x + 1.5, 2, z + 1.5], "metal", angle))
                boxes.append(turned(f"globe {side} {angle}", [x - 2.5, -4, z - 2.5], [x + 2.5, 1, z + 2.5], "glow", angle, shade=False))
            else:
                boxes.append(turned(f"tube {side} {angle}", [x0 + .3, 1.2, z0 + .3], [x1 - .3, 2, z1 - .3], "glow", angle, shade=False))
    for n, (axis, s) in enumerate((("x", 1), ("x", -1), ("z", 1), ("z", -1))):
        mid = 8 + 10 * s
        frm, to = ([mid - 14, 13.6, 7.6], [mid + 14, 14.4, 8.4]) if axis == "x" else ([7.6, 13.6, mid - 14], [8.4, 14.4, mid + 14])
        turn = {"origin": [mid, 14, 8], "axis": "z", "angle": -45 * s} if axis == "x" else {"origin": [8, 14, mid], "axis": "x", "angle": 45 * s}
        boxes.append(Box(f"stay {n + 1}", frm, to, "metal", rotation=turn))
    Model(name, textures, boxes, NS, particle=metal, ambient=False).write(images)
    blockstate(name, {"": (name, 0)}, NS)
    small = Model(name, textures, boxes, NS, particle=metal, display={
        "gui": {"rotation": [30, 225, 0], "translation": [0, -1, 0], "scale": [.3, .3, .3]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [.15, .15, .15]},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, -1, 0], "scale": [.3, .3, .3]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1, 0], "scale": [.15, .15, .15]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [.15, .15, .15]}}).json()
    write_json(os.path.join(ASSETS, NS, "models/item", name + ".json"), small)
    loot(name, NS)


def counter():
    write_json(os.path.join(ASSETS, NS, "models/block/service_counter.json"), {"parent": "block/cube_bottom_top", "textures": {
        "side": f"{NS}:block/counter_front", "top": f"{NS}:block/counter_top", "bottom": f"{NS}:block/steel_dark"}})
    blockstate("service_counter", {"": ("service_counter", 0)}, NS)
    item("service_counter", "service_counter", NS)
    loot("service_counter", NS)


if __name__ == "__main__":
    render(sys.argv[1:])
    machine()
    tower_clock()
    counter()
    great_lamp("hall_chandelier", "steel_dark", True)
    great_lamp("hall_ring_light", "steel", False)
