#!/usr/bin/env python3
"""Station fittings and wall tiles: textures from headless Blender, and the models of the ticket machine and the tower clock.

Run from anywhere: `python3 tools/blocks/station_textures.py [texture...]`; Blender is $BLENDER, else `blender` on the path.
It rewrites the textures `station_textures_blender.py` models and the block and item models of those two, nothing else.
"""
import os
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from bb import ASSETS, Box, Model, texture, write_json  # noqa: E402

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
TEXTURES = {"body": "tvm_body", "dark": "steel_dark", "trim": "steel", "screen": "tvm_screen", "header": "tvm_header", "pad": "tvm_keypad", "slot": "tvm_slot"}


def lower():
    """Plinth, cabinet, the tray, the shelf and the reader over it."""
    return [
        Box("plinth", [1.5, 0, 5.5], [14.5, 1.5, 16], "dark"),
        Box("cabinet", [1, 1.5, 4.5], [15, 16, 16], "body"),
        Box("door", [2, 2.25, 4.25], [14, 10, 4.5], "body", faces={"south": None}),
        Box("tray", [3.5, 3.5, 3.75], [12.5, 7, 4.25], "trim", faces={"north": "slot", "south": None}, uv={"north": [0, 4, 16, 12]}),
        Box("tray lip", [3.5, 3, 3], [12.5, 3.5, 4.25], "trim"),
        Box("shelf", [1, 10.25, 2.5], [15, 11, 4.5], "trim"),
        Box("reader", [2.5, 11.5, 3.75], [13.5, 15.5, 4.5], "dark", faces={"north": "pad", "south": None}, uv={"north": FULL}),
    ]


def upper(y=0):
    """The screen in a dark surround between two cheeks, under a lit sign."""
    return [
        Box("cabinet", [1, y, 4.5], [15, y + 14.5, 16], "body"),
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


if __name__ == "__main__":
    render(sys.argv[1:])
    machine()
    tower_clock()
