package com.fortify.cli.ftest.core

import com.fortify.cli.ftest._common.Fcli
import com.fortify.cli.ftest._common.spec.FcliBaseSpec
import com.fortify.cli.ftest._common.spec.Prefix
import com.fortify.cli.ftest._common.spec.TestResource

import spock.lang.Shared

@Prefix("core.action.functions")
class ActionFunctionsSpec extends FcliBaseSpec {
    @Shared @TestResource("runtime/actions/functions.yaml") String functionsActionPath
    @Shared @TestResource("runtime/actions/run-fcli-shared-state-parent.yaml") String runFcliSharedStateParentActionPath
    @Shared @TestResource("runtime/actions/run-fcli-shared-state-child.yaml") String runFcliSharedStateChildActionPath
    @Shared @TestResource("runtime/actions/run-fcli-builder-cmd.yaml") String runFcliBuilderCmdActionPath
    @Shared @TestResource("runtime/actions/run-fcli-on-fail.yaml") String runFcliOnFailActionPath
    @Shared @TestResource("runtime/actions/run-fcli-on-fail-throw.yaml") String runFcliOnFailThrowActionPath
    @Shared @TestResource("runtime/actions/run-fcli-full-cmd-delimiter.yaml") String runFcliFullCmdDelimiterActionPath
    @Shared @TestResource("runtime/actions/fod-ci-setup-echo.yaml") String fodCiSetupActionPath
    
    def "fn-call-spel"() {
        when:
            def result = Fcli.run("action run ${functionsActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore --mode fn-call-spel")
        then:
            verifyAll(result.stdout) {
                it.any { it.contains("Hello, World!") }
            }
    }
    
    def "fn-call-streaming-spel"() {
        when:
            def result = Fcli.run("action run ${functionsActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore --mode fn-call-streaming-spel")
        then:
            // Verify yield/process pairs are interleaved, proving lazy streaming
            def lines = result.stdout.findAll { it.startsWith("Yield:") || it.startsWith("Process:") }
            lines.size() == 6
            lines[0] == "Yield: 10"
            lines[1] == "Process: 10"
            lines[2] == "Yield: 20"
            lines[3] == "Process: 20"
            lines[4] == "Yield: 30"
            lines[5] == "Process: 30"
    }
    def "fn-call-composed"() {
        when:
            def result = Fcli.run("action run ${functionsActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore --mode fn-call-composed")
        then:
            verifyAll(result.stdout) {
                it.any { it.contains("Hello, Test!") && it.contains("Sum=30") }
            }
    }

    def "fn-call-internal"() {
        when:
            def result = Fcli.run("action run ${functionsActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore --mode fn-call-internal")
        then:
            verifyAll(result.stdout) {
                it.any { it.contains("internal-value") }
            }
    }

    def "run.fcli reuses parent action state"() {
        when:
            def result = Fcli.run([
                "action", "run", runFcliSharedStateParentActionPath,
                "--progress=none",
                "--on-unsigned=ignore",
                "--on-invalid-version=ignore",
                "--child-action-path", runFcliSharedStateChildActionPath
            ])
        then:
            verifyAll(result.stdout) {
                it.any { it.contains("before=red") }
                it.any { it.contains("after=blue") }
            }
    }

    def "run.fcli command builder passes option values as single unparsed argument"() {
        given:
            def value = "x\" --output=json --to-file=injected.txt \"y"
        when:
            def result = Fcli.run([
                "action", "run", runFcliBuilderCmdActionPath,
                "--progress=none",
                "--on-unsigned=ignore",
                "--on-invalid-version=ignore",
                "--value", value
            ])
        then:
            verifyAll(result.stdout) {
                it.any { it.contains("exitCode=2") }
                it.any { it.contains("cannot convert '"+value+"'") }
            }
            !new File("injected.txt").exists()
    }

    def "run.fcli runs throwing on.fail handler only once on argument parse errors"() {
        when:
            def result = Fcli.run("action run ${runFcliOnFailThrowActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore",
                {it.expectSuccess(false)})
        then:
            result.stdout.findAll { it.contains("onFail=") }.size() == 1
    }

    def "run.fcli full command may contain end-of-options delimiter and variable references"() {
        when:
            def result = Fcli.run("action run ${runFcliFullCmdDelimiterActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore", [
                DEBRICKED_WAIT_EXTRA_OPTS: "\"--output=expr=id:{id}\""
            ])
        then:
            result.stdout.any { it.contains("waited=id:5") }
    }

    def "run.fcli runs on.fail steps if command can't be resolved"() {
        when:
            def result = Fcli.run("action run ${runFcliOnFailActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore")
        then:
            verifyAll(result.stdout) {
                it.any { it.contains("onFail=FAILED, true") }
                it.any { it.contains("after=true") }
            }
    }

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
