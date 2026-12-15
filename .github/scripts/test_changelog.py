"""Unit tests for changelog.py; run with 'python3 -m unittest discover -s .github/scripts'."""
import unittest

import changelog

VALID_BODY = """Some description

```changelog
# Instructions are ignored
fix: `fcli ssc issue list`: Fix something (fixes #123)

feat(fod): `fcli fod sast-scan start`: Add something
```

More description
"""


class BuildPrMessageTest(unittest.TestCase):
    def test_valid(self):
        msg, errors = changelog.build_pr_message("feat: `fcli fod`: Add things (#12)", 12, VALID_BODY)
        self.assertEqual([], errors)
        self.assertEqual("chore: `fcli fod`: Add things (#12)\n\n"
                         "fix: `fcli ssc issue list`: Fix something (fixes #123)\n\n"
                         "feat(fod): `fcli fod sast-scan start`: Add something", msg)

    def test_crlf_and_tilde_fence(self):
        body = "~~~~ changelog\r\nci: Update workflows\r\n~~~~\r\n"
        msg, errors = changelog.build_pr_message("Update workflows", 3, body)
        self.assertEqual([], errors)
        self.assertEqual("chore: Update workflows (#3)\n\nci: Update workflows", msg)

    def assert_errors(self, body, expected, title="Title"):
        msg, errors = changelog.build_pr_message(title, 1, body)
        self.assertIsNone(msg)
        self.assertTrue(any(expected in e for e in errors), errors)

    def test_missing_block(self):
        self.assert_errors("fix: no block", "exactly one ```changelog block (found 0)")

    def test_multiple_blocks(self):
        self.assert_errors("```changelog\nfix: a\n```\n```changelog\nfix: b\n```", "(found 2)")

    def test_empty_block(self):
        self.assert_errors("```changelog\n# only a comment\n```", "at least one entry")

    def test_invalid_entry(self):
        self.assert_errors("```changelog\nFixed something\n```", "not a valid entry")

    def test_unknown_type(self):
        self.assert_errors("```changelog\nfeature: Something\n```", "not a valid entry")

    def test_breaking_marker(self):
        self.assert_errors("```changelog\nfeat!: Something\n```", "'!' is not allowed")

    def test_breaking_change_text(self):
        self.assert_errors("```changelog\nfeat: Something BREAKING CHANGE\n```", "not allowed")

    def test_release_as(self):
        self.assert_errors("```changelog\nchore: Release-As: 4.0.0\n```", "not allowed")

    def test_override_block(self):
        self.assert_errors("```changelog\nfix: a\n```\nBEGIN_COMMIT_OVERRIDE\nfix: b\nEND_COMMIT_OVERRIDE",
                           "must not contain BEGIN_COMMIT_OVERRIDE")

    def test_forbidden_title(self):
        self.assert_errors("```changelog\nfix: a\n```", "forbidden marker", title="Release-As: 4.0.0")

    def test_empty_title(self):
        self.assert_errors("```changelog\nfix: a\n```", "must not be empty", title="fix: (#1)")


class OptionalBlockTest(unittest.TestCase):
    def build(self, body):
        return changelog.build_pr_message("Title", 7, body, require_block=False)

    def test_entries(self):
        self.assertEqual(("chore: Title (#7)\n\nfix: A", []), self.build("Text\n```changelog\nfix: A\n```"))

    def test_description_without_block_and_comments(self):
        body = "<!-- hint -->\nSome text\r\n```changelog\n# instruction\n```\n\n\n\nMore  "
        self.assertEqual(("chore: Title (#7)\n\nSome text\n\nMore", []), self.build(body))

    def test_empty_description(self):
        self.assertEqual(("chore: Title (#7)", []), self.build(None))

    def test_invalid_entries(self):
        msg, errors = self.build("```changelog\nnot an entry\n```")
        self.assertTrue(any("not a valid entry" in e for e in errors), errors)

    def test_multiple_blocks(self):
        msg, errors = self.build("```changelog\nfix: a\n```\n```changelog\nfix: b\n```")
        self.assertTrue(any("exactly one" in e for e in errors), errors)


class CheckCommitMessageTest(unittest.TestCase):
    def test_valid(self):
        msg = ("chore: Title (#5)\n\nfix: `fcli x`: A\n\nfeat: B\n\n"
               "Co-authored-by: Someone <someone@example.com>\n")
        self.assertEqual([], changelog.check_commit_message(msg, 1))

    def test_merge_commit(self):
        errors = changelog.check_commit_message("chore: Title (#5)\n\nfix: A", 2)
        self.assertTrue(any("1 parent" in e for e in errors), errors)

    def test_wrong_subject(self):
        errors = changelog.check_commit_message("fix: Something (#5)\n\nfix: A", 1)
        self.assertTrue(any("subject must have format" in e for e in errors), errors)

    def test_missing_blank_lines(self):
        errors = changelog.check_commit_message("chore: Title (#5)\nfix: A\nfix: B", 1)
        self.assertTrue(any("followed by a blank line" in e for e in errors), errors)
        self.assertTrue(any("separated by blank lines" in e for e in errors), errors)

    def test_prose_in_body(self):
        errors = changelog.check_commit_message("chore: Title (#5)\n\nfix: A\n\nSome explanation", 1)
        self.assertTrue(any("not a valid entry" in e for e in errors), errors)

    def test_back_merge(self):
        msg = changelog.back_merge_message("v3.1.0", "rel/v3.x", "dev/v3.x", ["fix: A", "feat: B"])
        self.assertEqual("chore: Merge release v3.1.0 from rel/v3.x into dev/v3.x\n\nfix: A\n\nfeat: B", msg)
        self.assertEqual([], changelog.check_commit_message(msg, 2))
        self.assertEqual(["fix: A", "feat: B"], changelog.commit_entries(msg))
        errors = changelog.check_commit_message(msg, 1)
        self.assertTrue(any("2 parents" in e for e in errors), errors)

    def test_back_merge_without_entries(self):
        msg = changelog.back_merge_message("v3.1.0", "rel/v3.x", "dev/v3.x", [])
        self.assertEqual([], changelog.check_commit_message(msg, 2))


class HelpersTest(unittest.TestCase):
    def test_release_commits(self):
        self.assertTrue(changelog.is_release_commit("chore(rel/v3.x): release 3.31.1"))
        self.assertTrue(changelog.is_release_commit(
            "Merge pull request #1189 from fortify/release-please--branches--rel/v3.x\n\nchore: release"))
        self.assertFalse(changelog.is_release_commit("chore: Title (#5)"))

    def test_pr_number_from_subject(self):
        self.assertEqual(42, changelog.pr_number_from_subject("chore: Title (#42)"))
        self.assertIsNone(changelog.pr_number_from_subject("chore: Title"))

    def test_extract_override(self):
        self.assertEqual("fix: b", changelog.extract_override("x\nBEGIN_COMMIT_OVERRIDE\nfix: b\nEND_COMMIT_OVERRIDE"))
        self.assertEqual("", changelog.extract_override("no override"))


if __name__ == "__main__":
    unittest.main()
