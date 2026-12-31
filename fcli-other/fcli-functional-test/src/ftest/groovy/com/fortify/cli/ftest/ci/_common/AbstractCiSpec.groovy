package com.fortify.cli.ftest.ci._common

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.ZipInputStream

import com.fasterxml.jackson.databind.ObjectMapper
import com.fortify.cli.ftest._common.Fcli
import com.fortify.cli.ftest._common.Fcli.FcliResult
import com.fortify.cli.ftest._common.Input
import com.fortify.cli.ftest._common.spec.FcliBaseSpec
import com.fortify.cli.ftest._common.spec.TempDir
import com.fortify.cli.ftest._common.spec.TestResource
import com.fortify.cli.ftest._common.util.CiEnvHelper

import spock.lang.Shared

/**
 * Base class for specs that run the full, default SAST workflow through the generic
 * top-level 'ci' action, which automatically selects the FoD or SSC variant based on
 * the FOD_URL/SSC_URL environment variables. The fcli invocation simulates a GitHub
 * pull request environment, with all GitHub-related steps (github-sast-report and
 * github-pr-comment) running in dry-run mode, such that nothing gets posted to GitHub.
 * Similar to fortify/github-action, fcli is run with a dedicated fcli data directory that
 * also serves as the working directory, such that all fcli state, tool installations and
 * output files like package.zip and ScanCentral logs end up in that directory. As FoD and
 * SSC CI specs run in separate CI jobs, they can share the same temporary directory.
 *
 * The 'ci' action logs in to FoD/SSC itself, based on the credential environment variables
 * that these specs derive from the ft.fod.* or ft.ssc.* system properties, so no pre-existing
 * fcli session is required. These specs only run if explicitly selected through ft.run, and
 * fail if the required credentials aren't available.
 *
 * As fcli needs to run in a different working directory, these specs require an external
 * fcli executable and are ignored in reflective (build) mode. To run them locally, build
 * the native binary or fcli.jar and the functional test jar, and run for example:
 * java -jar fcli-ftest.jar -Dft.fcli=/path/to/fcli -Dft.run=ci.ssc -Dft.ssc.url=... -Dft.ssc.user=...
 *   -Dft.ssc.password=... -Dft.ssc.client-auth-token=...
 */
abstract class AbstractCiSpec extends FcliBaseSpec {
    @Shared @TempDir("ci") String ciTempDir
    @Shared @TestResource("runtime/ci/EightBall-src.zip") String sourceZip
    @Shared Path sourceDir
    @Shared Path dataDir
    @Shared Path jobSummaryFile
    @Shared Path sarifFile
    @Shared Path packageFile
    @Shared FcliResult ciResult

    /** Module name (fod or ssc), used for system property lookups */
    protected abstract String module()

    /** Module-specific environment variables, like product URL, credentials and release */
    protected abstract Map<String,String> moduleEnv()

    /** Whether all system properties required for running the 'ci' action are available */
    protected abstract boolean hasRequiredProperties()

    def setupSpec() {
        if (!hasRequiredProperties()) {
            throw new IllegalStateException("No or incomplete ${module().toUpperCase()} URL/credentials provided "
                + "through ${Input.addPropertyPrefix(module())}.* system properties")
        }
    }

    protected String prop(String suffix) {
        return System.getProperty(Input.addPropertyPrefix(module())+"."+suffix) ?: ""
    }

    protected FcliResult runCi() {
        def tempDir = Path.of(ciTempDir)
        sourceDir = tempDir.resolve("src")
        dataDir = tempDir.resolve("fortify-data")
        jobSummaryFile = tempDir.resolve("job-summary.md")
        sarifFile = tempDir.resolve("gh-fortify-sast.sarif")
        packageFile = dataDir.resolve("package.zip")
        Files.createDirectories(sourceDir)
        Files.createDirectories(dataDir)
        unzip(Path.of(sourceZip), sourceDir)
        ciResult = Fcli.run("action run ci", ciEnv(), dataDir, {})
        return ciResult
    }

    private Map<String,String> ciEnv() {
        Map<String,String> env = [
            // Simulate GitHub pull request; GitHub API URL points to an unused local port as a
            // safety net, in case anything tries to call the GitHub API despite dry-run options
            GITHUB_REPOSITORY: "fortify/fcli-ftest",
            GITHUB_REF: "refs/pull/1/merge",
            GITHUB_REF_NAME: "1/merge",
            GITHUB_HEAD_REF: "feature/fcli-ftest",
            GITHUB_BASE_REF: "main",
            GITHUB_SHA: "0123456789abcdef0123456789abcdef01234567",
            GITHUB_WORKSPACE: sourceDir.toString(),
            GITHUB_STEP_SUMMARY: jobSummaryFile.toString(),
            GITHUB_TOKEN: "dummy-token",
            GITHUB_API_URL: "http://127.0.0.1:1",
            // Product-independent ci action configuration
            FORTIFY_DATA_DIR: dataDir.toString(),
            SOURCE_DIR: sourceDir.toString(),
            DO_CHECK_POLICY: "true",
            DO_PR_COMMENT: "true",
            PR_COMMENT_EXTRA_OPTS: "--dryrun=true",
            SAST_EXPORT_EXTRA_OPTS: "--publish=true --dryrun=true --file=${sarifFile}".toString(),
            // Clear product-specific configuration; relevant entries are set through moduleEnv()
            FOD_URL: "", FOD_TENANT: "", FOD_USER: "", FOD_PASSWORD: "", FOD_CLIENT_ID: "", FOD_CLIENT_SECRET: "",
            FOD_RELEASE: "",
            SSC_URL: "", SSC_USER: "", SSC_PASSWORD: "", SSC_TOKEN: "", SC_SAST_TOKEN: "", SSC_APPVERSION: "",
        ]
        env.putAll(moduleEnv())
        return CiEnvHelper.withBlankCiEnv(env)
    }

    /**
     * Parse the step status table from the job summary file, returning a map with step
     * names as keys, and [status: ..., reason: ...] maps as values.
     */
    protected Map<String,Map<String,String>> stepStatuses() {
        def result = new LinkedHashMap<String,Map<String,String>>()
        if (!Files.isRegularFile(jobSummaryFile)) { return result }
        Files.readAllLines(jobSummaryFile)
            .findAll { it.startsWith("|") }
            .collect { line -> line.split(/\|/).drop(1).collect { it.trim() } }
            .findAll { cells -> cells.size()>=2 && cells[0] ==~ /[A-Z][A-Z0-9_]+/ }
            .each { cells -> result[cells[0]] = [status: cells[1], reason: cells.size()>2 ? cells[2] : ""] }
        return result
    }

    /**
     * Failed steps other than CHECK_POLICY, for which a FAILED status is a regular outcome
     * if the scan results don't satisfy the security policy.
     */
    protected Map<String,String> failedSteps() {
        return stepStatuses()
            .findAll { k, v -> k!="CHECK_POLICY" && v.status=="FAILED" }
            .collectEntries { k, v -> [k, v.reason] }
    }

    protected Map sarif() {
        return new ObjectMapper().readValue(sarifFile.toFile(), Map)
    }

    protected String stdoutText() {
        return ciResult.stdout.join("\n")
    }

    private static void unzip(Path zip, Path targetDir) {
        def target = targetDir.toAbsolutePath().normalize()
        new ZipInputStream(Files.newInputStream(zip)).withCloseable { zis ->
            def entry
            while ((entry = zis.nextEntry) != null) {
                def out = target.resolve(entry.name).normalize()
                if (!out.startsWith(target)) {
                    throw new IllegalStateException("Zip entry outside target directory: "+entry.name)
                }
                if (entry.directory) {
                    Files.createDirectories(out)
                } else {
                    Files.createDirectories(out.parent)
                    Files.copy(zis, out, StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
    }
}
