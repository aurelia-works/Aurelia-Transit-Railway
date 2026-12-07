# Voice packs

A voice pack is ordinary resource-pack data. It ships no Java code and no real announcer recordings; the built-in
pack and any pack you add contain only sounds you have the right to distribute.

## Where a pack goes

Put one or more JSON files in a resource pack at:

```
assets/<namespace>/aurelia_voice/<name>.json
```

Every JSON file is one pack. Packs load with the resource pack and reload on `F3+T`. At most 32 packs and 4096
fragments per pack are read.

## Format

```json
{
  "priority": 10,
  "fragments": {
    "phrase.calling_at": "my_pack:voice.calling_at",
    "number.3": { "sound": "my_pack:voice.three", "duration_ms": 600 },
    "station.central_station": "my_pack:voice.central"
  }
}
```

- `priority` is optional; higher wins. Ties are ordered by pack id.
- `style` is optional: `uk`, `eu` or `us`. A pack with a style speaks only for on-train announcements and "doors
  closing" of lines in that line style; a pack without one speaks for everything. Platform speakers never use a styled
  pack.
- A fragment value is either a sound-event id or an object with `sound` and optional `duration_ms`.
- `duration_ms` is how long the next fragment waits. It defaults to 900 ms and is clamped to 50–15000 ms.
- A malformed fragment is skipped, not fatal.
- A missing fragment is skipped. If the system voice is available, the full sentence is spoken instead; otherwise the
  text still appears on screen.

## Keys

Keys are lower-case, accents removed, and punctuation becomes `_`:

- `phrase.<name>`: fixed wording, for example `phrase.calling_at`, `phrase.mind_the_gap`. On-train announcements add
  `phrase.next_station_is`, `phrase.arriving_at`, `phrase.change_here_for`, `phrase.this_train_continues_as`,
  `phrase.to`, and `phrase.this_is_the_last_stop`.
  The warning for a train passing without stopping adds `phrase.fast_train_approaching_platform`,
  `phrase.does_not_stop_here` and `phrase.is_not_scheduled_to_stop` (`AnnouncementText.PassingPhrase`). The built-in
  voice has no clips for these yet, so without a pack that has them the system voice reads the sentence.
- `number.<0-99>`: spoken numbers.
- `station.<name>`: a station name, for example `station.central_station`.
- `route.<name>`: a route name.
- `platform.<name>`: a platform that is not a plain number.
- `chime.info`, `chime.alert`, `chime.delay`: the three chimes.

The English wording and the complete key list live in `AnnouncementText.Phrase` and `FragmentKeys`. A pack may cover
only station names, only numbers, or the whole sentence; it layers over the built-in chimes.

## Recorded phrases per line style

The jar ships the on-train phrases and "doors closing" once per line style, in the Kokoro voices the Sound tab can
download: Isabella for UK lines, Lewis for NL/EU lines and Michael for US lines. They are
`aurelia_voice/builtin_<style>.json` (priority -90, above the unstyled built-in pack) with the clips in
`sounds/voice/<style>/phrase_<name>.ogg`. They were made ahead of time with `tools/voice/make_announcer_clips.py`
(sherpa-onnx 1.13.8 and the Kokoro model pinned in `VoiceCatalog`); nothing is generated in game.

A station or line name has no clip. In a sentence that needs one, ATR's own voice says the whole sentence in the
style's voice when the player has downloaded it, so it stays one speaker; otherwise the recorded phrases play and the
computer's voice says just the names in between. "Recorded phrases" on the Panel's Sound tab switches this off.

A real recording can replace a clip under the same file name in a resource pack. If its length differs, also ship a
`builtin_<style>.json` with its `duration_ms`, or a higher-priority pack with the same `style`.

## Compatibility

- Packs are additive. Two packs can cover different fragments.
- Sound ids are namespaced; do not use another pack's namespace.
- The built-in ATA pack is at
  `assets/aurelia_transit_architecture/aurelia_voice/builtin.json`.
- Do not ship copyrighted station or announcer audio. Use your own recordings, generated speech, or silence.
