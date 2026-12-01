# PR proof

Images and scripts that show what a pull request changes, made where Minecraft can't run. Nothing here is built into the mod and this branch never merges.

- `pr<N>/`: the images a PR's description shows.
- `tools/rail-proof/`: the rail drawing check and its Blender renders (#238).
- `tools/ui-render/`: draws ATR screens from ATR's own drawing code (`AureliaChrome`, `AureliaTokens`, `AureliaFrameScreen`) compiled against small stand-ins for Minecraft's classes (`stubs/`). Text uses a stand-in font (Inter), not the game's pixel font, and the world behind a screen is a painted stand-in.
