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
package com.fortify.cli.fod._common.action;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestInstance.Lifecycle;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fortify.cli.common.action.helper.ActionLoaderHelper;
import com.fortify.cli.common.action.helper.ActionLoaderHelper.ActionSource;
import com.fortify.cli.common.action.helper.ActionLoaderHelper.ActionValidationHandler;
import com.fortify.cli.common.action.helper.ActionLoaderHelper.ActionValidationHandler.ActionInvalidSchemaVersionHandler;
import com.fortify.cli.common.action.helper.ActionLoaderHelper.ActionValidationHandler.ActionInvalidSignatureHandler;
import com.fortify.cli.common.action.model.Action.ActionMetadata;
import com.fortify.cli.common.crypto.helper.SignatureHelper.SignedTextDescriptor;

// TODO Move this class to a common test utility module; currently
//      exact copies of this class are available in every module 
//      that performs action tests.
@TestInstance(Lifecycle.PER_CLASS)
public abstract class AbstractActionTest {
    @ParameterizedTest
    @MethodSource("getActions")
    public void testLoadAction(String name) {
        try {
            var actionValidationHandler = ActionValidationHandler.builder()
                    .onSignatureStatusDefault(invalidSignatureHandler())
                    .onUnsupportedSchemaVersion(ActionInvalidSchemaVersionHandler.fail)
                    .build();
            ActionLoaderHelper
                .load(ActionSource.builtinActionSources(getType()), name, actionValidationHandler)
                .getAction();
        } catch ( Exception e ) {
            System.err.println(String.format("Error loading %s action %s:\n%s", getType(), name, e));
            Assertions.fail(String.format("Error loading %s action %s", getType(), name), e);
        }
    }

    /**
     * Built-in actions must use {@code #fcli.cmd(...)}/{@code #fcli.action(...)} builders for
     * fcli commands that include expressions, to avoid argument injection through expression
     * values. Plain command strings without expressions are allowed. Entries in
     * {@link #allowedCommandStringExpressions()} are exempt, formatted as
     * {@code <action>:<location>}.
     */
    @ParameterizedTest
    @MethodSource("getActions")
    public void testFcliCommandsUseBuilder(String name) {
        var action = ActionLoaderHelper.streamAsJson(ActionSource.builtinActionSources(getType()), ActionValidationHandler.IGNORE)
                .filter(a->name.equals(a.get("name").asText()))
                .findFirst().orElseThrow();
        var violations = new ArrayList<String>();
        collectUnsafeFcliCommands(action, "", false, violations);
        violations.removeIf(v->allowedCommandStringExpressions().contains(name+":"+v.substring(0, v.indexOf('='))));
        Assertions.assertEquals(List.of(), violations,
                String.format("%s action %s uses fcli command strings with expressions or quoted values instead of #fcli.cmd/#fcli.action builder methods", getType(), name));
    }

    protected Set<String> allowedCommandStringExpressions() {
        return Set.of();
    }

    private static final Pattern FCLI_BUILDER_EXPRESSION = Pattern.compile("^\\$\\{\\s*#fcli\\.(cmd|action)\\(.*\\}$", Pattern.DOTALL);
    // Builder command text is split on whitespace without shell-like quoting; use .option(...) for values with spaces
    private static final Pattern FCLI_BUILDER_CMD_TEXT_WITH_QUOTES = Pattern.compile("#fcli\\.cmd\\(\\s*'[^']*\"");

    private static void collectUnsafeFcliCommands(JsonNode node, String path, boolean inRunFcli, List<String> violations) {
        if ( node==null ) { return; }
        if ( node.isArray() ) {
            for ( int i=0; i<node.size(); i++ ) {
                collectUnsafeFcliCommands(node.get(i), path+"["+i+"]", false, violations);
            }
        } else if ( node.isObject() ) {
            node.fields().forEachRemaining(e->{
                var key = e.getKey();
                var value = e.getValue();
                var childPath = path+"."+key;
                if ( inRunFcli && value.isTextual() ) {
                    checkFcliCommand(childPath, value, violations);
                } else if ( value.isTextual() && (key.equals("login") || key.equals("logout") || (key.equals("cmd") && path.contains("run.fcli"))) ) {
                    checkFcliCommand(childPath, value, violations);
                } else {
                    collectUnsafeFcliCommands(value, childPath, key.equals("run.fcli"), violations);
                }
            });
        }
    }

    private static void checkFcliCommand(String path, JsonNode value, List<String> violations) {
        var cmd = value.asText().strip();
        if ( (cmd.contains("${") && !FCLI_BUILDER_EXPRESSION.matcher(cmd).matches())
                || FCLI_BUILDER_CMD_TEXT_WITH_QUOTES.matcher(cmd).find() ) {
            violations.add(path+"="+cmd);
        }
    }

    public final String[] getActions() {
        return ActionLoaderHelper.streamAsJson(ActionSource.builtinActionSources(getType()), ActionValidationHandler.IGNORE)
                .map(a->a.get("name").asText())
                .toArray(String[]::new);
    }

    private static final BiConsumer<ActionMetadata, SignedTextDescriptor> invalidSignatureHandler() {
        return "true".equalsIgnoreCase((System.getProperty("test.action.requireValidSignature")))
                ? ActionInvalidSignatureHandler.fail
                : ActionInvalidSignatureHandler.warn;
    }
    
    protected abstract String getType();
}