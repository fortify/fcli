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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.POJONode;
import com.fortify.cli.common.action.model.Action;
import com.fortify.cli.common.action.model.ActionCliOption;
import com.fortify.cli.common.action.runner.ActionFcliCommandBuilder;
import com.fortify.cli.common.action.runner.ActionRunnerConfig;
import com.fortify.cli.common.action.runner.ActionRunnerContextLocal;
import com.fortify.cli.common.action.runner.ActionRunnerContextTestHelper;
import com.fortify.cli.common.cli.util.FcliCommandSpecHelper;
import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.json.JsonHelper;
import com.fortify.cli.common.progress.helper.IProgressWriterI18n;
import com.fortify.cli.common.spel.SpelHelper;
import com.fortify.cli.common.variable.FcliVariableHelper;

import picocli.CommandLine;
import picocli.CommandLine.Command;

class ActionFcliCommandResolverTest {
    @Command(name="fcli") static class RootCommand {}

    private final List<String> envProperties = new ArrayList<>();
    private ActionRunnerContextLocal ctx;
    private ActionFcliCommandResolver resolver;

    @BeforeAll
    static void initRootCommandLine() {
        FcliCommandSpecHelper.setRootCommandLine(new CommandLine(new RootCommand()));
    }

    @BeforeEach
    void setUp() {
        FcliExecutionContextHolder.pushNew();
        var options = new LinkedHashMap<String, ActionCliOption>();
        options.put("label", option("build"));
        options.put("blank", option("build"));
        options.put("tags", option("build"));
        options.put("other", option("publish"));
        var action = new Action();
        action.setCliOptions(options);
        var config = ActionRunnerConfig.builder()
                .action(action)
                .progressWriter(NoOpProgressWriter.INSTANCE)
                .onValidationErrors(ignored -> new RuntimeException("validation"))
                .build();
        ObjectNode values = JsonHelper.getObjectMapper().createObjectNode()
                .put("label", "two words \"quoted\"")
                .put("blank", "  ")
                .put("other", "selected")
                .put("unsafe", "x\" --injected \"@file ::var::")
                .put("dash", "-n");
        values.set("tags", JsonHelper.getObjectMapper().createArrayNode().add("one").add("two words"));
        ctx = ActionRunnerContextTestHelper.createContext(config, NoOpProgressWriter.INSTANCE, values);
        resolver = new ActionFcliCommandResolver(ctx);
    }

    @AfterEach
    void tearDown() {
        envProperties.forEach(System::clearProperty);
        ctx.close();
        FcliExecutionContextHolder.pop();
    }

    @Test
    void builderMethodsReturnNewInstances() {
        var base = ActionFcliCommandBuilder.forCmd("fod rel ls");
        var withOption = base.option("--x", "1");
        assertTrue(base.args().isEmpty());
        assertEquals(1, withOption.args().size());
        assertFalse(base.envPrefix("X").envCustomization(false).envCustomization());
    }

    @Test
    void valuesArePassedAsSingleLiteralArguments() {
        var cmd = resolve("${#fcli.cmd('fcli fod rel ls').option('--embed', 'x').option('--q', cli.unsafe).param(cli.dash).param('@file')}");
        assertEquals(List.of("fod", "rel", "ls", "--embed=x", "--q="+ctx.getParameterValues().get("unsafe").asText(), "--", "-n", "@@file"),
                List.of(cmd.args()));
        assertTrue(cmd.literal());
        assertEquals("fod rel ls", cmd.displayCmd());
    }

    @Test
    void optionalValuesAreOmittedIfNotSet() {
        var cmd = resolve("${#fcli.cmd('x').optionIfSet('--a', null).optionIfSet('--b', cli.blank).optionIfSet('--c', cli.missing).optionIfSet('--d', cli.label).flag('--e', false)}");
        assertEquals(List.of("x", "--d="+ctx.getParameterValues().get("label").asText()), List.of(cmd.args()));
    }

    @Test
    void flagListsAddEachFlag() {
        assertEquals(List.of("x", "--a", "--b"), List.of(resolve("${#fcli.cmd('x').flags({'--a', '--b'})}").args()));
        assertEquals(List.of("x"), List.of(resolve("${#fcli.cmd('x').flags(true ? {} : {'--a'})}").args()));
        assertThrows(Exception.class, () -> resolve("${#fcli.cmd('x').flags({'--a=1'})}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "${#fcli.cmd('x').option('--a', null)}",
        "${#fcli.cmd('x').option('--a', cli.blank)}",
        "${#fcli.cmd('x').option('--a', cli.missing)}",
        "${#fcli.cmd('x').optionDefault('--a', cli.blank)}",
        "${#fcli.cmd('x').param(null)}",
        "${#fcli.cmd('x').param('')}",
        "${#fcli.cmd('x').params(null)}",
        "${#fcli.cmd('x').params({'a', ' '})}",
        "${#fcli.cmd('x').flag('--a', null)}",
        "${#fcli.cmd('x').flags(null)}",
        "${#fcli.cmd('x').flags({'--a', ' '})}",
    })
    void missingRequiredValuesAreRejected(String expr) {
        var e = assertThrows(Exception.class, () -> resolve(expr));
        assertTrue(ExceptionUtils.getThrowableList(e).stream().anyMatch(t->t instanceof FcliSimpleException),
                () -> "Unexpected exception: "+e);
    }

    @Test
    void missingOptionValueErrorSuggestsOptionIfSet() {
        var e = assertThrows(Exception.class, () -> resolve("${#fcli.cmd('fod rel ls').option('--rel', null)}"));
        var msg = ExceptionUtils.getThrowableList(e).stream().filter(t->t instanceof FcliSimpleException).findFirst().orElseThrow().getMessage();
        assertTrue(msg.contains("fod rel ls") && msg.contains("--rel") && msg.contains("optionIfSet"), msg);
    }

    @Test
    void optionalDefaultsAreOmittedIfNotSet() {
        var cmd = resolve("${#fcli.cmd('x').optionDefaultIfSet('--a', null).optionDefaultIfSet('--b', cli.blank).optionDefaultIfSet('--c', 'v')}");
        assertEquals(Map.of("--c", "v"), cmd.optionDefaults());
        var e = assertThrows(Exception.class, () -> resolve("${#fcli.cmd('x').optionDefault('--a', null)}"));
        var msg = ExceptionUtils.getThrowableList(e).stream().filter(t->t instanceof FcliSimpleException).findFirst().orElseThrow().getMessage();
        assertTrue(msg.contains("optionDefaultIfSet"), msg);
    }

    @Test
    void storedBuildersCanBeReused() {
        ctx.getVars().set("base", new POJONode(ActionFcliCommandBuilder.forCmd("x").option("--a", "1")));
        assertEquals(List.of("x", "--a=1", "--b=2"), List.of(resolve("${base.option('--b', '2')}").args()));
        assertEquals(List.of("x", "--a=1", "--flag"), List.of(resolve("${base.flag('--flag', true)}").args()));
    }

    @Test
    void groupOptionsAreAddedAsSingleArguments() {
        var cmd = resolve("${#fcli.action('ssc', 'x').optionsFromGroup('build')}");
        assertEquals(List.of("ssc", "action", "run", "x", "--label=two words \"quoted\"", "--tags=one,two words"), List.of(cmd.args()));
    }

    @Test
    void envCustomizationAddsExtraOptsAndActionOverride() {
        env("SETUP_ACTION", "custom");
        env("SETUP_EXTRA_OPTS", "--x=1 \"--y=a b\"");
        var cmd = resolver.resolve(SpelHelper.parseTemplateExpression(
                "${#fcli.action('fod', 'setup-release').option('--rel', 'r').optionDefault('--copy-from', 'c')}"), "SETUP", true);
        assertEquals(List.of("fod", "action", "run", "custom", "--x=1", "--y=a b", "--rel=r"), List.of(cmd.args()));
        assertEquals(Map.of("--copy-from", "c"), cmd.optionDefaults());
        assertEquals("fod action run custom", cmd.displayCmd());
    }

    @Test
    void envCustomizationIsDisabledUnlessEnabled() {
        env("SETUP_ACTION", "custom");
        env("SETUP_EXTRA_OPTS", "--x=1");
        assertEquals(List.of("fod", "action", "run", "setup-release"), List.of(resolve("${#fcli.action('fod', 'setup-release')}").args()));
        assertEquals(List.of("fod", "action", "run", "setup-release"), List.of(resolver.resolve(SpelHelper.parseTemplateExpression(
                "${#fcli.action('fod', 'setup-release').envCustomization(false)}"), "SETUP", true).args()));
    }

    @Test
    void optionDefaultsCanBeTakenFromEnv() {
        env("TEST_COPY_FROM", "app:rel \"x\"");
        env("TEST_OSS", "TRUE");
        var cmd = resolve("${#fcli.cmd('x').optionDefaultsFromEnv('--copy-from=TEST_COPY_FROM --oss=TEST_OSS --other=TEST_UNSET')}");
        assertEquals(List.of("x"), List.of(cmd.args()));
        assertEquals(Map.of("--copy-from", "app:rel \"x\"", "--oss", "TRUE"), cmd.optionDefaults());
        assertThrows(FcliSimpleException.class, () -> resolve("${#fcli.cmd('x').optionDefaultsFromEnv('--copy-from')}"));
    }

    @Test
    void envPrefixWithActionSuffixIsNotDuplicated() {
        env("PACKAGE_ACTION", "custom");
        env("PACKAGE_ACTION_EXTRA_OPTS", "--x=1");
        assertEquals(List.of("fod", "action", "run", "custom", "--x=1"),
                List.of(resolve("${#fcli.action('fod', 'package').envPrefix('PACKAGE_ACTION')}").args()));
    }

    @Test
    void fixedOptionsMayNotBeSpecifiedInExtraOpts() {
        env("SETUP_EXTRA_OPTS", "--rel=other");
        var expr = SpelHelper.parseTemplateExpression("${#fcli.cmd('x').option('--rel', 'r')}");
        assertThrows(FcliSimpleException.class, () -> resolver.resolve(expr, "SETUP", true));
    }

    @Test
    void envCustomizationRequiresPrefix() {
        assertThrows(FcliSimpleException.class, () -> resolve("${#fcli.cmd('x').envCustomization(true)}"));
    }

    @Test
    void buildersCantBeCombinedWithText() {
        assertThrows(FcliSimpleException.class, () -> resolve("fcli ${#fcli.cmd('x')}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "fod rel ls --embed=x", "fod rel ls -q x", "ssc artifact wait-for -- 123", "ssc artifact wait-for ::x::",
        "fod rel ls \"a b\"", "fod rel ls @file", "fod rel ls x=y", "Fod rel ls", "fod rel ls\t-x",
    })
    void commandTextOnlyAcceptsCommandWords(String cmdText) {
        var e = assertThrows(FcliSimpleException.class, () -> ActionFcliCommandBuilder.forCmd(cmdText));
        assertTrue(e.getMessage().contains(".option(") && e.getMessage().contains(".paramVar("), e.getMessage());
    }

    @Test
    void commandTextMayContainFcliPrefixAndLineBreaks() {
        var cmd = resolver.resolve(ActionFcliCommandBuilder.forCmd(" fcli ssc\n artifact  wait-for "), null, false);
        assertEquals(List.of("ssc", "artifact", "wait-for"), List.of(cmd.args()));
        assertEquals("ssc artifact wait-for", cmd.displayCmd());
    }

    @Test
    void paramVarRejectsMultiLineReference() {
        // FcliVariableHelper wouldn't recognize such references, and pass them on literally
        assertThrows(FcliSimpleException.class, () -> ActionFcliCommandBuilder.forCmd("x").paramVar("::a::b\nc"));
    }

    @Test
    void paramVarResolvesStoredVariable(@TempDir Path tempDir) {
        List.of("FCLI_DATA_DIR", "FCLI_STATE_DIR", "FCLI_CONFIG_DIR").forEach(name->env(name, tempDir.resolve(name).toString()));
        var contents = JsonHelper.getObjectMapper().createObjectNode().put("id", "@123");
        contents.putObject("application").put("name", "my app");
        FcliVariableHelper.save("ftest_artifact", "id", contents, true, false);
        env("WAIT_EXTRA_OPTS", "--timeout=1h");
        var expr = SpelHelper.parseTemplateExpression("${#fcli.cmd('ssc artifact wait-for').paramVar('ftest_artifact').param('x')}");
        assertEquals(List.of("ssc", "artifact", "wait-for", "--timeout=1h", "--", "@@123", "x"), List.of(resolver.resolve(expr, "WAIT", true).args()));
        expr = SpelHelper.parseTemplateExpression("${#fcli.cmd('x').paramVar('::ftest_artifact::').paramVar('::ftest_artifact::application.name')}");
        assertEquals(List.of("x", "--", "@@123", "my app"), List.of(resolver.resolve(expr, null, false).args()));
        assertThrows(FcliSimpleException.class, () -> resolve("${#fcli.cmd('x').paramVar('ftest_missing')}"));
        assertThrows(FcliSimpleException.class, () -> resolve("${#fcli.cmd('x').paramVar('::ftest_artifact::missing')}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "${#fcli.cmd('x').paramVar(null)}", "${#fcli.cmd('x').paramVar(' ')}",
        "${#fcli.cmd('x').paramVar('a::b')}", "${#fcli.cmd('x').paramVar('../a')}",
        "${#fcli.cmd('x').paramVar('::a')}", "${#fcli.cmd('x').paramVar('--av=::a::')}",
    })
    void invalidParamVarReferencesAreRejected(String expr) {
        var e = assertThrows(Exception.class, () -> resolve(expr));
        assertTrue(ExceptionUtils.getThrowableList(e).stream().anyMatch(t->t instanceof FcliSimpleException),
                () -> "Unexpected exception: "+e);
    }

    @Test
    void nonStringExpressionResultsAreConvertedToLegacyCommandString() {
        assertEquals(List.of("util", "variable", "ls"), List.of(resolve("${{'util variable ls'}}").args()));
        assertThrows(FcliSimpleException.class, () -> resolve("${cli.missing}"));
    }

    @Test
    void invalidOptionNamesAreRejected() {
        assertThrows(Exception.class, () -> resolve("${#fcli.cmd('x').option('rel', 'r')}"));
        assertThrows(Exception.class, () -> resolve("${#fcli.cmd('x').option('--rel=x', 'r')}"));
    }

    @Test
    void legacyCommandStringsAreStillSplit() {
        var cmd = resolve("fcli fod rel ls \"--q=${cli.other} x\"");
        assertEquals(List.of("fod", "rel", "ls", "--q=selected x"), List.of(cmd.args()));
        assertFalse(cmd.literal());
    }

    @Test
    void actionNameMayBeProvidedThroughOverrideOnly() {
        var expr = SpelHelper.parseTemplateExpression("${#fcli.action('fod', cli.missing)}");
        assertThrows(FcliSimpleException.class, () -> resolver.resolve(expr, "SAST_EXPORT", true));
        env("SAST_EXPORT_ACTION", "custom");
        assertEquals(List.of("fod", "action", "run", "custom"), List.of(resolver.resolve(expr, "SAST_EXPORT", true).args()));
    }

    @Test
    void legacyTemplateFragmentsAreEvaluatedOnce() {
        var counter = new AtomicInteger();
        ctx.getVars().set("counter", new POJONode(counter));
        assertEquals(List.of("x", "1"), List.of(resolve("fcli\nx ${counter.incrementAndGet()}").args()));
        assertEquals(1, counter.get());
    }

    private ActionFcliCommandResolver.ResolvedFcliCommand resolve(String expr) {
        return resolver.resolve(SpelHelper.parseTemplateExpression(expr), null, false);
    }

    private void env(String name, String value) {
        var property = "fcli.env."+name;
        envProperties.add(property);
        System.setProperty(property, value);
    }

    private static ActionCliOption option(String group) {
        var option = new ActionCliOption();
        option.setGroup(group);
        return option;
    }

    private enum NoOpProgressWriter implements IProgressWriterI18n {
        INSTANCE;

        @Override public boolean isMultiLineSupported() { return false; }
        @Override public void writeProgress(String message, Object... args) {}
        @Override public void writeInfo(String message, Object... args) {}
        @Override public void writeInfoWithException(String message, Throwable cause, Object... args) {}
        @Override public void writeWarning(String message, Object... args) {}
        @Override public void writeWarningWithException(String message, Throwable cause, Object... args) {}
        @Override public void clearProgress() {}
        @Override public void close() {}
        @Override public void writeI18nProgress(String keySuffix, Object... args) {}
        @Override public void writeI18nWarning(String keySuffix, Object... args) {}
        @Override public String type() { return "test"; }
    }
}
