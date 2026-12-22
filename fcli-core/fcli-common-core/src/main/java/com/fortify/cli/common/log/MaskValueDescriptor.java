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
package com.fortify.cli.common.log;

import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

/**
 * Non-annotation equivalent of {@link MaskValue}.
 *
 * @author Ruud Senden
 */
@RequiredArgsConstructor @Data @Accessors(fluent=true)
public class MaskValueDescriptor {
    private final LogSensitivityLevel sensitivity;
    private final String description;
    private final String pattern;
    private final boolean maskFullValueOnNoMatch;
    
    public MaskValueDescriptor(LogSensitivityLevel sensitivity, String description) {
        this(sensitivity, description, null, true);
    }
    
    public MaskValueDescriptor(LogSensitivityLevel sensitivity, String description, String pattern) {
        this(sensitivity, description, pattern, true);
    }
    
    /** @return {@link MaskValueDescriptor} for the given {@link MaskValue} annotation, or null if annotation is null */
    public static MaskValueDescriptor of(MaskValue annotation) {
        return annotation==null ? null 
                : new MaskValueDescriptor(annotation.sensitivity(), annotation.description(), 
                        annotation.pattern(), annotation.maskFullValueOnNoMatch());
    }
}
