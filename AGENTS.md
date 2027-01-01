# Aurelia Transit Railway

Read by every coding agent (Claude Code loads it through `CLAUDE.md`). Ownership, review, release authority and protected paths: [TEAM.md](TEAM.md). What station generation has to do: [SPEC.md](SPEC.md).

A fork of Minecraft Transit Railway 4.0.5 for Fabric 1.20.1 and 1.20.4. The mod id stays `mtr`, so MTR add-ons and worlds must keep working. The plan and what is open: `PLAN.md`.

## Commands
- Build: `./gradlew setupFiles build -x test`. The jar lands in `build/release/`.
- The Resource Pack Creator page (`website/`, Node 22) is built into the jar only when `website/dist` exists, so build it first for a jar with a working creator: `./gradlew setupWebsiteFiles && npm --prefix website ci && npm --prefix website run build`. CI and the release do this (`.github/actions/creator-page`).
- Compile only (use this while working): `./gradlew setupFiles :fabric:compileJava --offline`.
- MTR unit tests: `./gradlew setupFiles :fabric:test -x runGameTest`.
- Generator tests (ATA): `./gradlew setupFiles :fabric:ataTest --offline --tests '*ClassName'`.
- Game tests run in CI only. Locally they run out of memory, and `:fabric:test` starts them unless the command has `-x runGameTest`.
- Dependency versions are pinned in `gradle.properties`. A newer Fabric Loader or Fabric API is a one-line change there.
- Minecraft 1.20.4 jar: `./gradlew setupFiles build -x test -x ataTest -PminecraftVersion=1.20.4`. Its pins are in `versions/1.20.4.properties`, and it needs `libs/Minecraft-Mappings-fabric-1.20.4-0.0.1-dev.jar`. CI compiles it on every pull request (`build-1204`) and the release attaches both jars. Classes whose Minecraft API differs between the versions are in `fabric/src/mc1.20.1/java` and `fabric/src/mc1.20.4/java` under the same names (`org.mtr.atr.compat` and a few twins). Tests and game tests run on 1.20.1 only.

## Compatibility
- `DropInSignaturesTest` guards the MTR 4.0.5 methods add-ons hook. Do not rename or reshape those methods, and do not add lambdas to the classes it checks, because that renumbers the existing ones.
- Old worlds, saved data and configs must load unchanged. New saved data goes under new keys or in new files.
- Block and item ids never change. Old items that were replaced stay registered.

## How to work
- **One owner, one outcome.** Investigation, implementation, checking and refinement are one task. Carry it to its done-when check. A plan, a document or a first working version is not the end of it.
- **Decide what can be undone.** Choose reversible things yourself and say what you chose. Ask only for what [TEAM.md](TEAM.md) keeps with Jahmeer or what cannot be taken back, and do not ask again for something already approved. If one part is blocked, go on with the rest.
- **Challenge assumptions**, the request's included, with evidence. If a simpler design does the job, build that.
- **Leave less code.** Improve a shared rule before adding a special case. Delete what the change replaces once the replacement is proven and old worlds and saved edits are safe.
- **Bugs:** reproduce first (a failing test, a game test or exact steps), then fix.
- **Checkpoints:** commit locally at every state worth returning to, and keep `HANDOFF.md` able to resume the work.
- **Say what kind of fact it is:** measured, estimated or unknown. Never present an estimate as a measurement.

## Checking
- Match the check to the risk. While working, compile and run the affected test classes. Run wider checks once, when the change is done. CI runs the full suites.
- Evidence stays valid until something it depends on changes. Reuse it instead of repeating an unchanged build, benchmark or review.
- Anything visible is judged by opening the rendered result, from the same camera before and after. Refine it as often as the pictures show something worth fixing: that loop belongs to the builder and is not a review round. Station Studio (offline) is the quick way to get the pictures.
- Screens are designed for a first-time player, about ten years old, who has never used MTR: plain words, one obvious next step, advanced settings one step away. The builder and a second agent go back and forth until both agree the design and the code are as simple as they can be, for at most five rounds. What is still open then goes to Jahmeer.
- Before a release, one agent opens the changed screens and features in the game and says what it saw and what it did not check.
- Formal review is separate and bounded: see [TEAM.md](TEAM.md#independent-review).

## Rule 1: tests
- A new test is allowed when it guards a real failure: a bug that came back, or add-on or saved-world compatibility. It also has to be worth its CI time: no real-time waits and no long sweeps without a reason.
- Never write a test only to get a green run or to cover code you just wrote.
- Never skip, disable or weaken a test to make CI pass. Fix the code. If the behaviour was changed on purpose and the test guards the old behaviour, say so and let Jahmeer decide about the test.

## Landing
- Finished work lands on `master` of `aurelia-works/Aurelia-Transit-Railway` without a pull request: `python "$HOME/.local/share/jahrix-stack/intent-first/tools/land.py" run . BRANCH --push`. It has GitHub run all of CI on exactly the commit that lands ([landing_check.py](tools/ci/landing_check.py)) and moves `master` only when `ci-ok` is green.
- A change needs an independent PASS on its head first ([TEAM.md](TEAM.md)). Only documentation outside the core list in [land.json](.agents/land.json) and tests in new files land without one; the landing refuses the rest.
- Never push to `master` any other way. Never post to upstream MTR or Core: this repository is a fork, and GitHub's comparison links may target upstream.
- Pull requests are for people outside the team. Target `master` here and use the [evidence headings](.github/workflows/pr-evidence.yml) What changed, Testing, Risk and How to revert.

## CI
- [CI](.github/workflows/ci.yml) defines build targets, four ATA shards, game tests, documentation skips and merge queue behavior.
- One coherent change per branch, as a straight line of commits. Nothing is squashed.
