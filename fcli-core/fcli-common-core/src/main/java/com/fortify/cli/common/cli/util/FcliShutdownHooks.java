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
 *   <li>Run at most once; {@link Registration#cancel()} allows for unregistering an action
 *       and checking whether the shutdown hook has already started running it.</li>
 * </ul>
 */
public final class FcliShutdownHooks {
    private static final Logger LOG = LoggerFactory.getLogger(FcliShutdownHooks.class);
    private static final ConcurrentLinkedDeque<Registration> REGISTRATIONS = new ConcurrentLinkedDeque<>();
    private static volatile boolean hookInstalled;

    private FcliShutdownHooks() {}

    /**
     * Register the given action to be run on JVM shutdown. The returned {@link Registration}
     * should be cancelled once the action is no longer needed.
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

        private Registration(String description, Runnable action, FcliExecutionContext context) {
            this.description = description;
            this.action = action;
            this.context = context;
            this.envOverrides = context==null ? Map.of() : context.getEnvOverrides();
        }

        /**
         * Unregister this action without running it.
         * @return true if the action was successfully cancelled, false if the shutdown hook
         *         has already started running this action, or if it was cancelled before
         */
        public boolean cancel() {
            REGISTRATIONS.remove(this);
            return claimed.compareAndSet(false, true);
        }

        @Override
        public void close() { cancel(); }

        private void runOnShutdown() {
            if ( !claimed.compareAndSet(false, true) ) { return; }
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
            }
        }
    }
}
