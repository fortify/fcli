package com.fortify.cli.ftest.ci

import com.fortify.cli.ftest._common.FixedAppNames
import com.fortify.cli.ftest._common.spec.Prefix
import com.fortify.cli.ftest.ci._common.AbstractCiSpec

import spock.lang.IgnoreIf
import spock.lang.Requires
import spock.lang.Stepwise

/**
 * Runs the full, default SSC / ScanCentral SAST workflow through the generic 'ci' action.
 */
@Prefix("ci.ssc") @Stepwise
@IgnoreIf({ !sys["ft.fcli"] || sys["ft.fcli"] == "build" })
@Requires({ sys["ft.run"] })
class SSCCiSpec extends AbstractCiSpec {
    @Override
    protected String module() { "ssc" }

    @Override
    protected Map<String,String> moduleEnv() {
        return [
            SSC_URL: prop("url"),
            SSC_USER: prop("user"),
            SSC_PASSWORD: prop("password"),
            // SSC session login doesn't allow both user credentials and token
            SSC_TOKEN: hasUserCredentials() ? "" : prop("token"),
            SC_SAST_TOKEN: prop("client-auth-token"),
            SSC_APPVERSION: FixedAppNames.SSC_CI_APPVERSION,
            // Only used if the application version doesn't exist yet
            SETUP_EXTRA_OPTS: '"--issue-template=Prioritized High Risk Issue Template"',
        ]
    }

    @Override
    protected boolean hasRequiredProperties() {
        // ScanCentral SAST client-auth-token is required for submitting the scan
        return prop("url") && (hasUserCredentials() || prop("token")) && prop("client-auth-token")
    }

    private boolean hasUserCredentials() {
        return prop("user") && prop("password")
    }

    def "run"() {
        when:
            def result = runCi()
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
            def expectedSuccess = ["SETUP", "PACKAGE_ACTION", "SAST_SCAN", "SAST_WAIT", "APPVERSION_SUMMARY", "PR_COMMENT", "SAST_EXPORT"]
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
            sarif.runs[0].tool.driver.name=="Fortify SCA"
            uris.size()>0
            uris.every { it.endsWith("EightBall.java") }
    }

    def "summary"() {
        when:
            def stdout = stdoutText()
        then:
            stdout.contains("# Fcli CI Pipeline Summary")
            stdout.contains("# Fcli Security Policy Status")
            stdout.contains(FixedAppNames.SSC_CI_APPVERSION.split(":")[0])
    }
}
