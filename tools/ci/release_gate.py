#!/usr/bin/env python3
"""Refuse a release whose exact commit hasn't passed the release candidate gate (docs/regression.md).

    python3 tools/ci/release_gate.py <commit>

Needs the gh CLI, signed in (GH_TOKEN in a workflow), and only reads. Anything missing, unfinished, skipped or unreadable
counts as a failure. release.yml runs this before it builds.
"""
import json
import os
import subprocess
import sys

REPO = os.environ.get('GITHUB_REPOSITORY', 'aurelia-works/Aurelia-Transit-Railway')

# Every job of ci.yml, by the name GitHub gives it. A push to master runs them all, so a skipped one is a failure too.
CI_JOBS = ('changes', 'build', 'build-1204', 'ata-unit (1/4)', 'ata-unit (2/4)', 'ata-unit (3/4)', 'ata-unit (4/4)', 'ata-gametest', 'ci-ok')

# The gates no workflow can check. Whoever checked one records it on the commit (docs/regression.md says how).
RECORDED = {
    'release-gate/reviews': 'every merged PR has an independent PASS on its head',
    'release-gate/engine-jar': "the engine jar matches the engine branch's CI-green head",
    'release-gate/benchmarks': 'no benchmark regression beyond noise',
    'release-gate/in-game': 'the two-player in-game checks were run',
}


def ci_problems(run, jobs):
    """What is wrong with the newest CI run of the commit on master (None when there is none) and its jobs."""
    if run is None:
        return ['ci.yml never ran for this commit on master']
    problems = []
    if run.get('status') != 'completed' or run.get('conclusion') != 'success':
        problems.append(f"CI run {run.get('html_url')}: {run.get('status')}, {run.get('conclusion')}")
    results = {}
    for job in jobs:
        results.setdefault(job.get('name'), []).append(job.get('conclusion') or job.get('status'))
    for name in CI_JOBS:
        if results.get(name) != ['success']:
            problems.append(f"CI job {name}: {', '.join(map(str, results.get(name, ['missing'])))}")
    return problems


def recorded_problems(statuses):
    """Which recorded gates the commit lacks. GitHub gives the newest status of each context."""
    states = {status.get('context'): status.get('state') for status in statuses}
    return [f"{context}: {states.get(context) or 'missing'} ({meaning})" for context, meaning in RECORDED.items() if states.get(context) != 'success']


def api(path):
    return json.loads(subprocess.run(['gh', 'api', f'repos/{REPO}/{path}'], check=True, capture_output=True, encoding='utf-8').stdout)


def main(commit):
    runs = api(f'actions/workflows/ci.yml/runs?head_sha={commit}&event=push&branch=master&per_page=100')['workflow_runs']
    run = max(runs, key=lambda r: r['run_number'], default=None)
    jobs = api(f"actions/runs/{run['id']}/jobs?filter=latest&per_page=100")['jobs'] if run else []
    statuses = api(f'commits/{commit}/status?per_page=100')['statuses']
    print(f'Release gate for {commit}')
    if run:
        print(f"CI run: {run['html_url']}")
    for status in statuses:
        if status['context'] in RECORDED:
            print(f"{status['context']}: {status['state']}, {status['description']} {status['target_url'] or ''}")
    problems = ci_problems(run, jobs) + recorded_problems(statuses)
    if problems:
        sys.exit('Not released:\n- ' + '\n- '.join(problems))
    print('Every gate passed')


if __name__ == '__main__':
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
