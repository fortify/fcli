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
package com.fortify.cli.common.tool.definitions.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;

class ToolDefinitionsHelperTest {
    @Test
    void scopedStateDirOverrideIsNotCachedForLaterCalls(@TempDir Path tempDir) {
        var stateDir = tempDir.resolve("state").toAbsolutePath();
        Path scopedPath;
        try ( var frame = FcliExecutionContextHolder.pushNew();
              var env = frame.context().addEnvOverrides(Map.of("FCLI_STATE_DIR", stateDir.toString())) ) {
            scopedPath = ToolDefinitionsHelper.getDefinitionsStateDir();
        }
        assertEquals(stateDir.resolve("tool"), scopedPath);
        assertNotEquals(scopedPath, ToolDefinitionsHelper.getDefinitionsStateDir());
    }
}
