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

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

import org.springframework.expression.common.LiteralExpression;

import com.fasterxml.jackson.databind.JsonNode;
import com.fortify.cli.common.action.runner.ActionRunnerVars;
import com.fortify.cli.common.action.runner.FcliActionStepException;
import com.fortify.cli.common.action.runner.SplitArgs;
import com.fortify.cli.common.cli.util.FcliCommandExecutorFactory;
import com.fortify.cli.common.spel.wrapper.TemplateExpression;
import com.fortify.cli.common.variable.FcliVariableHelper;

import lombok.RequiredArgsConstructor;

/**
 * Resolves the array form of {@code run.fcli::cmd} into fcli command-line arguments:
 * <ul>
 *  <li>Elements without any <code>${...}</code> fragment are static text written by the action author.
 *      These are split into words and may contain <code>::var::</code> and <code>@file</code> references.</li>
 *  <li>Evaluated elements result in exactly one argument that is passed on as-is, except for an element
 *      consisting of a single fragment returning a list, which is spread into multiple arguments.
 *      A <code>null</code> result is omitted.</li>
 *  <li>Lists embedded in text are rejected.</li>
 * </ul>
 */
@RequiredArgsConstructor
final class ActionStepRunFcliCmdResolver {
    private final ActionRunnerVars vars;

    /**
     * @param args Arguments to be passed to the fcli executor in literal mode, with argument file references in
     *        evaluated values being escaped
     * @param cmdWords Leading author-written, non-option words, suitable for showing in progress and error messages
     */
    record ResolvedCmd(String[] args, String cmdWords) {}

    /** Command argument; trusted arguments originate from author-written text or split option strings */
    private record CmdArg(String value, boolean trusted) {}

    ResolvedCmd resolve(List<TemplateExpression> elements) {
        var args = new ArrayList<CmdArg>();
        elements.stream().filter(Objects::nonNull).forEach(element->addArgs(args, element));
        if ( !args.isEmpty() && args.get(0).trusted() && "fcli".equals(args.get(0).value()) ) { args.remove(0); }
        var cmdWords = String.join(" ", args.stream()
                .takeWhile(arg->arg.trusted() && !arg.value().startsWith("-"))
                .map(CmdArg::value)
                .toList());
        var literalArgs = args.stream()
                .map(arg->arg.trusted() ? arg.value() : FcliCommandExecutorFactory.escapeAtFileReference(arg.value()))
                .toArray(String[]::new);
        return new ResolvedCmd(literalArgs, cmdWords);
    }

    private void addArgs(List<CmdArg> args, TemplateExpression element) {
        if ( element.isLiteral() ) {
            for ( var arg : FcliVariableHelper.resolveVariables(FcliCommandExecutorFactory.splitArgs(element.getExpressionString())) ) {
                args.add(new CmdArg(arg, true));
            }
        } else if ( element.isSingleFragment() ) {
            var value = vars.eval(element, Object.class);
            addArgs(args, value, value instanceof SplitArgs);
        } else {
            args.add(new CmdArg(evalAsText(element), false));
        }
    }

    private void addArgs(List<CmdArg> args, Object value, boolean trusted) {
        if ( value==null ) { return; }
        if ( value instanceof JsonNode node ) {
            if ( node.isNull() ) { return; }
            if ( node.isArray() ) {
                node.forEach(entry->addArgs(args, entry, trusted));
            } else {
                args.add(new CmdArg(asText(node), trusted));
            }
        } else if ( isList(value) ) {
            asList(value).forEach(entry->addArgs(args, entry, trusted));
        } else {
            args.add(new CmdArg(value.toString(), trusted));
        }
    }

    /**
     * Evaluate a template that combines text and ${...} fragments into a single argument. Lists
     * can't be represented in text, so these are rejected rather than being converted into
     * something like '--opt=[a, b]'.
     */
    private String evalAsText(TemplateExpression element) {
        var result = new StringBuilder();
        for ( var part : element.getParts() ) {
            if ( part instanceof LiteralExpression literal ) {
                result.append(literal.getExpressionString());
            } else {
                var value = vars.eval(part, Object.class);
                if ( isList(value) ) {
                    throw new FcliActionStepException(String.format(
                            "run.fcli cmd element '%s' embeds a list value in text; use an element consisting of just the ${...} fragment to add a list as separate arguments",
                            element.getOriginalExpressionString()));
                }
                if ( value!=null ) { result.append(value instanceof JsonNode node ? asText(node) : value.toString()); }
            }
        }
        return result.toString();
    }

    private static String asText(JsonNode node) {
        return node.isValueNode() ? node.asText() : node.toString();
    }

    private static boolean isList(Object value) {
        return value instanceof Collection<?> || (value!=null && value.getClass().isArray())
                || (value instanceof JsonNode node && node.isArray());
    }

    private static List<?> asList(Object value) {
        if ( value instanceof Collection<?> collection ) { return new ArrayList<>(collection); }
        var result = new ArrayList<Object>();
        for ( int i=0; i<Array.getLength(value); i++ ) { result.add(Array.get(value, i)); }
        return result;
    }
}
