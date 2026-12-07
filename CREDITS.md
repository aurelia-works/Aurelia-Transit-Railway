# Credits

Code and designs ATR ports from other open-source mods, with their licences. `NOTICE.md` covers MTR, Stratos and the
fonts; this file covers the smaller ports. Each ported file also names its source in its header.

## StationSticker (MTR add-on)

The line diagram, network map board, next stations sign and next train display (`aurelia_transit_architecture:line_diagram`,
`network_map_board`, `next_stations_sign`, `next_train_display`) are ported from StationSticker
(`rstr1nity/StationStickerMTR`, mod id `stationsticker`), restyled to ATR's wayfinding signs and drawn from MTR's routes
by ATR's own sign renderer. Files: `terminal/LineDiagramBuilder.java`, `client/wayfinding/LineSignFaces.java`,
`client/wayfinding/LineSigns.java`, `client/wayfinding/logic/LineSignSource.java` under
`fabric/src/main/java/com/aureliatransit/architecture/`.

```
MIT License

Copyright (c) 2026 Tr1nity

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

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
