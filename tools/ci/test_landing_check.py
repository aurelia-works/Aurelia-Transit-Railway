"""Run from tools/ci: python -m unittest test_landing_check"""
import json
import unittest
from unittest import mock

import landing_check

COMMIT = 'a' * 40


class LandingCheckTest(unittest.TestCase):

    def passed(self, jobs=landing_check.JOBS, **changed):
        run = {'id': 7, 'event': 'push', 'head_sha': COMMIT, 'conclusion': 'success', 'html_url': 'run', **changed}

        def api(path, *_):
            if path.startswith('actions/workflows/'):
                return json.dumps({'workflow_runs': [run]})
            if path.endswith('/logs'):
                return 'All 27 required tests passed'
            return json.dumps({'jobs': [{'id': n, 'name': name, 'conclusion': 'success'} for n, name in enumerate(jobs)]})
        with mock.patch.object(landing_check, 'api', api):
            return landing_check.passed(COMMIT)

    def test_a_green_push_run_of_the_commit_counts(self):
        self.assertIn('27 game tests passed', self.passed())

    def test_a_pull_request_run_another_commit_and_a_red_run_do_not(self):
        for changed in ({'event': 'pull_request'}, {'head_sha': 'b' * 40}, {'conclusion': 'failure'}, {'conclusion': None}):
            self.assertIsNone(self.passed(**changed), changed)

    def test_every_job_has_to_pass_whatever_else_does(self):
        for job in landing_check.JOBS - {'ata-gametest'}:
            self.assertIsNone(self.passed(landing_check.JOBS - {job} | {'something new'}), job)

    def test_a_run_that_is_still_going_is_waited_for(self):
        going = [{'id': 1, 'status': 'completed'}, {'id': 2, 'status': 'in_progress'}, {'id': 3, 'status': 'queued'}]
        with mock.patch.object(landing_check, 'runs', lambda _: going):
            self.assertEqual({1}, landing_check.finished(COMMIT))


if __name__ == '__main__':
    unittest.main()
