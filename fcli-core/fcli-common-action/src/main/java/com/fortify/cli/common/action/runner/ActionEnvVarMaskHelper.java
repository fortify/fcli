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

import java.util.Map;
import java.util.function.Function;

import org.apache.commons.lang3.StringUtils;

import com.fortify.cli.common.action.model.ActionConfig;
import com.fortify.cli.common.action.model.ActionInputMask;
import com.fortify.cli.common.log.LogMaskHelper;
import com.fortify.cli.common.log.LogMaskSource;
import com.fortify.cli.common.util.EnvHelper;

/**
 * Helper for registering the values of environment variables listed in an action's
 * 'config::mask.env-vars' property with {@link LogMaskHelper}.
 */
public final class ActionEnvVarMaskHelper {
    private ActionEnvVarMaskHelper() {}

    /** Register masks for the current values of all environment variables configured for masking. */
    public static void registerEnvVarMasks(ActionConfig config) {
        registerEnvVarMasks(config, EnvHelper::env);
    }

    /**
     * Register masks for the given environment variable overrides that are configured for masking.
     * This must be called before installing the overrides, to make sure that override values are
     * masked in any output produced while the overrides are active.
     */
    public static void registerEnvVarMasks(ActionConfig config, Map<String, String> envOverrides) {
        if ( envOverrides!=null && !envOverrides.isEmpty() ) {
            registerEnvVarMasks(config, envOverrides::get);
        }
    }

    private static void registerEnvVarMasks(ActionConfig config, Function<String, String> valueProvider) {
        var envVarMasks = config==null ? null : config.getEnvVarMasks();
        if ( envVarMasks!=null ) {
            envVarMasks.forEach((envVar, maskConfig)->registerEnvVarMask(envVar, valueProvider.apply(envVar), maskConfig));
        }
    }

    private static void registerEnvVarMask(String envVar, String value, ActionInputMask maskConfig) {
        if ( StringUtils.isNotBlank(value) ) {
            var description = StringUtils.isBlank(maskConfig.getDescription()) ? envVar : maskConfig.getDescription();
            LogMaskHelper.INSTANCE.registerValue(maskConfig.getSensitivityLevel(), LogMaskSource.ENV_VAR,
                    description, value, maskConfig.getPattern());
        }
    }
}
