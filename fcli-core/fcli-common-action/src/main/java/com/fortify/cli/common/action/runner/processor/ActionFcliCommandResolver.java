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
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.springframework.expression.common.LiteralExpression;

import com.fasterxml.jackson.databind.node.POJONode;
import com.fortify.cli.common.action.runner.ActionEnvCustomizationHelper;
import com.fortify.cli.common.action.runner.ActionFcliCommandBuilder;
import com.fortify.cli.common.action.runner.ActionFcliCommandBuilder.Arg;
import com.fortify.cli.common.action.runner.ActionFcliCommandBuilder.ArgType;
import com.fortify.cli.common.action.runner.ActionFcliCommandBuilder.CmdType;
import com.fortify.cli.common.action.runner.ActionRunnerContextLocal;
import com.fortify.cli.common.cli.util.FcliCommandExecutorFactory;
import com.fortify.cli.common.cli.util.FcliCommandExecutorFactory.FcliCommandExecutorFactoryBuilder;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.spel.wrapper.TemplateExpression;
import com.fortify.cli.common.variable.FcliVariableHelper;

import lombok.RequiredArgsConstructor;

/**
 * Resolves an {@link ActionFcliCommandBuilder} into literal fcli command-line arguments. Text that
 * is meant to be parsed as command-line text (command text, {@code <envPrefix>_EXTRA_OPTS},
 * split arguments) is split and has fcli variable references resolved; all other values are
 * passed as single arguments, with argument file references escaped. Resulting argument order:
 * command words, extra options, other options in the order specified, and finally {@code --}
 * followed by positional parameters, if any. If the command text includes {@code --}, extra options
 * and other options are inserted before it, and positional parameters are appended to those
 * following it.
 */
@RequiredArgsConstructor
final class ActionFcliCommandResolver {
    private final ActionRunnerContextLocal ctx;

    /**
     * @param args Arguments to be passed to the fcli executor
     * @param literal Whether args must be passed to the executor in literal mode
     * @param displayCmd Command to show in progress messages
     * @param failureCmd Command to show in failure messages
     * @param optionDefaults Options to be added by the executor if not specified through any other means
     */
    record ResolvedFcliCommand(String[] args, boolean literal, String displayCmd, String failureCmd, Map<String, String> optionDefaults) {
        FcliCommandExecutorFactoryBuilder configure(FcliCommandExecutorFactoryBuilder builder) {
            return builder.args(args).literalArguments(literal).strictDefaultOptionsIfNotPresent(optionDefaults);
        }
    }

    /**
     * Evaluate the given command expression, which may either result in an {@link ActionFcliCommandBuilder},
     * or in a legacy command string that will be split on whitespace.
     * @param cmd Command expression to evaluate
     * @param defaultEnvPrefix Prefix to use if not specified on a command builder, may be null
     * @param defaultEnvCustomization Whether to enable environment customization if not specified on a command builder
     */
    ResolvedFcliCommand resolve(TemplateExpression cmd, String defaultEnvPrefix, boolean defaultEnvCustomization) {
        if ( !cmd.isSingleFragment() ) { return resolveLegacy(evalAsLegacyString(cmd), cmd); }
        var rawValue = ctx.getVars().eval(cmd, Object.class);
        if ( unwrap(rawValue) instanceof ActionFcliCommandBuilder builder ) {
            return resolve(builder, defaultEnvPrefix, defaultEnvCustomization);
        }
        // Apply same String conversion as used for legacy (non-builder) evaluation
        return resolveLegacy(ctx.getVars().convert(rawValue, String.class), cmd);
    }

    /**
     * Evaluate the given template as a legacy command string. Each part is evaluated separately, to
     * allow for detecting command builders combined with other text.
     */
    private String evalAsLegacyString(TemplateExpression cmd) {
        if ( cmd.isLiteral() ) { return cmd.getExpressionString(); }
        var result = new StringBuilder();
        for ( var part : cmd.getParts() ) {
            if ( part instanceof LiteralExpression literal ) {
                result.append(literal.getExpressionString());
                continue;
            }
            var rawValue = ctx.getVars().eval(part, Object.class);
            var value = unwrap(rawValue);
            if ( value instanceof ActionFcliCommandBuilder ) {
                throw new FcliSimpleException(String.format(
                    "fcli command builders can't be combined with other text; use a single ${...} expression: %s",
                    cmd.getOriginalExpressionString()));
            }
            var text = ctx.getVars().convert(rawValue, String.class);
            if ( text!=null ) { result.append(text); }
        }
        return result.toString();
    }

    private static Object unwrap(Object value) {
        return value instanceof POJONode pojo ? pojo.getPojo() : value;
    }

    private static ResolvedFcliCommand resolveLegacy(String cmd, TemplateExpression expr) {
        if ( StringUtils.isBlank(cmd) ) { throw new FcliSimpleException("fcli command may not be empty: "+expr.getOriginalExpressionString()); }
        // Replace all whitespace (including newlines) with single space to avoid errors on single-line
        // progress writer, and remove duplicate 'fcli' if included in cmd
        var displayCmd = cmd.replaceAll("^fcli ", "").replaceAll("\\R", " ");
        var cmdWithoutOpts = cmd.replaceAll("\\s+-.*", "");
        var failureCmd = cmdWithoutOpts.startsWith("fcli") ? cmdWithoutOpts : String.format("fcli %s", cmdWithoutOpts);
        return new ResolvedFcliCommand(FcliCommandExecutorFactory.parseCommand(cmd), false, displayCmd, failureCmd, null);
    }

    /**
     * @param builder Command builder to resolve
     * @param defaultEnvPrefix Prefix to use if not specified on the builder, may be null
     * @param defaultEnvCustomization Whether to enable environment customization if not specified on the builder
     */
    ResolvedFcliCommand resolve(ActionFcliCommandBuilder builder, String defaultEnvPrefix, boolean defaultEnvCustomization) {
        var envCustomization = builder.envCustomization()!=null ? builder.envCustomization() : defaultEnvCustomization;
        var envPrefix = StringUtils.isNotBlank(builder.envPrefix()) ? builder.envPrefix() : defaultEnvPrefix;
        if ( envCustomization && StringUtils.isBlank(envPrefix) ) {
            throw new FcliSimpleException("Environment customization for '"+builder+"' requires envPrefix(...)");
        }
        var cmdWords = resolveCmdWords(builder, envCustomization ? envPrefix : null);
        var extraOpts = envCustomization ? splitTrusted(ActionEnvCustomizationHelper.extraOpts(envPrefix)) : List.<String>of();
        checkFixedOptions(builder, envPrefix, extraOpts);
        var options = new ArrayList<String>();
        var params = new ArrayList<String>();
        var optionDefaults = new LinkedHashMap<String, String>();
        for ( var arg : builder.args() ) {
            addArg(arg, options, params, optionDefaults);
        }
        var args = new ArrayList<String>(cmdWords.args());
        args.addAll(extraOpts);
        args.addAll(options);
        if ( cmdWords.params()!=null || !params.isEmpty() ) {
            args.add("--");
            if ( cmdWords.params()!=null ) { args.addAll(cmdWords.params()); }
            args.addAll(params);
        }
        return new ResolvedFcliCommand(args.toArray(String[]::new), true, cmdWords.display(), "fcli "+cmdWords.display(), optionDefaults);
    }

    /**
     * @param args Command words and any options included in the command text
     * @param params Positional parameters following '--' in the command text, or null if no '--'
     * @param display Command display name
     */
    private record CmdWords(List<String> args, List<String> params, String display) {}

    private CmdWords resolveCmdWords(ActionFcliCommandBuilder builder, String envPrefix) {
        if ( builder.cmdType()==CmdType.action ) {
            var action = envPrefix==null
                    ? builder.action()
                    : ActionEnvCustomizationHelper.actionOrDefault(envPrefix, builder.action());
            if ( StringUtils.isBlank(action) ) {
                throw new FcliSimpleException(envPrefix==null
                        ? "#fcli.action(...) requires a non-blank action name"
                        : String.format("No %s action specified; please specify %s", builder.module(), ActionEnvCustomizationHelper.actionEnvName(envPrefix)));
            }
            var args = List.of(builder.module(), "action", "run", FcliCommandExecutorFactory.escapeAtFileReference(action));
            return new CmdWords(args, null, String.format("%s action run %s", builder.module(), action));
        } else {
            var words = Arrays.asList(FcliVariableHelper.resolveVariables(
                    FcliCommandExecutorFactory.parseCommand(builder.cmdText().trim())));
            var display = String.join(" ", words.stream().takeWhile(w->!w.startsWith("-")).toList());
            // Split on '--' in command text, such that options are inserted before rather than after it
            var delimiterIdx = words.indexOf("--");
            return delimiterIdx<0
                    ? new CmdWords(words, null, display)
                    : new CmdWords(words.subList(0, delimiterIdx), words.subList(delimiterIdx+1, words.size()), display);
        }
    }

    private void checkFixedOptions(ActionFcliCommandBuilder builder, String envPrefix, List<String> extraOpts) {
        builder.args().stream()
            .filter(a->a.type()==ArgType.option || a.type()==ArgType.flag)
            .map(Arg::name)
            .filter(name->extraOpts.stream().anyMatch(o->o.equals(name) || o.startsWith(name+"=")))
            .findFirst()
            .ifPresent(name->{
                throw new FcliSimpleException(String.format(
                    "%s_EXTRA_OPTS may not specify %s, as this option is set by the action", envPrefix, name));
            });
    }

    private void addArg(Arg arg, List<String> options, List<String> params, Map<String, String> optionDefaults) {
        switch ( arg.type() ) {
        case option -> options.add(arg.name()+"="+arg.value());
        case flag -> options.add(arg.name());
        case optionDefault -> optionDefaults.put(arg.name(), arg.value());
        case optionsFromGroup -> addGroupOptions(arg.value(), options);
        case param -> params.add(FcliCommandExecutorFactory.escapeAtFileReference(arg.value()));
        case paramsFromText -> params.addAll(splitTrusted(arg.value()));
        }
    }

    private void addGroupOptions(String group, List<String> options) {
        ctx.getConfig().getAction().getCliOptions().forEach((name, option)->{
            if ( group.equals(option.getGroup()) ) {
                var value = ctx.getParameterValues().get(name);
                var text = value==null ? null : ActionFcliCommandBuilder.toText(value);
                if ( StringUtils.isNotBlank(text) ) { options.add("--"+name+"="+text); }
            }
        });
    }

    private static List<String> splitTrusted(String text) {
        return StringUtils.isBlank(text)
                ? List.of()
                : Arrays.asList(FcliVariableHelper.resolveVariables(FcliCommandExecutorFactory.splitArgs(text)));
    }
}
