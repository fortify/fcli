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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.fortify.cli.common.fpr.model.FVDLMetadata;
import com.fortify.cli.common.fpr.utils.FileUtils;
import com.fortify.cli.common.fpr.utils.SourceDecoders;

class DeferredSourceAnnotationTest {
    @ParameterizedTest
    @ValueSource(strings = {"rs", "sh", "svg", "cpy", "ps1", "f90", "mdc"})
    void newlyMappedExtensionsDoNotActivateAnnotationOrCleanup(String extension) {
        String content = "first // L12\r\nsecond # L3\nthird <!-- L4 -->";
        assertEquals(content, new FileUtils().appendLineNumbers(content, "example." + extension, 0));
        assertEquals(content, FileUtil.stripSyntheticLineMarkers(content, "example." + extension));
        assertEquals(content, FileUtil.stripSyntheticLineMarkers(
            FileUtil.stripSyntheticLineMarkers(content, "example." + extension), "example." + extension));
    }

    @ParameterizedTest
    @CsvSource({"java,PYTHON,'value // L1'", "cpp,SECONDARY,'value // L1'",
        "template,CLOUDFORMATION,'value // L1'", "custom,JAVA,value", "rs,JAVA,value"})
    void fprMetadataDoesNotOverrideLegacyAnnotation(String extension, String language, String expected) {
        FVDLMetadata metadata = new FVDLMetadata();
        String path = "src/example." + extension;
        metadata.registerSourceFileType(path, language);
        assertEquals(expected, new FileUtils(SourceDecoders.defaults(), metadata).appendLineNumbers("value", path, 0));
    }

    @ParameterizedTest
    @CsvSource({"tf,#", "hcl,#", "sol,//", "template,//", "java,//", "cbl,*", "cob,*"})
    void oldExtensionSyntaxRemainsStable(String extension, String symbol) {
        String expected = "value " + symbol + " L1";
        if (!"cbl".equals(extension) && !"cob".equals(extension)) {
            assertEquals(expected, new FileUtils().appendLineNumbers("value", "example." + extension, 0));
        }
        assertEquals("value", FileUtil.stripSyntheticLineMarkers(expected, "example." + extension));
    }

    @Test
    void rustRawStringIsNotChangedByRepeatedCleanup() {
        String content = "let message = r#\"first // L12 // L1\r\nsecond\"#;";
        String once = FileUtil.stripSyntheticLineMarkers(content, "example.rs");
        assertEquals(content, once);
        assertEquals(content, FileUtil.stripSyntheticLineMarkers(once, "example.rs"));
    }
}
