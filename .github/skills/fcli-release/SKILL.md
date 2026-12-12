---
name: fcli-release
description: 'Release a new fcli version through the release workflows: verify dev/v3.x, promote to rel/v3.x, review the release PR, publish, monitor the build (re-running failed jobs), and verify the release. Use when asked to release fcli, publish a new fcli version or check release status'
disable-model-invocation: true
---

# Release fcli

Releases are run through GitHub workflows; this skill drives and monitors them with `gh`. The process and all workflow rules are documented in the Release Process section of `fcli-other/fcli-doc/src/docs/asciidoc/static/dev-info.adoc`; read it first. Run everything against `--repo fortify/fcli`.

## Ground rules

1. **Confirm externally visible steps.** Promoting and publishing are irreversible. Show what will be released and get the user's explicit OK before running the promote and publish workflows.
2. **Never bypass the workflows.** Do not push to `dev/v3.x` or `rel/v3.x`, merge the release PR, or edit the release PR or `CHANGELOG.md` manually.
3. **Overrides are the user's decision.** If a workflow refuses with failed requirements, report them. Only re-run with `override_reason` when the user (who must be an admin) explicitly provides the reason.
4. **Never re-run a full `Build and release` run on `rel/v3.x`** after the release PR was merged; only re-run failed jobs. A full re-run no longer detects that a release was created, so assets wouldn't be uploaded and the draft release wouldn't be published.
5. Report run URLs for every workflow you start or watch.

## Step 1: Verify dev/v3.x

1. `git fetch origin` and note the `dev/v3.x` head SHA. Check that no release is in progress: no open PR from `release-please--branches--rel/v3.x`, and `rel/v3.x` is an ancestor of `dev/v3.x`.
2. Check the head commit's results: `gh api repos/fortify/fcli/commits/<sha>/check-runs` and `gh api repos/fortify/fcli/commits/<sha>/status`. The `Build and release` workflow and the `functional-tests` status must have succeeded.
   - If they are missing (the last merge only changed ignored paths like documentation), offer to run `gh workflow run ci.yml --repo fortify/fcli --ref dev/v3.x`, then wait for the build and the `Verify Release` run it triggers.
   - If still pending, wait for them (`gh run watch <id> --exit-status`).
   - If the `functional-tests` description mentions known-flaky failures, list them from the `Verify Release` run's warnings, so the user knows which tests to follow up on.
3. Show the changelog entries to be released, grouped by type, and the expected version bump (minor if any `feat:` entries, patch otherwise):
   `git log --format=%b origin/rel/v3.x..origin/dev/v3.x | grep -E '^(feat|fix)'`
   Flag entries that look wrong (for example a `fix:` for a feature in the same release); these can only be fixed after the release or by merging a correction before promoting.

## Step 2: Promote

After the user's OK: `gh workflow run release-promote.yml --repo fortify/fcli -f branch=dev/v3.x -f sha=<head sha>`. Find the run (`gh run list --workflow release-promote.yml --repo fortify/fcli --limit 1`) and watch it. On failure, show the refusal reasons from the run summary or log (`gh run view <id> --log-failed`) and stop; see Troubleshooting in the docs.

## Step 3: Review the release PR

1. Watch the `Build and release` run on `rel/v3.x` triggered by the promotion; its `create-release` job creates or updates the release PR within a few minutes. If no run starts (promoted commits only changed ignored paths), run `gh workflow run ci.yml --repo fortify/fcli --ref rel/v3.x`.
2. Find the release PR: `gh pr list --repo fortify/fcli --head release-please--branches--rel/v3.x`. Show its title (version) and `CHANGELOG.md` diff to the user, and wait for the `Changelog override scan` check on the PR to complete.

## Step 4: Publish

After the user's OK on the release PR: `gh workflow run release-publish.yml --repo fortify/fcli -f branch=rel/v3.x` and watch it. It merges the release PR, triggering the `Build and release` run on `rel/v3.x` that creates the draft release, brings the release commit into `dev/v3.x` (`sync-dev` job; fast-forward, or a merge commit if `dev/v3.x` has moved on), builds and uploads assets, and publishes the release.

## Step 5: Monitor the release build

1. Find the run: `gh run list --workflow ci.yml --repo fortify/fcli --branch rel/v3.x --limit 1`. Check early that `create-release` reported a created release and that `sync-dev` succeeded; if `sync-dev` failed, it hit a merge conflict: report the opened issue to the user (an admin must merge `rel/v3.x` into `dev/v3.x` manually, using the commit message given in the issue), but let the build continue.
2. Watch the run (`gh run watch <id> --exit-status`; it takes 15-45 minutes). If jobs fail:
   - Inspect the failure (`gh run view <id> --log-failed`). Runner availability problems, typically for macOS native image builds (jobs cancelled, never started or lost communication), are transient: re-run with `gh run rerun <id> --failed --repo fortify/fcli` and watch again. Repeat up to 5 times, waiting a few minutes between attempts.
   - For any other failure, or after 5 attempts, stop and report the failed jobs and logs to the user. Do not attempt code fixes as part of the release.

## Step 6: Verify

1. `gh release view <tag> --repo fortify/fcli --json isDraft,assets,url`: not a draft, with native binaries for Linux, macOS and Windows, jar files and documentation archives.
2. `git fetch origin` and verify `dev/v3.x` and `rel/v3.x` point to the same release commit.
3. Report the release URL, the version, and any follow-ups (known-flaky tests, re-run attempts, sync issues).
