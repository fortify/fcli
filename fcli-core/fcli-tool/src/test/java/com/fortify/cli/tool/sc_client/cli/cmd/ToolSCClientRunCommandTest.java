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
package com.fortify.cli.tool.sc_client.cli.cmd;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.util.PlatformHelper;
import com.fortify.cli.tool._common.helper.ToolInstallationDescriptor;

public class ToolSCClientRunCommandTest {
    private static final String CONFIGURED_JAVA_HOME_PROPERTY = "fcli.env.SC_CLIENT_JAVA_HOME";
    @TempDir Path tempDir;
    private ToolInstallationDescriptor descriptor;

    @BeforeEach
    void setup() throws Exception {
        var installPath = tempDir.resolve("install");
        var coreLib = Files.createDirectories(installPath.resolve("Core/lib"));
        Files.createFile(coreLib.resolve("scancentral-launcher-test.jar"));
        descriptor = new ToolInstallationDescriptor(installPath, installPath.resolve("bin"), null);
        System.setProperty(CONFIGURED_JAVA_HOME_PROPERTY, createJavaHome("configured").toString());
    }

    @AfterEach
    void cleanup() {
        System.clearProperty(CONFIGURED_JAVA_HOME_PROPERTY);
    }

    @Test
    void scopedEnvOverrideSelectsJavaHome() throws Exception {
        var overrideJavaHome = createJavaHome("override");
        assertEquals(javaCmd(overrideJavaHome), getJavaCommand(Map.of("SC_CLIENT_JAVA_HOME", overrideJavaHome.toString())));
    }

    @Test
    void scopedEnvUnsetIgnoresConfiguredJavaHome() throws Exception {
        var fallbackJavaHome = createJavaHome("fallback");
        var overrides = new HashMap<String, String>();
        overrides.put("SC_CLIENT_JAVA_HOME", null);
        overrides.put("SCANCENTRAL_JAVA_HOME", fallbackJavaHome.toString());
        assertEquals(javaCmd(fallbackJavaHome), getJavaCommand(overrides));
    }

    private String getJavaCommand(Map<String, String> overrides) {
        try ( var frame = FcliExecutionContextHolder.pushNew();
              var scope = frame.context().addEnvOverrides(overrides) ) {
            return new ToolSCClientRunCommand().getJavaBaseCommand(descriptor).get(0);
        }
    }

    private Path createJavaHome(String name) throws Exception {
        var javaHome = tempDir.resolve(name);
        var javaCmd = Path.of(javaCmd(javaHome));
        Files.createDirectories(javaCmd.getParent());
        Files.createFile(javaCmd);
        return javaHome;
    }

    private static String javaCmd(Path javaHome) {
        return javaHome.resolve("bin").resolve(PlatformHelper.isWindows() ? "java.exe" : "java").toString();
    }
}
