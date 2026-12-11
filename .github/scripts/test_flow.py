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


class ReviewStatusTest(unittest.TestCase):
    def review(self, user, state, commit_id=SHA):
        return {"user": {"login": user}, "state": state, "commit_id": commit_id}

    def test_requires_write_access_for_current_head_approval(self):
        reviews = [self.review("reader", "APPROVED"), self.review("maintainer", "APPROVED")]
        with mock.patch.object(flow, "gh_list", return_value=reviews), \
                mock.patch.object(flow, "permission", side_effect={"reader": "read", "maintainer": "write"}.get):
            self.assertEqual(flow.review_status({"number": 42}, SHA), ("maintainer", []))

    def test_approval_for_an_older_head_does_not_count(self):
        reviews = [self.review("maintainer", "APPROVED", commit_id="old-head")]
        with mock.patch.object(flow, "gh_list", side_effect=[reviews, []]), \
                mock.patch.object(flow, "permission") as permission:
            self.assertEqual(flow.review_status({"number": 42}, SHA), (None, []))
        permission.assert_not_called()

    def test_latest_write_access_review_must_not_request_changes(self):
        reviews = [self.review("maintainer", "APPROVED"),
                   self.review("other-maintainer", "APPROVED"),
                   self.review("maintainer", "CHANGES_REQUESTED", commit_id="old-head")]
        with mock.patch.object(flow, "gh_list", return_value=reviews), \
                mock.patch.object(flow, "permission", return_value="write"):
            self.assertEqual(flow.review_status({"number": 42}, SHA),
                             (None, ["PR #42 has active changes requested by @maintainer"]))

    def test_comments_and_drafts_do_not_replace_latest_submitted_decision(self):
        reviews = [self.review("maintainer", "APPROVED"),
                   self.review("maintainer", "COMMENTED"),
                   self.review("maintainer", "PENDING")]
        with mock.patch.object(flow, "gh_list", return_value=reviews), \
                mock.patch.object(flow, "permission", return_value="write"):
            self.assertEqual(flow.review_status({"number": 42}, SHA), ("maintainer", []))

    def test_later_approval_replaces_active_change_request(self):
        reviews = [self.review("maintainer", "CHANGES_REQUESTED"), self.review("maintainer", "APPROVED")]
        with mock.patch.object(flow, "gh_list", return_value=reviews), \
                mock.patch.object(flow, "permission", return_value="write"):
            self.assertEqual(flow.review_status({"number": 42}, SHA), ("maintainer", []))

    def test_404_permission_lookup_does_not_count_bot_approval(self):
        reviews = [self.review("automation", "APPROVED")]
        with mock.patch.object(flow, "gh_list", side_effect=[reviews, []]), \
                mock.patch.object(flow, "permission", side_effect=RuntimeError("gh: Not Found (HTTP 404)")):
            self.assertEqual(flow.review_status({"number": 42}, SHA), (None, []))

    def test_other_permission_lookup_errors_are_not_suppressed(self):
        reviews = [self.review("maintainer", "APPROVED")]
        with mock.patch.object(flow, "gh_list", return_value=reviews), \
                mock.patch.object(flow, "permission", side_effect=RuntimeError("HTTP 403: Forbidden")):
            with self.assertRaisesRegex(RuntimeError, "HTTP 403"):
                flow.review_status({"number": 42}, SHA)

    def test_review_is_rechecked_after_workflow_wait(self):
        pr = {"number": 42, "state": "open", "base": {"ref": "feature"},
              "head": {"sha": SHA}}
        args = mock.Mock(pr=42, force=False, command="/merge", actor="maintainer", require=(),
                         ignore=None, timeout=0)
        review_state = ("maintainer", [])

        def verify_checks(*args, **kwargs):
            nonlocal review_state
            review_state = (None, ["PR #42 has active changes requested by @maintainer"])
            return []

        with mock.patch.object(flow, "require_permission"), \
                mock.patch.object(flow, "get_pr", return_value=pr), \
                mock.patch.object(flow, "merge_plan", return_value=("squash", "squash", "title\n\nbody")), \
                mock.patch.object(flow, "wait_mergeable"), \
                mock.patch.object(flow, "review_status", side_effect=lambda *args: review_state), \
                mock.patch.object(flow, "verify_checks", side_effect=verify_checks), \
                mock.patch.object(flow, "merge") as merge, \
                mock.patch.object(flow, "comment"), mock.patch.object(flow, "run_url", return_value="run"):
            with self.assertRaisesRegex(flow.Refused, "active changes requested by @maintainer"):
                flow.cmd_merge_pr(args)
        merge.assert_not_called()

    def test_force_merge_reports_overridden_change_request(self):
        pr = {"number": 42, "state": "open", "base": {"ref": "feature"}, "head": {"sha": SHA}}
        args = mock.Mock(pr=42, force=False, command="/merge force", actor="admin", require=(), ignore=None)
        reason = "PR #42 has active changes requested by @maintainer"
        with mock.patch.object(flow, "permission", return_value="admin"), \
                mock.patch.object(flow, "get_pr", return_value=pr), \
                mock.patch.object(flow, "merge_plan", return_value=("squash", "squash", "title\n\nbody")), \
                mock.patch.object(flow, "wait_mergeable"), \
                mock.patch.object(flow, "review_status", return_value=(None, [reason])), \
                mock.patch.object(flow, "verify_checks", return_value=[]), \
                mock.patch.object(flow, "merge", return_value=SHA) as merge, \
                mock.patch.object(flow, "comment") as comment, \
                mock.patch.object(flow, "summary"), mock.patch.object(flow, "annotate"):
            flow.cmd_merge_pr(args)
        merge.assert_called_once()
        self.assertIn("Forced by @admin, ignoring:\n- " + reason, comment.call_args.args[1])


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
