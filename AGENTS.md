# Aurelia Transit Railway

Read by Claude Code (through `CLAUDE.md`), Codex, Gemini and other agents.

Roles, handoffs and the paths that need Jahmeer's permission: [TEAM.md](TEAM.md).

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

## Rule 1: tests
- A new test is allowed when it guards a real failure: a bug that came back, or add-on or saved-world compatibility. It also has to be worth its CI time: no real-time waits and no long sweeps without a reason.
- Never write a test only to get a green run or to cover code you just wrote.
- Never skip, disable or weaken a test to make CI pass. Fix the code.
- Run the affected test classes once when the change is done. CI runs the full suites.

## Pull requests
- Target `aurelia-works/Aurelia-Transit-Railway` on `master`. Confirm the repository before opening the PR and return its URL. GitHub's branch comparison links may target upstream MTR. Never post there or to upstream Core.
- Use T3 Code PR tools when available. The CLI equivalent is `gh pr create -R aurelia-works/Aurelia-Transit-Railway --base master`.
- Never merge locally into `master` or push to it. Follow [TEAM.md](TEAM.md) for delegation and merge authority.

## CI
- [CI](.github/workflows/ci.yml) defines build targets, four ATA shards, game tests, documentation skips and merge queue behavior. Check the actual event and `ci-ok` before merging.
- Use the [evidence headings](.github/workflows/pr-evidence.yml) What changed, Testing, Risk and How to revert.

## How to work
- One session, one task. One phase or fix per branch and PR; merge commits, never squash.
- Bugs: reproduce first (a failing test that already exists, a game test, or exact steps), then fix.
- Anything visible is judged from same-camera before and after shots, not from passing tests. Station Studio (offline) is the quick way to get them.
- Review findings: fix what is both likely and harmful. Skip rare, made-up scenarios, and do not run the same review again and again.
- Keep changes small and in the style of the code around them.
