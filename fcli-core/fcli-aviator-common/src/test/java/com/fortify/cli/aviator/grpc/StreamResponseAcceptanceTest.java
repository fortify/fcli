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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import com.fortify.aviator.dastaudit.DastAuditClientMessage;
import com.fortify.aviator.dastaudit.DastAuditDecision;
import com.fortify.aviator.dastaudit.DastAuditErrorResponse;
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
import com.fortify.aviator.grpc.CorrelationInitResponse;
import com.fortify.aviator.grpc.CorrelationResponse;
import com.fortify.aviator.grpc.CorrelationServerMessage;
import com.fortify.aviator.grpc.CorrelationServiceGrpc;
import com.fortify.aviator.grpc.CorrelationValidationResponse;
import com.fortify.aviator.grpc.UserPromptRequest;
import com.fortify.cli.aviator._common.exception.AviatorStreamTimeoutException;
import com.fortify.cli.aviator.audit.model.IssueData;
import com.fortify.cli.aviator.audit.model.UserPrompt;
import com.fortify.cli.aviator.config.IAviatorLogger;
import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.fpr.Vulnerability;
import com.fortify.cli.common.fpr.dast.DastIssue;
import com.fortify.cli.common.fpr.dast.DastSession;
import com.fortify.cli.common.fpr.utils.SourceDecoders;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.Status;

class StreamResponseAcceptanceTest {
    private static final IAviatorLogger LOGGER = new IAviatorLogger() {
        public void progress(String format, Object... args) {}
        public void info(String format, Object... args) {}
        public void warn(String format, Object... args) {}
        public void error(String format, Object... args) {}
    };

    @ParameterizedTest
    @ValueSource(strings = {"audit", "skipped", "failed", "timeout"})
    void finalDastResponseIsPublishedBeforeConcurrentStreamFailureCanCompleteTheStream(String shape) throws Exception {
        var channel = new TestChannel();
        var callbacks = Executors.newFixedThreadPool(2);
        var log = (Logger) LoggerFactory.getLogger(DastAuditStreamProcessor.class);
        var previousLevel = log.getLevel();
        var gate = new ResponseGate();
        gate.start();
        log.setLevel(Level.DEBUG);
        log.addAppender(gate);
        try (var processor = new DastAuditStreamProcessor(LOGGER,
                DastAuditServiceGrpc.newStub(channel), null, 0,
                "timeout".equals(shape) ? Duration.ofSeconds(1) : Duration.ofMinutes(1))) {
            var issue = new DastIssue();
            issue.setId("DAST-1");
            var future = processor.process(DastAuditStreamConfig.builder().token("t").applicationName("app").build(),
                List.of(new DastAuditWorkItem(new DastSession(), issue)), 1);
            channel.respond(DastAuditServerMessage.newBuilder().setInit(
                DastAuditInitResponse.newBuilder().setStatus("SUCCESS")).build());
            var request = channel.next(DastAuditClientMessage.class, DastAuditClientMessage::hasAudit).getAudit();
            var response = List.of("audit", "timeout").contains(shape)
                ? DastAuditServerMessage.newBuilder().setAudit(DastAuditResponse.newBuilder()
                    .setRequestId(request.getRequestId()).setDastIssueId("DAST-1").setStatus("SUCCESS")
                    .setDecision(DastAuditDecision.newBuilder().setTruePositive(true))).build()
                : DastAuditServerMessage.newBuilder().setError(DastAuditErrorResponse.newBuilder()
                    .setRequestId(request.getRequestId()).setStatus("skipped".equals(shape) ? "SKIPPED" : "FAILED")).build();
            var callback = callbacks.submit(() -> channel.respond(response));
            assertTrue(gate.entered.await(5, TimeUnit.SECONDS));
            var failureThread = new AtomicReference<Thread>();
            var failure = callbacks.submit(() -> {
                failureThread.set(Thread.currentThread());
                channel.fail(Status.UNAVAILABLE.withDescription("Injected concurrent stream failure"));
            });
            awaitFailureCompletionOrBlockedAcceptance(failureThread, future);
            if (future.isDone()) assertEquals(1, future.join().results().size(), "Premature success lost the final response");
            assertFalse(future.isDone(), "Stream failure must not publish an incomplete success during response acceptance");
            if ("timeout".equals(shape)) {
                Thread.sleep(1100);
                gate.release.countDown();
                callback.get(5, TimeUnit.SECONDS);
                failure.get(5, TimeUnit.SECONDS);
                var error = assertThrows(ExecutionException.class, () -> future.get(5, TimeUnit.SECONDS));
                var timeout = (AviatorStreamTimeoutException) error.getCause();
                assertEquals(0, timeout.getPartialResult(DastAuditStreamResult.class).results().size());
                assertEquals(1, processor.pendingRequestCount(), "Unaccepted responses must not retire pending work");
                assertTrue(channel.cancelled);
                channel.respond(response);
                assertEquals(0, timeout.getPartialResult(DastAuditStreamResult.class).results().size());
                return;
            }
            gate.release.countDown();
            callback.get(5, TimeUnit.SECONDS);
            failure.get(5, TimeUnit.SECONDS);
            var result = future.get(5, TimeUnit.SECONDS);
            assertEquals(1, result.results().size());
            assertEquals("DAST-1", result.results().get(0).issueId());
            assertTrue("audit".equals(shape) ? result.results().get(0) instanceof DastAuditResult.Success
                : "skipped".equals(shape) ? result.results().get(0) instanceof DastAuditResult.Skipped
                : result.results().get(0) instanceof DastAuditResult.Failure);
            channel.respond(response);
            assertEquals(1, result.results().size(), "Delayed duplicates must not mutate the result");
        } finally {
            gate.release.countDown();
            callbacks.shutdownNow();
            log.detachAppender(gate);
            log.setLevel(previousLevel);
            gate.stop();
        }
    }

    @Test
    void finalCorrelationValidationPublishesPairAndCountersTogether() throws Exception {
        var channel = new TestChannel();
        try (var processor = new CorrelationStreamProcessor(null, LOGGER,
                CorrelationServiceGrpc.newStub(channel), null, 0, 30, Duration.ofMinutes(1))) {
            var issue = new DastIssue();
            issue.setId("DAST-1");
            issue.setSessionUrl("https://example.com");
            var bucket = new CorrelationStreamProcessor.CorrelationBucketData("SQL Injection",
                List.of(Vulnerability.builder().instanceID("SAST-1").build()), List.of(issue));
            var future = processor.processCorrelation(
                new CorrelationStreamConfig("t", "app", null, null, null), List.of(bucket), "scan");
            channel.respond(CorrelationServerMessage.newBuilder().setInit(
                CorrelationInitResponse.newBuilder().setStatus("SUCCESS")).build());
            var request = channel.next(CorrelationClientMessage.class, CorrelationClientMessage::hasCorrelation).getCorrelation();
            channel.respond(CorrelationServerMessage.newBuilder().setCorrelation(CorrelationResponse.newBuilder()
                .setRequestId(request.getRequestId()).setSastId("SAST-1").setStatus("OK")
                .addMatches(CorrelationCandidateMatch.newBuilder().setUrl(issue.getSessionUrl()))).build());
            var validation = channel.next(CorrelationClientMessage.class, CorrelationClientMessage::hasValidation).getValidation();
            var response = CorrelationServerMessage.newBuilder().setValidation(CorrelationValidationResponse.newBuilder()
                .setRequestId(validation.getRequestId()).setSastId("SAST-1").setStatus("OK")
                .setDecision(CorrelationDecision.newBuilder().setConfirmed(true))).build();
            channel.respond(response);
            var result = future.get(5, TimeUnit.SECONDS);
            assertEquals(1, result.confirmedPairs().size());
            assertEquals(0, result.failedValidationResponses());
            channel.respond(response);
            assertEquals(1, result.confirmedPairs().size());
        }
    }

    @Test
    void finalSastResponseIsPresentWhenTheWorkerCompletesWhileCallbackProgressIsBlocked() throws Exception {
        var channel = new TestChannel();
        var progressEntered = new CountDownLatch(1);
        var releaseProgress = new CountDownLatch(1);
        var logger = new IAviatorLogger() {
            public void info(String format, Object... args) {}
            public void warn(String format, Object... args) {}
            public void error(String format, Object... args) {}
            public void progress(String format, Object... args) {
                if (format.startsWith("Processed 1 out of")) {
                    progressEntered.countDown();
                    await(releaseProgress);
                }
            }
        };
        var workers = Executors.newFixedThreadPool(2);
        var scheduler = Executors.newSingleThreadScheduledExecutor();
        var caller = Executors.newSingleThreadExecutor();
        var callbacks = Executors.newSingleThreadExecutor();
        try (var context = FcliExecutionContextHolder.pushNew();
             var client = AviatorGrpcClientHelper.createClient("127.0.0.1:1", AviatorRequestPolicy.WAIT_FOR_READY);
             var processor = new AviatorStreamProcessor(client, logger, AuditorServiceGrpc.newStub(channel),
                 workers, scheduler, 30, 30, null, SourceDecoders.defaults(), null, Duration.ofMinutes(1))) {
            var requests = new ArrayDeque<UserPrompt>();
            requests.add(UserPrompt.builder().issueData(IssueData.builder().instanceID("SAST-1")
                .accuracy("").confidence("").impact("").likelihood("").probability("").build())
                .files(new ArrayList<>()).programmingLanguages(Set.of()).build());
            var invocation = caller.submit(() -> processor.processBatchRequests(
                requests, "app", "build", "ssc-app", "version", "t", List.of()));
            channel.next(UserPromptRequest.class, UserPromptRequest::hasInit);
            channel.respond(AuditorResponse.newBuilder().setStatus("SUCCESS").build());
            var request = channel.next(UserPromptRequest.class, UserPromptRequest::hasAudit).getAudit();
            var response = AuditorResponse.newBuilder().setRequestId(request.getRequestId()).setIssueId("SAST-1")
                .setStatus("SUCCESS").setAuditResult(AuditResult.newBuilder().setTagValue("Exploitable")).build();
            var callback = callbacks.submit(() -> channel.respond(response));
            assertTrue(progressEntered.await(5, TimeUnit.SECONDS));
            var result = invocation.get(5, TimeUnit.SECONDS).get(5, TimeUnit.SECONDS);
            assertEquals(Set.of("SAST-1"), result.responses().keySet());
            assertEquals("Exploitable", result.responses().get("SAST-1").getAuditResult().getTagValue());
            releaseProgress.countDown();
            callback.get(5, TimeUnit.SECONDS);
            channel.respond(response);
            assertEquals(1, result.responses().size());
        } finally {
            releaseProgress.countDown();
            callbacks.shutdownNow();
            caller.shutdownNow();
            workers.shutdownNow();
            scheduler.shutdownNow();
        }
    }

    private static void awaitFailureCompletionOrBlockedAcceptance(
            AtomicReference<Thread> failureThread, CompletableFuture<?> future) {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < until) {
            if (future.isDone()) return;
            var thread = failureThread.get();
            if (thread != null && thread.getState() == Thread.State.BLOCKED) {
                for (var frame : thread.getStackTrace()) {
                    if (frame.getClassName().equals(DastAuditStreamProcessor.class.getName())
                            && frame.getMethodName().equals("handleStreamError")) return;
                    if (frame.getClassName().equals(DastAuditStreamProcessor.class.getName() + "$ResponseObserver")
                            && frame.getMethodName().equals("onError")) return;
                }
            }
            Thread.yield();
        }
        throw new AssertionError("Stream failure did not complete or reach the response acceptance monitor");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new AssertionError("Gate was not released");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private static final class ResponseGate extends AppenderBase<ILoggingEvent> {
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        @Override
        protected void append(ILoggingEvent event) {
            if (event.getMessage().startsWith("Received DAST audit")) {
                entered.countDown();
                await(release);
            }
        }
    }

    private static final class TestChannel extends Channel {
        private final BlockingQueue<Object> requests = new LinkedBlockingQueue<>();
        private volatile ClientCall.Listener<Object> listener;
        private volatile boolean cancelled;
        @Override
        public String authority() { return "test"; }
        @Override
        @SuppressWarnings("unchecked")
        public <ReqT, RespT> ClientCall<ReqT, RespT> newCall(MethodDescriptor<ReqT, RespT> method, CallOptions options) {
            return new ClientCall<>() {
                public void start(Listener<RespT> responseListener, Metadata headers) {
                    listener = (Listener<Object>) responseListener;
                }
                public void request(int count) {}
                public void cancel(String message, Throwable cause) {
                    cancelled = true;
                    listener.onClose(Status.CANCELLED.withCause(cause), new Metadata());
                }
                public void halfClose() { listener.onClose(Status.OK, new Metadata()); }
                public void sendMessage(ReqT message) {
                    requests.add(message);
                }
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
