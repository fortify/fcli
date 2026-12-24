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

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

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
            assertEquals("value", EnvHelper.env("FCLI_FTEST_MIXED_CASE"));
        }
    }

    @Test
    void nestedMixedCaseUnsetRemovesInheritedVariableFromSubprocessEnv() {
        var processEnv = new HashMap<>(Map.of("FCLI_FTEST_NESTED", "inherited"));
        try ( var frame = FcliExecutionContextHolder.pushNew();
              var outer = frame.context().addEnvOverrides(Map.of("Fcli_Ftest_Nested", "outer"));
              var inner = frame.context().addEnvOverrides(Collections.singletonMap("FCLI_FTEST_NESTED", null)) ) {
            assertEquals(null, EnvHelper.env("FCLI_FTEST_NESTED"));
            EnvHelper.applyEnvOverrides(processEnv, frame.context().getEnvOverrides(), false);
        }
        assertEquals(Map.of(), processEnv);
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
