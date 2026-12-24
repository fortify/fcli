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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Central registry for fcli shutdown actions; fcli code should use this class rather than
 * {@link Runtime#addShutdownHook(Thread)}. Compared to plain JVM shutdown hooks, which run
 * concurrently in unspecified order on threads without an {@link FcliExecutionContext},
 * actions registered through this class:
 * <ul>
 *   <li>Run sequentially on a single JVM shutdown hook thread, in reverse registration order,
 *       such that cleanup of inner scopes happens before cleanup of outer scopes.</li>
 *   <li>Run with a child of the {@link FcliExecutionContext} that was active on registration,
 *       with the environment variable overrides that were active on registration.</li>
 *   <li>Run at most once. Code that also runs the action (or equivalent cleanup) during normal
 *       processing should use {@link Registration#runAndUnregister(Runnable)} or
 *       {@link Registration#tryClaim()}/{@link Registration#release()}. The registration remains
 *       visible to the shutdown hook until the cleanup has completed, such that the shutdown hook
 *       waits for the cleanup to finish if JVM shutdown is initiated while the cleanup is running.
 *       Conversely, if the shutdown hook has already claimed the action, these methods wait (within
 *       the shutdown time budget) for the shutdown hook to complete the action, such that callers
 *       don't continue with cleanup of outer scopes while cleanup of inner scopes is still running.</li>
 *   <li>Share a total time budget of {@link #TIMEOUT}, such that hanging cleanup (like an
 *       unresponsive server during logout) cannot block JVM exit indefinitely. If the budget is
 *       exhausted, a warning listing incomplete and skipped actions is printed to stderr, and
 *       JVM shutdown continues.</li>
 *   <li>Are rejected with an {@link IllegalStateException} once the shutdown hook has run (or
 *       can no longer be installed), as they would never be run.</li>
 * </ul>
 */
public final class FcliShutdownHooks {
    private static final Logger LOG = LoggerFactory.getLogger(FcliShutdownHooks.class);
    static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final Duration REPORT_GRACE = Duration.ofSeconds(1);
    private static final ConcurrentLinkedDeque<Registration> REGISTRATIONS = new ConcurrentLinkedDeque<>();
    private static final Object LOCK = new Object();
    // Guarded by LOCK
    private static boolean hookInstalled;
    private static boolean accepting = true;
    // Deadline of the currently running shutdown, if any
    private static volatile boolean shutdownStarted;
    private static volatile long shutdownDeadlineNanos;

    private FcliShutdownHooks() {}

    /**
     * Register the given action to be run on JVM shutdown. The returned {@link Registration}
     * should be closed or run through {@link Registration#runAndUnregister(Runnable)} once the
     * action is no longer needed.
     * @throws IllegalStateException if JVM shutdown has progressed too far for the action to be run
     */
    public static Registration register(String description, Runnable action) {
        var registration = new Registration(description, Objects.requireNonNull(action),
                FcliExecutionContextHolder.tryCurrentContext());
        // Hook installation and publishing the registration must be atomic with the shutdown hook
        // checking for remaining registrations, to avoid registrations that are never run
        synchronized (LOCK) {
            if ( accepting && !hookInstalled ) { installHook(); }
            if ( !accepting ) {
                throw new IllegalStateException("JVM is shutting down; can't register shutdown action: "+description);
            }
            REGISTRATIONS.push(registration);
        }
        return registration;
    }

    private static void installHook() {
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(FcliShutdownHooks::runAll, "fcli-shutdown-hook"));
            hookInstalled = true;
        } catch ( IllegalStateException e ) {
            accepting = false;
        }
    }

    private static void runAll() { runAll(TIMEOUT, true); }

    /** Run all registered actions without rejecting later registrations; package-private for testing. */
    static void runAll(Duration timeout) { runAll(timeout, false); }

    /**
     * Run all registered actions in reverse registration order, within the given total time
     * budget; package-private for testing. Interrupts are deferred until all actions have
     * completed or the budget has been exhausted. If {@code close} is true, registrations are
     * rejected once no registrations are left to be run.
     */
    static void runAll(Duration timeout, boolean close) {
        var deadline = System.nanoTime()+timeout.toNanos();
        shutdownDeadlineNanos = deadline;
        shutdownStarted = true;
        var interrupted = false;
        Registration registration;
        try {
            while ( (registration = nextRegistration(close))!=null ) {
                // Check the deadline before claiming or starting the next action, to avoid
                // starting cleanup that would be cut off immediately
                if ( System.nanoTime()-deadline>=0 ) {
                    warnTimeout(timeout, null, registration, close);
                    return;
                }
                var result = registration.runOnShutdown(deadline);
                interrupted |= result.interrupted();
                switch ( result.outcome() ) {
                case COMPLETED: break;
                case SKIPPED: warnTimeout(timeout, null, registration, close); return;
                default: warnTimeout(timeout, registration, null, close); return;
                }
            }
        } finally {
            if ( interrupted ) { Thread.currentThread().interrupt(); }
        }
    }

    private static Registration nextRegistration(boolean close) {
        synchronized (LOCK) {
            var result = REGISTRATIONS.poll();
            if ( result==null && close ) { accepting = false; }
            return result;
        }
    }

    private static boolean isShutdownDeadlineExpired() {
        return shutdownStarted && System.nanoTime()-shutdownDeadlineNanos>=0;
    }

    /** Accept registrations and reset shutdown state again after {@code runAll(timeout, true)}; for testing only. */
    static void resetForTesting() {
        synchronized (LOCK) {
            accepting = true;
            shutdownStarted = false;
        }
    }

    private static void warnTimeout(Duration timeout, Registration incomplete, Registration firstSkipped, boolean close) {
        var skipped = new ArrayList<String>();
        if ( firstSkipped!=null ) { skipped.add(firstSkipped.description); }
        Registration r;
        while ( (r = nextRegistration(close))!=null ) { skipped.add(r.description); }
        var msg = new StringBuilder("WARN: fcli shutdown actions did not complete within ")
                .append(timeout.toSeconds()).append(" seconds; exiting anyway.");
        if ( incomplete!=null ) {
            msg.append("\n  Incomplete: ").append(incomplete.description);
        }
        if ( !skipped.isEmpty() ) {
            msg.append("\n  Skipped: ").append(String.join(", ", skipped));
        }
        var text = msg.toString();
        // Report on a daemon thread, as a blocked stderr or log appender (like a CI log pipe that
        // is no longer being drained) would otherwise block JVM exit. Logging may already have
        // been shut down, so also print to stderr. We give reporting a short grace period.
        var reporter = runBestEffort("fcli-shutdown-report", ()->{
            System.err.println(text);
            LOG.warn(text);
        });
        try {
            reporter.join(REPORT_GRACE.toMillis());
        } catch ( InterruptedException e ) {
            Thread.currentThread().interrupt();
        }
    }

    /** Run the given task on a new daemon thread, such that it cannot block JVM exit. */
    private static Thread runBestEffort(String threadName, Runnable task) {
        var thread = new Thread(task, threadName);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    enum Outcome { COMPLETED, INCOMPLETE, SKIPPED }
    static record RunResult(Outcome outcome, boolean interrupted) {}

    private enum ActionState { NOT_STARTED, STARTED, SKIPPED }

    /** Handle for a registered shutdown action. */
    public static final class Registration implements AutoCloseable {
        private final String description;
        private final Runnable action;
        private final FcliExecutionContext context;
        private final Map<String, String> envOverrides;
        private final AtomicBoolean claimed = new AtomicBoolean();
        private final CountDownLatch completed = new CountDownLatch(1);
        private final AtomicReference<ActionState> actionState = new AtomicReference<>(ActionState.NOT_STARTED);

        private Registration(String description, Runnable action, FcliExecutionContext context) {
            this.description = description;
            this.action = action;
            this.context = context;
            this.envOverrides = context==null ? Map.of() : context.getEnvOverrides();
        }

        /**
         * Claim this registration for running cleanup on the current thread. If this method returns
         * true, the caller must call {@link #release()} once cleanup has completed; until then, the
         * shutdown hook will wait for the cleanup to complete rather than running the action.
         * Once the shutdown time budget has been exhausted, this method doesn't claim the
         * registration, consistent with the shutdown hook not starting any further cleanup.
         * @return true if the caller now owns the cleanup, false if the shutdown hook or another
         *         caller has already claimed this registration, or if the shutdown time budget
         *         has been exhausted
         */
        public boolean tryClaim() {
            return !isShutdownDeadlineExpired() && claim();
        }

        private boolean claim() {
            return claimed.compareAndSet(false, true);
        }

        /**
         * Like {@link #tryClaim()}, but if the shutdown hook has already claimed this registration,
         * wait until the shutdown hook has completed the action or the shutdown time budget has
         * been exhausted. This allows callers to skip their own cleanup without continuing with
         * cleanup of outer scopes while the shutdown hook is still running this action.
         */
        public boolean tryClaimOrAwait() {
            if ( tryClaim() ) { return true; }
            if ( shutdownStarted ) {
                if ( awaitCompletion(shutdownDeadlineNanos).interrupted() ) {
                    Thread.currentThread().interrupt();
                }
            }
            return false;
        }

        /** Unregister this action after the claiming caller has completed its cleanup. */
        public void release() {
            REGISTRATIONS.remove(this);
            completed.countDown();
        }

        /**
         * Run the given cleanup on the current thread and unregister this action, unless the
         * shutdown hook has already claimed this registration, in which case this method waits
         * for the shutdown hook to complete the action as described in {@link #tryClaimOrAwait()}.
         */
        public void runAndUnregister(Runnable cleanup) {
            if ( tryClaimOrAwait() ) {
                try {
                    cleanup.run();
                } finally {
                    release();
                }
            }
        }

        /** Unregister this action without running it. */
        @Override
        public void close() { runAndUnregister(()->{}); }

        /**
         * Run the action on a daemon thread, or wait for the claiming owner to complete its
         * cleanup, until the given deadline. Running on a separate thread ensures that a hanging
         * action cannot block JVM exit beyond the deadline. The daemon thread rechecks the
         * deadline immediately before invoking the action, as thread startup may be delayed;
         * package-private for testing.
         */
        RunResult runOnShutdown(long deadlineNanos) {
            // The deadline has already been checked by the caller
            if ( !claim() ) {
                // Log asynchronously, as a blocked log appender would otherwise block JVM exit
                runBestEffort("fcli-shutdown-report", ()->LOG.debug("Waiting for cleanup to complete: {}", description));
                var result = awaitCompletion(deadlineNanos);
                return new RunResult(result.completed() ? Outcome.COMPLETED : Outcome.INCOMPLETE, result.interrupted());
            }
            runBestEffort("fcli-shutdown-action", ()->runAction(deadlineNanos));
            var result = awaitCompletion(deadlineNanos);
            // If the action hasn't started yet, mark it as skipped to prevent it from starting
            if ( !result.completed() ) { actionState.compareAndSet(ActionState.NOT_STARTED, ActionState.SKIPPED); }
            var outcome = switch ( actionState.get() ) {
                case SKIPPED -> Outcome.SKIPPED;
                case STARTED -> result.completed() ? Outcome.COMPLETED : Outcome.INCOMPLETE;
                // Not reachable, as the action state is updated before completion
                case NOT_STARTED -> Outcome.INCOMPLETE;
            };
            return new RunResult(outcome, result.interrupted());
        }

        private void runAction(long deadlineNanos) {
            try {
                if ( context==null ) {
                    runAndLogFailure(deadlineNanos);
                } else {
                    var childContext = context.createCleanupChild();
                    try ( var frame = FcliExecutionContextHolder.push(childContext);
                          var env = childContext.setEnvOverrides(envOverrides) ) {
                        runAndLogFailure(deadlineNanos);
                    }
                }
            } finally {
                actionState.compareAndSet(ActionState.NOT_STARTED, ActionState.SKIPPED);
                completed.countDown();
            }
        }

        /**
         * Run the action and log any failure; this must be called while the child execution context
         * (if any) is still active, such that failure messages are masked using that context's
         * log masks.
         */
        private void runAndLogFailure(long deadlineNanos) {
            try {
                runIfNotExpired(deadlineNanos);
            } catch ( Exception | LinkageError e ) {
                LOG.warn("Failed to run shutdown action {}: {}", description, e.getMessage());
                if ( LOG.isDebugEnabled() ) {
                    // Render the stack trace as message text, as log masking doesn't apply to appended throwables
                    LOG.debug("Shutdown action failure details:\n{}", ExceptionUtils.getStackTrace(e));
                }
            }
        }

        private void runIfNotExpired(long deadlineNanos) {
            // Log before checking the deadline, as logging may be slow
            LOG.debug("Running shutdown action: {}", description);
            if ( System.nanoTime()-deadlineNanos>=0 ) {
                actionState.compareAndSet(ActionState.NOT_STARTED, ActionState.SKIPPED);
            }
            if ( actionState.compareAndSet(ActionState.NOT_STARTED, ActionState.STARTED) ) {
                action.run();
            }
        }

        private record AwaitResult(boolean completed, boolean interrupted) {}

        private AwaitResult awaitCompletion(long deadlineNanos) {
            var interrupted = false;
            while ( true ) {
                try {
                    var remaining = deadlineNanos-System.nanoTime();
                    return new AwaitResult(completed.await(remaining, TimeUnit.NANOSECONDS), interrupted);
                } catch ( InterruptedException e ) {
                    interrupted = true;
                }
            }
        }
    }
}
