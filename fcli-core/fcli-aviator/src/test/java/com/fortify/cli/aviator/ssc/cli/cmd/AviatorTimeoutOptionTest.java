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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import com.fortify.cli.aviator.audit.model.AuditFprOptions;
import com.fortify.cli.aviator.config.AviatorTimeout;

import picocli.CommandLine;

class AviatorTimeoutOptionTest {
    private static final List<Supplier<Object>> COMMANDS = List.of(
        AviatorSSCAuditCommand::new, AviatorSSCSastAuditCommand::new,
        AviatorSSCDastAuditCommand::new, AviatorSSCCorrelateSastDastCommand::new);

    @Test
    void defaultAndConfiguredTimeoutAreParsedForEveryCommand() {
        for (var command : COMMANDS) {
            var defaults = new CommandLine(command.get());
            defaults.parseArgs("--av", "app:version");
            assertEquals(AviatorTimeout.DEFAULT, defaults.getCommandSpec().findOption("--aviator-timeout").getValue());

            var configured = new CommandLine(command.get());
            configured.parseArgs("--av", "app:version", "--aviator-timeout", "2h30m500ms");
            assertEquals(Duration.ofMinutes(150).plusMillis(500),
                configured.getCommandSpec().findOption("--aviator-timeout").getValue());
            var boundary = new CommandLine(command.get());
            boundary.parseArgs("--av", "app:version", "--aviator-timeout", "106751d");
            assertEquals(Duration.ofDays(106751), boundary.getCommandSpec().findOption("--aviator-timeout").getValue());
        }
        assertEquals(AviatorTimeout.DEFAULT, AuditFprOptions.builder().build().getAviatorTimeout());
    }

    @Test
    void invalidTimeoutsAreRejectedForEveryCommand() {
        for (var command : COMMANDS) {
            for (var value : List.of("0", "0ms", "-1m", "bogus", "1mgarbage", "999999999999999999999m",
                    "106752d", "2147483647w", "2147483647w2147483647w")) {
                var line = new CommandLine(command.get());
                var error = assertThrows(CommandLine.ParameterException.class,
                    () -> line.parseArgs("--av", "app:version", "--aviator-timeout=" + value), value);
                assertTrue(error.getMessage().contains("Aviator timeout"), error.getMessage());
            }
        }
    }
}
