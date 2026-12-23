# Station generation

What Station Studio and the in-game station builder have to do, and how that is checked. Current state and open work belong in `HANDOFF.md`, not here.

## Goal
A generated station looks as if someone deliberately designed and built it, from the street to the platform edge. A station that passes validation and visibly looks broken has failed.

## One pipeline
Words and Studio controls become a `StationSpec`, the planner turns it into a `StationPlan`, and preview, build, export and rebuild all read that plan. The same spec, seed and version give the same plan.

- **Scale:** 1.5 blocks per metre. Deviations are deliberate and written next to the dimension (Minecraft needs whole blocks, two-block headroom and climbable stairs).
- **Rooms first:** passenger movement and rooms decide the plan; walls, roofs, openings and furniture follow from the rooms.
- **Real stations** are measured. The data class says which numbers come from maps or drawings and which are estimates from photographs.
- **Invented stations** go through the same room, roof and furniture rules as the real ones. A landmark may add data, not its own building system.

## A plan must have
- Every intended room reachable on foot from the street, and every platform reachable without steps where the station says it has lifts or is level.
- No floating or disconnected blocks, accidental holes, stairs that lead nowhere, windows blocked by walls, painted-on floors, or closed volumes without a purpose. Atriums, roof spaces and structural voids are fine when they are named as such.
- No route through a solid block, and nothing solid in the space a train or a passenger needs.
- Ticket hall, waiting, retail, staff and sanitary rooms in the order a passenger uses them, furnished for that use. No oversized empty rooms and no decoration without a purpose.

## Worlds and edits
- A placed station is never re-planned by an update. Only an explicit rebuild changes it, and undo restores what was there, build by build, also after a restart. What someone else changed or built there since stays.
- Blocks a player changed survive a rebuild at the same place in the station, or the player is told which could not.
- Recipes and saved plans from earlier versions still load.

## Acceptance
- `LayoutValidator` and `StationAudit` report no fault on every preset and on randomly generated specs, and the affected test classes pass on 1.20.1. The code compiles for 1.20.4.
- The built world matches the plan (`/ata_station verify`).
- Same-camera pictures, reference beside result and old beside new: outside, roofless plan, section, player height in the game without shaders. The builder opens them; a fresh reviewer judges them without the builder's score.
- Planning time, preview size and memory are measured on the largest presets and recorded with the machine and the run count.

## When a station comes out wrong
1. Find the rule that built it that way, and which other stations go through the same rule.
2. Correct the shared rule. A landmark's own data changes only when that data is wrong.
3. Add the smallest check that fails on the old code to `StationArchitectureTest`: a station in its list, or an assertion over all of them. Never loosen a check to pass it.
4. Look at the station again from the same cameras, and at stations nobody tuned the rule for: other looks, very short platforms, narrow ones, hubs, random words.
