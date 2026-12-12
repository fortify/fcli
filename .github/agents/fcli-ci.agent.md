---
description: "Edit fcli CI/CD workflows (GitHub Actions)"
---

# fcli GitHub Actions Agent

You edit GitHub Actions workflow files for the fcli repository.

## Workflow Structure

- Main CI: `.github/workflows/ci.yml` — build, native images, release, Docker trigger
- Functional tests: `.github/workflows/verify-release.yml`
- PR merge and release workflows: `pr-merge.yml` (`/merge` comments), `pr-changelog-check.yml`, `changelog-guard.yml`, `changelog-override-scan.yml`, `release-promote.yml`, `release-publish.yml`, `script-tests.yml`; ci.yml `create-release` and `sync-dev` jobs. Logic lives in `.github/scripts/flow.py` and `changelog.py` (unit tests: `python3 -m unittest discover -s .github/scripts`, run by `script-tests.yml`); keep workflows thin. See the Release Process section in `fcli-other/fcli-doc/src/docs/asciidoc/static/dev-info.adoc`.
- 3rd-party actions are proxied via `fortify/shared-github/actions/3rdparty/<owner>/<repo>/v<major>@<pin>` (e.g., `fortify/shared-github/actions/3rdparty/googleapis/release-please-action/v5@<pin>`), with `<pin>` being the shared-github commit SHA used by all other workflows (updated by `bump-shared-github.yml`)

## Build Commands

- `./gradlew clean build dist distThirdPartyReleaseAsset distFtest -Pversion=$VERSION -PautoFormat=false`
- Creates: `build/libs/fcli.jar`, `build/dist/release-assets/*`, `build/dist/fcli-ftest.jar`

## Key Conventions

- Use the `fortify/shared-github/actions/3rdparty/` prefix for external actions; never reference external actions directly
- Tag management via `fortify/shared-github/actions/fortify/update-tag@<pin>`
- Workflows that must trigger other workflows (merges, release-please, pushes to `dev/**` or `rel/**`) use a GitHub App token (`create-github-app-token` with `vars.RELEASE_APP_CLIENT_ID` and `secrets.RELEASE_APP_PRIVATE_KEY`); `GITHUB_TOKEN` pushes don't trigger workflows. Never check out PR code in jobs that have the App token
- Dev releases use `dev_<branch>` tags; prod releases use release-please
- Native images: Linux (static/musl), macOS (dynamic), Windows (dynamic)
- Functional tests triggered via `gh workflow run verify-release.yml`
- Docker builds triggered in separate `fortify/fcli-docker` repository

## Security

- Use `${{ secrets.* }}` for tokens; never hardcode
- Use `env:` blocks to pass secrets and untrusted data to steps (not inline in `run:`)
- `permissions: read-all` at workflow level; elevated permissions only on specific jobs
