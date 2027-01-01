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

## What the bundled jar holds now (ATR 1.2.1)

The jar is one full `atrJar` of the fork commit `ed90c5d`, sha256
`4a99b13a8d8a13e537c472c5fa638b58624adb0fa22f6aad96771c8f8e1cd5f0`. No classes are swapped in by hand any more. That commit is `86f313d`
([#22](https://github.com/aurelia-works/Transport-Simulation-Core/pull/22), same files as `2c1a280`) with one fix on top. `2c1a280` is `atr` at
`af59cd4f3` with the heads of these pull requests merged, plus two commits that fix defects found while reviewing #17:

- #11 (`d7f812457`) MessagePack integers stored in decimal fields are read.
- #13 (`84831651e`) save round trip tests (tests only).
- #16 (`6a9f10bf3`) the autosave's change check is cheaper.
- #17 (`0e0c64f2f`) save files are written to a temporary file and moved into place, and failed writes and deletes are retried.
- `a4cc493`, `083658b` an edit is also saved while a backup or a virus scanner reads the file, which Windows refuses to replace.
  Temporary files go directly in the data folder, because MTR 4.0.5 loads every file in the id folders: one left there by a
  crash became a second, cut off object after going back to it.
- #18 (`f0401b57e`) loading a world adds saved objects in one step (50,000 rails: about 16 s to 1.7 s).
- #20 (`61da02d`, here as `fc11533` and `ed525d9`) a train half a timetable or more behind (ten minutes for most depots, whose timetable
  repeats every in-game day) was taken for an early one and stood at the platform with its doors open until the timetable came round. A train is now held for being early by at most two minutes; beyond
  that it runs as if on time. Against the jar of `6ba9ff4c0` this changes one entry of the 359, `Vehicle.class`.
- `85f71eb` a save that fails keeps the old file. When Windows refused the move, `0e0c64f2f` emptied the file before writing into it, so a failed write or a
  killed game lost the object.
- `2c1a280` the autosave compares 64-bit hashes. Two edits with the same 32-bit hash ("Platform 1a" and "Platform 2B") counted as no change and were not saved.
  Against the jar of `d1a1896` these two change `FileLoader` and nothing else.
- `ed90c5d` trains that are spread over a line at once ("Instant deploy", the Line Builder) never block each other for good. While a day is run
  through they pass through each other, and at about one moment in eighteen two ended on the same track or one in the other's only way out.
  Against the jar of `2c1a280` this adds `Siding.holdTrack`, `Vehicle.isOnHeldTrack` and `holdTrack` and private helpers; no method or lambda changed its name.
- #21 (`99cef81`, here as `d1a1896`) a siding joined straight to a platform has a path out and back; it was "path not found" before. Against the
  jar of `ed525d9` this changes `SidingPathFinder` and its inner `PositionAndAngle`, nothing else.

Compared with the jar of ATR 1.2.0, which was put together from classes of several builds, it also brings what `atr` already had:

- #4 depot departures that never end, and heights that were not a number: rails between nodes stacked vertically and curves at
  the largest vertical radius. ATR's roads have a copy of that rail maths (`road/geom/mtr/RailMath`), which changes with it;
  `RailMathOracleTest` fails when the two differ.
- #5, #7 clean-ups, and index -1 for the "previous stop" at the first stop.
- #6 the speed limit at the start of a path. When a path starts with two or more rails on which trains can't accelerate, the
  old engine took the limit from the end of the path, so a train could leave a 40 km/h siding at 160 km/h.

No class, method or field of the old jar is missing, apart from the private `FileLoader.writeFile` and two lambdas (`DataRequest.lambda$getData$6`,
`DataResponse.lambda$write$5`) that took another form with #5; no known add-on hooks these three. The private `FileLoader.fileHashes`
and `FileLoader.getHash` hold a `long` instead of an `int` since `2c1a280`. Two real worlds are saved byte-identical by both.

ATR keeps its own limit of 0 to 240 for depot frequencies (`DepotFrequencyLimit`, `ClockFaceTimetableMixin`). The engine now also
stops at 240 departures an hour, so whether ATR still needs its own can be looked at in a later release.

The jar before #20 (`6ba9ff4c0`) was built twice from its commit, in two folders with different line endings, 358 of the 359 entries are byte-identical, all of the
engine's code included. The other one is `WebserverResources`, the baked-in map website: it has the same size, but its embedded
web font styles differ. So compare a rebuilt jar entry by entry, not by its hash.

## Rules

- Any change to the engine goes to the fork's `atr` branch as a PR. Then rebuild this jar in the same ATR PR.
- Old worlds must load unchanged, and MTR add-ons must keep working. Keep method names, keep public fields public,
  and don't add lambdas before existing ones in classes that ATR mixins target (`Siding`, `Depot`, `Vehicle`,
  `VehicleExtraData`, `PathData`, `SidingPathFinder`).
