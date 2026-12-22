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
package com.fortify.cli.ai_assist.extensions.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

class AiAssistExtensionsStateHelperTest {
    @Test
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void installationsStateUsesConfiguredDirectory(@TempDir Path tempDir) throws Exception {
        var dataDir = tempDir.resolve("data");
        var stateDir = tempDir.resolve("custom-state");
        var stateFile = stateDir.resolve(Path.of("ai-assist", "extensions", "installations.json"));
        var legacyFile = dataDir.resolve("state").resolve(stateDir.relativize(stateFile));
        var dataProperty = "fcli.env.FCLI_DATA_DIR";
        var stateProperty = "fcli.env.FCLI_STATE_DIR";
        var previousDataDir = System.setProperty(dataProperty, dataDir.toString());
        var previousStateDir = System.setProperty(stateProperty, stateDir.toString());
        try {
            AiAssistExtensionsStateHelper.saveInstallationsState(Map.of(), List.of());
            assertTrue(Files.isRegularFile(stateFile));
            assertFalse(Files.exists(legacyFile));

            var targets = Map.of("skills", "extensions");
            Files.writeString(stateFile, """
                {"assistants":{"example":{"targets":{"skills":"extensions"}}}}
                """);
            var installation = AiAssistExtensionsStateHelper.loadInstallationsState().getAssistants().get("example");
            assertEquals(targets, installation.getTargets());

            AiAssistExtensionsStateHelper.clearInstallationsState(Set.of());
            assertFalse(Files.exists(stateFile));
        } finally {
            restoreProperty(stateProperty, previousStateDir);
            restoreProperty(dataProperty, previousDataDir);
        }
    }

    private static void restoreProperty(String name, String previousValue) {
        if (previousValue == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, previousValue);
        }
    }
}
