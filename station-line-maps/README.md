# Station line maps (brief 4): proof renders

- `face-*.png`: what each sign's face draws, from `LineSignFaces` run outside the game on sample Elizabeth and Central line
  data (Farringdon eastbound). The layout code is the mod's; the font is a desktop stand-in for Minecraft's, so text widths
  are close, not exact.
- `blocks.png`: the four block models in `tools/blocks/render.py`, hung on drop rods (line strip, next-stations sign,
  next-train display) and on a wall (network map board).
- `station-*.png`: cut-aways of generated stations, every block state from the Station Studio schematic export. Walls,
  roofs and beams are drawn as flat brown, floors as flat grey; other fittings are left out.
- `plan-*.png`: walk-level plans from the planner: line strips purple, network map blue, gates green.
  `plan-side-platforms-switches-off.png` is the same station with "no line diagrams, no network map", which is what master
  generates.
