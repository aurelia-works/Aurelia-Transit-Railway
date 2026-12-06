# Credits

Code and designs ATR ports from other open-source mods, with their licences. `NOTICE.md` covers MTR, Stratos and the
fonts; this file covers the smaller ports. Each ported file also names its source in its header.

## Alphaes Letters

The station letter (`aurelia_transit_architecture:station_letter`) takes its glyphs from Alphaes Letters
(`Ortodontalio/alphaes-letters`, mod id `alphaesletters`): the 26 letters, the figures 1 to 9, the apostrophe and the dash
are its letter models' pixel grids, read off and turned to read from the front. The figure 0, the full stop and the
ampersand, the models' materials and the block are ATR's own. Files: `tools/blocks/station_letters.py` (the glyphs and
the model generator), the `station_letter_*` models and `.bbmodel` sources it writes, `block/StationLetterBlock.java` and
`station/LetterGlyphs.java` under `fabric/src/main/java/com/aureliatransit/architecture/`.

Alphaes Letters is licensed under the Apache License, Version 2.0 (https://www.apache.org/licenses/LICENSE-2.0). Its
NOTICE file reads:

```
Copyright 2022, Ortodontalio

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

   http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```
