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
package com.fortify.cli.aviator.ssc.cli.cmd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fortify.cli.aviator._main.cli.cmd.AviatorCommands;

import picocli.CommandLine;

class AviatorTimeoutEntryPathTest {
    @ParameterizedTest
    @ValueSource(strings = {"audit", "audit-sast", "audit-dast", "correlate-sast-dast"})
    void registeredEntryPathsAcceptBoundsAndDefault(String command) {
        for (var value : List.of("default", "1h", "90m", "24h", "1d")) {
            var cli = new CommandLine(new AviatorCommands());
            var args = "default".equals(value)
                ? new String[] {"ssc", command, "--av", "app:1"}
                : new String[] {"ssc", command, "--av", "app:1", "--aviator-timeout", value};
            var parsed = cli.parseArgs(args).subcommand().subcommand();
            var option = parsed.commandSpec().findOption("--aviator-timeout");
            Duration expected = switch (value) {
                case "1h" -> Duration.ofHours(1);
                case "90m" -> Duration.ofMinutes(90);
                case "24h", "1d" -> Duration.ofHours(24);
                default -> Duration.ofMinutes(500);
            };
            assertEquals(expected, option.getValue(), command + ": " + value);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"audit", "audit-sast", "audit-dast", "correlate-sast-dast"})
    void invalidTimeoutStopsExecutionBeforeSessionOrRemoteAccess(String command) {
        for (var value : List.of("0s", "-1h", "59m59s999ms", "24h1ms", "invalid", "2147483648h")) {
            var cli = new CommandLine(new AviatorCommands());
            var stderr = new StringWriter();
            cli.setErr(new PrintWriter(stderr));
            assertEquals(CommandLine.ExitCode.USAGE,
                cli.execute("ssc", command, "--av", "app:1", "--aviator-timeout=" + value), command + ": " + value);
            var error = stderr.toString();
            assertTrue(error.contains("Aviator timeout"), error);
            assertTrue(error.contains("1h") && error.contains("24h"), error);
            assertFalse(error.contains("session login"), error);
        }
    }
}
