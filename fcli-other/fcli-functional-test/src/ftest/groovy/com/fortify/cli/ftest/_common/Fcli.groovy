package com.fortify.cli.ftest._common;

import java.nio.file.Path

import org.spockframework.runtime.IStandardStreamsListener
import org.spockframework.runtime.StandardStreamsCapturer

import com.fortify.cli.ftest._common.util.WorkDirHelper

import groovy.transform.CompileStatic
import groovy.transform.Immutable

@CompileStatic
public class Fcli {
    private static Path fcliDataDir
    private static IRunner runner
    private static Set<String> stringsToMask = []
    // Central definition of system properties that must be passed to any fcli invocation
    private static final Map<String,String> FCLI_SYSTEM_PROPERTIES = Map.of(
        "fcli.no-terminal", "true", // Allow unlimited table width
        "fcli.env.FCLI_DEFAULT_STYLE", "no-fast-output" // Disable fast output style for tests
    )
    // Pre-built list of -D arguments as plain java.lang.String instances (avoid GString for static type checking)
    // Package-accessible for RPCServerHelper which builds subprocess commands independently
    static final List<String> FCLI_SYSTEM_PROPERTY_ARGS = FCLI_SYSTEM_PROPERTIES
        .collect { k,v -> ("-D"+k+"="+v) as String } as List<String>
    
    static void initialize(Path fortifyDataDir) {
        System.setProperty("picocli.ansi", "false")
        System.setProperty("fcli.env.FORTIFY_DATA_DIR", fortifyDataDir.toString())
        println("Using fcli data directory "+fortifyDataDir)
        runner = createRunner()
    }
    
    /**
     * This method runs fcli with the arguments provided and returns an FcliResult
     * instance representing fcli execution result. By default, this method will
     * throw an exception if fcli returned a non-zero exit code, or if there was
     * any output on stderr. If needed, callers can provide a custom validator 
     * closure as the second argument to override this behavior.
     * @param args Arguments to pass to fcli
     * @param validate Optional closure to override validation of the fcli execution
     *        result; by default, an exception will be thrown if fcli execution was
     *        unsuccessful.
     * @return FcliResult describing fcli execution result
     */
    static FcliResult run(
        List<String> args,
        FcliResultValidator validator = {it.expectSuccess()}) 
    {
        def result = _run(args, [:])
        validator.validate(result)
        return result
    }
    
    /**
     * This method runs fcli with the arguments provided and environment variables,
     * returning an FcliResult instance representing fcli execution result. Environment
     * variables are set before execution and cleared/restored afterward. For 
     * ReflectiveRunner, environment variables are set as fcli.env.* system properties;
     * for ExternalRunner, they are passed as environment variables to the child process.
     * By default, this method will throw an exception if fcli returned a non-zero exit 
     * code, or if there was any output on stderr. If needed, callers can provide a 
     * custom validator closure as the third argument to override this behavior.
     * @param args Arguments to pass to fcli
     * @param env Map of environment variables to set for this fcli invocation
     * @param validate Optional closure to override validation of the fcli execution
     *        result; by default, an exception will be thrown if fcli execution was
     *        unsuccessful.
     * @return FcliResult describing fcli execution result
     */
    static FcliResult run(
        List<String> args,
        Map<String,String> env,
        FcliResultValidator validator = {it.expectSuccess()}) 
    {
        def result = _run(args, env)
        validator.validate(result)
        return result
    }
    
    /**
     * This method runs fcli with the arguments provided and returns an FcliResult
     * instance representing fcli execution result. The given arguments string should
     * contain the individual fcli arguments separated by spaces. To keep a space
     * inside an individual argument, it can be escaped with a backslash. By default, 
     * this method will throw an exception if fcli returned a non-zero exit code, or 
     * if there was any output on stderr. If needed, callers can provide a custom 
     * validator closure as the second argument to override this behavior.
     * @param argsString Arguments to pass to fcli
     * @param validate Optional closure to override validation of the fcli execution
     *        result; by default, an exception will be thrown if fcli execution was
     *        unsuccessful.
     * @return FcliResult describing fcli execution result
     */
    static FcliResult run(
        String argsString,
        FcliResultValidator validator = {it.expectSuccess()})
    {
        return run(toArgsList(argsString), validator)
    }
    
    /**
     * This method runs fcli with the arguments provided and environment variables,
     * returning an FcliResult instance representing fcli execution result. The given 
     * arguments string should contain the individual fcli arguments separated by spaces. 
     * To keep a space inside an individual argument, it can be escaped with a backslash.
     * Environment variables are set before execution and cleared/restored afterward. 
     * For ReflectiveRunner, environment variables are set as fcli.env.* system properties;
     * for ExternalRunner, they are passed as environment variables to the child process.
     * By default, this method will throw an exception if fcli returned a non-zero exit 
     * code, or if there was any output on stderr. If needed, callers can provide a 
     * custom validator closure as the third argument to override this behavior.
     * @param argsString Arguments to pass to fcli
     * @param env Map of environment variables to set for this fcli invocation
     * @param validate Optional closure to override validation of the fcli execution
     *        result; by default, an exception will be thrown if fcli execution was
     *        unsuccessful.
     * @return FcliResult describing fcli execution result
     */
    static FcliResult run(
        String argsString,
        Map<String,String> env,
        FcliResultValidator validator = {it.expectSuccess()})
    {
        return run(toArgsList(argsString), env, validator)
    }
    
    /**
     * Same as {@link #run(String, Map, FcliResultValidator)}, but running fcli in the given working
     * directory, for example to have files that fcli writes relative to the current working directory
     * (like package.zip and ScanCentral log files) end up in that directory. This is only supported
     * when running an external fcli executable; in reflective mode, the working directory can't be
     * changed and fcli will run in the current working directory of the test JVM.
     */
    static FcliResult run(
        String argsString,
        Map<String,String> env,
        Path workDir,
        FcliResultValidator validator = {it.expectSuccess()})
    {
        def result = _run(toArgsList(argsString), env, workDir)
        validator.validate(result)
        return result
    }
    
    private static final List<String> toArgsList(String argsString) {
        argsString.replace("\\ ", "KEEPSPACE")
            .split(" ")
            .collect { it.replace("KEEPSPACE", " ") }
    }
    
    /**
     * This method runs fcli with the arguments provided and returns an FcliResult
     * instance representing fcli execution result. This method throws an exception 
     * if there was an error trying to execute fcli, for example if the configured
     * fcli executable cannot be found. Being private, this method can only be
     * invoked by the run-methods above, essentially requiring callers to
     * provide a validation closure.
     * @param args Arguments to pass to fcli
     * @param env Map of environment variables to set for this fcli invocation
     * @return FcliResult describing fcli execution result
     */
    private static final FcliResult _run(List<String> args, Map<String,String> env, Path workDir = null) {
        if ( !runner ) {
            throw new IllegalStateException("Runner not initialized")
        }
        println "==> fcli "+args.collect({mask(it)}).join(" ")
        new FcliOutputCapturer().start().withCloseable {
            int exitCode = runner.run(args, env, workDir)
            return new FcliResult(exitCode, it.stdout, it.stderr)
        }
    }
    
    private static final String mask(String input) {
        if ( stringsToMask && stringsToMask.size()>0 ) {
            stringsToMask.each { input = input==null ? "" : input.replace(it, "*****")}
        }
        return input
    }
    
    static void close() {
        if ( runner ) { 
            runner.close()
        }
    }
    
    /**
     * Returns true if fcli is run in reflective (build) mode, false for external (jar/native) mode.
     */
    static boolean isReflective() {
        String fcli = Input.FcliCommand.get()
        return !fcli || fcli == "build"
    }
    
    /**
     * Builds the full external command for invoking fcli with the given server args.
     * The returned list starts with the executable, followed by system property args,
     * any jar-specific args, and finally the provided server args.
     * Only valid when not in reflective mode.
     */
    static List<String> buildExternalCommand(List<String> serverArgs) {
        String fcli = Input.FcliCommand.get()
        // Resolve relative paths, as fcli may be run in a different working directory
        if ( new File(fcli).isFile() ) { fcli = new File(fcli).absolutePath }
        String java = Input.JavaCommand.get() ?: "java"
        def cmd = [] as List<String>
        if ( fcli.endsWith(".jar") ) {
            cmd.add(java)
            cmd.addAll(FCLI_SYSTEM_PROPERTY_ARGS)
            cmd.add("-jar")
            cmd.add(fcli)
        } else {
            cmd.add(fcli)
            cmd.addAll(FCLI_SYSTEM_PROPERTY_ARGS)
        }
        cmd.addAll(serverArgs)
        return cmd
    }
    
    private static IRunner createRunner() {
        if ( isReflective() ) {
            return new ReflectiveRunner()
        } else {
            return new ExternalRunner(buildExternalCommand([]))
        }
    }
    
    @Immutable
    static class FcliResult {
        int exitCode;
        List<String> stdout;
        List<String> stderr;
        final boolean isZeroExitCode() {
            exitCode==0
        }
        final boolean isNonZeroExitCode() {
            exitCode!=0
        }
        final boolean isUnexpectedStderrOutput() {
            zeroExitCode && stderr!=null && stderr.size()>0
        }
        final boolean isSuccess() {
            zeroExitCode && !unexpectedStderrOutput
        }
        final FcliResult expectSuccess(boolean expectedSuccess=true, String msg="") {
            if ( expectedSuccess!=success ) {
                def pfx = msg.isBlank() ? "" : (msg+":\n   ")
                if ( success ) {
                    throw new UnexpectedFcliResultException(pfx+"Fcli unexpectedly terminated successfully", this)
                } else {
                    throw new UnexpectedFcliResultException(pfx+"Fcli unexpectedly terminated unsuccessfully\n   "
                        +stderr.join("\n   "), this)
                }
            }
            return this
        }
        final FcliResult expectZeroExitCode() {
            if ( nonZeroExitCode ) {
                throw new UnexpectedFcliResultException("Fcli unexpectedly terminated unsuccessfully\n   "
                    +stderr.join("\n   "), this)
            }
            return this
        }
    }
    
    public static class UnexpectedFcliResultException extends RuntimeException {
        final FcliResult result;
        public UnexpectedFcliResultException(String msg, FcliResult result) {
            super(msg);
            this.result = result;
        }
    }
    
    @CompileStatic
    static interface FcliResultValidator {
        void validate(FcliResult result);
    }
    
    private static interface IRunner extends AutoCloseable {
        int run(List<String> args, Map<String,String> env, Path workDir);
    }
    
    @Immutable
    private static class ExternalRunner implements IRunner {
        List fcliCmd
        
        @Override
        int run(List<String> args, Map<String,String> env, Path workDir) {
            def fullCmd = fcliCmd+args
            def proc = fullCmd.execute(buildEnvArray(env), workDir?.toFile())
            // TODO This is the only method that works for properly
            //      getting all process output, however potentially
            //      this could wait indefinitely, for example if
            //      the process is waiting for input. So, we should
            //      implement some time-out mechanism. 
            proc.waitForProcessOutput(System.out, System.err)
            return proc.exitValue()
        }
        
        private List<String> buildEnvArray(Map<String,String> additionalEnv) {
            def envMap = new LinkedHashMap<String,String>(System.getenv())
            if (additionalEnv) {
                additionalEnv.each { k, v -> envMap.put(k, v == null ? "" : v.toString()) }
            }
            return envMap.collect { k, v -> "${k}=${v}" as String }
        }
        
        @Override
        void close() {}
    }
    
    // We need to use reflection for instantiating/invoking DefaultFortifyCLIRunner,
    // as this class (and IFortifyCLIRunner interface) is not available if the
    // ftest.fcli property points to an external fcli executable
    private static class ReflectiveRunner implements IRunner {
        private Class<?> runnerClass;
        // Apply system properties once when ReflectiveRunner class is loaded
        static {
            FCLI_SYSTEM_PROPERTIES.each { k,v -> System.setProperty(k, v) }
        }
        
        @Override
        int run(List<String> args, Map<String,String> env, Path workDir) {
            if ( workDir!=null ) {
                println "WARN: Ignoring working directory ${workDir}, not supported in reflective mode"
            }
            if ( runnerClass==null ) {
                runnerClass = Class.forName("com.fortify.cli.app.runner.DefaultFortifyCLIRunner")
            }
            
            // Set environment variables as fcli.env.* system properties
            Map<String,String> savedProps = [:]
            if (env) {
                env.each { k, v ->
                    String propName = "fcli.env.${k}"
                    savedProps[propName] = System.getProperty(propName)
                    System.setProperty(propName, v == null ? "" : v.toString())
                }
            }
            
            try {
                // Static run(String... args) method; need to convert List<String> to Object[] and invoke reflectively
                def method = runnerClass.getMethod("run", String[].class)
                String[] a = args as String[]
                return (int)method.invoke(null, (Object)a)
            } finally {
                // Restore original system properties
                savedProps.each { propName, originalValue ->
                    if (originalValue == null) {
                        System.clearProperty(propName)
                    } else {
                        System.setProperty(propName, originalValue)
                    }
                }
            }
        }
        
        @Override
        void close() {
            // No-op; DefaultFortifyCLIRunner no longer requires explicit close
        }
    }
    
    private static class FcliOutputCapturer implements IStandardStreamsListener, Closeable, AutoCloseable {
        @Lazy private static final StandardStreamsCapturer capturer = createCapturer();
        private StringBuffer stdoutBuffer = null;
        private StringBuffer stderrBuffer = null;

        @Override
        void standardOut(String message) {
            stdoutBuffer.append(message)
        }

        @Override
        void standardErr(String message) {
            stderrBuffer.append(message)
        }
        
        List<String> getStdout() {
            return getLines(stdoutBuffer)
        }
        
        List<String> getStderr() {
            return getLines(stderrBuffer)
        }

        private List<String> getLines(StringBuffer sb) {
            return sb.isBlank()
                ? Collections.emptyList()
                : sb.toString().split("(\\r\\n|\\n|\\r)").toList()
        }
        
        private static final StandardStreamsCapturer createCapturer() {
            def capturer = new StandardStreamsCapturer()
            capturer.start()
            return capturer
        }

        FcliOutputCapturer start() {
            this.stdoutBuffer = new StringBuffer()
            this.stderrBuffer = new StringBuffer()
            capturer.addStandardStreamsListener(this);
            return this;
        }
        void close() {
            capturer.removeStandardStreamsListener(this);
        }
    }
}