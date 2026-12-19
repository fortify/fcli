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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.formkiq.graalvm.annotations.Reflectable;
import com.fortify.cli.common.spel.SpelHelper;
import com.fortify.cli.common.spel.wrapper.TemplateExpression;

import lombok.Getter;

/**
 * Holds either a single {@link TemplateExpression} (string form) or a list of
 * {@link TemplateExpression} instances (array form), depending on whether the
 * property was specified as a string or as a YAML/JSON array.
 */
@Reflectable
@JsonDeserialize(using = TemplateExpressionOrList.Deserializer.class)
@JsonSerialize(using = TemplateExpressionOrList.Serializer.class)
public final class TemplateExpressionOrList {
    /** The expression, for string form; {@code null} for array form */
    @Getter private final TemplateExpression expression;
    /** The list entries, for array form; {@code null} for string form */
    @Getter private final List<TemplateExpression> list;

    public TemplateExpressionOrList(TemplateExpression expression) {
        this.expression = expression;
        this.list = null;
    }

    public TemplateExpressionOrList(List<TemplateExpression> list) {
        this.expression = null;
        this.list = Collections.unmodifiableList(new ArrayList<>(list));
    }

    public boolean isList() {
        return list!=null;
    }

    /** Check that this instance holds a value. */
    public boolean isEmpty() {
        return isList() ? list.isEmpty() : expression==null;
    }

    @Override
    public String toString() {
        return isList() ? list.toString() : String.valueOf(expression);
    }

    @Reflectable
    public static final class Deserializer extends StdDeserializer<TemplateExpressionOrList> {
        private static final long serialVersionUID = 1L;

        public Deserializer() { super(TemplateExpressionOrList.class); }

        @Override
        public TemplateExpressionOrList deserialize(JsonParser jp, DeserializationContext ctxt) throws IOException {
            JsonNode node = jp.getCodec().readTree(jp);
            if ( node==null || node.isNull() ) { return null; }
            if ( !node.isArray() ) { return new TemplateExpressionOrList(SpelHelper.parseTemplateExpression(node.asText())); }
            var elements = new ArrayList<TemplateExpression>();
            // Null array elements are retained as nulls (and later ignored) to preserve element positions in error messages
            node.forEach(element->elements.add(element.isNull() ? null : SpelHelper.parseTemplateExpression(element.asText())));
            return new TemplateExpressionOrList(elements);
        }
    }

    @Reflectable
    public static final class Serializer extends StdSerializer<TemplateExpressionOrList> {
        private static final long serialVersionUID = 1L;

        public Serializer() { super(TemplateExpressionOrList.class); }

        @Override
        public void serialize(TemplateExpressionOrList value, JsonGenerator gen, SerializerProvider provider) throws IOException {
            if ( !value.isList() ) {
                gen.writeString(value.getExpression().getOriginalExpressionString());
            } else {
                gen.writeStartArray();
                for ( var element : value.getList() ) {
                    if ( element==null ) { gen.writeNull(); } else { gen.writeString(element.getOriginalExpressionString()); }
                }
                gen.writeEndArray();
            }
        }
    }
}
