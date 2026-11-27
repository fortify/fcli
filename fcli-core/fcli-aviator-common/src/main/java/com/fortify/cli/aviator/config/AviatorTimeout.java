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
package com.fortify.cli.aviator.config;

import java.time.Duration;

import com.fortify.cli.aviator._common.exception.AviatorSimpleException;

public final class AviatorTimeout {
    public static final Duration DEFAULT = Duration.ofMinutes(500);

    private AviatorTimeout() {}

    public static Duration requirePositive(Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new AviatorSimpleException("Aviator timeout must be a positive duration");
        }
        try {
            timeout.toNanos();
        } catch (ArithmeticException e) {
            throw new AviatorSimpleException("Aviator timeout is too large", e);
        }
        return timeout;
    }
}
