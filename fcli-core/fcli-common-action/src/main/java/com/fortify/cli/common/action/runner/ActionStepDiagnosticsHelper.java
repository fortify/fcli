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

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.fortify.cli.common.action.model.ActionConfig;
import com.fortify.cli.common.action.model.ActionStepRunFcliEntry;
import com.fortify.cli.common.action.model.ActionStepWith;
import com.fortify.cli.common.spel.wrapper.TemplateExpressionKeySerializer;

/**
 * Helper for rendering action elements as YAML for diagnostic (debug) logging. As 'env'
 * properties are rendered before their values are evaluated, and thus before those values
 * are registered for masking, values for environment variables listed in the action's
 * 'config::mask.env-vars' property are redacted, including in nested steps.
 */
public final class ActionStepDiagnosticsHelper {
    static final String REDACTED = "<REDACTED>";
    private static final String MASKED_ENV_VAR_NAMES_ATTR = ActionStepDiagnosticsHelper.class.getName()+".maskedEnvVarNames";
    private static final ObjectMapper yamlObjectMapper = createYamlObjectMapper();

    private ActionStepDiagnosticsHelper() {}

    public static String toYaml(Object value, ActionConfig config) throws JsonProcessingException {
        var maskedNames = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        var envVarMasks = config==null ? null : config.getEnvVarMasks();
        if ( envVarMasks!=null ) { maskedNames.addAll(envVarMasks.keySet()); }
        return yamlObjectMapper.writer().withAttribute(MASKED_ENV_VAR_NAMES_ATTR, maskedNames).writeValueAsString(value);
    }

    private static ObjectMapper createYamlObjectMapper() {
        var module = new SimpleModule().setSerializerModifier(new BeanSerializerModifier() {
            private static final long serialVersionUID = 1L;
            @Override @SuppressWarnings("unchecked")
            public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription beanDesc, List<BeanPropertyWriter> beanProperties) {
                var beanClass = beanDesc.getBeanClass();
                if ( ActionStepWith.class.isAssignableFrom(beanClass) || ActionStepRunFcliEntry.class.isAssignableFrom(beanClass) ) {
                    beanProperties.stream().filter(p->"env".equals(p.getName()))
                        .forEach(p->p.assignSerializer((JsonSerializer<Object>)(JsonSerializer<?>)new EnvSerializer()));
                }
                return beanProperties;
            }
        });
        return TemplateExpressionKeySerializer.registerOn(new ObjectMapper(
                new YAMLFactory()
                    .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES)
                    .enable(YAMLGenerator.Feature.INDENT_ARRAYS_WITH_INDICATOR)
                    .disable(YAMLGenerator.Feature.SPLIT_LINES)))
                .registerModule(module);
    }

    private static final class EnvSerializer extends JsonSerializer<Map<String, ?>> {
        @Override @SuppressWarnings("unchecked")
        public void serialize(Map<String, ?> env, JsonGenerator gen, SerializerProvider provider) throws IOException {
            var maskedNames = (Set<String>)provider.getAttribute(MASKED_ENV_VAR_NAMES_ATTR);
            gen.writeStartObject();
            for ( var e : env.entrySet() ) {
                gen.writeFieldName(e.getKey());
                if ( maskedNames!=null && maskedNames.contains(e.getKey()) ) {
                    gen.writeString(REDACTED);
                } else {
                    provider.defaultSerializeValue(e.getValue(), gen);
                }
            }
            gen.writeEndObject();
        }
    }
}
