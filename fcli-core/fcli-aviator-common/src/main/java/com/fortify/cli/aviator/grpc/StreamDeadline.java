/*
 * Copyright 2021-2026 Open Text.
 *
 * The only warranties for products and services of Open Text
 * and its affiliates and licensors ("Open Text") are as may
 * be set forth in the express warranty statements accompanying
 * such products and services. Nothing herein should be construed
 * as constituting an additional warranty. Open Text shall not
 * be liable for technical or editorial errors or omissions contained
 * herein. The information contained herein is subject to change
 * without notice.
 */
package com.fortify.cli.aviator.grpc;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import com.fortify.cli.aviator._common.exception.AviatorTechnicalException;
import com.fortify.cli.aviator.config.AviatorTimeout;

final class StreamDeadline<T> extends CompletableFuture<T> {
    private final ScheduledExecutorService scheduler;
    private final LongSupplier nanoTime;
    private final long started;
    private final long timeoutNanos;
    private final Duration timeout;
    private final String operation;
    private volatile ScheduledFuture<?> timer;

    StreamDeadline(Duration timeout, String operation, ScheduledExecutorService scheduler, LongSupplier nanoTime) {
        this.timeout = AviatorTimeout.requirePositive(timeout);
        this.timeoutNanos = timeout.toNanos();
        this.operation = operation;
        this.scheduler = scheduler;
        this.nanoTime = nanoTime;
        this.started = nanoTime.getAsLong();
        whenComplete((result, error) -> {
            var task = timer;
            if (task != null) task.cancel(false);
        });
    }

    void arm() {
        if (isDone()) return;
        var executor = scheduler != null ? scheduler : FallbackScheduler.INSTANCE;
        long remaining = Math.max(0, timeoutNanos - (nanoTime.getAsLong() - started));
        try {
            timer = executor.schedule(() -> { expireIfOverdue(); }, remaining, TimeUnit.NANOSECONDS);
        } catch (RejectedExecutionException e) {
            completeExceptionally(new AviatorTechnicalException("Unable to start Aviator stream deadline", e));
        }
        if (isDone() && timer != null) timer.cancel(false);
    }

    private static final class FallbackScheduler {
        private static final ScheduledThreadPoolExecutor INSTANCE = create();

        private static ScheduledThreadPoolExecutor create() {
            var executor = new ScheduledThreadPoolExecutor(1, task -> {
                var thread = new Thread(task, "aviator-stream-deadline");
                thread.setDaemon(true);
                return thread;
            });
            executor.setRemoveOnCancelPolicy(true);
            return executor;
        }
    }

    private boolean expireIfOverdue() {
        if (nanoTime.getAsLong() - started < timeoutNanos) return false;
        super.completeExceptionally(new AviatorTechnicalException(
            operation + " stream timed out after " + timeout));
        return true;
    }

    @Override
    public boolean complete(T result) {
        return !expireIfOverdue() && super.complete(result);
    }
}
