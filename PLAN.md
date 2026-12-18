# ATR plan to V1

Phase statuses are as of 2026-12-18 (v1.2.0 released on GitHub, submitted to Modrinth). Jah's scope decisions of 2026-11-24 are applied below. The brief for the run to V1 is Jah's `ATR-GOAL.md`, which is not in the repo. The long per-phase notes of finished phases are in this file's git history.

## ATR 1.2 product direction · December 12, 2026

ATR is a creative transportation sandbox for Minecraft. Players should be able to build a network quickly, then customize it in depth. Develop an independent ecosystem while keeping MTR worlds, add-ons and resource packs working.

- Use one construction engine. Studio, Stratos and in-game tools should pass the same inputs to the same planner. A preview and its build must agree on geometry, materials and orientation.
- Give first-time builders useful defaults and expose advanced controls on demand. Recommend settings automatically for the hardware and respect manual overrides.
- Let players invent their own railways. Offer guidance on realism without blocking unconventional layouts. Prevent destructive writes and validate technical limits before changing a world.
- Favor fewer, complete vehicles and tools. Judge vehicles by riding them, including working doors, displays, pantographs, animations and sound. Judge scale by frame times, memory and chunk readiness during sustained journeys.
- Isolate experiments and leave them off by default. Retire redundant features while preserving registered IDs and existing data. Migrate only when necessary, after testing old saves, mixed versions where supported, and rollback on copies.

Feature freeze is December 19. The December 20 target is a playable candidate. Public release still requires approval. See [team responsibilities](TEAM.md#atr-12-responsibilities) for the work split.

## What ATR is
- A drop-in replacement for MTR 4.0.5 on Minecraft 1.20.1 Fabric: mod id `mtr`, block and item ids, the save format and the 4.0.5 methods add-ons hook (`DropInSignaturesTest`) never change. 1.20.1 first; from the release after 1.2.0 each release also has a 1.20.4 jar.
- Generators for stations, airports, bridges, earthworks and rails. Stations and airports should look like real ones, not like valid block plans.
- Light: it has to run well on old PCs.
- Audience: Jah's Aurelia Metropolis server first, then public (Modrinth, CurseForge, GitHub). Public launch only after the in-game test pass (T) and the re-filmed trailer (TR), which is the last item before launch.

## Rules for every phase
- Anything visible ships at 9/10 or better, judged from same-camera before and after shots by the builder and by a blind reviewer. A PR lists what keeps each part under 9.5.
- Every visible feature gets its switches and sliders on the dev panel (Station Studio, the wrench screens). Heavy features can be turned off and drop detail with distance.
- Decoration uses plain blocks. Block entities only where something changes live (PIDS, departure boards, clocks, gates).
- Branded liveries live in the separate ATR Liveries pack. Jah's Metropolis material is private and never shipped.
- New saved data goes under new keys or in new files, so old worlds load unchanged.
- One phase per branch and PR. Merge commits, never squash. A PR merges after green CI (`ci-ok`) and a PASS from a fresh `verify-pr` reviewer on its head commit.
- Creative and op players only for the generators.

## Direction (Jah, 2026-11-08)
- The headline is the generators: Station Studio (browser) plans a station or airport, and the game builds it with the detail filled in. The in-game editor screen (E1, E2) was removed in #202; drawn tracks and shapes in saved plans still build.
- Station Studio (browser) and the game read and write the same station file. Studio is where a station is planned; the game builds the finished plan.
- One wrench with modes (Station, Airport, Bridge, Earthworks) and one ATR menu. The old wrench items still load.
- Builds go anywhere and every build can be undone, also after a restart. Big jobs build over time.
- The preview is a hologram of the real blocks.

## Order after 1.2.0 (status as of 2026-12-18)
1. ~~Rail drawing rebuild~~ — **done** (#238, #332: 16×16 rail cell vertex buffers + cached, view-culled far rails).
2. ~~ATR's side of the simulation tick and network speed-ups~~ — **done** (#239, #333, #336: bundled faster engine PRs #9–#18, single-player pause skip, client rail sync fast path, signal/area/Iris caches, faster ATA validation/export).
3. ~~Menus and screens~~ — **done** (#243: Aurelia panel home page of eight tiles, slide switches, dark kit).
4. ~~Move `aureliamap/` to its own repo~~ — **done** (#241: `aurelia-works/aureliamap`).
5. ~~Ship the 1.20.4 build~~ — **done** (#242, #283, #284, #286; both `1.20.1` and `1.20.4` jars ship with every release).
6. **Open:** The rest of the MTR 4.1 port (`PLAN-mtr41-port.md`, phases 4 to 8): tilting rails and trains, advanced signals, passengers drawn in trains, the remaining screens in one dark kit, faster text and model drawing. Jah kept these on 2026-12-06.
7. **Open (1.2.x follow-up):** Station preset / building-shell polish (replacing awkward rooftop/deck additions with cleaner shells and fixing visual glitches).

The reasoning for each is in the deep scope of 2026-11-30 (Jah's project files, `atr-audit/deep-scope.md`, not in the repo).

## Scope decisions (Jah, 2026-11-24)
- Cut: the planning orchestrator AI in Studio (PF keeps only the shared, versioned plan format), staff rooms (SR), the bike garage (BG), the minimap (L4; the full-screen map stays), and LOD, landscape and shader work.
- Train operator features: only AWS/TPWS stays. Crew roles (L1), the driver, freight and cars (L2's drivable cars) are cut.
- Neural voice: English only. No other languages.
- Trainline: no standalone phone app. Its features go into the journey planner (L3) and the station boards.
- Dashboards: keep both. The MTR 4.1-style map dashboard stays, and Jahmeer's new dashboard is brought into the mod.
- Stratos roads: Jahmeer owns it (Indus handed it over). It was merged into ATR as P2 to P11 (#147 to #195).
- Last item: re-film the trailer (TR). The public launch waits for it.
- Cut features that are already merged are only taken off the plan here. Whether their code leaves the jar is a separate decision.

## Phases

| # | Phase | Status |
|---|---|---|
| F, R, S, AP, PX, SG, SN, O2, RT, PK | Foundations, rendering, station and airport generators, passengers, signals and driving, sound, art, route control, private packs | merged (#47 to #62). R: only the one-train bench is measured, see `docs/perf-launch.md` |
| W, H, UI, S2 | One wrench and menu, hologram preview, menus that fit, station connections | merged (#67, #68, #71, #72) |
| FG | Fare line: readers that block until a tap | merged (#73); wing waiting rooms (#168), deep lift gates (#319), raised fare-line checks (#323) and gate runoff (#325) merged |
| AP2 | Airfield one block into the ground, A320 and A350 models | merged (#86) |
| E1, E2, E3 | Editor screen, drawn tracks as MTR rails, drawn platforms and buildings | merged (#76, #78, #83). The E1 and E2 editor screen was removed in #202; drawn tracks and shapes still build |
| EW1, EW2 | Saved undo for every build, earthworks | merged (#66, #77) |
| AE | Airports in the editor | merged (#92, terminal buildings #95, curved taxiways #97) |
| L3 | Journey planner | merged (#80). Trainline's features fold in here and into the station boards |
| L2 | Bike share on station racks | merged (#93) |
| L1, L2 cars | Crew roles, drivable road cars | merged (#79, #91); cut from scope 2026-11-24. Code removed: crew roles in 0c3a2316, cars in 51a55dea and 7ec4f9da. The retired car item and the signal-holds file stay so old worlds load |
| L4 | In-game map and minimap | merged (#81); homes and landmarks (#165), MTR 4.1-style map dashboard (#159). Minimap cut from scope 2026-11-24, the full-screen map stays |
| DM | Train-door markers on platforms | merged (#98) |
| BS | Bus station at the station front | merged (#99) |
| E3+ | Street entrance, hall, gates and wing waiting rooms | merged (#96) |
| ES | Escalator look | Studio draws them right (#103). Three looks are on the check-in page; waiting for Jah's pick |
| V1 to V4 | Viaduct that follows the rail, overhead-line masts, suspension span, tunnel portal | not started. Jah approved this order on 2026-11-12 |
| AR | Airport train station, one walk from platform to check-in | not started |
| SC | Station size classes: halt, local, hub, terminal | merged (#153) |
| JB | Jet bridges from the gates to the parked planes | a pier cab that extends to a stopped plane exists (#26). Jah asked on 2026-11-11 for a bridge at every contact stand; not checked against that yet |
| AF | Airport passenger flow: check-in, security, shops, gates, baggage reclaim | merged (#156) |
| PF | One shared, versioned plan format for Studio and the game (`ATR-GOAL.md` step 4) | not started |
| LV | ATR Liveries pack: NS SLT rebuild, then the other trains | in progress in the ATR-Liveries repo (350 LNR, 450 SWR, VIRM done) |
| T0 | Guided look with Jah at the picks-round work | not done |
| T | Full in-game test pass, two players | not started |
| TR | Re-film the trailer; Studio-to-build and earthworks construction shots lead. Last item; gates the public launch | recorder (#58) and scripted shots (#63) merged; re-film not started |

## Open phases

### V1 to V4. Bridges
- V1: a viaduct that follows the rail as laid, curves included: a smooth box-girder deck, square piers on footings, an in-game preview.
- V2: overhead-line masts with arms and wire.
- V3: a suspension span: towers with red lights, the main cable, hangers and railings.
- V4: a tunnel portal in the cliff.
- Each gets dev-panel sliders and a 9/10 on shots. One PR each.

### V1 additions (Jah, 2026-11-11)
- AR: an airport plan can carry a rail station under the terminal or beside the landside road, its exit leading straight to check-in. The station planner builds it as a normal station. Done when: one walk from platform to check-in in a shot sequence.
- SC: the planner picks a class from the spec. A halt gets a shelter and a ticket machine; a hub or terminal gets the full building, concourse and extras. Done when: one shot per class, side by side.
- JB: each contact stand gets a jet bridge from its gate to the plane's door height. Done when: a shot of a parked A320 at a bridge.
- AF: the terminal interior is laid out in walking order: check-in hall, security lanes, airside shops, gate lounges; arrivals through baggage reclaim to landside. Done when: a shot walk through the terminal in that order.

### PF. Plan format
- Studio and the game use one versioned plan format, so the Studio preview is exactly what gets built. Old saved designs still load.

### LV. ATR Liveries
- Gaps no 1.20.1 MTR 4 pack covers: NS VIRM and SLT; UK Class 350/450, 153/156/170, 321/507/508; London Underground S Stock and 2024 Stock; Stepford County Railway classes. Models and textures are built in Blockbench, each with a harsh reviewer pass and a sound profile. Jah reviews each train.

### T. Test pass
- Everything shipped since v1.0.2 checked in game, including two players: pantographs, Station Studio, sitting, chimes and pitch, timetables, passengers, zip lines, the Aurelia UI and every phase above that is still in scope. Bug list cleared.

### TR. Trailer (re-film)
- The trailer is re-filmed. It is the last item on the plan, and the public launch waits for it and for T.
- The dev-only camera recorder makes the clips; it never ships in the release jar. A bench world with ATR-built stations, clips of every generator, and the measured numbers from `docs/perf-launch.md` on screen.
