package com.fortify.cli.ftest._common

/**
 * Fixed FoD application/release and SSC application version names used by functional
 * tests that need to reuse the same application across test runs, for example to avoid
 * excessive application creation or to allow for subsequent scans on the same release.
 * Each test spec uses a separate application to avoid scans from one spec being queued
 * behind scans from another spec.
 */
final class FixedAppNames {
    static final String FOD_SCAN_SAST_REL = "fcli-ftest-fod-scan:sast"
    static final String FOD_SCAN_MAST_REL = "fcli-ftest-fod-scan:mast"
    static final String FOD_CI_REL = "fcli-ftest-fod-ci:sast"
    static final String SSC_CI_APPVERSION = "fcli-ftest-ssc-ci:sast"

    private FixedAppNames() {}
}
