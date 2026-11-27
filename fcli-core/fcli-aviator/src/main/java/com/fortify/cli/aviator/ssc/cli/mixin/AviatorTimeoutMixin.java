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
package com.fortify.cli.aviator.ssc.cli.mixin;

import java.time.Duration;

import com.fortify.cli.aviator.config.AviatorTimeout;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.util.DateTimePeriodHelper;
import com.fortify.cli.common.util.DateTimePeriodHelper.Period;

import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.Option;
import picocli.CommandLine.TypeConversionException;

public class AviatorTimeoutMixin {
    @Option(names = "--aviator-timeout", defaultValue = "500m", converter = TimeoutConverter.class,
        descriptionKey = "fcli.aviator.ssc.aviator-timeout")
    private Duration timeout = AviatorTimeout.DEFAULT;

    public Duration getTimeout() {
        return timeout;
    }

    public static final class TimeoutConverter implements ITypeConverter<Duration> {
        private static final DateTimePeriodHelper PERIODS = DateTimePeriodHelper.byRange(Period.MILLISECONDS, Period.WEEKS);

        @Override
        public Duration convert(String value) {
            try {
                return AviatorTimeout.requirePositive(Duration.ofMillis(PERIODS.parsePeriodToMillis(value)));
            } catch (FcliSimpleException | ArithmeticException | java.time.DateTimeException e) {
                throw new TypeConversionException("Invalid Aviator timeout '" + value + "': " + e.getMessage());
            } catch (NumberFormatException e) {
                throw new TypeConversionException("Aviator timeout is too large: '" + value + "'");
            }
        }
    }
}
