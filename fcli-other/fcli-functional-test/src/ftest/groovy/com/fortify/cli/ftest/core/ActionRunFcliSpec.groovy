package com.fortify.cli.ftest.core

import com.fortify.cli.ftest._common.Fcli
import com.fortify.cli.ftest._common.spec.FcliBaseSpec
import com.fortify.cli.ftest._common.spec.Prefix
import com.fortify.cli.ftest._common.spec.TestResource

import spock.lang.Shared

@Prefix("core.action.run-fcli")
class ActionRunFcliSpec extends FcliBaseSpec {
    @Shared @TestResource("runtime/actions/run-fcli-shared-state-parent.yaml") String runFcliSharedStateParentActionPath
    @Shared @TestResource("runtime/actions/run-fcli-shared-state-child.yaml") String runFcliSharedStateChildActionPath
    @Shared @TestResource("runtime/actions/run-fcli-builder-cmd.yaml") String runFcliBuilderCmdActionPath
    @Shared @TestResource("runtime/actions/run-fcli-legacy-cmd.yaml") String runFcliLegacyCmdActionPath
    @Shared @TestResource("runtime/actions/run-fcli-on-fail.yaml") String runFcliOnFailActionPath
    @Shared @TestResource("runtime/actions/run-fcli-on-fail-throw.yaml") String runFcliOnFailThrowActionPath
    @Shared @TestResource("runtime/actions/run-fcli-env-parent.yaml") String runFcliEnvParentActionPath
    @Shared @TestResource("runtime/actions/run-fcli-env-masking.yaml") String runFcliEnvMaskingActionPath
    @Shared @TestResource("runtime/actions/run-fcli-env-child.yaml") String runFcliEnvChildActionPath
    @Shared @TestResource("runtime/actions/run-fcli-env-extra-opts.yaml") String runFcliEnvExtraOptsActionPath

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
            // Keep quotes out of the Windows subprocess command line so this tests the nested command builder.
            def value = 'sample "quoted value" --help'
        when:
            def result = Fcli.run([
                "action", "run", runFcliBuilderCmdActionPath,
                "--progress=none",
                "--on-unsigned=ignore",
                "--on-invalid-version=ignore"
            ], [FTEST_BUILDER_QUERY: value])
        then:
            verifyAll(result.stdout) {
                it.any { it.contains("exitCode=2") }
                it.any { it.contains("cannot convert '"+value+"'") }
            }
    }

    def "run.fcli still supports legacy command strings"() {
        given:
            def argsFile = File.createTempFile("ftest-legacy-cmd", ".txt")
            argsFile.deleteOnExit()
        when:
            def result = Fcli.run("action run ${runFcliLegacyCmdActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore --args-file ${argsFile.absolutePath}", [
                LEGACY_LIST_EXTRA_OPTS: "--output=expr=list={id}\\n"
            ])
        then:
            result.stdout.containsAll(["var=2", "list=0", "list=1", "list=3", "file=1"])
            !result.stdout.contains("list=2")
    }

    def "run.fcli runs throwing on.fail handler only once on argument parse errors"() {
        when:
            def result = Fcli.run("action run ${runFcliOnFailThrowActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore",
                {it.expectSuccess(false)})
        then:
            result.stdout.findAll { it.contains("onFail=") }.size() == 1
    }

    def "run.fcli env overrides apply to the expected steps"() {
        when:
            def result = Fcli.run("action run ${runFcliEnvParentActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore --child-action-path ${runFcliEnvChildActionPath}", [
                FTEST_RUN_FCLI_ENV_SET: "fromProcess",
                FTEST_RUN_FCLI_ENV_REMOVE: "fromProcess"
            ])
        then:
            result.stdout.containsAll([
                "child=overridden,unset",
                "onSuccess=fromProcess",
                "forEach=fromProcess",
                "child=fromFunction1,unset",
                "child=fromFunction2,unset",
                "after=fromProcess,fromProcess"
            ])
    }

    def "env override values are masked if configured in mask.env-vars"() {
        when:
            def result = Fcli.run("action run ${runFcliEnvMaskingActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore --child-action-path ${runFcliEnvChildActionPath}", [
                FTEST_RUN_FCLI_ENV_SET: "FromProcess123",
                FTEST_RUN_FCLI_ENV_REMOVE: "fromProcess"
            ])
        then:
            verifyAll(result) {
                stdout.any { it.contains("start=<REDACTED MASKED ENV (ENV_VAR)>") }
                stdout.any { it.contains("child=<REDACTED MASKED ENV (ENV_VAR)>,fromProcess") }
                !(stdout + stderr).any { it.contains("FromProcess123") || it.contains("RunFcliOverride789") }
            }
    }

    def "env override values are masked in debug log file"() {
        given:
            def logFile = java.nio.file.Files.createTempFile("fcli-env-masking", ".log")
        when:
            def result = Fcli.run("action run ${runFcliEnvMaskingActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore --child-action-path ${runFcliEnvChildActionPath} --log-level=DEBUG --log-file=${logFile}", [
                FTEST_RUN_FCLI_ENV_SET: "FromProcess123",
                FTEST_RUN_FCLI_ENV_REMOVE: "fromProcess"
            ])
            def log = java.nio.file.Files.readString(logFile)
        then:
            log.contains("FTEST_RUN_FCLI_ENV_SET: <REDACTED>")
            !log.contains("FromProcess123")
            !log.contains("RunFcliOverride789")
        cleanup:
            java.nio.file.Files.deleteIfExists(logFile)
    }

    def "run.fcli env overrides apply to command env customization and query expressions"() {
        when:
            def result = Fcli.run("action run ${runFcliEnvExtraOptsActionPath} --progress=none --on-unsigned=ignore --on-invalid-version=ignore", [
                FTEST_ENV_OPTS_EXTRA_OPTS: "--output=expr=process={id}\\n",
                FTEST_ENV_OPTS_MARKER: "fromProcess"
            ])
        then:
            result.stdout.containsAll(["replaced=0", "query=0", "invalidOnFail=fromProcess"])
            !result.stdout.any { it.contains("process=") }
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
}
