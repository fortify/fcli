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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fortify.cli.common.action.model.ActionConfig;
import com.fortify.cli.common.action.model.ActionInputMask;
import com.fortify.cli.common.action.model.ActionStepWith;
import com.fortify.cli.common.spel.wrapper.TemplateExpressionKeyDeserializer;

public class ActionStepDiagnosticsHelperTest {
    @Test
    void redactsMaskedEnvValuesIncludingNestedSteps() throws Exception {
        var with = TemplateExpressionKeyDeserializer.registerOn(new ObjectMapper(new YAMLFactory())).readValue("""
                do:
                  - run.fcli:
                      nested:
                        cmd: fcli util sample
                        env:
                          TOKEN: outerLiteralSecret1357
                          OTHER: visibleValue
                  - run.fcli:
                      nested2:
                        cmd: fcli util sample
                        env:
                          token: nestedLiteralSecret2468
                """, ActionStepWith.class);
        var masks = new LinkedHashMap<String, ActionInputMask>();
        masks.put("TOKEN", new ActionInputMask());
        var config = new ActionConfig();
        config.setEnvVarMasks(masks);

        var yaml = ActionStepDiagnosticsHelper.toYaml(with, config);
        assertFalse(yaml.contains("outerLiteralSecret1357"), yaml);
        assertFalse(yaml.contains("nestedLiteralSecret2468"), yaml);
        assertTrue(yaml.contains("TOKEN: "+ActionStepDiagnosticsHelper.REDACTED), yaml);
        assertTrue(yaml.contains("token: "+ActionStepDiagnosticsHelper.REDACTED), yaml);
        assertTrue(yaml.contains("visibleValue"), yaml);
        assertFalse(with.toString().contains("outerLiteralSecret1357"));
    }
}
