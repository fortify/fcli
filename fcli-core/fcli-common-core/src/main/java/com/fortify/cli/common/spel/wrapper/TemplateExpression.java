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
package com.fortify.cli.common.spel.wrapper;

import java.util.List;

import org.springframework.expression.Expression;
import org.springframework.expression.common.CompositeStringExpression;
import org.springframework.expression.common.LiteralExpression;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;

/**
 * <p>This is a simple wrapper class for a Spring {@link Expression}
 * instance. It's main use is in combination with 
 * {@link TemplateExpressionSerializer} to allow automatic
 * conversion from String values to templated {@link Expression}
 * instances.</p>
 * 
 * <p>The reason for needing this wrapper class is to differentiate
 * with non-templated {@link Expression} instances that are
 * handled by {@link SimpleExpressionDeserializer}.</p>
 */
@JsonDeserialize(using = TemplateExpressionDeserializer.class)
@JsonSerialize(using = TemplateExpressionSerializer.class)
public class TemplateExpression extends WrappedExpression {
    public TemplateExpression(String originalExpressionString, Expression target) {
        super(originalExpressionString, target);
    }

    /**
     * @return {@code true} if this template contains no {@code ${...}} fragments, i.e. it's plain text
     */
    public final boolean isLiteral() {
        return getTarget() instanceof LiteralExpression;
    }

    /**
     * @return {@code true} if this template consists of exactly one {@code ${...}} fragment and no other text,
     *         in which case evaluation yields the unconverted fragment result
     */
    public final boolean isSingleFragment() {
        return !isLiteral() && !(getTarget() instanceof CompositeStringExpression);
    }

    /**
     * @return The separately evaluable parts of this template; literal text parts are {@link LiteralExpression} instances
     */
    public final List<Expression> getParts() {
        return getTarget() instanceof CompositeStringExpression composite
                ? List.of(composite.getExpressions())
                : List.of(getTarget());
    }
}
