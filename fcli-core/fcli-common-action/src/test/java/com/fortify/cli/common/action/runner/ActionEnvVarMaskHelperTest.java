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

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fortify.cli.common.action.model.ActionConfig;
import com.fortify.cli.common.action.model.ActionInputMask;
import com.fortify.cli.common.log.LogMaskHelper;
import com.fortify.cli.common.log.LogMaskLevel;
import com.fortify.cli.common.log.LogMessageType;

public class ActionEnvVarMaskHelperTest {
    private LogMaskLevel previousMaskLevel;

    @BeforeEach
    void setUp() throws Exception {
        var field = LogMaskHelper.class.getDeclaredField("logMaskLevel");
        field.setAccessible(true);
        previousMaskLevel = (LogMaskLevel) field.get(LogMaskHelper.INSTANCE);
        LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.high);
    }

    @AfterEach
    void tearDown() {
        LogMaskHelper.INSTANCE.setLogMaskLevel(previousMaskLevel);
    }

    @Test
    void masksMixedCaseOverride() {
        var secret = "mixedCaseOverrideSecret8642";
        ActionEnvVarMaskHelper.registerEnvVarMasks(config("TOKEN"), Map.of("Token", secret));
        assertEquals("token=<REDACTED TOKEN (ENV_VAR)>", LogMaskHelper.INSTANCE.mask(LogMessageType.FCLI, "token="+secret));
    }

    private static ActionConfig config(String maskedEnvVar) {
        var masks = new LinkedHashMap<String, ActionInputMask>();
        masks.put(maskedEnvVar, new ActionInputMask());
        var config = new ActionConfig();
        config.setEnvVarMasks(masks);
        return config;
    }
}
