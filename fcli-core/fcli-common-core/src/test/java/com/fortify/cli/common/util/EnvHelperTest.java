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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;

public class EnvHelperTest {
    @Test
    void windowsOverridesReplaceAndRemoveAllCaseVariants() {
        var processEnv = new HashMap<>(Map.of("Path", "inherited", "Temp", "inherited", "Other", "x"));
        var overrides = EnvHelper.newEnvVarMap();
        overrides.put("PATH", "override");
        overrides.put("TEMP", null);
        EnvHelper.applyEnvOverrides(processEnv, overrides, true);
        assertEquals(Map.of("PATH", "override", "Other", "x"), processEnv);
    }

    @Test
    void envMatchesOverrideNamesCaseInsensitively() {
        try ( var frame = FcliExecutionContextHolder.pushNew();
              var env = frame.context().addEnvOverrides(Map.of("Fcli_Ftest_Mixed_Case", "value")) ) {
            assertEquals("value", EnvHelper.scopedEnv("FCLI_FTEST_MIXED_CASE"));
        }
    }

    @Test
    void scopedProcessEnvIgnoresSystemPropertiesButHonorsOverrides() {
        var name = "FCLI_FTEST_PROCESS_ONLY";
        var inheritedName = System.getenv().keySet().iterator().next();
        System.setProperty(EnvHelper.envSystemPropertyName(name), "property");
        try {
            assertNull(EnvHelper.scopedProcessEnv(name));
            assertEquals(System.getenv(inheritedName), EnvHelper.scopedProcessEnv(inheritedName));
            var overrides = new HashMap<String, String>();
            overrides.put(name, "scoped");
            overrides.put(inheritedName, null);
            try ( var frame = FcliExecutionContextHolder.pushNew();
                  var env = frame.context().addEnvOverrides(overrides) ) {
                assertEquals("scoped", EnvHelper.scopedProcessEnv(name));
                assertNull(EnvHelper.scopedProcessEnv(inheritedName));
            }
        } finally {
            System.clearProperty(EnvHelper.envSystemPropertyName(name));
        }
    }

    @Test
    void envIgnoresScopedOverrides() {
        var name = "FCLI_FTEST_UNSCOPED";
        System.setProperty(EnvHelper.envSystemPropertyName(name), "process");
        try ( var frame = FcliExecutionContextHolder.pushNew();
              var env = frame.context().addEnvOverrides(Map.of(name, "scoped")) ) {
            assertEquals("process", EnvHelper.env(name));
            assertEquals("scoped", EnvHelper.scopedEnv(name));
        } finally {
            System.clearProperty(EnvHelper.envSystemPropertyName(name));
        }
    }

    @Test
    void nestedMixedCaseUnsetRemovesInheritedVariableFromSubprocess() throws Exception {
        assumeFalse(PlatformHelper.isWindows(), "Requires a POSIX shell");
        var pb = new ProcessBuilder("sh", "-c", "echo \"${FCLI_FTEST_NESTED-unset}|${Fcli_Ftest_Nested-unset}\"");
        pb.redirectErrorStream(true);
        // Simulate an inherited variable, as we can't modify the JVM's own environment
        pb.environment().put("FCLI_FTEST_NESTED", "inherited");
        try ( var frame = FcliExecutionContextHolder.pushNew();
              var outer = frame.context().addEnvOverrides(Map.of("Fcli_Ftest_Nested", "outer"));
              var inner = frame.context().addEnvOverrides(Collections.singletonMap("FCLI_FTEST_NESTED", null)) ) {
            assertEquals(null, EnvHelper.scopedEnv("FCLI_FTEST_NESTED"));
            EnvHelper.applyEnvOverrides(pb.environment());
        }
        var process = pb.start();
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        assertTrue(process.waitFor(10, TimeUnit.SECONDS));
        assertEquals("unset|unset", output);
    }

    @Test
    void envVarMapMergesCaseVariants() {
        var map = EnvHelper.newEnvVarMap();
        map.put("Path", "outer");
        map.putAll(Map.of("PATH", "inner"));
        assertEquals(1, map.size());
        assertEquals("inner", map.get("path"));
    }

    @Test
    void nonWindowsOverridesOnlyAffectExactName() {
        var processEnv = new HashMap<>(Map.of("Path", "inherited", "Temp", "inherited"));
        var overrides = EnvHelper.newEnvVarMap();
        overrides.put("PATH", "override");
        overrides.put("TEMP", null);
        EnvHelper.applyEnvOverrides(processEnv, overrides, false);
        assertEquals(Map.of("Path", "inherited", "PATH", "override", "Temp", "inherited"), processEnv);
    }
}
