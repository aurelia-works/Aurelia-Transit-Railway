# Plan: airport runways and lights from real airports

Branch `feat/airport-real-runways`. Brief 5 of 2026-11-30. Jah said build it (option 1) the same day; what was built and
what was left is under [Built](#built) at the end. The evidence is the 40-airport table in [research/airport-runways-top40.md](research/airport-runways-top40.md);
the numbers below cite it. The build stacks on PR #226 (raised edge lamps), which should merge first.

## What the table says the planner gets wrong today

| Real airports (table) | The planner today |
|---|---|
| Two runways are usually a **close pair** (21 of 40), in three spacing clusters: ~205–250 m, ~290–390 m, ~400–550 m. Hubs set two close pairs 1.3–2.6 km apart; wide-only pairs are 1.3–2.1 km. | One fixed spacing: 353 blocks (235 m) on code E (`AirportGeometry.REAL.runwayGap`). `MAX_RUNWAYS` is 2. |
| Crossing runways at 10 of 40, all older airports; no post-1990 airport has one. | None. |
| End-around taxiways at 11 airports, centreline at least 457 m past the runway end, sometimes sunken. | `endAround()` already runs round both ends for the second runway, right at the site margin. |
| Rapid exits at 30°, first at 1,600–1,800 m from the threshold, then every 300–600 m; often paired both directions (DXB, ICN, AMS). | Two exits at a quarter and three quarters of the length (`rapidExits()`), one direction. |
| Edge lights every 60 m (AMS 30 m on some runways), raised on a short frangible stand 0.36 m high. | Every 90 blocks (60 m); raised lamps from #226. Judges called the spacing gappy. |
| Runway centreline lights every 15 m on nearly every main runway, white then red/white from 900 m out, red for the last 300 m. | None: the centreline is paint only. |
| Touchdown zone lights: 900 m of barrettes either side of the centreline (half the runway when short). | None (paint bars only). |
| Approach lights: 900 m ICAO CAT I/II/III with barrettes and flashers, or ALSF-2 730 m / MALSR 430 m in the US. | One simple bar: a lamp every 3 cells for 18 cells and one crossbar, on runway 0 only (`approachLights()`). |
| Taxiways: green in-pavement centreline every 15 m (7.5 m on curves) is the main guidance; blue edge lights mostly on curves (every non-US airport checked). | Green every 45 blocks (30 m) and blue edges every 90 blocks on straights too (`taxiMarks()`). |

## The one decision first: scale

The plan holds every block in memory, so a new plan's runway is capped at 1,200 blocks (800 m, `MAX_PLANNED_RUNWAY_LENGTH`). Real
main runways are 3–4.4 km, and a 900 m approach system is longer than the whole game-scale runway.

1. **Recommended: real cross-section, game-scale length.** Widths, pair spacing, taxiway separation and every light spacing are
   true at 1.5 blocks a metre. Things laid out *along* the runway (rapid exits, touchdown zone, approach lights, the red
   end zone) are placed as fractions of the real 3.5 km runway, scaled to the planned length, with the real spacing between lights
   kept. A 900 m approach system becomes a 300 m one with the same bars and lights per bar.
2. True length on request ("real size"), lifting the cap. Needs the plan to stop holding every block (a streamed build), which is
   a separate engine task.
3. Keep today's scale everywhere and only change lights. Cheapest, but the layouts stay generic.

## Steps (after go)

Each step is its own commit on this branch, compiled with `./gradlew setupFiles :fabric:compileJava --offline`; Jah's Claude
Code session runs the airport tests and Studio shots at the end. Times are rough agent time.

1. **Layouts in `AirportSpec` and `AirportWords`** (~1 h). A `layout` word: `single`, `close pair` (default spacing 320 m, the
   ATL/DXB/CDG cluster; words may give 210–550 m), `wide pair` (1,400 m, LHR/SIN/HKG; capped by memory, see the open question),
   `crossing` (a second runway at 90° across the first, the SFO/JFK pattern). Old descriptions keep today's layout: the new word
   only changes a plan when it is typed. `MAX_RUNWAYS` stays 2 in this branch; two close pairs (the ATL/DFW hub) is a later step.
2. **Geometry in `AirportGeometry`** (~2 h). Pair spacing from the layout; the crossing runway as a second runway area across the
   first with its own shoulders, links and hold lines; `endAround()` moved out to 457 m (685 blocks, scaled per option 1) past
   the runway end for a close pair; `rapidExits()` placed as on DXB/ICN (first at about 45% of the length, then every ~15%), at
   30°, in both landing directions where the taxiway side allows.
3. **Lights in `PlanAirport`** (~2 h).
   - `runwayMarks`: edge lamps every 30 m (45 blocks), as AMS does, which also fixes the "gappy" note on #226; in-pavement
     centreline lights every 15 m (23 blocks), white, then red/white from 900 m (scaled) before the end, then red.
   - New `touchdownLights`: barrettes of three either side of the centreline every 30 m along the first 900 m, scaled, or half the
     runway when short (FAA rule in the table).
   - `approachLights`: a real system by category word (`CAT I`, `CAT II/III` or US `ALSF-2`/`MALSR`): centre row of 5-light bars
     every 30 m, the 300 m crossbar, CAT II/III red side barrettes for the inner 270 m; on every runway end that lands, not only
     runway 0.
   - `taxiMarks`: green centreline every 15 m (7.5 m on curves and rapid exits); blue edge lamps on curves and link mouths, on
     straights only with the word `blue edge lights` (the US look).
4. **New blocks in `AirportBlocks`** (~1.5 h). New ids only; every old light block stays registered. In-pavement runway
   centreline light (white, red/white, red as block states of one block), touchdown barrette, approach light bar head, sequenced
   flasher. Models from real fittings (FAA L-850A/B inset lights, L-850B TDZ), lens textures like #226's, loot, lang, recipes.
5. **Checks in `LayoutValidator` and `AirportAudit`** (~1 h). Validator: inset lights stay allowed on runway pavement, approach
   light posts on the grass and in the runway end safety area only. Audit: report the layout found (close or wide pair, crossing),
   pair spacing, centreline light spacing, touchdown zone length, approach system length and category, rapid exit angle.
6. **Switches** (~0.5 h). `AirportFeatures` buttons on the airport wrench for runway centreline lights, touchdown zone lights,
   approach system (off / simple / full) and taxiway blue edges, each with its "no …" word.
7. **Presets in `AirportPresets`** (~0.5 h). Close pair (Dubai-style, 384 m), crossing pair (San Francisco-style 28/01 pattern),
   CAT III hub runway (Incheon-style lighting). Names say "-style", the runways are not real copies.
8. **Docs** (~0.5 h). `docs/airport-references.md` tables for the new lights and layouts, with the table's sources.

Total about 9 hours of agent time, plus the test and Studio pass.

## Tests

Existing tests whose expected numbers change with the requested change: `AirportPlanTest`, `AirportReviewFixesTest` and the
other `Airport*Test` classes in `fabric/src/ataTest`. Only expectations the change asks for move; nothing is weakened. New tests
only where they guard a real failure: old descriptions plan the same layout (saved-world compatibility), and the crossing
runway's pavement stays one connected area per runway in the audit.

## Out of scope

Real headings (runways still lie the way the player faces), runway lengths over the memory cap, more than two runways, sunken
end-around taxiways, signs beyond today's hold signs.

## Open questions for Jah

1. Scale: option 1 (recommended), 2 or 3?
2. A wide pair at the real ~1.4 km is about 2,100 blocks across the plan. Allow it, or cap the wide pair at about 800 m?
3. Should old saved airports pick up the new lights when they are planned again (as #226 does for raised lamps), or keep the old
   flush lights until the words ask?

## Built

Option 1, on full-size (code E) airports only: a game-scale airport plans exactly as before. Old descriptions plan the same
layout; every new word changes a plan only when it is typed, and every new light has a "no …" switch on the airport wrench.

- **Words**: `close pair`, `wide pair`, `N m apart` (210–800 m, clamped with a warning), `cat i` / `cat iii`,
  `no centreline lights`, `no touchdown lights`, `no blue edge lights`.
- **Geometry**: pair spacing from the words; the end-around taxiway 457 m out (scaled); rapid exits at 45/60/75% in both
  directions; an approach area of grass past each end, so a full-size footprint is longer than before.
- **Lights**: edge lamps every 30 m; centreline lights every 15 m with the red/white and red zones; touchdown zone barrettes;
  approach lights at both ends of every runway with the PAPI kept beside the first; green taxiway centreline every 15 m.
- **Blocks**: new `runway_centreline_light` and `runway_centreline_light_red` (in-pavement, glowing). No old id changed.
- **Audit**: its pass line on a full-size airport reports the spacing, light spacing, touchdown zone, approach length and exits.
- **Presets**: Dubai-, Atlanta- and Incheon-style pairs.

Answers taken for the open questions: wide pair capped at 800 m; old full-size airports pick up the new lights when planned again
(as #226 does), and keep blue taxiway edges unless the words say `no blue edge lights`.

Not built: the crossing runway, sequenced flashers, separate barrette and approach-bar blocks (the centreline light blocks are
used), 7.5 m green lights on curves, a validator rule for approach lights, and the US ALSF-2/MALSR systems.
