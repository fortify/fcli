package com.fortify.cli.ftest.ci

import org.opentest4j.TestAbortedException

import com.fortify.cli.ftest._common.FixedAppNames
import com.fortify.cli.ftest._common.KnownFlakyExtension
import com.fortify.cli.ftest._common.spec.Prefix
import com.fortify.cli.ftest.ci._common.AbstractCiSpec

import spock.lang.IgnoreIf
import spock.lang.Requires
import spock.lang.Shared
import spock.lang.Stepwise

/**
 * Runs the full, default FoD SAST workflow through the generic 'ci' action. Only specific,
 * identifiable transient FoD conditions during SAST_SCAN or SAST_WAIT (scan wait time-out,
 * another scan already in progress on the fixed release, or HTTP 5xx/429 responses) are
 * considered known-flaky; these are reported as known-flaky failures and abort all features
 * in this spec. Any other failures, including other SAST_SCAN/SAST_WAIT failures and FoD
 * reporting the scan as failed, are reported as regular test failures. The scan isn't
 * retried, as each run includes a full FoD scan that may take a long time.
 */
@Prefix("ci.fod") @Stepwise
@IgnoreIf({ !sys["ft.fcli"] || sys["ft.fcli"] == "build" })
@Requires({ sys["ft.run"] })
class FoDCiSpec extends AbstractCiSpec {
    private static final List<String> FLAKY_STEPS = ["SAST_SCAN", "SAST_WAIT"]
    // Step reasons only state that the nested fcli command returned a non-zero exit code, so
    // transient causes are identified from the fcli output written by the failed command.
    private static final List<String> TRANSIENT_OUTPUT_PATTERNS = [
        /another scan is already in progress/,
        /Time-out exceeded/,
        /Reason: HTTP (5\d\d|429)\b/,
    ]
    @Shared String knownFlakyFailure

    def setup() {
        if (knownFlakyFailure) { throw new TestAbortedException(knownFlakyFailure) }
    }

    @Override
    protected String module() { "fod" }

    @Override
    protected Map<String,String> moduleEnv() {
        return [
            FOD_URL: prop("url"),
            FOD_TENANT: prop("tenant"),
            FOD_USER: prop("user"),
            FOD_PASSWORD: prop("password"),
            // FoD session login doesn't allow both user and client credentials
            FOD_CLIENT_ID: hasUserCredentials() ? "" : prop("client-id"),
            FOD_CLIENT_SECRET: hasUserCredentials() ? "" : prop("client-secret"),
            FOD_RELEASE: FixedAppNames.FOD_CI_REL,
        ]
    }

    @Override
    protected boolean hasRequiredProperties() {
        return prop("url") && (hasUserCredentials() || (prop("client-id") && prop("client-secret")))
    }

    private boolean hasUserCredentials() {
        return prop("tenant") && prop("user") && prop("password")
    }

    def "run"() {
        when:
            def result = runCi()
            abortOnFlakyScanFailure()
            def policyStatus = stepStatuses().CHECK_POLICY?.status
        then:
            jobSummaryFile.toFile().isFile()
            failedSteps()==[:]
            policyStatus in ["SUCCESS", "FAILED"]
            policyStatus=="SUCCESS" ? result.exitCode==0 : result.exitCode!=0
    }

    def "steps"() {
        when:
            def statuses = stepStatuses().collectEntries { k, v -> [k, v.status] }
            def expectedSuccess = ["SETUP", "PACKAGE_ACTION", "SAST_SCAN", "SAST_WAIT", "RELEASE_SUMMARY", "PR_COMMENT", "SAST_EXPORT"]
        then:
            statuses.subMap(expectedSuccess) == expectedSuccess.collectEntries { [it, "SUCCESS"] }
            statuses.AVIATOR_REMEDIATIONS=="SKIPPED"
            packageFile.toFile().isFile()
    }

    def "sarif"() {
        when:
            def sarif = sarif()
            def uris = sarif.runs[0].results*.locations*.getAt(0)*.physicalLocation*.artifactLocation*.uri
        then:
            sarif.version=="2.1.0"
            sarif.runs[0].tool.driver.name=="Fortify on Demand"
            uris.size()>0
            uris.every { it.endsWith("EightBall.java") }
    }

    def "summary"() {
        when:
            def stdout = stdoutText()
        then:
            stdout.contains("# Fcli CI Pipeline Summary")
            stdout.contains("# Fcli Security Policy Status")
            stdout.contains(FixedAppNames.FOD_CI_REL.split(":")[0])
    }

    private void abortOnFlakyScanFailure() {
        def failed = failedSteps()
        if (failed && failed.keySet().every { it in FLAKY_STEPS } && hasTransientFailureOutput()) {
            def details = failed.collect { k, v -> "${k}: ${v}" }.join("; ")
            knownFlakyFailure = "Known-flaky FoD scan failure in ${specificationContext.currentSpec.name}: ${details}".toString()
            KnownFlakyExtension.FAILURES.add(knownFlakyFailure)
            throw new TestAbortedException(knownFlakyFailure)
        }
    }

    private boolean hasTransientFailureOutput() {
        def output = (ciResult.stdout+ciResult.stderr).join("\n")
        return TRANSIENT_OUTPUT_PATTERNS.any { output =~ it }
    }
}
