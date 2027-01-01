# Changelog

## 1.2.1 (4.0.5+atr.1.2.1), Minecraft 1.20.1 and 1.20.4, Fabric

### Security
- The Resource Pack Creator answers only the computer the game runs on. Before, anyone on the same network, or a guest in a world opened to it, could read and change its resources. Websites open in your browser can no longer reach it either.
- The server takes route control, depot options and clock-face timetables only from players who may use the dashboard: operators, creative players, and survival players carrying a dashboard. The world's master switch for route control needs an operator or creative mode, as the panel's other server settings do.
- The system map's requests through the server can no longer be sent on to other addresses.
- A depot frequency out of range can no longer freeze the server for good, and a world that was saved with one opens again.
- Route control and depot options can no longer grow until nobody can join the world.

### Added
- The Line Builder makes a railway with clicks alone. Hold it and an outline shows the station that would stand where you look, with its track; right-click builds it. Each further click adds a station and the track to it, over water and through hills, and a train comes by itself. Sneak + right-click takes back exactly the last click, and left-click ends the line so that the next click begins another. It refuses to build through things players made. "Get Line Builder" is on the panel's Home page.
- "Start my trains" on the Home page turns two stations joined by track into a running line. ATR adds the siding, the depot, a train that fits the platforms, the route there and back and the timetable. The page follows the player's progress step by step and says what is missing, such as a break in the track or no room for a train.
- Eleven real stations are built from their measurements at 1.5 blocks to the metre, building and railway both: Woking, Surbiton, Amsterdam Centraal, Milano Centrale, Frankfurt Hbf, Zürich HB, Paris Gare du Nord, Mumbai CSMT, London St Pancras with its 82 m clock tower, Hamburg Hbf and Utrecht Centraal.
- Undo goes back more than one build. Each press takes away the last station, airport or earthworks that still stands, up to 20 builds back, also after a restart. Blocks changed since stay as they are and are counted, and so does another player's newer build on the same spot. The oldest builds leave the history first when it takes more than 512 MB for one player or 2 GB for the world.
- Depot health says why no train can reach a stop: the track is not joined, is one-way the wrong way, or needs a place to turn round. "Find the break" searches the track and "Go there" takes you to the spot. The screen's problem list also shows in a small window, where it used to stay empty.
- A rail connector says why no rail fits between two nodes and what to do: how far to turn the node or yourself, or to put a node in between. A red line shows which node it means, and a click that is refused keeps the first node selected. "Rail connector help" on the Graphics page turns it off.

### Changed
- The dashboard is new. The map fills the window: the land you have explored, with every line in its own colour, running side by side where they share a stretch. One panel floats on it with a search over all lines, stations and depots; picking one, there or on the map, opens it in the same panel. The old tabs and top bar are gone, and everything they did is still there.
- The dashboard and world map show what AureliaMap shows on the web: lines follow their real rails, a station where lines meet has a bold name, and close in the dots of its lines, and every train of the dimension moves along with its number, also those far away. A station's card lists its next trains. On a server with an older ATR the maps keep the simpler drawing.
- On the dashboard map the station or depot area under the pointer is outlined, an area being drawn shows its size in blocks, clicking the same place again goes on to the next thing there, and Shift-click adds a platform at the start of a line.
- Every ATR screen has one flat look with a sharp font, and fits small windows: panel, editors, signs, lifts, tickets, the station terminal and the building tools.
- The Class 802 (GWR and TPE) has a new smooth nose, made in Blender from photos of the real train. The rest of the train, its sounds and its ids are as they were.
- Head and tail lights have a soft glow after dark round the lamps of each train's own model. It replaces the two white rectangles that stood in front of every train.
- The Aurelia panel opens on a new Home page and has four groups: Home, Build, World and Settings. In a world with a railway, Home says how many depots need attention, and has the dashboard, the map, a few quick switches and three presets for game speed and detail.
- The depot window, station editor, siding and platform screens share the panel's look and fit small windows.
- Escalators have glass balustrades above a thin steel skirt (#341).
- Station streets are paved in Stratos asphalt with painted lines; undo puts back the paint that was there (#342).
- After a teleport the game asks for less train data at a time, one request after another (#339).
- Stations made from a description are laid out from the passenger's way through them: street, hall, gates and platforms are rooms with doors, light and furniture, on the ground, on a viaduct and underground. Stations already built in a world stay as they are; placing a saved description again gives the new building.
- Platforms under the ground are at least 8 blocks wide; narrower ones are widened, with a warning.
- GPU instancing: equal parts of many train cars are handed to the graphics card in one call, without a shader pack. In a test scene with ten trains this takes up to 72 % fewer draw calls. It is on by default; "GPU instancing for trains" on the Graphics page turns it off.
- Rails outside the view, and train parts that are drawn together anyway, no longer cost work every frame.
- Flat 2D rails, and the coloured track shown while you hold a rail item, are drawn from buffers instead of piece by piece every frame. In a test scene with ten trains, holding a rail item takes up to about 10 % less time per frame, depending on the view.

### Fixed
- The preview of a planned station stays until you build or cancel it. It comes back after you rejoin a running server, respawn, return from another dimension, reload textures or put the Line Builder away. If leaving stopped a plan or a survey that was not finished, you are told so. Plans are still forgotten when the server stops or you quit a single-player world.
- Station previews and the Line Builder's outline look the same with a shader pack as without one. Depending on the pack they were black by day, glaring at night or not there at all.
- The trains of a new line always run. About one line in eighteen made with the Line Builder, or started with "Instant deploy", had its trains stand on top of each other at a terminus and never move.
- On a server, or in a friend's world opened to LAN, another player or an animal could be invisible to you after you joined. ATR's own drawing entity had taken their place.
- After joining a world you see the rails and trains around you at once. Sometimes a station stood there with an empty trackbed until you walked a little.
- A damaged train preset file is no longer replaced by an empty one. ATR keeps a copy of it before it saves anything new.
- In Station Studio a second press of Build, Undo or Cancel waits for the first one. It could undo another build.
- Every change to a station, platform, route or depot is saved. A few renames, such as "Platform 1a" to "Platform 2B", were back to the old name after a restart.
- The daily fare cap holds however often you travel. After eight journeys a card could be charged past it.
- Six recorded train sounds that shipped but never played can be heard.
- The Resource Pack Creator keeps glTF parts made of triangle strips or fans, keeps every part under its own name, and refuses two files that would overwrite each other.
- On Minecraft 1.20.4 the rail and lift windows leave the world in sight, so you see a rail change while you set it. The world was darkened behind them.
- The game starts on Fabric Loader 0.18.6 again. Builds made with Loader 0.20.1 crashed there at launch, on Minecraft 1.20.1 and 1.20.4.
- A depot finds its path when the siding is joined straight to the first platform, with no track in between. It said the path was not found, and no train left.
- A train that runs very late no longer stands at a platform for up to ten minutes with its doors open. It was taken for a train that is early.
- Trains no longer vanish when the France Addon 2.1 for MTR is installed. A door sound hook of that add-on missed its place in 1.2.0.
- The depot window's timetable says how many trains run each hour. In 1.2.0 every slider showed the raw name of a missing text.
- Passengers in a train in service are lit like the inside of the train; at night they used to be nearly black. Those at a window seat no longer stick out through the side.
- The cabin glow comes on at night in the open too. The game told it the time of day only when a world was joined. It is no longer drawn in the train you are in, where it hid the ceiling and the lights.
- Undo after a rebuild that was cancelled or cut off also takes away the parts of the old station the rebuild had not reached; they used to stay.
- Saving a station in Station Studio no longer replaces another one whose name gives the same file name, such as two names in Chinese or Japanese characters. Files you already saved keep their names.
- The build preview shows stations of any size: the largest ones used to vanish without a word.
- Chunk building threads no longer corrupt the station and platform lookup added in 1.2.0, which could crash the game or lose station colours.
- An exit letter on a railway sign always has that sign's background colour. Two signs for the same exit with different backgrounds used to share the colour of whichever was drawn first.
- Opening another world in the same session no longer keeps the whole last one in memory, and its departure lists are no longer changed by two threads at once.
- Leaving the server, respawning or changing dimension ends a train ride everywhere. Other players no longer see someone who left still on the train, and after respawning you are no longer pulled back on board.
- What the server keeps about a player who leaves is cleared on the server thread, so a disconnect no longer changes it in the middle of a tick.
- The Resource Pack Creator exports packs whose name has a character like `:` or `/` in it. On Windows "GWR: Class 800" gave an empty file, and "Class 800/801" none at all, without a word.
- What the game keeps from a server is cleared on the client thread, so being kicked or losing the connection no longer changes it in the middle of a frame.
- The depot settings the server takes only from players who may use the dashboard are grey for everyone else, instead of doing nothing when pressed.
- On a dedicated server, changed road vehicle and bike share settings are still there after a restart. A settings file that cannot be read no longer stops the server.
- Undoing track leaves alone what another player has changed there since, and says how much that was.
- Two players can no longer build a bridge on the same track at once, which left half-built blocks behind after an undo. The second is told to wait.
- Players in adventure or spectator mode can no longer paste, stretch, undo or restyle track with a tool they still hold.
- A zip line lets go of a rider who changes dimension, dies or respawns, and the cables of the new dimension show at once. Riders were pulled to the cable's place in the wrong world.
- The deck of a jet bridge stays still while several players stand at one plane. It was rebuilt under them again and again.
- A line, track or station changed by another player shows on the map within seconds. It took up to a minute and a half, and a reshaped track kept its old curve.
- A booked seat is only freed once its holder is aboard.
- Printed timetables come one at a time, a few seconds apart. Printing over one in your hand is not limited.

### Going back to 1.2.0 or MTR 4.0.5
- Worlds and saves have no new format, so going back works as before, with one exception.
- A world that was saved with a depot frequency out of range opens in 1.2.1, but the bad number stays in the save. 1.2.0 and MTR 4.0.5 still run out of memory on it a few seconds after opening. The failed start changes nothing, and 1.2.1 opens the world again.
- To repair such a world for good, open the depot in the dashboard once in 1.2.1 and save it. Then it also opens in 1.2.0 and MTR 4.0.5. ATR never rewrites it by itself.

## 1.2.0 (4.0.5+atr.1.2.0), Minecraft 1.20.1 and 1.20.4, Fabric

### Added
- Underground box termini with landmark buildings on the deck, including West Kowloon and Grand Central (#318).
- Elevated termini whose tracks end at buffer stops on the deck, including Frankford (#321).
- Lower-level crossing lines under elevated and ground-level stations, including Berlin Hbf's north-south lower level (#322).
- Station Studio metre-length support and Stratos integration (#302, #306, #307).
- Fleet model checker and updated D78 ceiling handrails through door bays (#329, #330).

### Changed
- Upgraded simulation engine (ATR fork PRs #9 to #18) and skipped simulation ticks while single-player is paused (#333).
- Faster client rail sync and vehicle path-cache handling, cached signal and area lookups, faster Iris shader shadow checks, and faster ATA validation and schematic export (#336).
- Far rails are drawn from cached vertex buffers with view-frustum culling (#332), and client data is pre-fetched ahead of high-speed trains (#331).
- Per-frame dynamic texture cache, system font fallback cache, thread-safe worker queues, reused lift cabs, shared railing shapes, and faster Station Studio geometry and audit (#291, #292, #297, #299, #300, #303, #313, #314, #315).
- Elevated deck, fare-line, deep lift gate, Westminster lift exit, and gate-runoff layout improvements (#311, #319, #320, #323, #325).

### Fixed
- Scrolling PIDS boards no longer crash the game when Sodium is installed (#334).
- Multiplayer riding and seat-release fixes: nearby-only ride pose updates, freeing seats after transfer, disconnect, or denied seat, boarding car cache, and ride render/stream gaps (#298, #304, #305, #309, #312, #317, #335).
- Fixed Ad Screen operator access, 1.20.4 dark train picker, brush mode key, route display separator, station hanger joins, R-train handrail naming, and removed three unused driver key box mixins (#286, #287, #293, #295, #296, #310, #328, #329).

## 1.1.1 (4.0.5+atr.1.1.1), Minecraft 1.20.1 and 1.20.4, Fabric

### Added
- Hologram Clock: a floating digital clock that turns to face whoever looks at it (Passenger Info tab).
- Violet Canopy Light and Violet Hall Pendant Lamp.
- Ad Screen: a slideshow of pictures up to 16x16 blocks. Add pictures from your computer (choose them, or drag them from Finder onto the editor) or paste web links. Uploaded pictures are saved with the world. "Web pictures" in the editor turns web links off on your computer.

### Changed
- Station boards (PIDS) join up to 32 blocks wide instead of 16, so a long concourse board is one screen.

## 1.1.0 (4.0.5+atr.1.1.0), Minecraft 1.20.1 and 1.20.4, Fabric

### Hotfix
- The game no longer crashes at launch when Joban Client Mod is installed. Same version number; replace the jar.

### Added
- Road paint fades in patches where wheels cross it, and asphalt shows some worn and patched blocks. Switch: "Paint wear" on the hub's Preview settings (As painted, Light, Worn), Light by default. Drawing only: the paint in the world is unchanged.
- While you draw a road curve, two rings on the ground show the tightest turn it may take; the ring on the turning side goes red when the curve is too tight to build. Switch: "Tightest turn" on the hub's Preview settings, on by default.
- Runway and taxiway edge lights stand as raised lamps on short posts, white and blue, as at real airports. Switch: "Raised edge lights" on the airport wrench, on by default; off gives the flush lights as before.
- Express trains go first where lines meet. A train on a line set to MTR's "High Speed" route type holds the junction ahead of it, and a slower train from another line waits at its signal until it is through, for at most a minute. The Engine section's signaller lets other lines go first too. Switch: "Express trains go first at junctions", on by default (#141).
- Passengers travel to any station the network reaches and change trains on the way, with up to two changes. They board only a train or bus that stops where they need to go. Switch: "Passengers change trains", on by default (#136).
- Announcements can speak with ATR's own downloadable voices, Isabella, Lewis and Michael, from the panel's Sound section. They are English only; in another language the computer's voice reads. Nothing is added to the jar (#142).
- Tapping at a gate or card reader shows a small card pop-up. The transit card screen shows the balance, today's spend and journeys (#131).
- The train picker shows the hovered train in 3D on a piece of track (#132).
- Stations on the map show quiet, busy or packed from the people waiting there (#134).
- The panel's Engine section shows how long the train simulation takes each tick (#138).
- Stratos road building, with permission from its owner: road geometry (#147), the road engine (#162), server side (#166), road blocks with paint drawn from road data (#174), road tools, preview and HUD (#176) and the road hub (#179).
- Each road lane gets hidden MTR track along it, so a train can follow the road. Going back to a version without road track leaves the track already built in the world's MTR data; remove it with MTR's tools (#180, #190).
- Bus lane, rural road and highway layouts in the road tools (#207).
- Motorway lighting columns stand on a new highway's central barrier about every 36 blocks: a grey steel column with a twin bracket and a flat LED lantern over each carriageway, 11.5 m up. The column, bracket and lantern are Stratos blocks in the creative tab too. Switch: "Strip lights" on the hub's Roads settings page, on by default. Highways placed before stay dark.
- A highway layout with a railway down the middle, "Highway, rail median" (51 wide): two carriageways with a ballasted median between concrete barriers, and two MTR tracks on it, laid and visible as the road is placed, following its curves and grades. With "Station stop" on the hub's Roads settings page (off by default), a straight, level one gets a 130-block island stop across its middle: both tracks become MTR platform rails there, for a median station built over them. Roads placed before are unchanged.
- Median stations, after SEPTA's Spring Garden on the Market-Frankford Line: "highway median" in a station's words (or the station editor's "In a highway's rail median" box, off by default) builds an island between the rail median's two tracks, 130 long like the road's stop, on a deck 10 blocks over the cross street. Under the deck: steel girders over a 20-wide street opening, and a fare hall with glass doors, a gate line and ticket machines, then stairs and a lift up through the island. Preset: Spring Garden. Stations placed before are unchanged.
- A new highway's central strip gets a concrete safety barrier (the low sloped New Jersey / UK step barrier, 0.875 m) down the middle as one unbroken line, corner to corner round curves and tapered at its ends, with the Stratos UK palette. Switch: "Central barrier" on the hub's Roads settings page, on by default. Highways placed before keep their flat strip.
- Road signs and road speeds: each road type has a speed on the road hub's Roads page. A new road's hidden MTR track runs at it, and with "Road signs" on, the road gets a sign posting it at each open end (the motorway sign on a motorway), on the footway beside the traffic entering. Stratos UK uses British Buses and Road's 20 to 60 and national signs (Enviro's mod, with his permission) when that mod is installed, and places none without it. Stratos US has its own speed limit sign, 5 to 85 mph: use it with an empty hand to go up 5, sneaking to go down. Signs are off to start; speeds start at each type's track speed as before.
- A "Stratos US" road palette: yellow centre lines (a solid double yellow on streets with two or more lanes each way), yellow inner edge lines on divided highways and US dash lengths (3 blocks painted, 9 left). Pick it in the road hub's palette list; roads already built stay as they are.
- Roads keep left or right: a world driving-side switch (#188), and operators can switch a whole world's roads from the hub (#195).
- A road can be edited where other roads join it (#189), and junction templates snap onto road ends, mirrored for right-hand traffic (#191).
- Gullies and crossings on roads. With Distant Horizons installed, its far view shows road edits within seconds; it stays optional (#193).
- The hub has its own icons for junctions, crossings and zip lines, and clearer tooltips (#196).
- The map shows homes, landmarks and a station list (#165).
- Station class words halt, local, hub and terminal; a halt gets a ticket machine (#153).
- Airside shops in airport terminals, in walking order (#156).
- A city style builds its city's real station shape on through stations (#187). City cards do too: Munich, Frankfurt, Antwerp, New York and Zurich build their own fronts (#210).
- Hong Kong stations get West Kowloon's sweeping glass roof. St Pancras and Bangkok build their real fronts on through stations. The Utrecht, Amsterdam and Hamburg halls get their own ceilings, and Utrecht's hall its white tree columns (#211). Amsterdam's hall is lined with Delft blue tiles and Hamburg's has steel trusses under its ceiling (#212).
- MTR 4.1's train picker tiers and tag search (#159).
- MTR 4.1's per-train rail sounds and dyeable PIDS (#148).
- The map fills unexplored squares from saved chunks (#163), and the dashboard map shows the whole explored world (#160).
- The Resource Pack Creator page, with Blender (glTF Binary and OBJ) and Blockbench model import; it works offline (#184).

- A jar for Minecraft 1.20.4 beside the 1.20.1 one, built from the same code; each release attaches both (#242).
- The Aurelia panel opens on a home page: a greeting with your name and a clock (game time or the real clock, a switch in Looks › Screen look), and eight tiles: Trains, Sound, Looks, Build, Passengers, Map, Tools and Timetable. Each tile has its group's switch and a cog that opens that group's settings window. ATR screens grow in when they open (the same switch turns it off), On/Off buttons are slide switches, sliders show their value as a bar, and long text wraps (#243).

### Changed
- Timetabled trains leave at the same minutes each hour and catch up at the end of the line (#140).
- Trains slow down gently on uphill track (#139).
- A train keeps its doors open while people are still boarding (#137).
- Planes stay at the gate for a turnaround that fits their size (#135).
- New worlds start with passengers on and people drawn on the platforms. With no platform blocks, people wait behind the platform screen doors (#133).
- The old ATR menu is gone. Its buttons are in the Aurelia panel's Build › Architecture section, and the menu key (M) opens the panel (#145).
- ATR runs on a simulation engine built from its own fork of MTR's engine, from the same source as before. Saves load unchanged (#128).
- One versioned client settings file, with the ten old ones migrated (#146).
- One colour and control system for every ATR screen (#157), and a fully dark train picker (#151).
- Building, zip lines and the dashboard work for operators and the single-player host (#169). The panel's Tools group is for operators only (#173).
- Wing waiting rooms open into the paid hall only (#168).
- Zip lines get a seat with ropes and a thick shaded cable (#178).
- The neural announcer voice is English only (#155).
- Performance: no per-tick reflection, idle simulator tasks or per-row list sorts (#164).
- A station on a hillside or over a deep dip levels its ground instead of being refused, and one undo puts back both the ground and the station. Chests, signs and other blocks with contents are built over, and undo returns them with their contents (#201).
- The Aurelia panel's seventeen tabs became groups with their own settings windows, reached from the panel's home page (#205, #243).
- 3D rails are drawn from buffers built once per 16 by 16 block area instead of piece by piece every frame, for a higher frame rate on busy networks. Switch: "Draw rails piece by piece every frame" in the Aurelia panel goes back to the old drawing (#238).
- Lighter network traffic: a respawn in the same dimension no longer resends that world's road paint, and depot schedules go to the player who joins instead of to everyone (#239).
- AureliaMap, ATR's BlueMap-based map, moved to its own repository, aurelia-works/aureliamap. Nothing changes in game: ATR still serves the map's live layer (#241).
- Booth windows, airport desks, baggage belts, the windsock, apron floodlights and CCTV cameras get real shapes. Operator station signs carry generic marks instead of real logos (#203).

### Removed
- The minimap (#154).
- Road cars and the Bus & Road dashboard; hire bikes stay (#172).
- Crew roles and the driver extras; AWS and TPWS stay (#171).
- The `/aurelia_live_stress` developer command (#170).
- Station Studio's "From a photo" button, the in-game station editor screen (drawn tracks and shapes still build), `/atr_bridge` bridge templates (only its undo stays, for the wrench's Bridge mode), and the Station Guide, Rail Stylus and Box Tunnel tools, which stay as retired items so old worlds load (#202).
- At airports, the concrete-block fire engines, the blank stand number boards and the taxi rank sign (#208).
- Freight loading at cargo loaders and unloaders, ATR's driver key box (MTR's own is back), and the Station Codex, which stays as a retired item. Freight already held in trains is lost (#213).

### Fixed
- Rail nodes placed in an MTR 4.0.5 world keep their angle when the world opens in ATR. Before, each one loaded turned 11.25 degrees, and a new rail joined to it bent. In a world already opened by an ATR build since 7 November (1.1.0 included), nodes may have been saved at the wrong angle and stay that way: place such a node again or run its rail again to fix it.
- Undoing or deleting a Stratos road removes its rail nodes even after you ran an MTR rail from one; the rail at that node goes with it. A rebuild that puts the same node back keeps your joined track. Before, those nodes were left behind (#247).
- Coupled trains come back coupled in every dimension after a load, not only in the first dimension to tick. Before, one dimension's cleanup could also delete another dimension's saved couplings (#239).
- An autosave no longer misses a coupling change made while the simulation is running (#239).
- On Minecraft 1.20.4, the licence and credit files load without path errors; their text is unchanged (#242).
- With MAGIC installed, the dashboard opens in ATR's 4.1 layout instead of the old one, and MAGIC's button sits in the bottom bar after ATR's two icons (#245).
- Changing the driving side by game rule re-lays the roads already built, and a switch from the hub stops a running game-rule switch so the roads end on the hub's side (#246).
- MTR 4.0.6's fixes: vehicles no longer snap or jump while syncing, and the Class 345 and Class 377 have their new sounds (#143).
- A reverse escalator runs down, and board text fits its window (#129).
- Pressing Esc twice on the dashboard no longer crashes the game (#130).
- Players who aren't operators see why the Engine section is locked (#138).
- MTR 4.1 leftovers: no double riding, one door toggle, and multi-node bridge and tunnel tools (#167).
- A city or grand station building gets its class's platform length, not 48 (#185).
- Hill slowdown works together with MAGIC's speed-limit redirect (#194).
- The smallest GUI scale shows the hub's layout between the strip's arrows (#192).
- The two clashes that crashed MTR Rail Works 0.2.3 and MAGIC 1.5.1 at launch are fixed. Neither has been launched with the fix yet (#206).
- Taxiway curve lines draw as one joined line instead of a chain of squares (#208).
- At each runway end the taxiway's paving curves with its bend, and the link's edge sweeps round into the runway's shoulder, instead of square corners. No taxiway line runs onto the grass any more.
- Round each taxiway curve the pavement and grass now meet in one smooth edge instead of block steps. Switch: the airport wrench's "Curve edges", on by default, and "Edges" in Station Studio.
- Station Studio's Build it builds the station the page shows, not an older pending plan, and the airport page leaves the wrench on its airport page (#209).
- The dashboard's Resource Pack Creator opens a working creator again: it was an empty page in every ATR jar (#184).

### From the 1.1.0 beta builds (never released on their own)

#### Added
- The wrench builds bridges along a laid rail: box-girder viaducts on bearings, steel trusses, brick arch viaducts, cable-stayed and suspension spans, tunnel portals, and overhead-line masts with wire. Tower and pylon lamps flash at night (#115).
- Jet bridges dock at the A320 and A350 front door, so you can walk onto the plane. Planes taxi in nose first and are pushed back off the stand, and taxiway curves get smooth yellow lines (#115).
- Stations can have up to 32 tracks, the real-station presets use their real track counts, and preset templates can be edited (#116).
- One transit dashboard for rail, road, boat, cable car and plane replaces the separate train, bus and car screens. The old dashboard items still load (#117).
- Station descriptions can be up to 2400 characters, numbers can be written as words ("twenty four"), and Studio keeps the words typed after a preset name (#123).

#### Changed
- Escalators have brushed-steel side panels under the handrail, from the deck up to the rail and round the curved ends. This applies to every MTR escalator, including ones already placed in a world (#126).
- A station building takes its size from real stations with the same number of platformed tracks: up to 3 gets a small block, 4 or 5 a city building, 6 or more a grand one (#112). Dutch 4-track halls are grand again, and landmark fronts follow their photos more closely (#118).
- Station Studio has a new layout: one navigation bar, a seed board with locks and quick presets, a grouped camera bar and a tidier checks panel (#119). Screen readers hear counts and status changes, and the labels are plainer (#125).
- Deep stations follow their real depth and length: Angel is 27 m deep, Canary Wharf is full length (#120).

#### Fixed
- The airport entrance canopy stands on columns on the footway, never in the road, and the car park rows start at the car park's own edge (#124).
- The dashboard opens on dedicated servers (#117).
- The Controls screen lists the ATR wrench, menu, panel and riding keys under an "Aurelia Transit Railway" heading instead of a raw key name (#127).

## 1.0.3 (4.0.5+atr.1.0.3), Minecraft 1.20.1, Fabric

### Added
- Rail nodes can be placed at 11.25° steps. Texture packs keep working because the node marker reuses the existing 22.5° models; the rail itself uses the finer angle.
- Metallic steel panels: plain, dark, perforated, galvanised and brushed.
- On-train next-stop and arriving announcements can use voice packs, with the old AureliaEX clips kept as a fallback and the system voice for missing station names.
- Voice-pack format documented in `docs/VOICE_PACKS.md`.
- Passenger demo: `/atr_passengers demo [count]` fills the nearest MTR platform with waiting passengers and `/atr_passenger_draw on` shows the figures in game.
- Passengers are drawn as varied people: 24 painted passenger skins, different heights, phones, bags, suitcases and idle movement. The panel's Figures button switches between People, Solid boxes and Outlines. People walk to a train's real doors and through them when boarding and getting off; the panel sets how many walk per train.
- Passengers now show as solid people standing on the platform, with size, colour and outline switches on the panel, and people on a platform with no route no longer disappear.
- Platform door markers sit where the doors of the longest train stop (#98).
- A bus station at the station front: lettered bays, shelters and departure poles (#99).
- Stair rails climb as one sloped handrail (#101).
- Airport terminal buildings: hall, glazed band and entrance canopy (#95).

### Changed
- A station entrance is a porch: canopy posts, a fascia under the canopy edge, rails beside the ramps and a glass transom over the opening. Inside, the concourse is a hall, with a plinth aisle, a double-height void just inside a side-building door and piers down the room. Fare gates are unchanged.
- The wings of a city or grand station are waiting rooms: a departure board, a shop or kiosk against the walls and islands of seats with a bin and a planter, with the walks between the platform doors kept clear.
- Stations and airports build anywhere the player confirms: `replace_terrain` and the approval step are gone (`confirm replace_terrain` still works as an alias). Every build saves the previous block states and block entity data in its own file under `data/ata_station_undo/`, so undo restores the ground block for block even after a server restart. Builds rise layer by layer, paced by a blocks-per-tick slider on the Architecture tab of the Aurelia panel and `/ata_station pace`.
- Station preset realism pass: Teddington is 6 blocks wide with lifts, Modern is named and has escalators, Frankford and 69th Street no longer promise escalators they did not build, Rosenthaler Platz has escalators, and West Kowloon has a glass hall roof. Station Studio presets no longer inherit stale controls, locks or the previous planner seed. See `docs/STATION_PRESETS.md`.

### Fixed
- The Aurelia panel's twelve tabs wrap into rows on narrow windows, so their labels stay readable (#43).
- A taxiway meets a runway on a curve. The square link's corner is a quarter-circle a plane can follow, on the generated field and on a drawn taxiway that meets a drawn runway at a right angle.
- Station Studio draws escalator slopes, steps and handrails (#103).

## 1.0.2 (4.0.5+atr.1.0.2), Minecraft 1.20.1, Fabric

### Added
- Next-stop announcements while riding (#19).
- Flange squeal on curves (#20).
- Pocket timetable printed from a platform (#21).
- Zone fares, a daily cap and card tap history (#22).
- A-to-B journey planner on the terminal and AureliaMap (#23).
- Suspensions hold a route's trains at the depot (#24).
- Jet bridges that meet the plane, and a live departures board (#26).
- Split or couple a stopped train at a station (#29).
- Depot controls: instant deploy, clear vehicles, and per-depot all-doors and announcement switches (#35).
- Train sound: a pitch range past vanilla's 0.5-2, smoother motor steps for old-style trains, door chimes, and a curve squeal volume, all on a new Train sound panel tab (#36).

### Fixed
- Departure screens show a route's edited destination without a path refresh (#34).
- Replacing a rail node block removes its rails, and breaking one no longer syncs twice (#34).
- A long low-FPS step out of a doorway no longer leaves the player inside the car (#34).
- Text-to-speech announcements stay silent when the Master or Voice volume is off (#34).

## 1.0.1 (4.0.5+atr.1.0.1), Minecraft 1.20.1, Fabric

### Fixed
- Route maps no longer reset the drawing scale on the render thread while a worker thread is still drawing with it.
- Fare gates remember who paid per world. Two dimensions that share a block position no longer share one payer entry.

### Project
- Repository URLs now use `aurelia-works/Aurelia-Transit-Railway`. GitHub redirects the old name.
- README no longer sends people to upstream images, the old todo list, Modrinth, Crowdin, Discord, Patreon, or the upstream email.
- The Crowdin workflow stays manual. It still names the upstream Crowdin project and must not run until ATR has its own project.

## 1.0.0 (4.0.5+atr.1.0.0), Minecraft 1.20.1, Fabric

First release of Aurelia Transit Railway, a maintained fork of Minecraft Transit Railway 4.0.5.

### Drop-in
- Mod id stays `mtr`; version reports `4.0.5+atr.1.0.0`. JCM, MAGIC, Tianjin, the London Underground add-on and train packs keep working, and MTR worlds open unchanged.
- A test (`DropInSignaturesTest`) guards the MTR 4.0.5 methods that add-ons hook.

### Speed
- Rendering and model-loading fixes from Aurelia Transit Utilities: merged train parts, a shader-pack fast path, cheaper shadows, level of detail for trains and rails, a fast OBJ reader, background model loading, door checks, freeing unused models, F3 counters. Each has a switch.

### New
- **Aurelia panel**: one place for every tool and switch, with the Announcer and platform calls.
- **Rail Builder**: one smart tool; creators build faster; sit or stand while riding (X key).
- **Aurelia Transit Architecture blocks, Station Studio and wrenches** ship inside the jar (replaces the separate ATA mod).
- **AureliaMap**: a 3D web map with a live layer of lines, stations and trains.
- Web map: opens fitted to the network, less label clutter, solid lines, a clearer station panel.
- **Moving pantographs**: the Class 802 raises its pantograph on the route and lowers it at the depot; resource packs can add the same with new optional part fields; switches on the Aurelia panel.
- Opaque lift style, configurable ticket currency and free barriers.

### Fixed
- No rain, rain splash or rain sound inside train cars.
- Platform gate maps no longer stretch past 10 blocks.
- Airplanes stay on the platform and the glideslope when landing.
- Lift floor menu: the whole row is clickable.

### Credits
Based on Minecraft Transit Railway by jonafanho (MIT). See LICENSE.
