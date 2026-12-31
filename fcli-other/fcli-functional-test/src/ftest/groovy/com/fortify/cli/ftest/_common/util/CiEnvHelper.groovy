package com.fortify.cli.ftest._common.util

import groovy.transform.CompileStatic

/**
 * Helper for building fcli environments that simulate a specific CI system. All CI-related
 * environment variables known by fcli are blanked, so CI detection isn't affected by the CI
 * system on which the functional tests themselves are running.
 */
@CompileStatic
final class CiEnvHelper {
    @Lazy
    private static final Map<String,String> CI_ENV_BLANKS = buildBlankCiEnv()

    private CiEnvHelper() {}

    /**
     * Returns a new map that blanks all CI-related environment variables known by fcli,
     * overlaid with the given environment variables.
     */
    static Map<String,String> withBlankCiEnv(Map<String,String> env) {
        def result = new LinkedHashMap<String,String>(CI_ENV_BLANKS)
        env.each { k, v -> result.put(k, v == null ? "" : v.toString()) }
        return result
    }

    private static Map<String,String> buildBlankCiEnv() {
        def result = new LinkedHashMap<String,String>()
        fetchAllCiEnvVarNames().each { result.put(it.toString(), "") }
        return Collections.unmodifiableMap(result)
    }

    private static Collection<?> fetchAllCiEnvVarNames() {
        try {
            def helperClass = Class.forName("com.fortify.cli.common.ci.CiEnvironmentTestHelper")
            def result = helperClass.getMethod("getAllCiEnvironmentVariableNames").invoke(null)
            if (result instanceof Collection) {
                return (Collection<?>)result
            }
        } catch (ClassNotFoundException ignored) {
            // Continue with empty fallback if helper not accessible on classpath
        }
        return Collections.emptyList()
    }
}
