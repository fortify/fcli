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
package com.fortify.cli.aviator.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fortify.aviator.dastaudit.DastAuditClientMessage;
import com.fortify.aviator.dastaudit.DastAuditDecision;
import com.fortify.aviator.dastaudit.DastAuditInitResponse;
import com.fortify.aviator.dastaudit.DastAuditResponse;
import com.fortify.aviator.dastaudit.DastAuditServerMessage;
import com.fortify.aviator.dastaudit.DastAuditServiceGrpc;
import com.fortify.aviator.grpc.AuditResult;
import com.fortify.aviator.grpc.AuditorResponse;
import com.fortify.aviator.grpc.AuditorServiceGrpc;
import com.fortify.aviator.grpc.CorrelationCandidateMatch;
import com.fortify.aviator.grpc.CorrelationClientMessage;
import com.fortify.aviator.grpc.CorrelationDecision;
import com.fortify.aviator.grpc.CorrelationErrorResponse;
import com.fortify.aviator.grpc.CorrelationInitResponse;
import com.fortify.aviator.grpc.CorrelationResponse;
import com.fortify.aviator.grpc.CorrelationServerMessage;
import com.fortify.aviator.grpc.CorrelationServiceGrpc;
import com.fortify.aviator.grpc.CorrelationValidationResponse;
import com.fortify.aviator.grpc.UserPromptRequest;
import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator._common.exception.AviatorStreamTimeoutException;
import com.fortify.cli.aviator.audit.model.AuditOutcome;
import com.fortify.cli.aviator.audit.model.IssueData;
import com.fortify.cli.aviator.audit.model.UserPrompt;
import com.fortify.cli.aviator.config.AviatorTimeout;
import com.fortify.cli.aviator.config.IAviatorLogger;
import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.fpr.Vulnerability;
import com.fortify.cli.common.fpr.dast.DastIssue;
import com.fortify.cli.common.fpr.dast.DastSession;
import com.fortify.cli.common.fpr.utils.SourceDecoders;

import io.grpc.CallOptions;
import io.grpc.ClientCall;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;

class StreamInitializationTimeoutTest {
    private static final IAviatorLogger LOGGER = new IAviatorLogger() {
        public void progress(String format, Object... args) {}
        public void info(String format, Object... args) {}
        public void warn(String format, Object... args) {}
        public void error(String format, Object... args) {}
    };

    @Test
    void initializationWinsAgainstAnAlreadyQueuedTimeout() {
        try (var scheduler = new ManualScheduler()) {
            var expired = new AtomicBoolean();
            var timeout = new StreamInitializationTimeout(scheduler, () -> expired.set(true));
            timeout.arm();
            assertTrue(timeout.initialized());
            scheduler.fire();
            assertFalse(expired.get());
        }
    }

    @Test
    void expiredInitializationRejectsLateResponses() {
        try (var scheduler = new ManualScheduler()) {
            var expired = new AtomicBoolean();
            var timeout = new StreamInitializationTimeout(scheduler, () -> expired.set(true));
            timeout.arm();
            scheduler.fire();
            assertTrue(expired.get());
            assertTrue(timeout.isExpired());
            assertFalse(timeout.initialized());
        }
    }

    @Test
    void closingCancelsInitializationTimeout() {
        try (var scheduler = new ManualScheduler()) {
            var expired = new AtomicBoolean();
            var timeout = new StreamInitializationTimeout(scheduler, () -> expired.set(true));
            timeout.arm();
            timeout.close();
            scheduler.fire();
            assertFalse(expired.get());
            assertFalse(timeout.initialized());
        }
    }

    @Test
    void timeoutIsNotScheduledUntilArmed() {
        try (var scheduler = new ManualScheduler()) {
            var timeout = new StreamInitializationTimeout(scheduler, () -> {});
            assertFalse(scheduler.scheduled());
            timeout.arm();
            assertTrue(scheduler.scheduled());
        }
    }

    @Test
    void responseBeforeArmingDisablesTheTimeout() {
        try (var scheduler = new ManualScheduler()) {
            var timeout = new StreamInitializationTimeout(scheduler, () -> {});
            assertTrue(timeout.initialized());
            timeout.arm();
            assertFalse(scheduler.scheduled());
        }
    }

    @Test
    void missingSchedulerDisablesTheTimeoutWithoutFailing() {
        var timeout = new StreamInitializationTimeout(null, () -> {});
        timeout.arm();
        assertFalse(timeout.isExpired());
        assertTrue(timeout.initialized());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void dastTimeoutOnlyAppliesBeforeInitialization(boolean initialize) {
        try (var scheduler = new ManualScheduler()) {
            var channel = new SilentChannel();
            try (var processor = new DastAuditStreamProcessor(LOGGER,
                    DastAuditServiceGrpc.newStub(channel), scheduler, 0)) {
                var issue = new DastIssue();
                issue.setId("DAST-1");
                var result = processor.process(DastAuditStreamConfig.builder()
                    .token("token").applicationName("app").build(),
                    List.of(new DastAuditWorkItem(new DastSession(), issue)), 1);
                if (initialize) channel.respond(DastAuditServerMessage.newBuilder().setInit(
                    DastAuditInitResponse.newBuilder().setStatus("SUCCESS")).build());
                scheduler.fire();
                if (initialize) {
                    assertFalse(result.isDone());
                    assertFalse(channel.cancelled);
                } else {
                    assertThrows(CompletionException.class, result::join);
                    assertTrue(channel.cancelled);
                    int sent = channel.messages;
                    channel.respond(DastAuditServerMessage.newBuilder().setInit(
                        DastAuditInitResponse.newBuilder().setStatus("SUCCESS")).build());
                    assertEquals(sent, channel.messages, "Late initialization must not submit findings");
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void correlationTimeoutOnlyAppliesBeforeInitialization(boolean initialize) {
        try (var scheduler = new ManualScheduler()) {
            var channel = new SilentChannel();
            try (var processor = new CorrelationStreamProcessor(null, LOGGER,
                    CorrelationServiceGrpc.newStub(channel), scheduler, 0, 30)) {
                var issue = new DastIssue();
                issue.setId("DAST-1");
                issue.setSessionUrl("https://example.com");
                var bucket = new CorrelationStreamProcessor.CorrelationBucketData("SQL Injection",
                    List.of(Vulnerability.builder().instanceID("SAST-1").build()), List.of(issue));
                var result = processor.processCorrelation(new CorrelationStreamConfig("token", "app", null, null, null), List.of(bucket), "scan", Set.of());
                if (initialize) channel.respond(CorrelationServerMessage.newBuilder().setInit(
                    CorrelationInitResponse.newBuilder().setStatus("SUCCESS")).build());
                scheduler.fire();
                if (initialize) {
                    assertFalse(result.isDone());
                    assertFalse(channel.cancelled);
                } else {
                    assertThrows(CompletionException.class, result::join);
                    assertTrue(channel.cancelled);
                    int sent = channel.messages;
                    channel.respond(CorrelationServerMessage.newBuilder().setInit(
                        CorrelationInitResponse.newBuilder().setStatus("SUCCESS")).build());
                    assertEquals(sent, channel.messages, "Late initialization must not submit findings");
                }
            }
        }
    }

    @Test
    void sastInitializationTimeoutReleasesCallingThreadAndCancelsRpc() throws Exception {
        var workers = Executors.newFixedThreadPool(2);
        var caller = Executors.newSingleThreadExecutor();
           try (var context = FcliExecutionContextHolder.pushNew();
               var scheduler = new ManualScheduler();
             var client = AviatorGrpcClientHelper.createClient("127.0.0.1:1", AviatorRequestPolicy.WAIT_FOR_READY)) {
            var channel = new SilentChannel();
            try (var processor = new AviatorStreamProcessor(client, LOGGER,
                    AuditorServiceGrpc.newStub(channel), workers, scheduler, 30, 30,
                    null, SourceDecoders.defaults(), null)) {
                var requests = new ArrayDeque<UserPrompt>();
                requests.add(UserPrompt.builder().issueData(IssueData.builder().instanceID("SAST-1")
                    .accuracy("").confidence("").impact("").likelihood("").probability("").build())
                    .files(new ArrayList<>()).programmingLanguages(Set.of()).build());
                var invocation = caller.submit(() -> processor.processBatchRequests(
                    requests, "app", "build", "ssc-app", "version", "token", List.of()));
                assertTrue(channel.sent.await(5, TimeUnit.SECONDS));
                assertTrue(scheduler.initializationArmed.await(5, TimeUnit.SECONDS));
                assertFalse(invocation.isDone(), "The caller waits for initialization");
                scheduler.fire();
                var result = invocation.get(5, TimeUnit.SECONDS);
                var failure = assertInstanceOf(SastStreamOutcome.Failed.class, result.join());
                assertInstanceOf(AviatorSimpleException.class, failure.failure());
                assertTrue(failure.responses().isEmpty());
                assertTrue(channel.cancelled);
            }
        } finally {
            caller.shutdownNow();
            workers.shutdownNow();
        }
    }

    @Test
    void sastOverallTimeoutCancelsAnInitializedStream() throws Exception {
        var workers = Executors.newFixedThreadPool(2);
        var caller = Executors.newSingleThreadExecutor();
        try (var context = FcliExecutionContextHolder.pushNew();
             var scheduler = new ManualScheduler();
             var client = AviatorGrpcClientHelper.createClient("127.0.0.1:1", AviatorRequestPolicy.WAIT_FOR_READY)) {
            var channel = new SilentChannel();
            try (var processor = new AviatorStreamProcessor(client, LOGGER,
                    AuditorServiceGrpc.newStub(channel), workers, scheduler, 30, 30,
            null, SourceDecoders.defaults(), null, Duration.ofMillis(10))) {
                var requests = new ArrayDeque<UserPrompt>();
                requests.add(UserPrompt.builder().issueData(IssueData.builder().instanceID("SAST-1")
                    .accuracy("").confidence("").impact("").likelihood("").probability("").build())
                    .files(new ArrayList<>()).programmingLanguages(Set.of()).build());
                var invocation = caller.submit(() -> processor.processBatchRequests(
                    requests, "app", "build", "ssc-app", "version", "token", List.of()));
                assertTrue(channel.sent.await(5, TimeUnit.SECONDS));
                channel.respond(AuditorResponse.newBuilder().setStatus("SUCCESS").setRequestId("init").build());

                Thread.sleep(20);
                scheduler.fire(Duration.ofMillis(10));

                var result = invocation.get(5, TimeUnit.SECONDS);
                var failure = assertThrows(CompletionException.class, result::join);
                assertTrue(failure.getCause().getMessage().contains("timed out"));
                assertTrue(channel.cancelled);
            }
        } finally {
            caller.shutdownNow();
            workers.shutdownNow();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "1h", "24h", "2h30m"})
    void sastClientPropagatesTimeoutToTheOverallDeadline(String value) throws Exception {
        Duration expected = switch (value) {
            case "1h" -> Duration.ofHours(1);
            case "24h" -> Duration.ofHours(24);
            case "2h30m" -> Duration.ofMinutes(150);
            default -> AviatorTimeout.DEFAULT;
        };
        var caller = Executors.newSingleThreadExecutor();
        var channel = new SilentChannel();
        try (var scheduler = new ManualScheduler();
             var client = new AviatorGrpcClient(channel, 30, LOGGER, 30, AviatorRequestPolicy.WAIT_FOR_READY, null)) {
            var schedulerField = AviatorGrpcClient.class.getDeclaredField("pingScheduler");
            schedulerField.setAccessible(true);
            var originalScheduler = client.getPingScheduler();
            schedulerField.set(client, scheduler);
            originalScheduler.shutdownNow();
            var requests = new ArrayDeque<UserPrompt>();
            requests.add(UserPrompt.builder().issueData(IssueData.builder().instanceID("SAST-1")
                .accuracy("").confidence("").impact("").likelihood("").probability("").build())
                .files(new ArrayList<>()).programmingLanguages(Set.of()).build());
            var invocation = caller.submit(() -> "default".equals(value)
                ? client.processBatchRequests(requests, "app", "build", "ssc-app", "version", "token",
                    null, List.of(), SourceDecoders.defaults(), null)
                : client.processBatchRequests(requests, "app", "build", "ssc-app", "version", "token",
                    null, List.of(), SourceDecoders.defaults(), null, expected));
            assertTrue(channel.sent.await(5, TimeUnit.SECONDS));
            assertTrue(scheduler.initializationArmed.await(5, TimeUnit.SECONDS));
            long remaining = scheduler.overallDelayNanos;
            assertTrue(remaining <= expected.toNanos() && remaining > expected.minusSeconds(5).toNanos(),
                "The overall timer must use the requested duration, not the initialization timeout");
            assertFalse(invocation.isDone());
            scheduler.fire();
            var failure = assertInstanceOf(SastStreamOutcome.Failed.class, invocation.get(5, TimeUnit.SECONDS).join());
            assertInstanceOf(AviatorSimpleException.class, failure.failure());
            assertTrue(failure.failure().getMessage().contains("initialization timed out"));
            assertTrue(channel.cancelled);
        } finally {
            caller.shutdownNow();
        }
    }

    @Test
    void dastOverallTimeoutCancelsAnInitializedStream() throws Exception {
        try (var scheduler = new ManualScheduler()) {
            var channel = new SilentChannel();
            try (var processor = new DastAuditStreamProcessor(LOGGER,
                    DastAuditServiceGrpc.newStub(channel), scheduler, 0, Duration.ofMillis(10))) {
                var issue = new DastIssue();
                issue.setId("DAST-1");
                var result = processor.process(DastAuditStreamConfig.builder()
                    .token("token").applicationName("app").build(),
                    List.of(new DastAuditWorkItem(new DastSession(), issue)), 1);
                assertTrue(channel.started.await(5, TimeUnit.SECONDS));
                channel.respond(DastAuditServerMessage.newBuilder().setInit(
                    DastAuditInitResponse.newBuilder().setStatus("SUCCESS")).build());

                Thread.sleep(20);
                scheduler.fire(Duration.ofMillis(10));

                var failure = assertThrows(CompletionException.class, result::join);
                assertTrue(failure.getCause().getMessage().contains("timed out"));
                assertTrue(channel.cancelled);
            }
        }
    }

    @Test
    void correlationOverallTimeoutCancelsAnInitializedStream() throws Exception {
        try (var scheduler = new ManualScheduler()) {
            var channel = new SilentChannel();
            try (var processor = new CorrelationStreamProcessor(null, LOGGER,
                    CorrelationServiceGrpc.newStub(channel), scheduler, 0, 30, Duration.ofMillis(10))) {
                var issue = new DastIssue();
                issue.setId("DAST-1");
                issue.setSessionUrl("https://example.com");
                var bucket = new CorrelationStreamProcessor.CorrelationBucketData("SQL Injection",
                    List.of(Vulnerability.builder().instanceID("SAST-1").build()), List.of(issue));
                var result = processor.processCorrelation(
                    new CorrelationStreamConfig("token", "app", null, null, null),
                    List.of(bucket), "scan", Set.of());
                assertTrue(channel.started.await(5, TimeUnit.SECONDS));
                channel.respond(CorrelationServerMessage.newBuilder().setInit(
                    CorrelationInitResponse.newBuilder().setStatus("SUCCESS")).build());

                Thread.sleep(20);
                scheduler.fire(Duration.ofMillis(10));

                var failure = assertThrows(CompletionException.class, result::join);
                assertTrue(failure.getCause().getMessage().contains("timed out"));
                assertTrue(channel.cancelled);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sastInitializationTimeoutReleasesCallerOnRealChannel(boolean silentServer) throws Exception {
        var workers = Executors.newFixedThreadPool(2);
        var caller = Executors.newSingleThreadExecutor();
           try (var context = FcliExecutionContextHolder.pushNew();
               var scheduler = new ManualScheduler();
             var silent = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
             var client = AviatorGrpcClientHelper.createClient("127.0.0.1:1", AviatorRequestPolicy.WAIT_FOR_READY)) {
            // Unreachable port: wait-for-ready keeps the call queued. Silent socket: connects, never answers.
            int port = silentServer ? silent.getLocalPort() : 1;
            var channel = NettyChannelBuilder.forAddress("127.0.0.1", port).usePlaintext().build();
            try (var processor = new AviatorStreamProcessor(client, LOGGER,
                    AuditorServiceGrpc.newStub(channel).withWaitForReady(), workers, scheduler, 30, 30,
                    null, SourceDecoders.defaults(), null)) {
                var requests = new ArrayDeque<UserPrompt>();
                requests.add(UserPrompt.builder().issueData(IssueData.builder().instanceID("SAST-1").build()).build());
                var invocation = caller.submit(() -> processor.processBatchRequests(
                    requests, "app", "build", "ssc-app", "version", "token", List.of()));
                assertTrue(scheduler.initializationArmed.await(5, TimeUnit.SECONDS));
                assertFalse(invocation.isDone(), "The caller waits for initialization");
                scheduler.fire();
                var result = invocation.get(10, TimeUnit.SECONDS);
                var failure = assertInstanceOf(SastStreamOutcome.Failed.class, result.join());
                assertInstanceOf(AviatorSimpleException.class, failure.failure());
                assertTrue(failure.failure().getMessage().contains("initialization timed out"));
                assertTrue(failure.responses().isEmpty());
            } finally {
                channel.shutdownNow();
            }
        } finally {
            caller.shutdownNow();
            workers.shutdownNow();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "no-payload", "mismatch"})
    void sastTimeoutSnapshotsOnlyCompletedAuditsAndStopsProcessing(String shape) throws Exception {
        boolean completed = !"none".equals(shape);
        var workers = Executors.newSingleThreadExecutor();
        var caller = Executors.newSingleThreadExecutor();
        try (var context = FcliExecutionContextHolder.pushNew();
             var scheduler = new ManualScheduler();
             var client = AviatorGrpcClientHelper.createClient("127.0.0.1:1", AviatorRequestPolicy.WAIT_FOR_READY)) {
            var channel = new SilentChannel();
            try (var processor = new AviatorStreamProcessor(client, LOGGER,
                    AuditorServiceGrpc.newStub(channel), workers, scheduler, 30, 30,
                    null, SourceDecoders.defaults(), null, Duration.ofSeconds(1))) {
                var requests = new ArrayDeque<UserPrompt>();
                for (int i = 1; i <= 3; i++) {
                    requests.add(UserPrompt.builder().issueData(IssueData.builder().instanceID("SAST-" + i)
                        .accuracy("").confidence("").impact("").likelihood("").probability("").build())
                        .files(new ArrayList<>()).programmingLanguages(Set.of()).build());
                }
                var invocation = caller.submit(() -> processor.processBatchRequests(
                    requests, "app", "build", "ssc-app", "version", "token", List.of()));
                channel.next(UserPromptRequest.class, UserPromptRequest::hasInit);
                channel.respond(AuditorResponse.newBuilder().setStatus("SUCCESS").setRequestId("init").build());
                var first = channel.next(UserPromptRequest.class, UserPromptRequest::hasAudit).getAudit();
                var second = channel.next(UserPromptRequest.class, UserPromptRequest::hasAudit).getAudit();
                var late = channel.next(UserPromptRequest.class, UserPromptRequest::hasAudit).getAudit();
                if (completed) {
                    channel.respond(AuditorResponse.newBuilder().setStatus("SUCCESS")
                        .setRequestId(first.getRequestId()).setIssueId("SAST-1")
                        .setAuditResult(AuditResult.newBuilder().setTagValue("Exploitable")).build());
                    var invalid = AuditorResponse.newBuilder().setStatus("SUCCESS")
                        .setRequestId(second.getRequestId()).setIssueId("SAST-2");
                    if ("mismatch".equals(shape)) {
                        invalid.setIssueId("WRONG").setAuditResult(AuditResult.newBuilder().setTagValue("Exploitable"));
                    }
                    channel.respond(invalid.build());
                }
                Thread.sleep(1100);
                scheduler.fireOverall();
                var future = invocation.get(5, TimeUnit.SECONDS);
                var error = assertThrows(CompletionException.class, future::join);
                var partial = ((AviatorStreamTimeoutException) error.getCause()).getPartialResult(AuditOutcome.class);
                assertEquals(completed ? Set.of("SAST-1") : Set.of(), partial.getAuditResponses().keySet());
                assertTrue(channel.cancelled);
                var attemptField = AviatorStreamProcessor.class.getDeclaredField("activeAttempt");
                attemptField.setAccessible(true);
                var attempt = attemptField.get(processor);
                var taskField = attempt.getClass().getDeclaredField("processingTask");
                taskField.setAccessible(true);
                assertTrue(((Future<?>) taskField.get(attempt)).isCancelled());
                workers.submit(() -> {}).get(5, TimeUnit.SECONDS);
                channel.respond(AuditorResponse.newBuilder().setStatus("SUCCESS")
                    .setRequestId(late.getRequestId()).setIssueId("SAST-3")
                    .setAuditResult(AuditResult.newBuilder().setTagValue("Exploitable")).build());
                assertEquals(completed ? 1 : 0, partial.getAuditResponses().size(), "Late responses cannot alter the snapshot");
                assertThrows(UnsupportedOperationException.class, () -> partial.getAuditResponses().clear());
            }
        } finally {
            caller.shutdownNow();
            workers.shutdownNow();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"success", "no-decision", "mismatch", "skipped", "failed"})
    void dastTimeoutSnapshotsOnlyValidCompletedDecisions(String shape) throws Exception {
        try (var scheduler = new ManualScheduler()) {
            var channel = new SilentChannel();
            try (var processor = new DastAuditStreamProcessor(LOGGER,
                    DastAuditServiceGrpc.newStub(channel), scheduler, 0, Duration.ofSeconds(1))) {
                var first = new DastIssue();
                first.setId("DAST-1");
                var second = new DastIssue();
                second.setId("DAST-2");
                var future = processor.process(DastAuditStreamConfig.builder().token("t").applicationName("app").build(),
                    List.of(new DastAuditWorkItem(new DastSession(), first), new DastAuditWorkItem(new DastSession(), second)), 2);
                channel.respond(DastAuditServerMessage.newBuilder().setInit(
                    DastAuditInitResponse.newBuilder().setStatus("SUCCESS").setReservedQuota(2)).build());
                var request = channel.next(DastAuditClientMessage.class, DastAuditClientMessage::hasAudit).getAudit();
                var late = channel.next(DastAuditClientMessage.class, DastAuditClientMessage::hasAudit).getAudit();
                var response = DastAuditResponse.newBuilder().setRequestId(request.getRequestId())
                    .setDastIssueId("mismatch".equals(shape) ? "WRONG" : "DAST-1")
                    .setStatus("skipped".equals(shape) ? "SKIPPED" : "failed".equals(shape) ? "FAILED" : "SUCCESS");
                if (!"no-decision".equals(shape)) response.setDecision(DastAuditDecision.newBuilder().setTruePositive(true));
                channel.respond(DastAuditServerMessage.newBuilder().setAudit(response).build());
                Thread.sleep(1100);
                scheduler.fireOverall();
                var error = assertThrows(CompletionException.class, future::join);
                var partial = ((AviatorStreamTimeoutException) error.getCause()).getPartialResult(DastAuditStreamResult.class);
                assertEquals("success".equals(shape) ? 1 : 0, partial.results().size());
                assertEquals(2, partial.reservedQuota());
                assertTrue(channel.cancelled);
                channel.respond(DastAuditServerMessage.newBuilder().setAudit(DastAuditResponse.newBuilder()
                    .setRequestId(late.getRequestId()).setStatus("SUCCESS").setDecision(DastAuditDecision.newBuilder())).build());
                assertEquals("success".equals(shape) ? 1 : 0, partial.results().size());
                assertThrows(UnsupportedOperationException.class, () -> partial.results().clear());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"confirmed", "rejected", "no-decision", "failed-with-decision", "mismatch", "no-sast", "candidate"})
    void correlationTimeoutPersistsOnlyFinalSuccessfulValidationDecisions(String shape) throws Exception {
        try (var scheduler = new ManualScheduler()) {
            var channel = new SilentChannel();
            try (var processor = new CorrelationStreamProcessor(null, LOGGER,
                    CorrelationServiceGrpc.newStub(channel), scheduler, 0, 30, Duration.ofSeconds(1))) {
                var first = new DastIssue();
                first.setId("DAST-1");
                first.setSessionUrl("https://example.com");
                var second = new DastIssue();
                second.setId("DAST-2");
                second.setSessionUrl(first.getSessionUrl());
                var sasts = new ArrayList<Vulnerability>();
                sasts.add(Vulnerability.builder().instanceID("SAST-1").build());
                if ("candidate".equals(shape)) sasts.add(Vulnerability.builder().instanceID("SAST-2").build());
                var bucket = new CorrelationStreamProcessor.CorrelationBucketData("SQL Injection", sasts, List.of(first, second));
                var future = processor.processCorrelation(
                    new CorrelationStreamConfig("t", "app", null, null, null), List.of(bucket), "scan");
                channel.respond(CorrelationServerMessage.newBuilder().setInit(
                    CorrelationInitResponse.newBuilder().setStatus("SUCCESS")).build());
                var request = channel.next(CorrelationClientMessage.class, CorrelationClientMessage::hasCorrelation).getCorrelation();
                channel.respond(CorrelationServerMessage.newBuilder().setCorrelation(CorrelationResponse.newBuilder()
                    .setRequestId(request.getRequestId()).setSastId("SAST-1").setStatus("OK")
                    .addMatches(CorrelationCandidateMatch.newBuilder().setUrl(first.getSessionUrl()))).build());
                CorrelationValidationResponse late = null;
                if (!"candidate".equals(shape)) {
                    var validation = channel.next(CorrelationClientMessage.class, CorrelationClientMessage::hasValidation).getValidation();
                    var pending = channel.next(CorrelationClientMessage.class, CorrelationClientMessage::hasValidation).getValidation();
                    var response = CorrelationValidationResponse.newBuilder().setRequestId(validation.getRequestId())
                        .setSastId("SAST-1").setStatus("failed-with-decision".equals(shape) ? "FAILED" : "OK");
                    if ("mismatch".equals(shape)) response.setDastId("WRONG");
                    if ("no-sast".equals(shape)) response.clearSastId();
                    if (!"no-decision".equals(shape)) response.setDecision(CorrelationDecision.newBuilder()
                        .setConfirmed("confirmed".equals(shape)));
                    channel.respond(CorrelationServerMessage.newBuilder().setValidation(response).build());
                    late = CorrelationValidationResponse.newBuilder().setRequestId(pending.getRequestId())
                        .setSastId("SAST-1").setStatus("OK").setDecision(CorrelationDecision.newBuilder().setConfirmed(true)).build();
                }
                Thread.sleep(1100);
                scheduler.fireOverall();
                var error = assertThrows(CompletionException.class, future::join);
                var partial = ((AviatorStreamTimeoutException) error.getCause()).getPartialResult(CorrelationResult.class);
                int confirmed = "confirmed".equals(shape) ? 1 : 0;
                int rejected = "rejected".equals(shape) ? 1 : 0;
                assertEquals(confirmed, partial.confirmedPairs().size());
                assertEquals(rejected, partial.rejectedPairs().size());
                assertEquals(List.of("no-decision", "failed-with-decision", "mismatch", "no-sast").contains(shape) ? 1 : 0,
                    partial.failedValidationResponses());
                assertTrue(channel.cancelled);
                if (late != null) channel.respond(CorrelationServerMessage.newBuilder().setValidation(late).build());
                assertEquals(confirmed, partial.confirmedPairs().size());
                assertEquals(rejected, partial.rejectedPairs().size());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "1h", "24h", "2h30m"})
    void dastReconnectRetainsTheConfiguredOperationDeadline(String value) throws Exception {
        var timeout = configuredTimeout(value);
        try (var scheduler = new ManualScheduler()) {
            var channel = new SilentChannel();
            try (var processor = new DastAuditStreamProcessor(LOGGER,
                    DastAuditServiceGrpc.newStub(channel), scheduler, 0, timeout)) {
                var issue = new DastIssue();
                issue.setId("DAST-1");
                var future = processor.process(DastAuditStreamConfig.builder().token("unused").applicationName("app").build(),
                    List.of(new DastAuditWorkItem(new DastSession(), issue)), 1);
                var deadline = (StreamDeadline<?>) future;
                var clock = controlClock(deadline);
                long started = clock.get();
                channel.next(DastAuditClientMessage.class, DastAuditClientMessage::hasInit);
                channel.respond(DastAuditServerMessage.newBuilder().setInit(
                    DastAuditInitResponse.newBuilder().setStatus("SUCCESS")).build());
                channel.next(DastAuditClientMessage.class, DastAuditClientMessage::hasAudit);
                clock.set(started + timeout.dividedBy(2).toNanos());
                channel.fail(Status.UNAVAILABLE);
                scheduler.fireRetry();
                channel.next(DastAuditClientMessage.class, DastAuditClientMessage::hasInit);
                assertSame(deadline, processorDeadline(processor, "resultFuture"));
                assertEquals(1, scheduler.overallTimers, "Reconnect must not arm a new overall timeout");
                clock.set(started + timeout.toNanos());
                scheduler.fireOverall();
                assertTrue(assertThrows(CompletionException.class, future::join).getCause()
                    instanceof AviatorStreamTimeoutException);
                assertTrue(channel.cancelled);
                int messages = channel.messages;
                scheduler.fireRetry();
                assertEquals(messages, channel.messages, "Expired reconnect must not submit more work");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "1h", "24h", "2h30m"})
    void correlationRequestRetryRetainsTheConfiguredOperationDeadline(String value) throws Exception {
        var timeout = configuredTimeout(value);
        try (var scheduler = new ManualScheduler()) {
            var channel = new SilentChannel();
            try (var processor = new CorrelationStreamProcessor(null, LOGGER,
                    CorrelationServiceGrpc.newStub(channel), scheduler, 0, 30, timeout)) {
                var issue = new DastIssue();
                issue.setId("DAST-1");
                issue.setSessionUrl("https://example.com");
                var bucket = new CorrelationStreamProcessor.CorrelationBucketData("SQL Injection",
                    List.of(Vulnerability.builder().instanceID("SAST-1").build()), List.of(issue));
                var future = processor.processCorrelation(
                    new CorrelationStreamConfig("unused", "app", null, null, null), List.of(bucket), "scan");
                var deadline = (StreamDeadline<?>) future;
                var clock = controlClock(deadline);
                long started = clock.get();
                channel.respond(CorrelationServerMessage.newBuilder().setInit(
                    CorrelationInitResponse.newBuilder().setStatus("SUCCESS")).build());
                var request = channel.next(CorrelationClientMessage.class, CorrelationClientMessage::hasCorrelation).getCorrelation();
                clock.set(started + timeout.dividedBy(2).toNanos());
                channel.respond(CorrelationServerMessage.newBuilder().setError(CorrelationErrorResponse.newBuilder()
                    .setRequestId(request.getRequestId()).setStatus("SERVER_BUSY")).build());
                scheduler.fireRetry();
                var retry = channel.next(CorrelationClientMessage.class, CorrelationClientMessage::hasCorrelation).getCorrelation();
                assertEquals(request.getRequestId(), retry.getRequestId());
                assertSame(deadline, processorDeadline(processor, "resultFuture"));
                assertEquals(1, scheduler.overallTimers, "Request retry must not arm a new overall timeout");
                clock.set(started + timeout.toNanos());
                scheduler.fireOverall();
                assertTrue(assertThrows(CompletionException.class, future::join).getCause()
                    instanceof AviatorStreamTimeoutException);
                assertTrue(channel.cancelled);
                int messages = channel.messages;
                scheduler.fireRetry();
                assertEquals(messages, channel.messages, "Expired request retry must not submit more work");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "1h", "24h", "2h30m"})
    void sastReconnectBackoffRetainsTheConfiguredOperationDeadline(String value) throws Exception {
        var timeout = configuredTimeout(value);
        var retryStarted = new CountDownLatch(1);
        var retryLogger = new IAviatorLogger() {
            public void progress(String format, Object... args) {}
            public void info(String format, Object... args) {}
            public void warn(String format, Object... args) {
                if (format.startsWith("WARN: Retrying stream connection")) retryStarted.countDown();
            }
            public void error(String format, Object... args) {}
        };
        var workers = Executors.newFixedThreadPool(2);
        var caller = Executors.newSingleThreadExecutor();
        var channel = new SilentChannel();
        try (var scheduler = new ManualScheduler();
             var client = new AviatorGrpcClient(channel, 30, retryLogger, 0, AviatorRequestPolicy.WAIT_FOR_READY, null);
             var processor = new AviatorStreamProcessor(client, retryLogger,
                 AuditorServiceGrpc.newStub(channel), workers, scheduler, 30, 30,
                 null, SourceDecoders.defaults(), null, timeout)) {
            var requests = new ArrayDeque<UserPrompt>();
            requests.add(UserPrompt.builder().issueData(IssueData.builder().instanceID("SAST-1")
                .accuracy("").confidence("").impact("").likelihood("").probability("").build())
                .files(new ArrayList<>()).programmingLanguages(Set.of()).build());
            var invocation = caller.submit(() -> processor.processBatchRequests(
                requests, "app", "build", "ssc-app", "version", "unused", List.of()));
            channel.next(UserPromptRequest.class, UserPromptRequest::hasInit);
            var deadline = processorDeadline(processor, "activeResultFuture");
            var clock = controlClock(deadline);
            long started = clock.get();
            channel.respond(AuditorResponse.newBuilder().setStatus("SUCCESS").setRequestId("init").build());
            channel.next(UserPromptRequest.class, UserPromptRequest::hasAudit);
            clock.set(started + timeout.dividedBy(2).toNanos());
            channel.fail(Status.UNAVAILABLE);
            assertTrue(retryStarted.await(5, TimeUnit.SECONDS));
            assertSame(deadline, processorDeadline(processor, "activeResultFuture"));
            assertEquals(1, scheduler.overallTimers, "Reconnect backoff must not arm a new overall timeout");
            clock.set(started + timeout.toNanos());
            scheduler.fireOverall();
            var future = invocation.get(5, TimeUnit.SECONDS);
            assertTrue(assertThrows(CompletionException.class, future::join).getCause()
                instanceof AviatorStreamTimeoutException);
            workers.submit(() -> {}).get(5, TimeUnit.SECONDS);
            assertEquals(2, channel.messages, "Expiry during backoff must prevent another stream initialization");
            assertTrue(channel.cancelled);
        } finally {
            caller.shutdownNow();
            workers.shutdownNow();
        }
    }

    private static Duration configuredTimeout(String value) {
        return switch (value) {
            case "1h" -> Duration.ofHours(1);
            case "24h" -> Duration.ofHours(24);
            case "2h30m" -> Duration.ofMinutes(150);
            default -> AviatorTimeout.DEFAULT;
        };
    }

    private static StreamDeadline<?> processorDeadline(Object processor, String fieldName) throws Exception {
        var field = processor.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return (StreamDeadline<?>) field.get(processor);
    }

    /** Controls the existing deadline clock without changing production constructors or waiting in real time. */
    private static AtomicLong controlClock(StreamDeadline<?> deadline) throws Exception {
        var started = StreamDeadline.class.getDeclaredField("started");
        started.setAccessible(true);
        var clock = new AtomicLong(started.getLong(deadline));
        var nanoTime = StreamDeadline.class.getDeclaredField("nanoTime");
        nanoTime.setAccessible(true);
        nanoTime.set(deadline, (LongSupplier) clock::get);
        return clock;
    }

    private static final class ManualScheduler extends ScheduledThreadPoolExecutor implements AutoCloseable {
        private final Map<Long, Runnable> tasks = new ConcurrentHashMap<>();
        private final CountDownLatch armed = new CountDownLatch(1);
        private final CountDownLatch initializationArmed = new CountDownLatch(1);
        private Runnable firstTask;
        private long overallDelayNanos;
        private int overallTimers;
        private Runnable retryTask;
        ManualScheduler() { super(1); }
        @Override
        public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
            long delayNanos = unit.toNanos(delay);
            if (unit == TimeUnit.NANOSECONDS) overallTimers++;
            if (unit == TimeUnit.MILLISECONDS) retryTask = command;
            if (firstTask == null) {
                firstTask = command;
                overallDelayNanos = delayNanos;
            }
            tasks.put(delayNanos, command);
            armed.countDown();
            if (delayNanos == TimeUnit.SECONDS.toNanos(30)) initializationArmed.countDown();
            return super.schedule(command, 1, TimeUnit.DAYS);
        }
        void fire() { fire(Duration.ofSeconds(30)); }
        void fireOverall() { firstTask.run(); }
        void fireRetry() {
            assertTrue(retryTask != null, "Expected a scheduled retry");
            retryTask.run();
        }
        void fire(Duration delay) {
            long target = delay.toNanos();
            tasks.entrySet().stream()
                .min((left, right) -> Long.compare(
                    Math.abs(left.getKey() - target), Math.abs(right.getKey() - target)))
                .orElseThrow()
                .getValue()
                .run();
        }
        boolean scheduled() { return !tasks.isEmpty(); }
        @Override
        public void close() { shutdownNow(); }
    }

    private static final class SilentChannel extends ManagedChannel {
        private boolean shutdown;
        public ManagedChannel shutdown() { shutdown = true; return this; }
        public ManagedChannel shutdownNow() { return shutdown(); }
        public boolean isShutdown() { return shutdown; }
        public boolean isTerminated() { return shutdown; }
        public boolean awaitTermination(long timeout, TimeUnit unit) { return shutdown; }
        private ClientCall.Listener<Object> listener;
        private volatile boolean cancelled;
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch sent = new CountDownLatch(1);
        private int messages;
        private final BlockingQueue<Object> requests = new LinkedBlockingQueue<>();
        @Override
        public String authority() { return "test"; }
        @Override
        @SuppressWarnings("unchecked")
        public <ReqT, RespT> ClientCall<ReqT, RespT> newCall(
                MethodDescriptor<ReqT, RespT> method, CallOptions options) {
            return new ClientCall<>() {
                public void start(Listener<RespT> responseListener, Metadata headers) {
                    listener = (Listener<Object>) responseListener;
                    started.countDown();
                }
                public void request(int count) {}
                public void cancel(String message, Throwable cause) {
                    cancelled = true;
                    listener.onClose(Status.CANCELLED.withCause(cause), new Metadata());
                }
                public void halfClose() {}
                public void sendMessage(ReqT message) { requests.add(message); messages++; sent.countDown(); }
            };
        }
        void respond(Object response) { listener.onMessage(response); }
        void fail(Status status) { listener.onClose(status, new Metadata()); }
        <T> T next(Class<T> type, Predicate<T> filter) throws InterruptedException {
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < until) {
                var message = requests.poll(100, TimeUnit.MILLISECONDS);
                if (type.isInstance(message) && filter.test(type.cast(message))) return type.cast(message);
            }
            throw new AssertionError("Expected request not received: " + type.getSimpleName());
        }
    }
}
