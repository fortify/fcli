#!/usr/bin/env python3
"""Git and GitHub operations for the PR merge and release workflows.

Workflows call this script rather than embedding shell logic, so shared logic like
check verification, fast-forwarding and changelog validation is implemented once.
Requires git, an authenticated gh CLI (GH_TOKEN) and GITHUB_REPOSITORY. Expected
failures are reported as '::error::' annotations with exit code 1.

Run 'flow.py <command> --help' for command options.
"""
import argparse
import json
import os
import re
import subprocess
import sys
import time

import changelog

DEV, REL = "dev/", "rel/"
RELEASE_PR_PREFIX = "release-please--branches--"
OK_CONCLUSIONS = {"success", "skipped", "neutral"}
WRITE_PERMISSIONS = {"admin", "maintain", "write"}
# Posted by the review skill (or manually) to mark a PR head commit as reviewed
REVIEW_MARKER_RE = re.compile(r"<!--\s*pr-reviewed:\s*([0-9a-f]{40})\s*-->")


class Refused(Exception):
    """Expected failure; each error is reported separately."""

    def __init__(self, *errors):
        super().__init__("; ".join(errors))
        self.errors = list(errors)


# ---- Helpers -----------------------------------------------------------------------

def run(cmd, check=True):
    p = subprocess.run(cmd, capture_output=True, text=True)
    if check and p.returncode != 0:
        raise RuntimeError("'%s' failed (exit %d): %s" % (" ".join(cmd[:3]), p.returncode, p.stderr.strip()))
    return p


def git(*args):
    return run(["git", *args]).stdout.strip()


def is_ancestor(ancestor, commit):
    return run(["git", "merge-base", "--is-ancestor", ancestor, commit], check=False).returncode == 0


def repo():
    return os.environ["GITHUB_REPOSITORY"]


def gh_api(path, *args):
    return run(["gh", "api", "repos/%s/%s" % (repo(), path), *args]).stdout


def gh_json(path, *args):
    return json.loads(gh_api(path, *args))


def gh_list(path, key=None):
    """All items of a paginated list endpoint; key selects the array in object responses."""
    out = gh_api(path, "--paginate", "--jq", ".%s[] | tojson" % (key or ""))
    return [json.loads(line) for line in out.splitlines() if line.strip()]


def comment(number, body):
    gh_api("issues/%s/comments" % number, "-f", "body=" + body)


def permission(user):
    return gh_json("collaborators/%s/permission" % user)["permission"]


def has_write_permission(user):
    try:
        return permission(user) in WRITE_PERMISSIONS
    except RuntimeError as e:
        if str(e).endswith("(HTTP 404)"):
            return False
        raise


def require_permission(user, allowed, what):
    perm = permission(user)
    if perm not in allowed:
        raise Refused("%s has '%s' permission; %s required" % (user, perm, what))


def run_url():
    return "%s/%s/actions/runs/%s" % (os.environ.get("GITHUB_SERVER_URL", "https://github.com"),
                                     repo(), os.environ.get("GITHUB_RUN_ID", "?"))


def summary(markdown):
    print(markdown)
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if path:
        with open(path, "a") as f:
            f.write(markdown + "\n")


def output(name, value):
    path = os.environ.get("GITHUB_OUTPUT")
    if path:
        with open(path, "a") as f:
            f.write("%s=%s\n" % (name, value))


def annotate(level, msg):
    if os.environ.get("GITHUB_ACTIONS"):
        msg = msg.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
        print("::%s::%s" % (level, msg), file=sys.stderr)
    else:
        print("%s: %s" % (level.upper(), msg), file=sys.stderr)


def code_block(text):
    return "```\n%s\n```" % (text or "<none>")


def bullets(items):
    return "\n".join("- " + i for i in items)


def counterpart(branch, from_prefix, to_prefix):
    if not branch.startswith(from_prefix):
        raise Refused("%s is not a %s* branch" % (branch, from_prefix))
    return to_prefix + branch[len(from_prefix):]


def merged_prs(commit):
    """PRs that were merged as the given commit (squash merge or merge commit)."""
    return [pr for pr in gh_list("commits/%s/pulls" % commit) if pr.get("merge_commit_sha") == commit]


def get_pr(number):
    return gh_json("pulls/%s" % number)


def admin_override(errors, actor, reason, what):
    """Turn errors into warnings if an admin provided an override reason; raise otherwise."""
    if not errors:
        return []
    if not reason:
        raise Refused(*errors)
    require_permission(actor, {"admin"}, "admin permission to override " + what)
    for e in errors:
        annotate("warning", "Overridden by %s: %s" % (actor, e))
    summary("### :warning: %s overridden by @%s\nReason: %s\n\n%s" % (what, actor, reason, bullets(errors)))
    return errors


# ---- Checks ------------------------------------------------------------------------

def workflow_file(run):
    """Workflow file name (like 'ci.yml') of a run. Unlike run names, which may include run-name
    details like the triggering event, file names identify workflows reliably."""
    return os.path.basename(run["path"].split("@", 1)[0])


def workflow_states(sha, events=None, branch=None):
    """State ('success', 'pending' or 'failure') of the most recent run of each workflow file for
    sha, optionally only considering runs for the given events and branch."""
    latest = {}
    for r in gh_list("actions/runs?head_sha=%s&per_page=100" % sha, "workflow_runs"):
        if (events and r["event"] not in events) or (branch and r["head_branch"] != branch):
            continue
        name = workflow_file(r)
        if name not in latest or r["created_at"] > latest[name]["created_at"]:
            latest[name] = r
    states = {}
    for name, r in latest.items():
        if r["status"] != "completed" or r["conclusion"] == "action_required":
            states[name] = "pending"
        else:
            states[name] = "success" if r["conclusion"] in OK_CONCLUSIONS else "failure"
    return states


def status_states(sha):
    """Latest state per commit status context."""
    return {s["context"]: {"success": "success", "pending": "pending"}.get(s["state"], "failure")
            for s in gh_json("commits/%s/status" % sha)["statuses"]}


def verify_checks(sha, events=None, branch=None, workflows=(), all_workflows=False, ignore=None, statuses=(),
                  timeout=0, on_wait=None):
    """Require workflow runs (the given workflow files, or all for the given events and branch except
    those matching ignore) and commit statuses to have succeeded on sha, waiting up to timeout
    seconds for pending or missing ones. Returns a list of errors."""
    ignore_re = re.compile(ignore) if ignore else None
    deadline = time.monotonic() + timeout
    while True:
        wf = workflow_states(sha, events, branch)
        relevant = {n: s for n, s in wf.items() if all_workflows and not (ignore_re and ignore_re.search(n))}
        relevant.update({n: wf.get(n, "missing") for n in workflows})
        if statuses:
            st = status_states(sha)
            relevant.update({"status " + n: st.get(n, "missing") for n in statuses})
        failed = sorted(n for n, s in relevant.items() if s == "failure")
        pending = sorted("%s (%s)" % (n, s) for n, s in relevant.items() if s in ("pending", "missing"))
        errors = ["Failed on %s: %s" % (sha[:10], ", ".join(failed))] if failed else []
        if not errors and not pending:
            print("Passed on %s: %s" % (sha[:10], ", ".join(sorted(relevant))))
            return []
        if errors or time.monotonic() >= deadline:
            if pending:
                errors.append("Not completed on %s%s: %s"
                              % (sha[:10], " after %ds" % timeout if timeout else "", ", ".join(pending)))
            return errors
        print("Waiting for: " + ", ".join(pending), flush=True)
        time.sleep(20)
        if on_wait:
            on_wait()


def review_status(pr, sha):
    """Return the reviewer of the PR head, if any, and any active change-request errors."""
    latest = {}
    # GitHub lists reviews in chronological order. Drafts and comments do not replace decisions.
    for r in gh_list("pulls/%s/reviews" % pr["number"]):
        if r["user"] and r["state"] in {"APPROVED", "CHANGES_REQUESTED", "DISMISSED"}:
            latest[r["user"]["login"]] = r
    changes_requested = ["@" + user for user, r in latest.items()
                         if r["state"] == "CHANGES_REQUESTED" and has_write_permission(user)]
    if changes_requested:
        return None, ["PR #%s has active changes requested by %s" % (pr["number"], ", ".join(changes_requested))]
    for user, r in latest.items():
        if r["state"] == "APPROVED" and r["commit_id"] == sha and has_write_permission(user):
            return user, []
    for c in reversed(gh_list("issues/%s/comments" % pr["number"])):
        m = REVIEW_MARKER_RE.search(c["body"] or "")
        if m and m.group(1) == sha and has_write_permission(c["user"]["login"]):
            return c["user"]["login"], []
    return None, []


def commit_errors(rng):
    """Validate first-parent commits in rng: each must be a squash merge of a PR, created by
    the merge workflow (or a release-please commit)."""
    errors = []
    for c in git("rev-list", "--first-parent", "--reverse", rng).split():
        msg = git("log", "-1", "--format=%B", c)
        subject = msg.split("\n", 1)[0]
        if changelog.is_release_commit(msg):
            print("%s %s: release commit, skipped" % (c[:10], subject))
            continue
        parents = git("rev-list", "--parents", "-n1", c).split()[1:]
        errs = changelog.check_commit_message(msg, len(parents))
        number = changelog.pr_number_from_subject(subject)
        if number is not None and number not in [pr["number"] for pr in merged_prs(c)]:
            errs.append("commit is not the merge commit of PR #%s" % number)
        print("%s %s: %s" % (c[:10], subject, "FAILED" if errs else "OK"))
        errors += ["%s: %s" % (c[:10], e) for e in errs]
    return errors


def override_errors(rng):
    """Report PRs merged in rng that have a BEGIN_COMMIT_OVERRIDE block."""
    errors = []
    for c in git("rev-list", "--first-parent", rng).split():
        for pr in merged_prs(c):
            ov = changelog.extract_override(pr["body"])
            if ov:
                errors.append("PR #%s has a changelog override that replaces the message of commit %s"
                              % (pr["number"], c[:10]))
                summary("### PR #%s overrides commit %s\nCommit message:\n%s\nOverride used by release-please:\n%s"
                        % (pr["number"], c[:10], code_block(git("log", "-1", "--format=%B", c)), code_block(ov)))
    return errors


# ---- Commands ----------------------------------------------------------------------

def back_merge_source(base, head):
    """The dev/** branch whose commits a PR with the given head would bring into its base branch,
    if any. Such PRs (like merging dev/** into a feature branch) need a merge commit, as squashing
    would lose the ancestry and cause the same changes to conflict on every subsequent back-merge."""
    for branch in gh_list("branches"):
        name = branch["name"]
        if not name.startswith(DEV) or name == base:
            continue
        try:
            merge_base = gh_json("compare/%s...%s?per_page=1" % (name, head))["merge_base_commit"]["sha"]
            status = gh_json("compare/%s...%s?per_page=1" % (merge_base, base))["status"]
        except RuntimeError:  # no common history
            continue
        if status not in ("ahead", "identical"):
            return name
    return None


def merge_plan(pr):
    """Returns (merge method, description, commit message) for a PR. PRs into dev/** require a
    ```changelog block and are squash-merged. PRs into other branches (like feature branches)
    use the block if it has entries, or the PR description otherwise, and are squash-merged
    unless they bring dev/** commits into the base branch."""
    base = pr["base"]["ref"]
    if base.startswith(REL):
        raise Refused("PRs into %s are merged by the release workflows" % base)
    msg, errors = changelog.build_pr_message(pr["title"], pr["number"], pr["body"],
                                             require_block=base.startswith(DEV))
    if errors:
        raise Refused(*errors)
    source = None if base.startswith(DEV) else back_merge_source(base, pr["head"]["sha"])
    if source:
        return "merge", "merge commit, as this PR brings %s commits into %s" % (source, base), msg
    return "squash", "squash merge into %s" % base, msg


def cmd_pr_message(a):
    """Validate a PR and preview the commit message and merge method used by the merge workflow."""
    method, description, msg = merge_plan(get_pr(a.pr))
    summary("### Merge preview\nMerge method: %s\n\nCommit message:\n%s" % (description, code_block(msg)))


def wait_mergeable(number):
    # GitHub computes mergeability asynchronously; null/unknown means not computed yet
    for _ in range(10):
        pr = get_pr(number)
        if pr["mergeable"] is not None and pr["mergeable_state"] != "unknown":
            break
        time.sleep(3)
    if pr["mergeable"] is True:
        return
    if pr["mergeable_state"] == "dirty":
        raise Refused("PR #%s has merge conflicts; update the PR branch first" % number)
    raise Refused("PR #%s is not mergeable (mergeable=%s, state=%s)" % (number, pr["mergeable"], pr["mergeable_state"]))


def parse_merge_command(text):
    """Returns the force flag for a '/merge [force]' comment."""
    words = (text or "/merge").strip().split("\n", 1)[0].split()
    if words[0] != "/merge" or len(words) > 2 or (len(words) == 2 and words[1] != "force"):
        raise Refused("Usage: '/merge' or (admins only) '/merge force'")
    return len(words) == 2


def merge_on_wait(number, sha):
    def check():
        if get_pr(number)["head"]["sha"] != sha:
            raise Refused("PR #%s was updated while waiting for checks; re-run /merge" % number)
    return check


def release_in_progress(dev):
    """Errors if a release of dev's rel/** counterpart is in progress: merging into dev now would
    require a merge commit to bring the release into dev, rather than a fast-forward."""
    rel = counterpart(dev, DEV, REL)
    errors = ["Release in progress: release PR #%s for %s is open; publish or close it first" % (p["number"], rel)
              for p in gh_list("pulls?state=open&base=%s" % rel) if p["head"]["ref"] == RELEASE_PR_PREFIX + rel]
    try:
        ahead = gh_json("compare/%s...%s" % (dev, rel))["ahead_by"]
    except RuntimeError:  # rel doesn't exist yet
        ahead = 0
    if ahead:
        errors.append("Release in progress: %s has %d commit(s) not yet synced to %s" % (rel, ahead, dev))
    return errors


def merge(number, sha, *fields, attempts=3):
    """Merge a PR, returning the merge commit sha. Retries on errors, as the merge API
    occasionally fails with an empty response; checks whether the PR got merged anyway."""
    args = [x for f in ("sha=" + sha,) + fields for x in ("-f", f)]
    for attempt in range(1, attempts + 1):
        try:
            return gh_json("pulls/%s/merge" % number, "-X", "PUT", *args)["sha"]
        except RuntimeError as e:
            time.sleep(10)
            pr = get_pr(number)
            if pr["merged"]:
                return pr["merge_commit_sha"]
            if pr["state"] != "open" or pr["head"]["sha"] != sha or attempt == attempts:
                raise
            annotate("warning", "Merge attempt %d failed, retrying: %s" % (attempt, e))


def cmd_merge_pr(a):
    """Merge a PR as described by merge_plan, after verifying permissions, review, mergeability,
    pull_request workflow results and, for dev/**, that no release is in progress. Admins can
    force a merge, skipping review, workflow and release-freeze requirements."""
    try:
        force = a.force or parse_merge_command(a.command)
        require_permission(a.actor, {"admin"} if force else WRITE_PERMISSIONS,
                           "admin permission for '/merge force'" if force else "write access")
        pr = get_pr(a.pr)
        base, sha = pr["base"]["ref"], pr["head"]["sha"]
        if pr["state"] != "open":
            raise Refused("PR #%s is %s" % (a.pr, pr["state"]))
        method, description, msg = merge_plan(pr)
        wait_mergeable(a.pr)
        if not force:
            _, review_errors = review_status(pr, sha)
            if review_errors:
                raise Refused(*review_errors)
        errors = verify_checks(sha, events=("pull_request",), workflows=a.require, all_workflows=True,
                               ignore=a.ignore, timeout=0 if force else a.timeout,
                               on_wait=merge_on_wait(a.pr, sha))
        if base.startswith(DEV):
            errors += release_in_progress(base)
        by, review_errors = review_status(pr, sha)
        if not by and not review_errors:
            review_errors = ["PR #%s head %s has not been reviewed (approving review or review marker comment)"
                             % (a.pr, sha[:10])]
        overridden = admin_override(review_errors + errors, a.actor, "/merge force" if force else None, "merge requirements")
        title, _, body = msg.partition("\n\n")
        merged = merge(a.pr, sha, "merge_method=" + method, "commit_title=" + title, "commit_message=" + body)
    except Exception as e:
        reasons = e.errors if isinstance(e, Refused) else ["Unexpected error: %s" % e]
        comment(a.pr, "Merge refused:\n%s\n\nSee %s" % (bullets(reasons), run_url()))
        raise
    report = "Merged as %s using %s (reviewed by %s):\n%s" % (merged, description, "@" + by if by else "nobody",
                                                          code_block(msg))
    if overridden:
        report += "\n:warning: Forced by @%s, ignoring:\n%s" % (a.actor, bullets(overridden))
    summary(report)
    comment(a.pr, report)


def cmd_check_commits(a):
    """Validate first-parent commits on a dev branch (see commit_errors)."""
    if a.range:
        rng = a.range
    elif a.before and a.after and a.before.strip("0"):
        rng = "%s..%s" % (a.before, a.after)
    else:
        rng = "HEAD~1..HEAD"
    errors = commit_errors(rng)
    if errors:
        raise Refused(*errors)


def cmd_override_diff(a):
    """Report changes to the BEGIN_COMMIT_OVERRIDE block of a merged PR (OLD_BODY/NEW_BODY)."""
    old = changelog.extract_override(os.environ.get("OLD_BODY"))
    new = changelog.extract_override(os.environ.get("NEW_BODY"))
    if old == new:
        print("Override block unchanged")
        return
    report = ("> [!WARNING]\n> @%s changed the `BEGIN_COMMIT_OVERRIDE` block of this merged PR. Release-please "
              "will use it instead of the commit message in the next release's changelog.\n\n"
              "Previous override:\n%s\nNew override:\n%s" % (a.actor, code_block(old), code_block(new)))
    summary(report)
    try:
        comment(a.pr, report)
    except RuntimeError as e:  # Read-only token for fork PRs; the failed check and summary remain
        annotate("warning", "Could not comment on PR #%s: %s" % (a.pr, e))
    raise Refused("Changelog override changed on merged PR #%s" % a.pr)


def cmd_scan_overrides(a):
    """Fail if any PR merged since the last production release tag has a BEGIN_COMMIT_OVERRIDE block."""
    tag = git("describe", "--tags", "--match", "v[0-9]*.[0-9]*.[0-9]*", "--abbrev=0", a.ref)
    print("Scanning %s..%s" % (tag, a.ref))
    errors = override_errors("%s..%s" % (tag, a.ref))
    if errors:
        raise Refused(*errors)
    summary("No changelog overrides found in %s..%s" % (tag, a.ref))


def cmd_promote(a):
    """Fast-forward rel/** to the current dev/** head after verifying the commits to be
    released and required workflows/statuses. Admins can override with a reason."""
    dev = a.branch
    rel = counterpart(dev, DEV, REL)
    require_permission(a.actor, WRITE_PERMISSIONS, "write access")
    git("fetch", "-q", "origin", dev, rel)
    head = git("rev-parse", "origin/" + dev)
    sha = run(["git", "rev-parse", "--verify", "-q", (a.sha or head) + "^{commit}"], check=False).stdout.strip()
    if not sha:
        raise Refused("Unknown commit %s" % a.sha)
    rng = "origin/%s..%s" % (rel, sha)
    if not is_ancestor("origin/" + rel, sha):
        raise Refused("%s is not an ancestor of %s; cannot fast-forward" % (rel, sha))
    # Not overridable: the sha input specifies the expected dev head, to avoid releasing
    # commits that were merged after the release was planned
    if sha != head:
        raise Refused("%s is not the current head of %s (%s)" % (sha, dev, head))
    commits = git("log", "--format=%h %s", rng)
    if not commits:
        raise Refused("Nothing to promote; %s already contains %s" % (rel, sha))
    summary("### Promote `%s` → `%s` at `%s`\nCommits to be released:\n%s" % (dev, rel, sha[:10], code_block(commits)))
    errors = commit_errors(rng)
    errors += override_errors(rng)
    # Only consider dev branch builds; for example a PR from dev into a feature branch may have run
    # the same workflows on the same commit, but these build the PR merge result
    check_errors = verify_checks(sha, events=("push", "workflow_dispatch"), branch=dev, workflows=a.require,
                                 statuses=a.require_status)
    if any("(missing)" in e for e in check_errors):
        # For example after merging a PR that only changes paths ignored by the build workflow
        annotate("notice", "If %s hasn't been built and tested, run the build workflow manually on %s; "
                 "it triggers the functional tests" % (sha[:10], dev))
    errors += check_errors
    admin_override(errors, a.actor, a.override_reason, "promotion requirements")
    if a.dry_run:
        summary("Dry run; not pushing")
        return
    git("push", "origin", "%s:refs/heads/%s" % (sha, rel))


def cmd_publish_release(a):
    """Merge the open release-please PR for rel/** after verifying its workflow results."""
    rel = a.branch
    counterpart(rel, REL, DEV)
    require_permission(a.actor, WRITE_PERMISSIONS, "write access")
    prs = [p for p in gh_list("pulls?state=open&base=%s" % rel) if p["head"]["ref"] == RELEASE_PR_PREFIX + rel]
    if len(prs) != 1:
        raise Refused("Expected 1 open release PR for %s, found %d" % (rel, len(prs)))
    pr = prs[0]
    summary("### Publish release PR #%s: %s" % (pr["number"], pr["title"]))
    errors = verify_checks(pr["head"]["sha"], events=("pull_request",), branch=pr["head"]["ref"],
                           workflows=("changelog-override-scan.yml",), all_workflows=True, timeout=a.timeout)
    admin_override(errors, a.actor, a.override_reason, "release requirements")
    merge(pr["number"], pr["head"]["sha"], "merge_method=merge")
    summary("Merged release PR #%s" % pr["number"])


def back_merge_entries(release_sha, dev_ref):
    """Changelog entries of first-parent dev-only commits that are older than the release commit;
    the next release-please run won't see these as it stops reading history at the release commit."""
    release_time = int(git("log", "-1", "--format=%ct", release_sha))
    entries = []
    for line in git("log", "--first-parent", "--reverse", "--format=%H %ct",
                    "%s..%s" % (release_sha, dev_ref)).splitlines():
        c, ct = line.split()
        msg = git("log", "-1", "--format=%B", c)
        if int(ct) <= release_time and not changelog.is_release_commit(msg):
            entries += changelog.commit_entries(msg)
    return entries


def cmd_sync_dev(a):
    """Bring a released rel/** commit into dev/**: fast-forward if possible, otherwise merge it,
    carrying over changelog entries that release-please would miss. Opens an issue on conflicts."""
    rel = a.branch
    dev = counterpart(rel, REL, DEV)
    git("fetch", "-q", "origin", dev)
    if is_ancestor("origin/" + dev, a.sha):
        git("push", "origin", "%s:refs/heads/%s" % (a.sha, dev))
        summary("Fast-forwarded %s to %s (%s)" % (dev, a.sha, a.tag))
        return
    dev_only = git("log", "--oneline", "--first-parent", "%s..origin/%s" % (a.sha, dev))
    msg = changelog.back_merge_message(a.tag, rel, dev, back_merge_entries(a.sha, "origin/" + dev))
    try:
        # Merges into the current dev head; commits merged since fetching are newer than the
        # release commit, so release-please will see them anyway.
        merged = gh_json("merges", "-f", "base=" + dev, "-f", "head=" + a.sha, "-f", "commit_message=" + msg)["sha"]
    except RuntimeError as e:
        report = ("## :x: Cannot merge `%s` into `%s` after release %s\n%s\n\n"
                  "`%s` contains commits that are not on `%s`:\n%s\n"
                  "An admin must merge `%s` into `%s`, resolve the conflicts and push `%s`, using this "
                  "commit message so the next release notes include the carried-over entries:\n%s\n%s"
                  % (rel, dev, a.tag, e, dev, rel, code_block(dev_only), rel, dev, dev, code_block(msg),
                     code_block("git fetch origin\ngit switch -C {d} origin/{d}\ngit merge --no-ff -F <message-file> {s}\n"
                                "# resolve conflicts, then: git commit -F <message-file>\ngit push origin {d}"
                                .format(d=dev, s=a.sha))))
        summary(report)
        gh_api("issues", "-f", "title=Release %s: failed to merge %s back into %s" % (a.tag, rel, dev), "-f", "body=" + report)
        raise Refused("Failed to merge %s into %s; see the created issue" % (rel, dev))
    summary("Merged %s (%s) into %s as %s, as %s has moved on:\n%s\nCommit message:\n%s"
            % (rel, a.tag, dev, merged, dev, code_block(dev_only), code_block(msg)))


def cmd_feature_changelog(a):
    """Propose a ```changelog block for merging a feature branch into dev/**, based on the
    changelog entries in the commits merged into the feature branch since it was created
    (back-merged dev/** commits are skipped). Review and consolidate before use."""
    git("fetch", "-q", "origin", a.base, a.head)
    rng = "origin/%s..origin/%s" % (a.base, a.head)
    log = git("log", "--reverse", "--first-parent", "--no-merges", "--format=%h%x00%B%x1e", rng)
    entries, without = [], []
    for record in filter(None, (r.strip() for r in log.split("\x1e"))):
        short, message = record.split("\x00", 1)
        found = changelog.commit_entries(message)
        entries += [e for e in found if e not in entries]
        if not found:
            without.append("%s %s" % (short, message.split("\n", 1)[0]))
    summary("### Proposed changelog block for %s → %s\n````\n```changelog\n%s\n```\n````"
            % (a.head, a.base, "\n".join(entries)))
    if without:
        summary("Commits without changelog entries; check whether these need entries:\n" + code_block("\n".join(without)))


def main(argv):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="command_name", required=True)

    def add(name, func):
        sp = sub.add_parser(name, help=func.__doc__, description=func.__doc__)
        sp.set_defaults(func=func)
        return sp

    add("pr-message", cmd_pr_message).add_argument("--pr", required=True)
    sp = add("merge-pr", cmd_merge_pr)
    sp.add_argument("--pr", required=True)
    sp.add_argument("--actor", required=True)
    sp.add_argument("--command", help="PR comment that triggered the merge ('/merge [force]')")
    sp.add_argument("--force", action="store_true", help="admins only; skip review and workflow requirements")
    sp.add_argument("--require", action="append", default=[],
                    help="workflow file (like ci.yml) that must have run (repeatable)")
    sp.add_argument("--ignore", help="regex of workflow file names that may fail or be pending")
    sp.add_argument("--timeout", type=int, default=1800, help="seconds to wait for pending workflows")
    sp = add("check-commits", cmd_check_commits)
    sp.add_argument("--range")
    sp.add_argument("--before")
    sp.add_argument("--after")
    sp = add("override-diff", cmd_override_diff)
    sp.add_argument("--pr", required=True)
    sp.add_argument("--actor", required=True)
    sp = add("scan-overrides", cmd_scan_overrides)
    sp.add_argument("--ref", default="HEAD")
    for name, func in (("promote", cmd_promote), ("publish-release", cmd_publish_release)):
        sp = add(name, func)
        sp.add_argument("--branch", required=True)
        sp.add_argument("--actor", required=True)
        sp.add_argument("--override-reason", help="admins only; turn failed requirements into warnings")
    sp = sub.choices["promote"]
    sp.add_argument("--sha")
    sp.add_argument("--require", action="append", default=[],
                    help="workflow file (like ci.yml) that must have succeeded (repeatable)")
    sp.add_argument("--require-status", action="append", default=[], help="commit status that must be successful")
    sp.add_argument("--dry-run", action="store_true")
    sub.choices["publish-release"].add_argument("--timeout", type=int, default=600)
    sp = add("sync-dev", cmd_sync_dev)
    sp.add_argument("--branch", required=True, help="released rel/** branch")
    sp.add_argument("--sha", required=True)
    sp.add_argument("--tag", required=True)

    sp = add("feature-changelog", cmd_feature_changelog)
    sp.add_argument("--head", required=True, help="feature branch")
    sp.add_argument("--base", default="dev/v3.x")

    a = p.parse_args(argv)
    try:
        a.func(a)
    except Refused as e:
        for err in e.errors:
            annotate("error", err)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
