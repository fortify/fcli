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
package com.fortify.cli.common.action.runner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.expression.spel.SpelEvaluationException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.json.JsonHelper;
import com.fortify.cli.common.spel.IConfigurableSpelEvaluator;
import com.fortify.cli.common.spel.SpelEvaluator;
import com.fortify.cli.common.spel.SpelHelper;
import com.fortify.cli.common.variable.FcliVariableHelper;

class ActionVariableSpelFunctionTest {
    private static final String DATA_DIR_PROPERTY = "fcli.env.FCLI_DATA_DIR";
    private static final String STATE_DIR_PROPERTY = "fcli.env.FCLI_STATE_DIR";
    private static final String VARIABLE_NAME = "typed";

    @TempDir Path tempDir;
    private String previousDataDir;
    private String previousStateDir;
    private JsonNode contents;
    private IConfigurableSpelEvaluator evaluator;

    @BeforeEach
    void setUp() throws Exception {
        previousDataDir = System.getProperty(DATA_DIR_PROPERTY);
        previousStateDir = System.getProperty(STATE_DIR_PROPERTY);
        System.setProperty(DATA_DIR_PROPERTY, tempDir.toString());
        System.setProperty(STATE_DIR_PROPERTY, tempDir.resolve("state").toString());
        FcliExecutionContextHolder.pushNew();
        evaluator = SpelEvaluator.JSON_GENERIC.copy();
        contents = JsonHelper.getObjectMapper().readTree("""
                {
                  "nested": {
                    "number": 42,
                    "boolean": true,
                    "object": {"key": "value"},
                    "array": [1, "two"],
                    "default": "default-value"
                  }
                }
                """);
        FcliVariableHelper.save(VARIABLE_NAME, "nested.default", contents, true, false);
        FcliVariableHelper.save("noDefault", null, contents, true, false);
    }

    @AfterEach
    void tearDown() {
        FcliExecutionContextHolder.pop();
        if (previousDataDir==null) { System.clearProperty(DATA_DIR_PROPERTY); }
        else { System.setProperty(DATA_DIR_PROPERTY, previousDataDir); }
        if (previousStateDir==null) { System.clearProperty(STATE_DIR_PROPERTY); }
        else { System.setProperty(STATE_DIR_PROPERTY, previousStateDir); }
    }

    private Object eval(String expression) {
        return evaluator.evaluate(expression, JsonHelper.getObjectMapper().createObjectNode(), Object.class);
    }

    private String evalTemplate(String template) {
        return evaluator.evaluate(SpelHelper.parseTemplateExpression(template), JsonHelper.getObjectMapper().createObjectNode(), String.class);
    }

    @Test
    void returnsWholeJsonAndTypedNestedValues() {
        assertEquals(contents, eval("#var('typed')"));
        assertEquals(42, eval("#var('typed::nested.number')"));
        assertEquals(Boolean.TRUE, eval("#var('typed::nested.boolean')"));
        assertTrue(((JsonNode)eval("#var('typed::nested.object')")).isObject());
        assertTrue(((JsonNode)eval("#var('typed::nested.array')")).isArray());
        assertEquals("default-value", eval("#var('typed::')"));
    }

    @Test
    void scalarPropertiesBehaveAsPlainValuesInTemplatesAndComparisons() {
        assertEquals("--x=default-value", evalTemplate("--x=${#var('typed::')}"));
        assertEquals(Boolean.TRUE, eval("#var('typed::nested.default')=='default-value'"));
        assertEquals(Boolean.TRUE, eval("#var('typed::nested.number')>40"));
    }

    @Test
    void missingVariablePropertyAndDefaultAreStrictOrOptional() {
        assertThrows(FcliSimpleException.class, () -> eval("#var('absent')"));
        assertNull(eval("#var('absent', false)"));

        assertThrows(FcliSimpleException.class, () -> eval("#var('typed::missing')"));
        assertNull(eval("#var('typed::missing', false)"));

        assertThrows(FcliSimpleException.class, () -> eval("#var('noDefault::')"));
        assertNull(eval("#var('noDefault::', false)"));

        assertThrows(FcliSimpleException.class, () -> eval("#var('typed', false, true)"));
    }

    @Test
    void malformedNamesExpressionsAndCorruptContentsAreNotTreatedAsMissing() throws Exception {
        assertThrows(FcliSimpleException.class, () -> eval("#var('bad-name', false)"));
        assertThrows(SpelEvaluationException.class, () -> eval("#var('typed::nested[', false)"));
        assertThrows(SpelEvaluationException.class, () -> eval("#var('absent::nested[', false)"));

        var contentsPath = FcliVariableHelper.getVariablesPath().resolve(VARIABLE_NAME).resolve("contents.json");
        Files.writeString(contentsPath, "not-json");
        assertFalse(Files.notExists(contentsPath));
        var exception = assertThrows(SpelEvaluationException.class, () -> eval("#var('typed', false)"));
        assertTrue(exception.getCause() instanceof IllegalStateException);
    }
}
