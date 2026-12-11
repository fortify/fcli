# Fcli — Copilot Instructions

Fcli is a modular Java 17 CLI (Picocli + Gradle) for Fortify products (FoD, SSC, ScanCentral SAST/DAST). Multi-module project: `fcli-core/*` (product modules), `fcli-other/*` (supporting modules).

## Quick Reference

- **Build:** `./gradlew build` from project root (creates `build/libs/fcli.jar`)
- **Unit tests:** `./gradlew test`
- **Functional tests:** `./gradlew :fcli-other:fcli-functional-test:ftest`
- **Validate:** Use `get_errors` tool first, then Gradle build

## Module Layout

- `fcli-common-thirdparty` — Patched vendor code (**do not modify** unless explicitly requested)
- `fcli-common-core` — Core framework (output, REST, SpEL, sessions, exceptions)
- `fcli-common-ci` / `fcli-common-action` / `fcli-common-tool` — CI, action engine, tool definitions
- `fcli-fod`, `fcli-ssc`, `fcli-sc-sast`, `fcli-sc-dast` — Product modules
- `fcli-common-fpr` — Reusable, Aviator-independent SAST/DAST FPR parsing library (no `com.fortify.cli.aviator` imports allowed)
- `fcli-aviator-common`, `fcli-aviator` — Aviator audit/remediation logic and CLI (builds on `fcli-common-fpr`)
- `fcli-ai-assist` — MCP server (only module with MCP SDK dep)
- `fcli-app` — Shadow jar assembly (only module with `picocli-codegen`)
- `build-logic/` — `fcli.java-conventions` (all modules), `fcli.module-conventions` (product modules; auto-adds common-core + common-thirdparty)

## Key Rules

- Focus on the repository containing the currently open file; other workspace folders are unrelated projects
- When in doubt about intent, ask the user rather than guessing
- Analyze existing code before implementing; trace callers of anything you change
- Prefer existing abstractions over creating new ones
- After edits: run `get_errors`, build with Gradle if appropriate
- Work autonomously on an approved plan. Do not ask yes/no questions to read, search, run tests, switch to a worktree or edit within scope. Ask only for design or approach decisions, contract changes, scope growth, and irreversible or externally visible actions (push, PR, backlog writes). See the Autonomy section in .github/skills/fcli-story-to-code/SKILL.md.

## Agent Routing

- Use `fcli-dev` agent for implementation work, tests, and simple edits.
- Use `/fcli-code-review` skill for local review (self) and PR review (peer).
- Use `/fcli-release` skill to release a new fcli version. PRs to `dev/v3.x` need a ```` ```changelog ```` block and are merged through `/merge` comments; see the Release Process section in `fcli-other/fcli-doc/src/docs/asciidoc/static/dev-info.adoc`.
- If the active agent is not a good fit for the task, switch to the matching agent before continuing.
- Before handoff on non-trivial changes, do a quick self-review for: command/business logic split, long argument lists that need a builder or data object, package/type mismatches, dead code or unused APIs, and security/input validation gaps.
- If the change is broad or security-sensitive, use `/fcli-code-review` skill before you finalize the response.

