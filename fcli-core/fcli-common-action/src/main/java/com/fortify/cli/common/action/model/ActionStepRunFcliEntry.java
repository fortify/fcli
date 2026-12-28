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

import java.util.ArrayList;
import java.util.LinkedHashMap;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.formkiq.graalvm.annotations.Reflectable;
import com.fortify.cli.common.action.schema.SampleYamlSnippets;
import com.fortify.cli.common.spel.SpelHelper;
import com.fortify.cli.common.spel.wrapper.TemplateExpression;
import com.fortify.cli.common.util.OutputHelper.OutputType;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * This class describes a 'run.fcli' element.
 */
@Reflectable @NoArgsConstructor
@Data @EqualsAndHashCode(callSuper = true)
@JsonInclude(Include.NON_NULL)
@JsonTypeName("run.fcli")
@JsonClassDescription("""
        Define an fcli command to be (optionally) executed. \
        This can be supplied as either a set of YAML properties or as a plain expression, 
        in which case the expression outcome is interpreted as the fcli command to run,
        with default values for all other properties.
        """)
@SampleYamlSnippets({"""
        steps:
          - run.fcli: 
              list-av: fcli ssc av ls
        ""","""
        steps:
          - run.fcli:
              avList:
                cmd: ssc av ls
                records.collect: true
          - log.debug: ${avList.records}
        ""","""
        steps:
          - run.fcli:
              getAv:
                cmd: ${#fcli.cmd('ssc appversion get').option('--av', cli.appversion).option('--embed', 'attrValuesByName')}
        ""","""
        steps:
          - run.fcli:
              createRel:
                cmd: >-
                  ${#fcli.cmd('fod release create')
                    .optionsFromGroup('rel_create_opts')
                    .param(cli.release)}
        ""","""
        config:
          run.fcli.env-customization.default: true
        steps:
          - run.fcli:
              SAST_SCAN: # Adds SAST_SCAN_EXTRA_OPTS, which may override --notes but not --rel
                cmd: >-
                  ${#fcli.cmd('fod sast-scan start')
                    .option('--store', 'fod_sast_scan')
                    .option('--rel', global.ci.rel)
                    .optionDefault('--notes', global.ci.notes)}
              CHECK_POLICY: # Runs CHECK_POLICY_ACTION if defined, adds CHECK_POLICY_EXTRA_OPTS
                cmd: ${#fcli.action('fod', 'check-policy').option('--rel', global.ci.rel)}
        ""","""
        steps:
          - run.fcli:
              PACKAGE: # Ignore USE_PACKAGE, and pass the given PACKAGE_EXTRA_OPTS to the package action
                cmd: ${#fcli.action('fod', 'package').option('--source-dir', cli.sourceDir)}
                env:
                  USE_PACKAGE: ""
                  PACKAGE_EXTRA_OPTS: ${cli.packageExtraOpts}
        """,
        ActionStepRunFcliEntry.SAMPLE_SNIPPET_FOR_EACH})
public final class ActionStepRunFcliEntry extends AbstractActionStepElement implements IMapKeyAware<String> {
    @JsonIgnore private String key;
    
    public static final String SAMPLE_SNIPPET_FOR_EACH = """
        steps:
          - run.fcli:
              process-av:
                cmd: ssc av ls
                records.for-each:
                  record.var-name: av
                  do:
                    - log.debug: ${av}
            """;
    
    /** Allow for deserializing from a string that specified the fcli command to run, rather than object */
    public ActionStepRunFcliEntry(String cmdString) {
        this(SpelHelper.parseTemplateExpression(cmdString));
    }
    
    public ActionStepRunFcliEntry(TemplateExpression cmd) {
        this.cmd = cmd;
    }
    
    @JsonPropertyDescription("""
        (PREVIEW) Optional list of SpEL template expression: List entries define optional \
        skip reasons; if any of the given expressions evaluates to a non-blank string, this \
        fcli invocation will be skipped and the (first) non-blank skip reason will be logged.
        
        For now, this instruction is meant to be used only by built-in fcli actions; custom actions \
        using this instruction may fail to run on other fcli 3.x versions.
        """)
    @JsonProperty(value = "skip.if-reason", required = false) private ArrayList<TemplateExpression> skipIfReason;
    
    @JsonPropertyDescription("""
        (PREVIEW) Optional string: Define a group name for this fcli invocation. If defined, the output variables \
        for this fcli invocation will be added to an action variable named groupName.fcliIdentifier. For \
        example, given fcli invocation identifiers (map keys) CMD1 and CMD2, both specifying 'group: myGroup', the \
        myGroup.CMD1 action variable will contain the output variables (like skipped, exitCode, ...) for \
        CMD1, and the myGroup.CMD2 action variable will contain the output variables for CMD2, independent of whether \
        these fcli invocations were skipped, failed, or successful. 
        
        This can be used to iterate over all fcli invocations in a given group using 
        'records.for-each: from: ${#properties(myGroup)}', with the do-block for example referencing \
        ${groupEntry.status}.
            
        For now, this instruction is meant to be used only by built-in fcli actions; custom actions \
        using this instruction may fail to run on other fcli 3.x versions.
        """)
    @JsonProperty(value = "group", required = false) private String group;
    
    @JsonPropertyDescription("""
        Required SpEL template expression: The fcli command to run, specified either as a plain \
        command string, or as a single `${...}` expression that returns a command builder created \
        through `#fcli.cmd(...)` or `#fcli.action(...)`. Some examples:
        
        fcli fod rel ls

        ${#fcli.cmd('ssc appversion get').option('--av', av.id).option('--embed', 'attrValuesByName')}

        Command strings are split on whitespace, with double quotes grouping words; this is done \
        after evaluating any `${...}` expressions. As such, quotes and whitespace in evaluated values \
        affect how the command is split. Never interpolate values from untrusted sources, like \
        repository names, branch names or other values received from external systems, into a \
        command string; use a command builder instead, which passes such values as single, \
        literal arguments.
        """)
    @JsonProperty(value = "cmd", required = true) private TemplateExpression cmd;
    
    @JsonPropertyDescription("""
        Optional map of SpEL template expressions: Environment variables to override while running \
        this fcli command. Map keys specify environment variable names; map values specify the \
        corresponding values. If a value evaluates to null or a blank string, the environment \
        variable is treated as not set, for example to prevent a nested action from using a \
        default value taken from that environment variable. Names are matched case-insensitively within fcli, so names may not differ only in case; \
        subprocesses receive the name as specified.
        
        The map values are evaluated first, without the overrides applied. The overrides then apply \
        while evaluating the 'cmd' expression, including environment customization like \
        '<envPrefix>_EXTRA_OPTS' (allowing such options to be replaced or suppressed), to the fcli \
        command itself, any fcli commands run by that command (like commands run by a nested action), \
        and any tools run by that command (like 'fcli tool ... run'); overrides take precedence over \
        environment variables set by fcli for a specific tool. They intentionally don't apply to the 'on.success', 'on.fail' or \
        'records.for-each' steps of this 'run.fcli' entry, nor to any subsequent steps, to avoid \
        overrides unexpectedly affecting fcli commands run from those steps.
        
        To run a command multiple times with the same (or similar) overrides, define an action \
        function that runs the command, passing any varying values as function arguments, and \
        call that function using '#fn.call(...)'. For example:
        
        functions:
          runMyTool:
            export: false
            args:
              token: { required: true }
            steps:
              - run.fcli:
                  tool:
                    cmd: ${#fcli.cmd('tool my-tool run').params(...)}
                    env:
                      MY_TOOL_TOKEN: ${args.token}
                      MY_TOOL_DEFAULTS: ""
        
        Overrides only affect '#env(...)' expressions (in any SpEL expression evaluated while the \
        overrides are active, including action option defaults and expressions passed to the fcli \
        command itself, like '--query' or '--output expr=...'), other action functions that read \
        environment variables like '#optsFromEnv(...)', action environment customization like \
        '<envPrefix>_EXTRA_OPTS', 'env:' option value sources, and tools run through \
        'fcli tool ... run' (the subprocess environment, and the '<TOOL>JAVA_HOME' or 'JAVA_HOME' \
        lookup used to select a Java executable). Other environment variables that fcli reads, like \
        'FCLI_DEFAULT_*' option defaults or proxy, trust store, data directory and CI system settings, \
        are not affected.
        """)
    // Excluded from toString(), as values may be sensitive and haven't been registered for masking yet
    @ToString.Exclude
    @JsonProperty(value = "env", required = false) private LinkedHashMap<String, TemplateExpression> env;
    
    @JsonPropertyDescription("""
        Optional enum value: Specify how to handle output written to stdout by this fcli command:
            
        suppress:       Suppress fcli output to stdout
        collect:        Collect stdout output in an action variable, for example x.stdout
        show:           Show fcli stdout output
        
        Note that depending on the config:output setting, 'show' will either show the output \
        immediately, or output is delayed until action processing has completed.
        
        Default: 'suppress' if output is being processed through another instruction \
        ('records.for-each', 'records.collect', 'stdout.parser'), 'show' otherwise.
        """)
    @JsonProperty(value = "stdout", required = false) private OutputType stdoutOutputType;
    
    @JsonPropertyDescription("""
        Optional enum value: Specify how to handle output written to stderr by this fcli command:
                
        suppress:       Suppress fcli output to stderr
        collect:        Collect stderr output in an action variable, for example x.stderr
        show:           Show fcli stderr output
        
        Note that depending on the config:output setting, 'show' will either show the output \
        immediately, or output is delayed until action processing has completed.
        
        Default value: 'show'
        """)
    @JsonProperty(value = "stderr", required = false) private OutputType stderrOutputType;
    
    @JsonPropertyDescription("""
        (PREVIEW) Optional boolean value, indicating whether exit status of the fcli command should be checked:
        
        true: Terminate action execution if the fcli command returned a non-zero exit code
        false: Continue action execution if the fcli command returned a non-zero exit code
        
        Default value is taken from 'config:run.fcli.status.check.default'. If not \
        specified, default value is 'true'.
        
        For now, this instruction is meant to be used only by built-in fcli actions; custom actions \
        using this instruction may fail to run on other fcli 3.x versions.
        """)
    @JsonProperty(value = "status.check", required = false) private Boolean statusCheck; 
    
    @JsonPropertyDescription("""
        (PREVIEW) Optional boolean value, indicating whether exit status of the fcli command should be logged:
        
        true: Output an informational message showing exit status
        false: Don't output an informational message showing exit status
        
        Default value is taken from 'config:run.fcli.status.status.log.default'. If not \
        specified, default value is 'false'.
        
        For now, this instruction is meant to be used only by built-in fcli actions; custom actions \
        using this instruction may fail to run on other fcli 3.x versions.
        """)
    @JsonProperty(value = "status.log", required = false) private Boolean statusLog; 
    
    @JsonPropertyDescription("""
        Optional boolean: If set to 'true', records produced by this fcli command will \
        be collected and accessible through an action variable named after the 'run.fcli' \
        identifier/map key.
        """)
    @JsonProperty(value = "records.collect", required = false) private boolean collectRecords;
    
    @JsonPropertyDescription("""
        Optional object: For fcli commands that produce records, this allows for running the \
        steps specified in the 'do' instruction for each individual record.
        """)
    @JsonProperty(value = "records.for-each", required = false) private ActionStepRunFcliEntry.ActionStepFcliForEachDescriptor forEachRecord;
    
    /**
     * This method is invoked by the {@link ActionStep#postLoad()}
     * method. It checks that required properties are set, then calls the postLoad() method for
     * each sub-step.
     */
    public final void postLoad(Action action) {
        Action.checkNotNull("fcli cmd", cmd, this);
        Action.checkEnvVarNames("run.fcli::env", env, this);
    }
    
    /**
     * This class describes an fcli forEach element, allowing iteration over the output of
     * the fcli command. 
     */
    @Reflectable @NoArgsConstructor
    @Data @EqualsAndHashCode(callSuper = true)
    @JsonTypeName("run.fcli-for-each")
    @SampleYamlSnippets({ActionStepRunFcliEntry.SAMPLE_SNIPPET_FOR_EACH})
    public static final class ActionStepFcliForEachDescriptor extends AbstractActionStepElementForEachRecord {
        protected final void _postLoad(Action action) {}
    }
}