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
package com.fortify.cli.common.log;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Field;
import java.util.Arrays;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LogMaskHelperTest {
    private Field maskLevelField;
    private LogMaskLevel previousMaskLevel;

    @BeforeEach
    void setUp() throws Exception {
        maskLevelField = LogMaskHelper.class.getDeclaredField("logMaskLevel");
        maskLevelField.setAccessible(true);
        previousMaskLevel = (LogMaskLevel) maskLevelField.get(LogMaskHelper.INSTANCE);
        LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.high);
    }

    @AfterEach
    void tearDown() {
        LogMaskHelper.INSTANCE.setLogMaskLevel(previousMaskLevel);
    }

    @Test
    void registerNullValueIsIgnoredAndDoesNotAffectOtherMasks() {
        var helper = LogMaskHelper.INSTANCE;
        assertDoesNotThrow(() -> helper.registerValue(LogSensitivityLevel.high, LogMaskSource.ENV_VAR, "NULL TEST", null, null));
        assertDoesNotThrow(() -> helper.registerValue(LogSensitivityLevel.high, LogMaskSource.ENV_VAR, "NULL TEST", Arrays.asList(null, "nullTestCollectionSecret"), null));
        helper.registerValue(LogSensitivityLevel.high, LogMaskSource.ENV_VAR, "NULL TEST", "nullTestSecret98765", null);

        assertEquals("token=<REDACTED NULL TEST (ENV_VAR)> other=<REDACTED NULL TEST (ENV_VAR)>",
                helper.mask(LogMessageType.FCLI, "token=nullTestSecret98765 other=nullTestCollectionSecret"));
    }

    @Test
    void getMaskedValueMasksFullValueOrPatternGroup() {
        var helper = LogMaskHelper.INSTANCE;
        var fullMask = new MaskValueDescriptor(LogSensitivityLevel.high, "secret");
        var patternMask = new MaskValueDescriptor(LogSensitivityLevel.high, "pwd", "user:([^@]+)@.*", false);
        assertEquals("<REDACTED SECRET (CLI_OPTION)>", helper.getMaskedValue(fullMask, LogMaskSource.CLI_OPTION, "getMaskedSecret12345"));
        assertEquals("user:<REDACTED PWD (CLI_OPTION)>@host", helper.getMaskedValue(patternMask, LogMaskSource.CLI_OPTION, "user:getMaskedPwd12345@host"));
        assertEquals("noPatternMatch12345", helper.getMaskedValue(patternMask, LogMaskSource.CLI_OPTION, "noPatternMatch12345"));
        assertEquals("abcd", helper.getMaskedValue(fullMask, LogMaskSource.CLI_OPTION, "abcd"));
        assertEquals("plainValue12345", helper.getMaskedValue(null, LogMaskSource.CLI_OPTION, "plainValue12345"));
    }

    @Test
    void getMaskedValueHonorsLogMaskLevel() {
        var mask = new MaskValueDescriptor(LogSensitivityLevel.medium, "secret");
        LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.low);
        assertEquals("mediumSecret12345", LogMaskHelper.INSTANCE.getMaskedValue(mask, LogMaskSource.CLI_OPTION, "mediumSecret12345"));
        LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.medium);
        assertEquals("<REDACTED SECRET (CLI_OPTION)>", LogMaskHelper.INSTANCE.getMaskedValue(mask, LogMaskSource.CLI_OPTION, "mediumSecret12345"));
    }
}
