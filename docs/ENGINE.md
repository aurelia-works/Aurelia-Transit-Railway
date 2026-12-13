# The simulation engine jar

`libs/Transport-Simulation-Core-0.0.1.jar` is MTR's simulation engine (Transport Simulation Core): trains, depots,
signals, departures and saved data. Since 2026-11-23 we build it ourselves from our fork,
[aurelia-works/Transport-Simulation-Core](https://github.com/aurelia-works/Transport-Simulation-Core), on branch
`atr`. That branch starts at upstream commit `ecde724` (2025-10-14), the commit the jar MTR shipped came from.

## Rebuilding the jar

The fork's `atrJar` task does the build. It first builds the Transport System Map website (`npm ci` and
`npm run build` in `website/`) and bakes it into `WebserverResources`, and stops if the site is missing. It then copies the sources, points fastutil and Gson at the Shadow-Libraries
copies (`org.mtr.libraries.*`), swaps the few Java 21 calls for Java 17 forms, and turns records into classes with
public fields, as the old jar had them. It then compiles for Java 17 against ATR's own `libs/Shadow-Libraries-*.jar`.

```sh
cd <fork checkout, branch atr>
./gradlew generateJavaSchemaClasses atrJar -PatrLibs=<ATR repo>/libs
cp build/atr/libs/Transport-Simulation-Core-0.0.1.jar <ATR repo>/libs/
```

The fork's build needs JDK 21 and Node 20.19 or newer to run. The jar it makes runs on Java 17.

The 2026-11-23 jar was built without the website, so the map page came up empty until the 2026-11-30 rebuild.
`EngineWebMapTest` fails if a rebuilt jar has no map website.

## How the first build was checked against the jar MTR shipped

- Classes and methods match. The differences:
  - Helper code that Java adds automatically. The new jar has no `Outer$1` helper classes (9 of them, such as
    `Depot$1`). They are empty: Java 8 needed them to reach private constructors of inner classes, Java 11 and later don't.
  - Inner code (lambdas) nested in other lambdas is named after its method instead of `lambda$null$`, with the same
    numbers. The numbers change only in `MessagePackWriter`.
  - Six data classes have public fields again, as in the old jar (`Vector`, `LatLon`, `Connection`,
    `IndependentConnection`, `Request`, `Simulator.FileLoaderHolder`).
- Every method makes the same calls, apart from differences in how javac compiles code: string joining, null checks,
  closing resources, and private calls. Two classes differ beyond that, and both behave the same:
  - `ConnectionScanAlgorithmProcessor` adds a `Long` through `add(Long)` instead of `add(long)`.
  - `MessagePackWriter` calls its private `serializePart` directly instead of through a wrapper.
- ATR compiles, and `:fabric:test -x runGameTest` passes: 355 tests, 0 failures, `DropInSignaturesTest` included.
- A real world (24 stations, 53 platforms, 7 sidings, 13 routes, 20 depots, 18 lifts, 305 rails; 440 objects) gives
  the same JSON and the same save-file bytes with both jars.

## What the bundled jar holds now (ATR 1.2)

The jar is the 2026-12-12 jar (fork PR #8) with only the classes changed by fork PRs #9 to #18 swapped in. The classes
to swap are the ones whose bytes differ between a clean `atrJar` of `atr` and one of `atr` with the PRs merged, so
nothing else changes. Classes swapped: `Simulator`, `Rail`, `Client`, `Data`, `SidingPathFinder`, `FileLoader`,
`MessagePackReader`, `ServletBase`, `LegacyRailLoader`, their inner classes, and the new `PathFindingBudget` and
`BulkArraySet`.

- #9 `Simulator.skipTime`: ATR's `EngineLagMixin` skips a single player pause instead of catching up on it.
- #10 the clock stepping back never runs a tick with negative time; a step back of over a second moves the simulation
  clock to now instead of freezing vehicles.
- #11 MessagePack integers stored in decimal fields are read.
- #12 web responses are written in one call.
- #13 save round trip tests (tests only).
- #14 signal block updates are checked only on rails whose reservations changed.
- #15 one 5 ms path finding budget per simulator tick, shared by every depot, siding and ATR waypoint route.
- #16 the autosave's change check is cheaper.
- #17 save files are written to a temporary file and moved into place, and failed writes and deletes are retried.
- #18 loading a world adds saved objects in one step (50,000 rails: about 16 s to 1.7 s).

`FileLoader` now also carries `atr` commit `9d17202` (threaded loading results kept in a list), which the old jar was
built before. Saves written by the old and the new jar are byte-identical, and each jar loads the other's saves
unchanged.

To rebuild: merge the PRs above on `atr`, run `atrJar` on that and on plain `atr`, then copy the classes that differ
into the old jar with `backport.py` (kept with the PR's evidence).

## Rules

- Any change to the engine goes to the fork's `atr` branch as a PR. Then rebuild this jar in the same ATR PR.
- Old worlds must load unchanged, and MTR add-ons must keep working. Keep method names, keep public fields public,
  and don't add lambdas before existing ones in classes that ATR mixins target (`Siding`, `Depot`, `Vehicle`,
  `VehicleExtraData`, `PathData`, `SidingPathFinder`).
