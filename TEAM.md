# Working on ATR

[AGENTS.md](AGENTS.md) covers both Fabric targets, compatibility, tests and the PR destination. AureliaMap lives in `aurelia-works/aureliamap`.

## Ownership and handoff

One owner carries a change through reproduction, implementation and proof. Use separate worktrees for concurrent builders (maximum two). Check current ownership before editing. When authorized, delegate repeatable work with known inputs and outputs or independent review. Keep each bug, feature or refactor with one owner.

Record feature behavior in `SPEC.md`. The agreed acceptance check must pass before completion or merge. Hand off goal, branch, scope, exclusions, acceptance check and result. Keep hashes, next steps, failures and resume command in `HANDOFF.md`. Dispatchers file tasks only. Documentation workers edit only `README.md`, `CHANGELOG.md` and `lang/` translations.

## ATR 1.2 responsibilities

| Owner | Scope |
| --- | --- |
| Astra | Streaming, Simulation Core, runtime stability, hardware scaling, GPU instancing, vehicle behavior, displays, pantographs, animation, passenger systems, add-on compatibility and the Studio–Stratos connection |
| Claude | Architecture, station construction and preset fidelity, fare gates, Blender models, base fleet modernization and visual quality |

Use separate worktrees. Coordinate changes to shared files before editing. Claude owns the station planner and model assets. Astra consumes the existing plan and asset formats. Share the recipe, seed, orientation and expected blocks for construction changes. For fleet changes, share the vehicle ID, part names, pivots, display surfaces and expected movement. Agree on format changes before either side depends on them.

On a shared machine, reserve heavy builds, game runs, renders and benchmarks one at a time. Both builders use the same local lock directory, `~/atr-checks/atr12-heavy.lock`. Acquire it with atomic `mkdir`, write the owner, process ID and task in `owner`, then release it on exit. If occupied, check the owner and continue light work. Never interrupt another run. Mute the test profile and preserve the original system volume.

## Independent review

- Give a fresh read-only reviewer the request, base and head commits, diff, tests and evidence. In T3 Code prefer GPT-6.2 Sol when available and authorized.
- Try to break the change. Report severity (1–3), reproduction, impact and any unverified claims. Record PASS or FAIL with evidence against the exact head. A push needs a fresh verdict. Escalate after three rounds.
- For gameplay changes verify a build and launch with no new errors. For other changes name the affected test classes and `DropInSignaturesTest`. Follow the documentation exception in [CI](.github/workflows/ci.yml).
- Jahmeer controls merges. An agent may merge only with explicit authorization covering that PR, independent PASS, green `ci-ok`, all required checks and reviews, and no outstanding objections. Recheck the head immediately before merging. Never bypass protections.
- Leave visual, architectural and public release decisions with Jahmeer. Stop the affected change if evidence or approval is missing.

Never commit build output, jars, worlds, logs, secrets or environment files. Run `git status --short` before committing.

### Never touch without asking Jahmeer

These change how everything else builds or loads, so a mistake here is not a normal review finding:

- `build.gradle`, `settings.gradle`, `gradle.properties`, `gradle/wrapper/**` — build, dependency and Gradle version.
- `fabric/src/main/fabric.mod.template.json` (generates `fabric/src/main/resources/fabric.mod.json`; version and dependency fields) and
  `fabric/src/perfbench/resources/fabric.mod.json` — what the mod declares it needs and provides.
- `fabric/src/main/resources/*.mixins.json` and `fabric/src/main/resources/mtr.accesswidener` — a bad entry crashes at
  launch, before any test runs.
- `.github/workflows/**` and `.github/actions/**` — CI; a bad change can block every pull request.
- `libs/*.jar` — the Transport Simulation Core the whole mod compiles against.
- `buildSrc/**` — schema generators; a change there silently regenerates source.
- `fabric/ata-test-times.properties` — the CI shard balance.
- `LICENSE`, `NOTICE.md` — licensing.
- Any secrets, tokens or `.env` files.
