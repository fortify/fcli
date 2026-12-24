package com.fortify.cli.ftest.fod

import com.fortify.cli.ftest._common.Fcli
import com.fortify.cli.ftest._common.spec.FcliBaseSpec
import com.fortify.cli.ftest._common.spec.Prefix
import com.fortify.cli.ftest._common.spec.TestResource

import spock.lang.Shared

@Prefix("fod.action.ci")
class FoDCiActionSpec extends FcliBaseSpec {
    @Shared @TestResource("runtime/actions/fod-ci-setup-echo.yaml") String fodCiSetupActionPath

    def "FoD CI forwards generated release setup options"() {
        when:
            def result = Fcli.run("fod action run ci --progress=none", [
                FOD_RELEASE: "Sample App:Current Release",
                DO_SETUP: "true",
                SETUP_ACTION: fodCiSetupActionPath,
                SETUP_EXTRA_OPTS: "--on-unsigned=ignore --on-invalid-version=ignore",
                COPY_FROM_RELEASE: "Sample App:Previous Release",
                SAST_ASSESSMENT_TYPE: "Static Assessment",
                DO_AVIATOR_AUDIT: "true",
                DO_SCA_SCAN: "false",
                OVERRIDE_SAST_SETTINGS: "true",
                DO_SAST_SCAN: "false",
                DO_WAIT: "false"
            ])
        then:
            result.stdout.containsAll([
                "copy-from=Sample App:Previous Release",
                "assessment-type=Static Assessment",
                "use-aviator=true",
                "oss=false",
                "override-sast-settings=true"
            ])
    }

    def "FoD CI release setup option defaults can be overridden through SETUP_EXTRA_OPTS"() {
        when:
            def result = Fcli.run("fod action run ci --progress=none", [
                FOD_RELEASE: "Sample App:Current Release",
                DO_SETUP: "true",
                SETUP_ACTION: fodCiSetupActionPath,
                SETUP_EXTRA_OPTS: "--on-unsigned=ignore --on-invalid-version=ignore \"--copy-from=Other App:Other Release\"",
                COPY_FROM_RELEASE: "Sample App:Previous Release",
                SAST_ASSESSMENT_TYPE: "Static Assessment",
                DO_AVIATOR_AUDIT: "true",
                DO_SCA_SCAN: "false",
                OVERRIDE_SAST_SETTINGS: "true",
                DO_SAST_SCAN: "false",
                DO_WAIT: "false"
            ])
        then:
            result.stdout.contains("copy-from=Other App:Other Release")
            !result.stdout.contains("copy-from=Sample App:Previous Release")
    }
}
