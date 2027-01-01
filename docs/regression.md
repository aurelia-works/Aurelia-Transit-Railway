# Regression strategy

How ATR keeps what already works working, and keeps proven speed-ups from coming back slow. Read with AGENTS.md (Rule 1) and TEAM.md (independent review).

## Three layers

| Layer | What it catches | Where it runs | Gates a merge |
|---|---|---|---|
| 1. Contract guards | Add-on hooks, registry ids, saved data, old worlds | CI on every landing and pull request | Yes |
| 2. Behaviour tests | A bug that came back; broken station plan rules | CI on every landing and pull request | Yes |
| 3. Benchmarks and in-game checks | Frame time, tick time, memory, anything you see or hear | On demand, locally or in a cloud session | No: they are evidence in the commit message or the review |

Docs-only PRs skip every CI job. With `MERGE_QUEUE=on`, game tests run in the merge queue instead of on the PR (`ci.yml`).

Timing never gates CI. Shared runners vary by 2–3x, so a timed assertion is either flaky or too loose to catch anything. Speed is guarded by recorded numbers (layer 3) and, where possible, by counting work instead of timing it (layer 2).

## 1. Contract guards (keep, never weaken)

- `DropInSignaturesTest` and `DropInLambdaBodiesTest` (`fabric/src/test/java/org/mtr/test`): the MTR 4.0.5 members and lambda bodies add-ons hook.
- Registry snapshot (`fabric/src/gametest/resources/atr/registry-snapshot.txt`, checked by the game tests): every block, item, block entity and entity id with its properties. Adding is fine; removing or reshaping fails.
- `RailNodeGameTests`: rail nodes from MTR 4.0.5 worlds load at their saved angle.
- Engine save round trip (`SaveRoundTripTests`, in the Transport Simulation Core repo): every saved field of every saved type survives save, load, save, and an autosave right after a load writes nothing.
- Both Minecraft targets compile before every landing (`build`, `build-1204`).

A change that needs one of these to move (for example excusing an MTR member) is Jah's decision, asked once, with the reason.

## 2. Behaviour tests

- A fix lands with the test that failed before it, where a test can show it (Rule 1). If only the game can show it, the commit message lists exact in-game steps instead.
- Station and generator plans: ATA tests check plan rules (the layout validator and station audit), not exact blocks. There are no saved reference plans yet, so a planner change that keeps the rules passes CI. Its review shows the effect with before and after block counts and same-camera renders.
- Speed-ups that remove work get a work-count guard when the count is deterministic: for example "an idle tick checks only rails with reservations" counts rails visited, not milliseconds.

## 3. Benchmarks and in-game evidence

- Engine (Transport Simulation Core repo, being added): a benchmark runner outside `test` covers the measured hot paths (rail tick with 10k rails and 4 clients, path finding after Generate, autosave at 10k rails, web map response). It prints one fixed-format table, and the repo keeps a baseline file. A change that touches a hot path runs it before and after and its review has both tables.
- Game: `./gradlew :fabric:runPerfbench` (dev only, never in the release jar) writes `perfbench.txt`; committed results live in `docs/perf/`. Jah's in-game agent runs it for render and streaming changes, same scene, same settings, before and after.
- Visible changes: same-camera before and after shots (Station Studio offline, or in game), judged by Jah (TEAM.md). Never judged from passing tests.
- A number counts as evidence only with its machine, scene and run count.

## Release candidate gate

A candidate is ready when, on its exact commit: `ci-ok` is green; every change that landed has an independent PASS on its head where the landing asks for one; the engine jar in `libs/` matches the integrated engine branch's CI-green head; benchmark tables show no regression against the baseline beyond run-to-run noise; and Jah's in-game agent has run the open in-game checks with two players. Cloud builds alone never certify gameplay.

`release.yml` enforces this: a `v*` tag builds nothing until `tools/ci/release_gate.py` finds a green CI run on `master` for the tag's exact commit, with every job run and passed, and the other four gates recorded on that commit as statuses. Anything missing, unfinished or skipped stops it. Whoever checked a gate records it, with a link to the evidence:

```sh
gh api repos/aurelia-works/Aurelia-Transit-Railway/statuses/<commit> -f state=success \
  -f context=release-gate/reviews -f description='<who checked, and what>' -f target_url='<evidence>'
```

The contexts are `release-gate/reviews`, `release-gate/engine-jar`, `release-gate/benchmarks` and `release-gate/in-game`. A gate Jah decides to waive is recorded the same way, with the reason in the description. To see what a commit still lacks: `python3 tools/ci/release_gate.py <commit>`. Publishing by hand on GitHub goes around the workflow, so don't.
