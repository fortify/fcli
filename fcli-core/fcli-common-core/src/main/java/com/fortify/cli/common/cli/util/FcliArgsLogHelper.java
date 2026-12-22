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
package com.fortify.cli.common.cli.util;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import com.fortify.cli.common.cli.mixin.CommonOptionMixins.AbstractTextResolverMixin;
import com.fortify.cli.common.log.LogMaskHelper;
import com.fortify.cli.common.log.LogMaskSource;
import com.fortify.cli.common.log.LogSensitivityLevel;
import com.fortify.cli.common.log.MaskValue;
import com.fortify.cli.common.log.MaskValueDescriptor;

import picocli.CommandLine.Model.ArgSpec;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Model.OptionSpec;
import picocli.CommandLine.Unmatched;

/**
 * Helper for generating a loggable representation of the arguments passed to an fcli command.
 * Values are masked explicitly based on {@link MaskValue} annotations, so the output doesn't depend
 * on whether log masks have already been registered. Unmatched arguments can't be reliably 
 * associated with an option, so these are masked as a whole unless the {@link Unmatched} field
 * defines a {@link MaskValue} annotation with lower sensitivity.
 */
public final class FcliArgsLogHelper {
    private static final MaskValueDescriptor DEFAULT_UNMATCHED_MASK = 
            new MaskValueDescriptor(LogSensitivityLevel.high, "UNMATCHED ARGUMENTS");
    
    private FcliArgsLogHelper() {}
    
    /** @return Loggable command name and arguments, with sensitive values masked */
    public static String getLoggableArgs(CommandSpec commandSpec) {
        var parseResult = commandSpec.commandLine().getParseResult();
        var result = new ArrayList<String>();
        result.add(commandSpec.qualifiedName());
        parseResult.matchedOptions().stream().distinct().forEach(o->addOption(result, o));
        parseResult.matchedPositionals().stream().distinct().forEach(p->addValues(result, null, p));
        var unmatched = parseResult.unmatched();
        if ( !unmatched.isEmpty() ) {
            var unmatchedValue = String.join(" ", unmatched);
            var maskedValue = getMaskedValue(getUnmatchedMaskValueDescriptor(commandSpec), unmatchedValue);
            result.add(formatValue(unmatchedValue, maskedValue));
        }
        return String.join(" ", result);
    }

    private static void addOption(List<String> result, OptionSpec option) {
        if ( option.arity().max()==0 ) {
            var value = option.getValue();
            result.add(value instanceof Boolean ? option.longestName()+"="+value : option.longestName());
        } else {
            addValues(result, option.longestName(), option);
        }
    }

    private static void addValues(List<String> result, String optionName, ArgSpec argSpec) {
        var maskDescriptor = FcliCommandSpecHelper.getMaskValueDescriptor(argSpec);
        var isTextResolverSource = FcliCommandSpecHelper.isTextResolverSource(argSpec);
        for ( var value : argSpec.originalStringValues() ) {
            var maskedValue = isTextResolverSource
                    ? AbstractTextResolverMixin.getMaskedTextSource(maskDescriptor, value)
                    : getMaskedValue(maskDescriptor, value);
            var loggableValue = formatValue(value, maskedValue);
            result.add(optionName==null ? loggableValue : optionName+"="+loggableValue);
        }
    }

    /**
     * Formats a value for the single-line command argument log. Values are quoted only when
     * necessary, and use JSON-style escaping so embedded quotes and control characters are
     * unambiguous. The original value determines whether quoting is needed, while the displayed
     * value is also checked so multi-word mask placeholders remain unambiguous.
     */
    public static String formatValue(String originalValue, String displayedValue) {
        return needsQuotes(originalValue) || needsQuotes(displayedValue)
                ? "\""+escape(displayedValue)+"\""
                : displayedValue;
    }
    
    private static String getMaskedValue(MaskValueDescriptor maskDescriptor, String value) {
        return LogMaskHelper.INSTANCE.getMaskedValue(maskDescriptor, LogMaskSource.CLI_OPTION, value);
    }
    
    private static boolean needsQuotes(String value) {
        return value.isEmpty() || value.chars().anyMatch(c ->
                Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c) || c=='"' || c=='\\');
    }

    private static String escape(String value) {
        var result = new StringBuilder(value.length());
        for ( var c : value.toCharArray() ) {
            switch ( c ) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\b' -> result.append("\\b");
                case '\f' -> result.append("\\f");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> {
                    if ( Character.isISOControl(c) || c=='\u2028' || c=='\u2029' ) {
                        result.append("\\u");
                        for ( var shift = 12; shift>=0; shift-=4 ) {
                            result.append(Character.forDigit((c >> shift) & 0xf, 16));
                        }
                    } else {
                        result.append(c);
                    }
                }
            }
        }
        return result.toString();
    }

    private static MaskValueDescriptor getUnmatchedMaskValueDescriptor(CommandSpec commandSpec) {
        return FcliCommandSpecHelper.getAllUserObjectsStream(commandSpec)
                .flatMap(o->getFields(o.getClass()))
                .filter(f->f.isAnnotationPresent(Unmatched.class))
                .map(f->MaskValueDescriptor.of(f.getAnnotation(MaskValue.class)))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(DEFAULT_UNMATCHED_MASK);
    }

    private static Stream<Field> getFields(Class<?> clazz) {
        return clazz==null || clazz==Object.class 
                ? Stream.empty()
                : Stream.concat(Stream.of(clazz.getDeclaredFields()), getFields(clazz.getSuperclass()));
    }
}
