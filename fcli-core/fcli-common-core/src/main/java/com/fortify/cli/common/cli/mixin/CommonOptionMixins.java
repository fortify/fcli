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
package com.fortify.cli.common.cli.mixin;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;

import com.fortify.cli.common.cli.util.FcliCommandSpecHelper;
import com.fortify.cli.common.exception.FcliBugException;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.log.LogMaskHelper;
import com.fortify.cli.common.log.LogMaskSource;
import com.fortify.cli.common.log.LogSensitivityLevel;
import com.fortify.cli.common.log.MaskValue;
import com.fortify.cli.common.log.MaskValueDescriptor;
import com.fortify.cli.common.rest.unirest.RemoteUrlAuthHelper;
import com.fortify.cli.common.util.EnvHelper;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;

public class CommonOptionMixins {
    private CommonOptionMixins() {}
    
    public static class OptionalFile {
        @Option(names = {"-f", "--file"})
        @Getter private File file;
    }
    
    public static class RequiredFile {
        @Option(names = {"-f", "--file"}, required=true)
        @Getter private File file;
    }

    public static class SkipIfExistsOption {
        @Option(names = { "--skip-if-exists" })
        @Getter private boolean skipIfExists;
    }

    public static class AutoRequiredAttrsOption {
        @Option(names = { "--auto-required-attrs" })
        @Getter private boolean autoRequiredAttrs;
    }

    public static class RequireConfirmation {
        @Mixin private CommandHelperMixin commandHelper;
        @Option(names = {"-y", "--confirm"}, defaultValue = "false")
        private boolean confirmed;
        
        public void checkConfirmed(Object... promptArgs) {
            if (!confirmed) {
                CommandSpec spec = commandHelper.getCommandSpec();
                if ( System.console()==null ) {
                    throw new ParameterException(spec.commandLine(), 
                            FcliCommandSpecHelper.getRequiredMessageString(spec, 
                                    "error.missing.confirmation", getPlainPrompt(spec, promptArgs).replace("\n", "\n  ")));
                } else {
                    String expectedResponse = FcliCommandSpecHelper.getRequiredMessageString(spec, "expectedConfirmPromptResponse");
                    System.out.print(""); // Ensure any progress output is cleared before prompting
                    String response = System.console().readLine(getPrompt(spec, promptArgs));
                    if ( response.equalsIgnoreCase(expectedResponse) ) {
                        return;
                    } else {
                        throw new FcliAbortedByUserException("Aborting: operation aborted by user");
                    }
                }
            }
        }
        
        private String getPrompt(CommandSpec spec, Object... promptArgs) {
            String prompt = getPlainPrompt(spec, promptArgs);
            String promptOptions = FcliCommandSpecHelper.getRequiredMessageString(spec, "confirmPromptOptions");
            return String.format("%s (%s) ", prompt, promptOptions);
        }

        private String getPlainPrompt(CommandSpec spec, Object... promptArgs) {
            String prompt = FcliCommandSpecHelper.getMessageString(spec, "confirmPrompt", promptArgs);
            if ( StringUtils.isBlank(prompt) ) {
                String[] descriptionLines = spec.optionsMap().get("-y").description();
                if ( descriptionLines==null || descriptionLines.length<1 ) {
                    throw new FcliBugException("No proper description found for generating prompt for --confirm option");
                }
                prompt = spec.optionsMap().get("-y").description()[0].replaceAll("[. ]+$", "")+"?";
            }
            return prompt;
        }
        
    /**
     * Thrown when a destructive or sensitive operation requires explicit user confirmation
     * (via --confirm or interactive prompt) and the user either omits confirmation or provides
     * a non-matching response. Treated as a {@link FcliSimpleException} with concise output
     * indicating intentional abort; no technical diagnostics are needed.
     */
    public static final class FcliAbortedByUserException extends FcliSimpleException {
            private static final long serialVersionUID = 1L;
            public FcliAbortedByUserException(String msg) { super(msg); }
        }
    }
    
    public static abstract class AbstractTextResolverMixin {
        public abstract String getTextSource();
        
        /**
         * Register literal text from <code>string:</code> sources for log masking, without resolving
         * any other source types. This allows for masking such text before the source is resolved.
         */
        public static final void registerTextSourceLogMask(MaskValueDescriptor maskDescriptor, String source) {
            var literalText = TextSources.string.getSourceValue(source);
            if ( literalText!=null ) {
                LogMaskHelper.INSTANCE.registerValue(maskDescriptor, LogMaskSource.CLI_OPTION, literalText);
            }
        }
        
        /**
         * @return Given text source with literal <code>string:</code> text masked based on the given 
         *         {@link MaskValueDescriptor}, and credentials masked for <code>url:</code> sources.
         *         Other sources only reference the actual text, so are returned as-is.
         */
        public static final String getMaskedTextSource(MaskValueDescriptor maskDescriptor, String source) {
            var literalText = TextSources.string.getSourceValue(source);
            if ( literalText!=null ) {
                return TextSources.string.prefix()
                        +LogMaskHelper.INSTANCE.getMaskedValue(maskDescriptor, LogMaskSource.CLI_OPTION, literalText);
            }
            var url = TextSources.url.getSourceValue(source);
            if ( url!=null && LogMaskHelper.INSTANCE.isMaskingNeededForSensitivityLevel(LogSensitivityLevel.high) ) {
                try {
                    return TextSources.url.prefix()+RemoteUrlAuthHelper.stripUserInfo(url);
                } catch ( MalformedURLException | URISyntaxException e ) {
                    // Can't identify userinfo reliably. Leave reporting the parse error to the resolver.
                    return TextSources.url.prefix()+"<REDACTED INVALID URL>";
                }
            }
            return source;
        }
        
        @RequiredArgsConstructor
        private static enum TextSources {
            file(TextSources::resolveFile), 
            url(TextSources::resolveUrl), 
            string(TextSources::resolveString), 
            env(TextSources::resolveEnv);
            
            private final Function<String, String> resolver;
            
            public static final String resolve(String source) {
                if ( source==null ) { return null; }
                for ( var type : values() ) {
                    var sourceValue = type.getSourceValue(source);
                    if ( sourceValue!=null ) {
                        return type.resolver.apply(sourceValue);
                    }
                }
                return resolveFile(source);
            }
            
            private String prefix() {
                return name()+":";
            }
            
            private String getSourceValue(String source) {
                return source!=null && source.startsWith(prefix()) ? source.substring(prefix().length()) : null;
            }
            
            @SneakyThrows
            private static final String resolveFile(String file) {
                // As '~' will not be resolved by the shell due to the 'file:'
                // prefix, we resolve this manually to user home directory.
                file = file.replaceFirst("^~", EnvHelper.getUserHome());
                return Files.readString(Path.of(file));
            }
            
            @SneakyThrows
            private static final String resolveUrl(String url) {
                try ( var is = RemoteUrlAuthHelper.openStream(url) ) {
                    return IOUtils.toString(is, StandardCharsets.US_ASCII);
                }
            }
            
            private static final String resolveString(String string) {
                return string;
            }
            
            private static final String resolveEnv(String envName) {
                return EnvHelper.scopedProcessEnv(envName);
            }
        }
        
        public final String getText() {
            return mask(TextSources.resolve(getTextSource()));
        }

        private String mask(String value) {
            LogMaskHelper.INSTANCE.registerValue(this.getClass().getAnnotation(MaskValue.class), LogMaskSource.CLI_OPTION, value);
            return value;
        }
        
    }
}
