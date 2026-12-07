#!/usr/bin/env python3
"""Street furniture blocks (road furniture brief): textures, Blockbench sources, models, blockstates, items and loot.

Run from anywhere: `python3 tools/blocks/furniture.py`. It rewrites everything it owns and nothing else.

Modelled on street photos, UK first:
- Traffic cone: the 750 mm Chapter 8 cone, orange PVC with two white retroreflective sleeves on a black square base.
- Steel bollard: a 168 mm black steel tube about a metre tall with a domed cap and a white reflective band under it, as
  councils put either side of a crossing's dropped kerbs.
- Lit bollard: the internally lit plastic keep-left bollard on a splitter island's nose, a white shell about 1.1 m tall,
  wider at its base, with a blue disc and a white arrow pointing down to the side to pass on (TSRGD diagram 610; 611 for
  keep right) on a lit panel, and an amber reflector on the back.
- Litter bin: the black cast-look council bin with a gold band and LITTER in gold under its hood.
- Bus stop flag: a galvanised pole with the flag at about 2.2 m. The flags are generic, no operator's: UK a bus on white
  under a red band with BUS STOP, US a bus on white with a green band.

Each model has a sunk twin (`_sunk`) 14/16 lower, for the blocks' `sunk` state: standing on a one-layer block (a footway's
or a kerb's top layer), the piece meets that layer instead of floating over it.
"""
import os
import random
import sys

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import copy

from bb import ASSETS, FACING_Y, ROOT, Box, Model, add_to_tag, blockstate, item, loot, texture  # noqa: E402

FULL = [0, 0, 16, 16]
SINK = 14
ORANGE = (238, 96, 22)
REFLECTIVE = (236, 238, 236)
BLACK = (24, 24, 26)
GOLD = (196, 160, 72)
WHITE = (234, 234, 230)
BLUE = (0, 72, 160)
GALVANISED = (150, 154, 152)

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


FONT = {  # 3 by 5
    "B": ["110", "101", "110", "101", "110"], "U": ["101", "101", "101", "101", "111"], "S": ["011", "100", "010", "001", "110"],
    "T": ["111", "010", "010", "010", "010"], "O": ["010", "101", "101", "101", "010"], "P": ["110", "101", "110", "100", "100"],
    "L": ["100", "100", "100", "100", "111"], "I": ["111", "010", "010", "010", "111"], "E": ["111", "100", "110", "100", "111"],
    "R": ["110", "101", "110", "101", "101"], " ": ["000", "000", "000", "000", "000"],
}


def text(draw, x, y, word, colour, scale=1):
    for ch in word:
        for row, bits in enumerate(FONT[ch]):
            for col, bit in enumerate(bits):
                if bit == "1":
                    draw.rectangle([x + col * scale, y + row * scale, x + col * scale + scale - 1, y + row * scale + scale - 1], fill=colour)
        x += 4 * scale


def cone_body(band):
    """The cone's PVC, orange; a sleeve tier white with a thin orange edge, as the reflective sleeves are."""
    image = noisy(ORANGE, 16, 6, 1)
    if band:
        draw = ImageDraw.Draw(image)
        draw.rectangle([0, 3, 15, 12], fill=REFLECTIVE)
    return image


def bollard_steel(seed):
    """Powder-coated black steel, with the white reflective band about 0.75 m up (rows 3 and 4: the tube's top is row 2)."""
    image = noisy(BLACK, 16, 4, seed)
    draw = ImageDraw.Draw(image)
    draw.rectangle([0, 3, 15, 4], fill=REFLECTIVE)
    return image


def lit_sign(keep):
    """The lit panel: white, with the blue disc and its white arrow pointing down to `keep` (diagram 610 / 611)."""
    size = 32
    image = Image.new("RGB", (size, size), (246, 248, 250))
    draw = ImageDraw.Draw(image)
    draw.ellipse([3, 3, 28, 28], fill=BLUE, outline=(250, 250, 250))
    # The arrow: a shaft from top right to bottom left, its head at the bottom left (keep left), mirrored for keep right.
    shaft = [(19, 8), (22, 11), (13, 20), (10, 17)]
    head = [(8, 13), (8, 23), (18, 23)]
    if keep == "right":
        shaft = [(size - 1 - x, y) for x, y in shaft]
        head = [(size - 1 - x, y) for x, y in head]
    draw.polygon(shaft, fill=(255, 255, 255))
    draw.polygon(head, fill=(255, 255, 255))
    return image


def lit_back():
    """The bollard's back: the white shell with its amber reflector."""
    image = noisy(WHITE, 16, 3, 7)
    ImageDraw.Draw(image).rectangle([5, 4, 10, 9], fill=(236, 150, 20), outline=(200, 120, 10))
    return image


def bin_body():
    """The bin: black, a gold band near the top and LITTER in gold under it (the front face)."""
    image = noisy(BLACK, 32, 3, 9)
    draw = ImageDraw.Draw(image)
    draw.rectangle([0, 2, 31, 3], fill=GOLD)
    draw.rectangle([0, 28, 31, 29], fill=GOLD)
    return image


def bin_front():
    image = bin_body()
    draw = ImageDraw.Draw(image)
    draw.rectangle([3, 6, 28, 11], fill=(8, 8, 8))  # the aperture under the hood
    text(draw, 5, 16, "LITTER", GOLD)
    return image


def flag(region):
    """A generic bus stop flag face: BUS STOP on a red band (UK) or a green band (US) over a bus pictogram on white.
    The flag is taller than wide, so it takes the left 18 by 32 of its square texture (FLAG_UV)."""
    image = Image.new("RGB", (32, 32), (248, 248, 246))
    draw = ImageDraw.Draw(image)
    band = (200, 24, 30) if region == "uk" else (0, 110, 70)
    draw.rectangle([0, 0, 17, 14], fill=band)
    text(draw, 3, 2, "BUS", (255, 255, 255))
    text(draw, 1, 8, "STOP", (255, 255, 255))
    draw.rectangle([2, 18, 15, 26], fill=(30, 30, 32))  # the bus, side on
    for x in (3, 7, 11):
        draw.rectangle([x, 19, x + 2, 21], fill=(248, 248, 246))
    draw.rectangle([4, 26, 5, 28], fill=(30, 30, 32))
    draw.rectangle([12, 26, 13, 28], fill=(30, 30, 32))
    draw.rectangle([0, 0, 17, 31], outline=(130, 130, 130))
    return image


FLAG_UV = [0, 0, 9, 16]


def textures():
    save("traffic_cone", cone_body(False))
    save("traffic_cone_sleeve", cone_body(True))
    save("traffic_cone_base", noisy((30, 30, 30), 16, 3, 2))
    save("bollard", bollard_steel(3))
    save("lit_bollard_shell", noisy(WHITE, 16, 3, 5))
    save("lit_bollard_keep_left", lit_sign("left"))
    save("lit_bollard_keep_right", lit_sign("right"))
    save("lit_bollard_back", lit_back())
    save("litter_bin", bin_body())
    save("litter_bin_front", bin_front())
    save("bus_stop_flag_uk", flag("uk"))
    save("bus_stop_flag_us", flag("us"))
    images["lighting_column"] = Image.open(os.path.join(ASSETS, "stratos/textures/block/lighting_column.png")).convert("RGB")


def round_section(name, x1, y1, x2, y2, var, group, chamfer, faces=None, uv=None):
    """A round section as two crossing boxes, a square with its corners cut by `chamfer`: one long east-west, one long
    north-south, so each side's middle is the front of one of them."""
    return [Box(name + " (east-west)", [x1, y1, x1 + chamfer], [x2, y2, x2 - chamfer], var, group=group),
            Box(name + " (north-south)", [x1 + chamfer, y1, x1], [x2 - chamfer, y2, x2], var, faces=faces, uv=uv, group=group)]


def models():
    out = []
    cone = [Box("base", [1, 0, 1], [15, 1.5, 15], "base", group="base")]
    tiers = [(3.5, 1.5, 4.5, "body"), (4.5, 4.5, 7.5, "sleeve"), (5.5, 7.5, 10, "body"), (6.3, 10, 11.5, "sleeve"), (7, 11.5, 12.5, "body")]
    for n, (inset, y1, y2, var) in enumerate(tiers):
        cone.append(Box(f"tier {n + 1}", [inset, y1, inset], [16 - inset, y2, 16 - inset], var, group="cone"))
    out.append(Model("traffic_cone", {"body": "traffic_cone", "sleeve": "traffic_cone_sleeve", "base": "traffic_cone_base"}, cone,
                     particle="traffic_cone"))

    bollard = round_section("tube", 6, 0, 10, 14, "steel", "tube", 0.75) + [
        Box("cap", [6.5, 14, 6.5], [9.5, 15, 9.5], "steel", group="cap", uv={f: [0, 15, 16, 16] for f in ("north", "east", "south", "west", "up")}),
    ]
    out.append(Model("bollard", {"steel": "bollard"}, bollard, particle="bollard"))

    for keep in ("left", "right"):
        lit = [
            Box("base", [3.5, 0, 4], [12.5, 1.5, 12], "shell", group="shell"),
            Box("body", [4, 1.5, 5], [12, 18.5, 11], "shell", faces={"north": None, "south": "back"}, uv={"south": FULL}, group="shell"),
            Box("cap", [4.5, 18.5, 5.5], [11.5, 19, 10.5], "shell", group="shell"),
            Box("sign", [4.25, 6, 4.9], [11.75, 17.5, 5], "sign", faces={f: ("sign" if f == "north" else "shell") for f in
                                                                        ("north", "east", "south", "west", "up", "down")},
                uv={"north": FULL}, group="sign", shade=False),
            Box("front", [4, 1.5, 5], [12, 6, 5.01], "shell", faces={f: ("shell" if f == "north" else None) for f in
                                                                ("north", "east", "south", "west", "up", "down")}, group="shell"),
            Box("front top", [4, 17.5, 5], [12, 18.5, 5.01], "shell", faces={f: ("shell" if f == "north" else None) for f in
                                                                          ("north", "east", "south", "west", "up", "down")}, group="shell"),
        ]
        out.append(Model(f"lit_bollard_keep_{keep}", {"shell": "lit_bollard_shell", "sign": f"lit_bollard_keep_{keep}", "back": "lit_bollard_back"},
                         lit, particle="lit_bollard_shell"))

    bin_boxes = round_section("body", 4, 0, 12, 14, "body", "body", 1.25, faces={"north": "front"}, uv={"north": FULL}) + [
        Box("hood", [3.5, 14, 3.5], [12.5, 15.5, 12.5], "body", group="hood", uv={f: [0, 0, 16, 1.5] for f in ("north", "east", "south", "west")}),
        Box("lid", [5, 15.5, 5], [11, 16, 11], "body", group="hood", uv={"up": [0, 8, 6, 14]}),
    ]
    out.append(Model("litter_bin", {"body": "litter_bin", "front": "litter_bin_front"}, bin_boxes, particle="litter_bin"))

    pole = {"pole": "lighting_column"}
    out.append(Model("bus_stop_flag_lower", pole, [Box("pole", [7, 0, 7], [9, 16, 9], "pole", group="pole")], particle="lighting_column"))
    for region in ("uk", "us"):
        upper = [
            Box("pole", [7, 0, 7], [9, 15, 9], "pole", group="pole"),
            Box("cap", [6.75, 15, 6.75], [9.25, 15.5, 9.25], "pole", group="pole"),
            Box("flag", [8.5, 2, 7.6], [15.5, 15, 8.4], "flag", faces={f: ("flag" if f in ("north", "south") else "edge") for f in
                                                                    ("north", "east", "south", "west", "up", "down")},
                uv={"north": FLAG_UV, "south": FLAG_UV}, group="flag"),
            Box("clamp top", [7.5, 13, 6.8], [9, 14, 9.2], "pole", group="flag"),
            Box("clamp bottom", [7.5, 3, 6.8], [9, 4, 9.2], "pole", group="flag"),
        ]
        out.append(Model(f"bus_stop_flag_{region}", {"pole": "lighting_column", "flag": f"bus_stop_flag_{region}", "edge": "lighting_column"},
                         upper, particle="lighting_column"))
    return out


def sunk(model):
    """`model` SINK sixteenths lower, for the `sunk` state."""
    lowered = copy.deepcopy(model)
    lowered.name = model.name + "_sunk"
    for box in lowered.boxes:
        box.frm[1] -= SINK
        box.to[1] -= SINK
        if box.rotation:
            box.rotation = dict(box.rotation, origin=[box.rotation["origin"][0], box.rotation["origin"][1] - SINK, box.rotation["origin"][2]])
    return lowered


def sinking(name, y=0):
    """The variants of a model by `sunk`."""
    return {"sunk=false": (name, y), "sunk=true": (name + "_sunk", y)}


def states():
    blockstate("traffic_cone", sinking("traffic_cone"))
    blockstate("bollard", sinking("bollard"))
    blockstate("lit_bollard", {f"facing={f},keep={k},{s}": m for f, y in FACING_Y.items() for k in ("left", "right")
                               for s, m in sinking(f"lit_bollard_keep_{k}", y).items()})
    blockstate("litter_bin", {f"facing={f},{s}": m for f, y in FACING_Y.items() for s, m in sinking("litter_bin", y).items()})
    variants = {}
    for f, y in FACING_Y.items():
        for region in ("uk", "us"):
            for s, m in sinking("bus_stop_flag_lower", y).items():
                variants[f"facing={f},half=lower,region={region},{s}"] = m
            for s, m in sinking(f"bus_stop_flag_{region}", y).items():
                variants[f"facing={f},half=upper,region={region},{s}"] = m
    blockstate("bus_stop_flag", variants)


ITEMS = {"traffic_cone": "traffic_cone", "bollard": "bollard", "lit_bollard": "lit_bollard_keep_left", "litter_bin": "litter_bin",
         "bus_stop_flag": "bus_stop_flag_uk"}


def main():
    textures()
    for model in models():
        model.write(images)
        sunk(model).write(images)
    states()
    for name, model in ITEMS.items():
        item(name, model)
        loot(name)
    # Steel ones want a pickaxe, as the lighting columns do; plastic ones (cone, lit bollard) come away by hand.
    add_to_tag(os.path.join(ROOT, "fabric/src/main/resources/data/minecraft/tags/blocks/mineable/pickaxe.json"),
               ["stratos:bollard", "stratos:litter_bin", "stratos:bus_stop_flag"])


if __name__ == "__main__":
    main()
