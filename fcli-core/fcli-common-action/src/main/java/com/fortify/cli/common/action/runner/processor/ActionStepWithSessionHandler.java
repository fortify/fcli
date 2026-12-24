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

import java.util.Collections;
import java.util.List;

import com.fortify.cli.common.action.model.ActionStepWith;
import com.fortify.cli.common.action.model.ActionStepWithSession;
import com.fortify.cli.common.action.runner.ActionRunnerContextLocal;
import com.fortify.cli.common.cli.util.FcliCommandExecutorFactory;
import com.fortify.cli.common.spel.wrapper.TemplateExpression;

import lombok.Data;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor @Data
public class ActionStepWithSessionHandler implements IActionStepWithHandler {
    private final ActionRunnerContextLocal ctx;
    private final ActionStepWithSession withSession;
    
    public static final List<? extends IActionStepWithHandler> createHandlers(ActionStepProcessorWith actionStepProcessorWith, ActionRunnerContextLocal ctx, ActionStepWith withStep) {
        var withSessions = withStep.getSessions();
        return withSessions==null || withSessions.isEmpty() 
                ? Collections.emptyList() 
                : withSessions.stream()
                    .filter(actionStepProcessorWith::_if)
                    .map(ws->new ActionStepWithSessionHandler(ctx, ws))
                    .toList();
    }

    @Override
    public final void doBefore() {
        processFcliSessionCmd(withSession.getLoginCommand());
    }
    
    @Override
    public final void doAfter() {
        processFcliSessionCmd(withSession.getLogoutCommand());
    }
    
    @Override
    public final boolean isAddShutdownHandler() {
        return true;
    }
    
    @Override
    public final String getAfterDescription() {
        return "action with-step session logout";
    }
    
    private final void processFcliSessionCmd(TemplateExpression cmd) {
        // Environment customization is only enabled if explicitly configured on a command builder
        new ActionFcliCommandResolver(ctx).resolve(cmd, null, false)
            .configure(FcliCommandExecutorFactory.builder())
            .build().create().execute();
    }
}
