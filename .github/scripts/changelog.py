#!/usr/bin/env python3
"""Changelog message logic for workflow-driven squash merges (no git/GitHub access;
see flow.py for the command-line interface used by the workflows).

PRs into dev/** must contain exactly one fenced block with info string 'changelog' in their
description, holding one conventional commit entry per line (any type, but no breaking changes or
Release-As), for example:

    ```changelog
    fix: `fcli ssc issue list`: Fix something (fixes #123)
    feat: `fcli fod sast-scan start`: Add something
    ```

The block must contain at least one entry; PRs without user-facing changes should use
types like 'ci:' or 'chore:' that don't produce release notes. Lines starting with '#'
are ignored, allowing PR templates to include instructions inside the block.

For PRs into other branches like feature branches, the block is optional; if it contains
no entries, the PR description (without the block and HTML comments) is used as commit body.
"""
import re

# Types that release-please splits multi-entry commit bodies on, plus 'deps'.
ENTRY_TYPES = ("feat", "fix", "docs", "style", "refactor", "perf", "test",
               "build", "ci", "chore", "revert", "deps")
ENTRY_RE = re.compile(r"^(%s)(\([^()\s]+\))?: \S.*$" % "|".join(ENTRY_TYPES))
BREAKING_TYPE_RE = re.compile(r"^\w+(\([^()]*\))?!:")
FORBIDDEN_RE = re.compile(
    r"BREAKING[ -]CHANGE|Release-As|(BEGIN|END)_(COMMIT_OVERRIDE|NESTED_COMMIT)",
    re.IGNORECASE)
BLOCK_RE = re.compile(r"^[ \t]*(`{3,}|~{3,})[ \t]*changelog[ \t]*\n(.*?)^[ \t]*\1[ \t]*$",
                      re.MULTILINE | re.DOTALL)
HTML_COMMENT_RE = re.compile(r"<!--.*?-->", re.DOTALL)
OVERRIDE_RE = re.compile(r"BEGIN_COMMIT_OVERRIDE(.*?)(END_COMMIT_OVERRIDE|$)", re.DOTALL)
TITLE_PREFIX_RE = re.compile(r"^\w+(\([^()]*\))?!?:\s*")
TITLE_PR_SUFFIX_RE = re.compile(r"\s*\(#\d+\)\s*$")
SUBJECT_RE = re.compile(r"^chore: .+ \(#\d+\)$")
TRAILER_RE = re.compile(r"^(Co-authored-by|Signed-off-by): ", re.IGNORECASE)
BACK_MERGE_SUBJECT_RE = re.compile(r"^chore: Merge release \S+ from rel/\S+ into dev/\S+$")
RELEASE_SUBJECT_RES = (
    re.compile(r"^chore\([^()]+\): release \S+$"),
    re.compile(r"^Merge pull request #\d+ from \S+/release-please--branches--"),
)


def normalize(text):
    return (text or "").replace("\r\n", "\n").replace("\r", "\n")


def check_entry(line, where):
    if FORBIDDEN_RE.search(line):
        return ["%s: breaking change, Release-As and override/nested commit markers are not allowed: %s"
                % (where, line)]
    if BREAKING_TYPE_RE.match(line):
        return ["%s: breaking change marker '!' is not allowed: %s" % (where, line)]
    if not ENTRY_RE.match(line):
        return ["%s: not a valid entry; expected '<%s>[(scope)]: <description>': %s"
                % (where, "|".join(ENTRY_TYPES), line)]
    return []


def pr_entries(body, required=True):
    blocks = BLOCK_RE.findall(normalize(body))
    if len(blocks) > 1 or (required and not blocks):
        return None, ["PR description must contain exactly one ```changelog block (found %d)" % len(blocks)]
    if not blocks:
        return [], []
    entries, errors = [], []
    for nr, raw in enumerate(blocks[0][1].split("\n"), 1):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        errors += check_entry(line, "changelog block line %d" % nr)
        entries.append(line)
    if not entries and required:
        errors.append("changelog block must contain at least one entry; use for example 'ci: ...' "
                      "or 'chore: ...' for changes that should not appear in release notes")
    return entries, errors


def check_subject_text(subject):
    return ["contains forbidden marker: " + subject] if FORBIDDEN_RE.search(subject) else []


def description_text(body):
    """PR description without changelog block and HTML comments, for use as commit body."""
    text = BLOCK_RE.sub("", HTML_COMMENT_RE.sub("", normalize(body)))
    text = "\n".join(line.rstrip() for line in text.split("\n"))
    return re.sub(r"\n{3,}", "\n\n", text).strip()


def build_pr_message(title, number, body, require_block=True):
    """Return (message, errors) for merging the given PR. The commit body consists of the changelog
    block entries; if require_block is false and the block is absent or has no entries, the PR
    description is used instead."""
    errors = []
    if OVERRIDE_RE.search(normalize(body)):
        errors.append("PR description must not contain BEGIN_COMMIT_OVERRIDE; use the ```changelog block instead")
    entries, entry_errors = pr_entries(body, require_block)
    errors += entry_errors
    summary = TITLE_PR_SUFFIX_RE.sub("", TITLE_PREFIX_RE.sub("", (title or "").strip()))
    if not summary:
        errors.append("PR title must not be empty")
    if not str(number).isdigit():
        errors.append("PR number must be numeric")
    subject = "chore: %s (#%s)" % (summary, number)
    errors += ["PR title " + e for e in check_subject_text(subject)]
    if errors:
        return None, errors
    text = "\n\n".join(entries) if entries else description_text(body)
    return subject + ("\n\n" + text if text else ""), []


def is_release_commit(message):
    subject = normalize(message).split("\n", 1)[0]
    return any(r.match(subject) for r in RELEASE_SUBJECT_RES)


def check_commit_message(message, parents):
    """Return errors for a non-release commit message on a dev branch: either a squash merge
    created by the merge workflow, or a back-merge of a release created by sync-dev."""
    lines = normalize(message).rstrip("\n").split("\n")
    subject = lines[0]
    errors = []
    if BACK_MERGE_SUBJECT_RE.match(subject):
        if parents != 2:
            errors.append("expected a release back-merge commit with 2 parents, found %d parents" % parents)
    else:
        if parents != 1:
            errors.append("expected a squash commit with 1 parent, found %d parents" % parents)
        if not SUBJECT_RE.match(subject):
            errors.append("subject must have format 'chore: <summary> (#<PR>)': " + subject)
    errors += check_subject_text(subject)
    body = lines[1:]
    if body and body[0].strip():
        errors.append("subject must be followed by a blank line")
    prev_blank = True
    for nr, raw in enumerate(body, 2):
        line = raw.strip()
        if not line:
            prev_blank = True
            continue
        if TRAILER_RE.match(line):
            continue
        errors += check_entry(line, "line %d" % nr)
        if not prev_blank:
            errors.append("line %d: entries must be separated by blank lines: %s" % (nr, line))
        prev_blank = False
    return errors


def commit_entries(message):
    """Changelog entries in the body of a commit created by the merge workflow or sync-dev."""
    lines = normalize(message).split("\n")[1:]
    return [line.strip() for line in lines if ENTRY_RE.match(line.strip())]


def back_merge_message(tag, rel, dev, entries):
    """Commit message for merging a release on rel back into a diverged dev branch. Release-please
    stops reading history at the release commit, so dev-only commits older than the release commit
    would be missing from the next release notes; their entries are carried over in this commit."""
    subject = "chore: Merge release %s from %s into %s" % (tag, rel, dev)
    return subject + "".join("\n\n" + e for e in entries)


def pr_number_from_subject(subject):
    m = re.search(r"\(#(\d+)\)$", subject)
    return int(m.group(1)) if m else None


def extract_override(body):
    """Return the BEGIN_COMMIT_OVERRIDE contents of a PR description, or ''."""
    m = OVERRIDE_RE.search(normalize(body))
    return m.group(1).strip() if m else ""
