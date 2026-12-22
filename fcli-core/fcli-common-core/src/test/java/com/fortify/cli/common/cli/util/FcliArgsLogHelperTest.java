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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FcliArgsLogHelperTest {
    @Test
    void formatValueQuotesAndEscapesOnlyWhenNeeded() {
        assertEquals("plain", FcliArgsLogHelper.formatValue("plain", "plain"));
        assertEquals("\"\"", FcliArgsLogHelper.formatValue("", ""));
        assertEquals("\"two words\"", FcliArgsLogHelper.formatValue("two words", "two words"));
        assertEquals("\"it's \\\"quoted\\\"\"", FcliArgsLogHelper.formatValue(
                "it's \"quoted\"", "it's \"quoted\""));
        assertEquals("\"line\\nbreak\"", FcliArgsLogHelper.formatValue("line\nbreak", "line\nbreak"));
        assertEquals("\"path\\\\file\"", FcliArgsLogHelper.formatValue("path\\file", "path\\file"));
        assertEquals("\"REDACTED PLACEHOLDER\"", FcliArgsLogHelper.formatValue("secret", "REDACTED PLACEHOLDER"));
    }
}
