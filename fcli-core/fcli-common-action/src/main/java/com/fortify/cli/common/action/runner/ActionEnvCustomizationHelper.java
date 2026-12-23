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

import org.apache.commons.lang3.StringUtils;

import com.fortify.cli.common.util.EnvHelper;

/**
 * Shared environment variable name resolution for {@code <envPrefix>_ACTION} and
 * {@code <envPrefix>_EXTRA_OPTS}, used by both command builders and legacy SpEL functions.
 * If the given prefix already ends with {@code _ACTION}, no extra {@code _ACTION} suffix is
 * added for the action variable, for example {@code PACKAGE_ACTION} rather than
 * {@code PACKAGE_ACTION_ACTION}, but the suffix is kept for {@code PACKAGE_ACTION_EXTRA_OPTS}.
 */
public final class ActionEnvCustomizationHelper {
    private ActionEnvCustomizationHelper() {}

    public static String actionEnvName(String envPrefix) {
        return envName(envPrefix.replaceAll("(?i)_ACTION$", ""), "ACTION");
    }

    public static String extraOptsEnvName(String envPrefix) {
        return envName(envPrefix, "EXTRA_OPTS");
    }

    /** @return Value of {@code <envPrefix>_ACTION} if not blank, otherwise the given default value */
    public static String actionOrDefault(String envPrefix, String defaultValue) {
        return envOrDefault(actionEnvName(envPrefix), defaultValue);
    }

    /** @return Value of {@code <envPrefix>_EXTRA_OPTS} if not blank, otherwise an empty string */
    public static String extraOpts(String envPrefix) {
        return envOrDefault(extraOptsEnvName(envPrefix), "");
    }

    private static String envName(String prefix, String suffix) {
        return String.format("%s_%s", prefix, suffix).toUpperCase().replace('-', '_');
    }

    private static String envOrDefault(String envName, String defaultValue) {
        var envValue = EnvHelper.env(envName);
        return StringUtils.isNotBlank(envValue) ? envValue : defaultValue;
    }
}
