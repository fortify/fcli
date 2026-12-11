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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fortify.cli.aviator.audit.model.AuditFprOptions;
import com.fortify.cli.aviator.audit.model.FPRAuditResult;
import com.fortify.cli.aviator.config.AviatorLoggerImpl;
import com.fortify.cli.aviator.config.AviatorTimeout;
import com.fortify.cli.aviator.config.IAviatorLogger;
import com.fortify.cli.aviator.grpc.AviatorGrpcClient;
import com.fortify.cli.aviator.grpc.AviatorRequestPolicy;
import com.fortify.cli.aviator.grpc.CorrelationStreamConfig;
import com.fortify.cli.aviator.grpc.CorrelationStreamProcessor.CorrelationBucketData;
import com.fortify.cli.aviator.grpc.DastAuditStreamConfig;
import com.fortify.cli.aviator.grpc.DastAuditWorkItem;
import com.fortify.cli.common.fpr.Vulnerability;
import com.fortify.cli.common.fpr.dast.DastIssue;
import com.fortify.cli.common.fpr.dast.DastSession;
import com.fortify.cli.common.progress.helper.IProgressWriter;
import com.fortify.cli.common.rest.unirest.UnirestHelper;
import com.fortify.cli.common.rest.unirest.config.UnirestJsonHeaderConfigurer;
import com.fortify.cli.ssc.appversion.helper.SSCAppVersionDescriptor;
import com.sun.net.httpserver.HttpServer;

import io.grpc.CallOptions;
import io.grpc.ClientCall;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import picocli.CommandLine;
import picocli.CommandLine.Model.CommandSpec;

class AviatorTimeoutOptionTest {
    private static final List<String> COMMANDS = List.of("audit-sast", "audit", "audit-dast", "correlate-sast-dast");
    @TempDir Path tempDir;

    @ParameterizedTest
    @ValueSource(strings = {"audit-sast", "audit", "audit-dast", "correlate-sast-dast"})
    void defaultsTo500Minutes(String name) {
        var cli = commandLine(name);
        cli.parseArgs("--av", "app:1");
        assertEquals(AviatorTimeout.DEFAULT, cli.getCommandSpec().findOption("--aviator-timeout").getValue());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1h", "60m", "3600s", "3600000ms", "24h", "1440m", "1d", "90m", "2h30m", "500m"})
    void acceptsInclusiveBoundsAndFcliDurations(String value) {
        Duration expected = switch (value) {
            case "1h", "60m", "3600s", "3600000ms" -> Duration.ofHours(1);
            case "24h", "1440m", "1d" -> Duration.ofHours(24);
            case "90m" -> Duration.ofMinutes(90);
            case "2h30m" -> Duration.ofMinutes(150);
            default -> AviatorTimeout.DEFAULT;
        };
        for (var name : COMMANDS) {
            var cli = commandLine(name);
            cli.parseArgs("--av", "app:1", "--aviator-timeout", value);
            assertEquals(expected, cli.getCommandSpec().findOption("--aviator-timeout").getValue(), name);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"0s", "59m59s999ms", "24h1ms", "25h", "1w", "-1h", "", " ",
        "500", "nonsense", "1hgarbage", "1h-1m", "PT1H", "1.5h", "2147483648h",
        "2147483647w2147483647w2147483647w2147483647w2147483647w2147483647w2147483647w2147483647w",
        "999999999999999999999999999999m"})
    void rejectsInvalidOutOfRangeAndOverflowInputsCleanly(String value) {
        for (var name : COMMANDS) {
            var cli = commandLine(name);
            var error = assertThrows(CommandLine.ParameterException.class,
                () -> cli.parseArgs("--av", "app:1", "--aviator-timeout=" + value), name + ": " + value);
            assertTrue(error.getMessage().contains("Aviator timeout"), error.getMessage());
            assertTrue(error.getMessage().contains("1h") && error.getMessage().contains("24h"), error.getMessage());
            assertTrue(error.getMessage().contains("'" + value + "'"), error.getMessage());
            assertTrue(error.getMessage().contains("500m"), error.getMessage());
            assertFalse(error.getMessage().contains("NumberFormatException"), error.getMessage());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"audit-sast", "audit", "audit-dast", "correlate-sast-dast"})
    void helpDescribesDefaultBoundsAndOverallDeadlineScope(String name) {
        var cli = commandLine(name);
        var root = new CommandLine(CommandSpec.create().name("fcli"));
        var aviator = new CommandLine(CommandSpec.create().name("aviator"));
        var ssc = new CommandLine(CommandSpec.create().name("ssc"));
        root.addSubcommand(aviator);
        aviator.addSubcommand(ssc);
        ssc.addSubcommand(cli);
        cli.setResourceBundle(ResourceBundle.getBundle("com.fortify.cli.aviator.i18n.AviatorMessages"));
        cli.getCommandSpec().usageMessage().width(140);
        String help = cli.getUsageMessage(CommandLine.Help.Ansi.OFF).replaceAll("\\s+", " ");
        for (var text : List.of("--aviator-timeout", "500m", "1h", "24h (inclusive)", "initialization",
                "processing", "retries", "SSC download", "FPR write-back", "upload", "TIMEOUT", "partial results", "nonzero")) {
            assertTrue(help.contains(text), name + ": " + text + "\n" + help);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "1h", "24h", "2h30m"})
    void sastAndDeprecatedAliasPassTimeoutIntoAuditOptions(String value) throws Exception {
        var captured = new AtomicReference<AuditFprOptions>();
        AbstractAviatorSSCSastAuditCommand canonical = new AviatorSSCSastAuditCommand() {
            @Override FPRAuditResult auditFpr(AuditFprOptions options) {
                captured.set(options);
                return new FPRAuditResult(null, "SKIPPED", "No issues", 0, 1);
            }
        };
        AbstractAviatorSSCSastAuditCommand alias = new AviatorSSCAuditCommand() {
            @Override FPRAuditResult auditFpr(AuditFprOptions options) {
                captured.set(options);
                return new FPRAuditResult(null, "SKIPPED", "No issues", 0, 1);
            }
        };
        var fpr = tempDir.resolve("audit.fpr");
        try (var zip = FileSystems.newFileSystem(fpr, Map.of("create", "true"))) {
            Files.writeString(zip.getPath("/audit.fvdl"), "<FVDL/>");
        }
        var appVersion = new SSCAppVersionDescriptor();
        appVersion.setApplicationName("app");
        appVersion.setVersionName("1");
        appVersion.setVersionId("42");
        var server = HttpServer.create(new InetSocketAddress(0), 0);
        AviatorSSCAuditCommandTest.addValidTagContexts(server);
        server.start();
        try (var unirest = UnirestHelper.createUnirestInstance(instance -> {
            UnirestJsonHeaderConfigurer.configure(instance);
            instance.config().defaultBaseUrl("http://localhost:" + server.getAddress().getPort());
        })) {
            for (var command : List.of(canonical, alias)) {
                parse(command, value);
                command.processFpr(unirest, appVersion, "unused", "unused", new AviatorLoggerImpl(new NoopProgressWriter()), fpr);
                assertEquals(expected(value), captured.get().getAviatorTimeout());
            }
        } finally {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "1h", "24h", "2h30m"})
    void dastAndCorrelationPassTimeoutIntoActualProcessors(String value) throws Exception {
        var dast = new AviatorSSCDastAuditCommand();
        var correlation = new AviatorSSCCorrelateSastDastCommand();
        parse(dast, value);
        parse(correlation, value);
        var constructor = AviatorGrpcClient.class.getDeclaredConstructor(ManagedChannel.class, long.class,
            IAviatorLogger.class, long.class, AviatorRequestPolicy.class,
            Class.forName("com.fortify.cli.aviator.grpc.AviatorConnectionContext"));
        constructor.setAccessible(true);
        try (var client = constructor.newInstance(new SilentChannel(), 30, null, 0, AviatorRequestPolicy.WAIT_FOR_READY, null)) {
            try (var dastProcessor = dast.createStreamProcessor(client, new AviatorLoggerImpl(null));
                 var correlationProcessor = correlation.createStreamProcessor(client, new AviatorLoggerImpl(null))) {
                var issue = new DastIssue();
                issue.setId("DAST-1");
                issue.setSessionUrl("https://example.com");
                var dastFuture = dastProcessor.process(DastAuditStreamConfig.builder()
                    .token("unused").applicationName("app").build(),
                    List.of(new DastAuditWorkItem(new DastSession(), issue)), 1);
                var correlationFuture = correlationProcessor.processCorrelation(
                    new CorrelationStreamConfig("unused", "app", null, null, null),
                    List.of(new CorrelationBucketData("SQL Injection",
                        List.of(Vulnerability.builder().instanceID("SAST-1").build()), List.of(issue))), "scan", Set.of());
                for (var future : List.of(dastFuture, correlationFuture)) {
                    var timeout = future.getClass().getDeclaredField("timeout");
                    timeout.setAccessible(true);
                    assertEquals(expected(value), timeout.get(future));
                    assertFalse(future.isDone(), "The silent stream must still be initializing");
                }
            }
        }
    }

    @Test
    void programmaticAuditOptionsRetainDefault() {
        assertEquals(AviatorTimeout.DEFAULT, AuditFprOptions.builder().build().getAviatorTimeout());
    }

    private static void parse(Object command, String value) {
        var args = new ArrayList<>(List.of("--av", "app:1"));
        if (!"default".equals(value)) args.addAll(List.of("--aviator-timeout", value));
        new CommandLine(command).parseArgs(args.toArray(String[]::new));
    }

    private static Duration expected(String value) {
        return switch (value) {
            case "1h" -> Duration.ofHours(1);
            case "24h" -> Duration.ofHours(24);
            case "2h30m" -> Duration.ofMinutes(150);
            default -> AviatorTimeout.DEFAULT;
        };
    }

    private static CommandLine commandLine(String name) {
        return new CommandLine(switch (name) {
            case "audit-sast" -> new AviatorSSCSastAuditCommand();
            case "audit" -> new AviatorSSCAuditCommand();
            case "audit-dast" -> new AviatorSSCDastAuditCommand();
            case "correlate-sast-dast" -> new AviatorSSCCorrelateSastDastCommand();
            default -> throw new AssertionError(name);
        });
    }

    private static final class NoopProgressWriter implements IProgressWriter {
        public boolean isMultiLineSupported() { return false; }
        public void writeProgress(String message, Object... args) {}
        public void writeInfo(String message, Object... args) {}
        public void writeInfoWithException(String message, Throwable cause, Object... args) {}
        public void writeWarning(String message, Object... args) {}
        public void writeWarningWithException(String message, Throwable cause, Object... args) {}
        public void clearProgress() {}
        public void close() {}
        public String type() { return "none"; }
    }

    private static final class SilentChannel extends ManagedChannel {
        private boolean shutdown;
        public ManagedChannel shutdown() { shutdown = true; return this; }
        public ManagedChannel shutdownNow() { return shutdown(); }
        public boolean isShutdown() { return shutdown; }
        public boolean isTerminated() { return shutdown; }
        public boolean awaitTermination(long timeout, TimeUnit unit) { return shutdown; }
        @Override
        public String authority() { return "test"; }
        @Override
        public <ReqT, RespT> ClientCall<ReqT, RespT> newCall(
                MethodDescriptor<ReqT, RespT> method, CallOptions options) {
            return new ClientCall<>() {
                public void start(Listener<RespT> listener, Metadata headers) {}
                public void request(int count) {}
                public void cancel(String message, Throwable cause) {}
                public void halfClose() {}
                public void sendMessage(ReqT message) {}
            };
        }
    }
}
