#!/usr/bin/env python3
"""Block models for ATR's own blocks, written as Blockbench sources and Minecraft JSON from one description.

Each model is a list of named cuboids in sixteenths, drawn facing north (its front is the north face), with a texture
variable on each face. `Model.write` writes:

- the Minecraft block model (`assets/<ns>/models/block/<name>.json`), whose texture variables name the textures;
- the Blockbench source (`tools/blockbench/<ns>/<name>.bbmodel`, java_block format, textures embedded), whose groups
  match the cuboids' groups, so the model can be opened, changed and exported again from Blockbench.

A variant that only swaps textures (a lit lens, a letter) is a child model with `parent` and its own textures, written as
JSON only: open its parent's .bbmodel to change its shape.
"""
import base64
import io
import json
import os
import uuid

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
ASSETS = os.path.join(ROOT, "fabric/src/main/resources/assets")
SOURCES = os.path.join(ROOT, "tools/blockbench")
FACES = ("north", "east", "south", "west", "up", "down")


def auto_uv(face, frm, to):
    """Minecraft's own UV for a face of a cuboid: where the face lies in its block, as Blockbench's auto UV gives it."""
    x1, y1, z1 = frm
    x2, y2, z2 = to
    return {
        "north": [16 - x2, 16 - y2, 16 - x1, 16 - y1],
        "south": [x1, 16 - y2, x2, 16 - y1],
        "east": [16 - z2, 16 - y2, 16 - z1, 16 - y1],
        "west": [z1, 16 - y2, z2, 16 - y1],
        "up": [x1, z1, x2, z2],
        "down": [x1, 16 - z2, x2, 16 - z1],
    }[face]


def clamp_uv(uv):
    return [round(min(16.0, max(0.0, v)), 4) for v in uv]


class Box:
    def __init__(self, name, frm, to, texture, faces=None, uv=None, group="model", rotation=None, shade=True):
        """`texture` is the variable for every face; `faces` maps a face to a variable (or None to leave it out);
        `uv` maps a face to its UV, else Minecraft's auto UV."""
        self.name = name
        self.frm = [float(v) for v in frm]
        self.to = [float(v) for v in to]
        self.faces = {}
        for face in FACES:
            var = texture if faces is None or face not in faces else faces[face]
            if var is None:
                continue
            face_uv = (uv or {}).get(face)
            self.faces[face] = (var, clamp_uv(face_uv if face_uv is not None else auto_uv(face, self.frm, self.to)))
        self.group = group
        self.rotation = rotation
        self.shade = shade


class Model:
    def __init__(self, name, textures, boxes, namespace="stratos", parent="block/block", particle=None, ambient=True, display=None):
        """`textures` maps each variable to a texture name in `<namespace>:block/`; its PNG is `images[name]`."""
        self.name = name
        self.textures = textures
        self.boxes = boxes
        self.namespace = namespace
        self.parent = parent
        self.particle = particle or next(iter(textures.values()))
        self.ambient = ambient
        self.display = display

    def json(self):
        model = {"parent": self.parent}
        if not self.ambient:
            model["ambientocclusion"] = False
        model["textures"] = {"particle": f"{self.namespace}:block/{self.particle}"}
        for var, tex in self.textures.items():
            model["textures"][var] = f"{self.namespace}:block/{tex}"
        if self.display:
            model["display"] = self.display
        elements = []
        for box in self.boxes:
            element = {"name": box.name, "from": box.frm, "to": box.to}
            if box.rotation:
                element["rotation"] = box.rotation
            if not box.shade:
                element["shade"] = False
            element["faces"] = {face: {"uv": uv, "texture": "#" + var} for face, (var, uv) in box.faces.items()}
            elements.append(element)
        model["elements"] = elements
        return model

    def bbmodel(self, images):
        ids = list(self.textures.keys())
        seed = uuid.uuid5(uuid.NAMESPACE_URL, "atr-blocks/" + self.namespace + "/" + self.name)
        textures = []
        for i, var in enumerate(ids):
            name = self.textures[var]
            image = images[name]
            buffer = io.BytesIO()
            image.save(buffer, "PNG")
            textures.append({
                "path": "", "name": name + ".png", "folder": "block", "namespace": self.namespace, "id": var,
                "width": image.width, "height": image.height, "uv_width": 16, "uv_height": 16, "particle": name == self.particle,
                "use_as_default": False, "layers_enabled": False, "sync_to_project": "", "render_mode": "default", "render_sides": "auto",
                "frame_time": 1, "frame_order_type": "loop", "frame_order": "", "frame_interpolate": False, "visible": True,
                "internal": True, "saved": True, "uuid": str(uuid.uuid5(seed, "texture/" + var)),
                "source": "data:image/png;base64," + base64.b64encode(buffer.getvalue()).decode("ascii"),
            })
        elements = []
        groups = {}
        for n, box in enumerate(self.boxes):
            element_id = str(uuid.uuid5(seed, f"element/{n}/{box.name}"))
            element = {
                "name": box.name, "box_uv": False, "rescale": False, "locked": False, "render_order": "default",
                "allow_mirror_modeling": True, "from": box.frm, "to": box.to, "autouv": 0, "color": n % 8,
                "origin": (box.rotation or {}).get("origin", [8, 8, 8]),
                "faces": {face: {"uv": box.faces[face][1], "texture": ids.index(box.faces[face][0])} if face in box.faces
                          else {"uv": [0, 0, 0, 0], "texture": None} for face in FACES},
                "type": "cube", "uuid": element_id,
            }
            if box.rotation:
                axis = box.rotation["axis"]
                element["rotation"] = [box.rotation["angle"] if axis == a else 0 for a in "xyz"]
            if not box.shade:
                element["shade"] = False
            elements.append(element)
            groups.setdefault(box.group, []).append(element_id)
        outliner = [{"name": group, "origin": [8, 8, 8], "color": 0, "uuid": str(uuid.uuid5(seed, "group/" + group)), "export": True,
                     "mirror_uv": False, "isOpen": True, "locked": False, "visibility": True, "autouv": 0, "children": children}
                    for group, children in groups.items()]
        return {
            "meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False},
            "name": self.name, "parent": self.parent, "ambientocclusion": self.ambient, "front_gui_light": False,
            "visible_box": [1, 1, 0], "variable_placeholders": "", "variable_placeholder_buttons": [], "timeline_setups": [],
            "unhandled_root_fields": {}, "resolution": {"width": 16, "height": 16},
            "elements": elements, "outliner": outliner, "textures": textures,
        }

    def write(self, images):
        write_json(os.path.join(ASSETS, self.namespace, "models/block", self.name + ".json"), self.json())
        write_json(os.path.join(SOURCES, self.namespace, self.name + ".bbmodel"), self.bbmodel(images), indent=None)


def child(name, parent, textures, namespace="stratos"):
    """A model that is `parent` with some of its textures swapped: JSON only."""
    write_json(os.path.join(ASSETS, namespace, "models/block", name + ".json"),
               {"parent": f"{namespace}:block/{parent}", "textures": {var: f"{namespace}:block/{tex}" for var, tex in textures.items()}})


def item(name, model, namespace="stratos"):
    write_json(os.path.join(ASSETS, namespace, "models/item", name + ".json"), {"parent": f"{namespace}:block/{model}"})


def blockstate(name, variants, namespace="stratos"):
    """`variants` maps a variant key ("facing=north,region=uk") to (model, y rotation)."""
    out = {}
    for key, (model, y) in variants.items():
        entry = {"model": f"{namespace}:block/{model}"}
        if y:
            entry["y"] = y
        out[key] = entry
    write_json(os.path.join(ASSETS, namespace, "blockstates", name + ".json"), {"variants": out})


FACING_Y = {"north": 0, "east": 90, "south": 180, "west": 270}


def loot(name, namespace="stratos"):
    write_json(os.path.join(ROOT, "fabric/src/main/resources/data", namespace, "loot_tables/blocks", name + ".json"), {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{namespace}:{name}"}],
                   "conditions": [{"condition": "minecraft:survives_explosion"}]}],
    })


def texture(name, image, namespace="stratos"):
    path = os.path.join(ASSETS, namespace, "textures/block", name + ".png")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    image.save(path, optimize=True)


def write_json(path, data, indent=2):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as out:
        json.dump(data, out, indent=indent, ensure_ascii=False)
        out.write("\n")


def add_to_tag(path, ids):
    """Adds `ids` to the block tag at `path` (e.g. mineable/pickaxe), keeping its order and what it has."""
    with open(path, encoding="utf-8") as source:
        raw = source.read()
    tag = json.loads(raw)
    for block_id in ids:
        if block_id not in tag["values"]:
            tag["values"].append(block_id)
    write_json(path, tag, indent="\t" if "\n\t" in raw else 2)
