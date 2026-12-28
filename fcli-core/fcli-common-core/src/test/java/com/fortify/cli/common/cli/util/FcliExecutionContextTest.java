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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fortify.cli.common.exception.FcliBugException;
import com.fortify.cli.common.session.helper.ISessionDescriptor;
import com.fortify.cli.common.util.EnvHelper;

class FcliExecutionContextTest {
    @Test
    void transientSessionDescriptorsCanBeStoredByTypeAndCleared() {
        try (var context = new FcliExecutionContext()) {
            var sscDescriptor = new DummySessionDescriptor("SSC");
            var fodDescriptor = new DummySessionDescriptor("FoD");

            assertTrue(context.getIsolationScope().getTransientSessionDescriptors().isEmpty());
            assertNull(context.getIsolationScope().getTransientSessionDescriptor("SSC"));
            assertFalse(context.info().contains("transientSessions=1"));

            context.getIsolationScope().setTransientSessionDescriptor(sscDescriptor);
            context.getIsolationScope().setTransientSessionDescriptor(fodDescriptor);

            assertSame(sscDescriptor, context.getIsolationScope().getTransientSessionDescriptor("SSC"));
            assertSame(fodDescriptor, context.getIsolationScope().getTransientSessionDescriptor("FoD"));
            assertTrue(context.info().contains("transientSessions=2"));

            context.getIsolationScope().clearTransientSessionDescriptor("SSC");

            assertNull(context.getIsolationScope().getTransientSessionDescriptor("SSC"));
            assertSame(fodDescriptor, context.getIsolationScope().getTransientSessionDescriptor("FoD"));

            context.getIsolationScope().clearTransientSessionDescriptors();

            assertTrue(context.getIsolationScope().getTransientSessionDescriptors().isEmpty());
        }
    }

    @Test
    void transientSessionDescriptorConvenienceSetterIndexesByType() {
        try (var context = new FcliExecutionContext()) {
            var descriptor = new DummySessionDescriptor("dummy");

            context.getIsolationScope().setTransientSessionDescriptor(descriptor);

            assertSame(descriptor, context.getIsolationScope().getTransientSessionDescriptor("dummy"));
        }
    }

    @Test
    void pushNewAlwaysCreatesAFreshContext() {
        FcliExecutionContextHolder.pushNew();
        try {
            var parent = FcliExecutionContextHolder.current();
            parent.getIsolationScope().setMcpRequestAuthScopeKey("ssc|abc123");
            FcliExecutionContextHolder.pushNew();
            try {
                var child = FcliExecutionContextHolder.current();
                // pushNew always creates a completely new context, so isolation scope is NOT inherited
                var childScopeKey = child.getIsolationScope().getMcpRequestAuthScopeKey();
                assertTrue(childScopeKey == null || childScopeKey.isEmpty());
                assertFalse(parent.getIsolationScope() == child.getIsolationScope());
                assertTrue(child.getActionState().getGlobalActionValues().isEmpty());
            } finally {
                FcliExecutionContextHolder.pop();
            }
        } finally {
            FcliExecutionContextHolder.pop();
        }
    }

    @Test
    void createChildInheritsIsolationScopeAndCreatesFreshActionState() {
        try (var parent = new FcliExecutionContext(); var child = parent.createChild()) {
            assertSame(parent.getIsolationScope(), child.getIsolationScope());
            assertTrue(child.getActionState().getGlobalActionValues().isEmpty());
        }
    }

    @Test
    void currentThrowsWhenNoContextHasBeenPushed() {
        // Verify that current() never silently creates a context — callers must push explicitly.
        assertThrows(FcliBugException.class, FcliExecutionContextHolder::current);
    }

    @Test
    void borrowedContextRestoresTheStackAndKeepsResourcesOpen() {
        try (var owner = FcliExecutionContextHolder.pushNew(); var borrowed = new FcliExecutionContext()) {
            var client = borrowed.getUnirestContext().getUnirestInstance("borrowed", null);
            int depth = FcliExecutionContextHolder.stackDepth();
            FcliExecutionContextHolder.runWithContext(borrowed, () -> {
                assertSame(borrowed, FcliExecutionContextHolder.current());
                assertEquals(depth + 1, FcliExecutionContextHolder.stackDepth());
            });
            assertSame(owner.context(), FcliExecutionContextHolder.current());
            assertEquals(depth, FcliExecutionContextHolder.stackDepth());
            assertSame(client, borrowed.getUnirestContext().getUnirestInstance("borrowed", null));
        }
    }

    @Test
    void borrowedContextRestoresAnEmptyStackAfterFailure() {
        try (var borrowed = new FcliExecutionContext()) {
            var failure = new AssertionError("borrowed work failed");
            assertSame(failure, assertThrows(AssertionError.class,
                    () -> FcliExecutionContextHolder.runWithContext(borrowed, () -> { throw failure; })));
            assertNull(FcliExecutionContextHolder.tryCurrentContext());
            assertEquals(0, FcliExecutionContextHolder.stackDepth());
        }
    }

    @Test
    void borrowedContextRejectsAnUnbalancedStack() {
        try (var borrowed = new FcliExecutionContext()) {
            try {
                assertThrows(FcliBugException.class, () -> FcliExecutionContextHolder.runWithContext(borrowed,
                        FcliExecutionContextHolder::pushNew));
            } finally {
                FcliExecutionContextHolder.pop();
                FcliExecutionContextHolder.pop();
            }
        }
    }

    @Test
    void envOverridesApplyWithinScopeAndAreInheritedByChildren() {
        var setName = "FCLI_FTEST_ENV_OVERRIDE_SET";
        var removeName = "FCLI_FTEST_ENV_OVERRIDE_REMOVE";
        System.setProperty(EnvHelper.envSystemPropertyName(setName), "base");
        System.setProperty(EnvHelper.envSystemPropertyName(removeName), "base");
        var overrides = new HashMap<String, String>();
        overrides.put(setName, "outer");
        overrides.put(removeName, null);
        try (var frame = FcliExecutionContextHolder.pushNew()) {
            var context = frame.context();
            try (var outer = context.addEnvOverrides(overrides)) {
                assertEquals("outer", EnvHelper.scopedEnv(setName));
                assertNull(EnvHelper.scopedEnv(removeName));
                try (var inner = context.addEnvOverrides(Map.of(setName, "inner"))) {
                    assertEquals("inner", EnvHelper.scopedEnv(setName));
                    assertNull(EnvHelper.scopedEnv(removeName));
                    try (var restored = context.setEnvOverrides(Map.of())) {
                        assertEquals("base", EnvHelper.scopedEnv(setName));
                    }
                    assertEquals("inner", EnvHelper.scopedEnv(setName));
                }
                assertEquals("outer", EnvHelper.scopedEnv(setName));
                try (var child = context.createChild()) {
                    assertEquals(context.getEnvOverrides(), child.getEnvOverrides());
                }
                var processEnv = new HashMap<String, String>(Map.of(setName, "process", removeName, "process"));
                EnvHelper.applyEnvOverrides(processEnv);
                assertEquals(Map.of(setName, "outer"), processEnv);
            }
            assertEquals("base", EnvHelper.scopedEnv(setName));
            assertEquals("base", EnvHelper.scopedEnv(removeName));
        } finally {
            System.clearProperty(EnvHelper.envSystemPropertyName(setName));
            System.clearProperty(EnvHelper.envSystemPropertyName(removeName));
        }
    }

    private static final class DummySessionDescriptor implements ISessionDescriptor {
        private final String type;

        private DummySessionDescriptor(String type) {
            this.type = type;
        }

        @Override
        public String getUrlDescriptor() {
            return "dummy";
        }

        @Override
        public Date getCreatedDate() {
            return new Date();
        }

        @Override
        public Date getExpiryDate() {
            return null;
        }

        @Override
        public String getType() {
            return type;
        }
    }
}