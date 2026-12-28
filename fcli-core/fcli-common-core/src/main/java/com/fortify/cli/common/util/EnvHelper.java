/*
 * Copyright 2021-2026 Open Text.
 *
 * The only warranties for products and services of Open Text
 * and its affiliates and licensors ("Open Text") are as may
 * be set forth in the express warranty statements accompanying
 * such products and services. Nothing herein should be construed
 * as constituting an additional warranty. Open Text shall not be
 * liable for technical or editorial errors or omissions contained
 * herein. The information contained herein is subject to change
 * without notice.
 */
package com.fortify.cli.common.util;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

import org.apache.commons.lang3.StringUtils;

import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.exception.FcliBugException;
import com.fortify.cli.common.exception.FcliSimpleException;

public final class EnvHelper {
    private static final String PFX = "FCLI";
    // Windows environment variable names are case-insensitive
    private static final boolean CASE_INSENSITIVE_PROCESS_ENV = PlatformHelper.isWindows();
    private EnvHelper() {}
    
    public static final String getUserHome() {
        return envOrDefault(PFX+"_USER_HOME", ()->System.getProperty("user.home"));
    }
    
    public static final void checkSecondaryWithoutPrimary(String secondaryEnvName, String primaryEnvName) {
        if ( env(primaryEnvName)==null && env(secondaryEnvName)!=null ) {
            throw new FcliSimpleException("Environment variable "+secondaryEnvName+" requires "+primaryEnvName+" to be set as well");
        }
    }
    
    public static final void checkBothOrNone(String envName1, String envName2) {
        checkSecondaryWithoutPrimary(envName1, envName2);
        checkSecondaryWithoutPrimary(envName2, envName1);
    }
    
    public static final void checkExclusive(String envName1, String envName2) {
        if ( env(envName1)!=null && env(envName2)!=null ) {
            throw new FcliSimpleException("Only one of "+envName1+" and "+envName2+" environment variables may be configured");
        }
    }
    
    public static final String envNameWithOrWithoutProductEnvId(String productEnvId, String suffix) {
        String envNameWithProductName = envName(productEnvId, suffix);
        String envValueWithProductName = env(envNameWithProductName);
        String envNameWithoutProductName = envName(null, suffix);
        String envValueWithoutProductName = env(envNameWithoutProductName);
        boolean hasEnvValueWithProductName = StringUtils.isNotBlank(envValueWithProductName);
        boolean hasEnvValueWithoutProductName = StringUtils.isNotBlank(envValueWithoutProductName);
        return hasEnvValueWithProductName || !hasEnvValueWithoutProductName
                ? envNameWithProductName
                : envNameWithoutProductName;
    }
    
    public static final String envName(String productEnvId, String suffix) {
        return StringUtils.isBlank(productEnvId)
                ? String.format("%s_%s", PFX, suffix)
                : String.format("%s_%s_%s", PFX, productEnvId, suffix);
    }
    
    public static final String envOrDefault(String name, Supplier<String> defaultSupplier) {
        var value = env(name);
        return StringUtils.isNotBlank(value) ? value : defaultSupplier.get();    
    }
    
    public static final String envOrDefault(String name, String defaultValue) {
        return envOrDefault(name, ()->defaultValue);    
    }
    
    public static final String requiredEnv(String name, String message) {
        return envOrDefault(name, ()->{throw new FcliSimpleException(message);});
    }
    
    public static final String requiredEnv(String name) {
        return requiredEnv(name, String.format("Required environment variable %s not defined", name));
    }
    
    /**
     * Get the value of the environment variable with the given name.
     * This method allows environment variables to be overridden through
     * system properties named 'fcli.env.VAR_NAME', which is mainly 
     * useful for unit/functional testing, but may also be useful for
     * other purposes. This method intentionally ignores the scoped
     * environment variable overrides of the current execution context;
     * see {@link #scopedEnv(String)}.
     */
    public static final String env(String name) {
        return System.getProperty(envSystemPropertyName(name), System.getenv(name));
    }

    /**
     * Get the value of the environment variable with the given name, taking into account the
     * scoped environment variable overrides of the current execution context, as defined through
     * {@code run.fcli::env}, before falling back to {@link #env(String)}.
     * Scoped overrides intentionally only apply to:
     * <ul>
     *   <li>the {@code #env(...)} SpEL function, in any expression evaluated while overrides are
     *       active (action expressions, but also {@code --query} or {@code --output expr=...}
     *       expressions of commands run through {@code run.fcli}), other action functions that read
     *       environment variables, and action env customization like {@code <envPrefix>_EXTRA_OPTS};</li>
     *   <li>{@code env:} option value sources (see {@link #scopedProcessEnv(String)});</li>
     *   <li>tools run through {@code fcli tool ... run}, including Java executable selection,
     *       with the subprocess environment updated through {@link #applyEnvOverrides(Map)}.</li>
     * </ul>
     * All other lookups, like {@code FCLI_DEFAULT_*} option defaults and process-wide fcli
     * configuration and state (data directories, trust store, proxy or CI system settings),
     * must use {@link #env(String)}.
     */
    public static final String scopedEnv(String name) {
        var overrides = currentEnvOverrides();
        if ( overrides.containsKey(name) ) { return overrides.get(name); }
        return env(name);
    }

    /**
     * Like {@link #scopedEnv(String)}, but falling back to the process environment only, ignoring
     * {@code fcli.env.*} system properties. Used where fcli has always read the process environment
     * directly, like {@code env:} option value sources.
     */
    public static final String scopedProcessEnv(String name) {
        var overrides = currentEnvOverrides();
        if ( overrides.containsKey(name) ) { return overrides.get(name); }
        return System.getenv(name);
    }

    /** Like {@link #envOrDefault(String, String)}, but using {@link #scopedEnv(String)}. */
    public static final String scopedEnvOrDefault(String name, String defaultValue) {
        var value = scopedEnv(name);
        return StringUtils.isNotBlank(value) ? value : defaultValue;
    }

    /**
     * Apply the environment variable overrides of the current execution context to the given
     * subprocess environment, removing any environment variables that have been overridden
     * with a {@code null} value.
     */
    public static final void applyEnvOverrides(Map<String, String> processEnv) {
        applyEnvOverrides(processEnv, currentEnvOverrides(), CASE_INSENSITIVE_PROCESS_ENV);
    }

    static final void applyEnvOverrides(Map<String, String> processEnv, Map<String, String> overrides, boolean caseInsensitive) {
        overrides.forEach((name, value)->{
            // Windows matches env var names case-insensitively, but the subprocess environment map
            // is case-sensitive, so remove all case variants, like 'Path' when overriding 'PATH'.
            // Other platforms are case-sensitive, so for example 'http_proxy' and 'HTTP_PROXY'
            // are distinct variables, and we use the exact name as specified in the override.
            if ( caseInsensitive ) {
                processEnv.keySet().removeIf(name::equalsIgnoreCase);
            } else {
                processEnv.remove(name);
            }
            if ( value!=null ) { processEnv.put(name, value); }
        });
    }

    /**
     * Create a new, empty map for holding environment variable overrides. As fcli only uses
     * upper-case environment variable names, override names are matched case-insensitively
     * on all platforms; the original case is preserved when applying overrides to subprocess
     * environments.
     */
    public static final Map<String, String> newEnvVarMap() {
        return new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    }

    private static final Map<String, String> currentEnvOverrides() {
        var ctx = FcliExecutionContextHolder.tryCurrentContext();
        return ctx==null ? Map.of() : ctx.getEnvOverrides();
    }

    /** 
     * Get the first non-blank value from the given environment variable names. 
     * If no non-blank value is found, {@code null} is returned. 
     */
    public static final String env(String... names) {
        if ( names==null || names.length==0 ) {
            throw new FcliBugException("At least one environment variable name must be specified");
        }
        for (String name : names) {
            var value = env(name);
            if (StringUtils.isNotBlank(value)) {
                return value;
            }
        }
        return null;
    }

    /**
     * Similar to {@link #env(String...)}, but allows for multiple arrays of environment
     * variable names to be specified.
     */
    public static final String env(String[]... namesArrays) {
        for (String[] names : namesArrays) {
            var value = env(names);
            if (StringUtils.isNotBlank(value)) {
                return value;
            }
        }
        return null;
    }

    public static String envSystemPropertyName(String envName) {
        return "fcli.env."+envName;
    }

    public static final Boolean asBoolean(String s) {
        return "true".equalsIgnoreCase(s) || "1".equals(s);
    }

    public static final char[] asCharArray(String s) {
        return s==null ? null : s.toCharArray();
    }

    public static final Integer asInteger(String s) {
        return s==null ? null : Integer.parseInt(s);
    }
}
