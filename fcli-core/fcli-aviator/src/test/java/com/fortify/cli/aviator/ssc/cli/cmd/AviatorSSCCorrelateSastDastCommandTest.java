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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fortify.cli.aviator._common.exception.AviatorStreamTimeoutException;
import com.fortify.cli.aviator._common.session.user.helper.AviatorUserSessionDescriptor;
import com.fortify.cli.aviator.config.AviatorLoggerImpl;
import com.fortify.cli.aviator.grpc.CorrelatedPair;
import com.fortify.cli.aviator.grpc.CorrelationResult;
import com.fortify.cli.aviator.ssc.helper.SastFprCorrelationRecorder;
import com.fortify.cli.common.cli.mixin.ICommandAware;
import com.fortify.cli.common.cli.util.FcliCommandSpecHelper;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.progress.helper.IProgressWriter;
import com.fortify.cli.common.rest.unirest.UnirestHelper;
import com.fortify.cli.common.rest.unirest.config.UnirestJsonHeaderConfigurer;
import com.fortify.cli.common.rest.unirest.config.UnirestUnexpectedHttpResponseConfigurer;
import com.fortify.cli.ssc.appversion.helper.SSCAppVersionDescriptor;
import com.sun.net.httpserver.HttpServer;

import kong.unirest.UnirestInstance;
import picocli.CommandLine;

class AviatorSSCCorrelateSastDastCommandTest {
    @TempDir Path tempDir;

    @ParameterizedTest
    @CsvSource({"both,none", "both,http-error", "both,missing-id", "rejected,none", "empty,none", "empty,http-error"})
    void partialTimeoutUploadsFinalPairsOnlyAndAlwaysEmitsNonzeroTimeout(String shape, String failure) throws Exception {
        Path fpr = tempDir.resolve("merged.fpr");
        try (var zip = FileSystems.newFileSystem(fpr, Map.of("create", "true"))) {
            Files.writeString(zip.getPath("/audit.fvdl"), "<FVDL/>");
            Files.writeString(zip.getPath("/webinspect.xml"), """
                <ScanResults><Session><Issues><Issue id="D1"/><Issue id="D2"/><Issue id="D3"/></Issues></Session></ScanResults>
                """);
            Files.writeString(zip.getPath("/audit.xml"), """
                <Audit xmlns="xmlns://www.fortify.com/schema/audit"><IssueList>
                  <Issue instanceId="S1" revision="7" suppressed="false">
                    <Tag id="human"><Value>unchanged</Value></Tag>
                    <Tag id="7A3B5C9D-1E2F-4A8B-9C0D-E1F2A3B4C5D6"><Value>CORRELATED::OLD</Value></Tag>
                  </Issue>
                </IssueList></Audit>
                """);
        }
        byte[] before = Files.readAllBytes(fpr);
        var partial = CorrelationResult.builder().submittedCorrelationRequests(1).successfulCorrelationResponses(1)
            .confirmedPairs("both".equals(shape) ? List.of(new CorrelatedPair("S1", "D1", "scan", "HIGH", "yes")) : List.of())
            .rejectedPairs(!"empty".equals(shape) ? List.of(new CorrelatedPair("S1", "D2", "scan", "HIGH", "no")) : List.of())
            .build();
        var appVersion = new SSCAppVersionDescriptor();
        appVersion.setVersionId("42");
        appVersion.setApplicationName("app");
        appVersion.setVersionName("1");
        var uploads = new AtomicInteger();
        var timestamps = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/api/v1/projectVersions/42/artifacts", exchange -> {
            uploads.incrementAndGet();
            var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
            assertTrue(body.contains("audit.fvdl"), "Correlation uploads must retain the SAST engine");
            assertTrue(body.contains("webinspect.xml"), "Correlation uploads must retain the DAST engine");
            byte[] response = ("missing-id".equals(failure) ? "{\"data\":{}}" : "{\"data\":{\"id\":\"123\"}}")
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders("http-error".equals(failure) ? 500 : 200, response.length);
            try (var out = exchange.getResponseBody()) { out.write(response); }
        });
        server.createContext("/api/v1/attributeDefinitions", exchange -> {
            timestamps.incrementAndGet();
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        server.start();
        try (var unirest = UnirestHelper.createUnirestInstance(instance -> {
            UnirestJsonHeaderConfigurer.configure(instance);
            UnirestUnexpectedHttpResponseConfigurer.configure(instance);
            instance.config().defaultBaseUrl("http://localhost:" + server.getAddress().getPort());
        })) {
            var progress = new NoopProgressWriter();
            var command = new AviatorSSCCorrelateSastDastCommand() {
                @Override public UnirestInstance getUnirestInstance() { return unirest; }
                @Override public JsonNode getJsonNode(UnirestInstance instance) {
                    var processor = new CorrelationProcessor(instance, new AviatorLoggerImpl(progress),
                        progress, appVersion, new AviatorUserSessionDescriptor());
                    var snapshot = processor.handleTimeout(new AviatorStreamTimeoutException("expired", partial));
                    return processor.finishCorrelation(fpr, snapshot);
                }
            };
            var cli = new CommandLine(command);
            cli.parseArgs("--av", "app:1", "--progress", "none");
            FcliCommandSpecHelper.getAllUserObjectsStream(cli.getCommandSpec()).forEach(object -> {
                if (object instanceof ICommandAware aware) aware.setCommandSpec(cli.getCommandSpec());
            });
            var records = new ArrayList<ObjectNode>();
            command.setRecordConsumer(records::add, true);

            assertEquals(1, command.call());
            assertEquals(1, records.size());
            var result = records.get(0);
            assertEquals("TIMEOUT", result.path("__action__").asText());
            assertEquals("TIMEOUT", command.getActionCommandResult());
            String message = result.path("operation").path("correlate").path("message").asText();
            assertTrue(message.contains("TIMEOUT"));
            boolean empty = "empty".equals(shape);
            assertEquals(empty ? 0 : 1, uploads.get());
            assertEquals(0, timestamps.get(), "A timeout must not publish a completed-correlation timestamp");
            if (!empty && "none".equals(failure)) {
                assertEquals("123", result.path("artifactId").asText());
            } else {
                assertTrue(result.path("artifactId").isNull());
            }
            if (!empty && !"none".equals(failure)) assertTrue(message.contains("write/upload to SSC failed"), message);
            if (empty) {
                assertArrayEquals(before, Files.readAllBytes(fpr), "No finalized pairs must leave the FPR unchanged");
            } else {
                assertEquals("both".equals(shape) ? Set.of("S1::OLD", "S1::D1", "S1::D2") : Set.of("S1::OLD", "S1::D2"),
                    SastFprCorrelationRecorder.readTriedPairKeys(fpr));
                try (var zip = FileSystems.newFileSystem(fpr)) {
                    String audit = Files.readString(zip.getPath("/audit.xml"));
                    assertTrue(audit.contains("unchanged"), "Existing human audit values must survive partial correlation");
                    assertFalse(audit.contains("D3"));
                    assertFalse(audit.contains("TIMEOUT"), "No timeout marker is written to the FPR");
                }
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    void acceptsSscRefreshOptions() {
        var commandLine = new CommandLine(new AviatorSSCCorrelateSastDastCommand());

        var parseResult = commandLine.parseArgs(
            "--av", "test:1.0", "--no-refresh", "--refresh-timeout", "2m");

        assertFalse(parseResult.matchedOptionValue("--refresh", true));
        assertEquals("2m", parseResult.matchedOptionValue("--refresh-timeout", null));
    }

    @Test
    void unwrapsSimpleExceptionFromExecutionException() {
        var cause = new FcliSimpleException("server busy");
        var ex = AviatorSSCCorrelateSastDastCommand.toCorrelationException(new ExecutionException(cause));
        assertSame(cause, ex);
    }

    @Test
    void wrapsOtherCausesAsSimpleException() {
        var ex = AviatorSSCCorrelateSastDastCommand.toCorrelationException(
            new ExecutionException(new IllegalStateException("boom")));
        assertEquals("boom", ex.getMessage());
        assertFalse(ex.getStackTraceString().contains("IllegalStateException"));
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
        public String type() { return "test"; }
    }
}