"""python3 -m unittest discover -s tools/ci

v1.2.0 was released from commit 5a84462b9, whose CI had failed. The gate must refuse that, and anything it can't see.
"""
import unittest

from release_gate import CI_JOBS, RECORDED, ci_problems, evidence_problems, recorded_problems

GREEN = {'status': 'completed', 'conclusion': 'success', 'html_url': 'run'}


def jobs(changed=None):
    return [{'name': name, 'status': 'completed', 'conclusion': (changed or {}).get(name, 'success')} for name in CI_JOBS]


class ReleaseGateTest(unittest.TestCase):

    def test_green_ci_passes(self):
        self.assertEqual([], ci_problems(GREEN, jobs()))

    def test_failed_missing_or_unfinished_ci_is_refused(self):
        self.assertTrue(ci_problems(None, []))
        for run in ({'conclusion': 'failure'}, {'conclusion': 'cancelled'}, {'status': 'in_progress', 'conclusion': None}):
            self.assertTrue(ci_problems({**GREEN, **run}, jobs()), run)

    def test_every_job_must_have_run_and_passed(self):
        for name in CI_JOBS:
            for result in ('failure', 'skipped', 'cancelled', None):
                self.assertEqual(1, len(ci_problems(GREEN, jobs({name: result}))), (name, result))
            self.assertEqual(1, len(ci_problems(GREEN, [job for job in jobs() if job['name'] != name])), name)

    def test_every_recorded_gate_is_needed(self):
        passed = [{'context': context, 'state': 'success'} for context in RECORDED]
        self.assertEqual([], recorded_problems(passed))
        self.assertEqual(len(RECORDED), len(recorded_problems([])))
        for index, status in enumerate(passed):
            others = passed[:index] + passed[index + 1:]
            self.assertEqual(1, len(recorded_problems(others)))
            for state in ('failure', 'error', 'pending'):
                self.assertEqual(1, len(recorded_problems(others + [{**status, 'state': state}])))

    def test_a_success_must_say_who_checked_and_link_to_it(self):
        passed = [{'context': context, 'state': 'success', 'description': 'Jah, two players on a server',
                   'target_url': 'https://example.com/evidence'} for context in RECORDED]
        self.assertEqual([], evidence_problems(passed))
        self.assertEqual([], evidence_problems([{'context': context, 'state': 'failure'} for context in RECORDED]))
        broken = {'description': (None, '', '   ', 42),
                  'target_url': (None, '', '   ', 42, 'not a link', 'https://', 'https://[broken', 'https://host name/path', 'file:///c/x')}
        for index, status in enumerate(passed):
            for key, values in broken.items():
                for value in values:
                    statuses = passed[:index] + [{**status, key: value}] + passed[index + 1:]
                    self.assertEqual(1, len(evidence_problems(statuses)), (key, value))
                self.assertEqual(1, len(evidence_problems([{k: v for k, v in status.items() if k != key}])), key)


if __name__ == '__main__':
    unittest.main()
