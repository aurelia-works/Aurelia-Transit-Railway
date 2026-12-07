# PLAN: MTR 4.0.6 fixes + MTR 4.1 features on ATR (1.20.1)

Source to read from: upstream MTR, branch `stonecutter` (4.1.0-beta.2) and branch `4.0.6`. Clone at
`<session scratchpad>/mtr41/src` (may be cleared; re-clone with `--filter=blob:none`). Rebuild by hand on 1.20.1: 4.1 is
Mojang-mapped 1.21 + Elementa, so no cherry-picks except 4.0.6.

## Interview answers (Jah)
- R1 2026-11-23: all phases, one PR each (estimate given: 55-80 h agent time, yes).
- R1: one dark kit for every screen (train screen v2 look). Redo the Dashboard map the way 4.1 does; "probably remove
  the mini map".
- R1: livery grouping = 4.1 style: one row per train family that opens into a list of each livery.
- R1: new saved data under new keys is fine; plain MTR 4.0.5 may show tilted rails flat and advanced signals as normal.
- Mock-up: back to dark mode (v2). Light v3 rejected.

## Phases (agent time)
1. 4.0.6 fixes: vehicle snapping, vehicle jumping during sync, sound references, door holding off, Class 345/377 sounds. ~1 h
2. Small 4.1 features: no riding a vehicle and an entity at once, multi-point bridge/tunnel creators, dyeable PIDS,
   per-train rail sound index, Wikipedia link in the picker. ~3-4 h
3. Dark train picker with family grouping (rows open into liveries). ~5 h
4. Tilting rails and trains. ~10 h
5. Advanced signals (items, colours, rendering). ~6 h
6. Passengers drawn in trains (4.1 part 1). ~4 h
7. Screens in one dark kit: Dashboard map first, then rail editor, station, route, depot, platform, siding, ticket
   machine, vehicle sensor, sign editor. ~25 h
8. Faster text drawing + model drawing rewrite. ~10 h

- R2 2026-11-23: ONE map. The redone Dashboard map (4.1 way) replaces ATR's big map; ATR's extras (explored ground
  saved per world, remembered far network, live trains, map key) move into it.
- R2: DELETE the minimap (MinimapHud + its Map-tab rows), not just hide.
- R2: build the Homes and Landmarks tabs (+~2 h in phase 7).

- R3 2026-11-23: the map opens from the Dashboard item only; remove ATR's map key.
- R3: dark mock-up in the artifact for EACH new screen, Jah approves, then build.
- R3: new order: 1 fixes, 2 small features, 3 train picker, 4 map + homes/landmarks (minimap deleted), 5 tilting,
  6 advanced signals, 7 passengers, 8 the other screens, 9 faster drawing.

- R4: "looks right, go".
- 2026-11-23 dev session: #134's map labels show only for stations near the player (client has no far station data);
  far-station labels go into phase 4's map rewrite (server sends counts per station). Jah's call.
- 2026-11-24 interview: Jah approved the Phase 3 dark grouped train picker design, added Phase 4 (Unified Map + Homes/Landmarks + delete minimap) to the Dec 2 cut, and ordered the screens kit to stay at Phase 8.

## Status
- Phase 1 done: PR #143 (branch `fix/mtr-406-fixes`, worktree `~/.t3/worktrees/mod/mtr-406-fixes`, merge a7ef4f9e5).
  DropIn 1/1, Mqo 12/12. Waits for the dev session (visual proof) like the others.
- Phase 3 mock-up published (artifact 2pcXw2ZjaYniqxx8pMDPK7, board "Train picker · dark, liveries grouped"),
  waiting for Jah's OK.
- Next: phase 2 (small 4.1 features), on its own branch off master.

## Open
- Pre-existing, not fixed (from /code-review on #143): door key can send a second toggle when the protection brake fires
  the same tick (VehicleRidingMovement sendUpdate: `doors` should be `!protectionBrake && ...`); unused `clampPosition`.
