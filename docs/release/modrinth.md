# Aurelia Transit Railway (Modrinth and CurseForge page text)

**Summary (one line):** A maintained fork of Minecraft Transit Railway 4.0.5 for 1.20.1 and 1.20.4 with station/airport/road builders, engine fixes and rendering work.

## Body
Aurelia Transit Railway (ATR) is an independent, maintained **fork of [Minecraft Transit Railway](https://modrinth.com/mod/minecraft-transit-railway) 4.0.5** for **Minecraft 1.20.1 and 1.20.4 on Fabric**, originally created by **Jonathan Ho (`jonafanho`)** and the MTR contributors under the MIT license. Full credit goes to Jonathan Ho for creating Minecraft Transit Railway. MTR moved on to 1.21; ATR keeps 1.20.1 and 1.20.4 going with new architecture, roads, simulation, and performance work.

**English only for now.** The mod's text and its announcer voices are in English. In another game language, announcements use your computer's own voice.

### Important: Drop-in Replacement for MTR (Delete the Original MTR Jar!)
- **You MUST delete/remove the original Minecraft Transit Railway (MTR) jar** from your `mods` folder before installing Aurelia Transit Railway. **Do not run both mods at the same time.**
- The mod id is still `mtr`, so your existing MTR 4.0.5 worlds, saves, and train packs keep working.
- **Dedicated servers:** set `allow-flight=true` in `server.properties`, as with MTR. Otherwise Minecraft kicks survival players a few seconds into a ride ("Flying is not enabled on this server").
- Back up your world before switching. MAGIC 1.5.1, MTR Rail Works 0.2.3 and MTR France Addon 2.0.1 were checked against ATR's code; tell us on GitHub if an add-on does not work.

### What you get
- **Station generator**: plan a station or an airport in Station Studio in your browser, then build it in the world with the ATR wrench. Includes underground box termini with landmark buildings on the deck (West Kowloon, Grand Central), elevated termini (Frankford), lower-level crossing lines (Berlin Hbf), bridges along a rail, and earthworks. A station on a hillside levels its ground, and undo still works after a restart.
- **Roads**: road tools and a road hub (**B**) with city streets, bus lanes, rural roads and highways, junctions, crossings, and left- or right-hand traffic. Every lane carries hidden MTR track.
- **Passengers**: people wait on the platforms, ride to any station the network reaches and change trains on the way.
- **Trains**: express trains go first at junctions, clock-face timetables, AWS and TPWS, MTR 4.1's train picker, per-train rail sounds and dyeable PIDS.
- **Announcer**: three downloadable English voices, Isabella, Lewis and Michael. Nothing extra goes in the jar.
- **Aurelia panel** (**M**): a home page of eight tiles, each with its switch and a settings window.
- **Rail Builder**: one smart tool for quicker builds, and sit or stand while riding.
- **Station blocks**: Aurelia Transit Architecture's station, airport, ad screen, hologram clock, and wayfinding blocks are inside the jar.
- **Map** (**N**): lines, stations and how busy they are, homes and landmarks.
- **Faster engine & rendering**: upgraded simulation engine, skipped single-player pause ticks, merged train parts, cached and view-culled far rails, faster client rail sync, Iris shader-pack fast path, cheaper shadows, level of detail for trains and rails, and background model loading. Every performance fix has a switch.
- **Resource Pack Creator**: make train packs in a page that opens from the dashboard. It imports Blender and Blockbench models and works offline.

### Notes & Credits
- **Original mod:** Based on [Minecraft Transit Railway](https://modrinth.com/mod/minecraft-transit-railway) by **Jonathan Ho (`jonafanho`)**, MIT licensed.
- Station designs copy real stations so you can build them. Operator signs use generic marks, not real logos. Nothing here is endorsed by any operator.
- Fabric only, Minecraft 1.20.1 or 1.20.4: pick the jar for your version. Needs Fabric Loader 0.20.1 or newer and Fabric API for that version.

Source and issues: https://github.com/aurelia-works/Aurelia-Transit-Railway

**Version:** 1.2.1 (`4.0.5+atr.1.2.1`), Minecraft 1.20.1 and 1.20.4, Fabric.
