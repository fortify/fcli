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
package com.fortify.cli.common.fpr.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.fortify.cli.common.fpr.config.LanguagesCommentConfig;
import com.fortify.cli.common.fpr.utils.FileUtils;

class ConfigurationDrivenSourceAnnotationTest {
    @BeforeEach
    @AfterEach
    void resetCommentConfig() {
        LanguageCommentMapperUtil.initializeConfig(null);
    }

    @Test
    void newXmlExtensionUsesCurrentSymbolsForAnnotationAndCleanup() {
        String annotated = "<svg/> <!-- L1 -->";
        assertEquals(annotated, new FileUtils().appendLineNumbers("<svg/>", "image.svg", 0));
        assertEquals("<svg/>", FileUtil.stripSyntheticLineMarkers(annotated, "image.svg"));
    }

    @ParameterizedTest
    @CsvSource({"hcl,HCL,#", "tf,HCL,#", "sol,SOLIDITY,//", "template,CLOUDFORMATION,//"})
    void canonicalAliasesKeepPreviousExtensionSyntax(String extension, String language, String symbol) {
        assertEquals(symbol, LanguageCommentMapperUtil.getProgrammingLanguageComment(language));
        String annotated = "value " + symbol + " L1";
        FileUtils utils = new FileUtils();
        assertEquals(annotated, utils.appendLineNumbers("value", "file." + extension, 0));
        assertEquals(annotated, utils.appendLineNumbers("value", "file.custom", 0, language));
        assertEquals("value", FileUtil.stripSyntheticLineMarkers(annotated, "file." + extension));
    }

    @ParameterizedTest
    @CsvSource({"java,JAVA,#", "rs,RUST,//", "svg,XML,//"})
    void changedCommentConfigurationControlsAnnotationAndCleanup(String extension, String language, String symbol) {
        LanguagesCommentConfig config = new LanguagesCommentConfig();
        config.setLineCommentSymbols(Map.of(language, symbol));
        LanguageCommentMapperUtil.initializeConfig(config);
        String annotated = "first " + symbol + " L1" + System.lineSeparator() + "second " + symbol + " L2";
        assertEquals(annotated, new FileUtils().appendLineNumbers("first\r\nsecond", "file." + extension, 0));
        assertEquals("first\nsecond", FileUtil.stripSyntheticLineMarkers(annotated, "file." + extension));
    }

    @Test
    void newlyMappedCobolRetainsCleanupWithoutEnablingAnnotations() {
        String content = "       DISPLAY 'hello'.";
        assertEquals(content, new FileUtils().appendLineNumbers(content, "file.cpy", 0, "JAVA"));
        assertEquals(content, FileUtil.stripSyntheticLineMarkers(content + " * L1", "file.cpy"));
    }
}
