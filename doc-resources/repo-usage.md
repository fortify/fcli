# {{var:repo-title}} - Usage Instructions

Fortify CLI usage instructions and manual pages are available online at {{var:gh-pages-url}}. 
Offline versions of the documentation in HTML and man-page formats can be downloaded from the [Releases]({{var:repo-url}}/releases) page.

## Aviator SAST source languages

The bundled source-extension mappings follow SCA source types, including `HCL` for `.hcl`/`.tf`,
`SOLIDITY` for `.sol`, and `CLOUDFORMATION` for `.template`. Existing `.cls` files still default to
`APEX`; conditional bytecode/archive mappings (`.class`, `.jar`, `.bc`) are not source fallbacks.
FPR exact-file metadata takes precedence over unambiguous FPR extension metadata, then the
issue's file type, and finally the bundled extension mappings. Actual file extensions are preserved.

Deploy updated clients first, then the compatible Aviator server. The server must accept `CPP` alongside
`C++`, `OBJC` alongside `OBJECTIVE_C`, and `OBJCPP` alongside `OBJECTIVE_CPP`, as well as legacy
`FLIGHT`/`SOLANA` and canonical `HCL`/`SOLIDITY`. Legacy `FLIGHT`, `SOLANA`, and `ARM` comment
mappings remain available for compatibility.

Clients leave the tier blank for the server to determine. Apart from the explicit secondary-header
policy below, GOLD categories, model policy and extensions are unchanged. `ADA`, `AI_RULES_FILES`, `BASH`, `CLOUDFORMATION`,
`DELPHI`, `ELIXIR`, `ERLANG`, `FORTRAN`, `GROOVY`, `KSH`, `LUA`, `PERL`, `POWERSHELL`, `QSHARP`,
`R`, and `RUST` remain server-determined SILVER unless denied. Unresolved `SECONDARY` stays
`SECONDARY`; only actual `.h`/`.hpp` extensions are eligible for GOLD under the server's C++ model
and category policy. Other `SECONDARY` files remain SILVER unless denied. The primary location is
the issue's last stack-trace element: its exact normalized FPR path type can override a `SECONDARY`
fallback, but another file's basename, type or extension cannot. Headers retain their actual extension;
clients do not infer universal C++ from `SECONDARY`. Other resolution precedence and the separate
`programmingLanguages` list are unchanged. An older server keeps secondary headers SILVER. Older
clients may send a neighboring file's type/extension, so upgrading only the server cannot reliably
identify those headers.

Extension alignment does not expand source annotation or marker cleanup. These retain the historical,
case-sensitive extension/syntax boundary, independently of the current language/comment YAML.
Newly mapped extensions (including Rust, Bash, SVG, FORTRAN and PowerShell) receive no synthetic
line numbers, and marker-like source suffixes are left unchanged during generation and application.
New per-file FPR syntax overrides are deferred: a custom extension marked JAVA is not annotated or
cleaned, and `.cpp` retains historical `//` syntax even when its FPR type is SECONDARY.
Canonical remapping does not change historical `.hcl`/`.tf` `#`, `.sol` `//`, or `.template` ARM `//`
annotation and cleanup. The pre-existing explicit-language annotation overload retains historical
syntax support; production enrichment does not use it to introduce FPR syntax overrides.
Standalone `.cursorrules` and `.windsurfrules` names are recognized case-insensitively at the root or
in directories, but are not annotated.

COBOL files are no longer annotated, including previously mapped `.cbl`/`.cob` and copybooks.
Appending `* L<n>` is unsafe for fixed/free COBOL; source text and line endings are preserved even
with a language-context override. The legacy COBOL `*` mapping is retained solely for cleaning
persisted markers on historically mapped `.cbl`/`.cob` extensions; newly mapped COBOL extensions
acquire no cleanup. Exact FPR COBOL metadata can suppress annotations, but cannot activate new syntax.
Generation, comparison and application share the historical extension-only cleanup boundary.

Remediation comparison deliberately retains the pre-alignment extension/syntax boundary, independently
of current annotation YAML. Newly mapped extensions do not activate regex comment stripping in either
whole-hunk or per-line comparison (including marker-like comments); distinct Rust URLs therefore remain
distinct. Existing extensions retain their comparison behavior, including legacy `.template` ARM `//`
and renamed `.hcl`/`.tf`/`.sol` syntax. This is not a general language scanner: regex stripping inside
older languages' literals remains a known, out-of-scope limitation. FORTRAN and PowerShell extensions
were not previously mapped and acquire no comment-insensitive comparison behavior.

Marker suffixes are not proof of provenance. Historical regex cleanup can still mistake literal text
for markers, including on repeated cleanup; this pre-existing limitation is explicitly out of scope.
There is no new ambiguity-rejection policy or generic lexer. Deferring annotation/cleanup expansion
avoids extending that behavior to newly mapped files or new FPR syntax overrides. Preview continues
to display the declared remediation text; generation and application retain historical cleanup.

## Docker Images

Docker images for fcli are built and published in the separate [fortify/fcli-docker](https://github.com/fortify/fcli-docker) repository.

Published images are available at [Docker Hub: fortifydocker/fcli](https://hub.docker.com/r/fortifydocker/fcli).

For more information about available Docker images and usage instructions, see the [fcli-docker repository](https://github.com/fortify/fcli-docker).

