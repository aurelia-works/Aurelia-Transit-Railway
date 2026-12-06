# Station letters (brief 5): proof renders

- `glyphs.png`, `glyphs-angle.png`: all 40 `station_letter` models (A to Z, 0 to 9, apostrophe, dash, full stop,
  ampersand) on a wall, drawn by `tools/blocks/render.py` from the generated block models, straight on and from the side to
  show the 2-pixel relief.
- `front-before.png`, `front-after.png`: the street front of `2 tracks side platforms, 64 long, station building, called
  "Kings Cross"`, from the Station Studio schematic export (every block state as the game would get it). Before is the same
  description with `no name letters`, which is what master generates. Walls and roofs are drawn flat brown and windows flat
  grey because the renderer can't read vanilla cube parents; the dark band over the canopy is the existing
  `station_lettering`, whose text the game draws.
- `front-punctuation.png`: `... victorian, called "St. Pancras & Euston"`: the full stop, the ampersand and the gaps.
- `front-terminus.png`: `4 tracks terminus, 96 long, station building, called "Leeds"`: the letters on the head building.
