"""The landing gate's one step: GitHub checks exactly the commit that is about to land, before master moves.

It pushes HEAD to landing/<commit>, which runs all of ci.yml, waits for ci-ok, prints how many game tests passed and deletes
the branch again. A commit that a push run has already passed is not run twice. A pull request's run never counts: it checks
the merge with master, not the commit. master requires ci-ok, so nothing is bypassed.

  python tools/ci/landing_check.py [COMMIT]    needs git and a signed-in gh
"""
import json
import re
import subprocess
import sys
import time

REPO = "aurelia-works/Aurelia-Transit-Railway"  # written out: this is a fork, and nothing may go to MTR
URL = f"https://github.com/{REPO}.git"
JOBS = {"changes", "build", "build-1204", "ata-unit (1/4)", "ata-unit (2/4)", "ata-unit (3/4)", "ata-unit (4/4)", "ata-gametest", "ci-ok"}
START, LIMIT, PAUSE = 300, 3000, 20  # seconds


def api(path, *more):
    for wait in (5, 20, None):
        done = subprocess.run(["gh", "api", f"repos/{REPO}/{path}", *more], capture_output=True, encoding="utf-8", errors="replace")
        if not done.returncode:
            return done.stdout
        if wait is None:
            sys.exit(f"GitHub does not answer: {done.stderr.strip()[-300:]}")
        time.sleep(wait)


def runs(commit):
    """ci.yml's own runs of exactly this commit, newest first."""
    found = json.loads(api(f"actions/workflows/ci.yml/runs?head_sha={commit}&event=push&per_page=100"))["workflow_runs"]
    return [run for run in found if run["head_sha"] == commit and run["event"] == "push"]


def game_tests(run):
    """How many game tests a green run passed, or None when a job was skipped or failed."""
    jobs = json.loads(api(f"actions/runs/{run['id']}/jobs?per_page=100"))["jobs"]
    if not JOBS <= {job["name"] for job in jobs if job["conclusion"] == "success"}:
        return None
    log = api(f"actions/jobs/{next(job['id'] for job in jobs if job['name'] == 'ata-gametest')}/logs", "--allow-escape-sequences")
    found = re.search(r"All (\d+) required tests passed", log)
    return int(found[1]) if found else None


def passed(commit):
    for run in runs(commit):
        count = game_tests(run) if run["conclusion"] == "success" else None
        if count:
            return f"{count} game tests passed, and every other job: {run['html_url']}"
    return None


def finished(commit):
    """The runs that are over and can't answer any more. One that is still going is waited for: GitHub starts no second one for the same push."""
    return {run["id"] for run in runs(commit) if run["status"] == "completed"}


def wait_for(commit, known):
    began = time.time()
    while time.time() - began < LIMIT:
        new = [run for run in runs(commit) if run["id"] not in known]
        done = [run for run in new if run["status"] == "completed"]
        if done:
            return passed(commit) or sys.exit(f"CI is not green for {commit[:9]}: {done[0]['html_url']}")
        if not new and time.time() - began > START:
            sys.exit(f"CI never started for {commit[:9]}")
        time.sleep(PAUSE)
    sys.exit(f"CI took longer than {LIMIT // 60} minutes for {commit[:9]}")


def main():
    commit = subprocess.run(["git", "rev-parse", f"{(sys.argv[1:] or ['HEAD'])[0]}^{{commit}}"], check=True, capture_output=True, text=True).stdout.strip()
    result = passed(commit)
    if not result:
        branch = f"refs/heads/landing/{commit[:12]}"
        known = finished(commit)
        subprocess.run(["git", "push", "-q", URL, f"{commit}:{branch}"], check=True)
        try:
            result = wait_for(commit, known)
        finally:
            subprocess.run(["git", "push", "-q", URL, "--delete", branch])
    print(result)


if __name__ == "__main__":
    main()
