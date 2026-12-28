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
package com.fortify.cli.common.action.model;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;

import org.junit.jupiter.api.Test;

public class ActionEnvVarNamesTest {
    @Test
    void rejectsNamesThatOnlyDifferInCase() {
        var env = new LinkedHashMap<String, String>();
        env.put("http_proxy", "a");
        env.put("HTTP_PROXY", "b");
        var e = assertThrows(RuntimeException.class, ()->Action.checkEnvVarNames("run.fcli::env", env, new ActionStepRunFcliEntry()));
        assertTrue(e.getMessage().contains("http_proxy, HTTP_PROXY"), e.getMessage());
    }

    @Test
    void acceptsDistinctNames() {
        var env = new LinkedHashMap<String, String>();
        env.put("HTTP_PROXY", "a");
        env.put("HTTPS_PROXY", "b");
        assertDoesNotThrow(()->Action.checkEnvVarNames("run.fcli::env", env, new ActionStepRunFcliEntry()));
    }
}
