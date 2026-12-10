import copy
import json
import unittest
from release_request import read_request, check_ci, check_version, REPO, BRANCH, WORKFLOW_ID, PR_ID, REPO_ID

class ReleaseRequestTests(unittest.TestCase):
    def setUp(self):
        self.target = "a"*40
        self.request_sha = "b"*40
        self.request = {"versionCode": 12, "source_sha": self.target, "ci_run_id": 123}
        self.run = {"head_sha": self.target, "head_branch": BRANCH,
                    "workflow_id": WORKFLOW_ID, "event": "pull_request",
                    "path": ".github/workflows/android.yml", "repository": {"full_name": REPO},
                    "head_repository": {"full_name": REPO}, "status": "completed", "conclusion": "success",
                    "pull_requests": [{"number": 3, "id": PR_ID,
                                       "head": {"sha": self.target, "ref": BRANCH, "repo": {"id": REPO_ID}},
                                       "base": {"ref": "main", "repo": {"id": REPO_ID}}}]}
        self.jobs = [{"name": n, "status": "completed", "conclusion": "success"}
                     for n in ("build", "verify-grimoire-ui")]
    def test_exact_request(self):
        self.assertEqual((12, self.target, 123), read_request("release/requests/v12.json", json.dumps(self.request)))
    def test_bad_request_rejected(self):
        for changes in ({"versionCode": 11}, {"versionCode": True}, {"source_sha": "main"},
                        {"ci_run_id": 0}, {"extra": True}, {"versionCode": 13}):
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                read_request("release/requests/v12.json", json.dumps(self.request | changes))
    def test_exact_ci(self):
        check_ci(self.run, self.jobs, self.target, self.request_sha)
    def test_unverified_or_foreign_ci_rejected(self):
        for change in ({"head_sha": "b"*40}, {"event": "push"}, {"conclusion": "failure"},
                       {"head_repository": {"full_name": "other/repo"}}, {"pull_requests": []},
                       {"workflow_id": 1}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                check_ci(self.run | change, self.jobs, self.target, self.request_sha)
        for jobs in (self.jobs[:1], self.jobs[:1]+[self.jobs[1] | {"conclusion": "skipped"}]):
            with self.assertRaises(ValueError):
                check_ci(self.run, jobs, self.target, self.request_sha)
    def test_hydrated_pr_head_can_be_exact_request_commit(self):
        run = copy.deepcopy(self.run)
        run["pull_requests"][0]["head"]["sha"] = self.request_sha
        check_ci(run, self.jobs, self.target, self.request_sha)
        # The immutable run SHA is still mandatory, even if the nested PR matches.
        run["head_sha"] = self.request_sha
        with self.assertRaises(ValueError):
            check_ci(run, self.jobs, self.target, self.request_sha)

    def test_unrelated_nested_head_rejected(self):
        run = copy.deepcopy(self.run)
        run["pull_requests"][0]["head"]["sha"] = "c"*40
        with self.assertRaises(ValueError):
            check_ci(run, self.jobs, self.target, self.request_sha)

    def test_wrong_pr_identity_rejected_even_with_matching_sha(self):
        for path, wrong in ((("id",), PR_ID + 1), (("number",), 4),
                            (("head", "ref"), "other"),
                            (("base", "ref"), "other"),
                            (("head", "repo", "id"), REPO_ID + 1),
                            (("base", "repo", "id"), REPO_ID + 1)):
            with self.subTest(path=path):
                run = copy.deepcopy(self.run)
                node = run["pull_requests"][0]
                for key in path[:-1]:
                    node = node[key]
                node[path[-1]] = wrong
                with self.assertRaises(ValueError):
                    check_ci(run, self.jobs, self.target, self.request_sha)

    def test_monotonic_durable_reservations(self):
        check_version(12, [], ["DEVILEYES-release-v11"])
        check_version(13, [], ["DEVILEYES-release-v11"], ["release/requests/v12.json"])
        check_version(14, ["refs/tags/devileyes-release-v13"], [])
        for v in (11, 12, 13):
            with self.assertRaises(ValueError):
                check_version(v, ["refs/tags/devileyes-release-v13"], [])
        with self.assertRaises(ValueError):
            check_version(12, [], ["DEVILEYES-release-v12"])
        with self.assertRaises(ValueError):
            check_version(12, [], [], ["release/requests/v12.json"])
        with self.assertRaises(ValueError):
            check_version(13, ["refs/tags/devileyes-release-vbad"], [])
