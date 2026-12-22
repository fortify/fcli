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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fortify.cli.common.exception.FcliBugException;

class FcliDataHelperTest {
    private static final String[] ENV_NAMES = {"FCLI_DATA_DIR", "FCLI_STATE_DIR", "FCLI_CONFIG_DIR"};
    private final Map<String,String> previousValues = new HashMap<>();
    @TempDir Path tempDir;
    private Path dataDir;

    // State/config dirs default to subdirectories of the temp data dir, ignoring any real FCLI_STATE_DIR/FCLI_CONFIG_DIR
    @BeforeEach
    void setUp() {
        Stream.of(ENV_NAMES).map(EnvHelper::envSystemPropertyName)
            .forEach(property->previousValues.put(property, System.getProperty(property)));
        dataDir = tempDir.resolve("data");
        setEnv("FCLI_DATA_DIR", dataDir);
        setEnv("FCLI_STATE_DIR", dataDir.resolve("state"));
        setEnv("FCLI_CONFIG_DIR", dataDir.resolve("config"));
    }

    @AfterEach
    void tearDown() {
        previousValues.forEach((property, value)->{
            if ( value==null ) { System.clearProperty(property); } else { System.setProperty(property, value); }
        });
    }

    private static void setEnv(String name, Path value) {
        System.setProperty(EnvHelper.envSystemPropertyName(name), value.toString());
    }

    @Test
    @DisplayName("Relative paths are resolved against the data directory")
    void testRelativePathResolvesAgainstDataDir() {
        assertEquals(dataDir.resolve("a/b"), FcliDataHelper.resolveFcliHomePath(Path.of("a/b")));
        assertEquals(dataDir.resolve("b"), FcliDataHelper.resolveFcliHomePath(Path.of("a/../b")));
    }

    @Test
    @DisplayName("Relative paths escaping the data directory are rejected")
    void testRelativePathTraversalRejected() {
        assertThrows(FcliBugException.class, ()->FcliDataHelper.resolveFcliHomePath(Path.of("../x")));
        assertThrows(FcliBugException.class, ()->FcliDataHelper.resolveFcliHomePath(Path.of("a/../../x")));
    }

    @Test
    @DisplayName("Absolute paths are accepted within the data directory and rejected outside all roots")
    void testAbsolutePaths() {
        assertEquals(dataDir.resolve("state/x"), FcliDataHelper.resolveFcliHomePath(dataDir.resolve("state/x")));
        assertThrows(FcliBugException.class, ()->FcliDataHelper.resolveFcliHomePath(tempDir.resolve("other")));
        assertThrows(FcliBugException.class, ()->FcliDataHelper.resolveFcliHomePath(dataDir.resolve("state/../../x")));
    }

    @Test
    @DisplayName("State and config directories outside the data directory are accepted")
    void testCustomStateAndConfigDirs() {
        var stateDir = tempDir.resolve("custom-state");
        var configDir = tempDir.resolve("custom-config");
        setEnv("FCLI_STATE_DIR", stateDir);
        setEnv("FCLI_CONFIG_DIR", configDir);
        assertEquals(stateDir.resolve("a/b"), FcliDataHelper.resolveFcliHomePath(stateDir.resolve("a/b")));
        assertEquals(configDir.resolve("a/b"), FcliDataHelper.resolveFcliHomePath(configDir.resolve("a/b")));
        assertThrows(FcliBugException.class, ()->FcliDataHelper.resolveFcliHomePath(stateDir.resolve("../x")));
        assertThrows(FcliBugException.class, ()->FcliDataHelper.resolveFcliHomePath(configDir.resolve("../x")));
    }

    @Test
    @DisplayName("Sibling directories sharing a name prefix with an allowed root are rejected")
    void testSiblingWithSharedPrefixRejected() {
        var stateDir = tempDir.resolve("state");
        setEnv("FCLI_STATE_DIR", stateDir);
        assertThrows(FcliBugException.class, ()->FcliDataHelper.resolveFcliHomePath(tempDir.resolve("state-other/x")));
    }

    @Test
    @DisplayName("Files can be saved, read and deleted in state and config directories outside the data directory")
    void testRoundTripOutsideDataDir() {
        var stateDir = tempDir.resolve("custom-state");
        var configDir = tempDir.resolve("custom-config");
        setEnv("FCLI_STATE_DIR", stateDir);
        setEnv("FCLI_CONFIG_DIR", configDir);
        for ( var path : new Path[] {FcliDataHelper.getFcliStatePath().resolve("s/file.txt"),
                FcliDataHelper.getFcliConfigPath().resolve("c/file.txt")} ) {
            FcliDataHelper.saveFile(path, "contents", true);
            assertTrue(FcliDataHelper.exists(path));
            assertEquals("contents", FcliDataHelper.readFile(path, true));
            FcliDataHelper.deleteFile(path, true);
            assertFalse(FcliDataHelper.exists(path));
        }
        assertFalse(Path.of(dataDir.toString(), "s").toFile().exists());
    }
}
