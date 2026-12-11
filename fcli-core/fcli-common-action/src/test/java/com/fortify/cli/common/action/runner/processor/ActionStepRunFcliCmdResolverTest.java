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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fortify.cli.common.action.runner.ActionRunnerVars;
import com.fortify.cli.common.action.runner.ActionSpelFunctions;
import com.fortify.cli.common.action.runner.FcliActionStepException;
import com.fortify.cli.common.cli.cmd.AbstractRunnableCommand;
import com.fortify.cli.common.cli.util.FcliCommandSpecHelper;
import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.json.JsonHelper;
import com.fortify.cli.common.spel.SpelEvaluator;
import com.fortify.cli.common.spel.SpelHelper;

import picocli.CommandLine;
import picocli.CommandLine.Command;

class ActionStepRunFcliCmdResolverTest {
    @Command(name="dummy")
    static class DummyCommand extends AbstractRunnableCommand {
        @Override public Integer call() { return 0; }
    }

    private static final String HOSTILE = "x\" --to-file=pwn.txt \"y";

    @BeforeAll
    static void initRootCommandLine() {
        FcliCommandSpecHelper.setRootCommandLine(new CommandLine(new DummyCommand()));
    }

    @BeforeEach
    void pushContext() {
        FcliExecutionContextHolder.pushNew();
    }

    @AfterEach
    void popContext() {
        FcliExecutionContextHolder.pop();
    }

    private ActionStepRunFcliCmdResolver.ResolvedCmd resolve(String... elements) {
        var vars = new ActionRunnerVars(
                SpelEvaluator.JSON_GENERIC.copy().configure(ctx->SpelHelper.registerFunctions(ctx, ActionSpelFunctions.class)),
                JsonHelper.getObjectMapper().createObjectNode());
        vars.set("hostile", HOSTILE);
        vars.set("dash", "-x");
        vars.set("at", "@file");
        vars.set("varRef", "::name::path");
        vars.set("list", JsonNodeFactory.instance.arrayNode().add("--a=1").add("b c"));
        vars.set("nothing", JsonNodeFactory.instance.nullNode());
        return new ActionStepRunFcliCmdResolver(vars).resolve(
                Arrays.stream(elements).map(e->e==null ? null : SpelHelper.parseTemplateExpression(e)).toList());
    }

    private static List<String> args(ActionStepRunFcliCmdResolver.ResolvedCmd cmd) {
        return Arrays.asList(cmd.args());
    }

    @Test
    void evaluatedValuesAreSingleUnparsedArguments() {
        var cmd = resolve("ssc av get", "--av=${hostile}", "${hostile}", "${dash}", "${varRef}", "--x=${varRef}");
        assertEquals(List.of("ssc", "av", "get", "--av="+HOSTILE, HOSTILE, "-x", "::name::path", "--x=::name::path"), args(cmd));
    }

    @Test
    void argumentFileReferencesInEvaluatedValuesAreEscaped() {
        assertEquals(List.of("ssc", "@@file"), args(resolve("ssc", "${at}")));
    }

    @Test
    void staticElementsAreSplitAndMayReferenceArgumentFiles() {
        var cmd = resolve("fcli ssc \"av get\" @argfile", "--", "${hostile}");
        assertEquals(List.of("ssc", "av get", "@argfile", "--", HOSTILE), args(cmd));
        assertEquals("ssc av get @argfile", cmd.cmdWords());
    }

    @Test
    void singleFragmentListsAreSpreadAndNullsAreDropped() {
        assertEquals(List.of("cmd", "--a=1", "b c", "--y=1"),
                args(resolve("cmd", "${list}", "${null}", "${nothing}", "${#optArg('--q', '')}", "${#optArg('--y', '1')}")));
        assertEquals(List.of("cmd", "p", "q"), args(resolve("cmd", "${{'p','q'}}")));
    }

    @Test
    void listsEmbeddedInTextAreRejected() {
        assertThrows(FcliActionStepException.class, () -> resolve("cmd", "--x ${list}"));
        assertThrows(FcliActionStepException.class, () -> resolve("cmd", "--x=${{'a','b'}}"));
    }

    @Test
    void splitArgsOutputIsExpandedAsLegacyString() {
        var cmd = resolve("cmd", "${#splitArgs('--a \"b c\"  @argfile ')}");
        assertEquals(List.of("cmd", "--a", "b c", "@argfile"), args(cmd));
    }

    @Test
    void cmdArgsFunctionsReturnSplitBaseCommand() {
        assertEquals(List.of("fod", "sast-scan", "start", "--rel=r"), args(resolve("${#fcliCmdArgs('RESOLVER_TEST', 'fod sast-scan start')}", "--rel=r")));
        assertEquals(List.of("fod", "action", "run", "ci"), args(resolve("${#actionCmdArgs('RESOLVER_TEST', 'fod', 'ci')}")));
    }

    @Test
    void messagesOnlyContainLeadingAuthorWrittenWords() {
        assertEquals("fod release create", resolve("fod release create", "--x=1", "${hostile}").cmdWords());
        assertEquals("fod", resolve("fod", "${hostile}", "release").cmdWords());
        assertArrayEquals(new String[] {"fod", HOSTILE}, resolve("fod", "${hostile}").args());
    }
}
