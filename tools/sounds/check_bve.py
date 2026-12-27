"""Check the event names BveConfigFile derives for bundled vehicle recordings."""
import json
import re
from pathlib import Path


def main():
    assets = Path(__file__).resolve().parents[2] / "fabric/src/main/resources/assets/mtr"
    events = json.loads((assets / "sounds.json").read_text(encoding="utf-8"))
    missing = set()
    checked = set()
    for config in (assets / "sounds").glob("*/sound.cfg"):
        for line in config.read_text(encoding="utf-8-sig").splitlines():
            if line.lstrip().startswith(("#", ";")):
                continue
            value = line.partition("=")[2].lower().replace("\\", "/")
            value = re.sub(r"\s", "", value).rsplit("/", 1)[-1]
            if not value.endswith(".wav"):
                continue
            clip = value.removesuffix(".wav")
            # A config may contain optional channels with no bundled recording.
            if not (config.parent / (clip + ".ogg")).is_file():
                continue
            event = f"{config.parent.name}_{clip}"
            checked.add(event)
            # Identical recordings may live in a different train's folder.
            entries = events.get(event, {}).get("sounds", [])
            names = [entry if isinstance(entry, str) else entry["name"] for entry in entries]
            if not any(name.startswith("mtr:") and (assets / "sounds" / (name[4:] + ".ogg")).is_file()
                       for name in names):
                missing.add(event)
    if not checked:
        raise SystemExit("No bundled BVE recordings found")
    if missing:
        raise SystemExit("Missing BVE events: " + ", ".join(sorted(missing)))
    print(f"{len(checked)} bundled BVE sound events resolved")


if __name__ == "__main__":
    main()
