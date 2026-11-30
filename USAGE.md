
<!-- START-INCLUDE:repo-usage.md -->

# Fortify CLI - Usage Instructions

Fortify CLI usage instructions and manual pages are available online at https://fortify.github.io/fcli. 
Offline versions of the documentation in HTML and man-page formats can be downloaded from the [Releases](https://github.com/fortify/fcli/releases) page.

## Aviator Stream Time-out

`fcli aviator ssc audit-sast` (and its deprecated `audit` alias), `audit-dast`, and
`correlate-sast-dast` accept `--aviator-timeout`. The default is `500m` (500 minutes).
Use fcli duration syntax such as `1h`, `2h30m`, or `1d`; values must be between
1 hour and 24 hours, both inclusive.

The option sets one overall Aviator stream deadline covering initialization,
processing, and retries. SSC download, FPR write-back, and upload are excluded.
On expiry, the command reports `TIMEOUT` and exits nonzero, preserving completed
partial results for write-back/upload where available. Unfinished work can be retried.

## Docker Images

Docker images for fcli are built and published in the separate [fortify/fcli-docker](https://github.com/fortify/fcli-docker) repository.

Published images are available at [Docker Hub: fortifydocker/fcli](https://hub.docker.com/r/fortifydocker/fcli).

For more information about available Docker images and usage instructions, see the [fcli-docker repository](https://github.com/fortify/fcli-docker).

<!-- END-INCLUDE:repo-usage.md -->


---

*[This document was auto-generated from USAGE.template.md; do not edit by hand](https://github.com/fortify/shared-doc-resources/blob/main/USAGE.md)*
