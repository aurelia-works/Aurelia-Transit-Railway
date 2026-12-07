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
