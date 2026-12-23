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
package com.fortify.cli.common.action.runner;

import static com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction.SpelFunctionCategory.fcli;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.formkiq.graalvm.annotations.Reflectable;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction;
import com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunctionParam;
import com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunctions;
import com.fortify.cli.common.util.EnvHelper;

/**
 * Immutable builder for fcli commands to be run through {@code run.fcli} or {@code with.sessions},
 * created through {@code #fcli.cmd(...)} or {@code #fcli.action(...)}. Every builder method returns
 * a new instance, so a partially configured builder can safely be stored in an action variable and
 * be re-used by multiple steps. Values passed to methods like {@link #option(String, Object)} and
 * {@link #param(Object)} are treated as data: they are passed to the fcli command as single,
 * literal arguments, without splitting, variable resolution or argument file expansion. Only text
 * passed to {@code #fcli.cmd(...)}, {@link #splitArgs(String)} and {@link #splitParams(String)} is
 * parsed as command-line text, so only action authors or pipeline owners should provide such text.
 */
@Reflectable @SpelFunctions
public record ActionFcliCommandBuilder(
        CmdType cmdType, String cmdText, String module, String action,
        String envPrefix, Boolean envCustomization, List<Arg> args)
{
    private static final Pattern OPTION_NAME_PATTERN = Pattern.compile("^--?[^\\s=-][^\\s=]*$");

    public static enum CmdType { cmd, action }
    public static enum ArgType { option, flag, optionDefault, splitArgs, optionsFromGroup, param, splitParams }

    /** Single builder argument; value is the group name for {@link ArgType#optionsFromGroup} */
    @Reflectable
    public static record Arg(ArgType type, String name, String value) {}

    public ActionFcliCommandBuilder {
        args = args==null ? List.of() : List.copyOf(args);
    }

    public static final ActionFcliCommandBuilder forCmd(String cmdText) {
        if ( StringUtils.isBlank(cmdText) ) { throw new FcliSimpleException("#fcli.cmd(...) requires a non-blank command"); }
        return new ActionFcliCommandBuilder(CmdType.cmd, cmdText, null, null, null, null, null);
    }

    public static final ActionFcliCommandBuilder forAction(String module, String action) {
        if ( StringUtils.isBlank(module) ) { throw new FcliSimpleException("#fcli.action(...) requires a non-blank module name"); }
        if ( StringUtils.isBlank(action) ) { throw new FcliSimpleException("#fcli.action(...) requires a non-blank action name"); }
        return new ActionFcliCommandBuilder(CmdType.action, null, module, action, null, null, null);
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the given option, passing the value as a single, literal argument. The option is fixed: \
            if `<envPrefix>_EXTRA_OPTS` also specifies this option, the step fails. Use \
            `.optionDefault(...)` instead if users should be able to override the option value.
            
            The option name must be written by the action author, like `--rel`. The value may be any \
            expression result, like a variable, environment variable or value from external data; \
            `::var::` references, `@file` references, quotes and whitespace in the value are passed \
            as-is. Arrays and lists are passed as a single comma-separated value. If the value is \
            `null` or blank, the option is omitted.
            """,
            returns="New command builder with the given option added")
    public ActionFcliCommandBuilder option(
            @SpelFunctionParam(name="name", desc="option name, like `--rel`") String name,
            @SpelFunctionParam(name="value", desc="option value; option is omitted if `null` or blank") Object value)
    {
        return withOption(ArgType.option, name, value);
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the given flag option, like `--skip-if-exists`, if `enabled` is `true`. Use this for \
            options that don't take a value; like options added through `.option(...)`, the flag \
            may not be specified in `<envPrefix>_EXTRA_OPTS`. The flag name must be written by the \
            action author; the `enabled` value may be any expression result.
            """,
            returns="New command builder with the given flag added if enabled")
    public ActionFcliCommandBuilder flag(
            @SpelFunctionParam(name="name", desc="option name, like `--skip-if-exists`") String name,
            @SpelFunctionParam(name="enabled", desc="whether to add the flag") boolean enabled)
    {
        checkOptionName(name);
        return enabled ? withArg(new Arg(ArgType.flag, name, null)) : this;
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the given option if it hasn't been specified by any other means, like `<envPrefix>_EXTRA_OPTS`, \
            `.splitArgs(...)` or `.optionsFromGroup(...)`. Option aliases are taken into account; for \
            example, specifying `--release` in `<envPrefix>_EXTRA_OPTS` overrides `.optionDefault('--rel', ...)`. \
            The step fails if the command or action doesn't support the given option.
            
            Allowed inputs are the same as for `.option(...)`.
            """,
            returns="New command builder with the given option default added")
    public ActionFcliCommandBuilder optionDefault(
            @SpelFunctionParam(name="name", desc="option name, like `--rel`") String name,
            @SpelFunctionParam(name="value", desc="option value; option is omitted if `null` or blank") Object value)
    {
        return withOption(ArgType.optionDefault, name, value);
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the options from the given `cli.options` group of the current action, like \
            `--name=value`, passing each value as a single, literal argument. Options with a `null` \
            or blank value are omitted; array values are passed as a single comma-separated value.
            """,
            returns="New command builder with the given group added")
    public ActionFcliCommandBuilder optionsFromGroup(
            @SpelFunctionParam(name="group", desc="`cli.options` group name") String group)
    {
        if ( StringUtils.isBlank(group) ) { throw new FcliSimpleException("optionsFromGroup(...) requires a non-blank group name"); }
        return withArg(new Arg(ArgType.optionsFromGroup, null, group));
    }

    @SpelFunction(cat=fcli, desc="""
            Adds options with values taken from environment variables. The mapping lists options and \
            environment variable names, like `--url=FOD_URL --client-id=FOD_CLIENT_ID`; options for \
            which the environment variable isn't defined or blank are omitted. Each environment \
            variable value is passed as a single, literal argument.
            
            The mapping must be written by the action author; values from external sources are \
            not allowed.
            """,
            returns="New command builder with the given options added")
    public ActionFcliCommandBuilder optionsFromEnv(
            @SpelFunctionParam(name="mapping", desc="space-separated `--option=ENV_NAME` pairs") String mapping)
    {
        return withOptionsFromEnv(ArgType.option, "optionsFromEnv", mapping);
    }

    @SpelFunction(cat=fcli, desc="""
            Like `.optionsFromEnv(...)`, but adds the options as defaults, like `.optionDefault(...)`. \
            For example, `.optionDefaultsFromEnv('--copy-from=COPY_FROM_RELEASE --oss=DO_SCA_SCAN')` \
            passes `--copy-from` and `--oss` based on the given environment variables, unless these \
            options were specified in `<envPrefix>_EXTRA_OPTS`.
            
            The mapping must be written by the action author; values from external sources are \
            not allowed.
            """,
            returns="New command builder with the given option defaults added")
    public ActionFcliCommandBuilder optionDefaultsFromEnv(
            @SpelFunctionParam(name="mapping", desc="space-separated `--option=ENV_NAME` pairs") String mapping)
    {
        return withOptionsFromEnv(ArgType.optionDefault, "optionDefaultsFromEnv", mapping);
    }

    private ActionFcliCommandBuilder withOptionsFromEnv(ArgType type, String methodName, String mapping) {
        var result = this;
        if ( StringUtils.isNotBlank(mapping) ) {
            for ( var elt : mapping.trim().split("\\s+") ) {
                var parts = elt.split("=", 2);
                if ( parts.length!=2 || StringUtils.isBlank(parts[1]) ) {
                    throw new FcliSimpleException(String.format("Invalid %s(...) entry, expected --option=ENV_NAME: %s", methodName, elt));
                }
                result = result.withOption(type, parts[0], EnvHelper.env(parts[1]));
            }
        }
        return result;
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the arguments obtained by splitting the given text on whitespace, like the legacy \
            string form of `run.fcli::cmd`. Double quotes group words, `::var::` references are \
            resolved, and `@file` references are expanded. Arguments are added to the options \
            section, before any positional parameters.
            
            Only use this for text written by action authors or pipeline owners, never for values \
            from external sources like repository, branch or server data.
            """,
            returns="New command builder with the given arguments added")
    public ActionFcliCommandBuilder splitArgs(
            @SpelFunctionParam(name="text", desc="command-line text to split; ignored if `null` or blank") String text)
    {
        return StringUtils.isBlank(text) ? this : withArg(new Arg(ArgType.splitArgs, null, text));
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the given positional parameter as a single, literal argument. Positional parameters \
            are passed after a `--` delimiter, so values starting with `-` can't be interpreted as \
            options. The value may be any expression result; `::var::` and `@file` references in the \
            value aren't resolved. If the value is `null`, the parameter is omitted. Lists are \
            rejected; use `.params(...)` instead.
            """,
            returns="New command builder with the given parameter added")
    public ActionFcliCommandBuilder param(
            @SpelFunctionParam(name="value", desc="parameter value; omitted if `null`") Object value)
    {
        if ( isList(value) ) { throw new FcliSimpleException("param(...) doesn't accept lists; use params(...) instead"); }
        var text = toText(value);
        return text==null ? this : withArg(new Arg(ArgType.param, null, text));
    }

    @SpelFunction(cat=fcli, desc="""
            Adds each element of the given list or array as a separate positional parameter. Allowed \
            inputs and processing are the same as for `.param(...)`; `null` elements are omitted.
            """,
            returns="New command builder with the given parameters added")
    public ActionFcliCommandBuilder params(
            @SpelFunctionParam(name="values", desc="list or array of parameter values") Object values)
    {
        if ( values==null ) { return this; }
        if ( !isList(values) ) { throw new FcliSimpleException("params(...) requires a list or array"); }
        var result = this;
        for ( var value : asList(values) ) { result = result.param(value); }
        return result;
    }

    @SpelFunction(cat=fcli, desc="""
            Adds positional parameters obtained by splitting the given text, using the same rules as \
            `.splitArgs(...)`. Like `.param(...)`, the parameters are passed after a `--` delimiter. \
            Only use this for text written by action authors or pipeline owners.
            """,
            returns="New command builder with the given parameters added")
    public ActionFcliCommandBuilder splitParams(
            @SpelFunctionParam(name="text", desc="command-line text to split; ignored if `null` or blank") String text)
    {
        return StringUtils.isBlank(text) ? this : withArg(new Arg(ArgType.splitParams, null, text));
    }

    @SpelFunction(cat=fcli, desc="""
            Sets the environment variable prefix and enables environment customization. With environment \
            customization enabled, `<envPrefix>_EXTRA_OPTS` is added to the command, and for actions, \
            `<envPrefix>_ACTION` overrides the action to run. If `envPrefix` ends with `_ACTION`, this \
            suffix is not duplicated, so `PACKAGE_ACTION` uses `PACKAGE_ACTION` and \
            `PACKAGE_ACTION_EXTRA_OPTS`.
            
            In `run.fcli` instructions, the prefix defaults to the step name, so this method is only \
            needed if the environment variable names differ from the step name.
            """,
            returns="New command builder with the given prefix")
    public ActionFcliCommandBuilder envPrefix(
            @SpelFunctionParam(name="prefix", desc="environment variable prefix, like `SETUP`") String prefix)
    {
        if ( StringUtils.isBlank(prefix) ) { throw new FcliSimpleException("envPrefix(...) requires a non-blank prefix"); }
        return new ActionFcliCommandBuilder(cmdType, cmdText, module, action, prefix, true, args);
    }

    @SpelFunction(cat=fcli, desc="""
            Enables or disables environment customization as described for `.envPrefix(...)`, \
            overriding the `run.fcli.env-customization.default` action configuration setting.
            """,
            returns="New command builder with the given setting")
    public ActionFcliCommandBuilder envCustomization(
            @SpelFunctionParam(name="enabled", desc="whether to enable environment customization") boolean enabled)
    {
        return new ActionFcliCommandBuilder(cmdType, cmdText, module, action, envPrefix, enabled, args);
    }

    @Override
    public String toString() {
        return cmdType==CmdType.action
                ? String.format("%s action run %s", module, action)
                : cmdText;
    }

    private ActionFcliCommandBuilder withOption(ArgType type, String name, Object value) {
        checkOptionName(name);
        if ( value instanceof JsonNode node && node.isObject() ) {
            throw new FcliSimpleException("Option "+name+" doesn't accept an object value");
        }
        var text = toText(value);
        return StringUtils.isBlank(text) ? this : withArg(new Arg(type, name, text));
    }

    private static void checkOptionName(String name) {
        if ( name==null || !OPTION_NAME_PATTERN.matcher(name).matches() ) {
            throw new FcliSimpleException("Invalid option name: "+name);
        }
    }

    private ActionFcliCommandBuilder withArg(Arg arg) {
        var newArgs = new ArrayList<>(args);
        newArgs.add(arg);
        return new ActionFcliCommandBuilder(cmdType, cmdText, module, action, envPrefix, envCustomization, newArgs);
    }

    /** Convert the given value to text; lists are converted to a comma-separated value */
    public static String toText(Object value) {
        if ( value==null ) { return null; }
        if ( value instanceof JsonNode node ) {
            if ( node.isNull() || node.isMissingNode() ) { return null; }
            if ( node.isValueNode() ) { return node.asText(); }
            if ( !node.isArray() ) { return node.toString(); }
        }
        if ( isList(value) ) {
            var elements = asList(value).stream().map(ActionFcliCommandBuilder::toText).filter(StringUtils::isNotBlank).toList();
            return String.join(",", elements);
        }
        return value.toString();
    }

    private static boolean isList(Object value) {
        return value instanceof Collection<?> || (value!=null && value.getClass().isArray())
                || (value instanceof JsonNode node && node.isArray());
    }

    private static List<?> asList(Object value) {
        var result = new ArrayList<Object>();
        if ( value instanceof Iterable<?> iterable ) {
            iterable.forEach(result::add);
        } else {
            for ( int i=0; i<Array.getLength(value); i++ ) { result.add(Array.get(value, i)); }
        }
        return result;
    }
}
