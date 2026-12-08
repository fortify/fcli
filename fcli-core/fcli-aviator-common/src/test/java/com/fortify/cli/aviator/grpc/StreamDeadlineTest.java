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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator._common.exception.AviatorStreamTimeoutException;
import com.fortify.cli.aviator._common.exception.AviatorTechnicalException;

import io.grpc.stub.ClientCallStreamObserver;

class StreamDeadlineTest {
    @Test
    void acceptsMaximumNanosecondTimeoutAndRejectsLargerValues() {
        var maximum = Duration.ofNanos(Long.MAX_VALUE);
        var deadline = new StreamDeadline<Void>(maximum, "test", null, () -> 0);
        assertTrue(deadline.isActive());

        var error = assertThrows(AviatorSimpleException.class,
            () -> new StreamDeadline<Void>(maximum.plusNanos(1), "test", null, () -> 0));
        assertEquals("Aviator timeout is too large", error.getMessage());
    }

    @Test
    void lateCompletionCannotBeatTheDeadlineAndSnapshotIsDetached() {
        var clock = new AtomicLong();
        var responses = new ArrayList<>(List.of("completed"));
        var deadline = new StreamDeadline<List<String>>(Duration.ofNanos(10), "test", null, clock::get);
        deadline.onTimeoutSnapshot(() -> List.copyOf(responses));
        clock.set(10);

        assertFalse(deadline.complete(responses));
        var error = assertThrows(CompletionException.class, deadline::join);
        var timeout = (AviatorStreamTimeoutException) error.getCause();
        responses.add("too late");
        assertEquals(List.of("completed"), timeout.getPartialResult(List.class));
        assertFalse(deadline.isActive());
    }

    @Test
    void tasksAndRpcsPublishedBeforeOrAfterExpiryAreCancelled() {
        var clock = new AtomicLong();
        var deadline = new StreamDeadline<Void>(Duration.ofNanos(10), "test", null, clock::get);
        var before = deadline.track(new FutureTask<Void>(() -> {}, null));
        var beforeCall = new TestCall();
        deadline.cancelOnFailure(beforeCall);
        clock.set(10);
        assertFalse(deadline.isActive());
        var after = deadline.track(new FutureTask<Void>(() -> {}, null));
        var afterCall = new TestCall();
        deadline.cancelOnFailure(afterCall);

        assertTrue(before.isCancelled());
        assertTrue(after.isCancelled());
        assertTrue(beforeCall.cancelled.get());
        assertTrue(afterCall.cancelled.get());
        assertSame(beforeCall.cause, afterCall.cause);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void timeoutSnapshotSerializesWithAConcurrentCompletedResultPublication(boolean sharedLifecycleLock) throws Exception {
        var clock = new AtomicLong();
        var lifecycleLock = sharedLifecycleLock ? new Object() : null;
        var deadline = new StreamDeadline<List<String>>(Duration.ofNanos(10), "test", null, clock::get, lifecycleLock);
        var publicationLock = sharedLifecycleLock ? lifecycleLock : deadline;
        var results = new ArrayList<String>();
        deadline.onTimeoutSnapshot(() -> {
            assertTrue(Thread.holdsLock(publicationLock));
            return List.copyOf(results);
        });
        deadline.whenComplete((result, error) -> assertTrue(Thread.holdsLock(publicationLock)));
        var attempted = new CountDownLatch(1);
        var executor = Executors.newSingleThreadExecutor();
        try {
            synchronized (publicationLock) {
                executor.submit(() -> {
                    attempted.countDown();
                    deadline.isActive();
                });
                assertTrue(attempted.await(5, TimeUnit.SECONDS));
                results.add("completed");
                clock.set(10);
            }
            executor.submit(() -> {}).get(5, TimeUnit.SECONDS);
            var error = assertThrows(CompletionException.class, deadline::join);
            assertEquals(List.of("completed"),
                ((AviatorStreamTimeoutException) error.getCause()).getPartialResult(List.class));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void exceptionalLateCompletionCannotReplaceTimeoutOrItsSnapshot() {
        var clock = new AtomicLong();
        var deadline = new StreamDeadline<Void>(Duration.ofNanos(10), "test", null, clock::get);
        deadline.onTimeoutSnapshot(() -> List.of("accepted"));
        clock.set(10);

        assertFalse(deadline.completeExceptionally(new AviatorTechnicalException("late transport failure")));
        var timeout = (AviatorStreamTimeoutException) assertThrows(CompletionException.class, deadline::join).getCause();
        assertEquals(List.of("accepted"), timeout.getPartialResult(List.class));
    }

    @Test
    void unrelatedFailureIsNotTurnedIntoATimeout() {
        var deadline = new StreamDeadline<Void>(Duration.ofDays(1), "test", null, () -> 0);
        var original = new AviatorTechnicalException("not a timeout");
        assertTrue(deadline.completeExceptionally(original));
        assertSame(original, assertThrows(CompletionException.class, deadline::join).getCause());
    }

    @Test
    void expiryDuringRetryTaskPublicationCancelsTheNewTask() throws Exception {
        var scheduled = new CountDownLatch(1);
        var publish = new CountDownLatch(1);
        var scheduler = new ScheduledThreadPoolExecutor(1) {
            @Override
            public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
                var task = super.schedule(command, 1, TimeUnit.DAYS);
                scheduled.countDown();
                try {
                    if (!publish.await(5, TimeUnit.SECONDS)) throw new AssertionError("Task publication not released");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(e);
                }
                return task;
            }
        };
        var worker = Executors.newSingleThreadExecutor();
        try {
            var clock = new AtomicLong();
            var deadline = new StreamDeadline<Void>(Duration.ofNanos(10), "test", scheduler, clock::get);
            var task = worker.submit(() -> deadline.schedule(() -> {
                throw new AssertionError("A retry must never run after timeout");
            }, 1, TimeUnit.SECONDS));
            assertTrue(scheduled.await(5, TimeUnit.SECONDS));
            clock.set(10);
            assertFalse(deadline.isActive());
            publish.countDown();
            assertTrue(task.get(5, TimeUnit.SECONDS).isCancelled());
        } finally {
            publish.countDown();
            worker.shutdownNow();
            scheduler.shutdownNow();
        }
    }

    private static final class TestCall extends ClientCallStreamObserver<Object> {
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private Throwable cause;
        public void cancel(String message, Throwable cause) { this.cause = cause; cancelled.set(true); }
        public boolean isReady() { return true; }
        public void setOnReadyHandler(Runnable handler) {}
        public void disableAutoInboundFlowControl() {}
        public void request(int count) {}
        public void setMessageCompression(boolean enable) {}
        public void onNext(Object value) {}
        public void onError(Throwable error) {}
        public void onCompleted() {}
    }
}
