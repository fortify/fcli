---
name: 'Action YAML Guide'
description: 'Editing guide for fcli action YAML files with SpEL expressions'
applyTo: 'fcli/**/src/main/resources/**/actions/**/*.yaml'
---

# Action YAML Editing Guide

## Schema & Reference Docs

Schema declaration (required at top of every action YAML):
```yaml
# yaml-language-server: $schema=https://fortify.github.io/fcli/schemas/action/fcli-action-schema-dev-2.x.json
```

Generate comprehensive reference: `./gradlew generateAsciiDocActionDevelopment` → `fcli-other/fcli-doc/build/asciidoc/action-development.adoc`

Programmatic access: `#actionSchema()`, `#actionSpelFunctions()` (available inside actions)

## SpEL Expression Scope

- **`cli.options::default`** — Only `ActionSpelFunctions` + `#env()` + `#<ci>.env` (e.g. `#ado.env`, `#github.env`); NO action context, NO product-specific functions
- **`steps` section** — Full access: all SpEL functions, action variables, product-specific (`fod.*`, `ssc.*`), CI-specific (`github.*`, `gitlab.*`, `ado.*`)

## YAML/SpEL Pitfalls

- `#` means comment in YAML — quote expressions: `"${#ifBlank(x, 'y')}"`; also quote values containing `: ` (for example `::var:: --opt`)
- `:` in ternary — remove spaces or quote: `"${a ? b : c}"`
- Prefer `#ifBlank(value, default)` over ternary operators

## Step Nesting

- `do:` is the standard (replaces deprecated `steps:`); use for conditional/grouped steps
- Single action after `if:` can be inlined (no `do:` needed)
- `records.for-each` always uses `do:`

## Error Handling (`on.fail` / `on.success`)

All step elements support `on.fail` and `on.success` handlers. Without `on.fail`, failures terminate the action.

In `on.fail` blocks: `lastException.type`, `lastException.message`, `lastException.httpStatus` (REST only). Named elements get `${name}_exception`.

`throw` accepts: simple string, `{msg: "...", cause: ${exception}}`, or `{cause: ${exception}}` (rethrow).
`log.*` accepts: simple string or `{msg: "...", cause: ${exception}}`.

## REST Response Handling (`rest.call`)

- `response.type: json` (default): parse as JSON; fails if the response isn't valid JSON
- `response.type: text`: body as string in `${name}` (charset from `Content-Type`, UTF-8 default)
- `response.type: file` + `response.file: <expr>`: body saved to file; `${name}` = `{file, size, contentType, status}`
- `text`/`file` cannot be combined with `type: paged`, `log.progress` or `records.for-each`
- SSC/ScanCentral targets bulk the requests of a `rest.call` instruction only if all use `json`; put `text`/`file` requests in a separate `rest.call` to keep JSON requests bulked
- For SSC `/download/...` endpoints (file tokens), use `run.fcli` with the dedicated `download` commands instead

## Running fcli Commands (`run.fcli`)

- `cmd` (and `with.sessions` `login`/`logout`) accepts a plain command string or a single `${...}` expression returning a command builder: `${#fcli.cmd('fod sast-scan start').option('--rel', global.ci.rel)}` or `${#fcli.action('fod', 'setup-release').optionsFromGroup('setup')}`.
- Always use a builder when the command includes a non-constant value (CLI options, CI/repository/branch names, SSC/FoD data). Strings are re-split on whitespace/quotes after evaluation, so such values can inject extra fcli options. Built-in action tests reject `${...}` in command strings.
- Builder values are passed as single, literal arguments (no `@file` expansion, no `::var::` resolution); `.option`, `.optionDefault`, `.param`, `.params`, `.flag` and `.flags` fail the step on a `null`/blank value (`.flag` only on `null`; `false` omits the flag), so missing required values are caught early; use `.optionIfSet(name, value)` or `.optionDefaultIfSet(name, value)` for optional values, which omit the option if `null`/blank. `.optionsFromEnv`, `.optionDefaultsFromEnv`, `.optionsFromGroup` and `.paramsFromText` omit unset values. The `#fcli.cmd(...)` text may only contain the command name (like `'fod sast-scan start'`, optionally prefixed with `fcli`); add all options, including fixed ones like `--store`, through builder methods, and use `.paramVar(ref)` to pass a stored fcli variable as positional parameter, where `ref` is a variable name or `::name::` (default property), or `::name::propertyPath`.
- Methods: `.option(name, value)`, `.optionIfSet(name, value)`, `.flag(name, enabled)`, `.flags(list)` (author-written flag names, like `{'--a', '--b'}`), `.optionDefault(name, value)`/`.optionDefaultIfSet(name, value)` (only applied if not specified in `<PREFIX>_EXTRA_OPTS`), `.optionsFromGroup(group)`, `.param(value)`/`.params(list)`/`.paramVar(ref)` (placed after `--`), and `.optionsFromEnv(mapping)`/`.optionDefaultsFromEnv(mapping)` (author-written `--opt=ENV_NAME` pairs; values passed literally), plus `.paramsFromText(text)` to split trusted, pipeline-owner-supplied text into positional parameters (for example extra tool options), placed after `--`.
- Builders are immutable; every method returns a new builder, so a builder stored in an action variable can be safely extended.
- Env customization (`<PREFIX>_EXTRA_OPTS`, `<PREFIX>_ACTION` for `#fcli.action`) is enabled per action through `config: run.fcli.env-customization.default: true` (prefix = `run.fcli` entry name), or per command through `.envPrefix('PREFIX')`/`.envCustomization(false)`. A fixed `.option`/`.flag` that's also present under the same name in `<PREFIX>_EXTRA_OPTS` fails (aliases or `@file` entries may also fail for regular fcli commands; for actions, the fixed value wins); use `.optionDefault` for overridable options.
- Legacy string-returning functions (`#fcliCmd`, `#actionCmd`, `#opt`, `#optsFromEnv`, `#action.copyParametersFromGroup`) remain for backward compatibility only; don't use them in new `run.fcli` commands.
- Use `run.fcli::env` (map of env var name to SpEL template expression) to override environment variables for a single command, including `cmd` resolution (so it can replace or suppress `<envPrefix>_EXTRA_OPTS`), nested actions and tool subprocesses (overrides win over tool-specific env vars set by fcli); a null/blank value makes the variable unset (for example `USE_PACKAGE: ""` to stop a nested `package` action from reusing an existing package). Names are matched case-insensitively within fcli, so names in a single `env` map may not differ only in case; subprocesses get the name as written. Overrides intentionally don't apply to `on.success`, `on.fail` or `records.for-each` steps. To reuse the same overrides for multiple invocations, wrap the `run.fcli` step in an action function (`functions:`, with varying values as `args`) and call it through `#fn.call(...)` rather than duplicating the `env` map. Overrides only affect `#env(...)` (in any SpEL expression evaluated within the override scope, including the command's own `--query`/`--output expr=...`), other action env functions and env customization, `env:` option values and `fcli tool ... run`; other env vars read by fcli (like `FCLI_DEFAULT_*`, proxy or CI settings) aren't affected.

## Validation

1. `get_errors` tool for IDE validation
2. `./fcli <product> action help <path-to-yaml>` — fast syntax check (no rebuild)
3. `./gradlew build` — full validation
4. `./gradlew :fcli-core:fcli-<product>:test` — module tests

## Finding Examples

Search existing actions for patterns:
- SSC: `fcli-core/fcli-ssc/src/main/resources/com/fortify/cli/ssc/actions/zip/`
- FoD: `fcli-core/fcli-fod/src/main/resources/com/fortify/cli/fod/actions/zip/`
- Generic: `fcli-core/fcli-action/src/main/resources/com/fortify/cli/generic_action/actions/zip/`
- CI: look at `ci.yaml` in each product's actions directory
