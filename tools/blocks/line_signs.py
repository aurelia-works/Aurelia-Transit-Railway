#!/usr/bin/env python3
"""The line and network signs: line diagram, network map board, next stations sign and next train display.

Their content (the line, the map, the stops, the next train) is drawn by the game from MTR's routes, after StationSticker
(MIT, Copyright (c) 2026 Tr1nity). These models are the housings, in the wayfinding family's charcoal and steel, shaped
after real ones:

- line diagram: the slim strip over a London Underground or Elizabeth line platform, a long lit box hung on rods;
- network map board: a framed map case on a concourse wall, like the station information board;
- next stations sign: the hanging blade with the line and the next stops each way, as on the Paris Metro and S-Bahn;
- next train display: a dot-matrix "next train" box under a hood, as on UK platforms.

Each block joins its neighbours in a row: `_l` has no end cap and hanger on its joined left, `_r` on its right, as the
hanging wayfinding sign does.

    python3 tools/blocks/line_signs.py
"""
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bb  # noqa: E402

NS = "aurelia_transit_architecture"
TEXTURES = os.path.join(bb.ASSETS, NS, "textures/block")


def existing(name):
    return Image.open(os.path.join(TEXTURES, name + ".png")).convert("RGBA")


def screen():
    """A switched-off dot-matrix panel: near black with a faint grid of LEDs, which the game's amber text lights over."""
    image = Image.new("RGBA", (16, 16), (14, 15, 17, 255))
    pixels = image.load()
    for y in range(16):
        for x in range(16):
            if x % 2 == 0 and y % 2 == 0:
                pixels[x, y] = (26, 24, 22, 255)
    return image


IMAGES = {"steel": existing("steel"), "sign_charcoal": existing("sign_charcoal"), "line_sign_screen": screen()}


def hanging(name, y0, y1, face, depth=1.0, hood=False, joined_left=False, joined_right=False):
    """A double-sided panel hung on two stubs: face from y0 to y1, `depth` either side of the middle, steel rails and caps."""
    z0, z1 = 8 - depth, 8 + depth
    boxes = [
        bb.Box("panel", (0, y0, z0), (16, y1, z1), "frame", faces={"north": "face", "south": "face"}, group="panel"),
        bb.Box("top rail", (0, y1 - 0.5, z0 - 0.25), (16, y1, z1 + 0.25), "frame", group="frame"),
        bb.Box("bottom rail", (0, y0, z0 - 0.25), (16, y0 + 0.5, z1 + 0.25), "frame", group="frame"),
    ]
    if hood:
        # the hood over a dot-matrix display shades it from the platform lights, as on UK next-train indicators
        boxes.append(bb.Box("hood", (0, y1, z0 - 0.75), (16, y1 + 0.5, z1 + 0.75), "frame", group="frame"))
    top = y1 + 0.5 if hood else y1
    if not joined_left:
        boxes.append(bb.Box("left cap", (0, y0, z0 - 0.25), (0.75, y1, z1 + 0.25), "frame", group="frame"))
        boxes.append(bb.Box("left stub", (3, top, 7.5), (5, 16, 8.5), "frame", group="hangers"))
    if not joined_right:
        boxes.append(bb.Box("right cap", (15.25, y0, z0 - 0.25), (16, y1, z1 + 0.25), "frame", group="frame"))
        boxes.append(bb.Box("right stub", (11, top, 7.5), (13, 16, 8.5), "frame", group="hangers"))
    return bb.Model(name, {"frame": "steel", "face": face}, boxes, namespace=NS, particle="steel")


def board(name, joined_left=False, joined_right=False):
    """A wall map case: the face in a steel frame, standing off the wall by three pixels, like the station information board."""
    boxes = [
        bb.Box("case", (0, 1, 13), (16, 15, 16), "frame", faces={"north": "face"}, group="case"),
        bb.Box("top rail", (0, 14.5, 12.75), (16, 15, 16), "frame", group="frame"),
        bb.Box("bottom rail", (0, 1, 12.75), (16, 1.5, 16), "frame", group="frame"),
    ]
    if not joined_left:
        boxes.append(bb.Box("left cap", (0, 1, 12.75), (0.75, 15, 16), "frame", group="frame"))
    if not joined_right:
        boxes.append(bb.Box("right cap", (15.25, 1, 12.75), (16, 15, 16), "frame", group="frame"))
    return bb.Model(name, {"frame": "steel", "face": "sign_charcoal"}, boxes, namespace=NS, particle="steel")


BLOCKS = {
    "line_diagram": lambda name, l, r: hanging(name, 3.5, 12.5, "sign_charcoal", joined_left=l, joined_right=r),
    "next_stations_sign": lambda name, l, r: hanging(name, 4, 12, "sign_charcoal", joined_left=l, joined_right=r),
    "next_train_display": lambda name, l, r: hanging(name, 6, 11.5, "line_sign_screen", depth=1.5, hood=True, joined_left=l, joined_right=r),
    "network_map_board": board,
}
SUFFIX = {(False, False): "", (True, False): "_l", (False, True): "_r", (True, True): "_l_r"}
RECIPES = {
    "line_diagram": ("hanging_wayfinding_sign", "minecraft:rail"),
    "next_stations_sign": ("hanging_wayfinding_sign", "minecraft:compass"),
    "next_train_display": ("hanging_wayfinding_sign", "minecraft:clock"),
    "network_map_board": ("station_info_board", "minecraft:map"),
}


def recipe(name, sign, extra):
    bb.write_json(os.path.join(bb.ROOT, "fabric/src/main/resources/data", NS, "recipes", name + ".json"), {
        "type": "minecraft:crafting_shapeless",
        "category": "building",
        "ingredients": [{"item": f"{NS}:{sign}"}, {"item": extra}],
        "result": {"item": f"{NS}:{name}", "count": 1},
    })


def main():
    bb.texture("line_sign_screen", IMAGES["line_sign_screen"], namespace=NS)
    for name, make in BLOCKS.items():
        for (left, right), suffix in SUFFIX.items():
            make(name + suffix, left, right).write(IMAGES)
        variants = {}
        for facing, y in bb.FACING_Y.items():
            for (left, right), suffix in SUFFIX.items():
                variants[f"facing={facing},left={str(left).lower()},right={str(right).lower()}"] = (name + suffix, y)
        bb.blockstate(name, variants, namespace=NS)
        bb.item(name, name, namespace=NS)
        bb.loot(name, namespace=NS)
        recipe(name, *RECIPES[name])
    bb.add_to_tag(os.path.join(bb.ROOT, "fabric/src/main/resources/data/minecraft/tags/blocks/mineable/pickaxe.json"),
                  [f"{NS}:{name}" for name in BLOCKS])


if __name__ == "__main__":
    main()
