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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import com.fortify.cli.common.log.LogMaskHelper;
import com.fortify.cli.common.log.LogMaskLevel;
import com.fortify.cli.common.log.LogSensitivityLevel;
import com.fortify.cli.common.log.MaskingLogMessageConverter;
import com.fortify.cli.common.util.EnvHelper;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.PatternLayout;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;

public class FcliShutdownHooksTest {
    private static final String ENV_NAME = "FCLI_FTEST_SHUTDOWN_HOOK_ENV";

    @AfterEach
    void resetShutdownState() {
        FcliShutdownHooks.resetForTesting();
    }

    @Test
    void runsActionsOnceInReverseOrderWithRegistrationContextAndEnv() throws Exception {
        var events = Collections.synchronizedList(new ArrayList<String>());
        var contexts = Collections.synchronizedList(new ArrayList<FcliExecutionContext>());
        FcliExecutionContext registrationContext;
        FcliShutdownHooks.Registration outer, inner, cancelled;
        try (var frame = FcliExecutionContextHolder.pushNew()) {
            registrationContext = frame.context();
            try (var env = registrationContext.addEnvOverrides(Map.of(ENV_NAME, "outer"))) {
                outer = FcliShutdownHooks.register("outer", recorder("outer", events, contexts));
                try (var innerEnv = registrationContext.addEnvOverrides(Map.of(ENV_NAME, "inner"))) {
                    inner = FcliShutdownHooks.register("inner", recorder("inner", events, contexts));
                    cancelled = FcliShutdownHooks.register("cancelled", recorder("cancelled", events, contexts));
                }
            }
            cancelled.close();
        }
        var thread = new Thread(()->FcliShutdownHooks.runAll(Duration.ofSeconds(5)));
        thread.start();
        thread.join();

        assertEquals(List.of("inner=inner", "outer=outer"), events);
        contexts.forEach(c->{
            assertNotSame(registrationContext, c);
            assertSame(registrationContext.getIsolationScope(), c.getIsolationScope());
        });
        assertFalse(inner.tryClaim());
        assertFalse(outer.tryClaim());
    }

    @Test
    void sharesActionStateAndEphemeralEncryptionButNotHttpConnectionsWithRegistrationContext(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("session.json").toAbsolutePath();
        var results = Collections.synchronizedList(new ArrayList<Object>());
        FcliExecutionContext registrationContext;
        try (var frame = FcliExecutionContextHolder.pushNew()) {
            registrationContext = frame.context();
            registrationContext.enableEphemeralEncryption();
            registrationContext.saveEncrypted(file, "ephemeralSessionData");
            registrationContext.getActionState().getGlobalActionValues().put("parentGlobal", "parentValue");
            // Represents a logout command that runs a nested action reading the parent's global.* values
            FcliShutdownHooks.register("logout", ()->{
                var ctx = FcliExecutionContextHolder.current();
                results.add(ctx.readEncrypted(file));
                results.add(ctx.getUnirestContext());
                results.add(ctx.getActionState().getGlobalActionValues().path("parentGlobal").asText(null));
            });
        }
        var thread = new Thread(()->FcliShutdownHooks.runAll(Duration.ofSeconds(5)));
        thread.start();
        thread.join();

        assertEquals("ephemeralSessionData", results.get(0));
        assertNotSame(registrationContext.getUnirestContext(), results.get(1));
        assertEquals("parentValue", results.get(2));
    }

    @Test
    void runsActionsWithoutContextIfRegisteredWithoutContext() throws Exception {
        var events = Collections.synchronizedList(new ArrayList<String>());
        FcliShutdownHooks.register("noContext", ()->events.add(String.valueOf(FcliExecutionContextHolder.tryCurrentContext())));
        var thread = new Thread(()->FcliShutdownHooks.runAll(Duration.ofSeconds(5)));
        thread.start();
        thread.join();
        assertEquals(List.of("null"), events);
    }

    @Test
    void waitsForCleanupClaimedByOwner() throws Exception {
        var events = Collections.synchronizedList(new ArrayList<String>());
        var registration = FcliShutdownHooks.register("owned", ()->events.add("hook"));
        assertTrue(registration.tryClaim());
        var hookInterrupted = new AtomicBoolean();
        var hookThread = new Thread(()->{
            FcliShutdownHooks.runAll(Duration.ofSeconds(5));
            hookInterrupted.set(Thread.currentThread().isInterrupted());
        });
        hookThread.start();
        hookThread.join(200);
        assertTrue(hookThread.isAlive());
        // Interrupts must not end the wait before the owner has completed its cleanup
        hookThread.interrupt();
        hookThread.join(200);
        assertTrue(hookThread.isAlive());
        events.add("owner");
        registration.release();
        hookThread.join(5000);
        assertFalse(hookThread.isAlive());
        assertTrue(hookInterrupted.get());
        assertEquals(List.of("owner"), events);
    }

    @Test
    void ownerWaitsForCleanupClaimedByShutdownHook() throws Exception {
        var events = Collections.synchronizedList(new ArrayList<String>());
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        var registration = FcliShutdownHooks.register("hookOwned", ()->{
            started.countDown();
            try { finish.await(); } catch ( InterruptedException e ) { Thread.currentThread().interrupt(); }
            events.add("hook");
        });
        var hookThread = new Thread(()->FcliShutdownHooks.runAll(Duration.ofSeconds(5)));
        hookThread.start();
        assertTrue(started.await(5, TimeUnit.SECONDS));
        var ownerThread = new Thread(()->{
            registration.runAndUnregister(()->events.add("owner"));
            // Represents cleanup of an outer scope, which must not start before inner cleanup has completed
            events.add("outer");
        });
        ownerThread.start();
        ownerThread.join(200);
        assertTrue(ownerThread.isAlive());
        finish.countDown();
        ownerThread.join(5000);
        hookThread.join(5000);
        assertFalse(ownerThread.isAlive());
        assertEquals(List.of("hook", "outer"), events);
    }

    @Test
    void ownerDoesNotStartOuterCleanupAfterDeadline() throws Exception {
        var events = Collections.synchronizedList(new ArrayList<String>());
        var started = new CountDownLatch(1);
        var blocker = new CountDownLatch(1);
        var outer = FcliShutdownHooks.register("outer", ()->events.add("outerHook"));
        var inner = FcliShutdownHooks.register("inner", ()->{
            started.countDown();
            try { blocker.await(); } catch ( InterruptedException e ) { Thread.currentThread().interrupt(); }
        });
        try {
            var hookThread = new Thread(()->FcliShutdownHooks.runAll(Duration.ofMillis(300)));
            hookThread.start();
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var ownerThread = new Thread(()->{
                inner.runAndUnregister(()->events.add("innerOwner"));
                outer.runAndUnregister(()->events.add("outerOwner"));
                events.add("ownerDone");
            });
            ownerThread.start();
            ownerThread.join(5000);
            hookThread.join(5000);
            assertFalse(ownerThread.isAlive());
            assertFalse(hookThread.isAlive());
            assertEquals(List.of("ownerDone"), events);
        } finally {
            blocker.countDown();
        }
    }

    @Test
    void rejectsRegistrationsAfterShutdownHookHasRun() throws Exception {
        var events = Collections.synchronizedList(new ArrayList<String>());
        FcliShutdownHooks.register("beforeShutdown", ()->events.add("beforeShutdown"));
        try {
            FcliShutdownHooks.runAll(Duration.ofSeconds(5), true);
            assertEquals(List.of("beforeShutdown"), events);
            assertThrows(IllegalStateException.class, ()->FcliShutdownHooks.register("afterShutdown", ()->events.add("afterShutdown")));
        } finally {
            FcliShutdownHooks.resetForTesting();
        }
    }

    @Test
    void stopsWaitingAndSkipsRemainingActionsAfterTimeout() throws Exception {
        var events = Collections.synchronizedList(new ArrayList<String>());
        var blocker = new CountDownLatch(1);
        FcliShutdownHooks.register("skipped", ()->events.add("skipped"));
        var owned = FcliShutdownHooks.register("owned", ()->events.add("owned"));
        FcliShutdownHooks.register("hanging", ()->{
            try { blocker.await(); } catch ( InterruptedException e ) { Thread.currentThread().interrupt(); }
        });
        try {
            var start = System.nanoTime();
            var hookThread = new Thread(()->FcliShutdownHooks.runAll(Duration.ofMillis(300)));
            hookThread.start();
            hookThread.join(5000);
            assertFalse(hookThread.isAlive());
            assertTrue(Duration.ofNanos(System.nanoTime()-start).toMillis()<5000);
            assertEquals(List.of(), events);
            // Skipped actions can't be claimed by their owner after the deadline either
            assertFalse(owned.tryClaim());
        } finally {
            blocker.countDown();
        }
    }

    @Test
    void startsNoActionsIfBudgetAlreadyExpired() throws Exception {
        var events = Collections.synchronizedList(new ArrayList<String>());
        var first = FcliShutdownHooks.register("first", ()->events.add("first"));
        var second = FcliShutdownHooks.register("second", ()->events.add("second"));
        var hookThread = new Thread(()->FcliShutdownHooks.runAll(Duration.ZERO));
        hookThread.start();
        hookThread.join(5000);
        assertFalse(hookThread.isAlive());
        assertEquals(List.of(), events);
        // Skipped actions can't be claimed by their owner after the deadline either
        assertFalse(first.tryClaim());
        assertFalse(second.tryClaim());
    }

    @Test
    void workerSkipsActionIfDeadlineExpiredBeforeItStarts() {
        var events = Collections.synchronizedList(new ArrayList<String>());
        var registration = FcliShutdownHooks.register("expired", ()->events.add("expired"));
        try {
            // Simulate the worker thread starting after the deadline that the coordinator checked
            var result = registration.runOnShutdown(System.nanoTime()-1);
            assertEquals(FcliShutdownHooks.Outcome.SKIPPED, result.outcome());
            assertEquals(List.of(), events);
        } finally {
            registration.release();
        }
    }

    @Test
    void timeoutReportingDoesNotBlockOnBlockedStderr() throws Exception {
        var blocker = new CountDownLatch(1);
        var originalErr = System.err;
        System.setErr(new PrintStream(new OutputStream() {
            @Override public void write(int b) {
                try { blocker.await(); } catch ( InterruptedException e ) { Thread.currentThread().interrupt(); }
            }
        }, true));
        FcliShutdownHooks.register("hanging", ()->{
            try { blocker.await(); } catch ( InterruptedException e ) { Thread.currentThread().interrupt(); }
        });
        try {
            var hookThread = new Thread(()->FcliShutdownHooks.runAll(Duration.ofMillis(100)));
            hookThread.start();
            hookThread.join(5000);
            assertFalse(hookThread.isAlive());
        } finally {
            System.setErr(originalErr);
            blocker.countDown();
        }
    }

    @Test
    void masksShutdownFailureMessagesUsingRegistrationContext() throws Exception {
        var secret = "shutdownFailureSecret97531";
        var logOutput = Collections.synchronizedList(new ArrayList<String>());
        var consoleOutput = Collections.synchronizedList(new ArrayList<String>());
        var logger = (ch.qos.logback.classic.Logger)LoggerFactory.getLogger(FcliShutdownHooks.class);
        // Same pattern as the fcli log file appender (FortifyCLIDynamicInitializer), which appends throwables unmasked
        var fileLayout = new PatternLayout();
        fileLayout.setContext(logger.getLoggerContext());
        fileLayout.getInstanceConverterMap().put(MaskingLogMessageConverter.conversionWord, MaskingLogMessageConverter::new);
        fileLayout.setPattern("%-5level %logger{36} - %"+MaskingLogMessageConverter.conversionWord+"%n");
        fileLayout.start();
        // Like the fcli console appender, apply stdio masking to the formatted message
        var appender = new AppenderBase<ILoggingEvent>() {
            @Override protected void append(ILoggingEvent e) {
                logOutput.add(fileLayout.doLayout(e));
                consoleOutput.add(LogMaskHelper.INSTANCE.maskStdio(e.getFormattedMessage()));
            }
        };
        var previousLevel = logger.getLevel();
        var maskLevelField = LogMaskHelper.class.getDeclaredField("logMaskLevel");
        maskLevelField.setAccessible(true);
        var previousMaskLevel = (LogMaskLevel)maskLevelField.get(LogMaskHelper.INSTANCE);
        try {
            LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.high);
            logger.setLevel(Level.DEBUG);
            appender.start();
            logger.addAppender(appender);
            try ( var frame = FcliExecutionContextHolder.pushNew() ) {
                LogMaskHelper.INSTANCE.registerValue(LogSensitivityLevel.high, secret, "<REDACTED SECRET>");
                FcliShutdownHooks.register("failing", ()->{ throw new IllegalStateException("Logout failed for "+secret); });
            }
            var hookThread = new Thread(()->FcliShutdownHooks.runAll(Duration.ofSeconds(5)));
            hookThread.start();
            hookThread.join(5000);
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(previousLevel);
            LogMaskHelper.INSTANCE.setLogMaskLevel(previousMaskLevel);
        }
        for ( var output : List.of(logOutput, consoleOutput) ) {
            assertTrue(output.stream().anyMatch(m->m.contains("Logout failed for <REDACTED SECRET>")), output.toString());
            assertTrue(output.stream().noneMatch(m->m.contains(secret)), output.toString());
        }
        assertTrue(logOutput.stream().anyMatch(m->m.contains("Shutdown action failure details")), logOutput.toString());
    }

    private static Runnable recorder(String name, List<String> events, List<FcliExecutionContext> contexts) {
        return ()->{
            var ctx = FcliExecutionContextHolder.tryCurrentContext();
            if ( ctx!=null ) { contexts.add(ctx); }
            events.add(name+"="+EnvHelper.scopedEnv(ENV_NAME));
        };
    }
}
