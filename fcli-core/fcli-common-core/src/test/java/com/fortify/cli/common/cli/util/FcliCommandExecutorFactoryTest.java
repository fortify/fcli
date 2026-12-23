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
package com.fortify.cli.common.cli.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fortify.cli.common.cli.cmd.AbstractRunnableCommand;
import com.fortify.cli.common.exception.FcliSimpleException;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Unmatched;

class FcliCommandExecutorFactoryTest {
    @Command(name="dummy")
    static class DummyCommand extends AbstractRunnableCommand {
        static volatile String option;
        static volatile String progress;
        static volatile List<String> positionals;

        @Option(names={"--opt", "-o"}) private String opt;
        @Option(names="--progress") private String progressOpt;
        @Parameters(arity="0..*") private List<String> params;

        @Override public Integer call() {
            option = opt;
            progress = progressOpt;
            positionals = params;
            return 0;
        }
    }

    @Command(name="lenient")
    static class LenientCommand extends AbstractRunnableCommand {
        static volatile List<String> unmatched;
        @Unmatched private List<String> unmatchedArgs;
        @Override public Integer call() { unmatched = unmatchedArgs; return 0; }
    }

    @BeforeAll
    static void initRootCommandLine() {
        FcliCommandSpecHelper.setRootCommandLine(new CommandLine(new DummyCommand()));
    }

    @BeforeEach
    void reset() {
        DummyCommand.option = null;
        DummyCommand.progress = null;
        DummyCommand.positionals = null;
    }

    @Test
    void splitArgsUsesLegacyStringRules() {
        assertArrayEquals(new String[] {"a", "b c", "--x=y z"}, FcliCommandExecutorFactory.splitArgs("  a \"b c\" \"--x=y z\" "));
        assertArrayEquals(new String[0], FcliCommandExecutorFactory.splitArgs("   "));
        assertArrayEquals(new String[0], FcliCommandExecutorFactory.splitArgs(null));
        assertArrayEquals(new String[] {"fod", "rel", "ls"}, FcliCommandExecutorFactory.parseCommand("fcli fod rel ls"));
        assertArrayEquals(new String[] {"fod", "rel", "ls"}, FcliCommandExecutorFactory.parseCommand("fod rel ls"));
    }

    @Test
    void argumentFileReferencesAreEscapedOnlyWhenNeeded() {
        assertEquals("@@file", FcliCommandExecutorFactory.escapeAtFileReference("@file"));
        assertEquals("@", FcliCommandExecutorFactory.escapeAtFileReference("@"));
        assertEquals("--x=@file", FcliCommandExecutorFactory.escapeAtFileReference("--x=@file"));
    }

    @Test
    void literalArgumentsArePassedAsIs() {
        var values = new String[] {"x\" --opt=injected \"y", "@file", "::var::path", "-n"};
        var result = FcliCommandExecutorFactory.builder()
                .literalArgs(Stream.concat(Stream.of("--"), Stream.of(values)).toArray(String[]::new))
                .build().create().execute();
        assertEquals(0, result.getExitCode(), result.getErr());
        assertEquals(List.of(values), DummyCommand.positionals);
        assertEquals(null, DummyCommand.option);
    }

    @Test
    void literalOptionValuesAreNotParsed() {
        var value = "a \"b\" ::var::path @file";
        var result = FcliCommandExecutorFactory.builder()
                .literalArgs("--opt="+value, "--", "-p")
                .build().create().execute();
        assertEquals(0, result.getExitCode(), result.getErr());
        assertEquals(value, DummyCommand.option);
        assertEquals(List.of("-p"), DummyCommand.positionals);
    }

    @Test
    void defaultOptionsAreAddedBeforeEndOfOptionsDelimiter() {
        var result = FcliCommandExecutorFactory.builder()
                .literalArgs("--opt=x", "--", "pos")
                .progressOptionValueIfNotPresent("none")
                .defaultOptionsIfNotPresent(Map.of())
                .build().create().execute();
        assertEquals(0, result.getExitCode(), result.getErr());
        assertEquals("none", DummyCommand.progress);
        assertEquals(List.of("pos"), DummyCommand.positionals);
    }

    @Test
    void progressOptionIsNotAddedIfSpecifiedInArgumentFile(@TempDir Path tempDir) throws Exception {
        var argFile = Files.writeString(tempDir.resolve("args.txt"), "--progress=simple");
        var result = FcliCommandExecutorFactory.builder()
                .cmd("@"+argFile)
                .progressOptionValueIfNotPresent("none")
                .build().create().execute();
        assertEquals(0, result.getExitCode(), result.getErr());
        assertEquals("simple", DummyCommand.progress);
    }

    @Test
    void parseErrorCallbacksAreInvokedOnceOnExecution() {
        var count = new AtomicInteger();
        var executor = FcliCommandExecutorFactory.builder()
                .literalArgs("--unknown")
                .onFail(r->{ count.incrementAndGet(); throw new IllegalStateException("handler failed"); })
                .build().create();
        assertEquals(0, count.get());
        assertThrows(IllegalStateException.class, executor::execute);
        assertEquals(1, count.get());
    }

    @Test
    void legacyCommandStringsStillResolveQuotesAndArgumentFiles() {
        var result = FcliCommandExecutorFactory.builder()
                .cmd("fcli \"--opt=a b\" p1 \"p 2\"")
                .build().create().execute();
        assertEquals(0, result.getExitCode(), result.getErr());
        assertEquals("a b", DummyCommand.option);
        assertEquals(List.of("p1", "p 2"), DummyCommand.positionals);
    }

    @Test
    void strictDefaultOptionsAreAddedIfNotPresent() {
        var result = FcliCommandExecutorFactory.builder()
                .literalArgs("--", "pos")
                .strictDefaultOptionsIfNotPresent(Map.of("--opt", "default"))
                .build().create().execute();
        assertEquals(0, result.getExitCode(), result.getErr());
        assertEquals("default", DummyCommand.option);
        assertEquals(List.of("pos"), DummyCommand.positionals);
    }

    @Test
    void strictDefaultOptionsDontOverrideOptionAliases() {
        for ( var args : List.of(new String[] {"-o=x"}, new String[] {"-o", "x"}, new String[] {"--opt=x"}) ) {
            var result = FcliCommandExecutorFactory.builder()
                    .literalArgs(args)
                    .strictDefaultOptionsIfNotPresent(Map.of("--opt", "default"))
                    .build().create().execute();
            assertEquals(0, result.getExitCode(), result.getErr());
            assertEquals("x", DummyCommand.option);
        }
    }

    @Test
    void strictDefaultOptionsDontOverrideOptionsFromArgumentFiles(@TempDir Path tempDir) throws Exception {
        var argFile = Files.writeString(tempDir.resolve("args.txt"), "-o x");
        var result = FcliCommandExecutorFactory.builder()
                .args(new String[] {"@"+argFile})
                .literalArguments(true)
                .strictDefaultOptionsIfNotPresent(Map.of("--opt", "default"))
                .build().create().execute();
        assertEquals(0, result.getExitCode(), result.getErr());
        assertEquals("x", DummyCommand.option);
    }

    @Test
    void strictDefaultOptionsIgnoreLiteralArgumentFileReferences(@TempDir Path tempDir) throws Exception {
        var argFile = "@"+Files.writeString(tempDir.resolve("args.txt"), "--opt=x");
        var result = FcliCommandExecutorFactory.builder()
                .literalArgs("--", argFile)
                .strictDefaultOptionsIfNotPresent(Map.of("--opt", "default"))
                .build().create().execute();
        assertEquals(0, result.getExitCode(), result.getErr());
        assertEquals("default", DummyCommand.option);
        assertEquals(List.of(argFile), DummyCommand.positionals);
    }

    @Test
    void strictDefaultOptionsMustBeSupportedByCommand() {
        var factory = FcliCommandExecutorFactory.builder()
                .literalArgs("--opt=x")
                .strictDefaultOptionsIfNotPresent(Map.of("--unknown", "default"))
                .build();
        assertThrows(FcliSimpleException.class, factory::create);
    }

    @Test
    void unmatchedStrictDefaultOptionsArePrependedToUnmatchedArgs() {
        var original = FcliCommandSpecHelper.getRootCommandLine();
        FcliCommandSpecHelper.setRootCommandLine(new CommandLine(new LenientCommand()));
        try {
            LenientCommand.unmatched = null;
            var result = FcliCommandExecutorFactory.builder()
                    .literalArgs("--action-opt=override")
                    .strictDefaultOptionsIfNotPresent(Map.of("--action-opt", "value"))
                    .build().create().execute();
            assertEquals(0, result.getExitCode(), result.getErr());
            assertEquals(List.of("--action-opt=value", "--action-opt=override"), LenientCommand.unmatched);
        } finally {
            FcliCommandSpecHelper.setRootCommandLine(original);
        }
    }
}
