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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import com.fortify.cli.common.cli.cmd.AbstractRunnableCommand;
import com.fortify.cli.common.cli.mixin.CommonOptionMixins.AbstractTextResolverMixin;
import com.fortify.cli.common.log.LogMaskHelper;
import com.fortify.cli.common.log.LogMaskLevel;
import com.fortify.cli.common.log.LogMessageType;
import com.fortify.cli.common.log.LogSensitivityLevel;
import com.fortify.cli.common.log.MaskValue;
import com.fortify.cli.common.rest.cli.mixin.UnirestContextMixin;
import com.fortify.cli.common.rest.unirest.RemoteUrlAuthHelper;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Unmatched;

/**
 * Integration-style test validating that the combined execution strategy automatically
 * performs CommandSpec and UnirestContext injections without requiring explicit initialize() calls.
 */
class InitializationExecutionStrategyTest {
    @BeforeEach
    void setLogMaskLevel() {
        LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.high);
    }

    @Command(name="dummy")
    static class DummyCommand extends AbstractRunnableCommand {
        @Mixin UnirestContextMixin unirest;
        @Override public Integer call() {
            // CommandHelperMixin should have been injected prior to call
            assertNotNull(getCommandHelper().getCommandSpec(), "CommandSpec must be injected");
            assertNotNull(unirest.getUnirestContext(), "UnirestContext must be injected");
            // Verify qualified name resolution works
            assertEquals("dummy", getCommandHelper().getCommandSpec().name());
            return 0;
        }
    }

    @Test
    void strategyInjectsHelpers() {
        var cmd = new CommandLine(new DummyCommand());
        FcliExecutionStrategyFactory.configureCommandLine(cmd);
        int exitCode = cmd.execute();
        assertEquals(0, exitCode);
    }

    @Command(name="dummy-positional")
    static class DummyPositionalMaskCommand extends AbstractRunnableCommand {
        static String maskedValueObservedInCall;

        @Parameters(index = "0")
        @MaskValue(sensitivity = LogSensitivityLevel.high, description = "REMOTE URL AUTH VALUE", pattern = RemoteUrlAuthHelper.URL_USERINFO_AUTH_VALUE_MASK_PATTERN, maskFullValueOnNoMatch = RemoteUrlAuthHelper.URL_USERINFO_AUTH_VALUE_MASK_FULL_ON_NO_MATCH)
        private String source;

        @Override
        public Integer call() {
            maskedValueObservedInCall = LogMaskHelper.INSTANCE.mask(LogMessageType.FCLI, source);
            return 0;
        }
    }

    @Command(name="dummy-action-args")
    static class DummyActionArgsCommand extends AbstractRunnableCommand {
        static String maskedTextSourceObservedInCall;
        @Option(names = "--opt") private String opt;
        @Option(names = "--flag", negatable = true) private boolean flag;
        @Option(names = "--secret") @MaskValue(sensitivity = LogSensitivityLevel.high, description = "TEST SECRET") private String secret;
        @Mixin private DummyTextResolverMixin token;
        @MaskValue(sensitivity = LogSensitivityLevel.high, description = "ACTION ARGUMENTS")
        @Unmatched private String[] actionArgs;

        @Override public Integer call() {
            maskedTextSourceObservedInCall = LogMaskHelper.INSTANCE.mask(LogMessageType.FCLI, "token textSourceSecret12345");
            return 0;
        }
    }

    @MaskValue(sensitivity = LogSensitivityLevel.high, description = "TEST TOKEN")
    static class DummyTextResolverMixin extends AbstractTextResolverMixin {
        @Option(names = "--token") private String textSource;
        @Override public String getTextSource() { return textSource; }
    }

    @Test
    void strategyRegistersPositionalLogMaskValues() {
        var source = "https://user:positionalMaskSecret12345@example.com/path";
        DummyPositionalMaskCommand.maskedValueObservedInCall = null;
        var cmd = new CommandLine(new DummyPositionalMaskCommand());
        FcliExecutionStrategyFactory.configureCommandLine(cmd);
        LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.high);
        int exitCode = cmd.execute(source);
        assertEquals(0, exitCode);
        assertNotNull(DummyPositionalMaskCommand.maskedValueObservedInCall);
        assertFalse(DummyPositionalMaskCommand.maskedValueObservedInCall.contains("positionalMaskSecret12345"));
    }

    @Test
    void strategyDoesNotMaskPositionalRemoteUrlWithoutUserinfo() {
        var source = "https://untrusted-root.badssl.com/";
        DummyPositionalMaskCommand.maskedValueObservedInCall = null;
        var cmd = new CommandLine(new DummyPositionalMaskCommand());
        FcliExecutionStrategyFactory.configureCommandLine(cmd);
        LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.high);
        int exitCode = cmd.execute(source);
        assertEquals(0, exitCode);
        assertNotNull(DummyPositionalMaskCommand.maskedValueObservedInCall);
        assertEquals(source, DummyPositionalMaskCommand.maskedValueObservedInCall);
    }

    @Test
    void strategyLogsArgumentsWithMaskedValues() {
        var argumentLog = executeAndGetArgumentLog(new DummyActionArgsCommand(), 
                "--opt", "plain value", "--flag", "--secret", "startupOptionSecret12345", "--ado-token", "startupActionSecret12345");
        assertEquals("fcli arguments: dummy-action-args --opt=\"plain value\" --flag=true "
                + "--secret=\"<REDACTED TEST SECRET (CLI_OPTION)>\" \"<REDACTED ACTION ARGUMENTS (CLI_OPTION)>\"", argumentLog);
    }

    @Test
    void strategyLogsFalseForNegatedAndExplicitFalseFlags() {
        assertEquals("fcli arguments: dummy-action-args --flag=false",
                executeAndGetArgumentLog(new DummyActionArgsCommand(), "--no-flag"));
        assertEquals("fcli arguments: dummy-action-args --flag=false",
                executeAndGetArgumentLog(new DummyActionArgsCommand(), "--flag=false"));
    }

    @Test
    void strategyMasksInlineOptionValuesAndUnmatchedArgs() {
        var argumentLog = executeAndGetArgumentLog(new DummyActionArgsCommand(), 
                "--secret=startupOptionSecret12345", "--ado-token=startupActionSecret12345");
        assertFalse(argumentLog.contains("startupOptionSecret12345"));
        assertFalse(argumentLog.contains("startupActionSecret12345"));
        assertFalse(argumentLog.contains("--ado-token"));
    }

    @Test
    void strategyMasksTextResolverStringSources() {
        DummyActionArgsCommand.maskedTextSourceObservedInCall = null;
        var argumentLog = executeAndGetArgumentLog(new DummyActionArgsCommand(), "--token", "string:textSourceSecret12345");
        assertEquals("fcli arguments: dummy-action-args --token=\"string:<REDACTED TEST TOKEN (CLI_OPTION)>\"", argumentLog);
        assertEquals("token <REDACTED TEST TOKEN (CLI_OPTION)>", DummyActionArgsCommand.maskedTextSourceObservedInCall);
    }

    @Test
    void strategyLogsTextResolverReferencesWithoutCredentials() {
        assertEquals("fcli arguments: dummy-action-args --token=env:MY_TOKEN",
                executeAndGetArgumentLog(new DummyActionArgsCommand(), "--token", "env:MY_TOKEN"));
        assertEquals("fcli arguments: dummy-action-args --token=url:https://host/token",
                executeAndGetArgumentLog(new DummyActionArgsCommand(), "--token", "url:https://host/token"));
    }

    @Test
    void strategyStripsTextResolverUrlUserInfo() {
        var expected = "fcli arguments: dummy-action-args --token=url:https://host/token%2Bfile?key=a%2Bb";
        assertEquals(expected, executeAndGetArgumentLog(new DummyActionArgsCommand(),
                "--token", "url:HTTPS://demo:sample-value@host/token%2Bfile?key=a%2Bb"));
        assertEquals(expected, executeAndGetArgumentLog(new DummyActionArgsCommand(),
                "--token", "url:https://demo@host/token%2Bfile?key=a%2Bb"));
    }

    @Test
    void strategyDoesNotLogMalformedTextResolverUrls() {
        assertEquals("fcli arguments: dummy-action-args --token=\"url:<REDACTED INVALID URL>\"",
                executeAndGetArgumentLog(new DummyActionArgsCommand(), "--token", "url:https://demo:%wrong@host/token"));
    }

    @Test
    void strategyMasksPositionalValuesBasedOnPattern() {
        var argumentLog = executeAndGetArgumentLog(new DummyPositionalMaskCommand(), "https://user:positionalMaskSecret12345@example.com/path");
        assertEquals("fcli arguments: dummy-positional \"https://user:<REDACTED REMOTE URL AUTH VALUE (CLI_OPTION)>@example.com/path\"",
                argumentLog);
    }

    @Test
    void strategyDoesNotMaskArgumentsIfLogMaskingDisabled() {
        LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.none);
        try {
            var argumentLog = executeAndGetArgumentLog(new DummyActionArgsCommand(), "--secret", "startupOptionSecret12345");
            assertEquals("fcli arguments: dummy-action-args --secret=startupOptionSecret12345", argumentLog);
            assertEquals("fcli arguments: dummy-action-args --token=url:https://demo@host/token",
                    executeAndGetArgumentLog(new DummyActionArgsCommand(), "--token", "url:https://demo@host/token"));
        } finally {
            LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.high);
        }
    }

    private static String executeAndGetArgumentLog(Object command, String... args) {
        var logger = (Logger) LoggerFactory.getLogger(FcliExecutionStrategy.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.setContext(logger.getLoggerContext());
        appender.start();
        logger.addAppender(appender);
        try {
            var cmd = new CommandLine(command);
            FcliExecutionStrategyFactory.configureCommandLine(cmd);
            assertEquals(0, cmd.execute(args));
            return appender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage)
                    .filter(message -> message.startsWith("fcli arguments:"))
                    .findFirst()
                    .orElseThrow();
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
