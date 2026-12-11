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

import static com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction.SpelFunctionCategory.date;
import static com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction.SpelFunctionCategory.fcli;
import static com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction.SpelFunctionCategory.fortify;
import static com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction.SpelFunctionCategory.http;
import static com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction.SpelFunctionCategory.internal;
import static com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction.SpelFunctionCategory.txt;
import static com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction.SpelFunctionCategory.util;
import static com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction.SpelFunctionCategory.workflow;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.jsoup.parser.Parser;
import org.jsoup.safety.Safelist;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.formkiq.graalvm.annotations.Reflectable;
import com.fortify.cli.common.action.helper.ActionLoaderHelper;
import com.fortify.cli.common.action.helper.git.ActionGitSpelFunctions;
import com.fortify.cli.common.action.schema.ActionSchemaDescriptorFactory;
import com.fortify.cli.common.ci.LocalRepoInfo;
import com.fortify.cli.common.cli.util.FcliCommandExecutorFactory;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.json.FortifyTraceNodeHelper;
import com.fortify.cli.common.json.JSONDateTimeConverter;
import com.fortify.cli.common.json.JsonHelper;
import com.fortify.cli.common.spel.fn.descriptor.SpelFunctionDescriptorsFactory;
import com.fortify.cli.common.spel.fn.descriptor.annotation.RenderSubFunctionsMode;
import com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunction;
import com.fortify.cli.common.spel.fn.descriptor.annotation.SpelFunctionParam;
import com.fortify.cli.common.util.EnvHelper;
import com.fortify.cli.common.util.FcliBuildProperties;
import com.fortify.cli.common.util.IssueSourceFileResolver;
import com.fortify.cli.common.util.StringHelper;
import com.fortify.cli.common.variable.FcliVariableHelper;

import lombok.NoArgsConstructor;

@Reflectable @NoArgsConstructor
public class ActionSpelFunctions {
    private static final String CODE_START = "\n===== CODE START =====\n";
    private static final String CODE_END   = "\n===== CODE END =====\n";
    private static final Pattern CODE_PATTERN = Pattern.compile(String.format("%s(.*?)%s", CODE_START, CODE_END), Pattern.DOTALL);
    private static final Pattern uriPartsPattern = Pattern.compile("^(?<serverUrl>(?:(?<protocol>[A-Za-z]+):)?(\\/{0,3})(?<host>[0-9.\\-A-Za-z]+)(?::(?<port>\\d+))?)(?<path>\\/(?<relativePath>[^?#]*))?(?:\\?(?<query>[^#]*))?(?:#(?<fragment>.*))?$");
    @SpelFunction(cat=util, desc="Resolves the given path against the current working directory.",
            returns="The absolute, normalized path")
    public static final String resolveAgainstCurrentWorkDir(
            @SpelFunctionParam(name="path", desc="the path to resolve against the current working directory") String path)
    {
        return Path.of(".").resolve(path).toAbsolutePath().normalize().toString();
    }

    @SpelFunction(cat=workflow, desc = "Throws an error with the given message if the first argument evaluates to true.",
            returns="`true` if no error is thrown")
    public static final boolean check(
            @SpelFunctionParam(name="throwError", desc="if `true`, an error will be thrown") boolean throwError,
            @SpelFunctionParam(name="msg", desc="the error message") String msg)
    {
        if (throwError) {
            throw new FcliActionStepException(msg);
        } else {
            return true;
        }
    }

    @SpelFunction(cat=txt, desc = "Repeats the input text a specified number of times.",
            returns= "The input text repeated the given number of times")
    public static final String repeat(
            @SpelFunctionParam(name="input", desc="the text to repeat.") String text,
            @SpelFunctionParam(name="count", desc="the number of times to repeat the text; if <=0, an empty string will be returned") int count)
    {
        if (count <= 0) { return ""; }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) { sb.append(text);}
        return sb.toString();
    }

    @SpelFunction(cat=txt, desc = "Converts the given HTML string into plain text.",
            returns="The plain text extracted from the input HTML, or `null` if the input is `null`")
    public static final String htmlToText(
            @SpelFunctionParam(name="html", desc="the HTML string to convert to plain text; may be `null`") String html)
    {
        if (html == null) { return null; }
        Document document = ActionSpelFunctionsJsoupHelper.asDocument(html);
        return ActionSpelFunctionsJsoupHelper.documentToPlainText(document);
    }

    @SpelFunction(cat=txt, desc = "Converts the given HTML string into a single-line plain text string by removing all HTML tags.",
            returns="The plain text representation of the given HTML input, or `null` if the input is `null`")
    public static final String htmlToSingleLineText(
            @SpelFunctionParam(name="html", desc="the HTML string to convert to single-line plain text") String html)
    {
        if (html == null) { return null; }
        return Jsoup.clean(html, "", Safelist.none());
    }

    @SpelFunction(cat=fortify, desc = "Cleans the given rule description and returns it as plain text.",
            returns="The cleaned rule description, or empty string if input is `null`")
    public static final String cleanRuleDescription(
            @SpelFunctionParam(name="ruleDescription", desc="the rule description string to be cleaned; may be `null`") String description)
    {
        if (description == null) { return ""; }
        Document document = ActionSpelFunctionsJsoupHelper.asDocument(description);
        var paragraphs = document.select("Paragraph");
        for (var p : paragraphs) {
            var altParagraph = p.select("AltParagraph");
            if (!altParagraph.isEmpty()) { p.replaceWith(new TextNode(String.join("\n\n", altParagraph.eachText())));}
            else { p.remove(); }
        }
        document.select("IfDef").remove();
        document.select("ConditionalText").remove();
        return ActionSpelFunctionsJsoupHelper.documentToPlainText(document);
    }

    @SpelFunction(cat=fortify, desc = "Cleans the given issue description and returns it as plain text.",
            returns="The cleaned issue description, or empty string if input is `null`")
    public static final String cleanIssueDescription(
            @SpelFunctionParam(name="issueDescription", desc="the issue description string to be cleaned") String description)
    {
        if (description == null) { return ""; }
        Document document = ActionSpelFunctionsJsoupHelper.asDocument(description);
        document.select("AltParagraph").remove();
        return ActionSpelFunctionsJsoupHelper.documentToPlainText(document);
    }

    @SpelFunction(cat=http, desc = "Retrieves a given part of the given URI",
            returns="Requested part of the given URI, or `null` if part name is not valid or not present")
    public static final String uriPart(
            @SpelFunctionParam(name="uri", desc="URI from which to retrieve the requested part") String uriString,
            @SpelFunctionParam(name="part", desc="URI part to be returned; may be one of serverUrl, protocol, host, port, path, relativePath, query, fragment") String part)
    {
        if ( StringUtils.isBlank(uriString) ) {return null;}
        Matcher matcher = uriPartsPattern.matcher(uriString);
        return matcher.matches() ? matcher.group(part) : null;
    }

    @SpelFunction(cat=date, desc = """
            Returns either current or given date/time formatted according to the given formatter pattern. See
            'Patterns for Formatting and Parsing' section at
            https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/format/DateTimeFormatter.html
            for details on formatter pattern syntax. If the given date/time doesn't include time zone, system
            default time zone will be assumed.
            """,
            returns="Formatted date/time")
    public static final String formatDateTime(
            @SpelFunctionParam(name="fmt", desc="formatter pattern used to format given or current date/time") String pattern,
            @SpelFunctionParam(
            desc = "optional date/time in JSON format to be formatted; if not specified, current date/time will be formatted",
            name="input", type = "string", optional = true) String... dateStrings)
    {
        var dateString = dateStrings == null || dateStrings.length == 0 ? currentDateTime() : dateStrings[0];
        return formatDateTimeWithZoneId(pattern, dateString, ZoneId.systemDefault());
    }

    @SpelFunction(cat=date, desc = """
            Returns given date/time formatted according to the given formatter pattern. See 'Patterns for Formatting
            and Parsing' section at
            https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/format/DateTimeFormatter.html
            for details on formatter pattern syntax. If the given date/time doesn't include time zone, the given
            default time zone id will be used.
            """,
            returns="Formatted date/time")
    public static final String formatDateTimeWithZoneId(
            @SpelFunctionParam(name="fmt", desc="formatter pattern used to format given date/time") String pattern,
            @SpelFunctionParam(name="input", desc="date/time in JSON format to be formatted") String dateString,
            @SpelFunctionParam(name="tz", desc="default time zone id if given date/time doesn't include time zone") ZoneId defaultZoneId)
    {
        ZonedDateTime zonedDateTime = new JSONDateTimeConverter(defaultZoneId).parseZonedDateTime(dateString);
        return DateTimeFormatter.ofPattern(pattern).format(zonedDateTime);
    }

    @SpelFunction(cat=date, desc = """
            Converts given date/time to UTC time zone and formats the result according to the given formatter pattern.
            See 'Patterns for Formatting and Parsing' section at
            https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/format/DateTimeFormatter.html
            for details on formatter pattern syntax. If the given date/time doesn't include time zone, system
            default time zone will be assumed.
            """,
            returns="Formatted date/time")
    public static final String formatDateTimeAsUTC(
            @SpelFunctionParam(name="fmt", desc="formatter pattern used to format given date/time") String pattern,
            @SpelFunctionParam(name="input", desc="date/time in JSON format to be formatted") String dateString)
    {
        return formatDateTimewithZoneIdAsUTC(pattern, dateString, ZoneId.systemDefault());
    }

    @SpelFunction(cat=date, desc = """
            Converts given date/time to UTC time zone and formats the result according to the given formatter pattern.
            See 'Patterns for Formatting and Parsing' section at
            https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/format/DateTimeFormatter.html
            for details on formatter pattern syntax. If the given date/time doesn't include time zone, the given
            default time zone id will be used.
            """,
            returns="Formatted date/time")
    public static final String formatDateTimewithZoneIdAsUTC(
            @SpelFunctionParam(name="fmt", desc="formatter pattern used to format given date/time") String pattern,
            @SpelFunctionParam(name="input", desc="date/time in JSON format to be formatted") String dateString,
            @SpelFunctionParam(name="tz", desc="default time zone id if given date/time doesn't include time zone") ZoneId defaultZoneId)
    {
        ZonedDateTime zonedDateTime = new JSONDateTimeConverter(defaultZoneId).parseZonedDateTime(dateString);
        LocalDateTime utcDateTime = LocalDateTime.ofInstant(zonedDateTime.toInstant(), ZoneOffset.UTC);
        return DateTimeFormatter.ofPattern(pattern).format(utcDateTime);
    }

    @SpelFunction(cat=date, returns="The current date/time as `yyyy-MM-dd HH:mm:ss`")
    public static final String currentDateTime() {
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").format(LocalDateTime.now());
    }

    @SpelFunction(cat=workflow, desc= """
            Constructs an fcli command for running an fcli action based on function arguments combined with
            user-supplied environment variables. Example environment variable names:

            * If `envPrefix` is `SETUP`, we look for `SETUP_ACTION` and `SETUP_EXTRA_OPTS`
            * If `envPrefix` is `PACKAGE_ACTION`, we look for `PACKAGE_ACTION` and `PACKAGE_ACTION_EXTRA_OPTS`

            As can be seen in the second example, if the given envPrefix already ends with `_ACTION`, \
            the extra `_ACTION` suffix is skipped to avoid variable names like `PACKAGE_ACTION_ACTION`. \
            Note though that we do keep `_ACTION` in `*_ACTION_EXTRA_OPTS`, to allow for having both \
            PACKAGE_EXTRA_OPTS (on the `scancentral package` command), and PACKAGE_ACTION_EXTRA_OPTS \
            (on the `fcli * action run package` command).

            This function returns an fcli command like `fcli <module> action run <action> <extra-opts>`,
            where:

            * `<module>` is taken from the corresponding function argument
            * `<action>` is taken from either environment variable (if defined) or function argument, \
            allowing the user to run a custom    fcli action instead of built-in action
            * `<extra-opts>` is taken from environment variable
            """,
            returns="`fcli <module> action run <action> <extra-opts>`")
    public static final String actionCmd(
            @SpelFunctionParam(name="envPrefix", desc="environment variable prefix") String envPrefix,
            @SpelFunctionParam(name="moduleName", desc="fcli module name") String moduleName,
            @SpelFunctionParam(name="actionName", desc="fcli action name") String actionName)
    {
        return String.format("fcli %s action run \"%s\" %s",
                moduleName,
                ActionSpelFunctionsHelper.envOrDefault(envPrefix.replaceAll("_ACTION$", ""), "ACTION", actionName),
                extraOpts(envPrefix));
    }

    @SpelFunction(cat=workflow, desc = """
            Returns the given fcli command, amended with extra options specified in an optional,
            user-supplied environment variable named `<envPrefix>_EXTRA_OPTS`.
            """,
            returns="`<cmd> <extra-opts>`")
    public static final String fcliCmd(
            @SpelFunctionParam(name="envPrefix", desc="the environment variable prefix used to determine extra options") String envPrefix,
            @SpelFunctionParam(name="cmd", desc="the base command to be executed") String cmd)
    {
        return String.format("%s %s", cmd, extraOpts(envPrefix));
    }

    @SpelFunction(cat=workflow, desc = """
            Array form of `#actionCmd(...)`, for use as a standalone element in an array-form `run.fcli::cmd`. \
            Returns the arguments for running an fcli action, followed by the arguments obtained by splitting the \
            optional, user-supplied `<envPrefix>_EXTRA_OPTS` environment variable using `#splitArgs(...)`. \
            See `#actionCmd(...)` for details on how `<envPrefix>` is used to determine the action to run.
            """,
            returns="List of arguments for `<module> action run <action> <extra-opts>`")
    public static final List<String> actionCmdArgs(
            @SpelFunctionParam(name="envPrefix", desc="environment variable prefix") String envPrefix,
            @SpelFunctionParam(name="moduleName", desc="fcli module name") String moduleName,
            @SpelFunctionParam(name="actionName", desc="fcli action name") String actionName)
    {
        var result = new SplitArgs(moduleName, "action", "run",
                ActionSpelFunctionsHelper.envOrDefault(envPrefix.replaceAll("_ACTION$", ""), "ACTION", actionName));
        result.addAll(splitArgs(extraOpts(envPrefix)));
        return result;
    }

    @SpelFunction(cat=workflow, desc = """
            Array form of `#fcliCmd(...)`, for use as a standalone element in an array-form `run.fcli::cmd`. \
            Returns the arguments obtained by splitting the given base command, including resolving any \
            `::varName::` references, followed by the arguments obtained by splitting the optional, \
            user-supplied `<envPrefix>_EXTRA_OPTS` environment variable using `#splitArgs(...)`.
            """,
            returns="List of arguments for `<cmd> <extra-opts>`")
    public static final List<String> fcliCmdArgs(
            @SpelFunctionParam(name="envPrefix", desc="the environment variable prefix used to determine extra options") String envPrefix,
            @SpelFunctionParam(name="cmd", desc="the base command to be executed; this must be static text, not contain untrusted values") String cmd)
    {
        var result = new SplitArgs(FcliVariableHelper.resolveVariables(FcliCommandExecutorFactory.parseCommand(cmd)));
        result.addAll(splitArgs(extraOpts(envPrefix)));
        return result;
    }

    @SpelFunction(cat=workflow, desc = """
            Splits the given string into arguments using the same rules as the string form of `run.fcli::cmd`: \
            arguments are separated by whitespace, double quotes can be used to group words, `::varName::` references \
            to fcli variables are resolved, and `@file` references are expanded by fcli. This function should only be \
            used for text supplied by action authors or pipeline owners, like `*_EXTRA_OPTS` environment variables, \
            and never for values obtained from external sources like repository, branch or server data.
            """,
            returns="List of arguments; an empty list if the given string is blank")
    public static final List<String> splitArgs(
            @SpelFunctionParam(name="args", desc="the string to be split") String args)
    {
        return new SplitArgs(FcliVariableHelper.resolveVariables(FcliCommandExecutorFactory.splitArgs(args)));
    }

    @SpelFunction(cat=workflow, desc = """
            Returns the value of an fcli variable, as stored for example through the `--store` option of an fcli \
            command. This allows for referencing stored variables in evaluated elements of an array-form \
            `run.fcli::cmd`, where `::varName::` references aren't resolved. If no property is specified, \
            the default property of the variable is returned.
            """,
            returns="Value of the given fcli variable property")
    public static final String fcliVar(
            @SpelFunctionParam(name="name", desc="the fcli variable name") String name,
            @SpelFunctionParam(name="property", desc="optional name or path of the variable property to return", type="string", optional=true) String... property)
    {
        return FcliVariableHelper.resolveVariableValue(name, property==null || property.length==0 ? null : property[0]);
    }

    @SpelFunction(cat=workflow, desc = """
            Array form of `#opt(...)`: Returns `name=value` if the value is not blank, or `null` if the \
            value is blank, in which case the element is omitted from an array-form `run.fcli::cmd`.
            """,
            returns="`name=value` if value is not blank, `null` otherwise")
    public static final String optArg(
            @SpelFunctionParam(name="name", desc="the option name") String name,
            @SpelFunctionParam(name="value", desc="the option value; if blank, function returns `null`") String value)
    {
        return StringUtils.isBlank(value) ? null : String.format("%s=%s", name, value);
    }

    @SpelFunction(cat=workflow, desc="""
            Returns a skip reason if there's no action available to be run. If user configured a custom action \
            for the given `envPrefix` (also see `#actionCmd(...)`, we assume that the action exists and thus \
            return `null`. Otherwise, we check whether the given (built-in) action name is not blank and exists;
            if not, we return an appropriate skip reason.
            """,
            returns="Skip reason or `null` if no reason to skip")
    public static final String actionCmdSkipNoActionReason(
            @SpelFunctionParam(name="envPrefix", desc="the environment variable prefix used to check the action environment variable") String envPrefix,
            @SpelFunctionParam(name="moduleName", desc="the name of the module to check for built-in actions") String moduleName,
            @SpelFunctionParam(name="actionName", desc="the name of the action to check for availability") String actionName)
    {
        var actionEnvValue = EnvHelper.env(String.format("%s_ACTION", envPrefix.replaceAll("_ACTION$", "")));
        if (StringUtils.isBlank(actionEnvValue)) {
            if (StringUtils.isBlank(actionName)) {
                return "No built-in action available";
            }
            if (!ActionSpelFunctionsHelper.hasBuiltInAction(moduleName, actionName)) {
                return String.format("Built-in %s action %s doesn't exist", moduleName, actionName);
            }
        }
        return null;
    }

    @SpelFunction(cat=workflow, desc="""
            For use with `run.fcli::skip.if-reason`, returns a skip reason if either user explicitly \
            set `DO_<envPrefix>` to `false`, or if `skipByDefault` is `true` and user didn't explicitly \
            set `DO_<envPrefix>` to `true`. Note that `DO_<envPrefix>: true` is implied if either \
            `<envPrefix>_ACTION` or `<envPrefix>_EXTRA_OPTS` have been set.
            """,
            returns="Skip reason or `null` if no reason to skip")
    public static final String actionCmdSkipFromEnvReason(
            @SpelFunctionParam(name="envPrefix", desc="the environment variable prefix used to construct related environment variable names") String envPrefix,
            @SpelFunctionParam(name="skipByDefault", desc="flag indicating whether to skip by default when no relevant environment variables are set") boolean skipByDefault)
    {
        var doEnvName = String.format("DO_%s", envPrefix);
        var doEnvValue = EnvHelper.env(doEnvName);
        if (StringUtils.isNotBlank(doEnvValue)) {
            switch (doEnvValue.toLowerCase()) {
            case "true":
                return null;
            case "false":
                return String.format("%s set to 'false'", doEnvName);
            default:
                throw new FcliSimpleException(String
                        .format("%s must be either blank, true, or false; current value: %s", doEnvName, doEnvValue));
            }
        }
        var actionEnvValue = EnvHelper.env(String.format("%s_ACTION", envPrefix.replaceAll("_ACTION$", "")));
        var extraOptsEnvValue = EnvHelper.env(String.format("%s_EXTRA_OPTS", envPrefix));
        if (StringUtils.isNotBlank(actionEnvValue) || StringUtils.isNotBlank(extraOptsEnvValue)) {
            return null;
        }
        return skipByDefault ? String.format("Set %s to 'true' to enable this step", doEnvName) : null;
    }

    @SpelFunction(cat=workflow, desc="""
            For use with `run.fcli::skip.if-reason`, returns a skip reason if either user explicitly \
            set `DO_<envPrefix>` to `false`, or if `skipByDefault` is `true` and user didn't explicitly \
            set `DO_<envPrefix>` to `true`. Note that `DO_<envPrefix>==true` is implied if \
            `<envPrefix>_EXTRA_OPTS` has been set.
            """,
            returns="Skip reason or `null` if no reason to skip")
    public static final String fcliCmdSkipFromEnvReason(
            @SpelFunctionParam(name="envPrefix", desc="the environment variable prefix used to construct related environment variable names") String envPrefix,
            @SpelFunctionParam(name="skipByDefault", desc="flag indicating whether to skip by default when no relevant environment variables are set") boolean skipByDefault)
    {
        var doEnvName = String.format("DO_%s", envPrefix);
        var doEnvValue = EnvHelper.env(doEnvName);
        if (StringUtils.isNotBlank(doEnvValue)) {
            switch (doEnvValue.toLowerCase()) {
            case "true":
                return null;
            case "false":
                return String.format("%s set to 'false'", doEnvName);
            default:
                throw new FcliSimpleException(String
                        .format("%s must be either blank, true, or false; current value: %s", doEnvName, doEnvValue));
            }
        }
        var extraOptsEnvValue = EnvHelper.env(String.format("%s_EXTRA_OPTS", envPrefix));
        if (StringUtils.isNotBlank(extraOptsEnvValue)) {
            return null;
        }
        return skipByDefault ? String.format("Set %s to 'true' to enable this step", doEnvName) : null;
    }

    @SpelFunction(cat=workflow, desc="""
            For use with `run.fcli::skip.if-reason`, returns the given skip reason if `skip` is \
            `true`, otherwise `null` is returned.
            """,
            returns="Skip reason or `null` if no reason to skip")
    public static final String skipReasonIf(
            @SpelFunctionParam(name="skip", desc="the condition indicating whether to skip") boolean skip,
            @SpelFunctionParam(name="reason", desc="the reason to return if skipping") String reason)
    {
        return skip ? reason : null;
    }

    @SpelFunction(cat=workflow, desc="""
            For use with `run.fcli::skip.if-reason`, returns a skip reason if the given environment \
            variable hasn't been set, otherwise `null` is returned.
            """,
            returns="Skip reason or `null` if no reason to skip")
    public static final String skipBlankEnvReason(
            @SpelFunctionParam(name="", desc="the name of the environment variable to check") String envName)
    {
        return StringUtils.isNotBlank(EnvHelper.env(envName)) ? null : String.format("%s not set", envName);
    }

    @SpelFunction(cat=workflow,
            returns="The given fcli action name if it exists in the given fcli module, `null` otherwise.")
    public static final String actionOrNull(
            @SpelFunctionParam(name="moduleName", desc="fcli module to check for action existence") String moduleName,
            @SpelFunctionParam(name="actionName", desc="fcli action to check for existence") String actionName)
    {
        return ActionSpelFunctionsHelper.hasBuiltInAction(moduleName, actionName) ? actionName : null;
    }

    @SpelFunction(cat=workflow, desc = """
            Replaces environment variable references in the given options string with the corresponding \
            environment variable values, removing any options for which the environment variable doesn't \
            exist or its value is blank. For example, given `--opt1=ENV1 --opt2=ENV2`, this function will \
            return `"--opt1=SomeValue"` if `ENV1` is set to `SomeValue` and `ENV2` is either blank or doesn't \
            exist.
            """, returns="")
    public static final String optsFromEnv(
            @SpelFunctionParam(name="input", desc="options to be resolved from environment variables") String opts)
    {
        if (StringUtils.isBlank(opts)) { return ""; }
        var output = new ArrayList<String>();
        var elts = opts.split(" ");
        for (var elt : elts) {
            var names = elt.split("=");
            var envValue = EnvHelper.env(names[1]);
            var opt = opt(names[0], envValue);
            if (StringUtils.isNotBlank(opt)) {
                output.add(opt);
            }
        }
        return String.join(" ", output);
    }

    @SpelFunction(cat=workflow, desc = """
            Returns a formatted option string in the form `"name=value"` if the value is not blank, \
            or an empty string if the value is blank. This is useful for conditionally including \
            command-line options based on whether environment variables or other values are set.
            """,
            returns="Formatted option string `\"name=value\"` if value is not blank, empty string otherwise")
    public static final String opt(
            @SpelFunctionParam(name="name", desc="the option name") String name,
            @SpelFunctionParam(name="value", desc="the option value; if blank, function returns empty string") String value) {
        if ( StringUtils.isBlank(value) ) { return ""; }
        return String.format("\"%s=%s\"", name, value);
    }

    @SpelFunction(cat=workflow,
            returns="Value of `<envPrefix>_EXTRA_OPTS` environment variable, or empty string if not defined")
    public static final String extraOpts(
        @SpelFunctionParam(name="envPrefix", desc="the environment variable prefix used to construct the full `EXTRA_OPTS` variable name") String envPrefix)
    {
        return ActionSpelFunctionsHelper.envOrDefault(envPrefix, "EXTRA_OPTS", "");
    }

    @SpelFunction(cat=util, desc = """
            Converts the given object into an array of key-value pairs. For example, an object `{p1: v1, p2: v2}` \
            will be converted into an array `[{key: p1, value: v1}, {key: p2, value: v2}`. This can for example be
            used with `records.for-each::from` to iterate over object properties.
            """,
            returns="Array representation of the given object")
    public static final ArrayNode properties(
            @SpelFunctionParam(name="input", desc="the object to convert to an array") ObjectNode o)
    {
        var mapper = JsonHelper.getObjectMapper();
        var result = mapper.createArrayNode();
        o.properties()
                .forEach(p -> {
                    var entry = mapper.createObjectNode()
                            .put("key", p.getKey());
                    // Unwrap JsonNodeWrapper if present to avoid property access issues
                    var value = p.getValue();
                    entry.set("value", value);
                    result.add(entry);
                });
        return result;
    }

    @SpelFunction(cat=fortify, desc = """
            Creates an issue source file resolver that maps Fortify-reported paths to workspace-relative paths. \
            Fortify may add or strip leading directories during scanning; this resolver uses longest-suffix \
            matching to find the correct file in the workspace.

            Configuration properties:
            * `workspaceDir` - Repository root directory (required for path resolution)
            * `sourceDir` - Directory that was scanned (optional; used to prioritize matches when multiple files share the same name)

            Example: `${#issueSourceFileResolver({workspaceDir:\"/workspace\", sourceDir:\"/workspace/src\"})}`

            For backward compatibility, if only `sourceDir` is provided, it will be used as `workspaceDir`.

            See available methods via SpEL function documentation of the returned IssueSourceFileResolver object.
            """,
            returns="Issue source file resolver with resolve() and exists() methods",
            renderSubFunctions=RenderSubFunctionsMode.INLINE)
    public static final IssueSourceFileResolver issueSourceFileResolver(
            @SpelFunctionParam(name="config", desc="configuration; may contain `workspaceDir` (repo root) and/or `sourceDir` (scan directory for prioritization)") Map<String, String> config)
    {
        var workspaceDir = config.get("workspaceDir");
        var sourceDir = config.get("sourceDir");

        // For backward compatibility: if only sourceDir provided (old usage), use it as workspaceDir
        if (StringUtils.isBlank(workspaceDir) && StringUtils.isNotBlank(sourceDir)) {
            workspaceDir = sourceDir;
            sourceDir = null; // Don't use as sourcePath since it's also the workspace
        }

        var builder = IssueSourceFileResolver.builder()
                .workspacePath(StringUtils.isBlank(workspaceDir) ? null : Path.of(workspaceDir))
                .sourcePath(StringUtils.isBlank(sourceDir) ? null : Path.of(sourceDir));
        return builder.build();
    }

    @SpelFunction(cat=fortify, returns="normalized array of trace nodes")
    public static final ArrayNode normalizeTraceNodes(
            @SpelFunctionParam(name="input", desc="the original, non-normalized array of trace nodes") ArrayNode traceNodes)
    {
        return FortifyTraceNodeHelper.normalize(traceNodes);
    }

    @SpelFunction(cat=fortify, returns="normalized and merged array of trace nodes")
    public static final ArrayNode normalizeAndMergeTraceNodes(
            @SpelFunctionParam(name="input", desc="the original, non-normalized array of trace nodes") ArrayNode traceNodes)
    {
        return FortifyTraceNodeHelper.normalizeAndMerge(traceNodes);
    }

    @SpelFunction(cat=internal, returns="An object describing the fcli action YAML schema")
    public static final JsonNode actionSchema() {
        return ActionSchemaDescriptorFactory.getActionSchemaDescriptor().asJson();
    }

    @SpelFunction(cat=internal, returns="An array listing all available SpEL functions")
    public static final JsonNode actionSpelFunctions() {
        return SpelFunctionDescriptorsFactory.getActionSpelFunctionsDescriptors().asJson();
    }

    @SpelFunction(cat=fcli, returns="Fcli build properties like version number and build date")
    public static final JsonNode fcliBuildProperties() {
        return JsonHelper.getObjectMapper().valueToTree(FcliBuildProperties.INSTANCE);
    }

    @SpelFunction(cat=fcli, returns="Copyright notice with the current year")
    public static final String copyright() {
        return String.format("Copyright (c) %s Open Text", Year.now().getValue());
    }

    @SpelFunction(cat=internal, desc="""
                (DEPRECATED) Use `#git.localRepo(...)` instead; this function is retained only for backward \
                compatibility and simply delegates to it.
                """, returns="Git repository information or null if not a git work dir",
                returnType=LocalRepoInfo.class)
        @Deprecated
        public static final ObjectNode localRepo(
                @SpelFunctionParam(name="sourceDir", desc="directory assumed to be inside a git working tree") String sourceDir) {
            return ActionGitSpelFunctions.INSTANCE.localRepo(sourceDir);
        }

    private static final class ActionSpelFunctionsJsoupHelper {
        private static final void replaceCode(Element e) {
            var text = e.text();
            if ( text.contains("\n") ) {
                text = StringHelper.indent("\n\n" + CODE_START + text.replaceAll("\t", "    "), "    ") + CODE_END + "\n\n";
            } else {
                text = "`"+text+"`";
            }
            e.replaceWith(new TextNode(text));
        }

        private static final Document asDocument(String html) {
            Document document = Jsoup.parse(html);
            document.outputSettings(new Document.OutputSettings().prettyPrint(false));
            return document;
        }

        private static String documentToPlainText(Document document) {
            document.select("li").append("\\n");
            document.select("br").forEach(e->e.replaceWith(new TextNode("\n")));
            document.select("p").prepend("\\n\\n");
            document.select("span.code").forEach(ActionSpelFunctionsJsoupHelper::replaceCode);
            document.select("code").forEach(ActionSpelFunctionsJsoupHelper::replaceCode);
            document.select("pre").forEach(ActionSpelFunctionsJsoupHelper::replaceCode);
            var s = Jsoup.clean(document.html().replaceAll("\\\\n", "\n"), "", Safelist.none(), new Document.OutputSettings().prettyPrint(false));
            var sb = new StringBuilder();
            Matcher m = CODE_PATTERN.matcher(s);
            while(m.find()){
                String code = m.group(1);
                m.appendReplacement(sb, "");
                sb.append(Parser.unescapeEntities(code, false));
            }
            m.appendTail(sb);
            return sb.toString();
        }
    }
    
    private static final class ActionSpelFunctionsHelper {
        private static final String envOrDefault(String prefix, String suffix, String defaultValue) {
            var envName = String.format("%s_%s", prefix, suffix).toUpperCase().replace('-', '_');
            var envValue = EnvHelper.env(envName);
            return StringUtils.isNotBlank(envValue) ? envValue : defaultValue;
        }

        private static boolean hasBuiltInAction(String moduleName, String actionName) {
            return ActionLoaderHelper.hasBuiltInAction(moduleName, actionName);
        }
    }
}
