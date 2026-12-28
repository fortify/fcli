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

import lombok.AccessLevel;
import lombok.With;

/**
 * Immutable builder for fcli commands to be run through {@code run.fcli} or {@code with.sessions},
 * created through {@code #fcli.cmd(...)} or {@code #fcli.action(...)}. Every builder method returns
 * a new instance, so a partially configured builder can safely be stored in an action variable and
 * be re-used by multiple steps. Values passed to methods like {@link #option(String, Object)} and
 * {@link #param(Object)} are treated as data: they are passed to the fcli command as single,
 * literal arguments, without splitting, variable resolution or argument file expansion. Text passed
 * to {@code #fcli.cmd(...)} may only contain command words; only text passed to
 * {@link #paramsFromText(String)} is parsed as command-line text, so only action authors or
 * pipeline owners should provide such text.
 */
@Reflectable @SpelFunctions @With(AccessLevel.PRIVATE)
public record ActionFcliCommandBuilder(
        CmdType cmdType, String cmdText, String module, String action,
        String envPrefix, Boolean envCustomization, List<Arg> args)
{
    private static final Pattern OPTION_NAME_PATTERN = Pattern.compile("^--?[^\\s=-][^\\s=]*$");
    private static final Pattern CMD_TEXT_PATTERN = Pattern.compile("^(fcli\\s+)?[a-z0-9][a-z0-9-]*(\\s+[a-z0-9][a-z0-9-]*)*$");
    private static final Pattern VAR_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]+$");
    // Same as the reference syntax accepted by FcliVariableHelper, without option prefix
    private static final Pattern VAR_REF_PATTERN = Pattern.compile("^::[a-zA-Z0-9_]+::.*$");

    public static enum CmdType { cmd, action }
    public static enum ArgType { option, flag, optionDefault, optionsFromGroup, param, paramVar, paramsFromText }

    /** Single builder argument; value is the group name for {@link ArgType#optionsFromGroup}, or the `::name::[propertyPath]` variable reference for {@link ArgType#paramVar} */
    @Reflectable
    public static record Arg(ArgType type, String name, String value) {}

    public ActionFcliCommandBuilder {
        args = args==null ? List.of() : List.copyOf(args);
    }

    public static final ActionFcliCommandBuilder forCmd(String cmdText) {
        if ( StringUtils.isBlank(cmdText) ) { throw new FcliSimpleException("#fcli.cmd(...) requires a non-blank command"); }
        if ( !CMD_TEXT_PATTERN.matcher(cmdText.trim()).matches() ) {
            throw new FcliSimpleException(String.format(
                "#fcli.cmd(...) only accepts command words, like 'fod sast-scan start'; add options through "
                + ".option(...), .optionIfSet(...), .flag(...) or .flags(...), and positional parameters through "
                + ".param(...) or .paramVar(...): %s", cmdText));
        }
        return new ActionFcliCommandBuilder(CmdType.cmd, cmdText, null, null, null, null, null);
    }

    public static final ActionFcliCommandBuilder forAction(String module, String action) {
        if ( StringUtils.isBlank(module) ) { throw new FcliSimpleException("#fcli.action(...) requires a non-blank module name"); }
        // A blank action is allowed, as it may be provided through <envPrefix>_ACTION
        return new ActionFcliCommandBuilder(CmdType.action, null, module, StringUtils.isBlank(action) ? null : action, null, null, null);
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the given option, passing the value as a single, literal argument. The option is fixed: \
            if `<envPrefix>_EXTRA_OPTS` also specifies this option under the same name, the step fails. \
            Other ways of specifying the option, like an alias or an `@file` argument file, may also be \
            rejected for regular fcli commands; for actions, the fixed value takes precedence. Use \
            `.optionDefault(...)` instead if users should be able to override the option value.

            The option name must be written by the action author, like `--rel`. The value may be any \
            expression result, like a variable, environment variable or value from external data. The \
            value is passed literally: `::var::` fcli variable references aren't resolved, `@file` \
            references aren't expanded, and quotes and whitespace are passed as part of the value; use \
            for example `#var('name').property` to pass an fcli variable property value. Arrays and \
            lists are passed as a single comma-separated value. The step fails if the value is `null` \
            or blank; use `.optionIfSet(...)` for optional values.
            """,
            returns="New command builder with the given option added")
    public ActionFcliCommandBuilder option(
            @SpelFunctionParam(name="name", desc="option name, like `--rel`") String name,
            @SpelFunctionParam(name="value", desc="option value; may not be `null` or blank") Object value)
    {
        return withOption(ArgType.option, "option", name, value, true);
    }

    @SpelFunction(cat=fcli, desc="""
            Like `.option(...)`, but omits the option if the value is `null` or blank, rather than \
            failing the step. Use this for optional values, like an action option that the user \
            may or may not have specified. Like for `.option(...)`, the value is passed literally, \
            without resolving `::var::` references or expanding `@file` references.
            """,
            returns="New command builder with the given option added if the value is set")
    public ActionFcliCommandBuilder optionIfSet(
            @SpelFunctionParam(name="name", desc="option name, like `--rel`") String name,
            @SpelFunctionParam(name="value", desc="option value; option is omitted if `null` or blank") Object value)
    {
        return withOption(ArgType.option, "optionIfSet", name, value, false);
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the given flag option, like `--skip-if-exists`, if `enabled` is `true`. Use this for \
            options that don't take a value; like options added through `.option(...)`, the flag \
            may not be specified in `<envPrefix>_EXTRA_OPTS`. The flag name must be written by the \
            action author; the `enabled` value may be any boolean expression result. The step fails \
            if `enabled` is `null`.
            """,
            returns="New command builder with the given flag added if enabled")
    public ActionFcliCommandBuilder flag(
            @SpelFunctionParam(name="name", desc="option name, like `--skip-if-exists`") String name,
            @SpelFunctionParam(name="enabled", desc="whether to add the flag; may not be `null`") Boolean enabled)
    {
        checkOptionName(name);
        if ( enabled==null ) { throw missingValue("flag", name); }
        return enabled ? withArg(new Arg(ArgType.flag, name, null)) : this;
    }

    @SpelFunction(cat=fcli, desc="""
            Adds each of the given flag options, like `.flag(name, true)` for each element. For example, \
            `.flags({'--test-exceeding-quota', '--default-quota-fallback'})`; an empty list adds no \
            flags. Elements must be option names without a value; the step fails if the list or any \
            of its elements is `null` or blank. The flag names must be written by the action author.
            """,
            returns="New command builder with the given flags added")
    public ActionFcliCommandBuilder flags(
            @SpelFunctionParam(name="names", desc="list or array of option names, like `{'--skip-if-exists'}`") Object names)
    {
        if ( !isList(names) ) { throw new FcliSimpleException(String.format("%s: flags(...) requires a list or array", this)); }
        var result = this;
        for ( var name : asList(names) ) {
            if ( isList(name) || StringUtils.isBlank(toText(name)) ) { throw missingValue("flags", null); }
            result = result.flag(toText(name), true);
        }
        return result;
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the given option if it hasn't been specified by any other means, like `<envPrefix>_EXTRA_OPTS` \
            or `.optionsFromGroup(...)`. Option aliases are taken into account; for \
            example, specifying `--release` in `<envPrefix>_EXTRA_OPTS` overrides `.optionDefault('--rel', ...)`. \
            The step fails if the command or action doesn't support the given option.

            Allowed inputs are the same as for `.option(...)`; the value is passed literally, without \
            resolving `::var::` references or expanding `@file` references. The step fails if the value \
            is `null` or blank; use `.optionDefaultIfSet(...)` for optional values, or \
            `.optionDefaultsFromEnv(...)` for defaults taken from environment variables that may not be set.
            """,
            returns="New command builder with the given option default added")
    public ActionFcliCommandBuilder optionDefault(
            @SpelFunctionParam(name="name", desc="option name, like `--rel`") String name,
            @SpelFunctionParam(name="value", desc="option value; may not be `null` or blank") Object value)
    {
        return withOption(ArgType.optionDefault, "optionDefault", name, value, true);
    }

    @SpelFunction(cat=fcli, desc="""
            Like `.optionDefault(...)`, but omits the option default if the value is `null` or blank, \
            rather than failing the step. Use this for optional values, like an action option that \
            the user may or may not have specified.
            """,
            returns="New command builder with the given option default added if the value is set")
    public ActionFcliCommandBuilder optionDefaultIfSet(
            @SpelFunctionParam(name="name", desc="option name, like `--rel`") String name,
            @SpelFunctionParam(name="value", desc="option value; option default is omitted if `null` or blank") Object value)
    {
        return withOption(ArgType.optionDefault, "optionDefaultIfSet", name, value, false);
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the options from the given `cli.options` group of the current action, like \
            `--name=value`, passing each value as a single, literal argument, without resolving \
            `::var::` references or expanding `@file` references. Options with a `null` or blank \
            value are omitted; array values are passed as a single comma-separated value.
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
            variable value is passed as a single, literal argument, without resolving `::var::` \
            references or expanding `@file` references.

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
                result = result.withOption(type, methodName, parts[0], EnvHelper.scopedEnv(parts[1]), false);
            }
        }
        return result;
    }

    @SpelFunction(cat=fcli, desc="""
            Adds the given positional parameter as a single, literal argument. Positional parameters \
            are passed after a `--` delimiter, so values starting with `-` can't be interpreted as \
            options; for `fcli tool * run` commands, positional parameters are passed to the tool. The \
            value may be any expression result. The value is passed literally: `::var::` fcli variable \
            references aren't resolved, `@file` references aren't expanded, and quotes and whitespace \
            are passed as part of the value; use `.paramVar(...)` to pass the value of an fcli variable. \
            The step fails if the value is `null` or blank. Lists are rejected; use `.params(...)` instead.
            """,
            returns="New command builder with the given parameter added")
    public ActionFcliCommandBuilder param(
            @SpelFunctionParam(name="value", desc="parameter value; may not be `null` or blank") Object value)
    {
        if ( isList(value) ) { throw new FcliSimpleException("param(...) doesn't accept lists; use params(...) instead"); }
        var text = toText(value);
        if ( StringUtils.isBlank(text) ) { throw missingValue("param", null); }
        return withArg(new Arg(ArgType.param, null, text));
    }

    @SpelFunction(cat=fcli, desc="""
            Adds a positional parameter holding the value of the given fcli variable, using the same \
            syntax as fcli variable references on the command line, with or without the surrounding \
            `::`: `name` or `::name::` resolve to the value of the variable's default property, as \
            stored through the `--store` option of an earlier fcli command, while `::name::propertyPath` \
            resolves to the given property path, like `::av::application.name`. For example, \
            `#fcli.cmd('ssc artifact wait-for').paramVar('myArtifact')` waits for the artifact stored \
            through `--store=myArtifact`. Like `.param(...)`, the resolved value is passed as a single, \
            literal argument after a `--` delimiter. The step fails if the reference is invalid, if the \
            variable doesn't exist, or if the (default) property value is `null`.
            """,
            returns="New command builder with the given variable parameter added")
    public ActionFcliCommandBuilder paramVar(
            @SpelFunctionParam(name="ref", desc="fcli variable name or reference, like `myArtifact`, `::myArtifact::` or `::av::application.name`") String ref)
    {
        if ( StringUtils.isBlank(ref) ) { throw missingValue("paramVar", null); }
        String normalized;
        if ( VAR_NAME_PATTERN.matcher(ref).matches() ) {
            normalized = "::"+ref+"::";
        } else if ( VAR_REF_PATTERN.matcher(ref).matches() ) {
            normalized = ref;
        } else {
            throw new FcliSimpleException(String.format("%s: invalid paramVar(...) variable reference: %s", this, ref));
        }
        return withArg(new Arg(ArgType.paramVar, null, normalized));
    }

    @SpelFunction(cat=fcli, desc="""
            Adds each element of the given list or array as a separate positional parameter. Allowed \
            inputs and processing are the same as for `.param(...)`; the step fails if the list or any \
            of its elements is `null` or blank.
            """,
            returns="New command builder with the given parameters added")
    public ActionFcliCommandBuilder params(
            @SpelFunctionParam(name="values", desc="list or array of parameter values") Object values)
    {
        if ( !isList(values) ) { throw new FcliSimpleException(String.format("%s: params(...) requires a list or array", this)); }
        var result = this;
        for ( var value : asList(values) ) {
            if ( !isList(value) && StringUtils.isBlank(toText(value)) ) { throw missingValue("params", null); }
            result = result.param(value);
        }
        return result;
    }

    @SpelFunction(cat=fcli, desc="""
            Adds positional parameters obtained by splitting the given text on whitespace, like the \
            legacy string form of `run.fcli::cmd`. Double quotes group words, `::var::` references \
            are resolved, and `@file` references are expanded. Like `.param(...)`, the parameters are \
            passed after a `--` delimiter; for `fcli tool * run` commands, they are passed to the tool. \
            For example, `.paramsFromText(cli.extraOpts)` passes user-specified extra options to the tool.

            Only use this for text written by action authors or pipeline owners, never for values \
            from external sources like repository, branch or server data.
            """,
            returns="New command builder with the given parameters added")
    public ActionFcliCommandBuilder paramsFromText(
            @SpelFunctionParam(name="text", desc="command-line text to split; ignored if `null` or blank") String text)
    {
        return StringUtils.isBlank(text) ? this : withArg(new Arg(ArgType.paramsFromText, null, text));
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
        return withEnvPrefix(prefix).withEnvCustomization(true);
    }

    @SpelFunction(cat=fcli, desc="""
            Enables or disables environment customization as described for `.envPrefix(...)`, \
            overriding the `run.fcli.env-customization.default` action configuration setting.
            """,
            returns="New command builder with the given setting")
    public ActionFcliCommandBuilder envCustomization(
            @SpelFunctionParam(name="enabled", desc="whether to enable environment customization") boolean enabled)
    {
        return withEnvCustomization(enabled);
    }

    @Override
    public String toString() {
        return cmdType==CmdType.action
                ? String.format("%s action run %s", module, action)
                : cmdText;
    }

    private ActionFcliCommandBuilder withOption(ArgType type, String methodName, String name, Object value, boolean required) {
        checkOptionName(name);
        if ( value instanceof JsonNode node && node.isObject() ) {
            throw new FcliSimpleException("Option "+name+" doesn't accept an object value");
        }
        var text = toText(value);
        if ( StringUtils.isNotBlank(text) ) { return withArg(new Arg(type, name, text)); }
        if ( required ) { throw missingValue(methodName, name); }
        return this;
    }

    private FcliSimpleException missingValue(String methodName, String name) {
        var hint = switch ( methodName ) {
            case "option", "optionDefault" -> String.format("; use .%sIfSet(...) if this option is optional", methodName);
            default -> "";
        };
        return new FcliSimpleException(String.format("%s: %s(%s) value may not be null or blank%s",
                this, methodName, name==null ? "" : "'"+name+"', ...", hint));
    }

    private static void checkOptionName(String name) {
        if ( name==null || !OPTION_NAME_PATTERN.matcher(name).matches() ) {
            throw new FcliSimpleException("Invalid option name: "+name);
        }
    }

    private ActionFcliCommandBuilder withArg(Arg arg) {
        var newArgs = new ArrayList<>(args);
        newArgs.add(arg);
        return withArgs(newArgs);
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
