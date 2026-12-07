#!/usr/bin/env python3
"""A small software renderer for ATR's block models, for before and after shots where the game can't run.

It reads blockstates (variants only), block models (parents, texture variables, elements with face UVs and element
rotations) and textures from the mod's assets, the way Minecraft does, and draws them with a z-buffer and Minecraft's
face shading. Blocks from other mods or vanilla are flat colours.

    python3 tools/blocks/render.py scene.txt out.png [--yaw 35 --pitch 32 --distance 30 --at x,y,z]

`scene.txt` holds one block per line: `x y z namespace:block[prop=value,...]`.
"""
import argparse
import json
import math
import os
import re

import numpy as np
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
ASSETS = os.path.join(ROOT, "fabric/src/main/resources/assets")
SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "east": 0.6, "west": 0.6}
# Painted asphalt: the game draws the paint with its own renderer, so it is drawn here as the asphalt under it.
PAINTED = {"stratos:white_line", "stratos:yellow_line", "stratos:double_yellow_line"}
FLAT = {"minecraft:stone": (125, 125, 125), "minecraft:grass_block": (95, 140, 60), "minecraft:dirt": (134, 96, 67)}


def corners(face, f, t):
    """The face's corners in UV order: top left, top right, bottom right, bottom left, as seen from outside."""
    x1, y1, z1 = f
    x2, y2, z2 = t
    return {
        "north": [(x2, y2, z1), (x1, y2, z1), (x1, y1, z1), (x2, y1, z1)],
        "south": [(x1, y2, z2), (x2, y2, z2), (x2, y1, z2), (x1, y1, z2)],
        "east": [(x2, y2, z2), (x2, y2, z1), (x2, y1, z1), (x2, y1, z2)],
        "west": [(x1, y2, z1), (x1, y2, z2), (x1, y1, z2), (x1, y1, z1)],
        "up": [(x1, y2, z1), (x2, y2, z1), (x2, y2, z2), (x1, y2, z2)],
        "down": [(x1, y1, z2), (x2, y1, z2), (x2, y1, z1), (x1, y1, z1)],
    }[face]


AUTO = {
    "north": lambda f, t: [16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]],
    "south": lambda f, t: [f[0], 16 - t[1], t[0], 16 - f[1]],
    "east": lambda f, t: [16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]],
    "west": lambda f, t: [f[2], 16 - t[1], t[2], 16 - f[1]],
    "up": lambda f, t: [f[0], f[2], t[0], t[2]],
    "down": lambda f, t: [f[0], 16 - t[2], t[0], 16 - f[2]],
}


class Assets:
    def __init__(self):
        self.models = {}
        self.textures = {}
        self.states = {}

    def path(self, ref, kind, ext):
        ns, _, rest = ref.partition(":") if ":" in ref else ("minecraft", "", ref)
        return os.path.join(ASSETS, ns, kind, rest + ext)

    def model(self, ref):
        if ref not in self.models:
            path = self.path(ref, "models", ".json")
            if not os.path.exists(path):
                self.models[ref] = None
                return None
            with open(path, encoding="utf-8") as source:
                data = json.load(source)
            parent = self.model(data["parent"]) if "parent" in data else None
            textures = dict(parent["textures"]) if parent else {}
            textures.update(data.get("textures", {}))
            elements = data.get("elements", parent["elements"] if parent else [])
            self.models[ref] = {"textures": textures, "elements": elements}
        return self.models[ref]

    def texture(self, ref):
        if ref not in self.textures:
            path = self.path(ref, "textures", ".png")
            image = Image.open(path).convert("RGB") if os.path.exists(path) else Image.new("RGB", (16, 16), (255, 0, 255))
            if image.height > image.width:
                image = image.crop((0, 0, image.width, image.width))  # an animation's first frame
            self.textures[ref] = np.asarray(image, dtype=np.float32) / 255.0
        return self.textures[ref]

    def variant(self, state):
        name, _, props = state.partition("[")
        props = props.rstrip("]")
        if name not in self.states:
            path = self.path(name, "blockstates", ".json")
            self.states[name] = json.load(open(path, encoding="utf-8")) if os.path.exists(path) else None
        data = self.states[name]
        if data is None or "variants" not in data:
            return None
        have = dict(p.split("=") for p in props.split(",") if p)
        for key, entry in data["variants"].items():
            want = dict(p.split("=") for p in key.split(",") if p)
            if all(have.get(k) == v for k, v in want.items()):
                return entry[0] if isinstance(entry, list) else entry
        return None


def resolve(textures, var):
    seen = 0
    while var.startswith("#") and seen < 8:
        var = textures.get(var[1:], "missing")
        seen += 1
    return var


def rotate_y(p, angle):
    """Minecraft's blockstate y rotation: clockwise seen from above, about the block's centre."""
    x, y, z = p[0] - 8, p[1], p[2] - 8
    for _ in range((angle // 90) % 4):
        x, z = -z, x
    return (x + 8, y, z + 8)


def rotate_element(p, rotation):
    if not rotation:
        return p
    o = rotation.get("origin", [8, 8, 8])
    a = math.radians(rotation["angle"])
    c, s = math.cos(a), math.sin(a)
    x, y, z = p[0] - o[0], p[1] - o[1], p[2] - o[2]
    axis = rotation["axis"]
    if axis == "y":
        x, z = x * c + z * s, -x * s + z * c
    elif axis == "x":
        y, z = y * c - z * s, y * s + z * c
    else:
        x, y = x * c - y * s, x * s + y * c
    return (x + o[0], y + o[1], z + o[2])


def quads(assets, blocks):
    """Every visible face as (corners in world units, uv, texture array, shade), or a flat colour."""
    solid = {(x, y, z) for x, y, z, s in blocks if s in FLAT or s.split("[")[0] in FLAT}
    out = []
    for x, y, z, state in blocks:
        if state.startswith("minecraft:air"):
            continue
        if state.split("[")[0] in PAINTED:
            state = "stratos:asphalt[" + ",".join(p for p in state.split("[")[1].rstrip("]").split(",") if p.startswith("layers=")) + "]"
        base = state.split("[")[0]
        if base in FLAT:
            colour = np.array(FLAT[base], dtype=np.float32) / 255.0
            for face, d in (("up", (0, 1, 0)), ("down", (0, -1, 0)), ("north", (0, 0, -1)), ("south", (0, 0, 1)), ("east", (1, 0, 0)), ("west", (-1, 0, 0))):
                if (x + d[0], y + d[1], z + d[2]) in solid:
                    continue
                pts = [(x + a / 16, y + b / 16, z + c / 16) for a, b, c in corners(face, (0, 0, 0), (16, 16, 16))]
                out.append((pts, None, colour, SHADE[face]))
            continue
        entry = assets.variant(state)
        if entry is None:
            continue
        model = assets.model(entry["model"])
        if model is None:
            continue
        angle = entry.get("y", 0)
        for element in model["elements"]:
            f, t = element["from"], element["to"]
            for face, spec in element["faces"].items():
                tex = assets.texture(resolve(model["textures"], spec["texture"]))
                uv = spec.get("uv") or AUTO[face](f, t)
                pts = []
                for p in corners(face, f, t):
                    p = rotate_y(rotate_element(p, element.get("rotation")), angle)
                    pts.append((x + p[0] / 16, y + p[1] / 16, z + p[2] / 16))
                normal = np.cross(np.subtract(pts[1], pts[0]), np.subtract(pts[3], pts[0]))
                shade = 1.0 if element.get("shade") is False else face_shade(normal)
                out.append((pts, uv, tex, shade))
    return out


def face_shade(n):
    n = np.asarray(n, dtype=np.float64)
    length = np.linalg.norm(n)
    if length == 0:
        return 1.0
    n = n / length
    # Minecraft's diffuse: up 1.0, down 0.5, z sides 0.8, x sides 0.6
    return float(min(1.0, n[0] ** 2 * 0.6 + n[2] ** 2 * 0.8 + (n[1] ** 2) * (1.0 if n[1] > 0 else 0.5)))


def render(blocks, size=(1280, 800), yaw=35, pitch=32, distance=30, at=None, fov=40, sky=(196, 214, 232), supersample=2):
    assets = Assets()
    faces = quads(assets, blocks)
    w, h = size[0] * supersample, size[1] * supersample
    if at is None:
        pts = np.array([p for f in faces for p in f[0]])
        at = (pts.min(axis=0) + pts.max(axis=0)) / 2
    at = np.asarray(at, dtype=np.float64)
    yr, pr = math.radians(yaw), math.radians(pitch)
    forward = np.array([math.sin(yr) * math.cos(pr), -math.sin(pr), -math.cos(yr) * math.cos(pr)])
    eye = at - forward * distance
    right = np.cross(forward, [0, 1, 0])
    right /= np.linalg.norm(right)
    up = np.cross(right, forward)
    focal = (h / 2) / math.tan(math.radians(fov) / 2)

    colour = np.empty((h, w, 3), dtype=np.float32)
    colour[:] = np.array(sky, dtype=np.float32) / 255.0
    depth = np.full((h, w), np.inf, dtype=np.float32)

    def project(p):
        d = np.asarray(p) - eye
        cz = d @ forward
        return np.array([w / 2 + (d @ right) * focal / cz, h / 2 - (d @ up) * focal / cz, cz])

    for pts, uv, tex, shade in faces:
        proj = [project(p) for p in pts]
        if min(p[2] for p in proj) <= 0.05:
            continue
        uvs = None if uv is None else [(uv[0], uv[1]), (uv[2], uv[1]), (uv[2], uv[3]), (uv[0], uv[3])]
        for tri in ((0, 1, 2), (0, 2, 3)):
            a, b, c = (proj[i] for i in tri)
            area = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1])
            if area <= 0:  # back face: a face seen from outside runs clockwise on screen (y down)
                continue
            x0, x1 = int(max(0, math.floor(min(a[0], b[0], c[0])))), int(min(w - 1, math.ceil(max(a[0], b[0], c[0]))))
            y0, y1 = int(max(0, math.floor(min(a[1], b[1], c[1])))), int(min(h - 1, math.ceil(max(a[1], b[1], c[1]))))
            if x0 > x1 or y0 > y1:
                continue
            gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
            w0 = ((b[0] - gx) * (c[1] - gy) - (c[0] - gx) * (b[1] - gy)) / area
            w1 = ((c[0] - gx) * (a[1] - gy) - (a[0] - gx) * (c[1] - gy)) / area
            w2 = 1 - w0 - w1
            inside = (w0 >= -1e-6) & (w1 >= -1e-6) & (w2 >= -1e-6)
            if not inside.any():
                continue
            iz = w0 / a[2] + w1 / b[2] + w2 / c[2]  # perspective-correct
            z = 1 / np.where(inside, iz, 1e-9)
            region = depth[y0:y1 + 1, x0:x1 + 1]
            visible = inside & (z < region - 1e-4)
            if not visible.any():
                continue
            if uvs is None:
                pixel = np.broadcast_to(tex * shade, visible.shape + (3,))
            else:
                ua, ub, uc = (uvs[i] for i in tri)
                u = (w0 * ua[0] / a[2] + w1 * ub[0] / b[2] + w2 * uc[0] / c[2]) * z
                v = (w0 * ua[1] / a[2] + w1 * ub[1] / b[2] + w2 * uc[1] / c[2]) * z
                th, tw = tex.shape[:2]
                tx = np.clip((u / 16 * tw).astype(np.int32), 0, tw - 1)
                ty = np.clip((v / 16 * th).astype(np.int32), 0, th - 1)
                pixel = tex[ty, tx] * shade
            region[visible] = z[visible]
            colour[y0:y1 + 1, x0:x1 + 1][visible] = pixel[visible]
    image = Image.fromarray((np.clip(colour, 0, 1) * 255).astype(np.uint8))
    return image.resize(size, Image.LANCZOS)


def read_scene(path):
    blocks = []
    with open(path, encoding="utf-8") as source:
        for line in source:
            parts = line.split(maxsplit=3)
            if len(parts) == 4:
                blocks.append((int(parts[0]), int(parts[1]), int(parts[2]), parts[3].strip()))
    return blocks


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("scene")
    parser.add_argument("out")
    parser.add_argument("--yaw", type=float, default=35)
    parser.add_argument("--pitch", type=float, default=32)
    parser.add_argument("--distance", type=float, default=30)
    parser.add_argument("--fov", type=float, default=40)
    parser.add_argument("--at")
    parser.add_argument("--size", default="1280x800")
    parser.add_argument("--clip", help="x1,z1,x2,z2: only blocks inside")
    args = parser.parse_args()
    blocks = read_scene(args.scene)
    if args.clip:
        x1, z1, x2, z2 = map(int, args.clip.split(","))
        blocks = [b for b in blocks if x1 <= b[0] <= x2 and z1 <= b[2] <= z2]
    at = tuple(map(float, args.at.split(","))) if args.at else None
    size = tuple(map(int, re.split("x", args.size)))
    render(blocks, size, args.yaw, args.pitch, args.distance, at, args.fov).save(args.out)


if __name__ == "__main__":
    main()
