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
package com.fortify.cli.aviator.fpr.remediation.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.fortify.cli.common.fpr.config.LanguagesCommentConfig;
import com.fortify.cli.common.fpr.util.LanguageCommentMapperUtil;

class HunkTest {
    @AfterEach
    void resetCommentConfig() {
        LanguageCommentMapperUtil.initializeConfig(null);
    }

    @Test
    void activeAnnotationConfigurationCannotExpandOrChangeComparisonSyntax() {
        LanguagesCommentConfig config = new LanguagesCommentConfig();
        config.setLineCommentSymbols(Map.of("RUST", "//", "JAVA", "#", "XML", "<!--"));
        LanguageCommentMapperUtil.initializeConfig(config);
        for (String extension : new String[] {"rs", "svg"}) {
            String symbol = "svg".equals(extension) ? "<!--" : "//";
            String closing = "svg".equals(extension) ? " -->" : "";
            Hunk first = hunk("value " + symbol + " L1" + closing);
            Hunk second = hunk("value " + symbol + " L2" + closing);
            assertNotEquals(first.comparisonCode("a." + extension), second.comparisonCode("a." + extension));
            assertNotEquals(first.lineNormalizedCode("a." + extension), second.lineNormalizedCode("a." + extension));
        }
        assertEquals(hunk("value").comparisonCode("a.java"), hunk("value // L1").comparisonCode("a.java"));
        assertEquals(hunk("value").lineNormalizedCode("a.java"), hunk("value // L1").lineNormalizedCode("a.java"));
        assertNotEquals(hunk("value # L1").comparisonCode("a.java"), hunk("value # L2").comparisonCode("a.java"));
        assertNotEquals(hunk("value # L1").lineNormalizedCode("a.java"), hunk("value # L2").lineNormalizedCode("a.java"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"JAVA", "TF", "CBL", "sqllanguage"})
    void unmappedLegacyExtensionSpellingsDoNotAcquireCommentStripping(String extension) {
        assertNotEquals(hunk("value // one").comparisonCode("a." + extension),
            hunk("value // two").comparisonCode("a." + extension));
    }
    @ParameterizedTest
    @CsvSource({"rs,//", "sh,#", "svg,<!--", "ex,#", "r,#"})
    void newlyMappedExtensionsDoNotEraseContent(String extension, String symbol) {
        Hunk first = hunk("let url = \"https://first.example\"; " + symbol + " one");
        Hunk second = hunk("let url = \"https://second.example\"; " + symbol + " two");
        assertNotEquals(first.comparisonCode("a." + extension), second.comparisonCode("a." + extension));
        assertNotEquals(first.lineNormalizedCode("a." + extension), second.lineNormalizedCode("a." + extension));
        assertEquals(first.comparisonCode("a." + extension), hunk(first.requiredNewCode()).comparisonCode("a." + extension));
        String closing = "<!--".equals(symbol) ? " -->" : "";
        assertNotEquals(hunk("value " + symbol + " one" + closing).comparisonCode("a." + extension),
            hunk("value " + symbol + " two" + closing).comparisonCode("a." + extension));
        assertNotEquals(hunk("value " + symbol + " one" + closing).lineNormalizedCode("a." + extension),
            hunk("value " + symbol + " two" + closing).lineNormalizedCode("a." + extension));
    }

    @ParameterizedTest
    @CsvSource({"java,//", "hcl,#", "tf,#", "sol,//", "template,//"})
    void existingComparisonSyntaxIsIndependentOfAnnotationMappings(String extension, String symbol) {
        Hunk first = hunk("value; " + symbol + " old");
        Hunk second = hunk("value; " + symbol + " changed");
        assertEquals(first.comparisonCode("a." + extension), second.comparisonCode("a." + extension));
        assertEquals(first.lineNormalizedCode("a." + extension), second.lineNormalizedCode("a." + extension));
        assertEquals(hunk("value;").comparisonCode("a." + extension),
            hunk("value; " + symbol + " L1").comparisonCode("a." + extension));
    }

    @ParameterizedTest
    @CsvSource({"rs,//", "sh,#", "svg,<!--"})
    void newlyMappedMarkerLikeContentIsNotFalseEquivalent(String extension, String symbol) {
        String closing = "<!--".equals(symbol) ? " -->" : "";
        assertNotEquals(hunk("value " + symbol + " L1" + closing).comparisonCode("a." + extension),
            hunk("value " + symbol + " L2" + closing).comparisonCode("a." + extension));
        assertNotEquals(hunk("value " + symbol + " L1" + closing).lineNormalizedCode("a." + extension),
            hunk("value " + symbol + " L2" + closing).lineNormalizedCode("a." + extension));
    }

    private static Hunk hunk(String code) {
        return Hunk.builder().newCodeRaw(code).build();
    }
}
