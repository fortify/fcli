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

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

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
 *       waits for the cleanup to finish if JVM shutdown is initiated while the cleanup is running.</li>
 * </ul>
 */
public final class FcliShutdownHooks {
    private static final Logger LOG = LoggerFactory.getLogger(FcliShutdownHooks.class);
    private static final ConcurrentLinkedDeque<Registration> REGISTRATIONS = new ConcurrentLinkedDeque<>();
    private static volatile boolean hookInstalled;

    private FcliShutdownHooks() {}

    /**
     * Register the given action to be run on JVM shutdown. The returned {@link Registration}
     * should be closed or run through {@link Registration#runAndUnregister(Runnable)} once the
     * action is no longer needed.
     */
    public static Registration register(String description, Runnable action) {
        var registration = new Registration(description, Objects.requireNonNull(action),
                FcliExecutionContextHolder.tryCurrentContext());
        installHookIfNecessary();
        REGISTRATIONS.push(registration);
        return registration;
    }

    private static void installHookIfNecessary() {
        if ( !hookInstalled ) {
            synchronized (FcliShutdownHooks.class) {
                if ( !hookInstalled ) {
                    try {
                        Runtime.getRuntime().addShutdownHook(new Thread(FcliShutdownHooks::runAll, "fcli-shutdown-hook"));
                    } catch ( IllegalStateException e ) {
                        LOG.debug("JVM is already shutting down; shutdown actions will not be run");
                    }
                    hookInstalled = true;
                }
            }
        }
    }

    /** Run all registered actions in reverse registration order; package-private for testing. */
    static void runAll() {
        Registration registration;
        while ( (registration = REGISTRATIONS.poll())!=null ) {
            registration.runOnShutdown();
        }
    }

    /** Handle for a registered shutdown action. */
    public static final class Registration implements AutoCloseable {
        private final String description;
        private final Runnable action;
        private final FcliExecutionContext context;
        private final Map<String, String> envOverrides;
        private final AtomicBoolean claimed = new AtomicBoolean();
        private final CountDownLatch completed = new CountDownLatch(1);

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
         * @return true if the caller now owns the cleanup, false if the shutdown hook or another
         *         caller has already claimed this registration
         */
        public boolean tryClaim() {
            return claimed.compareAndSet(false, true);
        }

        /** Unregister this action after the claiming caller has completed its cleanup. */
        public void release() {
            REGISTRATIONS.remove(this);
            completed.countDown();
        }

        /**
         * Run the given cleanup on the current thread and unregister this action, unless the
         * shutdown hook has already claimed this registration.
         */
        public void runAndUnregister(Runnable cleanup) {
            if ( tryClaim() ) {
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

        private void runOnShutdown() {
            if ( !tryClaim() ) {
                awaitCompletionByOwner();
                return;
            }
            LOG.debug("Running shutdown action: {}", description);
            try {
                if ( context==null ) {
                    action.run();
                } else {
                    var childContext = context.createChild();
                    try ( var frame = FcliExecutionContextHolder.push(childContext);
                          var env = childContext.setEnvOverrides(envOverrides) ) {
                        action.run();
                    }
                }
            } catch ( Exception | LinkageError e ) {
                LOG.warn("Failed to run shutdown action {}: {}", description, e.getMessage());
                LOG.debug("Shutdown action failure details", e);
            } finally {
                completed.countDown();
            }
        }

        /**
         * Wait, without timeout, for the claiming caller to complete its cleanup; a timeout would
         * allow JVM shutdown to interrupt that cleanup. Interrupts are deferred until the wait
         * completes. Owners must not initiate JVM shutdown (like System.exit) before calling
         * {@link #release()}, as that would block on this shutdown hook.
         */
        private void awaitCompletionByOwner() {
            LOG.debug("Waiting for cleanup to complete: {}", description);
            var interrupted = false;
            while ( true ) {
                try {
                    completed.await();
                    break;
                } catch ( InterruptedException e ) {
                    interrupted = true;
                }
            }
            if ( interrupted ) { Thread.currentThread().interrupt(); }
        }
    }
}
