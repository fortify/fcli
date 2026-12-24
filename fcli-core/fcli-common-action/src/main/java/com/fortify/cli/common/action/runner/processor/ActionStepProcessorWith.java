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
import java.util.List;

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
        var shutdownRegistration = registerShutdownHandlers(handlers);
        try {
            handlers.forEach(IActionStepWithHandler::doBefore);
            new ActionStepProcessorSteps(childCtx, withStep.get_do()).process();
        } finally {
            // If the shutdown hook has already claimed the shutdown handlers, we skip them here.
            // Otherwise, the registration remains visible until the handlers have completed, such
            // that the shutdown hook waits for completion if JVM shutdown is initiated in the meantime.
            var runShutdownHandlers = shutdownRegistration==null || shutdownRegistration.tryClaim();
            try {
                handlers.stream()
                    .filter(h->runShutdownHandlers || !h.isAddShutdownHandler())
                    .forEach(IActionStepWithHandler::doAfter);
            } finally {
                if ( runShutdownHandlers && shutdownRegistration!=null ) { shutdownRegistration.release(); }
            }
        }
    }

    private FcliShutdownHooks.Registration registerShutdownHandlers(List<IActionStepWithHandler> handlers) {
        var shutdownHandlers = handlers.stream().filter(IActionStepWithHandler::isAddShutdownHandler).toList();
        return shutdownHandlers.isEmpty() ? null : FcliShutdownHooks.register("action with-step cleanup", ()->{
            System.out.println("\n");
            shutdownHandlers.forEach(IActionStepWithHandler::doAfter);
        });
    }
}
