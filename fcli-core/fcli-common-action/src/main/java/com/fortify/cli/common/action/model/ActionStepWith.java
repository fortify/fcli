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
package com.fortify.cli.common.action.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.formkiq.graalvm.annotations.Reflectable;
import com.fortify.cli.common.action.schema.SampleYamlSnippets;
import com.fortify.cli.common.spel.wrapper.TemplateExpression;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * This class describes a 'with.cleanup' step allowing initialization and cleanup steps to
 * be run around a set of steps. 
 */
@Reflectable @NoArgsConstructor
@Data @EqualsAndHashCode(callSuper = true)
@JsonInclude(Include.NON_NULL)
@JsonTypeName("with")
@JsonClassDescription("Run the steps in the `do` block within the context of one or more writers, sessions or environment variable overrides.")
@SampleYamlSnippets(value = {"""
    steps:
      - with:
          env:
            USE_PACKAGE: ""          # Treat USE_PACKAGE as not set within the do-block
            SOME_VAR: ${cli.someValue}
          do:
            - run.fcli:
                PACKAGE:
                  cmd: ${#fcli.action('fod', 'package').option('--source-dir', cli.sourceDir)}
    """}, copyFrom = {ActionStepWithSession.class, ActionStepWithWriter.class})
public final class ActionStepWith extends AbstractActionStepElement {
    @JsonPropertyDescription("""
        This instruction allows for running a set of initialization steps before running the \
        steps specified in the do-block. Once the steps specified in the do-block have completed \
        either successfully or with failure, the steps specified in the given cleanup-block will \
        be run. 
        """)
    // TODO Do we want to provide this functionality? And what would be a proper name for this instruction?
    @JsonIgnore /* @JsonProperty(value = "cleanup", required = false) */ private ActionStepWithCleanup cleanup;
    
    @JsonPropertyDescription("""
        This instruction allows for setting up one or more sessions before running the steps \
        specified in the do-block, and logging out of those sessions once the steps in the do-block \
        have completed wither successfully or with failure.
        
        Note that for now, these sessions can only be referenced by explicitly specifying the --session \
        option on 'run.fcli' instructions. The 'rest.call' instructions and any SpEL functions that are \
        dependent on an fcli session will use the session that was specified through the --session \
        option on the 'fcli * action run' command; they will ignore sessions created through the \
        'with:session' instruction.
        """)
    @JsonProperty(value = "sessions", required = false) private List<ActionStepWithSession> sessions;
    
    @JsonPropertyDescription("""
        Optional map of SpEL template expressions: Environment variables to override while running \
        the steps in the do-block. Map keys specify environment variable names; map values specify \
        the corresponding values, evaluated once before any sessions are set up. If a value evaluates \
        to null or a blank string, the environment variable is treated as not set. Names are matched case-insensitively within fcli, so names may not differ only in case; \
        subprocesses receive the name as specified.
        
        Overrides apply to session login and logout commands, all steps in the do-block (including \
        '#env(...)' expressions and nested 'with' steps), any fcli commands run from those steps \
        (including their 'on.success', 'on.fail' and 'records.for-each' steps), and any tools run by \
        those fcli commands. Overrides are removed once the do-block and session logouts have completed.
        
        Overrides only affect environment variables read by actions (like '#env(...)' expressions, \
        including those used for action option defaults, other action functions that read environment \
        variables like '#optsFromEnv(...)', and action environment customization like \
        '<envPrefix>_EXTRA_OPTS'), 'env:' option value sources, and tools run through \
        'fcli tool ... run' (the subprocess environment, and the '<TOOL>JAVA_HOME' or 'JAVA_HOME' \
        lookup used to select a Java executable). Other environment variables that fcli reads, like \
        'FCLI_DEFAULT_*' option defaults or proxy, trust store, data directory and CI system settings, \
        are not affected.
        """)
    // Excluded from toString(), as values may be sensitive and haven't been registered for masking yet
    @ToString.Exclude
    @JsonProperty(value = "env", required = false) private LinkedHashMap<String, TemplateExpression> env;
    
    @JsonPropertyDescription("""
        This instruction allows for setting up one or more record writers that can referenced by \
        writer.append steps in the associated do-block. After all steps in the do-block have been \
        executed, the writer will be closed. This instruction takes a map, with map keys defining \
        writer identifiers, and map values defining the writer configurations. The number of records \
        that have been appended to the current writer can be accessed through the 'writerId.count' \
        variable.
        """)
    @JsonProperty(value = "writers", required = false) private Map<String, ActionStepWithWriter> writers;
    
    // TODO Add property that allows for installing a shutdown hook
    
    @JsonPropertyDescription("""
        Required list of steps to be run within the context of the given configuration.
        """)
    @JsonProperty(value = "do", required = true) private List<ActionStep> _do;
    
    @Override
    public void postLoad(Action action) {
        Action.checkNotNull("do", this, _do);
        Action.checkEnvVarNames("with::env", env, this);
    }
    
    
}