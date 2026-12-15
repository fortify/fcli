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
package com.fortify.cli.aviator._common.exception;

/** An expired operation, carrying a detached snapshot of its completed work. */
public final class AviatorStreamTimeoutException extends AviatorTechnicalException {
    private static final long serialVersionUID = 1L;
    private final Object partialResult;

    public AviatorStreamTimeoutException(String message, Object partialResult) {
        super(message);
        this.partialResult = partialResult;
    }

    public <T> T getPartialResult(Class<T> resultType) {
        return resultType.cast(partialResult);
    }
}
