# Working on ATR

[AGENTS.md](AGENTS.md) covers both Fabric targets, compatibility, tests and the PR destination. AureliaMap lives in `aurelia-works/aureliamap`.

## Ownership and handoff

One owner carries a change through reproduction, implementation and proof ([how](AGENTS.md#how-to-work)). Check who owns a file before editing it. Concurrent builders use separate worktrees and never the same files. When authorized, delegate repeatable work with known inputs and outputs, and independent review. Do not split one bug, feature or refactor between owners.

Station generation behavior and its acceptance checks are in [SPEC.md](SPEC.md); other features are described in `docs/`. Hand off goal, branch, scope, exclusions, acceptance check and result. Keep hashes, next steps, failures and the resume command in `HANDOFF.md`. Dispatchers file tasks only. Documentation workers edit only `README.md`, `CHANGELOG.md` and `lang/` translations.

### Models
Choose by what the work needs, not by name: a small fast model for lookups and mechanical edits with a clear check, a strong one for design, hard bugs and architectural or engineering judgement. Use only providers Jahmeer has authorized. A reviewer needs a fresh context and enough ability to find what the builder missed.

## ATR 1.2 responsibilities

| Owner | Scope |
| --- | --- |
| Astra | Streaming, Simulation Core, runtime stability, hardware scaling, GPU instancing, vehicle behavior, displays, pantographs, animation, passenger systems, add-on compatibility and the Studio–Stratos connection |
| Claude | Architecture, station construction and preset fidelity, fare gates, Blender models, base fleet modernization and visual quality |

Use separate worktrees. Coordinate changes to shared files before editing. Claude owns the station planner and model assets. Astra consumes the existing plan and asset formats. Share the recipe, seed, orientation and expected blocks for construction changes. For fleet changes, share the vehicle ID, part names, pivots, display surfaces and expected movement. Agree on format changes before either side depends on them.

On a shared machine, reserve heavy builds, game runs, renders and benchmarks one at a time. Both builders use the same local lock directory, `~/atr-checks/atr12-heavy.lock`. Acquire it with atomic `mkdir`, write the owner, process ID and task in `owner`, then release it on exit. If occupied, check the owner and continue light work. Never interrupt another run. Mute the test profile and preserve the original system volume.

## Independent review

- Give a fresh read-only reviewer the request, base and head commits, diff, tests and evidence. Leave out your own score or verdict.
- Try to break the change. Report severity (1–3), reproduction, impact and any unverified claims. Record PASS or FAIL with evidence against the exact head. A push needs a fresh verdict, which covers what changed since the last one.
- Fix substantiated findings without waiting to be asked, and answer the others with evidence. At most three rounds; then report what is still open. Do not repeat a review of an unchanged head.
- For gameplay changes verify a build and launch with no new errors. For other changes name the affected test classes and `DropInSignaturesTest`. Follow the documentation exception in [CI](.github/workflows/ci.yml).
- Reviewed work lands without waiting for Jahmeer (decided 1 January 2027): an independent PASS on the head, no outstanding objection, then [the landing](AGENTS.md#landing), which needs a green `ci-ok` on the exact commit. What is under "Never touch without asking Jahmeer" still needs his yes first. Never bypass protections.
- Inside an approved outcome the owner makes the visual and architectural choices and shows them. Jahmeer has the last word on how it looks, and alone decides on public releases, waived requirements, compatibility breaks and existing worlds. Without that approval, stop the affected part and go on with the rest.

Never commit build output, jars, worlds, logs, secrets or environment files. Run `git status --short` before committing.

### Never touch without asking Jahmeer

These change how everything else builds or loads, so a mistake here is not a normal review finding:

- `build.gradle`, `settings.gradle`, `gradle.properties`, `gradle/wrapper/**` — build, dependency and Gradle version.
- `fabric/src/main/fabric.mod.template.json` (generates `fabric/src/main/resources/fabric.mod.json`; version and dependency fields) and
  `fabric/src/perfbench/resources/fabric.mod.json` — what the mod declares it needs and provides.
- `fabric/src/main/resources/*.mixins.json` and `fabric/src/main/resources/mtr.accesswidener` — a bad entry crashes at
  launch, before any test runs.
- `.github/workflows/**` and `.github/actions/**` — CI; a bad change can block every landing.
- `libs/*.jar` — the Transport Simulation Core the whole mod compiles against.
- `buildSrc/**` — schema generators; a change there silently regenerates source.
- `fabric/ata-test-times.properties` — the CI shard balance.
- `LICENSE`, `NOTICE.md` — licensing.
- Any secrets, tokens or `.env` files.
