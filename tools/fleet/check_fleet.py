"""Checks the base fleet's vehicle models against the files that use them. Reads only; changes nothing.

Every vehicle in fabric/src/main/vehicle_templates names a Blockbench model, a texture, a part file (properties/vehicle) and a
position file (properties/definition). The game joins them by name at load time and says nothing when a name doesn't match: a
part file name with no group in the model draws nothing, a position name that isn't in the position file places nothing, and two
top-level groups with the same name keep only the last one. This script finds those silent misses.

Run from the repository root:  python3 tools/fleet/check_fleet.py [--report out.md]
Exit code 1 when a defect is found (the "Defects" section), 0 otherwise. Notes are listed but never fail the run.
"""
import argparse
import collections
import difflib
import glob
import json
import os
import struct
import sys

ROOT = "fabric/src/main"
ASSETS = ROOT + "/resources/assets"


def resource_path(resource, default_ext=None):
    """mtr:models/vehicle/x.bbmodel -> fabric/src/main/resources/assets/mtr/models/vehicle/x.bbmodel"""
    namespace, path = resource.split(":", 1) if ":" in resource else ("mtr", resource)
    if default_ext and not os.path.splitext(path)[1]:
        path += "." + default_ext
    return f"{ASSETS}/{namespace}/{path}"


def png_size(path):
    with open(path, "rb") as f:
        head = f.read(24)
    return struct.unpack(">II", head[16:24])


def top_level_names(model):
    """Names of the groups at the top of the outliner. A Blockbench 5 file keeps the names in its group list instead."""
    by_uuid = {g["uuid"]: g["name"] for g in model.get("groups", [])}
    return [o.get("name", by_uuid.get(o.get("uuid"))) for o in model["outliner"] if isinstance(o, dict)]


def part_names(model):
    """The names the game can look a part up by: top-level groups, and every group in a Blockbench 5 file."""
    return top_level_names(model) + [g["name"] for g in model.get("groups", [])]


def grouped_element_ids(model):
    found = set()

    def walk(node):
        for child in node.get("children", []):
            if isinstance(child, str):
                found.add(child)
            else:
                walk(child)

    for o in model["outliner"]:
        if isinstance(o, dict):
            walk(o)
        else:
            found.add(o)  # a loose element at the top of the outliner belongs to no named part
    for g in model.get("groups", []):
        walk(g)
    return found


def expand_templates():
    """The vehicles the build makes from each template: one copy per variation, with every @key@ replaced (BuildTools)."""
    for template in sorted(glob.glob(ROOT + "/vehicle_templates/*.json")):
        with open(template, encoding="utf-8") as f:
            data = json.load(f)
        replacements = data.get("replacements", {})
        count = len(next(iter(replacements.values()), [None]))
        for vehicle in data.get("vehicles", []):
            for i in range(count):
                text = json.dumps(vehicle)
                for key, values in replacements.items():
                    text = text.replace(f"@{key}@", str(values[i]))
                yield json.loads(text)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--report", help="also write the result as Markdown to this file")
    args = parser.parse_args()

    defects = []
    notes = []
    cache = {}

    def load(path):
        if path not in cache:
            with open(path, encoding="utf-8") as f:
                cache[path] = json.load(f)
        return cache[path]

    missing_names = collections.defaultdict(set)  # model path -> (part file, name) pairs with no group in the model
    used_names = collections.defaultdict(set)  # model path -> part names any part file asks for
    door_types = collections.defaultdict(set)  # vehicle family -> door animation types
    combos = set()
    vehicles = 0

    for vehicle in expand_templates():
        vehicles += 1
        family = next((t[7:] for t in vehicle.get("tags", []) if t.startswith("family:")), vehicle["id"])
        for slot in ("models", "bogie1Models", "bogie2Models"):
            for ref in vehicle.get(slot, []):
                if not ref.get("modelResource", "").endswith(".bbmodel"):
                    continue  # OBJ models (the aircraft) are not checked here
                key = tuple(ref.get(k, "") for k in ("modelResource", "textureResource", "modelPropertiesResource", "positionDefinitionsResource"))
                first_time = key not in combos
                combos.add(key)
                paths = [resource_path(r, "json") if r else "" for r in key]
                # vanilla textures (minecraft:) come from the game, not this repository
                missing = [r for r, p in zip(key, paths) if not r.startswith("minecraft:") and (not p or not os.path.exists(p))]
                if missing:
                    if first_time:
                        defects.append(f"{vehicle['id']}: missing file {', '.join(missing)}")
                    continue
                model_path, texture_path, properties_path, definition_path = paths
                model = load(model_path)
                names = set(part_names(model))
                definitions = {d["name"] for d in load(definition_path).get("positionDefinitions", [])}
                for part in load(properties_path).get("parts", []):
                    used_names[model_path].update(part.get("names", []))
                    if part.get("doorZMultiplier", 0) or part.get("doorXMultiplier", 0):
                        door_types[family].add(part.get("doorAnimationType", "STANDARD"))
                    if not first_time:
                        continue
                    short = os.path.basename(properties_path)
                    for name in part.get("names", []):
                        if name not in names:
                            missing_names[model_path].add((short, name))
                    for definition in part.get("positionDefinitions", []):
                        if definition not in definitions:
                            notes.append(f"{short}: position `{definition}` is not in {os.path.basename(definition_path)}; the part is not placed there")
                if first_time:
                    width, height = png_size(texture_path) if os.path.exists(texture_path) else (None, None)
                    resolution = model.get("resolution", {})
                    # a texture at a whole multiple of the model's size is fine (a 4x sheet); anything else stretches the UVs
                    rw, rh = resolution.get("width"), resolution.get("height")
                    if width and rw and rh and (width % rw or height % rh or width // rw != height // rh):
                        defects.append(f"{os.path.basename(model_path)} expects a {resolution.get('width')}x{resolution.get('height')} texture; "
                                     f"{os.path.basename(texture_path)} is {width}x{height}")

    models = sorted(glob.glob(ASSETS + "/mtr/models/vehicle/*.bbmodel"))
    for model_path in models:
        model = load(model_path)
        short = os.path.basename(model_path)
        top = top_level_names(model)
        for name, count in collections.Counter(top).items():
            if count > 1:
                defects.append(f"{short}: {count} top-level groups are named `{name}`; the game keeps only the last one")
        loose = [e for e in model["elements"] if e["uuid"] not in grouped_element_ids(model)]
        loose_top = [o for o in model["outliner"] if isinstance(o, str)]
        if loose or loose_top:
            defects.append(f"{short}: {len(loose) + len(loose_top)} element(s) sit outside every named group, so they never draw")
        if model_path in used_names:
            unused = [n for n in top if n not in used_names[model_path]]
            for part_file, name in sorted(missing_names[model_path]):
                # a name one or two letters off an unused group is a typo that hides that group's geometry
                close = difflib.get_close_matches(name, unused, n=1, cutoff=0.85)
                if close:
                    defects.append(f"{part_file}: part `{name}` has no group in {short}; the unused group `{close[0]}` is probably meant, and never draws")
                else:
                    notes.append(f"{part_file}: part `{name}` has no group in {short} (a leftover name; it draws nothing)")
            if unused:
                notes.append(f"{short}: {len(unused)} group(s) no part file uses: {', '.join(sorted(unused))}")
        elif not short.startswith(("door_overlay", "lift_")):
            notes.append(f"{short}: no vehicle template uses this model")
        if short.startswith("bogie_"):
            # a bogie is drawn twice, once mirrored, so a half bogie on one side of x 0 is normal; along the car it must be centred
            xs = [c for e in model["elements"] for c in (e["from"][0], e["to"][0])]
            zs = [c for e in model["elements"] for c in (e["from"][2], e["to"][2])]
            cz = (min(zs) + max(zs)) / 2
            if abs(cz) > 0.5 or (min(xs) < 0 < max(xs) and abs(min(xs) + max(xs)) > 1):
                defects.append(f"{short}: the bogie is off its pivot (x {min(xs):g} to {max(xs):g}, z {min(zs):g} to {max(zs):g})")

    for family, types in sorted(door_types.items()):
        if len(types) > 1:
            notes.append(f"{family}: doors use {len(types)} animation types across its cars ({', '.join(sorted(types))})")

    defects = list(dict.fromkeys(defects))
    notes = list(dict.fromkeys(notes))
    lines = [
        "# Base fleet check",
        "",
        f"{vehicles} vehicles, {len(combos)} model, texture and part file combinations, {len(models)} vehicle models.",
        "",
        f"## Defects ({len(defects)})",
        "",
        *(f"- {d}" for d in defects or ["None."]),
        "",
        f"## Notes ({len(notes)})",
        "",
        *(f"- {n}" for n in notes or ["None."]),
        "",
    ]
    text = "\n".join(lines)
    print(text)
    if args.report:
        with open(args.report, "w", encoding="utf-8") as f:
            f.write(text)
    return 1 if defects else 0


if __name__ == "__main__":
    sys.exit(main())
