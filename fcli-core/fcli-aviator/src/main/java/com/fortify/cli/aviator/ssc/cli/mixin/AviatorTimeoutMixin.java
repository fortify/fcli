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

import java.time.DateTimeException;
import java.time.Duration;
import java.util.ResourceBundle;

import com.fortify.cli.aviator.config.AviatorTimeout;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.util.DateTimePeriodHelper;
import com.fortify.cli.common.util.DateTimePeriodHelper.Period;

import lombok.Getter;
import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.Option;
import picocli.CommandLine.TypeConversionException;

/** Shared overall stream timeout option for SSC Aviator operations. */
public class AviatorTimeoutMixin {
    @Getter
    @Option(names = "--aviator-timeout", defaultValue = "500m", converter = TimeoutConverter.class,
        descriptionKey = "fcli.aviator.ssc.aviator-timeout")
    private Duration timeout = AviatorTimeout.DEFAULT;

    /** Parses fcli durations and validates the inclusive CLI timeout bounds. */
    public static final class TimeoutConverter implements ITypeConverter<Duration> {
        private static final DateTimePeriodHelper PERIODS = DateTimePeriodHelper.byRange(Period.MILLISECONDS, Period.WEEKS);
        private static final Duration MINIMUM = Duration.ofHours(1);
        private static final Duration MAXIMUM = Duration.ofHours(24);

        @Override
        public Duration convert(String value) {
            final Duration timeout;
            try {
                timeout = Duration.ofMillis(PERIODS.parsePeriodToMillis(value));
            } catch (FcliSimpleException | NumberFormatException | ArithmeticException | DateTimeException e) {
                throw invalidTimeout(value);
            }
            if (timeout.compareTo(MINIMUM) < 0 || timeout.compareTo(MAXIMUM) > 0) {
                throw invalidTimeout(value);
            }
            return timeout;
        }

        private static TypeConversionException invalidTimeout(String value) {
            var messages = ResourceBundle.getBundle("com.fortify.cli.aviator.i18n.AviatorMessages");
            return new TypeConversionException(String.format(
                messages.getString("fcli.aviator.ssc.aviator-timeout.invalid"), value));
        }
    }
}
