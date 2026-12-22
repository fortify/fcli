# Changelog

## [3.31.1](https://github.com/fortify/fcli/compare/v3.31.0...v3.31.1) (2026-12-10)


### Bug Fixes

* `fcli aviator ssc audit-dast`: Resume unresolved findings after transient stream failures ([557def4](https://github.com/fortify/fcli/commit/557def4a735aa2cd7a41d74c9eeaedf9ca757eb2))
* `fcli aviator ssc audit-sast`: Keep reconnecting for up to 150 seconds after a connection loss ([557def4](https://github.com/fortify/fcli/commit/557def4a735aa2cd7a41d74c9eeaedf9ca757eb2))
* `fcli aviator ssc audit-sast`: Preserve usable results after terminal stream failures ([557def4](https://github.com/fortify/fcli/commit/557def4a735aa2cd7a41d74c9eeaedf9ca757eb2))
* `fcli aviator ssc audit`: Use the primary tag from SSC metadata instead of assuming Analysis ([1c7d8d4](https://github.com/fortify/fcli/commit/1c7d8d41dbaa5c5a712ec0e02e6518e6d231489c))
* `fcli aviator ssc audit`: Validate mapped output tags and preserve existing human-written values ([1c7d8d4](https://github.com/fortify/fcli/commit/1c7d8d41dbaa5c5a712ec0e02e6518e6d231489c))
* `fcli aviator ssc correlate-sast-dast`: Resume unresolved correlation requests after transient stream failures ([557def4](https://github.com/fortify/fcli/commit/557def4a735aa2cd7a41d74c9eeaedf9ca757eb2))
* `fcli aviator`: Standardize warnings and reduce diagnostic noise ([93618da](https://github.com/fortify/fcli/commit/93618da9e37785184372d67ae569ce4cd7a52ff6))
* `fcli`: Prevent console output from overlapping progress ([93618da](https://github.com/fortify/fcli/commit/93618da9e37785184372d67ae569ce4cd7a52ff6))

## [3.31.0](https://github.com/fortify/fcli/compare/v3.30.1...v3.31.0) (2026-12-03)


### Features

* `fcli aviator ssc audit-dast`: Add `--aviator-timeout`, with a 1-to-24-hour range and a 500-minute default ([ff097d1](https://github.com/fortify/fcli/commit/ff097d197f6b24e9c1aaddca537c3b0494b0da0d))
* `fcli aviator ssc audit-sast`: Add `--aviator-timeout`, with a 1-to-24-hour range and a 500-minute default ([ff097d1](https://github.com/fortify/fcli/commit/ff097d197f6b24e9c1aaddca537c3b0494b0da0d))
* `fcli aviator ssc correlate-sast-dast`: Add `--aviator-timeout`, with a 1-to-24-hour range and a 500-minute default ([ff097d1](https://github.com/fortify/fcli/commit/ff097d197f6b24e9c1aaddca537c3b0494b0da0d))


### Bug Fixes

* `fcli aviator ssc audit-dast`: Enforce a 500-minute stream timeout and upload completed audit results on timeout ([ff097d1](https://github.com/fortify/fcli/commit/ff097d197f6b24e9c1aaddca537c3b0494b0da0d))
* `fcli aviator ssc audit-sast`: Enforce a 500-minute stream timeout and upload completed audit results on timeout ([ff097d1](https://github.com/fortify/fcli/commit/ff097d197f6b24e9c1aaddca537c3b0494b0da0d))
* `fcli aviator ssc audit`: Align C and C++ finding languages with Aviator tiers ([0929660](https://github.com/fortify/fcli/commit/0929660405232f6c3b466741d29459e8a016f2b0))
* `fcli aviator ssc correlate-sast-dast`: Upload completed correlation results on timeout and allow retries against unchanged scans ([ff097d1](https://github.com/fortify/fcli/commit/ff097d197f6b24e9c1aaddca537c3b0494b0da0d))

## [3.30.1](https://github.com/fortify/fcli/compare/v3.30.0...v3.30.1) (2026-11-24)


### Bug Fixes

* `fcli aviator ssc audit-dast`: Upload engine-specific FPRs ([a979461](https://github.com/fortify/fcli/commit/a979461f16aaf0bc7df2a9727bea54680a945299))
* `fcli aviator ssc audit-sast`: Upload engine-specific FPRs ([a979461](https://github.com/fortify/fcli/commit/a979461f16aaf0bc7df2a9727bea54680a945299))
* Build native binaries with GraalVM CE 25.6.5.1 (based on JDK 25.0.5.1), which includes the November 2026 Java security fixes ([a25cb5b](https://github.com/fortify/fcli/commit/a25cb5b99c06df31816a3b1541f216eba3ed2177))

## [3.30.0](https://github.com/fortify/fcli/compare/v3.29.1...v3.30.0) (2026-11-12)


### Features

* Add Linux/arm64 release asset ([494a653](https://github.com/fortify/fcli/commit/494a653f14b9b3642da124e84ada72e316a24afb))

## [3.29.1](https://github.com/fortify/fcli/compare/v3.29.0...v3.29.1) (2026-11-02)


### Bug Fixes

* `fcli aviator ssc audit-dast`: Improve reliability for large DAST FPRs and avoid failures caused by server overload ([43607ce](https://github.com/fortify/fcli/commit/43607ceef19c83e9b77580a6c82527a6b1efc2ea))
* `fcli aviator ssc audit-sast`: Fix inconsistency in error handling of mismatched audit types ([1a73e8f](https://github.com/fortify/fcli/commit/1a73e8f9a8dad6a9372b608074516362cacf90c5))
* `fcli aviator ssc correlate-sast-dast`: Improve reliability for large correlations and report partial results when individual requests fail ([43607ce](https://github.com/fortify/fcli/commit/43607ceef19c83e9b77580a6c82527a6b1efc2ea))

## [3.29.0](https://github.com/fortify/fcli/compare/v3.28.3...v3.29.0) (2026-10-28)


### Features

* `fcli sc-sast scan prioritize`: New command to prioritize SC-SAST scan ([#1140](https://github.com/fortify/fcli/issues/1140)) ([d8c2cfd](https://github.com/fortify/fcli/commit/d8c2cfd07e9406a9d1a0467114ebce050c4c4466))


### Bug Fixes

* `fcli aviator`: Do not show credentials from the Aviator URL in messages and logs ([bb10f54](https://github.com/fortify/fcli/commit/bb10f54717aa785f39baf99bbc9cb0aba2860a12))
* `fcli aviator`: Fail fast with clear messages when ordinary commands cannot connect ([bb10f54](https://github.com/fortify/fcli/commit/bb10f54717aa785f39baf99bbc9cb0aba2860a12))
* `fcli aviator`: Keep the existing user session and admin config when validation fails ([bb10f54](https://github.com/fortify/fcli/commit/bb10f54717aa785f39baf99bbc9cb0aba2860a12))
* Enforce built-in CA-key distrust for certificate-verified fcli connections in JAR and native distributions, including default, custom, OS and trusted-URL stores, while preserving original trust-manager validation (CVE-2026-91403 and CVE-2026-114820) ([25a3752](https://github.com/fortify/fcli/commit/25a37525adb4256dcbd876f7d89616a8c8f264de))
* Remove distrusted CA certificates from the embedded default trust store in native binaries (CVE-2026-91403 and CVE-2026-114820) ([25a3752](https://github.com/fortify/fcli/commit/25a37525adb4256dcbd876f7d89616a8c8f264de))
* Upgrade dependencies ([e4a2aa2](https://github.com/fortify/fcli/commit/e4a2aa21e171bb25ea428bc6a885927537db11a4))

## [3.28.3](https://github.com/fortify/fcli/compare/v3.28.2...v3.28.3) (2026-10-21)


### Bug Fixes

* Don't attempt to load MacOS platform trust store in native binaries as this is broken (see https://github.com/oracle/graal/issues/10387) ([4aeade1](https://github.com/fortify/fcli/commit/4aeade13c74882e7f4da3a20becb5efeff3539b5))
* Fix warning messages not appearing on console ([4aeade1](https://github.com/fortify/fcli/commit/4aeade13c74882e7f4da3a20becb5efeff3539b5))
* SpEL expressions & queries: Automatically convert integer literals that exceed the maximum integer range to long values, to prevent expression parsing errors when the `L` (long) suffix is omitted by the user ([2f8cf43](https://github.com/fortify/fcli/commit/2f8cf43ea815e9f8448c042931c0c8af35b4e879))

## [3.28.2](https://github.com/fortify/fcli/compare/v3.28.1...v3.28.2) (2026-10-16)


### Bug Fixes

* `fcli aviator ssc audit-dast`: Improve exception output for non-technical errors; for example, report a clear message instead of a stack trace when the FPR is not a DAST FPR ([ff9fff9](https://github.com/fortify/fcli/commit/ff9fff9e8cb4080c1ae22c5c7e3457b1fe133e8c))
* `fcli aviator ssc audit-sast`: Report unavailable counts and quota decisions accurately ([6587f4f](https://github.com/fortify/fcli/commit/6587f4f2e0ceec5546d85ef852c5ed00b7f5ea5b))
* `fcli aviator ssc audit-sast`: Stop the presence check after the first eligible issue and validate counts for quota checks ([6587f4f](https://github.com/fortify/fcli/commit/6587f4f2e0ceec5546d85ef852c5ed00b7f5ea5b))
* `fcli aviator ssc audit-sast`: Throw exception & return non-zero exit code on failure, instead of returning a `FAILED` result with exit code 0                                                                              ([ff9fff9](https://github.com/fortify/fcli/commit/ff9fff9e8cb4080c1ae22c5c7e3457b1fe133e8c))
* `fcli aviator ssc audit`: Throw exception & return non-zero exit code on failure, instead of returning a `FAILED` result with exit code 0                                                                                   ([ff9fff9](https://github.com/fortify/fcli/commit/ff9fff9e8cb4080c1ae22c5c7e3457b1fe133e8c))
* `fcli aviator ssc audit`: Use the same preflight and quota checks as `audit-sast` ([6587f4f](https://github.com/fortify/fcli/commit/6587f4f2e0ceec5546d85ef852c5ed00b7f5ea5b))
* `fcli aviator ssc correlate-sast-dast`: Improve exception output for non-technical errors; for example, show the server error message (such as another operation already running for the application) without a stack trace ([ff9fff9](https://github.com/fortify/fcli/commit/ff9fff9e8cb4080c1ae22c5c7e3457b1fe133e8c))
* `fcli aviator`: Reduce repeated work and object retention during FPR parsing ([6587f4f](https://github.com/fortify/fcli/commit/6587f4f2e0ceec5546d85ef852c5ed00b7f5ea5b))
* `fcli aviator`: Resolve forward Reason trace references and parse ExternalEntries fields ([6587f4f](https://github.com/fortify/fcli/commit/6587f4f2e0ceec5546d85ef852c5ed00b7f5ea5b))

## [3.28.1](https://github.com/fortify/fcli/compare/v3.28.0...v3.28.1) (2026-10-09)


### Bug Fixes

* `fcli aviator ssc apply-remediations`: Add issue instance id's for skipped issues to output ([5b9f905](https://github.com/fortify/fcli/commit/5b9f905e3a685f2f0b039b7efb75953a65c78596))
* `fcli fod aviator apply-remediations`: Add issue instance id's for skipped issues to output ([5b9f905](https://github.com/fortify/fcli/commit/5b9f905e3a685f2f0b039b7efb75953a65c78596))
* `fcli tool fortifyaa`: Various fixes (consistent help output, allow use through `fcli tool env init`, ...) ([779c911](https://github.com/fortify/fcli/commit/779c91130ebabffa2baa480e7382c5a722cc6f2e))

## [3.28.0](https://github.com/fortify/fcli/compare/v3.27.0...v3.28.0) (2026-10-05)


### Features

* `fcli aviator connection diagnose`: New command for diagnosing Aviator connectivity and credentials ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc apply-remediations`: Add `--from-cache` to apply cached remediations offline ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc apply-remediations`: Add `--issue-ids` filtering for `--from-cache` ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc apply-remediations`: Add `--preview` to show proposed changes without modifying files ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc audit-dast`: New command for auditing DAST findings in SSC ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc audit-sast`: New command for auditing SAST findings in SSC ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc audit`: Deprecated; use `fcli aviator ssc audit-sast` instead ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc download-remediations-cache`: New command for caching Aviator-audited FPRs from SSC ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc prepare`: Add `last_dast_audit` attribute for bulk audit selection ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli fod aviator apply-remediations`: Add `--from-cache` to apply cached remediations offline ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli fod aviator apply-remediations`: Add `--issue-ids` filtering for `--from-cache` ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli fod aviator apply-remediations`: Add `--preview` to show proposed changes without modifying files ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli fod aviator download-remediations-cache`: New command for caching the latest static audited FPR ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* SSC `bulkaudit-dast` action: New preview action for bulk DAST auditing ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* SSC `bulkaudit-sast` action: New action for bulk SAST auditing ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* SSC `bulkaudit` action: Deprecated; use `bulkaudit-sast` instead ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))


### Bug Fixes

* `fcli aviator ssc apply-remediations`: Fix overlap detection for nested remediations ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc audit-dast`: Skip ineligible findings and honor server-provided audit tiers ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc correlate-sast-dast`: Correct result counts and report skip reasons ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator ssc correlate-sast-dast`: Preserve correlation state and skip previously tried pairs ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator`: Fix incorrect and duplicate warnings for built-in SSC Aviator tags ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli aviator`: Harden FPR XML processing against external entities ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* `fcli fod aviator apply-remediations`: Fix overlap detection for nested remediations ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))
* SSC `bulkcorrelate` action: Resolve `last_correlation` from SSC attribute definitions ([bc1dbaf](https://github.com/fortify/fcli/commit/bc1dbafee482b5fccb3501348e31dfeeb83923ce))

## [3.27.0](https://github.com/fortify/fcli/compare/v3.26.1...v3.27.0) (2026-10-02)


### Features

* `fcli * rest call`: Add `--response-file` option to save non-JSON responses to a file ([e4e0d1f](https://github.com/fortify/fcli/commit/e4e0d1f6951809529d05bcd0274a0918fc6f339d))
* `fcli tool faa`: New commands for registering and running Fortify Agentic Analyzer through fcli ([7a1254c](https://github.com/fortify/fcli/commit/7a1254cee2124c36d69a6400f22dfc29b855134f))
* `fod sast-scan start`: Add `--scan-policy` option to allow for specifying scan policy ([fd69bae](https://github.com/fortify/fcli/commit/fd69bae8ef9f5b8e475ab1fb836e5bbd50a6fdc6))
* fcli `--style` option: Add `[no-]csv-escape` styles to control escaping of cells that start with a formula trigger character like `=` or `@`; such cells are now escaped bhy default unless the `no-csv-escape` style is used ([6939022](https://github.com/fortify/fcli/commit/6939022571b7710435dda8c7010dea5a49d009c1))
* fcli actions framework: `rest.call`: Add `response.type` and `response.file` properties to save responses to a file ([e4e0d1f](https://github.com/fortify/fcli/commit/e4e0d1f6951809529d05bcd0274a0918fc6f339d))
* fcli actions framework: `rest.call`: Add support for text/non-JSON responses ([e4e0d1f](https://github.com/fortify/fcli/commit/e4e0d1f6951809529d05bcd0274a0918fc6f339d))


### Bug Fixes

* `fcli * rest call`: Show clear error message for non-JSON responses, suggesting `--response-file` ([e4e0d1f](https://github.com/fortify/fcli/commit/e4e0d1f6951809529d05bcd0274a0918fc6f339d))
* `fcli ai-assist mcp`: Validate query field names ([93ed367](https://github.com/fortify/fcli/commit/93ed3677255de0d9cc9c309dc20756b2b889feb6))
* `fcli aviator`: Add maximum recursion depth when parsing FPR files ([6939022](https://github.com/fortify/fcli/commit/6939022571b7710435dda8c7010dea5a49d009c1))
* `fcli aviator`: Improve log masking ([be4d2aa](https://github.com/fortify/fcli/commit/be4d2aa9c574c30662db84b87582c493d56a4667))
* `fcli license`: Don't follow symbolic links when recursively cleaning report directory ([6939022](https://github.com/fortify/fcli/commit/6939022571b7710435dda8c7010dea5a49d009c1))
* `fcli ssc access-control create-local-user`: Improve log masking of sensitive values ([93ed367](https://github.com/fortify/fcli/commit/93ed3677255de0d9cc9c309dc20756b2b889feb6))
* `fcli ssc access-control update-local-user`: Improve log masking of sensitive values ([93ed367](https://github.com/fortify/fcli/commit/93ed3677255de0d9cc9c309dc20756b2b889feb6))
* `fcli ssc action run`: Disable DTD processing & external entities when processing FPR files ([93ed367](https://github.com/fortify/fcli/commit/93ed3677255de0d9cc9c309dc20756b2b889feb6))
* `fcli tool definitions update`: Skip up-to-date check for local update file or different source ([a484363](https://github.com/fortify/fcli/commit/a4843636c242b6f4c3b991e0c18e78f0647c1449))
* `fcli tool`: Fail on HTTP errors when downloading tools, tool definitions or extensions, instead of saving the error page as the downloaded file ([e4e0d1f](https://github.com/fortify/fcli/commit/e4e0d1f6951809529d05bcd0274a0918fc6f339d))
* `fcli tool`: Validate version strings ([be4d2aa](https://github.com/fortify/fcli/commit/be4d2aa9c574c30662db84b87582c493d56a4667))
* `fod sast-scan start`: Don't override existing scan policy if `--scan-policy` is not supplied (fixes [#1095](https://github.com/fortify/fcli/issues/1095)) ([fd69bae](https://github.com/fortify/fcli/commit/fd69bae8ef9f5b8e475ab1fb836e5bbd50a6fdc6))
* Download commands: Don't overwrite existing files if download fails or file is not ready yet ([e4e0d1f](https://github.com/fortify/fcli/commit/e4e0d1f6951809529d05bcd0274a0918fc6f339d))
* fcli actions framework: `rest.call`: Consistently invoke `on.fail` handlers for failing single SSC requests, like for other targets ([e4e0d1f](https://github.com/fortify/fcli/commit/e4e0d1f6951809529d05bcd0274a0918fc6f339d))
* fcli actions: Don't fail custom signature verification if public-keys directory doesn't exist (fixes [#1121](https://github.com/fortify/fcli/issues/1121)) ([500c7ae](https://github.com/fortify/fcli/commit/500c7aee323f3e09e8cf7e23b584b4492bc12d64))
* Show error response bodies retrieved as bytes or files as text in HTTP error messages, instead of object references like `[B@54d116d5` ([e4e0d1f](https://github.com/fortify/fcli/commit/e4e0d1f6951809529d05bcd0274a0918fc6f339d))

## [3.26.1](https://github.com/fortify/fcli/compare/v3.26.0...v3.26.1) (2026-09-22)


### Bug Fixes

* Skip unused FoD vulnerability filters for large-tenant performance ([80c6b1b](https://github.com/fortify/fcli/commit/80c6b1bd24de0c51ee6a9bfe4f919f6af9b83f2d))

## [3.26.0](https://github.com/fortify/fcli/compare/v3.25.0...v3.26.0) (2026-09-18)


### Features

* SSC `ci` action: Add support for running DAST scans using existing DAST settings in SSC, and optionally waiting for DAST scan completion ([3bc78d7](https://github.com/fortify/fcli/commit/3bc78d72b8ddcea7a21080113ecea6cca8b0319c))


### Bug Fixes

* `fcli aviator ssc apply-remediations`: Improve handling of non-writable files ([270a143](https://github.com/fortify/fcli/commit/270a143777ec57ebae2acc951781657dd914aac3))
* `fcli aviator ssc apply-remediations`: Improve handling of overlapping remediations ([f4a46aa](https://github.com/fortify/fcli/commit/f4a46aa2d04bbcbfd6c865888c52b9ff519f9cce))
* `fcli aviator ssc apply-remediations`: More accurate application of auto-remediations ([f4a46aa](https://github.com/fortify/fcli/commit/f4a46aa2d04bbcbfd6c865888c52b9ff519f9cce))
* `fcli fod aviator apply-remediations`: Improve handling of non-writable files ([270a143](https://github.com/fortify/fcli/commit/270a143777ec57ebae2acc951781657dd914aac3))
* `fcli fod aviator apply-remediations`: Improve handling of overlapping remediations ([f4a46aa](https://github.com/fortify/fcli/commit/f4a46aa2d04bbcbfd6c865888c52b9ff519f9cce))
* `fcli fod aviator apply-remediations`: More accurate application of auto-remediations ([f4a46aa](https://github.com/fortify/fcli/commit/f4a46aa2d04bbcbfd6c865888c52b9ff519f9cce))
* `fcli fod`: Change id fields from `int` to `long` to avoid potential integer overflows ([93f166d](https://github.com/fortify/fcli/commit/93f166d09c0c0c033f25e458e3a26de1c9052001))
* `fcli ssc ac create-local-user`: The `--roles` option now properly accepts role names as per option description ([05bf6c4](https://github.com/fortify/fcli/commit/05bf6c4c89343a0c31af3a5269b4396866c399ef))
* `fcli ssc ac update-local-user`: The `--roles`, `--add-roles`, and `--rm-roles` options now properly accept role names as per option description ([05bf6c4](https://github.com/fortify/fcli/commit/05bf6c4c89343a0c31af3a5269b4396866c399ef))
* Various MCP & Aviator security fixes ([99fa798](https://github.com/fortify/fcli/commit/99fa798125fada823d64265470ddf0f86fba1c21))

## [3.25.0](https://github.com/fortify/fcli/compare/v3.24.0...v3.25.0) (2026-08-31)


### Features

* `fcli aviator ssc audit`: Add `--force-reaudit` to re-audit Aviator-processed issues without overwriting human triage ([840ee90](https://github.com/fortify/fcli/commit/840ee90beed814507f06c01c0e456f1b610f4234))


### Bug Fixes

* `fcli aviator ssc apply-remediations`: Skip remediations when source context matches multiple locations ([840ee90](https://github.com/fortify/fcli/commit/840ee90beed814507f06c01c0e456f1b610f4234))

## [3.24.0](https://github.com/fortify/fcli/compare/v3.23.3...v3.24.0) (2026-08-21)


### Features

* `fcli ai-assist mcp start-stdio`: Add `--server-name` option to configure custom MCP server name, defaulting to either `fcli-<module>` or `fcli` (depending on whether `--module` is specified) ([65ddc65](https://github.com/fortify/fcli/commit/65ddc653789849de6d5703c5b40a5058df95c1c7))
* `fcli aviator ssc apply-remediations`: Add `--source-encodings` option for source file decoding and encoding ([e63c814](https://github.com/fortify/fcli/commit/e63c814e531c5aab8748a145dff4000c0c21913e))
* `fcli aviator ssc audit`: Add `--source-encodings` option for source decoding and audit skip reporting ([e63c814](https://github.com/fortify/fcli/commit/e63c814e531c5aab8748a145dff4000c0c21913e))
* `fcli fod aviator apply-remediations`: Add `--source-encodings` option for source file decoding and encoding ([e63c814](https://github.com/fortify/fcli/commit/e63c814e531c5aab8748a145dff4000c0c21913e))
* `fcli fod issue get`: New command for retrieving issue data for a single issue ([f4f5bf1](https://github.com/fortify/fcli/commit/f4f5bf1498a4ff79ba4c8db38a317508373f43ec))
* `fcli fod session login`: Add `--code` and `--totp` options to support MFA-based logins (resolves [#1059](https://github.com/fortify/fcli/issues/1059)) ([cf882bb](https://github.com/fortify/fcli/commit/cf882bb41eafa92f66e570facad1fb0a008a78f5))
* `fcli ssc issue get`: New command for retrieving issue data for a single issue ([f4f5bf1](https://github.com/fortify/fcli/commit/f4f5bf1498a4ff79ba4c8db38a317508373f43ec))


### Bug Fixes

* `fcli aviator ssc apply-remediations`: apply source edits using the encoding declared in `audit.fvdl` instead of assuming UTF-8 ([71919f7](https://github.com/fortify/fcli/commit/71919f76a58fa21ba029b03659ee7202c010e16f))
* `fcli aviator ssc apply-remediations`: Atomic Remediation with Exception Handling and Compliance Reporting ([92bcbe1](https://github.com/fortify/fcli/commit/92bcbe1aa035ec29a807075333ce3603545ca55d))
* `fcli aviator ssc audit`: Upload only issues written in the current audit run ([#1063](https://github.com/fortify/fcli/issues/1063)) ([97e587a](https://github.com/fortify/fcli/commit/97e587ab0cd730b3fff76c8d4f1963cb63e5f2d0))
* `fcli fod aviator apply-remediations`: apply source edits using the encoding declared in `audit.fvdl` instead of assuming UTF-8 ([71919f7](https://github.com/fortify/fcli/commit/71919f76a58fa21ba029b03659ee7202c010e16f))
* `fcli fod aviator apply-remediations`: Atomic Remediation with Exception Handling and Compliance Reporting ([92bcbe1](https://github.com/fortify/fcli/commit/92bcbe1aa035ec29a807075333ce3603545ca55d))
* `fcli fod dast-scan start`: Restore  `--vpn` support and 422 active-scan fallback (lost in Aviator 26.2 merge) ([fbf4f7b](https://github.com/fortify/fcli/commit/fbf4f7bcbd20f24e56445a2b70adc056d7e115fc))
* `fcli fod dast-scan start`: Restore fix to allow DAST scan to start if no prior scans exist (lost in Aviator 26.2 merge) (fixes [#1068](https://github.com/fortify/fcli/issues/1068)) ([fbf4f7b](https://github.com/fortify/fcli/commit/fbf4f7bcbd20f24e56445a2b70adc056d7e115fc))
* `fcli fod microservice create`: Re-add non-microservice application guard (lost in Aviator 26.2 merge) ([fbf4f7b](https://github.com/fortify/fcli/commit/fbf4f7bcbd20f24e56445a2b70adc056d7e115fc))

## [3.23.3](https://github.com/fortify/fcli/compare/v3.23.2...v3.23.3) (2026-07-15)


### Bug Fixes

* FoD/SSC `github-remediations-pr` action: Use proper PR target branch on `pull_request` triggers ([15284b3](https://github.com/fortify/fcli/commit/15284b3f9bca9d61cf05bf6ec882985bb4d7b007))

## [3.23.2](https://github.com/fortify/fcli/compare/v3.23.1...v3.23.2) (2026-07-13)


### Bug Fixes

* SSC/Aviator: Fix additional potential 'out of range' errors (change data types from int to long) ([36a741c](https://github.com/fortify/fcli/commit/36a741c88f30c93bde57f82120ea43fffb2bd688))

## [3.23.1](https://github.com/fortify/fcli/compare/v3.23.0...v3.23.1) (2026-07-13)


### Bug Fixes

* `fcli aviator`: Apply proxy settings on gRPC calls to Aviator backend ([8ab1131](https://github.com/fortify/fcli/commit/8ab11313311f38b8239802b5cc44dc240ec1b0b9))
* `fcli license ncd-report`: Ignore unknown properties when reading reports for better forward-compatibility ([13079f8](https://github.com/fortify/fcli/commit/13079f83c0f2ac45b914fb7a9f9e2ae45a185efd))
* SSC/Aviator: Fix potential 'out of range' errors (change data types from int to long) ([68007f3](https://github.com/fortify/fcli/commit/68007f3513ac8fdd9a300dc91dfcfdbfb03809c7))

## [3.23.0](https://github.com/fortify/fcli/compare/v3.22.0...v3.23.0) (2026-07-10)


### Features

* `fcli aviator app add-entitlement`: New command for adding an entitlement to an existing Fortify Aviator application ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli aviator ssc apply-remediations`: Include modified files in command output ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli aviator ssc correlate-sast-dast`: New command for correlating SAST and DAST findings in SSC, persisting correlation state, and uploading updated FPR artifacts ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli aviator ssc prepare`: Support SSC 26.2+ system-managed Aviator tags and synchronize the `last_correlation` attribute ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli fod aviator apply-remediations`: Include modified files in command output ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli license ncd-report *`: Add dormant tracking across contributors and repositories, include dormant counts in `summary.txt`, and generate top-level `repositories.csv` with dormant and raw count fields ([777ae11](https://github.com/fortify/fcli/commit/777ae1193110106e40a3e74fcb15a1bceccc4bdd))
* `fcli license ncd-report get-summary`: New command for displaying report summary from existing NCD report ([777ae11](https://github.com/fortify/fcli/commit/777ae1193110106e40a3e74fcb15a1bceccc4bdd))
* `fcli license ncd-report list-contributors`: Add `--embed` option to embed contributor repositories ([777ae11](https://github.com/fortify/fcli/commit/777ae1193110106e40a3e74fcb15a1bceccc4bdd))
* `fcli license ncd-report list-contributors`: Include `dormant` status in default table output ([777ae11](https://github.com/fortify/fcli/commit/777ae1193110106e40a3e74fcb15a1bceccc4bdd))
* `fcli license ncd-report list-repositories`: New command (alias `lsr`) to list repositories with status, dormant flag, raw commit/contributor counts, source report metadata for federated reports, with optional `--embed` option to embed contributors or all authors for each repository ([777ae11](https://github.com/fortify/fcli/commit/777ae1193110106e40a3e74fcb15a1bceccc4bdd))
* `fcli license ncd-report validate-sources`: New command to validate & introspect sources defined in NCD report configuration file ([777ae11](https://github.com/fortify/fcli/commit/777ae1193110106e40a3e74fcb15a1bceccc4bdd))
* SSC `bulkcorrelate` action: New preview action for running Aviator SAST-DAST correlation across SSC application versions in bulk ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))


### Bug Fixes

* `fcli aviator ssc audit`: Fix preflight issue counting when using `--no-filterset` ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli aviator ssc audit`: Reject incompatible `--skip-if-exceeding-quota` and `--folder-priority-order` options ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli aviator ssc audit`: Validate SSC Aviator tags before upload to prevent silent audit result loss ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli aviator`: Prefer FPR source file types over configured extension fallback ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli aviator`: Record issue suppression state changes in audit history ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli aviator`: Validate admin sessions for Aviator gRPC operations ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))
* `fcli fod aviator apply-remediations`: Show only relevant fields in command output ([5a492df](https://github.com/fortify/fcli/commit/5a492df15d0a799952b94d0f3cccbe6295291f33))

## [3.22.0](https://github.com/fortify/fcli/compare/v3.21.0...v3.22.0) (2026-07-01)


### Features

* fcli action framework: Add base64 & HTTP-related SpEL functions ([2ac1546](https://github.com/fortify/fcli/commit/2ac1546c7689850558b509ea370d24e98cff34d6))
* fcli actions framework: Add various SpEL functions related to `git` and CI systems ([25adc0e](https://github.com/fortify/fcli/commit/25adc0e39a2ef548cb3b8fe4bc91c510279aa8eb))
* FoD `ci` action: Add `DO_AVIATOR_REMEDIATIONS` to support pushing Aviator remediations to the remote repository and (if running on GitHub) raising a PR
* FoD `ci` action: Enhance `DO_PR_COMMENT` to support Azure DevOps and GitLab ([7caeb12](https://github.com/fortify/fcli/commit/7caeb12ade9dbb5bc676899f2a64a972100f6350))
* FoD: Add `ado-pr-comment` built-in action to generate Fortify comments on Azure DevOps pull requests ([7caeb12](https://github.com/fortify/fcli/commit/7caeb12ade9dbb5bc676899f2a64a972100f6350))
* FoD: Add `github-remediations-pr` built-in action for raising a GitHub Pull Request with Aviator remediations ([25adc0e](https://github.com/fortify/fcli/commit/25adc0e39a2ef548cb3b8fe4bc91c510279aa8eb))
* FoD: Add `gitlab-mr-comment` built-in action to generate Fortify comments on GitLab merge requests ([7caeb12](https://github.com/fortify/fcli/commit/7caeb12ade9dbb5bc676899f2a64a972100f6350))
* FoD: Add `push-remediations` built-in action for applying Aviator remediations and pushing these changes onto new remote branch ([25adc0e](https://github.com/fortify/fcli/commit/25adc0e39a2ef548cb3b8fe4bc91c510279aa8eb))
* SSC `ci` action: Add `DO_AVIATOR_REMEDIATIONS` to support pushing Aviator remediations to the remote repository and (if running on GitHub) raising a PR
* SSC: Add `github-remediations-pr` built-in action for raising a GitHub Pull Request with Aviator remediations ([25adc0e](https://github.com/fortify/fcli/commit/25adc0e39a2ef548cb3b8fe4bc91c510279aa8eb))
* SSC: Add `push-remediations` built-in action for applying Aviator remediations and pushing these changes onto new remote branch ([25adc0e](https://github.com/fortify/fcli/commit/25adc0e39a2ef548cb3b8fe4bc91c510279aa8eb))

## [3.21.0](https://github.com/fortify/fcli/compare/v3.20.0...v3.21.0) (2026-06-26)


### Features

* 'fcli fod app list-users': New command to list users assigned to an application (resolves [#1008](https://github.com/fortify/fcli/issues/1008)) ([018721d](https://github.com/fortify/fcli/commit/018721d6829228602544e79d45bd7574b97a045f))
* `fcli fod sast-scan start`: Add `--in-progress-action` and `--entitlement-preference` options ([4312743](https://github.com/fortify/fcli/commit/431274380ba817580c9db2d36b3c9d46c4e57e3a))
* `fcli license ncd-report create`: Add `--end-date` option to allow for generating historical reports ([4a0864b](https://github.com/fortify/fcli/commit/4a0864b4181b4574a522fef76e1d37ffad21a712))
* `fcli license ncd-report list-contributors`: New command for listing contributors in NCD report ([4a0864b](https://github.com/fortify/fcli/commit/4a0864b4181b4574a522fef76e1d37ffad21a712))
* `fcli license ncd-report merge`: New command for merging NCD reports ([4a0864b](https://github.com/fortify/fcli/commit/4a0864b4181b4574a522fef76e1d37ffad21a712))
* `fcli license ncd-report update-contributor-status`: New command for updating contributor status based on manual or AI review ([4a0864b](https://github.com/fortify/fcli/commit/4a0864b4181b4574a522fef76e1d37ffad21a712))
* `fcli ssc issue update`: Add `--extend` option to allow for adding new values to extensible custom tags ([a201fd2](https://github.com/fortify/fcli/commit/a201fd2215f89ecd603c74a0266b4d990964d161))


### Bug Fixes

* `fcli * action run`: Only mask credentials in remote action URLs; do not mask plain action names ([8a9ffeb](https://github.com/fortify/fcli/commit/8a9ffeb3610ea0d0a2c18c3394938a0945c6104e))
* `fcli fod issue update`: Make `--user` option optional ([6951f77](https://github.com/fortify/fcli/commit/6951f7705362edbee14a944ca3df287915bd17ca))
* `fcli ssc`: Add support for ScanCentral DAST attributes in attribute-related operations ([f8cc477](https://github.com/fortify/fcli/commit/f8cc4777ace9a5a2b60ec401fbeeee2f03a6ebe6))
* FoD `release-summary` action: Fix exception on releases with no open vulnerabilities ([b7c1b84](https://github.com/fortify/fcli/commit/b7c1b8401fdcb14902ec6160c638be04ced67272))
* RPC/MCP servers: Refresh trust manager on changed configuration ([#1039](https://github.com/fortify/fcli/issues/1039)) ([7a8fe5b](https://github.com/fortify/fcli/commit/7a8fe5b78081702dd50467fe714f707c96646809))

## [3.20.0](https://github.com/fortify/fcli/compare/v3.19.0...v3.20.0) (2026-06-05)


### Features

* `fcli ai-assist extensions list-assistants`: New command to list supported AI coding assistants with detection and installation status ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* `fcli ai-assist extensions list-installed`: New command to list currently installed Fortify extensions per coding assistant and content type ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* `fcli ai-assist extensions list-versions`: New command to list available extension versions from tool definitions ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* `fcli ai-assist extensions setup`: New command to install/update Fortify extensions (skills, agents, ...) for AI coding assistants (Claude Code, GitHub Copilot, OpenAI Codex, Gemini CLI) with auto-detection, target deduplication, and digest verification ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* `fcli ai-assist extensions uninstall`: New command to remove installed Fortify extensions, with optional `--dir` for directory-specific removal ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* `fcli ai-assist mcp create-http-config`: New command to generate sample HTTP MCP server config files for SSC or FoD ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* `fcli ai-assist mcp start-http`: New command to start an HTTP MCP server exposing imported action functions, with per-request auth headers for SSC and FoD ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* `fcli ai-assist mcp start-stdio`: New command replacing `fcli util mcp-server start` for starting the fcli MCP server over stdio ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* `fcli config truststore`: Add `add-trusted-url`, `list-trusted-urls`, and `remove-trusted-url` commands ([1dd7d69](https://github.com/fortify/fcli/commit/1dd7d697e90f06c265bb62936e667460ad1895e3))
* `fcli util mcp-server start`: Deprecated in favor of `fcli ai-assist mcp start-stdio`; delegates all arguments to the new command ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* Add `--header`/`-H` option on `session login` and selected other commands to allow for specifying custom headers to be used on requests to the respective target system(s), for example for reverse proxy / access gateway authentication ([708cd54](https://github.com/fortify/fcli/commit/708cd545c30b0f21b43eb17e5a6bb86112219e7d))
* Add `fod *-scan update` commands to allow scan attributes to be updated (closes [#913](https://github.com/fortify/fcli/issues/913)) ([8df8504](https://github.com/fortify/fcli/commit/8df8504f2cc093e9fea9915d4a91d956b3386ac9))
* Add `headers` configuration option in MSP/NCD report configuration files ([708cd54](https://github.com/fortify/fcli/commit/708cd545c30b0f21b43eb17e5a6bb86112219e7d))
* Add support for authenticated URL access (closes [#1009](https://github.com/fortify/fcli/issues/1009)) ([7609d10](https://github.com/fortify/fcli/commit/7609d10d1b5500463006bc077305bfb01dceecc5))


### Bug Fixes

* `fcli aviator ssc apply-remediations`: Fix potential `IndexOutOfBoundsException` in fuzzy context matching ([634f5a5](https://github.com/fortify/fcli/commit/634f5a527b7abaa841c31e0fb61bdb6fc79e252c))
* `fcli fod aviator apply-remediations`: Fix potential `IndexOutOfBoundsException` in fuzzy context matching ([634f5a5](https://github.com/fortify/fcli/commit/634f5a527b7abaa841c31e0fb61bdb6fc79e252c))
* `fcli sc-sast sensor list`: Include full sensor details independent of filtering options; previously `--pool`, `--appversion`, and `--latest-only` returned only compatible client versions instead of full sensor records ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* `fcli tool definitions update`: Ignore spurious intermediate directories in custom `tool-definitions.zip` ([1c6916a](https://github.com/fortify/fcli/commit/1c6916afd8d7b4758b8fb89b47db1f5914266857))
* Certificates from system trust store are now being properly applied on all HTTPS requests ([454ff81](https://github.com/fortify/fcli/commit/454ff81920cae7c9780e4608d8e0bd1f3f22ec8d))
* Fix `--auto-required-attrs` default values for INTEGER and DATE attribute types ([#1027](https://github.com/fortify/fcli/issues/1027)) ([16b41ea](https://github.com/fortify/fcli/commit/16b41ea9952dc6b8432e15339b8689a8db20a7fc))

## [3.19.0](https://github.com/fortify/fcli/compare/v3.18.0...v3.19.0) (2026-05-11)


### Features

* `fcli aviator ssc audit`: Add suppression exclusions in tag mapping configuration ([#991](https://github.com/fortify/fcli/issues/991)) ([8400aff](https://github.com/fortify/fcli/commit/8400aff83f134a1e2c03f699db8c74f6cc83c7bf))
* `fcli fod app/release update`: Add `--auto-required-attrs` option to automatically set required attributes that were not set before ([d172ce6](https://github.com/fortify/fcli/commit/d172ce664ab9a21978ab58cabeac470f2b519033))
* `fcli fod issue update`: Add `--all`/`--include-all` option for updating all issues for a release ([0d0d7a5](https://github.com/fortify/fcli/commit/0d0d7a5954cbbe010456f76a9ed3127e98fffb35))
* Load trusted certificates from system trust store if available, in addition to existing Java trust store configuration ([786e345](https://github.com/fortify/fcli/commit/786e345d214b2caaf1dbce1e3358b863cd778c2e))


### Bug Fixes

* `fcli fod issue update`: Add `--issue-ids` alias for `--vuln-ids` for consistency ([0d0d7a5](https://github.com/fortify/fcli/commit/0d0d7a5954cbbe010456f76a9ed3127e98fffb35))
* `fcli fod issue update`: Correct description of `--user` option ([0d0d7a5](https://github.com/fortify/fcli/commit/0d0d7a5954cbbe010456f76a9ed3127e98fffb35))
* `fcli fod issue update`: Update descriptions to use issues (vulnerabilities) consistently ([0d0d7a5](https://github.com/fortify/fcli/commit/0d0d7a5954cbbe010456f76a9ed3127e98fffb35))

## [3.18.0](https://github.com/fortify/fcli/compare/v3.17.0...v3.18.0) (2026-04-22)


### Features

* `fcli fod * list`: Add `--fetch` option on most `list` commands to fetch subset of records from FoD ([2bba9c5](https://github.com/fortify/fcli/commit/2bba9c513b011845579fd4b6340f4ffc1326d84c))
* `fcli fod session list`: Add `--validate` option to check validity of FoD OAuth token ([525e13f](https://github.com/fortify/fcli/commit/525e13ff93d6a2500b7fdb245585488b64852961))
* `fcli sc-dast * list`: Add `--fetch` option on most `list` commands to fetch subset of records from ScanCentral DAST ([2bba9c5](https://github.com/fortify/fcli/commit/2bba9c513b011845579fd4b6340f4ffc1326d84c))
* `fcli sc-sast * list`: Add `--fetch` option on some `list` commands that utilize SSC REST endpoints to fetch subset of records from SSC ([2bba9c5](https://github.com/fortify/fcli/commit/2bba9c513b011845579fd4b6340f4ffc1326d84c))
* `fcli ssc * list`: Add `--fetch` option on most `list` commands to fetch subset of records from SSC ([2bba9c5](https://github.com/fortify/fcli/commit/2bba9c513b011845579fd4b6340f4ffc1326d84c))
* `fcli ssc session list`: Add `--validate` option to check and update session data based on current SSC token state (token deleted, expiry date changed, ...) ([525e13f](https://github.com/fortify/fcli/commit/525e13ff93d6a2500b7fdb245585488b64852961))
* `fcli ssc tag`: Add `--[no-]extensible` option to `create` and `update` commands ([d92c7bd](https://github.com/fortify/fcli/commit/d92c7bd6c7f7bcf651a8896528446619b966b55f))
* `fcli util all-commands list`: Enrich output with module category (`PRODUCT`/`CONFIG`/`UTIL`) and session requirement metadata ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* `fcli util mcp-server start`: `--module` option is now optional (at least one of `--module` or `--import` must be specified) ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* `fcli util mcp-server start`: Add `--import` option for importing action YAML files, exposing exported action functions as MCP tools or resource templates ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* `fcli util mcp-server start`: Support MCP resource templates via function `meta.mcp.resource` metadata ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* `fcli util rpc-server start`: New JSON-RPC server command for programmatic fcli access (hidden, for internal use only for now) ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* fcli `--style` option: Add `[no-]envelope` style for various output formats like JSON and YAML to allow for outputting paging and potentially other metadata ([2bba9c5](https://github.com/fortify/fcli/commit/2bba9c513b011845579fd4b6340f4ffc1326d84c))
* fcli action framework: Add `#fcli.listCommands()`, `#fcli.listCommands(query)`, `#fcli.getCommandSpec(command)`, and `#fcli.getCommandArgs(command)` SpEL functions for querying available fcli commands from within action YAML ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* fcli action framework: Add `fn.yield` step for emitting records from streaming functions, with automatic consumer termination detection ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* fcli action framework: Add `functions` support — define reusable functions in action YAML with typed arguments, return values, and streaming (lazy `fn.yield`) capabilities; invoke via `#fn.call('name', args...)` SpEL function ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* fcli action framework: Add `sleep` step for pausing execution for a SpEL-evaluated duration in milliseconds ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* fcli action framework: Add `with.product` step for establishing product context (SSC/FoD) within action steps, making product-specific SpEL functions and REST targets available without running product-specific action commands ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* fcli action framework: Emit `<key>.metadata` variable on `run.fcli` instructions to allow actions to access paging and potentially other metadata produced by the fcli command ([2bba9c5](https://github.com/fortify/fcli/commit/2bba9c513b011845579fd4b6340f4ffc1326d84c))


### Bug Fixes

* `fcli aviator ssc audit`: Improve filter set handling ([#981](https://github.com/fortify/fcli/issues/981)) ([c23d9e1](https://github.com/fortify/fcli/commit/c23d9e1e365be7006dda5d707e143d368b5a77b7))
* `fcli fod dast-scan get-config`: Fix `NullPointerException` when DAST Automated scan has not been configured ([7e84eee](https://github.com/fortify/fcli/commit/7e84eee24fadea2ebed4b52f1ed8b7787ba264ad))
* `fcli fod dast-scan setup-*`: Improve error messaging with information on locked settings. ([7e84eee](https://github.com/fortify/fcli/commit/7e84eee24fadea2ebed4b52f1ed8b7787ba264ad))
* `fcli util mcp-server start`: Fix option `required` reporting for options inside optional argument groups ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* Fix potential concurrent modification of global values in multi-threaded contexts (e.g., async jobs in RPC/MCP servers) ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))
* Fix some potential issues related to fcli stdio handling ([f64243e](https://github.com/fortify/fcli/commit/f64243ebaeb69f7581114e5912b05a2bd0f42ccc))

## [3.17.0](https://github.com/fortify/fcli/compare/v3.16.0...v3.17.0) (2026-04-10)


### Features

* `fcli aviator entitlement list-dast`: New command for querying DAST entitlements (credit-based model) ([8521a9f](https://github.com/fortify/fcli/commit/8521a9ff0a5c66264948488b1df09ac2a24ae0af))
* `fcli aviator entitlement list-sast`: New command for querying SAST entitlements ([8521a9f](https://github.com/fortify/fcli/commit/8521a9ff0a5c66264948488b1df09ac2a24ae0af))
* `fcli aviator entitlement list`: Deprecated; use `fcli aviator entitlement list-sast` instead ([8521a9f](https://github.com/fortify/fcli/commit/8521a9ff0a5c66264948488b1df09ac2a24ae0af))
* `fcli aviator ssc apply-remediations`: Add `--latest`, `--all`, `--since`, `--av` options for easier selection of Aviator-processed artifacts ([8521a9f](https://github.com/fortify/fcli/commit/8521a9ff0a5c66264948488b1df09ac2a24ae0af))
* `fcli aviator ssc audit` : Add `--folder-priority-order` option to prioritize folder for issues selection if open issues exceed aviator app quota ([8521a9f](https://github.com/fortify/fcli/commit/8521a9ff0a5c66264948488b1df09ac2a24ae0af))
* `fcli aviator ssc audit`: Add `--skip-if-exceeding-quota` option to skip audits if open issues exceed aviator app quota ([8521a9f](https://github.com/fortify/fcli/commit/8521a9ff0a5c66264948488b1df09ac2a24ae0af))
* `fcli aviator ssc audit`: Add `--test-exceeding-quota` option for dry-run mode to report potential skips without auditing if open issues exceed aviator app quota ([8521a9f](https://github.com/fortify/fcli/commit/8521a9ff0a5c66264948488b1df09ac2a24ae0af))
* `fcli fod aviator apply-remediations`: New command for applying Aviator remediations from Fortify on Demand ([8521a9f](https://github.com/fortify/fcli/commit/8521a9ff0a5c66264948488b1df09ac2a24ae0af))
* `fcli sc-dast scan delete`: Add `--force` option to request forced deletion ([0fb8a4d](https://github.com/fortify/fcli/commit/0fb8a4dbb249d008551b4c4850c215f5f123b736))
* SSC `bulkaudit` action: Add `--aviator-app-mapping` option to control SSC app/version to Aviator application mapping ([8521a9f](https://github.com/fortify/fcli/commit/8521a9ff0a5c66264948488b1df09ac2a24ae0af))


### Bug Fixes

* `fcli aviator ssc audit`: Reduce memory consumption while parsing FPR files ([8521a9f](https://github.com/fortify/fcli/commit/8521a9ff0a5c66264948488b1df09ac2a24ae0af))
* `fcli fod access-control`: Throw exception if invalid role is specified on `create-user` or `update-user` commands ([c0fb907](https://github.com/fortify/fcli/commit/c0fb9070e706baaffe1ddf5c0642a63dd4f91056))
* `fcli fod`: Fix loading of attribute definitions on FoD 26.2+ ([5af0833](https://github.com/fortify/fcli/commit/5af08336f1bd6198d3709e976e4f81fc19560522))
* `fcli fod`: Use default attribute values from FoD 26.2+ if available for `--auto-required-attrs` ([#969](https://github.com/fortify/fcli/issues/969)) ([fd0fefd](https://github.com/fortify/fcli/commit/fd0fefd664482037e1c2c2c38c331297a17754f4))
* `fcli ssc * list`: Improve server-side query generation to support `matches` operator ([eb1170d](https://github.com/fortify/fcli/commit/eb1170dd2f841754be70c36dfa7237adf3031dd2))
* `fcli util mcp-server start`: Expose `fcli ssc issue update` command ([10ce4bc](https://github.com/fortify/fcli/commit/10ce4bc79aa6e158755ddd472118aed3b71adbef))
* `fcli util mcp-server start`: Improve server-side query generation/handling ([eb1170d](https://github.com/fortify/fcli/commit/eb1170dd2f841754be70c36dfa7237adf3031dd2))
* Fix duplicate HTTP request headers ([427e929](https://github.com/fortify/fcli/commit/427e929536036fa8bd504d223eca32f7d71a7da0))
* Implement exponential back-off retry strategy on HTTP 502/503 errors for `GET` requests to SSC, SC-DAST, SC-DAST, and FoD ([45a47ca](https://github.com/fortify/fcli/commit/45a47caf06e20864b9fca0596cf6b4da4d5b97e5))

## [3.16.0](https://github.com/fortify/fcli/compare/v3.15.0...v3.16.0) (2026-03-24)


### Features

* `fcli fod dast-scan start`: Add `--vpn` option to select Fortify Connect network name ([0d66c01](https://github.com/fortify/fcli/commit/0d66c01880fd3cd8b851326223ad6b376f383ee9))
* `fcli fod oss-scan download-latest`: Add `--format` option to support selecting CycloneDX or SPDX SBOM formats ([dee92ef](https://github.com/fortify/fcli/commit/dee92ef9e7f2410d22a38682859454c4f2578a89))
* `fcli fod oss-scan download`: Add `--format` option to support selecting CycloneDX or SPDX SBOM formats ([dee92ef](https://github.com/fortify/fcli/commit/dee92ef9e7f2410d22a38682859454c4f2578a89))
* `fcli fod sast-scan import-sarf`: new command to support importing SAST scan results in SARIF format ([dee92ef](https://github.com/fortify/fcli/commit/dee92ef9e7f2410d22a38682859454c4f2578a89))
* `fcli ssc access-control update-local-user`: New command for updating a local SSC user ([0809f3a](https://github.com/fortify/fcli/commit/0809f3af985fbef9a91034fd5efe031ba7f8b60d))
* `fcli ssc issue update`: New command for updating/auditing SSC issues ([f33d814](https://github.com/fortify/fcli/commit/f33d81466eb7d47fbe51a829b7962ea9aafdf225))
* `fcli tool sourceanalyzer`: New commands to register pre-installed sourceanalyzer installation, and running `sourceanalyzer` and rule pack update commands ([e5d9e98](https://github.com/fortify/fcli/commit/e5d9e98136dfd6c3c02f010928dfb468048fe523))


### Bug Fixes

* `fcli action run ci`: Use ephemeral encryption key for sensitive (session) files (fixes [#949](https://github.com/fortify/fcli/issues/949)) ([5b7c085](https://github.com/fortify/fcli/commit/5b7c085d222762d9b63a1e5aa6663cc1a6863efb))
* `fcli fod dast-scan start`: Fix DAST scan not starting first time when using fcli (fixes [#917](https://github.com/fortify/fcli/issues/917)) ([0d66c01](https://github.com/fortify/fcli/commit/0d66c01880fd3cd8b851326223ad6b376f383ee9))
* `fcli fod microservice create`: Disallow microservice creation on non-microservice application (fixes [#873](https://github.com/fortify/fcli/issues/873)) ([0d66c01](https://github.com/fortify/fcli/commit/0d66c01880fd3cd8b851326223ad6b376f383ee9))
* `fcli tool sc-client install`: Fix `--with-jre` option being ignored ([8db476c](https://github.com/fortify/fcli/commit/8db476c386f28126d35ea80fb5aa6d6f9d247c8a))
* fcli action framework: Clear progress before writing checks output ([be3c1ae](https://github.com/fortify/fcli/commit/be3c1ae1a5ec94163832f1c8a88b8598623fa1a4))
* fcli action framework: Return exit code 100 for `FAIL` status on `check` instructions (fixes [#950](https://github.com/fortify/fcli/issues/950)) ([8467063](https://github.com/fortify/fcli/commit/8467063efeff82b5f231f2775433987d03e21f95))
* Fix ANSI color output on Windows ([7111525](https://github.com/fortify/fcli/commit/7111525743b83b551dba837f167be4f9fe73ff78))
* Fix multithreading issues (fixes [#925](https://github.com/fortify/fcli/issues/925)) ([4cfd2dd](https://github.com/fortify/fcli/commit/4cfd2dd77f3c3f36e428e302250f6deb519e4e86))

## [3.15.0](https://github.com/fortify/fcli/compare/v3.14.3...v3.15.0) (2026-02-22)


### Features

* `bitbucket-*-report` actions: Add `--publish` option to publish reports directly to BitBucket (only available when running in BitBucket pipeline) ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `fcli fod issue update`: Add `--attributes` option to allow for updating custom attributes ([371947b](https://github.com/fortify/fcli/commit/371947be6a0876e21b383a0be7d59c0c70c24422))
* `fcli license ncd-report create`: Make `projects` configuration setting optional, iterating over all projects in organization by default ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `fcli sc-sast sensor list`: Add `--appversion` option for listing sensors for the pool to which the given application version is mapped ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `fcli sc-sast sensor list`: Add `--latest-only` option to only return the latest sensor version ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `fcli sc-sast sensor list`: Add `--pool` option for listing sensors for a specific pool ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `fcli sc-sast sensor list`: Add `compatibleClientVersion` to output ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `fcli tool env *`: Add `--output-as` option for `ado`, `github`, `gitlab` commands ([3de393c](https://github.com/fortify/fcli/commit/3de393cbe5065b98a417fdced81f7783978859a6))
* `fcli tool env init`: Produce output through fcli output framework to support standard fcli output (format) options and allow other fcli commands or external tools to programmatically process the output ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `fcli tool env init`: Support `fcli:self` and `fcli:bootstrapped` tool specifiers to register current (bootstrapped) fcli path (mostly meant for testing purposes) ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `github-*-report` actions: Add `--publish` option to publish reports directly to GitHub (only available when running in GitHub Actions workflow) ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `gitlab-*-report` actions: Add `--publish` option to publish reports directly to GitLab (only available when running in GitLab pipeline) ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* Documentation: Add comprehensive fcli-based CI integration documentation for GitHub, GitLab, and Azure DevOps ([b936989](https://github.com/fortify/fcli/commit/b936989a1a5a16680eff23dbc49af97b78538ff6))
* Documentation: Add simplified installation & upgrade instructions based on `@fortify/setup` NPM component ([b936989](https://github.com/fortify/fcli/commit/b936989a1a5a16680eff23dbc49af97b78538ff6))
* fcli action framework: `out.write` instruction now automatically creates non-existing parent directories ([b936989](https://github.com/fortify/fcli/commit/b936989a1a5a16680eff23dbc49af97b78538ff6))
* fcli action framework: Add `docRenderer().*` SpEL functions (internal use only) ([b936989](https://github.com/fortify/fcli/commit/b936989a1a5a16680eff23dbc49af97b78538ff6))
* fcli action framework: Add `on.fail` & `on.success` handling to all step instructions ([cb653b5](https://github.com/fortify/fcli/commit/cb653b567029536f9812107334e83ed20b2d7e83))
* fcli action framework: Add CI-specific SpEL functions to allow fcli actions to auto-detect current CI system, upload security reports, add PR/MR comments, ... ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* fcli actions framework: Allow `cause` to be specified on `throw` and `log.*` instructions ([7d6c4e9](https://github.com/fortify/fcli/commit/7d6c4e98c28c17471f343bbb166078f08762aa7e))
* fcli actions framework: Replace nested `steps` instructions with `do` instructions for consistency ([cc922da](https://github.com/fortify/fcli/commit/cc922da8ced308c5e2f2ffc3b7334c0b10e3e995))
* FoD `ci` action: Add `COPY_FROM_RELEASE` convenience environment variable ([f7356fe](https://github.com/fortify/fcli/commit/f7356feb2504eafd876ec3cb995ce2bb9a4ecdf2))
* FoD `ci` action: Add `DO_AVIATOR_AUDIT` convenience environment variable ([f7356fe](https://github.com/fortify/fcli/commit/f7356feb2504eafd876ec3cb995ce2bb9a4ecdf2))
* FoD `ci` action: Add `DO_SCA_SCAN` convenience environment variable ([f7356fe](https://github.com/fortify/fcli/commit/f7356feb2504eafd876ec3cb995ce2bb9a4ecdf2))
* FoD `ci` action: Add `OVERRIDE_SAST_SETTINGS` environment variable to override existing scan settings ([f7356fe](https://github.com/fortify/fcli/commit/f7356feb2504eafd876ec3cb995ce2bb9a4ecdf2))
* FoD `ci` action: Add `SAST_ASSESSMENT_TYPE` convenience environment variable ([f7356fe](https://github.com/fortify/fcli/commit/f7356feb2504eafd876ec3cb995ce2bb9a4ecdf2))
* FoD `package` action: Auto-detect whether `-oss` option needs to be passed based on SAST scan settings ([6fd2957](https://github.com/fortify/fcli/commit/6fd29571a013c82fecdd3de3da64473a1b53043d))
* FoD `setup-release` action: Add `--override-sast-settings` CLI option ([f7356fe](https://github.com/fortify/fcli/commit/f7356feb2504eafd876ec3cb995ce2bb9a4ecdf2))
* FoD/SSC `github-sast-report` action: Publish Fortify issues either through SARIF file or as check run annotations depending on availability of GitHub Advanced Security Code Scanning features ([afcad35](https://github.com/fortify/fcli/commit/afcad35e2e6b431482745dce14583b73ba0cbce5))
* SSC `package` action: Auto-detect compatible ScanCentral Client version for packaging (if no explicit version configured by user) ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))


### Bug Fixes

* `ci` action: Skip PR comment if enabled but current run is not for a PR ([b61c483](https://github.com/fortify/fcli/commit/b61c4836b022c9fb93f9cc65427218d2e8897255))
* `fcli * action run`: Fix option parsing to better handle boolean flags ([ba8d804](https://github.com/fortify/fcli/commit/ba8d8047c3e6851e824467273431400f9b7b1b3c))
* `fcli tool * register`: Fix registration of unknown tool versions from user-provided path ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `fcli tool env init`: Fix registration of unknown tool versions from user-provided path ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* `fcli tool sc-client install`: Improve JRE detection ([a9f3146](https://github.com/fortify/fcli/commit/a9f3146e6ae5ea91ef63de1df7caab71b4faa4d3))
* `fcli tool sc-client install`: Install Alpine-compatible JRE if on Alpine ([f632a4d](https://github.com/fortify/fcli/commit/f632a4d7ce2307180201f4cd654f6d2226639cb1))
* fcli action framework: `#join` SpEL function: Improve support for multiple newline/tab characters in separator ([b936989](https://github.com/fortify/fcli/commit/b936989a1a5a16680eff23dbc49af97b78538ff6))
* fcli action framework: Fix output of `log.info` and `log.warn` instructions ([edbe841](https://github.com/fortify/fcli/commit/edbe841e3e73e6842a004df6ae2e493468d1be31))
* FoD/SSC `*-report` actions: Report issue file paths relative to workspace directory instead of `SOURCE_DIR` ([afcad35](https://github.com/fortify/fcli/commit/afcad35e2e6b431482745dce14583b73ba0cbce5))

## [3.14.3](https://github.com/fortify/fcli/compare/v3.14.2...v3.14.3) (2026-01-21)


### Bug Fixes

* Only mask values that are not blank and longer than 4 characters (as short values are not considered secure/sensitive and are more likely to interfere with regular output), to avoid unexpected masking in log & console output (fixes [#904](https://github.com/fortify/fcli/issues/904)) ([fac5538](https://github.com/fortify/fcli/commit/fac55389e8e64cb69a65fc6a9351d4ace88e0bc8))

## [3.14.2](https://github.com/fortify/fcli/compare/v3.14.1...v3.14.2) (2025-12-24)


### Bug Fixes

* Update dependencies ([aeab071](https://github.com/fortify/fcli/commit/aeab071272e7748ad636c13cfb6dcd4ad4d7bc2b))
* Update MCP SDK to avoid VS Code Copilot plugin errors ([aeab071](https://github.com/fortify/fcli/commit/aeab071272e7748ad636c13cfb6dcd4ad4d7bc2b))

## [3.14.1](https://github.com/fortify/fcli/compare/v3.14.0...v3.14.1) (2025-12-19)


### Bug Fixes

* `ci` action: Write job summary to GitHub Actions job summary ([9688fc6](https://github.com/fortify/fcli/commit/9688fc6f6e12165308f1c89926e7576ed6127f41))
* Action framework: Return proper exit code as set by `exit` instruction ([4a44f45](https://github.com/fortify/fcli/commit/4a44f45f67d93d403edbd374c3b0fc45a375b015))

## [3.14.0](https://github.com/fortify/fcli/compare/v3.13.1...v3.14.0) (2025-12-18)


### Features

* `fcli tool * get`: New commands for displaying detailed information about a specific installed tool version ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* `fcli tool * install`: Add hidden `--copy-if-matching` option (internal use by `fcli tool env init`) to copy from existing installation instead of downloading ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* `fcli tool * install`: Tool installations now show action status (installed/copied/registered/skipped) for better visibility ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* `fcli tool * register`: New commands for registering existing tool installations with automatic version detection (supports binary path, bin directory, or installation directory) ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* `fcli tool definitions update`: Add `--force` option to update definitions even if they are up-to-date ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* `fcli tool definitions update`: Add `--max-age` option to only update definitions if older than specified period (e.g., `1h`, `4h`, `1d`) ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* `fcli tool env init`: New command for automatically setting up one or more Fortify tools (auto-detects pre-installed tools, downloads if necessary, supports air-gapped environments, and platform-specific tool caching) ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* `fcli tool env shell|powershell|github|gitlab|ado|expr`: New commands for generating environment variable exports for installed or registered tools in various shell or CI/CD-specific formats ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* `fcli tool sc-client install`: Add `--jre` option to specify custom JRE home directory for use with `fcli tool sc-client run` command ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* `fcli tool sc-client install`: Improve JRE handling with automatic detection from environment variables (`SC_CLIENT_JRE_HOME`, `SCANCENTRAL_JRE_HOME`) ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* Action SpEL functions: Add `#opt(name, value)` function for conditionally formatting command-line options ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* Add fcli state persistency information in help output and 'session not found' errors when running in Docker containers ([7c72c8a](https://github.com/fortify/fcli/commit/7c72c8a531d9a77176f1197177cd74f84f37d304))
* Add UBI9 images for fortifydocker/fcli ([b26962d](https://github.com/fortify/fcli/commit/b26962d557a206df96142ed0babf87d703de3fc6))
* fcli `ci` action: Add support for `PREINSTALLED` environment variable to require all tools to be pre-installed, preventing automatic downloads ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* fcli `ci` action: Add support for pre-installed tools via `SC_CLIENT_HOME` and `DEBRICKED_HOME` environment variables, complementing existing dynamic installation ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* fcli `debricked-scan` action: Change default `--cli-version` from `latest` to `auto` for smarter version resolution ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* fcli `debricked-scan` action: Simplify tool setup by using `fcli tool env init` instead of separate update/install steps ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* fcli `detect-env` action: Renamed from `ci-vars` and updated to provide general environment detection capabilities (CI platform, Git repository, ...) ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* fcli `package` action: Change default `--sc-client-version` from `latest` to `auto` for smarter version resolution ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* fcli `package` action: Simplify tool setup by using `fcli tool env init` instead of separate update/install steps ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* Publish shell-based UBI9 variant of fortifydocker/fcli to allow for interactive use ([7c72c8a](https://github.com/fortify/fcli/commit/7c72c8a531d9a77176f1197177cd74f84f37d304))


### Bug Fixes

* `fcli * action sign`: Remove ability to generate private key to avoid the use of weak encryption algorithms ([d04e38a](https://github.com/fortify/fcli/commit/d04e38a571e31e700ba78c9e41c2086a294d87ad))
* `fcli aviator`: Correct filtering logic to prevent valid issues from being skipped during audit ([dd253b5](https://github.com/fortify/fcli/commit/dd253b5eb4740e828dff3c05673c76243e27d445))
* `fcli aviator`: Ensure consistent file hash generation across different builds ([dd253b5](https://github.com/fortify/fcli/commit/dd253b5eb4740e828dff3c05673c76243e27d445))
* `fcli fod sast-scan setup`: Keep existing settings for "aviator" and "oss" unless explicit `--[no-]oss` or `--[no-]use-aviator` specified (fixes [#885](https://github.com/fortify/fcli/issues/885)) ([649cd88](https://github.com/fortify/fcli/commit/649cd88cc423c8a1ada94ce5e136902db4646c81))
* `fcli ssc session login`: Fail with proper error if supplied token is invalid ([09ce146](https://github.com/fortify/fcli/commit/09ce146e63a95ef67a5eacdc3c227b87e836edfa))
* fcli `ci` action: Post-scan tasks (check-policy, release-summary, pr-comment, export) are now properly skipped if no scans were run ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))
* fcli `debricked-scan` action: Mask Debricked token in console output ([b28d342](https://github.com/fortify/fcli/commit/b28d34217288194b501f902f1bacaac8d647c406))
* fcli `debricked-scan` action: Show Debricked output both on successful run and in case of errors ([b28d342](https://github.com/fortify/fcli/commit/b28d34217288194b501f902f1bacaac8d647c406))
* Improve error handling and error output ([737f39a](https://github.com/fortify/fcli/commit/737f39aeeb31f2b34b8bbcf29c09c9d63fcaa5c5))

## [3.13.1](https://github.com/fortify/fcli/compare/v3.13.0...v3.13.1) (2025-11-07)


### Bug Fixes

* `fcli aviator * apply-remediations`: Fix `NullPointerException` if `--source-dir` not specified (fixes [#860](https://github.com/fortify/fcli/issues/860)) ([c5923d0](https://github.com/fortify/fcli/commit/c5923d0ad7e2c9755bcf686ddf1213be2e83ddea))
* `fcli sc-dast scan`: Add support for new ScanCentral DAST scan status types ([f50777a](https://github.com/fortify/fcli/commit/f50777a755de75a6dd31cceca11e9623d0377881))
* `fcli sc-dast scan`: Fix `ArrayIndexOutOfBoundsException` if ScanCentral DAST returns a scan status type that is not (yet) known to fcli, now returning `UnknownScanStatusType` instead ([f50777a](https://github.com/fortify/fcli/commit/f50777a755de75a6dd31cceca11e9623d0377881))
* `fcli util mcp-server start`: Improve `fcli tool * run` commands to adhere to fcli stdout/stderr processing, to avoid tool output from interfering with MCP JSON-RPC messages (fixes [#859](https://github.com/fortify/fcli/issues/859)) ([2fa7817](https://github.com/fortify/fcli/commit/2fa7817cd4602f9e5a89cf6c72a30e5fa358e6b7))
* `fcli util mcp-server start`: Improve support for long-running operations ([ff757af](https://github.com/fortify/fcli/commit/ff757afd597cef608d962320d8dbf1ec333b4e1e))
* `fcli util mcp-server start`: Return paged records as soon as they become available ([4f59fde](https://github.com/fortify/fcli/commit/4f59fde9337ff3de50570e7d361e8c79f3f190c4))
* SSC `bulkaudit` action: Exclude from MCP tools as it doesn't make sense to run a batch process through LLM ([de5472c](https://github.com/fortify/fcli/commit/de5472ca35823996bf8ba400069bfb447ac6dff9))
* SSC `bulkaudit` action: Initialize `stats.audit_failures` counter to 0 to prevent error ([0a0a00a](https://github.com/fortify/fcli/commit/0a0a00ac3d1eda1597dbccd707ed478d7c09db1a))
* SSC `debricked-scan` action: Exclude from MCP tools as this actions requires sensitive data to be entered ([16442a8](https://github.com/fortify/fcli/commit/16442a8d86c61326dc39b12070d3d4efbaf12958))

## [3.13.0](https://github.com/fortify/fcli/compare/v3.12.0...v3.13.0) (2025-10-31)


### Features

* `fcli license ncd-report`: Add support for Azure DevOps (see [#299](https://github.com/fortify/fcli/issues/299)) ([bb0b9b9](https://github.com/fortify/fcli/commit/bb0b9b934522129a72e4f29f6f255788f11c90bd))
* `fcli ssc appversion create`: If there's only a single issue template marked as 'in use', this template will now be considered as the default template if no default template is explicitly configured in SSC ([1a865d7](https://github.com/fortify/fcli/commit/1a865d77183e598b4105ceaec54a4b44fc1fa1e1))
* Add `bulkaudit` SSC action for automated SAST Aviator batch auditing of SSC application versions ([2b9391d](https://github.com/fortify/fcli/commit/2b9391d6d69fc744c01716eeb924be5fe0cd0da7))
* FoD `ci` action: Add support for new scan-agnostic `DO_WAIT` environment variable & deprecate `DO_SAST_WAIT` ([b87ac3b](https://github.com/fortify/fcli/commit/b87ac3b4a5b365e6ed42f83c878d709026170dc5))
* SSC `ci` action: Add support for new scan-agnostic `DO_WAIT` environment variable & deprecate `DO_SAST_WAIT` ([b87ac3b](https://github.com/fortify/fcli/commit/b87ac3b4a5b365e6ed42f83c878d709026170dc5))
* SSC `ci` action: Incorporate `debricked-scan` action to allow for running both SAST & Debricked SCA scan ([b87ac3b](https://github.com/fortify/fcli/commit/b87ac3b4a5b365e6ed42f83c878d709026170dc5))
* SSC `debricked-scan` action: New action for running a Debricked scan and importing results to SSC ([b87ac3b](https://github.com/fortify/fcli/commit/b87ac3b4a5b365e6ed42f83c878d709026170dc5))


### Bug Fixes

* `fcli aviator * apply-remediations`: Fix `InvalidPathException` for quoted paths ([848b97e](https://github.com/fortify/fcli/commit/848b97e4817f1748c9ce1a83a4d435bec022521e))
* `fcli aviator ssc audit`: Automatically refresh SSC metrics if necessary before auditing ([2b9391d](https://github.com/fortify/fcli/commit/2b9391d6d69fc744c01716eeb924be5fe0cd0da7))
* `fcli fod session login`: Ignore `--tenant` when authenticating with client credentials ([7014b3c](https://github.com/fortify/fcli/commit/7014b3cae5e59450bccb26fd179b456028146c5f))

## [3.12.0](https://github.com/fortify/fcli/compare/v3.11.0...v3.12.0) (2025-10-27)


### Features

* `fcli util all-commands list`: Include list of full command aliases ([fe00faa](https://github.com/fortify/fcli/commit/fe00faacb32e5097e4c8ce450eb5f7d63aeac88f))


### Bug Fixes

* `fcli * action help ci`: Fix table layout ([00f09a2](https://github.com/fortify/fcli/commit/00f09a29e11301304363f4d2338a3253d2a3f3b2))
* Action development guide: Add missing sample snippets ([ad24754](https://github.com/fortify/fcli/commit/ad247542ac65f8a1a1e92d157858083404a81909))
* Action development guide: Fix indentation in sample snippets ([543037a](https://github.com/fortify/fcli/commit/543037a958148ba31bdc4e6e4d4b8603cfb48724))
* Action development guide: Fix typo in cli.option sample snippet ([543037a](https://github.com/fortify/fcli/commit/543037a958148ba31bdc4e6e4d4b8603cfb48724))
* Action development guide: Various other minor improvements ([543037a](https://github.com/fortify/fcli/commit/543037a958148ba31bdc4e6e4d4b8603cfb48724))
* Action framework: Fix stdout output being suppressed in `run.fcli::records.for-each` steps, affecting for example `fcli ssc action run servicenow-csv-report -f stdout` ([d88d47f](https://github.com/fortify/fcli/commit/d88d47f9de40ff5e08700579978b0c8a7054bad9))
* Fix color output on Windows (jar/exe) ([f2712f8](https://github.com/fortify/fcli/commit/f2712f8a444b1941d31b7b2b8f094bedb46b594b))
* Fix table output on Linux native binary ([d32d98b](https://github.com/fortify/fcli/commit/d32d98b9ec118f289cc68c9978f6f7b97756439d))
* Fix various code quality issues, like potentially unreleased resources, null pointer references, ... ([24a3ca7](https://github.com/fortify/fcli/commit/24a3ca7f55223071b50e11289b05134fc8c9efba))

## [3.11.0](https://github.com/fortify/fcli/compare/v3.10.0...v3.11.0) (2025-10-21)


### Features

* `--style` option: Add `(no-)fast-output` support to enable faster table output by sampling first 100 records to determine column width ([b1e5659](https://github.com/fortify/fcli/commit/b1e56591129a13e7a19c38f35d18b25ce59bd8f0))
* `--style` option: Add `(no-)wrap` support to control text wrapping in table cells ([b1e5659](https://github.com/fortify/fcli/commit/b1e56591129a13e7a19c38f35d18b25ce59bd8f0))
* `ci` action: Detect data from local Git repository ([a52f0ef](https://github.com/fortify/fcli/commit/a52f0ef8a8f1c47815a1462f47c31c19acd2dba0))
* `fcli fod issue ls`: Add `--app` option to allow for listing issues at application level (closes [#596](https://github.com/fortify/fcli/issues/596)) ([f9454b1](https://github.com/fortify/fcli/commit/f9454b14817cc9fb1ec7ca4744551bb740ec700b))
* `fcli ssc issue list`: Add (queryable) `folderName` property in output ([2212093](https://github.com/fortify/fcli/commit/221209366355c6999382b3ad70d05e97dc666afd))
* `fcli ssc rest call`: Add `/api/v1` prefix if missing, to support same endpoint format as listed in the SSC REST API reference in recent SSC versions ([c6dd23b](https://github.com/fortify/fcli/commit/c6dd23b2580f856273efcaf03bb794a93ac5bcb5))
* Action schema: Add `#ifBlank` SpEL function ([a52f0ef](https://github.com/fortify/fcli/commit/a52f0ef8a8f1c47815a1462f47c31c19acd2dba0))
* Action schema: Add `#localRepo` SpEL function for obtaining local repository metadata ([bfeee2e](https://github.com/fortify/fcli/commit/bfeee2e3e8ff998a91bed6d7d1483a55a52e36f8))
* Add `fcli fod attribute` commands for managing FoD attributes (resolves [#679](https://github.com/fortify/fcli/issues/679)) ([3157d64](https://github.com/fortify/fcli/commit/3157d64b5c9ea5654dde1548dcbe8720fe352561))


### Bug Fixes

* `ci` action: Improve Azure DevOps detection logic ([a52f0ef](https://github.com/fortify/fcli/commit/a52f0ef8a8f1c47815a1462f47c31c19acd2dba0))
* `fcli aviator ssc prepare`: Fix exception in fcli native binaries (fixes [#830](https://github.com/fortify/fcli/issues/830)) ([cbbdc2e](https://github.com/fortify/fcli/commit/cbbdc2ead00069b21ef52b1ccd5385e80159d015))
* `fcli aviator`: Fix bugs in FPR source processing and remediation generation ([#833](https://github.com/fortify/fcli/issues/833)) ([9512d78](https://github.com/fortify/fcli/commit/9512d7863a90756038667e1332ba64450c31120d))
* `fcli fod issue ls`: Some fixed issues were not properly annotated with `(F)` (fixes [#820](https://github.com/fortify/fcli/issues/820)) ([f9454b1](https://github.com/fortify/fcli/commit/f9454b14817cc9fb1ec7ca4744551bb740ec700b))
* `fcli fod session login`: Fix NullPointerException if protocol is missing in FoD URL (fixes [#827](https://github.com/fortify/fcli/issues/827)) ([244bd94](https://github.com/fortify/fcli/commit/244bd943c6f51725fa7c69349ea9d5bdcefbcef2))
* `fcli ssc session login`: Improve exception if protocol is missing in SSC or SC-SAST Controller URL ([8e89bd8](https://github.com/fortify/fcli/commit/8e89bd87b1112d2ab99368e1792f16a56f419743))
* Compile native binaries in CPU compatibility mode to allow them to run on more CPU architectures ([0217b8f](https://github.com/fortify/fcli/commit/0217b8f5bd9e3e5b5127e4803afc26b10b89132f))
* Improve table output ([f18f2f0](https://github.com/fortify/fcli/commit/f18f2f0434695a366692f6285e129d954a52d2fb))

## [3.10.0](https://github.com/fortify/fcli/compare/v3.9.1...v3.10.0) (2025-10-09)


### Features

* `fcli aviator app`: Show quota in output of the `create`, `get`, `list`, and `update` commands ([4fd5756](https://github.com/fortify/fcli/commit/4fd5756cda3675a5393ebadcaa4d9bdc31a1ad91))
* `fcli aviator ssc audit`: Add `--filterset`, `--no-filterset`, and `--folder` options to allow for selecting issues to be audited ([4fd5756](https://github.com/fortify/fcli/commit/4fd5756cda3675a5393ebadcaa4d9bdc31a1ad91))
* Add `fcli aviator fod apply-remediations` command to apply Aviator-proposed remediations from an audited FPR file in FoD to a local source code directory ([4fd5756](https://github.com/fortify/fcli/commit/4fd5756cda3675a5393ebadcaa4d9bdc31a1ad91))
* Add `fcli aviator ssc apply-remediations` command to apply Aviator-proposed remediations from an audited FPR file in SSC to a local source code directory ([4fd5756](https://github.com/fortify/fcli/commit/4fd5756cda3675a5393ebadcaa4d9bdc31a1ad91))
* Add `fcli aviator ssc prepare` command to configure Aviator custom tags on SSC issue templates and application versions ([4fd5756](https://github.com/fortify/fcli/commit/4fd5756cda3675a5393ebadcaa4d9bdc31a1ad91))
* Add `fcli fod action run gitlab-debricked-report` ([#818](https://github.com/fortify/fcli/issues/818)) ([2175af6](https://github.com/fortify/fcli/commit/2175af6277f8d2cb55df83dc5e7e76937e850e4a))


### Bug Fixes

* `fcli aviator ssc audit`: Add preflight check for auditable issues ([4fd5756](https://github.com/fortify/fcli/commit/4fd5756cda3675a5393ebadcaa4d9bdc31a1ad91))
* `fcli aviator ssc audit`: Improve FPR handling with Zip File System Provider integration and proper resource cleanup ([4fd5756](https://github.com/fortify/fcli/commit/4fd5756cda3675a5393ebadcaa4d9bdc31a1ad91))
* `fcli aviator ssc audit`: Improve FPR parsing speed and memory efficiency ([4fd5756](https://github.com/fortify/fcli/commit/4fd5756cda3675a5393ebadcaa4d9bdc31a1ad91))
* `fcli aviator ssc audit`: Improve FPR validation for FPRs with DAST-only issues ([4fd5756](https://github.com/fortify/fcli/commit/4fd5756cda3675a5393ebadcaa4d9bdc31a1ad91))
* `fcli aviator ssc audit`: Prevent race condition crash by checking executor state before retrying gRPC stream ([#819](https://github.com/fortify/fcli/issues/819)) ([646a963](https://github.com/fortify/fcli/commit/646a963fad2cc4e69abf86740bc3c777643c35af))
* `fcli util mcp-server start`: Some common actions were exposed as MCP tools on modules that don't support actions through the CLI ([fa49f97](https://github.com/fortify/fcli/commit/fa49f97ddb9c740fee1f3816a37da0eb3732ee1a))

## [3.9.1](https://github.com/fortify/fcli/compare/v3.9.0...v3.9.1) (2025-10-02)


### Bug Fixes

* `fcli aviator ssc audit`: Improve cleanup of temporary files ([6175f54](https://github.com/fortify/fcli/commit/6175f5426f8be139798382f97d1f19d787d27ec4))
* `fcli aviator ssc audit`: Resolve file token leak during Aviator artifact uploads, to avoid SSC errors due to reaching maximum number of allowed file tokens ([6d2e28c](https://github.com/fortify/fcli/commit/6d2e28ccc4b27c7ba33a255ae31f1e5081e38a48))
* `fcli ssc`: Reduce bulk request batch size to prevent potential networking timeouts due to SSC taking too long to process large bulk requests ([eae7948](https://github.com/fortify/fcli/commit/eae7948035f7d60db90c00fb30ad5e83501bc704))
* `fcli util mcp-server start`: Improve usage help ([d4225ce](https://github.com/fortify/fcli/commit/d4225ce0dd7a4cb728988614c34716be706fe231))
* Improve progress message handling ([9af8e67](https://github.com/fortify/fcli/commit/9af8e679c16bc6736b9c3403d3d20e4dd27e1ee6))

## [3.9.0](https://github.com/fortify/fcli/compare/v3.8.1...v3.9.0) (2025-09-29)


### Features

* `fcli fod *-scan setup`: Implement `--skip-if-exists` option for all scan types (resolves [#593](https://github.com/fortify/fcli/issues/593)) ([219c6f6](https://github.com/fortify/fcli/commit/219c6f603f819e6bfd2d246919ac57957fa13e52))
* `fcli fod microservice`: Add `--attrs` and `--auto-required-attrs` options on applicable micro service commands (resolves [#640](https://github.com/fortify/fcli/issues/640)) ([5b7eb7e](https://github.com/fortify/fcli/commit/5b7eb7e1031237773c737cfe76357d4ba0332dc6))
* `fcli ssc appversion create`: Add `--add-tags` and `--rm-tags` options ([6c3a5a4](https://github.com/fortify/fcli/commit/6c3a5a41280d404e3f7b227893af29229ae796f0))
* `fcli ssc appversion update`: Add `--add-tags` and `--rm-tags` options ([6c3a5a4](https://github.com/fortify/fcli/commit/6c3a5a41280d404e3f7b227893af29229ae796f0))
* `fcli ssc issue-template create`: Add `--add-tags` and `--rm-tags` options ([6c3a5a4](https://github.com/fortify/fcli/commit/6c3a5a41280d404e3f7b227893af29229ae796f0))
* `fcli ssc issue-template update`: Add `--add-tags` and `--rm-tags` options ([6c3a5a4](https://github.com/fortify/fcli/commit/6c3a5a41280d404e3f7b227893af29229ae796f0))
* Add `fcli ssc custom-tag` commands for creating, listing, and updating custom tags ([6c3a5a4](https://github.com/fortify/fcli/commit/6c3a5a41280d404e3f7b227893af29229ae796f0))
* Add `fcli ssc issue-template` commands for managing issue templates, deprecate corresponding `fcli ssc issue *-template(s)` commands ([6c3a5a4](https://github.com/fortify/fcli/commit/6c3a5a41280d404e3f7b227893af29229ae796f0))
* Add `fcli util mcp-server start` command to allow LLMs to interact with Fortify products through fcli ([#806](https://github.com/fortify/fcli/issues/806)) ([92131a6](https://github.com/fortify/fcli/commit/92131a653d416d693c0449931768d3093e1a7f9f))


### Bug Fixes

* `fcli aviator ssc audit`: Prevent command from stalling on errors & other error handling improvements ([#811](https://github.com/fortify/fcli/issues/811)) ([4deff48](https://github.com/fortify/fcli/commit/4deff4843f276f2de6e21b0b35a465f03a2d7773))
* `fcli fod *-scan wait-for`: Add scan queue position (see [#677](https://github.com/fortify/fcli/issues/677)) ([219c6f6](https://github.com/fortify/fcli/commit/219c6f603f819e6bfd2d246919ac57957fa13e52))
* `fcli fod access-control update-user`: Change action field to `REQUESTED` instead of `UPDATED`, as changes may not be applied immediately by FoD ([09e39bf](https://github.com/fortify/fcli/commit/09e39bf1984f19990e1495997adab6705663a1ab))
* `fcli fod dast-scan cancel` not working ([ba59f6f](https://github.com/fortify/fcli/commit/ba59f6f6d358bf7bf64ceb5e663b75314e05d52d))
* `fcli fod dast-scan start`: Implemented DAST Automated scan queuing/cancelling to avoid error if scan already running (fixes [#565](https://github.com/fortify/fcli/issues/565)) ([51aa462](https://github.com/fortify/fcli/commit/51aa462186f4cbc9b322600c3fc423ee534fa5a3))
* `fcli ssc action run ci`: Fix failure when Aviator audit is enabled (fixes [#789](https://github.com/fortify/fcli/issues/789)) ([103263a](https://github.com/fortify/fcli/commit/103263ad1b5cdc017ec59d5fdf62b6427b2dad53))
* Add fcli action SpEL functions documentation ([#791](https://github.com/fortify/fcli/issues/791)) ([daf54a5](https://github.com/fortify/fcli/commit/daf54a5b48898bd916e8b018a8aba5b14571c82e))

## [3.8.1](https://github.com/fortify/fcli/compare/v3.8.0...v3.8.1) (2025-07-25)


### Bug Fixes

* Fix build issue that caused fcli release process to fail ([4d074d3](https://github.com/fortify/fcli/commit/4d074d3f0b74e991c113fe3ca8ab2019a03950c4))

## [3.8.0](https://github.com/fortify/fcli/compare/v3.7.0...v3.8.0) (2025-07-25)


### Features

* `fcli aviator session login`: Validate connection and token ([0befdb7](https://github.com/fortify/fcli/commit/0befdb7caa0d9fc6c21f35431f711ce9d8965db1))
* `fcli aviator ssc audit`: Generate remediations.xml with code fixes from aviator audit results ([0befdb7](https://github.com/fortify/fcli/commit/0befdb7caa0d9fc6c21f35431f711ce9d8965db1))
* `fcli aviator`: SAST Aviator 25.3.0 release ([0befdb7](https://github.com/fortify/fcli/commit/0befdb7caa0d9fc6c21f35431f711ce9d8965db1))
* `gitlab-sast-report` actions: Add trace nodes ([f2df2e4](https://github.com/fortify/fcli/commit/f2df2e470b6d80b2966ad3d74c8781c38999a154))
* Action schema: Support `if:` instruction on individual `with:` elements ([f6f8175](https://github.com/fortify/fcli/commit/f6f8175b0b9139e003d14df7ce5be102b8c9854d))
* Add `gitlab-codequality-report` actions for SSC and FOD (resolves [#733](https://github.com/fortify/fcli/issues/733)) ([8c9b87c](https://github.com/fortify/fcli/commit/8c9b87c7fd046b52f5ebef97c27b7b74c1c37ac5))
* Add action schema documentation (see [#701](https://github.com/fortify/fcli/issues/701)) ([f1acba0](https://github.com/fortify/fcli/commit/f1acba0bf7cd2c56d0f73fc2ebac897c6f3a81d0))
* FoD `setup-release` action: Add `--store` option to store FoD release data in fcli variable ([e325852](https://github.com/fortify/fcli/commit/e3258528b497bfbfd767027f3660a8a32a0e314f))
* SSC `ci` action: Add support for running Aviator audit after scan completion (resolves [#750](https://github.com/fortify/fcli/issues/750)) ([5722a68](https://github.com/fortify/fcli/commit/5722a681ebc71004478a142c43595fa70a27da8b))
* SSC `setup-appversion` action: Add `--store` option to store SSC application version data in fcli variable ([e325852](https://github.com/fortify/fcli/commit/e3258528b497bfbfd767027f3660a8a32a0e314f))


### Bug Fixes

* `fcli aviator ssc audit`: Improve handling of `PROTOCOL_ERROR` by adding retry for failed streams ([0befdb7](https://github.com/fortify/fcli/commit/0befdb7caa0d9fc6c21f35431f711ce9d8965db1))
* `fcli aviator ssc audit`: Skip suppressed issues in Aviator audit ([0befdb7](https://github.com/fortify/fcli/commit/0befdb7caa0d9fc6c21f35431f711ce9d8965db1))
* `fcli aviator token *`: `--email` option is now optional in aviator token commands ([0befdb7](https://github.com/fortify/fcli/commit/0befdb7caa0d9fc6c21f35431f711ce9d8965db1))
* Action `run.fcli` instruction: Improve error handling ([5fedf4a](https://github.com/fortify/fcli/commit/5fedf4a4230c728f1a002a5a6bc6c9f05a2af609))
* Commands that output `Action` column: Fix (renamed) `__action__` property being included in output even if not explicitly listed in `-o <fmt>=<properties>` (fixes [#774](https://github.com/fortify/fcli/issues/774)) ([8352608](https://github.com/fortify/fcli/commit/835260860da7fa98f1b44649ebf34745a5266f35))
* Commands that output `Action` column: Fix `__action__` property improperly being renamed to `Action` for technical output formats like `json` or `yaml` (fixes [#774](https://github.com/fortify/fcli/issues/774)) ([8352608](https://github.com/fortify/fcli/commit/835260860da7fa98f1b44649ebf34745a5266f35))
* Commands that output `Action` column: Fix `,__action__:Action` being appended to `expr` output (fixes [#774](https://github.com/fortify/fcli/issues/774)) ([8352608](https://github.com/fortify/fcli/commit/835260860da7fa98f1b44649ebf34745a5266f35))
* SSC `setup-appversion` action: Add missing quotes to avoid exception if the name of the application version to create contains spaces ([9e0dbba](https://github.com/fortify/fcli/commit/9e0dbbac46b2dc31dbba9dfccb6d7c8c4ce0034c))
* Throw proper exception on invalid character encoding (resolves [#772](https://github.com/fortify/fcli/issues/772)) ([3fb54bb](https://github.com/fortify/fcli/commit/3fb54bb21858b9761927d58048c07f7cbecf6003))

## [3.7.0](https://github.com/fortify/fcli/compare/v3.6.0...v3.7.0) (2025-07-07)


### Features

* `fcli ssc session login`: Allow for disabling SC-SAST/SC-DAST connectivity (resolves [#740](https://github.com/fortify/fcli/issues/740)) ([b7aaae2](https://github.com/fortify/fcli/commit/b7aaae2e8676c2d900eb11a8052850b3f109b6ca))


### Bug Fixes

* `ci` action: Improve & complement usage help (fixes [#752](https://github.com/fortify/fcli/issues/752), closes [#762](https://github.com/fortify/fcli/issues/762)) ([22a5498](https://github.com/fortify/fcli/commit/22a549892a0ad61c297358d01165db6a95887be8))
* `fcli aviator ssc audit`: Fix thread synchronization issues that randomly cause exceptions while auditing ([7819ec5](https://github.com/fortify/fcli/commit/7819ec5ec7427c74fa5c6f054a4918973a42ea26))
* `gitlab-*-report` actions: Output empty string instead of `null` for `description` field ([da7f705](https://github.com/fortify/fcli/commit/da7f70526ce7350aded970c63185153807c3af2b))
* `gitlab-dast-report` FoD action: Fix exception if site tree is unavailable ([6b24369](https://github.com/fortify/fcli/commit/6b2436991e124b720ddd4b62ad58c3fb943b8e7c))
* Fix action progress messages not being cleared before final output (fixes [#766](https://github.com/fortify/fcli/issues/766)) ([4f03395](https://github.com/fortify/fcli/commit/4f033950d598575db5c7d8bd773baa5edfc4db50))
* Fix incorrect synopsis in documentation for built-in actions (fixes [#765](https://github.com/fortify/fcli/issues/765)) (closes [#767](https://github.com/fortify/fcli/issues/767)) ([4f18948](https://github.com/fortify/fcli/commit/4f189483aa44eb32d7a8392dfaf833d86a4c4158))
* SSC `check-policy` action: Fix --filterset option being ignored ([55e555d](https://github.com/fortify/fcli/commit/55e555dc96e0b22540a10c8f0c72b796e8484cac))

## [3.6.0](https://github.com/fortify/fcli/compare/v3.5.2...v3.6.0) (2025-06-14)


### Features

* `*-sast-report` actions: Add `--source-dir` option to allow for matching Fortify-reported source file paths against repository file paths (fixes [#749](https://github.com/fortify/fcli/issues/749)) ([775c5a3](https://github.com/fortify/fcli/commit/775c5a32ca65c435dd77d5eb760ddfda70796c95))
* `ci` actions: Automatically pass `--source-dir` option to SAST report actions (fixes [#749](https://github.com/fortify/fcli/issues/749)) ([775c5a3](https://github.com/fortify/fcli/commit/775c5a32ca65c435dd77d5eb760ddfda70796c95))
* `fcli fod`: New `fcli fod oss list-components` command (resolves [#244](https://github.com/fortify/fcli/issues/244)) ([775c5a3](https://github.com/fortify/fcli/commit/775c5a32ca65c435dd77d5eb760ddfda70796c95))


### Bug Fixes

* `fcli fod sast-scan setup`: Allow assessment type to be specified by Id or Name (resolves [#738](https://github.com/fortify/fcli/issues/738)) ([775c5a3](https://github.com/fortify/fcli/commit/775c5a32ca65c435dd77d5eb760ddfda70796c95))
* `fcli fod`: Fix issue with page handling in REST responses, potentially causing issues if more than 9 pages of results are available on FoD ([775c5a3](https://github.com/fortify/fcli/commit/775c5a32ca65c435dd77d5eb760ddfda70796c95))

## [3.5.2](https://github.com/fortify/fcli/compare/v3.5.1...v3.5.2) (2025-06-05)


### Bug Fixes

* `fcli aviator`: Handle 0-byte and corrupted ZIP entries during FPR processing ([3140991](https://github.com/fortify/fcli/commit/31409913b33456b4515100572ab8d029a02cd4a0))

## [3.5.1](https://github.com/fortify/fcli/compare/v3.5.0...v3.5.1) (2025-05-22)


### Bug Fixes

* `fcli aviator`: Fix `NullPointerException` when auditing certain vulnerabilities ([#744](https://github.com/fortify/fcli/issues/744)) ([4bd9e5d](https://github.com/fortify/fcli/commit/4bd9e5d8d73f068f0344f758be218acf1ff5d36f))

## [3.5.0](https://github.com/fortify/fcli/compare/v3.4.1...v3.5.0) (2025-05-19)


### Features

* `fcli fod mast-scan`: Improve `setup` and `start` commands based on FoD API improvements (fixes [#685](https://github.com/fortify/fcli/issues/685)) ([#737](https://github.com/fortify/fcli/issues/737)) ([4bdfd87](https://github.com/fortify/fcli/commit/4bdfd8793759bddeae6fc130be100c925ddba7d6))


### Bug Fixes

* `fcli aviator`: Fix reflection issues in fcli native binaries ([#736](https://github.com/fortify/fcli/issues/736)) ([acb6794](https://github.com/fortify/fcli/commit/acb6794aa69d8f73c308657d2806ea3e9b714099))

## [3.4.1](https://github.com/fortify/fcli/compare/v3.4.0...v3.4.1) (2025-04-30)


### Bug Fixes

* Fix bug in Aviator module ([7f66cbc](https://github.com/fortify/fcli/commit/7f66cbcbb0f600ad67ff3db067515290cb980fe2))

## [3.4.0](https://github.com/fortify/fcli/compare/v3.3.0...v3.4.0) (2025-04-29)


### Features

* Unhide `fcli aviator` commands for upcoming Aviator release ([0e3d0c7](https://github.com/fortify/fcli/commit/0e3d0c7a4df97ca5f5b8b400fc4f9cf3701f1386))

## [3.3.0](https://github.com/fortify/fcli/compare/v3.2.1...v3.3.0) (2025-04-25)


### Features

* Add log masking capabilities ([68a7875](https://github.com/fortify/fcli/commit/68a7875e48c8dab63eb4e09163ac5fc45842663a))


### Bug Fixes

* FoD `release-summary` action: Support FoD 24.3 (FedRAMP) ([#721](https://github.com/fortify/fcli/issues/721)) ([7c87e8d](https://github.com/fortify/fcli/commit/7c87e8dd2213620986b1aec6feb2d4bb6e079941))

## [3.2.1](https://github.com/fortify/fcli/compare/v3.2.0...v3.2.1) (2025-04-15)


### Bug Fixes

* `fcli * action run`: Apply generic fcli `--debug` option on transitive fcli invocations ([af20495](https://github.com/fortify/fcli/commit/af204952351c8c50c46e53f0fa4552dd61c571b3))
* `fcli sc action run ci`: Download server-side logs & FPR file if generic fcli `--debug` option is specified ([af20495](https://github.com/fortify/fcli/commit/af204952351c8c50c46e53f0fa4552dd61c571b3))
* `fcli sc-sast scan start`: Re-add separate option for enabling server-side diagnostics collection, independent of generic fcli `--debug` option ([af20495](https://github.com/fortify/fcli/commit/af204952351c8c50c46e53f0fa4552dd61c571b3))
* `fcli tool sc-client run`: Respect generic fcli `--debug` option to add ScanCentral Client `-debug` option ([af20495](https://github.com/fortify/fcli/commit/af204952351c8c50c46e53f0fa4552dd61c571b3))

## [3.2.0](https://github.com/fortify/fcli/compare/v3.1.1...v3.2.0) (2025-04-14)


### Features

* `ci` & `package` actions: Store ScanCentral Client log files in current working directory for easy access ([d3f604b](https://github.com/fortify/fcli/commit/d3f604b875ae3d614bd0a803aa826512dae9a33e))
* `fcli * action run package/ci`: Use generic `--debug` option to enable ScanCentral Client debug logging ([3f8b007](https://github.com/fortify/fcli/commit/3f8b007e2046c22b674c72e324025b8805e72d25))
* `fcli sc-sast scan start`: Use generic `--debug` option to enable both fcli logging and requesting ScanCentral diagnostic logs to be generated ([3f8b007](https://github.com/fortify/fcli/commit/3f8b007e2046c22b674c72e324025b8805e72d25))
* `fcli tool sc-client run`: Add `--logdir` option to specify log file location ([d3f604b](https://github.com/fortify/fcli/commit/d3f604b875ae3d614bd0a803aa826512dae9a33e))
* Add generic `--debug` flag; this enables both fcli logging, and may be used by some fcli commands or fcli actions to enable additional logging functionality ([3f8b007](https://github.com/fortify/fcli/commit/3f8b007e2046c22b674c72e324025b8805e72d25))


### Bug Fixes

* If `--log-level` was specified without `--log-file`, no log file was being generated ([3f8b007](https://github.com/fortify/fcli/commit/3f8b007e2046c22b674c72e324025b8805e72d25))

## [3.1.1](https://github.com/fortify/fcli/compare/v3.1.0...v3.1.1) (2025-04-07)


### Bug Fixes

* Fix Docker image publishing ([7426df9](https://github.com/fortify/fcli/commit/7426df9c460282fa3ce6d998222f7afcdc1776ba))

## [3.1.0](https://github.com/fortify/fcli/compare/v3.0.0...v3.1.0) (2025-04-07)


### Features

* Add FoD `servicenow-csv-report` action ([7978f8d](https://github.com/fortify/fcli/commit/7978f8d58950ef3116f46386ac0214088320fd5c))
* Add gitlab-installer-svc Docker image ([7978f8d](https://github.com/fortify/fcli/commit/7978f8d58950ef3116f46386ac0214088320fd5c))
* Add SSC `servicenow-csv-report` action ([7978f8d](https://github.com/fortify/fcli/commit/7978f8d58950ef3116f46386ac0214088320fd5c))


### Bug Fixes

* `ci-vars` action: Properly remove trailing `.git` from GitLab repo URL ([b9938b8](https://github.com/fortify/fcli/commit/b9938b80a14b8558164fc369f87ccbb6af88f11e))
* `fcli fod issue ls`: Add partial server-side filtering support ([daf4aec](https://github.com/fortify/fcli/commit/daf4aecb7426fc5abc52e7c2dffc6a66969718ae))
* Exception on YAML output if no data ([e25994d](https://github.com/fortify/fcli/commit/e25994dabc922a8a0dd6824fa3b94cf39de80b5c))
* Fix `stderr` being suppressed in `run.fcli` action step ([7e88f07](https://github.com/fortify/fcli/commit/7e88f0731f1ecdef583d542cc9dcb79ab26be750))
* Fix table output exception (fixes [#708](https://github.com/fortify/fcli/issues/708)) ([24e70e3](https://github.com/fortify/fcli/commit/24e70e3090ddc037d883b6a319aacf8beb9a7f7d))
* Improve output on REST response exceptions ([e051bcc](https://github.com/fortify/fcli/commit/e051bcc30c1f2bd8e5746b726ee0251076726133))

## [3.0.0](https://github.com/fortify/fcli/compare/v2.12.2...v3.0.0) (2025-03-18)


### ⚠ BREAKING CHANGES

* `fcli`:`--output` option: Removed some output formats, partially replaced by new `--style` option
* `fcli fod`: Renamed `--session` option to `--fod-session`
* `fcli * action`: Significant changes to fcli action yaml syntax; custom actions developed for fcli 2.x will not run on fcli 3.x, and vice versa
* `fcli sc-dast session`: All SC-DAST session commands have been removed; please use `fcli ssc session` commands instead
* `fcli sc-dast`: Renamed `--session` option to `--ssc-session`
* `fcli sc-sast session`: All SC-SAST session commands have been removed; please use `fcli ssc session` commands instead
* `fcli sc-sast`: Renamed `--session` option to `--ssc-session`
* `fcli sc-sast scan start`: Local files referenced in `--sargs` must now be preceded with `@`, not `file:`. This is a shorter, more common convention for referencing files.
* `fcli sc-sast scan start`: Renamed `--ssc-ci-token` option to `--publish-token` to better describe the purpose
* `fcli sc-sast scan start`: Remove `-p / --package-file` option; replaced by `-f / --file`
* `fcli sc-sast scan start`: Remove `-m / --mbs-file` option; replaced by `-f / --file`
* `fcli ssc session`: Now manages combined SSC/SC-SAST/SC-DAST sessions, allowing a single session to be used for invoking all SSC/SC-SAST/SC-DAST commands
* `fcli ssc`: Renamed `--session` option to `--ssc-session`
* `fcli ssc session login`: Removed `--ci-token` option; please use `--token` option instead
* `fcli ssc appversion create`: Removed deprecated `AnalysisProcessingRules` as allowed value for `--copy` option; use `processing-rules` instead
* `fcli ssc appversion create`: Removed deprecated `BugTrackerConfiguration` as allowed value for `--copy` option; use `bugtracker` instead
* `fcli ssc issue`: Removed hidden/preview `check` command, as this is now implemented through the `check-policy` action

### Features

* `fcli * action`: New `package` action for packaging source code using ScanCentral Client ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli * action`: Significant changes to fcli action yaml syntax; custom actions developed for fcli 2.x will not run on fcli 3.x, and vice versa ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli action`: New top-level action command for cross-product or product-agnostic actions ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli aviator`: New module to manage Fortify Aviator and run Aviator audits (hidden until Aviator has been released) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli config`: Add ability to configure fcli trust store through environment variables ([#690](https://github.com/fortify/fcli/issues/690)) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli fod app create`: New `--skip-if-exists` option ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli fod issue`: New `update` command (resolves fortify[#669](https://github.com/fortify/fcli/issues/669)) ([#698](https://github.com/fortify/fcli/issues/698)) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli fod`: Renamed `--session` option to `--fod-session` ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-dast session`: All SC-DAST session commands have been removed; please use `fcli ssc session` commands instead ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-dast`: Renamed `--session` option to `--ssc-session` ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan download`: New command for downloading FPR, logs, job files ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan list`: New command for listing scan jobs ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan start`: Add `--debug` option to request debug (diagnosis) logs to be collected for the scan job ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan start`: Add `--no-replace` option to keep existing scan jobs ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan start`: Add `--publish-as` option to specify the name of the FPR file that is uploaded to SSC ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan start`: Add `--scan-timeout` option to specify scan job time-out ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan start`: Add `-f / --file` option to specify scan payload; automatically detects MBS or package file ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan start`: Local files referenced in `--sargs` must now be preceded with `@`, not `file:`. This is a shorter, more common convention for referencing files. ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan start`: Remove `-m / --mbs-file` option; replaced by `-f / --file` ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan start`: Remove `-p / --package-file` option; replaced by `-f / --file` ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan start`: Renamed `--ssc-ci-token` option to `--publish-token` to better describe the purpose ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast session`: All SC-SAST session commands have been removed; please use `fcli ssc session` commands instead ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast`: Renamed `--session` option to `--ssc-session` ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc action`: Add support for `sc-sast` and `sc-dast` request targets in action implementations ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc appversion create`: Removed deprecated `AnalysisProcessingRules` as allowed value for `--copy` option; use `processing-rules` instead ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc appversion create`: Removed deprecated `BugTrackerConfiguration` as allowed value for `--copy` option; use `bugtracker` instead ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc issue`: Removed hidden/preview `check` command, as this is now implemented through the `check-policy` action ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc session login`: Default session lifetime when authenticating with user credentials is now 3 days for recent SSC versions, instead of only 1 day ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc session login`: New `--client-auth-token` option due to SC-SAST sessions now being managed through SSC sessions ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc session login`: New `--sc-sast-url` option due to SC-SAST sessions now being managed through SSC sessions ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc session login`: Removed `--ci-token` option; please use `--token` option instead ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc session`: Now manages combined SSC/SC-SAST/SC-DAST sessions, allowing a single session to be used for invoking all SSC/SC-SAST/SC-DAST commands ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc`: Renamed `--session` option to `--ssc-session` ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli tool`: Allow cached tool installations to be re-used if fcli state information is lost (for example across different CI pipeline runs) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli tool`: New `run` commands for directly running installed tools through fcli ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli`: New `--style` option to allow for overriding default output styles ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli`:`--output` option: Removed some output formats, partially replaced by new `--style` option ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))


### Bug Fixes

* `fcli fod action`: `gitlab-sast-report`: Output empty string instead of `null` for description field ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli fod action`: `setup-release`: Add tech stack and language level options (fixes [#691](https://github.com/fortify/fcli/issues/691)) ([#692](https://github.com/fortify/fcli/issues/692)) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli fod app create`: Allow for optional or numeric owner (fixes [#686](https://github.com/fortify/fcli/issues/686)) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli fod dast-scan start-legacy`: New `--validate-entitlement` option to validate entitlement is defined and/or valid (fixes [#682](https://github.com/fortify/fcli/issues/682)) ([#684](https://github.com/fortify/fcli/issues/684)) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli fod dast-scan start`: New `--validate-entitlement` option to validate entitlement is defined and/or valid (fixes [#682](https://github.com/fortify/fcli/issues/682)) ([#684](https://github.com/fortify/fcli/issues/684)) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli fod mast-scan start`: New `--validate-entitlement` option to validate entitlement is defined and/or valid (fixes [#682](https://github.com/fortify/fcli/issues/682)) ([#684](https://github.com/fortify/fcli/issues/684)) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli fod oss-scan start`: New `--validate-entitlement` option to validate entitlement is defined and/or valid (fixes [#682](https://github.com/fortify/fcli/issues/682)) ([#684](https://github.com/fortify/fcli/issues/684)) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli fod sast-scan start`: New `--validate-entitlement` option to validate entitlement is defined and/or valid (fixes [#682](https://github.com/fortify/fcli/issues/682)) ([#684](https://github.com/fortify/fcli/issues/684)) ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan start`: Request Linux sensor if package contains file names that are incompatible with Windows sensors ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli sc-sast scan status`: Use v4 endpoint to retrieve SSC-related properties ([2a9e69e](https://github.com/fortify/fcli/commit/2a9e69ef9c5b6e85914caee1b9c2093f575dc0bb))
* `fcli ssc report`: Add missing report types (fixes [#697](https://github.com/fortify/fcli/issues/697)) ([bd5187b](https://github.com/fortify/fcli/commit/bd5187bf48b4b237d134eb8ae4460190efc6f719))

## [2.12.3](https://github.com/fortify/fcli/compare/v2.12.2...v2.12.3) (2025-03-12)


### Bug Fixes

* Refreshed build with updated tool definitions ([870e3cd](https://github.com/fortify/fcli/commit/870e3cd914a75ceb957c8573df979c00950533d4))

## [2.12.2](https://github.com/fortify/fcli/compare/v2.12.1...v2.12.2) (2025-01-21)


### Bug Fixes

* `fcli fod action run github-sast-report`: Add severity data to report ([1e80d5e](https://github.com/fortify/fcli/commit/1e80d5efb483088aaa52b565848a089649aa7133))
* `fcli fod action run sarif-sast-report`: Add severity data to report ([1e80d5e](https://github.com/fortify/fcli/commit/1e80d5efb483088aaa52b565848a089649aa7133))
* `fcli ssc action run github-sast-report`: Add severity data to report ([1e80d5e](https://github.com/fortify/fcli/commit/1e80d5efb483088aaa52b565848a089649aa7133))
* `fcli ssc action run sarif-sast-report`: Add severity data to report ([1e80d5e](https://github.com/fortify/fcli/commit/1e80d5efb483088aaa52b565848a089649aa7133))

## [2.12.1](https://github.com/fortify/fcli/compare/v2.12.0...v2.12.1) (2025-01-07)


### Bug Fixes

* `fcli ssc av create`: `--copy-from` option now copies all attribute values (fixes [#666](https://github.com/fortify/fcli/issues/666)) ([5a32f3f](https://github.com/fortify/fcli/commit/5a32f3f842be9164a590ef0c9754fd3ce059ec8c))

## [2.12.0](https://github.com/fortify/fcli/compare/v2.11.1...v2.12.0) (2024-12-23)


### Features

* `fcli fod dast setup-website`, `fcli fod dast setup-workflow`, `fcli fod dast setup-api`: Add `--vpn` option for specifying Fortify Connect network name (site-to-site VPN) to use (fixes [#644](https://github.com/fortify/fcli/issues/644)) ([8e38b94](https://github.com/fortify/fcli/commit/8e38b9422c880d5aee0191c2289ed235b6483b06))
* `fcli fod mast setup`, `fcli fod mast get-config`: Updates for new API (fixes [#642](https://github.com/fortify/fcli/issues/642)) ([8e38b94](https://github.com/fortify/fcli/commit/8e38b9422c880d5aee0191c2289ed235b6483b06))
* `fcli tool sc-client install`: Add options to install compatible JRE ([85bc662](https://github.com/fortify/fcli/commit/85bc662c3a6c1214fd37f92165b40390f01c83ec))


### Bug Fixes

* `fcli fod action run release-summary`: Improve/simply based on FoD 24.4 API changes ([8e38b94](https://github.com/fortify/fcli/commit/8e38b9422c880d5aee0191c2289ed235b6483b06))
* `fcli fod release update`: Add "Retired" option fo `--sdlc-status` (fixes [#642](https://github.com/fortify/fcli/issues/642)) ([8e38b94](https://github.com/fortify/fcli/commit/8e38b9422c880d5aee0191c2289ed235b6483b06))
* fcli fod action run release-summary update (fixes [#639](https://github.com/fortify/fcli/issues/639)) ([b7e16c4](https://github.com/fortify/fcli/commit/b7e16c495bd50961b3aee1fc34272a981563dd24))

## [2.11.1](https://github.com/fortify/fcli/compare/v2.11.0...v2.11.1) (2024-12-11)


### Bug Fixes

* `fcli fod action run github-pr-comment`: Use `GITHUB_API_URL` environment variable instead of hardcoded api.github.com to avoid failure on GitHub Enterprise ([da7eba3](https://github.com/fortify/fcli/commit/da7eba35795e7ddd78084d139e0c422f2a86707a))
* `fcli ssc action run github-pr-comment`: Use `GITHUB_API_URL` environment variable instead of hardcoded api.github.com to avoid failure on GitHub Enterprise ([da7eba3](https://github.com/fortify/fcli/commit/da7eba35795e7ddd78084d139e0c422f2a86707a))

## [2.11.0](https://github.com/fortify/fcli/compare/v2.10.1...v2.11.0) (2024-12-11)


### Features

* `fcli ssc appversion list`: Add `--exclude` option to allow for excluding empty versions, or versions that have no issues assigned to current user ([ba0c126](https://github.com/fortify/fcli/commit/ba0c1263e3bafc730037c747c9bcce964dd5cfe6))
* `fcli ssc appversion list`: Add `--include` option to allow for listing active, inactive, or both active and inactive versions ([ba0c126](https://github.com/fortify/fcli/commit/ba0c1263e3bafc730037c747c9bcce964dd5cfe6))

## [2.10.1](https://github.com/fortify/fcli/compare/v2.10.0...v2.10.1) (2024-12-05)


### Bug Fixes

* `fcli sc-sast scan start`: Output root exception if error occurs while determining .NET version ([0bb7260](https://github.com/fortify/fcli/commit/0bb7260eb664c0b90c68e7a422a09f6e0f14bc7b))

## [2.10.0](https://github.com/fortify/fcli/compare/v2.9.1...v2.10.0) (2024-11-21)


### Features

* `fcli sc-sast session login`: Allow for overriding SC SAST Controller URL (resolves [#611](https://github.com/fortify/fcli/issues/611)) ([a5eb382](https://github.com/fortify/fcli/commit/a5eb3826202f3399159541bb2a68c295654bc9ea))
* `fcli ssc appversion update`: Add `--active` option to allow activating/deactivating applications versions (resolves [#625](https://github.com/fortify/fcli/issues/625)) ([#647](https://github.com/fortify/fcli/issues/647)) ([c2c9a33](https://github.com/fortify/fcli/commit/c2c9a33ae001df56c9e502d622129326392ec14d))


### Bug Fixes

* `fcli ssc artifact get`: Include scan data in output (resolves [#637](https://github.com/fortify/fcli/issues/637)) ([e6f1a3e](https://github.com/fortify/fcli/commit/e6f1a3eb731d8e923abc444cd2553613c6fd4714))

## [2.9.1](https://github.com/fortify/fcli/compare/v2.9.0...v2.9.1) (2024-11-07)


### Bug Fixes

* `fcli ssc action run appversion-summary`: Add note about removed issue count ([0c93649](https://github.com/fortify/fcli/commit/0c936492a4850d1d322d4ab3b49497b2e91866a2))
* `fcli ssc action run appversion-summary`: Fix exception if application version has artifacts with 0 issues (fixes [#633](https://github.com/fortify/fcli/issues/633)) ([c89817d](https://github.com/fortify/fcli/commit/c89817deedb3eb11db93dd9757e9106cb516655c))

## [2.9.0](https://github.com/fortify/fcli/compare/v2.8.0...v2.9.0) (2024-10-30)


### Features

* `fcli fod action run setup-release`: Add support for creating parent application & microservice if not existing ([9e3a8fd](https://github.com/fortify/fcli/commit/9e3a8fd4d1e49195eee9468ab01d52c93c0688f0))
* `fcli fod release create`: Add support for creating parent application & microservice if not existing ([576b620](https://github.com/fortify/fcli/commit/576b6200f28ff96f159e9f154562895b7c245259))
* `fcli fod release create`: Ignore `--copy-from` if equal to release being created ([576b620](https://github.com/fortify/fcli/commit/576b6200f28ff96f159e9f154562895b7c245259))
* `fcli fod release create`: Ignore `--copy-from` if first release on new application ([576b620](https://github.com/fortify/fcli/commit/576b6200f28ff96f159e9f154562895b7c245259))
* `fcli fod release create`: Throw user-friendly error when trying to copy release from different application ([576b620](https://github.com/fortify/fcli/commit/576b6200f28ff96f159e9f154562895b7c245259))


### Bug Fixes

* Improve parsing of boolean action parameters ([d3b6f4c](https://github.com/fortify/fcli/commit/d3b6f4c260580c6db7f0edcc175dc354db72eae1))

## [2.8.0](https://github.com/fortify/fcli/compare/v2.7.1...v2.8.0) (2024-10-25)


### Features

* `fcli sc-sast scan start`: Add support for passing scan arguments through `--sargs` option (resolves [#449](https://github.com/fortify/fcli/issues/449)) ([#627](https://github.com/fortify/fcli/issues/627)) ([7920a40](https://github.com/fortify/fcli/commit/7920a40b0d395dc787df7d7ea621402c29545b7c))
* Add `fcli fod release wait-for` command to wait for release(s) to leave suspended state (resolves [#624](https://github.com/fortify/fcli/issues/624)) ([0cdde30](https://github.com/fortify/fcli/commit/0cdde30583e5ba270cf3f605fedc64511164f8b8))


### Bug Fixes

* `fcli fod action run setup-release`: Add `Development` default value for `--sdlc-status` ([9a1b1bf](https://github.com/fortify/fcli/commit/9a1b1bff3fe2b68fcc35f9512cf1a85f3713691c))
* `fcli fod action run setup-release`: Wait for release to exit suspended state ([07d0914](https://github.com/fortify/fcli/commit/07d0914964700adf33712f65b92817778b2178f2))
* Fix fcli command links in action documentation (fixes [#622](https://github.com/fortify/fcli/issues/622)) ([fecf423](https://github.com/fortify/fcli/commit/fecf423d6d4a6cb5a31445a4bdb75b5906658be5))

## [2.7.1](https://github.com/fortify/fcli/compare/v2.7.0...v2.7.1) (2024-09-27)


### Bug Fixes

* Fix fcli completion script sourcing error (fixes [#580](https://github.com/fortify/fcli/issues/580)) ([4ff86f4](https://github.com/fortify/fcli/commit/4ff86f46a25045cae6bec89cdb25815905db2ed6))
* FoD `release-summary` action: Fix potential SpEL exception for releases with open-source scans enabled (fixes [#612](https://github.com/fortify/fcli/issues/612)) ([5260bc8](https://github.com/fortify/fcli/commit/5260bc89fd770a14fe435bd6a89f719011087f94))
* Improve synopsis order (fixes [#133](https://github.com/fortify/fcli/issues/133)) ([78b530c](https://github.com/fortify/fcli/commit/78b530cde00e514be59377d2f80d6479a90d893b))
* Show proper syntax for `--store` option in help output (fixes [#613](https://github.com/fortify/fcli/issues/613)) ([cac574d](https://github.com/fortify/fcli/commit/cac574da483908a393f747a82838070badc7675d))

## [2.7.0](https://github.com/fortify/fcli/compare/v2.6.0...v2.7.0) (2024-09-25)


### Features

* `fcli fod release create`:  Support release attributes (fixes fortify[#592](https://github.com/fortify/fcli/issues/592)) ([3727329](https://github.com/fortify/fcli/commit/37273298d007a15c552ae308b77f59d5e744798a))
* `fcli fod sast-scan setup`: Add `--skip-if-exists` option ([edcece5](https://github.com/fortify/fcli/commit/edcece5bf8b13aa5e79fd39ffa23ab7e03132781))
* `fcli fod sast-scan setup`: Add `--use-aviator` option (fixes fortify[#594](https://github.com/fortify/fcli/issues/594)) ([013af6f](https://github.com/fortify/fcli/commit/013af6ff7d4a0f1a140764447a34556960b51df7))
* `fcli fod sast-scan setup`: Set `--technology-stack` to `Auto Detect` by default (fixes [#595](https://github.com/fortify/fcli/issues/595)) ([852d7bf](https://github.com/fortify/fcli/commit/852d7bfa36af8a34c7eec768e2ddc6e81e33b2b1))
* `fcli sc-sast scan start`: Add option to select sensor pool for the scan ([d071d25](https://github.com/fortify/fcli/commit/d071d25944fbd06b79bc622d323fa6d42b5d75ba))
* `fcli ssc appversion copy-state`: Add `--refresh-timeout` option ([89cf435](https://github.com/fortify/fcli/commit/89cf4351ec3eb8fe9dfbdd682b8d485ee9bff07b))
* `fcli ssc appversion create`: Add `--refresh-timeout` option ([89cf435](https://github.com/fortify/fcli/commit/89cf4351ec3eb8fe9dfbdd682b8d485ee9bff07b))
* Add `fcli sc-sast sensor-pool list` command ([77fcc1c](https://github.com/fortify/fcli/commit/77fcc1c57f044aa99ba49e77710b98fd062593c0))
* Add FoD setup-release action ([4ab86c0](https://github.com/fortify/fcli/commit/4ab86c066a730fa10c29d4ab18f4838e322c1327))
* Add SSC setup-appversion action ([e3a273c](https://github.com/fortify/fcli/commit/e3a273c5ce489311f19f2355fde3f383bfac43a2))
* FoD & SSC: Add aws-sast-report actions to enable integrating Fortify results with AWS Security Hub ([#559](https://github.com/fortify/fcli/issues/559)) ([dc79095](https://github.com/fortify/fcli/commit/dc790950794c976c5242fc44fffd2ad5c0f1c081))


### Bug Fixes

* `fcli fod app update`: Ignore release attributes if included in `--attrs` option (fixes fortify[#604](https://github.com/fortify/fcli/issues/604)) ([e2077b9](https://github.com/fortify/fcli/commit/e2077b942e413083707893cad9b2aff562b391c6))
* `fcli fod release create`: Ignore application attributes if included in `--attrs` option (fixes fortify[#604](https://github.com/fortify/fcli/issues/604)) ([e2077b9](https://github.com/fortify/fcli/commit/e2077b942e413083707893cad9b2aff562b391c6))
* `fcli fod release update`: Ignore application attributes if included in `--attrs` option (fixes fortify[#604](https://github.com/fortify/fcli/issues/604)) ([e2077b9](https://github.com/fortify/fcli/commit/e2077b942e413083707893cad9b2aff562b391c6))
* `fcli ssc appversion refresh-metrics`: Allow for `fcli state wait-for-job ::var::` to be invoked without errors even if no refresh was required ([89cf435](https://github.com/fortify/fcli/commit/89cf4351ec3eb8fe9dfbdd682b8d485ee9bff07b))
* Increase issue limit for `github-sast-report` to match current GitHub limits ([3a2d489](https://github.com/fortify/fcli/commit/3a2d48929a9978ab71f0e02d2d669b47686556ce))

## [2.6.0](https://github.com/fortify/fcli/compare/v2.5.3...v2.6.0) (2024-09-09)


### Features

* Publish fortifydocker/fcli image ([c72487d](https://github.com/fortify/fcli/commit/c72487d834c966cf468088290b4e41bae5b5156a))


### Bug Fixes

* `fcli fod action run *-sast-report`: Warn instead of fail if scan summary is not (yet) available from FoD ([077157f](https://github.com/fortify/fcli/commit/077157f15f4885ebafe1ef7e7b50b276147b4e1d))
* FoD: Improve help output for `fcli fod *-scan wait-for` commands ([#587](https://github.com/fortify/fcli/issues/587)) ([937baf5](https://github.com/fortify/fcli/commit/937baf58c00734c3018c76800c585dbeaadf0cd7))
* Work-around for user.home in Docker images ([9c6a56c](https://github.com/fortify/fcli/commit/9c6a56c1ca9e6781ecd029e53fb0b7a4bb8de45e))

## [2.5.3](https://github.com/fortify/fcli/compare/v2.5.2...v2.5.3) (2024-08-30)


### Bug Fixes

* Fix error on `fcli ssc session login` command on older SSC versions (fixes [#584](https://github.com/fortify/fcli/issues/584)) ([d028052](https://github.com/fortify/fcli/commit/d02805231abf4bc7afeab3c719db56ef46b50c2c))

## [2.5.2](https://github.com/fortify/fcli/compare/v2.5.1...v2.5.2) (2024-08-21)


### Bug Fixes

* FoD/SSC: Improve `github-pr-comment` action output ([694e7ae](https://github.com/fortify/fcli/commit/694e7aec4d9a47b8219629cdf4332b227c1a87a8))
* SSC: Fix application version link in `appversion-summary` & `bitbucket-sast-report` actions ([4f40a04](https://github.com/fortify/fcli/commit/4f40a04eb442ca2872799f182107a8ed593443e1))

## [2.5.1](https://github.com/fortify/fcli/compare/v2.5.0...v2.5.1) (2024-08-14)


### Bug Fixes

* `fcli fod mast-scan start`: Add `--platform` option as required by current FoD API ([7703939](https://github.com/fortify/fcli/commit/7703939be19eca56855c12153c0be25962af29b8))
* `fcli fod mast-scan start`: Fix description for `--file` option ([7703939](https://github.com/fortify/fcli/commit/7703939be19eca56855c12153c0be25962af29b8))

## [2.5.0](https://github.com/fortify/fcli/compare/v2.4.0...v2.5.0) (2024-08-13)


### Features

* `fcli ssc appversion create`: Allow for copying attributes & user access ([667ba4f](https://github.com/fortify/fcli/commit/667ba4f08ba1bed9fb32f9d2c3bd9fb376a1c154))
* FoD: Debricked SBOM Export/Import (resolves [#560](https://github.com/fortify/fcli/issues/560)) ([aac8e10](https://github.com/fortify/fcli/commit/aac8e10661e141a72caa4c948bc6a980033d62fe))


### Bug Fixes

* `fcli fod issue list`: Add `--include` option to allow for retrieving `fixed` and/or `suppressed` issues (fixes [#545](https://github.com/fortify/fcli/issues/545)) ([01c2ac2](https://github.com/fortify/fcli/commit/01c2ac2e2110ac53aa2d75c8047c60eda6bc8e2a))
* `fcli ssc issue list`: Add `--include` option to allow for retrieving `hidden`, `fixed` and/or `suppressed` issues ([318ca98](https://github.com/fortify/fcli/commit/318ca981b5bb0de685192e11e24dbe017186bfd6))
* fcli fod action run release-summary fails parsing scan dates (fixes fortify[#569](https://github.com/fortify/fcli/issues/569)) ([#570](https://github.com/fortify/fcli/issues/570)) ([9ed8032](https://github.com/fortify/fcli/commit/9ed8032305285bcc38a658b35ba1f288c52b476c))
* Fix exception in `github-sast-report` & `sarif-sast-report` actions if there are no SAST issues to be processed ([01bce49](https://github.com/fortify/fcli/commit/01bce4931f4e235340f3a02763b2e486002dedcb))
* No longer require user credentials on SSC, SC-SAST & SC-DAST logout commands (requires SSC 24.2+) ([cb7867b](https://github.com/fortify/fcli/commit/cb7867bccb9629ccf9614d4448f70e48484c7503))
* NullPointerException in `fcli fod *ast-scan get` (fixes [#553](https://github.com/fortify/fcli/issues/553)) ([f2eab9c](https://github.com/fortify/fcli/commit/f2eab9cfd20dd0c51201106152a981058962d207))
* Pass non-default session name to fcli: action statements (fixes [#555](https://github.com/fortify/fcli/issues/555)) ([8b762e2](https://github.com/fortify/fcli/commit/8b762e2f11187aca6ba7245f02e13629e3fc7632))
* Update copyright statement to 2024 ([833c607](https://github.com/fortify/fcli/commit/833c6079cd87658232e4a6edac8fff5e33dfe2b6))
* Update release-summary action to include OSS (resolves [#561](https://github.com/fortify/fcli/issues/561)) ([aac8e10](https://github.com/fortify/fcli/commit/aac8e10661e141a72caa4c948bc6a980033d62fe))
* When authenticating with an SSC authentication token, the SSC, SC-SAST & SC-DAST session commands will now display token expiration date (requires SSC 24.2+) ([c2e66bc](https://github.com/fortify/fcli/commit/c2e66bceb34ca1c3f9989dd2c63546ff0c010d99))
* When authenticating with an SSC authentication token, the SSC, SC-SAST & SC-DAST session login commands will now validate whether the given token is a valid token ([c2e66bc](https://github.com/fortify/fcli/commit/c2e66bceb34ca1c3f9989dd2c63546ff0c010d99))

## [2.4.0](https://github.com/fortify/fcli/compare/v2.3.0...v2.4.0) (2024-05-17)


### Features

* Add `fcli config public-key` commands for managing trusted public keys ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))
* Add `fcli fod action` commands for running a variety of yaml-based actions ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))
* Add `fcli fod issue list` command ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))
* Add `fcli ssc action` commands for running a variety of yaml-based actions ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))
* Add `fcli ssc issue list` command ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))
* Add actions for generating application version/release summary ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))
* Add actions for generating BitBucket, GitHub, GitLab, SARIF and SonarQube vulnerability reports ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))
* Add preview actions for generating GitHub Pull Request comments ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))
* Add sample actions for checking security policy criteria ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))
* Migrate FortifyVulnerabilityExporter functionality to yaml-based fcli actions ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))


### Bug Fixes

* `fcli ssc appversion create`: Command will now fail instead of creating uncommitted application version if the application version specified on `--copy-from` option does not exist ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))
* FoD: Update `wait-for` commands to use internal API (closes [#526](https://github.com/fortify/fcli/issues/526), [#500](https://github.com/fortify/fcli/issues/500)) ([4dff325](https://github.com/fortify/fcli/commit/4dff325bd52b27fad55e417b82af3bc00b8d756a))

## [2.3.0](https://github.com/fortify/fcli/compare/v2.2.0...v2.3.0) (2024-03-05)


### Features

* Add support for configuring proxy settings through conventional environment variables HTTP_PROXY, HTTPS_PROXY, ALL_PROXY & NO_PROXY (used if proxy is not explicitly configured through 'fcli config proxy' commands) ([881adbd](https://github.com/fortify/fcli/commit/881adbda905d83d61045c01f706633691f19496e))

## [2.2.0](https://github.com/fortify/fcli/compare/v2.1.0...v2.2.0) (2024-02-05)


### Features

* `fcli fod`: Add `fcli fod report` commands for creating and downloading FoD reports (resolves [#263](https://github.com/fortify/fcli/issues/263)) ([5796379](https://github.com/fortify/fcli/commit/579637905499e75e33eff0317d5d52c246802326))
* `fcli fod`: Add preview commands for starting and managing DAST Automated scans ([db898ee](https://github.com/fortify/fcli/commit/db898ee39453c68c88c18e9134278635782f31cb))
* `fcli ssc`: Add `fcli ssc report` commands for generating, downloading & managing SSC reports (resolves [#205](https://github.com/fortify/fcli/issues/205)) ([60e7855](https://github.com/fortify/fcli/commit/60e78551cf14fd6644484eb1bc2e9340abf6231d))
* `fcli tool`: Add `fcli tool * install --base-dir` option to specify the base directory under which all tools will be installed. By default, fcli will now also install tool invocation scripts in a global `<base-dir>/bin` directory, unless the `--no-global-bin` option is specified. This allows for having a single bin-directory on the `PATH`, while managing the actual tool versions being invoked through the `fcli tool * install` commands. ([e2db51d](https://github.com/fortify/fcli/commit/e2db51d05567f9c7fcaa0bd96548b93fd69fea8a))
* `fcli tool`: Add `fcli tool * install --uninstall` option to remove existing tool installations while installing a new tool version, allowing for easy tool upgrades. ([e2db51d](https://github.com/fortify/fcli/commit/e2db51d05567f9c7fcaa0bd96548b93fd69fea8a))
* `fcli tool`: Add `fcli tool debricked-cli` commands for installing Debricked CLI and managing those installations. ([e2db51d](https://github.com/fortify/fcli/commit/e2db51d05567f9c7fcaa0bd96548b93fd69fea8a))
* `fcli tool`: Add `fcli tool definitions` commands, allowing tool definitions to be updated to make fcli aware of new tool versions that were released after the current fcli release. Customers may also host customized tool definitions, for example allowing for alternative tool download URLs or restricting the set of tool versions available to end users. ([e2db51d](https://github.com/fortify/fcli/commit/e2db51d05567f9c7fcaa0bd96548b93fd69fea8a))
* `fcli tool`: Add `fcli tool fcli` commands for installing Fortify CLI and managing those installations. ([e2db51d](https://github.com/fortify/fcli/commit/e2db51d05567f9c7fcaa0bd96548b93fd69fea8a))
* `fcli tool`: By default, the `fcli tool * install` commands will now install tools under the `<user.home>/fortify/tools` base directory (no dot/hidden directory), instead of `<user.home>/.fortify/tools` ([e2db51d](https://github.com/fortify/fcli/commit/e2db51d05567f9c7fcaa0bd96548b93fd69fea8a))
* `fcli tool`: Deprecate `fcli tool * install --install-dir` option; the new `--base-dir` option is now preferred as it supports new functionality like global bin-scripts. ([e2db51d](https://github.com/fortify/fcli/commit/e2db51d05567f9c7fcaa0bd96548b93fd69fea8a))


### Bug Fixes

* `fcli ssc`: The `--attributes` option on `fcli ssc appversion *` and `fcli ssc attribute *` commands now supports setting multiple values for an attribute ([bd3fd62](https://github.com/fortify/fcli/commit/bd3fd625125b410ac321ef08d7418b26d0643a58))

## [2.1.0](https://github.com/fortify/fcli/compare/v2.0.0...v2.1.0) (2023-11-21)


### Features

* `fcli ssc appversion create`: Add options for copying existing application version ([75461db](https://github.com/fortify/fcli/commit/75461db9be93425365fff9e07046ae074da36241))
* Add `fcli ssc appversion copy-state` command ([75461db](https://github.com/fortify/fcli/commit/75461db9be93425365fff9e07046ae074da36241))
* Add `fcli system-state wait-for-job` command ([75461db](https://github.com/fortify/fcli/commit/75461db9be93425365fff9e07046ae074da36241))


### Bug Fixes

* rename new SSC_URL `PROJECT_VERSION_ACTION`-&gt; `PROJECT_VERSIONS_ACTION` ([55178be](https://github.com/fortify/fcli/commit/55178be0d90a6e42e9ccf7f5acd9a632492b1e1a))

## [2.0.0](https://github.com/fortify/fcli/compare/v1.3.2...v2.0.0) (2023-10-25)


### ⚠ BREAKING CHANGES

* Core: Most commands/options now use case-sensitive matching to avoid inconsistent behavior between server-side and client-side matching
* Core: Change fcli variable syntax & behavior for easier use
* Core: Change query expression syntax to allow for advanced queries
* Core: Restructure fcli home/data directories. Configuration & session data stored by earlier fcli versions will not be available after upgrading, and will not be automatically removed. It's recommended to manually delete the `~/.fortify/fcli` folder when upgrading, and then use the new fcli version to re-apply configuration settings.
* Core: Change environment variable names for better clarity and avoiding conflicts with other Fortify command-line utilities
* Core: The .jar version of fcli now requires Java 17 or higher to run
* `fcli config`: Restructure command tree & options for consistency & ease of use
* `fcli config`: Move variable-related commands to `fcli util`
* `fcli fod`: Restructure existing commands & options for consistency & ease of use
* `fcli sc-dast`: Minor restructuring of command tree & options for consistency & ease of use
* `fcli sc-sast`: Minor restructuring of command options for consistency & ease of use
* `fcli ssc`: Restructure existing commands & options for consistency & ease of use
* `fcli tool`: Minor restructuring of command options for consistency & ease of use

### Features

* `fcli config`: Move variable-related commands to `fcli util` ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli config`: Restructure command tree & options for consistency & ease of use ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli fod`: Fixes, usability improvements & new commands for managing applications, microservices, releases, scans & scan results ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli fod`: Move out of preview mode, now officially supported ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli fod`: Restructure existing commands & options for consistency & ease of use ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli fod`: Various other fixes & usability improvements ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli license`: New command, adding support for generating MSP & NCD license usage reports ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli sc-dast`: Minor restructuring of command tree & options for consistency & ease of use ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli sc-dast`: Various fixes & usability improvements ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli sc-sast`: Minor restructuring of command options for consistency & ease of use ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli sc-sast`: New command for listing ScanCentral SAST sensors ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli sc-sast`: Various fixes & usability improvements ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli ssc`: Add support for applying filters on issue counts ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli ssc`: Add support for embedding additional data on `fcli ssc appversion get/list` commands ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli ssc`: New commands for creating local users, refreshing metrics, listing rule packs & listing SSC configuration settings ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli ssc`: New commands for managing performance indicators & variables (PREVIEW) ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli ssc`: Restructure existing commands & options for consistency & ease of use ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli ssc`: Various other fixes & usability improvements ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli tool`: Add support for FortifyBugTrackerUtility ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli tool`: Improve tool version & digest handling ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli tool`: Minor restructuring of command options for consistency & ease of use ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli util`: Add variable-related commands (moved from `fcli config`) ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* `fcli util`: Add various other utility commands ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* Core: Add support for interactive confirmation on commands that require confirmation ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* Core: Change environment variable names for better clarity and avoiding conflicts with other Fortify command-line utilities ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* Core: Change fcli variable syntax & behavior for easier use ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* Core: Change query expression syntax to allow for advanced queries ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* Core: Restructure fcli home/data directories. Configuration & session data stored by earlier fcli versions will not be available after upgrading, and will not be automatically removed. It's recommended to manually delete the `~/.fortify/fcli` folder when upgrading, and then use the new fcli version to re-apply configuration settings. ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* Core: The .jar version of fcli now requires Java 17 or higher to run ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))


### Bug Fixes

* Core: Most commands/options now use case-sensitive matching to avoid inconsistent behavior between server-side and client-side matching ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))
* Core: Various bug fixes and many other improvements ([ae7ad75](https://github.com/fortify/fcli/commit/ae7ad75a1572cd1933334821730a4ea4e471f03b))

## [1.3.2](https://github.com/fortify/fcli/compare/v1.3.1...v1.3.2) (2023-10-12)


### Bug Fixes

* `fcli tool vuln-exporter install`: Add support for latest (2.0.4) version ([a44ddc3](https://github.com/fortify/fcli/commit/a44ddc3d74b1a2ad92a2fb41c65a0c7c5dbcc0aa))

## [1.3.1](https://github.com/fortify/fcli/compare/v1.3.0...v1.3.1) (2023-09-20)


### Bug Fixes

* `fcli tool sc-client install`: Add support for latest (23.1.0) version ([93af1c6](https://github.com/fortify/fcli/commit/93af1c62a70eaa7fcd1867d59d7a92a6de256f25))
* `fcli tool vuln-exporter install`: Add support for latest (2.0.3) version ([c7d4af6](https://github.com/fortify/fcli/commit/c7d4af604c5f13aecbdd4271d2fb6f04a2c9f369))

## [1.3.0](https://github.com/fortify/fcli/compare/v1.2.5...v1.3.0) (2023-08-18)


### Features

* Configurable connect & socket timeout ([3015bb5](https://github.com/fortify/fcli/commit/3015bb5c7d1f36cb5aa6e55b32319dc58ebed0aa))

## [1.2.5](https://github.com/fortify/fcli/compare/v1.2.4...v1.2.5) (2023-04-07)


### Bug Fixes

* `fcli tool vuln-exporter install`: Add support for latest (2.0.2) version ([e0ce21a](https://github.com/fortify/fcli/commit/e0ce21a851d4f5f85b6ea34cbcbb8a8d18cdff2c))

## [1.2.4](https://github.com/fortify/fcli/compare/v1.2.2...v1.2.4) (2023-04-07)


### Bug Fixes

* `fcli tool vuln-exporter install`: Add support for latest (2.0.1) version ([9c34f73](https://github.com/fortify/fcli/commit/9c34f73eb4b7b5474e742d138b908cff6042f438))


## [1.2.3](https://github.com/fortify/fcli/compare/v1.2.2...v1.2.3) (2023-03-09)


### Bug Fixes

* `fcli ssc appversion-artifact download`: Include externalmetadata.xml in current state FPR download by passing arbitrary clientVersion parameter to SSC (fixes [#257](https://github.com/fortify/fcli/issues/257)) ([2694ffe](https://github.com/fortify/fcli/commit/2694ffe0224d85121ea0eaadda64464a0f6f3ff5))

### [1.2.2](https://www.github.com/fortify-ps/fcli/compare/v1.2.1...v1.2.2) (2023-03-05)


### Bug Fixes

* `fcli tool sc-client install`: Add support for latest (22.2.1) version ([38e93eb](https://www.github.com/fortify-ps/fcli/commit/38e93eb590c15b26090f8b0ae29c761a72db5269))

### [1.2.1](https://www.github.com/fortify-ps/fcli/compare/v1.2.0...v1.2.1) (2023-03-05)


### Bug Fixes

* Custom trust store ignored by native binaries (fixes [#253](https://www.github.com/fortify-ps/fcli/issues/253)) ([a0af875](https://www.github.com/fortify-ps/fcli/commit/a0af875a2bd511b75863c1c15c8ea1a089e1b4f2))

## [1.2.0](https://www.github.com/fortify-ps/fcli/compare/v1.1.0...v1.2.0) (2023-02-09)


### Features

* FoD: Add `fod sast-scan setup` (implements [#225](https://www.github.com/fortify-ps/fcli/issues/225)) ([e556f1e](https://www.github.com/fortify-ps/fcli/commit/e556f1e027f8adb5f164fc4e67af163e83e6fd6e))
* FoD: Added functionality for user CRUD (implements [#245](https://www.github.com/fortify-ps/fcli/issues/245)) ([818622a](https://www.github.com/fortify-ps/fcli/commit/818622acc3050ea9289a45739ef6dffc9832073e))
* FoD: Added functionality for user group CRUD (implements [#246](https://www.github.com/fortify-ps/fcli/issues/246)) ([818622a](https://www.github.com/fortify-ps/fcli/commit/818622acc3050ea9289a45739ef6dffc9832073e))


### Bug Fixes

* `fcli tool vuln-exporter install`: Add support for latest (2.0.0) version ([d7ccaea](https://www.github.com/fortify-ps/fcli/commit/d7ccaea378256d7807020b96499e47bad8aadf3e))

## [1.1.0](https://www.github.com/fortify-ps/fcli/compare/v1.0.5...v1.1.0) (2023-01-19)


### Features

* Add support for configuring custom SSL trust store (fixes [#221](https://www.github.com/fortify-ps/fcli/issues/221)) ([2732e37](https://www.github.com/fortify-ps/fcli/commit/2732e3710c7fb9e2eff583049608d132f7bc0cfa))
* SSC: Add support for importing Debricked results ([e2a6f1e](https://www.github.com/fortify-ps/fcli/commit/e2a6f1e552657cdb485f2bd998233d0641212210))


### Bug Fixes

* `fcli * session login`: Improve error output on previous session logout failure (fixes [#219](https://www.github.com/fortify-ps/fcli/issues/219)) ([86b0868](https://www.github.com/fortify-ps/fcli/commit/86b08688860507623029bf4f12e68116d88d2417))
* `fcli sc-dast session login`: Require SSC credentials to be specified (fixes [#223](https://www.github.com/fortify-ps/fcli/issues/223)) ([ea049ec](https://www.github.com/fortify-ps/fcli/commit/ea049ec17ecc17388c425cff588be22c47be91ed))
* `fcli sc-sast scan start`: `NullPointerException` instead of proper error message if no options provided (fixes [#232](https://www.github.com/fortify-ps/fcli/issues/232)) ([1efa62b](https://www.github.com/fortify-ps/fcli/commit/1efa62b458c1352140cc497888da9b2339f55a08))
* `fcli sc-sast session login`: Improve usage help for `--client-auth-token` and explicitly check token validity (fixes [#230](https://www.github.com/fortify-ps/fcli/issues/230)) ([ce6324b](https://www.github.com/fortify-ps/fcli/commit/ce6324b10c110297aaecefee5abdd0c41cee6172))
* `fcli sc-sast session login`: Require SSC credentials to be specified (fixes [#222](https://www.github.com/fortify-ps/fcli/issues/222)) ([b252069](https://www.github.com/fortify-ps/fcli/commit/b252069b208442745399c376d53612fe857e44df))
* Fix NoSuchFileExceptions if FCLI_HOME or FORTIFY_HOME set to relative directory (fixes [#227](https://www.github.com/fortify-ps/fcli/issues/227)) ([2ef6b21](https://www.github.com/fortify-ps/fcli/commit/2ef6b2134fe69b2706a4c0742bb9008feb16b68b))
* Fix NullPointerException if no module(s) configured for proxy (fixes [#228](https://www.github.com/fortify-ps/fcli/issues/228)) ([11ec6e1](https://www.github.com/fortify-ps/fcli/commit/11ec6e18c934d7f9dbd3b983297a4d17c0f9f650))
* Improve help output for `-h` option (fixes [#217](https://www.github.com/fortify-ps/fcli/issues/217)) ([f2e47b0](https://www.github.com/fortify-ps/fcli/commit/f2e47b024f384f5fdb60a949613bf299bfd4f515))
* Improve output of session commands to provide better consistency with other CRUD commands (fixes [#220](https://www.github.com/fortify-ps/fcli/issues/220)) ([153f96e](https://www.github.com/fortify-ps/fcli/commit/153f96efc202aea209a5ac961886a21ec21cd901))
* SSL verification was incorrectly disabled by default and enabled by `-k` option (fixes [#231](https://www.github.com/fortify-ps/fcli/issues/231)) ([7fa56c3](https://www.github.com/fortify-ps/fcli/commit/7fa56c31caa13fee9715662dd9b44a972cfda39e))

### [1.0.5](https://www.github.com/fortify-ps/fcli/compare/v1.0.4...v1.0.5) (2023-01-11)


### Bug Fixes

* FoD: Fix some commands not working in native binaries ([#216](https://www.github.com/fortify-ps/fcli/issues/216)) ([02baa48](https://www.github.com/fortify-ps/fcli/commit/02baa4862035e7cf027cfbec9a79545a29fe9a5c))

### [1.0.4](https://www.github.com/fortify-ps/fcli/compare/v1.0.3...v1.0.4) (2023-01-03)


### Bug Fixes

* `fcli sc-sast scan start`: Accept both encoded or decoded token for `--ssc-ci-token` option (fixes [#215](https://www.github.com/fortify-ps/fcli/issues/215)) ([1c0ba17](https://www.github.com/fortify-ps/fcli/commit/1c0ba17765b0c651381398a23e21607e87606e92))
* Improve interactive prompts (fixes [#213](https://www.github.com/fortify-ps/fcli/issues/213)) ([ad15067](https://www.github.com/fortify-ps/fcli/commit/ad15067bd01260c18ec8c6f5ac5244b2087f753d))

### [1.0.3](https://www.github.com/fortify-ps/fcli/compare/v1.0.2...v1.0.3) (2022-12-22)


### Bug Fixes

* `fcli config var def list`: Show created date as last accessed date if variable contents haven't been read yet (fixes [#207](https://www.github.com/fortify-ps/fcli/issues/207)) ([302c9ca](https://www.github.com/fortify-ps/fcli/commit/302c9ca3d51ad2e3699ccbca2013d7c273462296))
* `fcli sc-dast sensor enable/disable`: Fix HostNotFoundException due to hidden non-ASCII characters in endpoint URI (fixes [#212](https://www.github.com/fortify-ps/fcli/issues/212)) ([ca65080](https://www.github.com/fortify-ps/fcli/commit/ca65080327f8251d3ba0a2aad3a89c03e6fd4e7c))
* `fcli ssc appversion-vuln count`: Add missing `-q` option (fixes [#209](https://www.github.com/fortify-ps/fcli/issues/209)) ([cdb2849](https://www.github.com/fortify-ps/fcli/commit/cdb28495ff12b817ee735945bebc624564d77b2d))
* Better description of default behavior for boolean options (fixes [#206](https://www.github.com/fortify-ps/fcli/issues/206)) ([903c1c4](https://www.github.com/fortify-ps/fcli/commit/903c1c45126fb59b5d599d0155eff518400f160f))
* Fix ANSI (color) codes on Windows ([05e159e](https://www.github.com/fortify-ps/fcli/commit/05e159e1fe107956bfedd556383bad3f3904f4c7))

### [1.0.2](https://www.github.com/fortify-ps/fcli/compare/v1.0.1...v1.0.2) (2022-12-16)


### Bug Fixes

* Fix `fcli --version` not displaying version number in native binaries (fixes [#112](https://www.github.com/fortify-ps/fcli/issues/112)) ([b3b48e6](https://www.github.com/fortify-ps/fcli/commit/b3b48e6ed49d3a138138383769a127b4ee0b8998))

### [1.0.1](https://www.github.com/fortify-ps/fcli/compare/v1.0.0...v1.0.1) (2022-12-15)


### Bug Fixes

* `fcli ssc app update`: Fix 'application not found' error when updating app name (fixes [#166](https://www.github.com/fortify-ps/fcli/issues/166)) ([f8ebad6](https://www.github.com/fortify-ps/fcli/commit/f8ebad68a1ce3c788fd2165b8b30e3540dd65242))
* `fcli ssc appversion update`: Fix application name not shown in output (fixes [#183](https://www.github.com/fortify-ps/fcli/issues/183)) ([32f130b](https://www.github.com/fortify-ps/fcli/commit/32f130b1a5448a89e55fef7e40dbbc23d0573323))
* `fcli ssc appversion update`: Fix exception if no --userdel option is specified (fixes [#175](https://www.github.com/fortify-ps/fcli/issues/175)) ([c7ebb98](https://www.github.com/fortify-ps/fcli/commit/c7ebb98dbdf1cd3795921d9229b8c0a53df71bbd))
* `fcli ssc appversion-artifact download`: `--no-include-sources` now available for both application file and individual FPR download (fixes [#173](https://www.github.com/fortify-ps/fcli/issues/173)) ([216ac2a](https://www.github.com/fortify-ps/fcli/commit/216ac2a61ea1b6722462d279923ea6f4bc744d5d))
* `fcli ssc appversion-artifact download`: HTTP 500 error when downloading application file ([216ac2a](https://www.github.com/fortify-ps/fcli/commit/216ac2a61ea1b6722462d279923ea6f4bc744d5d))
* `fcli ssc appversion-artifact upload`: Improve usage message for `--engine-type` option (fixes [#176](https://www.github.com/fortify-ps/fcli/issues/176)) ([6cc775e](https://www.github.com/fortify-ps/fcli/commit/6cc775ebf4a75e37893ea16c7bb7752d3a3a8d83))
* `fcli ssc attribute-definition get`: Allow category prefix when specifying guid (fixes [#186](https://www.github.com/fortify-ps/fcli/issues/186)) ([7b02f61](https://www.github.com/fortify-ps/fcli/commit/7b02f61fd7d944fc08ee9d024652c54e65d5712b))
* `fcli ssc issue-template create`: Display 'Default template=true' if `--set-as-default` specified (fixes [#180](https://www.github.com/fortify-ps/fcli/issues/180)) ([6f2101e](https://www.github.com/fortify-ps/fcli/commit/6f2101ee6aa6333ff0b5553c11ef9656973a6cc6))
* `fcli ssc issue-template delete`: Fix issue templates not being deleted (fixes [#182](https://www.github.com/fortify-ps/fcli/issues/182)) ([0b55974](https://www.github.com/fortify-ps/fcli/commit/0b559746043eb0086c14d87f2c0013c225cf99d7))
* `fcli ssc issue-template update`: Fix 'issue template not found' error when updating issue template name (fixes [#181](https://www.github.com/fortify-ps/fcli/issues/181)) ([a6002b1](https://www.github.com/fortify-ps/fcli/commit/a6002b12975b2c3858313f83c001f962a9626b6c))
* `fcli ssc plugin`: Fix "No serializer" errors (fixes [#187](https://www.github.com/fortify-ps/fcli/issues/187), fixes [#188](https://www.github.com/fortify-ps/fcli/issues/188)) ([88d8886](https://www.github.com/fortify-ps/fcli/commit/88d88867439754acf86abd302410dd494e28937e))
* `fcli ssc role create`: Allow comma-separated list of permission id's (fixes [#190](https://www.github.com/fortify-ps/fcli/issues/190)) ([1426116](https://www.github.com/fortify-ps/fcli/commit/1426116932dc4098ac68055498c505098682ea3b))
* `fcli ssc role delete`: Fix role not being deleted (fixes [#191](https://www.github.com/fortify-ps/fcli/issues/191)) ([e329c89](https://www.github.com/fortify-ps/fcli/commit/e329c891dbdf2136f0164f04d6440914940a6e14))
* `fcli ssc token update`: Improve usage message (fixes [#177](https://www.github.com/fortify-ps/fcli/issues/177)) ([8e8b924](https://www.github.com/fortify-ps/fcli/commit/8e8b9243b591c5104117faf11ad75b70c4e6deba))
* `fcli ssc token`: Make output more consistent with SSC UI (fixes [#194](https://www.github.com/fortify-ps/fcli/issues/194)) ([35523cc](https://www.github.com/fortify-ps/fcli/commit/35523cc2066c289802d2dc4bda7f4c01cbcbe554))
* `fcli tool sc-client install`: Add support for latest (22.2.0) version (fixes [#179](https://www.github.com/fortify-ps/fcli/issues/179)) ([dac4b37](https://www.github.com/fortify-ps/fcli/commit/dac4b373571b11c81f48e9319dc889a911e22704))

## 1.0.0 (2022-11-29)


### Miscellaneous Chores

* release 1.0.0 ([d983f62](https://www.github.com/fortify-ps/fcli/commit/d983f62c01d38ca5cef8963f9ce98c7a2d19c0ab))
