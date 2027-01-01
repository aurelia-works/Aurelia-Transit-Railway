**Aurelia Transit Railway 1.2.1** (`4.0.5+atr.1.2.1`): an independent, maintained **fork of Minecraft Transit Railway (MTR) 4.0.5** for **Minecraft 1.20.1 and 1.20.4, Fabric**.

- **Credit & License:** Based on [Minecraft Transit Railway](https://modrinth.com/mod/minecraft-transit-railway) by **Jonathan Ho (`jonafanho`)** and the MTR contributors, MIT licensed. Full credit to Jonathan Ho for the original mod.
- **IMPORTANT — Delete MTR before installing:** You **must remove/delete the original MTR jar** from your `mods` folder before putting ATR in its place. Do **not** run both at the same time. The mod id stays `mtr`, so existing MTR 4.0.5 worlds and train packs keep working as a drop-in replacement.
- **Two jars:** `-mc1.20.1.jar` for Minecraft 1.20.1 and `-mc1.20.4.jar` for 1.20.4. Use the one that matches your game.
- **Dedicated servers:** set `allow-flight=true` in `server.properties`, as with MTR. Otherwise Minecraft kicks survival players a few seconds into a ride ("Flying is not enabled on this server").
- **English only for now.** The text and the announcer voices are English.
- **1.2.1 is a security and stability update. Update servers first:** until now any survival or creative player on a server could change route control, depot options and timetables, and a modified client could freeze the server or keep players from joining. It also fixes a crash while chunks load near stations, new in 1.2.0. Worlds, saves and settings load as they are. A world with a broken depot frequency opens in 1.2.1, but not in 1.2.0 or MTR 4.0.5 until you save that depot once in the 1.2.1 dashboard.
- **New in 1.2.1, the Line Builder:** right-click where you want a station, then where you want the next one. ATR builds the stations and the track between them and sends a train. Sneak + right-click takes back the last click.
- **New in 1.2.0:**
  - **Engine and rendering:** upgraded simulation engine (fork PRs #9 to #18), skipped ticks while paused in single-player, faster client rail sync, cached signal/area lookups, faster Iris shader shadow checks, cached and view-culled far rails, and pre-fetched data ahead of fast trains.
  - **Station architecture:** underground box termini with landmark buildings on the deck (West Kowloon, Grand Central), elevated termini ending every track at buffers on the deck (Frankford), lower-level crossing lines under elevated and ground-level stations (Berlin Hbf), plus Station Studio and Stratos improvements.
  - **Fixes & fleet polish:** fixed scrolling PIDS boards crashing with Sodium, improved multiplayer riding and seat-release reliability, fixed 1.20.4 dark train picker and Ad Screen operator access, and updated D78 / R-train handrails.
- Operator signs use generic marks, not real logos.

Back up your world first. See [CHANGELOG.md](../../CHANGELOG.md). Based on Minecraft Transit Railway by Jonathan Ho (`jonafanho`) (MIT).
