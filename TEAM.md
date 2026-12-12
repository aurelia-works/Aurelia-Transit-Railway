# Working on ATR

[AGENTS.md](AGENTS.md) covers both Fabric targets, compatibility, tests and the PR destination. AureliaMap lives in `aurelia-works/aureliamap`.

## Ownership and handoff

One owner carries a change through reproduction, implementation and proof. Keep concurrent builders in separate worktrees, at most two. Check current ownership before editing. When authorized, delegate repeatable work with known inputs and outputs or independent review. Keep each bug, feature or refactor with one owner.

For a feature, record the agreed behavior in `SPEC.md`. Give the next owner the goal, branch, scope, exclusions, acceptance check and expected result. Keep hashes, remaining work, failures and a resume command in `HANDOFF.md`. Dispatchers file tasks only. Documentation workers edit only `README.md`, `CHANGELOG.md` and `lang/` translations.

## Independent review

- Give a fresh read-only reviewer the request, base and head commits, diff, tests and evidence. In T3 Code prefer GPT-6.2 Sol when available and authorized. A model preference grants no new permission.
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
