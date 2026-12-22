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
package com.fortify.cli.common.variable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.util.EnvHelper;

class FcliVariableHelperTest {
    private static final Map<String,String> DIR_ENV_NAMES = Map.of(
            "FCLI_DATA_DIR", "data", "FCLI_STATE_DIR", "state", "FCLI_CONFIG_DIR", "config");
    private final Map<String,String> previousValues = new HashMap<>();
    @TempDir Path tempDir;

    // Override all fcli directories, so tests never touch real fcli state even if FCLI_STATE_DIR/FCLI_CONFIG_DIR are set
    @BeforeEach
    void setUp() {
        DIR_ENV_NAMES.forEach((name, dir)->{
            var property = EnvHelper.envSystemPropertyName(name);
            previousValues.put(property, System.getProperty(property));
            System.setProperty(property, tempDir.resolve(dir).toString());
        });
    }

    @AfterEach
    void tearDown() {
        previousValues.forEach((property, value)->{
            if ( value==null ) { System.clearProperty(property); } else { System.setProperty(property, value); }
        });
    }

    @Test
    @DisplayName("Invalid variable names are rejected for read, exists and delete without touching other directories")
    void testInvalidVariableNamesRejected() throws Exception {
        var outsideDir = Files.createDirectories(FcliVariableHelper.getVariablesPath().getParent().resolve("outside"));
        for ( var name : new String[] {"../outside", "a/b", ".."} ) {
            assertThrows(FcliSimpleException.class, ()->FcliVariableHelper.getVariableDescriptor(name, true));
            assertThrows(FcliSimpleException.class, ()->FcliVariableHelper.getVariableDescriptor(name, false));
            assertThrows(FcliSimpleException.class, ()->FcliVariableHelper.getVariableContents(name, true));
            assertThrows(FcliSimpleException.class, ()->FcliVariableHelper.exists(name));
            assertThrows(FcliSimpleException.class, ()->FcliVariableHelper.delete(name));
        }
        assertTrue(Files.isDirectory(outsideDir));
    }

    @Test
    @DisplayName("Valid variables can be saved, read and deleted")
    void testVariableRoundTrip() {
        var contents = JsonNodeFactory.instance.objectNode().put("key", "value");
        FcliVariableHelper.save("my_var1", "key", contents, true, false);
        assertTrue(FcliVariableHelper.exists("my_var1"));
        assertEquals(contents, FcliVariableHelper.getVariableContents("my_var1", true));
        FcliVariableHelper.delete("my_var1");
        assertFalse(FcliVariableHelper.exists("my_var1"));
    }

    @Test
    @DisplayName("Listing variables skips stray directories with invalid variable names")
    void testListingSkipsInvalidNames() throws Exception {
        var contents = JsonNodeFactory.instance.objectNode().put("key", "value");
        FcliVariableHelper.save("valid_var", "key", contents, true, false);
        Files.createDirectories(FcliVariableHelper.getVariablesPath().resolve("foo-bar"));
        assertEquals(List.of("valid_var"), FcliVariableHelper.variableNames());
        assertEquals(1, FcliVariableHelper.listDescriptors().size());
    }
}
