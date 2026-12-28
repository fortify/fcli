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
package com.fortify.cli.tool._common.cli.cmd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.util.PlatformHelper;
import com.fortify.cli.tool._common.helper.Tool;
import com.fortify.cli.tool._common.helper.ToolInstallationDescriptor;

public class AbstractToolRunCommandTest {
    @Test
    void scopedEnvOverridesTakePrecedenceOverToolSetup() {
        var cmd = new AbstractToolRunCommand() {
            @Override protected Tool getTool() { return null; }
            @Override protected void updateProcessBuilder(ProcessBuilder pb) {
                pb.environment().put("FCLI_TEST_TOOL_OVERRIDE", "fromTool");
                pb.environment().put("FCLI_TEST_TOOL_UNSET", "fromTool");
                pb.environment().put("FCLI_TEST_TOOL_ONLY", "fromTool");
            }
        };
        var overrides = new HashMap<String, String>();
        overrides.put("FCLI_TEST_TOOL_OVERRIDE", "fromOverride");
        overrides.put("FCLI_TEST_TOOL_UNSET", null);
        try ( var frame = FcliExecutionContextHolder.pushNew();
              var scope = frame.context().addEnvOverrides(overrides) ) {
            var pb = new ProcessBuilder();
            cmd.configureProcessEnvironment(pb);
            var env = pb.environment();
            assertEquals("fromOverride", env.get("FCLI_TEST_TOOL_OVERRIDE"));
            assertFalse(env.containsKey("FCLI_TEST_TOOL_UNSET"));
            assertEquals("fromTool", env.get("FCLI_TEST_TOOL_ONLY"));
        }
    }

    @Test
    void scopedEnvOverrideSelectsJavaExecutable(@TempDir Path tempDir) throws Exception {
        var javaHome = tempDir.resolve("java-home");
        var javaCmd = javaHome.resolve("bin").resolve(PlatformHelper.isWindows() ? "java.exe" : "java");
        Files.createDirectories(javaCmd.getParent());
        Files.createFile(javaCmd);
        var cmd = new AbstractToolRunShellOrJavaCommand() {
            @Override protected Tool getTool() { return null; }
            @Override protected List<String> getJavaHomeEnvVarNames() { return List.of("FCLI_TEST_TOOL_JAVA_HOME"); }
            @Override protected List<String> getBaseCommand(ToolInstallationDescriptor descriptor) { return null; }
            @Override protected String getJar(ToolInstallationDescriptor descriptor) { return "tool.jar"; }
        };
        var descriptor = new ToolInstallationDescriptor(tempDir.resolve("install"), null, null);
        try ( var frame = FcliExecutionContextHolder.pushNew();
              var scope = frame.context().addEnvOverrides(Map.of("FCLI_TEST_TOOL_JAVA_HOME", javaHome.toString())) ) {
            assertEquals(javaCmd.toString(), cmd.getJavaBaseCommand(descriptor).get(0));
        }
    }
}
