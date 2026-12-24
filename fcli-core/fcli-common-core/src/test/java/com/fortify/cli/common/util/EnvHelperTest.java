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

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

public class EnvHelperTest {
    @Test
    void caseInsensitiveOverridesReplaceAndRemoveAllCaseVariants() {
        var processEnv = new HashMap<>(Map.of("Path", "inherited", "Temp", "inherited", "Other", "x"));
        var overrides = EnvHelper.newEnvVarMap(true);
        overrides.put("PATH", "override");
        overrides.put("TEMP", null);
        EnvHelper.applyEnvOverrides(processEnv, overrides, true);
        assertEquals(Map.of("PATH", "override", "Other", "x"), processEnv);
    }

    @Test
    void caseInsensitiveEnvVarMapMergesCaseVariants() {
        var map = EnvHelper.newEnvVarMap(true);
        map.put("Path", "outer");
        map.putAll(Map.of("PATH", "inner"));
        assertEquals(1, map.size());
        assertEquals("inner", map.get("path"));
    }

    @Test
    void caseSensitiveOverridesOnlyAffectExactName() {
        var processEnv = new HashMap<>(Map.of("Path", "inherited", "Temp", "inherited"));
        var overrides = EnvHelper.newEnvVarMap(false);
        overrides.put("PATH", "override");
        overrides.put("TEMP", null);
        EnvHelper.applyEnvOverrides(processEnv, overrides, false);
        assertEquals(Map.of("Path", "inherited", "PATH", "override", "Temp", "inherited"), processEnv);
    }
}
