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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;

/**
 * List of arguments that were produced by splitting author- or pipeline-owner-supplied text,
 * for example using {@code #splitArgs(...)} or {@code #extraOptsArgs(...)}. In contrast to
 * arguments originating from other evaluated values, these may reference Picocli argument
 * files using the {@code @file} syntax. Any operation that creates a new list, for example
 * through SpEL list manipulation, results in a plain list, which makes the arguments
 * be treated as literal data.
 */
public final class SplitArgs extends ArrayList<String> {
    private static final long serialVersionUID = 1L;

    public SplitArgs() {}

    public SplitArgs(Collection<String> args) {
        super(args);
    }

    public SplitArgs(String... args) {
        this(Arrays.asList(args));
    }
}
