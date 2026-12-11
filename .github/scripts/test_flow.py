"""Unit tests for flow.py; run with 'python3 -m unittest discover -s .github/scripts'."""
import unittest
from unittest import mock

import flow

SHA = "1234567890abcdef"


def run(file, event="push", branch="dev/v3.x", name=None, conclusion="success", created="2025-01-01T00:00:00Z"):
    return {"name": name or file, "path": ".github/workflows/" + file, "event": event, "head_branch": branch,
            "status": "completed", "conclusion": conclusion, "created_at": created}


class VerifyChecksTest(unittest.TestCase):
    def verify(self, runs, **kwargs):
        with mock.patch.object(flow, "gh_list", return_value=runs), mock.patch("builtins.print"):
            return flow.verify_checks(SHA, **kwargs)

    def test_matches_workflow_file_rather_than_run_name(self):
        runs = [run("ci.yml", name="Build and release (push)")]
        self.assertEqual(self.verify(runs, workflows=["ci.yml"]), [])

    def test_strips_ref_from_workflow_path(self):
        runs = [dict(run("ci.yml"), path=".github/workflows/ci.yml@refs/heads/dev/v3.x")]
        self.assertEqual(self.verify(runs, workflows=["ci.yml"]), [])

    def test_missing_workflow(self):
        errors = self.verify([run("other.yml")], workflows=["ci.yml"])
        self.assertEqual(errors, ["Not completed on %s: ci.yml (missing)" % SHA[:10]])

    def test_filters_events_and_branch(self):
        runs = [run("ci.yml", event="pull_request", branch="dev/v3.x", created="2025-01-02T00:00:00Z"),
                run("ci.yml", event="push", branch="feat/v3.x/x", created="2025-01-03T00:00:00Z"),
                run("ci.yml", event="push", branch="dev/v3.x", conclusion="failure")]
        errors = self.verify(runs, events=("push", "workflow_dispatch"), branch="dev/v3.x", workflows=["ci.yml"])
        self.assertEqual(errors, ["Failed on %s: ci.yml" % SHA[:10]])

    def test_failure_in_other_workflow_not_masked(self):
        runs = [run("script-tests.yml", event="pull_request", conclusion="failure"),
                run("pr-changelog-check.yml", event="pull_request", created="2025-01-02T00:00:00Z")]
        errors = self.verify(runs, events=("pull_request",), all_workflows=True)
        self.assertEqual(errors, ["Failed on %s: script-tests.yml" % SHA[:10]])

    def test_ignore_matches_workflow_file(self):
        runs = [run("fod.yml", event="pull_request", name="Fortify on Demand Scan (pull_request)",
                    conclusion="failure")]
        self.assertEqual(self.verify(runs, events=("pull_request",), all_workflows=True, ignore=r"^fod\.yml$"), [])


class ScanOverridesTest(unittest.TestCase):
    def test_scans_from_latest_production_release_tag(self):
        args = mock.Mock(ref="HEAD")
        with mock.patch.object(flow, "git", return_value="v3.31.1") as git, \
                mock.patch.object(flow, "override_errors", return_value=[]) as override_errors, \
                mock.patch.object(flow, "summary"), mock.patch("builtins.print"):
            flow.cmd_scan_overrides(args)

        git.assert_called_once_with("describe", "--tags", "--match", "v[0-9]*.[0-9]*.[0-9]*", "--abbrev=0", "HEAD")
        override_errors.assert_called_once_with("v3.31.1..HEAD")


class PublishReleaseTest(unittest.TestCase):
    def test_requires_scan_for_release_pr_branch(self):
        sha = "1234567890abcdef"
        branch = "release-please--branches--rel/v3.x"
        pr = {"number": 42, "title": "Release 3.32.0",
              "head": {"sha": sha, "ref": branch}}
        args = mock.Mock(branch="rel/v3.x", actor="reviewer", override_reason=None, timeout=0)
        with mock.patch.object(flow, "require_permission"), \
                mock.patch.object(flow, "gh_list", return_value=[pr]), \
                mock.patch.object(flow, "verify_checks", return_value=[]) as verify_checks, \
                mock.patch.object(flow, "merge"), mock.patch.object(flow, "summary"):
            flow.cmd_publish_release(args)

        verify_checks.assert_called_once_with(
            sha, events=("pull_request",), branch=branch,
            workflows=("changelog-override-scan.yml",), all_workflows=True, timeout=0)


if __name__ == "__main__":
    unittest.main()
