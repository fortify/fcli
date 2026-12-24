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
package com.fortify.cli.common.action.runner.processor;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import com.formkiq.graalvm.annotations.Reflectable;
import com.fortify.cli.common.action.model.ActionStepWith;
import com.fortify.cli.common.action.runner.ActionRunnerContextLocal;
import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.cli.util.FcliShutdownHooks;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor @Data @EqualsAndHashCode(callSuper = true) @Reflectable
public class ActionStepProcessorWith extends AbstractActionStepProcessor {
    private final ActionRunnerContextLocal ctx;
    private final ActionStepWith withStep;

    @Override
    public void process() {
        var envOverrides = evaluateEnvOverrides(withStep.getEnv());
        try ( var envScope = envOverrides.isEmpty() ? null
                : FcliExecutionContextHolder.current().addEnvOverrides(envOverrides) ) {
            processWithHandlers();
        }
    }

    private void processWithHandlers() {
        var childCtx = ctx.createChild();
        var handlers = new ArrayList<IActionStepWithHandler>();
        handlers.addAll(ActionStepWithCleanupHandler.createHandlers(this, childCtx, withStep));
        handlers.addAll(ActionStepWithSessionHandler.createHandlers(this, childCtx, withStep));
        handlers.addAll(ActionStepWithWriterHandler.createHandlers(this, childCtx, withStep));
        var shutdownRegistrations = registerShutdownHandlers(handlers);
        try {
            handlers.forEach(IActionStepWithHandler::doBefore);
            new ActionStepProcessorSteps(childCtx, withStep.get_do()).process();
        } finally {
            runAfterHandlers(handlers, shutdownRegistrations);
        }
    }

    /**
     * Run the doAfter actions of all handlers. For handlers with a shutdown registration, the
     * shutdown hook may already have claimed the action, in which case we wait for the shutdown
     * hook to complete it rather than running it again. Otherwise, the registration remains
     * visible until the action has completed, such that the shutdown hook waits for completion
     * if JVM shutdown is initiated in the meantime. If a doAfter action fails, remaining
     * registrations are removed without running them, consistent with the remaining doAfter
     * actions not being run.
     */
    private void runAfterHandlers(List<IActionStepWithHandler> handlers, Map<IActionStepWithHandler, FcliShutdownHooks.Registration> shutdownRegistrations) {
        try {
            for ( var handler : handlers ) {
                var registration = shutdownRegistrations.get(handler);
                if ( registration==null ) {
                    handler.doAfter();
                } else {
                    registration.runAndUnregister(handler::doAfter);
                }
            }
        } finally {
            shutdownRegistrations.values().forEach(FcliShutdownHooks.Registration::close);
        }
    }

    /**
     * Register each shutdown handler separately, such that the shutdown hook checks the shutdown
     * time budget before each of them, and reports each handler that wasn't run. Handlers are
     * registered in reverse order, as the shutdown hook runs registrations in reverse order, such
     * that the shutdown hook runs them in the same order as normal processing.
     */
    private Map<IActionStepWithHandler, FcliShutdownHooks.Registration> registerShutdownHandlers(List<IActionStepWithHandler> handlers) {
        var result = new IdentityHashMap<IActionStepWithHandler, FcliShutdownHooks.Registration>();
        var newLinePrinted = new AtomicBoolean();
        try {
            for ( var i = handlers.size()-1; i>=0; i-- ) {
                var handler = handlers.get(i);
                if ( handler.isAddShutdownHandler() ) {
                    result.put(handler, FcliShutdownHooks.register(handler.getAfterDescription(), ()->{
                        // Print a new line after the '^C' echoed by the terminal, but only once
                        if ( newLinePrinted.compareAndSet(false, true) ) { System.out.println("\n"); }
                        handler.doAfter();
                    }));
                }
            }
        } catch ( RuntimeException e ) {
            result.values().forEach(FcliShutdownHooks.Registration::close);
            throw e;
        }
        return result;
    }
}
