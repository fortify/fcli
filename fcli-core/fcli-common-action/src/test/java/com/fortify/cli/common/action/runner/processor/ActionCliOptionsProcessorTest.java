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
package com.fortify.cli.common.action.runner.processor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import com.fortify.cli.common.action.model.Action;
import com.fortify.cli.common.action.model.ActionCliOption;
import com.fortify.cli.common.action.model.ActionInputMask;
import com.fortify.cli.common.action.runner.ActionRunnerConfig;
import com.fortify.cli.common.log.LogMaskHelper;
import com.fortify.cli.common.log.LogMaskLevel;
import com.fortify.cli.common.progress.helper.IProgressWriterI18n;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class ActionCliOptionsProcessorTest {
    @Test
    void parseOptionValuesLogsMaskedActionArguments() {
        LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.high);
        var cliOptions = new LinkedHashMap<String, ActionCliOption>();
        cliOptions.put("user", option("user", "-u, --user", null));
        cliOptions.put("token", option("token", "--token, -t", new ActionInputMask()));
        cliOptions.put("unset", option("unset", "--unset", null));
        var action = new Action();
        action.setCliOptions(cliOptions);
        var config = ActionRunnerConfig.builder()
                .action(action)
                .progressWriter(noOpProgressWriter())
                .onValidationErrors(r -> new IllegalStateException("validation"))
                .build();
        var processor = ActionCliOptionsProcessor.builder().config(config).spelEvaluator(config.getSpelEvaluator()).build();

        var logger = (Logger) LoggerFactory.getLogger(ActionCliOptionsProcessor.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.setContext(logger.getLoggerContext());
        appender.start();
        logger.addAppender(appender);
        try {
            processor.parseOptionValues(new String[] {"-u", "it's \"quoted\"", "-t", "actionTokenSecret12345"});
            var actionArgsLog = appender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage)
                    .filter(message -> message.startsWith("Action arguments:"))
                    .findFirst().orElseThrow();
            assertEquals("Action arguments: --user=\"it's \\\"quoted\\\"\" --token=\"<REDACTED TOKEN (CLI_OPTION)>\"",
                    actionArgsLog);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    private static ActionCliOption option(String key, String names, ActionInputMask mask) {
        var option = new ActionCliOption();
        option.setKey(key);
        option.setNames(names);
        option.setRequired(false);
        option.setMask(mask);
        return option;
    }

    private static IProgressWriterI18n noOpProgressWriter() {
        return (IProgressWriterI18n) Proxy.newProxyInstance(IProgressWriterI18n.class.getClassLoader(), 
                new Class<?>[] {IProgressWriterI18n.class}, 
                (proxy, method, args) -> method.getReturnType()==boolean.class ? false : null);
    }
}
