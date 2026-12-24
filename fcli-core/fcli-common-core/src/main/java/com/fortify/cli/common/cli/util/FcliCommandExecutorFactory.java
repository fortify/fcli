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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fortify.cli.common.exception.FcliCommandExecutionException;
import com.fortify.cli.common.exception.FcliExecutionExceptionHandler;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.output.cli.cmd.IRecordCollectionSupport;
import com.fortify.cli.common.util.OutputHelper;
import com.fortify.cli.common.util.OutputHelper.OutputType;
import com.fortify.cli.common.util.OutputHelper.Result;
import com.fortify.cli.common.variable.FcliVariableHelper;

import lombok.Builder;
import lombok.Data;
import picocli.CommandLine;
import picocli.CommandLine.ExecutionException;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Model.ParserSpec;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.ParseResult;

@Builder @Data
public final class FcliCommandExecutorFactory { 
    private final String[] args;
    private final Consumer<ObjectNode> recordConsumer;
    private final Consumer<ObjectNode> metadataConsumer;
    @Builder.Default private final OutputType stdoutOutputTypeIfRecordCollectionSupported = OutputType.show;
    @Builder.Default private final OutputType stdoutOutputTypeIfRecordCollectionNotSupported = OutputType.show;
    @Builder.Default private final OutputType stderrOutputType = OutputType.show;
    private final Consumer<Result> onResult; // Always executed if fcli command didn't throw exception
    private final Consumer<Result> onSuccess; // Executed after onResult, if 0 exit code
    private final Consumer<Result> onFail; // Executed after onResult, if non-zero exit code
    private final Consumer<Throwable> onException;
    public final String progressOptionValueIfNotPresent; // TODO Should we integrate this into defaultOptionsIfNotPresent?
    public final Map<String, String> defaultOptionsIfNotPresent;
    /**
     * Options to be added if not already specified, taking option aliases into account. Contrary to
     * {@link #defaultOptionsIfNotPresent}, these are added before parsing (so they can satisfy required
     * options), and execution fails if the command doesn't support any of these options. For commands
     * that collect unmatched arguments, like {@code action run}, options that aren't declared on the
     * command are inserted directly after the command name, so any subsequent occurrence of the same
     * option overrides the default value; such commands must handle repeated options accordingly.
     */
    public final Map<String, String> strictDefaultOptionsIfNotPresent;
    /**
     * Treat argv values as data: fcli variable references are not resolved and quotes are not
     * trimmed. Callers must place an end-of-options delimiter before untrusted positionals, and
     * must use {@link #escapeAtFileReference(String)} for any untrusted value that is not intended
     * to be expanded as a Picocli argument file reference.
     */
    private final boolean literalArguments;
    /**
     * Environment variable overrides to apply while the command is being executed; a {@code null}
     * value indicates that the environment variable should be treated as not set. These overrides
     * don't apply to any of the callbacks invoked after command execution, like {@link #onResult}.
     */
    private final Map<String, String> envOverrides;
    
    private static final CommandLine getRootCommandLine() {
        return FcliCommandSpecHelper.getRootCommandLine();
    }
    
    public final FcliCommandExecutor create() {
        if ( args==null || args.length==0 ) {
            throw new FcliSimpleException("Fcli command args may not be empty");
        }
        return new FcliCommandExecutor();
    }

    /**
     * Parse a legacy command string, stripping any leading {@code fcli} prefix. Dynamic values
     * should instead be passed as separate arguments.
     */
    public static String[] parseCommand(String cmd) {
        return splitArgs(cmd.replaceFirst("^fcli\\s+", ""));
    }

    /**
     * Split a string into arguments using the legacy command string rules: arguments are
     * separated by whitespace, double quotes group words and are removed. Only use this
     * for text written by action authors or pipeline owners; never for values derived from
     * external data.
     */
    public static String[] splitArgs(String args) {
        List<String> argsList = new ArrayList<String>();
        if ( args==null ) { return new String[0]; }
        Matcher m = Pattern.compile("([^\"]\\S*|\".+?\")\\s*").matcher(args.stripLeading());
        while (m.find()) { argsList.add(m.group(1).replace("\"", "")); }
        return argsList.toArray(String[]::new);
    }

    /**
     * Escape an argument that starts with '@', to prevent Picocli from treating it as an argument file
     * reference. This is only needed for {@link #literalArguments} invocations that mix
     * literal data with text that is intended to be expanded.
     */
    public static String escapeAtFileReference(String arg) {
        return arg!=null && arg.length()>1 && arg.startsWith("@") && getRootCommandLine().isExpandAtFiles()
                ? "@"+arg
                : arg;
    }

    // Partial builder class; Lombok adds the generated field methods to this.
    public static class FcliCommandExecutorFactoryBuilder {
        /** Convenience: parse a command string into args. Strips leading {@code fcli} prefix. */
        public FcliCommandExecutorFactoryBuilder cmd(String cmd) {
            return args(parseCommand(cmd));
        }
        /**
         * Convenience: use the given values as literal data, without any further parsing, variable
         * resolution or argument file expansion.
         */
        public FcliCommandExecutorFactoryBuilder literalArgs(String... literalArgs) {
            return args(Arrays.stream(literalArgs).map(FcliCommandExecutorFactory::escapeAtFileReference).toArray(String[]::new))
                    .literalArguments(true);
        }
        /** Convenience method: sets the same stdout type regardless of whether the command supports record collection. */
        public FcliCommandExecutorFactoryBuilder stdoutOutputType(OutputType type) {
            return stdoutOutputTypeIfRecordCollectionSupported(type)
                    .stdoutOutputTypeIfRecordCollectionNotSupported(type);
        }

    }
    
    public final class FcliCommandExecutor {
        private static final Logger LOG = LoggerFactory.getLogger(FcliCommandExecutor.class);
        private final String[] resolvedArgs;
        private final CommandSpec replicatedLeafCommandSpec;
        private final ParseResult leafParseResult;
        private ParameterException parseException = null;
        
        public FcliCommandExecutor() {
            // Literal arguments are data; fcli variable references must not be resolved in these
            var argsToParse = literalArguments ? args : FcliVariableHelper.resolveVariables(args);
            this.resolvedArgs = addStrictDefaultOptions(argsToParse);
            var parseResult = parseArgs(resolvedArgs, false);
            this.leafParseResult = getLeafParseResult(parseResult);
            this.replicatedLeafCommandSpec = replicateLeafCommandSpecWithParents(parseResult);
        }

        private String[] addStrictDefaultOptions(String[] args) {
            if ( strictDefaultOptionsIfNotPresent==null || strictDefaultOptionsIfNotPresent.isEmpty() ) { return args; }
            // If no leaf command can be found, parsing will report an appropriate error
            var leaf = findLeafCommand(args);
            if ( leaf==null ) { return args; }
            // Options may be specified through aliases or argument files, so use parse results
            var leafParseResult = getLeafParseResult(parseArgs(args, true));
            var result = new ArrayList<>(Arrays.asList(args));
            var unmatchedOptions = new ArrayList<String>();
            strictDefaultOptionsIfNotPresent.forEach((name, value)->
                addStrictDefaultOption(leaf.spec(), leafParseResult, result, unmatchedOptions, name, value));
            // Insert directly after command name, so later occurrences override these defaults
            result.addAll(leaf.cmdWordCount(), unmatchedOptions);
            return result.toArray(String[]::new);
        }

        private void addStrictDefaultOption(CommandSpec leafSpec, ParseResult leafParseResult, List<String> result, List<String> unmatchedOptions, String name, String value) {
            if ( StringUtils.isBlank(value) ) { return; }
            if ( leafSpec.optionsMap().containsKey(name) ) {
                if ( !hasMatchedOption(leafParseResult, name) ) { insertOption(result, name, value); }
            } else if ( !leafSpec.unmatchedArgsBindings().isEmpty() ) {
                unmatchedOptions.add(name+"="+value);
            } else {
                throw new FcliSimpleException(String.format("Command '%s' doesn't support option %s", leafSpec.qualifiedName(" "), name));
            }
        }

        private record LeafCommand(CommandSpec spec, int cmdWordCount) {}

        private LeafCommand findLeafCommand(String[] args) {
            var root = getRootCommandLine();
            synchronized (root) {
                var current = root;
                var cmdWordCount = 0;
                for ( var arg : args ) {
                    if ( current.getSubcommands().isEmpty() ) { break; }
                    current = current.getSubcommands().get(arg);
                    if ( current==null ) { return null; }
                    cmdWordCount++;
                }
                return current.getSubcommands().isEmpty() ? new LeafCommand(current.getCommandSpec(), cmdWordCount) : null;
            }
        }

        private static ParseResult getLeafParseResult(ParseResult parseResult) {
            var current = parseResult;
            while ( current!=null && current.subcommand()!=null ) { current = current.subcommand(); }
            return current;
        }

        private static boolean hasMatchedOption(ParseResult leafParseResult, String optionName) {
            return leafParseResult!=null && leafParseResult.hasMatchedOption(optionName);
        }

        /**
         * Parse the given arguments using the shared command tree. If lenient is true, parse errors
         * are collected instead of thrown, and null is returned on unrecoverable errors. Otherwise,
         * parse errors are stored in {@link #parseException}, to be reported on execution.
         */
        private ParseResult parseArgs(String[] resolvedArgs, boolean lenient) {
            try {
                var root = getRootCommandLine();
                synchronized (root) {
                    // This shared command tree is used only for the initial parse; restore its
                    // settings before leaving the lock so legacy invocations keep their behavior.
                    var parserSettings = new IdentityHashMap<ParserSpec, ParserSpec>();
                    configureParser(root.getCommandSpec(), lenient, parserSettings);
                    try {
                        return root.parseArgs(resolvedArgs);
                    } finally {
                        parserSettings.forEach((parser, original)->parser
                                .trimQuotes(original.trimQuotes())
                                .collectErrors(original.collectErrors()));
                    }
                }
            } catch ( ParameterException e ) {
                if ( !lenient ) { this.parseException = e; }
                return null;
            }
        }

        private int handleParseException(String[] resolvedArgs, ParameterException e) {
            var root = getRootCommandLine();
            synchronized (root) {
                try {
                    return root.getParameterExceptionHandler().handleParseException(e, resolvedArgs);
                } catch ( Exception e2 ) {
                    return FcliExecutionExceptionHandler.INSTANCE.handleException(e2, root);
                }
            }
        }

        public final Result execute() {
            // Report parse errors on execution rather than construction, to invoke callbacks only once
            if ( parseException!=null ) { return call(()->handleParseException(resolvedArgs, parseException)); }
            if ( (recordConsumer!=null || metadataConsumer!=null) && canCollectRecords() ) { setPerCommandConsumers(); }
            return call(()->_execute());
        }

        private Result call(Callable<Integer> f) {
            Result result = null;
            try {
                result = OutputHelper.builder()
                        .stderrType(stderrOutputType)
                        .stdoutType(resolveStdoutOutputType())
                        .build().call(f);
            } catch ( Throwable t ) {
                if ( t instanceof ExecutionException ) {
                    t = t.getCause();
                }
                consume(t, onException, this::rethrowAsRuntimeException);
                return new Result(999, "", "");
            }
            // We want result processing to be outside of the try/catch block above,
            // as any of these may throw an exception that we don't want to catch in
            // the catch-block above.
            consume(result, onResult, null);
            if ( result.getExitCode()==0 ) {
                consume(result, onSuccess, null);
            } else {
                consume(result, onFail, this::throwExceptionOnNonZeroExitCode);
            }
            return result;
        }
    
        private final int _execute() throws Exception {
            var args = addOptionsIfNotPresent(resolvedArgs);
            if ( LOG.isDebugEnabled() ) {
                if ( literalArguments ) {
                    LOG.debug("Executing command with structured arguments");
                } else {
                    LOG.debug("Executing '{}'", String.join(" ", args));
                }
            }
            if ( envOverrides==null || envOverrides.isEmpty() ) {
                return createCommandLine().execute(args);
            }
            LOG.debug("Applying environment variable overrides: {}", envOverrides.keySet());
            try ( var scope = FcliExecutionContextHolder.current().addEnvOverrides(envOverrides) ) {
                return createCommandLine().execute(args);
            }
        }

        private void configureParser(CommandSpec spec, boolean lenient, Map<ParserSpec, ParserSpec> originalSettings) {
            var parser = spec.parser();
            if ( originalSettings.containsKey(parser) ) { return; }
            originalSettings.put(parser, new ParserSpec().trimQuotes(parser.trimQuotes()).collectErrors(parser.collectErrors()));
            // Quotes in structured arguments are data, not shell quoting.
            if ( literalArguments ) { parser.trimQuotes(false); }
            if ( lenient ) { parser.collectErrors(true); }
            spec.subcommands().values().forEach(command->configureParser(command.getCommandSpec(), lenient, originalSettings));
        }

        private String[] addOptionsIfNotPresent(String[] resolvedArgs) {
            var result = new ArrayList<>(Arrays.asList(resolvedArgs));
            addOptionIfNotPresent(result, "--progress", progressOptionValueIfNotPresent); // TODO Integrate with below?
            if ( defaultOptionsIfNotPresent!=null ) {
                for ( var e : defaultOptionsIfNotPresent.entrySet() ) {
                    addOptionIfNotPresent(result, e.getKey(), e.getValue());
                }
            }
            return result.toArray(String[]::new);
        }
        
        private final void addOptionIfNotPresent(List<String> resolvedArgs, String optionName, String value) {
            if ( StringUtils.isNotBlank(value) && replicatedLeafCommandSpec.optionsMap().containsKey(optionName)
                    && !hasMatchedOption(leafParseResult, optionName) ) {
                insertOption(resolvedArgs, optionName, value);
            }
        }

        private final void insertOption(List<String> resolvedArgs, String optionName, String value) {
            var separator = literalArguments ? resolvedArgs.indexOf("--") : -1;
            var option = String.format("%s=%s", optionName, value);
            if ( separator<0 ) {
                resolvedArgs.add(option);
            } else {
                resolvedArgs.add(separator, option);
            }
        }

        private CommandLine createCommandLine() {
            var cl = new CommandLine(replicatedLeafCommandSpec.root());
            if ( literalArguments ) { configureParser(cl.getCommandSpec(), false, new IdentityHashMap<>()); }
            cl.setExecutionExceptionHandler(FcliExecutionExceptionHandler.INSTANCE);
            FcliExecutionStrategyFactory.configureCommandLine(cl);
            return cl;
        }

        public final boolean canCollectRecords() {
            return replicatedLeafCommandSpec!=null && FcliCommandSpecHelper.canCollectRecords(replicatedLeafCommandSpec);
        }

        /** Whether argument parsing failed; the parse error is reported by {@link #execute()}. */
        public final boolean hasParseError() {
            return parseException!=null;
        }

        private OutputType resolveStdoutOutputType() {
            return canCollectRecords()
                    ? stdoutOutputTypeIfRecordCollectionSupported
                    : stdoutOutputTypeIfRecordCollectionNotSupported;
        }

        private void setPerCommandConsumers() {
            var userObj = replicatedLeafCommandSpec.userObject();
            if ( userObj instanceof IRecordCollectionSupport rcs ) {
                if ( recordConsumer!=null ) {
                    rcs.setRecordConsumer(recordConsumer, stdoutOutputTypeIfRecordCollectionSupported!=OutputType.show);
                }
                if ( metadataConsumer!=null ) {
                    rcs.setMetadataConsumer(metadataConsumer);
                }
            }
        }
        
        private <T> void consume(T value, Consumer<T> consumer, Consumer<T> defaultConsumer) {
            if ( consumer!=null ) {
                consumer.accept(value);
            } else if ( defaultConsumer!=null ) {
                defaultConsumer.accept(value);
            }
        }
        
        private void rethrowAsRuntimeException(Throwable t) {
            throw new FcliSimpleException("Fcli command threw an exception", t);
        }
        
        private final void throwExceptionOnNonZeroExitCode(Result r) {
            throw new FcliCommandExecutionException(r);
        }
        
        // We want to replicate the CommandSpec with new command instances, at least for the 
        // leaf command, to make sure that each invocation uses a separate instance of the 
        // leaf command. Otherwise, instance variables might have the wrong values, somewhat
        // similar to similar to https://vulncat.fortify.com/en/detail?category=Race%20Condition&subcategory=Singleton%20Member%20Field#Java%2fJS
        private static final CommandSpec replicateLeafCommandSpecWithParents(ParseResult parseResult) {
            if ( parseResult==null ) { return null; }
            // This is the safest approach, but causes picocli to recreate the
            // full command tree through reflection, which is far from optimal
            // as we already know which command to execute.
            //return CommandSpec.forAnnotatedObject(parseResult.commandSpec().userObject().getClass());
            
            // More optimized approach, just walking the requested command tree 
            CommandSpec replicatedSpec = null;
            for ( var pr = parseResult ; pr!=null ; pr = pr.subcommand() ) {
                var newSpec = replicateSpecForSubcommand(pr);
                if ( replicatedSpec!=null ) {
                    replicatedSpec.addSubcommand(newSpec.name(), newSpec);
                }
                replicatedSpec = newSpec;
            }
            return replicatedSpec;
        }

        private static CommandSpec replicateSpecForSubcommand(ParseResult pr) {
            var orgSpec = pr.commandSpec();
            if ( !pr.hasSubcommand() ) {
                // Create new spec from leaf command class
                return CommandSpec.forAnnotatedObject(orgSpec.userObject().getClass());
            } else {
                // Create shallow copy of container command spec
                var newSpec = CommandSpec.wrapWithoutInspection(orgSpec.userObject());
                newSpec.name(orgSpec.name());
                newSpec.aliases(orgSpec.aliases());
                newSpec.resourceBundle(orgSpec.resourceBundle());
                return newSpec;
            }
        }
        
    }
}