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
package com.fortify.cli.common.fpr.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import com.fortify.cli.common.fpr.util.LanguageCommentMapperUtil;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class FileUtilsTest {
    @ParameterizedTest
    @ValueSource(strings = {"cbl", "cob", "cpy", "CBL", "cobol", "copy", "cobcopy", "copybook", "CoB", "CpY"})
    void cobolNeverReceivesSyntheticMarkers(String extension) {
        String content = "000100 IDENTIFICATION DIVISION.\r\n       DISPLAY 'hello'.";
        FileUtils utils = new FileUtils();
        assertEquals(content, utils.appendLineNumbers(content, "src/main." + extension, 0));
        assertEquals(content, utils.appendLineNumbers(content, "src/main." + extension, 0, "JAVA"));
        assertEquals(content, utils.appendLineNumbers(content, "src/custom", 0, "COBOL"));
        assertEquals("       DISPLAY 'hello'.",
            utils.appendLineNumbers("       DISPLAY 'hello'.", "free." + extension, 0));
        String oldMarker = "DISPLAY 'hello'. * L12";
        assertEquals("CoB".equals(extension) || "CpY".equals(extension) ? oldMarker : "DISPLAY 'hello'.",
            com.fortify.cli.common.fpr.util.FileUtil.stripSyntheticLineMarkers(oldMarker, "src/main." + extension));
    }

    @ParameterizedTest
    @CsvSource({"SECONDARY,src/a.cpp,value // L1", "JAVA,src/a.custom,value",
        "ARM,src/a.template,value // L1", "Unknown,src/a.java,value // L1", "COBOL,src/a.java,value"})
    void threeArgumentApiRetainsExtensionSyntaxExceptCobolSafety(String language, String path, String expected) {
        var metadata = new com.fortify.cli.common.fpr.model.FVDLMetadata();
        metadata.registerSourceFileType(path, language);
        assertEquals(expected, new FileUtils(SourceDecoders.defaults(), metadata).appendLineNumbers("value", path, 0));
    }

    @Test
    void annotationDoesNotBorrowBasenameOrAmbiguousCaseMetadata() {
        var metadata = new com.fortify.cli.common.fpr.model.FVDLMetadata();
        metadata.registerSourceFileType("other/file.java", "PYTHON");
        metadata.registerSourceFileType("src/File.java", "XML");
        metadata.registerSourceFileType("src/file.java", "PYTHON");
        var utils = new FileUtils(SourceDecoders.defaults(), metadata);
        assertEquals("value // L1", utils.appendLineNumbers("value", "new/file.java", 0));
        assertEquals("value // L1", utils.appendLineNumbers("value", "src/FILE.java", 0));
        assertEquals("value // L1", utils.appendLineNumbers("value", "./src\\File.java", 0));
    }

    @BeforeEach
    @AfterEach
    void resetCommentConfig() {
        LanguageCommentMapperUtil.initializeConfig(null);
    }

    @Test
    void shouldUseResolvedLanguageWhenAppendingLineNumbers() {
        FileUtils fileUtils = new FileUtils();

        String result = fileUtils.appendLineNumbers("line one\nline two", "db/t1.sql", 0, "JAVA");

        assertEquals("line one // L1" + System.lineSeparator() + "line two // L2", result);
    }

    @Test
    void shouldUseResolvedLanguageForBlockCommentSyntax() {
        FileUtils fileUtils = new FileUtils();

        String result = fileUtils.appendLineNumbers("<div/>", "db/t1.sql", 0, "HTML");

        assertEquals("<div/> <!-- L1 -->", result);
    }

    @ParameterizedTest
    @ValueSource(strings = {"src/file.custom", "src/file.rs"})
    void preexistingExplicitLanguageOverloadRetainsItsHistoricalContract(String path) {
        assertEquals("value // L1", new FileUtils().appendLineNumbers("value", path, 0, "JAVA"));
        assertEquals("value", new FileUtils().appendLineNumbers("value", path, 0));
    }

    @Test
    void shouldUseConfiguredLanguageAndCommentMappingForFileExtension() {
        FileUtils fileUtils = new FileUtils();

        String result = fileUtils.appendLineNumbers("package com.example;", "src/main/java/com/example/HomeController.java", 0);

        assertEquals("package com.example; // L1", result);
    }

    @ParameterizedTest
    @CsvSource({
        "tf, #", "hcl, #", "sol, //", "template, //", "c, //", "cpp, //", "m, //", "svg, <!--",
        "java, //", "py, #", "sql, --", "jsp, <%--", "md, <!--"
    })
    void shouldAnnotateBundledMappingsWithExactLineNumbers(String extension, String symbol) {
        FileUtils fileUtils = new FileUtils();
        String closing = "<!--".equals(symbol) ? " -->" : "<%--".equals(symbol) ? " --%>" : "";
        String expected = "first " + symbol + " L8" + closing + System.lineSeparator()
                + "second " + symbol + " L9" + closing + System.lineSeparator()
                + " " + symbol + " L10" + closing;

        assertEquals(expected, fileUtils.appendLineNumbers("first\r\nsecond\n", "src/file." + extension, 7));
    }

    @ParameterizedTest
    @CsvSource({
        "FLIGHT, #", "HCL, #", "SOLANA, //", "SOLIDITY, //", "ARM, //", "CLOUDFORMATION, //",
        "C++, //", "OBJECTIVE_C, //"
    })
    void shouldUseConfiguredCanonicalAndLegacyLanguageSyntax(String language, String symbol) {
        FileUtils fileUtils = new FileUtils();

        assertEquals("value " + symbol + " L3",
                fileUtils.appendLineNumbers("value", "src/file.template", 2, language));
    }

    @ParameterizedTest
    @ValueSource(strings = {"mdc", "cursorrules", "windsurfrules", "ipynb", "jinja", "jinja2", "j2", "unknown",
        "ada", "adb", "ads", "sh", "bash", "pas", "ex", "erl", "groovy", "ksh", "lua", "pl", "qs", "r", "R", "rs"})
    void shouldLeaveMixedOrUnknownContentExactlyUnchanged(String extension) {
        String content = "first\r\nsecond\n";

        assertEquals(content, new FileUtils().appendLineNumbers(content, "src/file." + extension, 7));
    }

    @ParameterizedTest
    @ValueSource(strings = {"AI_RULES_FILES", "JUPYTER", "JINJA", "FORTRAN", "POWERSHELL", "SECONDARY",
        "CPP", "OBJC", "OBJCPP", "OBJECTIVE_CPP"})
    void shouldNotGuessSyntaxFromExtensionForUnconfiguredResolvedLanguage(String language) {
        String content = "first\r\nsecond\n";

        assertEquals(content, new FileUtils().appendLineNumbers(content, "src/file.cpp", 7, language));
    }

    @ParameterizedTest
    @CsvSource({
        "f90, FORTRAN", "f95, FORTRAN", "f03, FORTRAN", "f08, FORTRAN", "f15, FORTRAN", "f18, FORTRAN",
        "f, FORTRAN", "for, FORTRAN", "ftn, FORTRAN",
        "ps1, POWERSHELL", "psm1, POWERSHELL", "psd1, POWERSHELL", "ps1xml, POWERSHELL"
    })
    void shouldPreserveMixedFormatContentForInferredAndResolvedLanguages(String extension, String language) {
        String content = "first\r\nsecond\n";
        String fileName = "src/file." + extension;
        FileUtils fileUtils = new FileUtils();

        assertEquals(content, fileUtils.appendLineNumbers(content, fileName, 7));
        assertEquals(content, fileUtils.appendLineNumbers(content, fileName, 7, language));
        assertEquals(content, fileUtils.appendLineNumbers(content, fileName, 7, "Unknown"));
    }

    @Test
    void shouldNotAppendPowershellCommentsToXmlContent() {
        String content = "<?xml version=\"1.0\"?>\r\n<Objs>\r\n</Objs>\r\n";

        assertEquals(content, new FileUtils().appendLineNumbers(content, "src/types.ps1xml", 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Unknown"})
    void shouldUseCanonicalExtensionMappingForUnknownResolvedLanguage(String language) {
        assertEquals("value # L1", new FileUtils().appendLineNumbers("value", "src/main.tf", 0, language));
    }

    @Test
    void unknownCommentSymbolIsDiagnosticOnlyAndReportedOncePerInstance() {
        Logger logger = (Logger) LoggerFactory.getLogger(FileUtils.class);
        Level previousLevel = logger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.DEBUG);
        try {
            FileUtils fileUtils = new FileUtils();
            assertEquals("line one", fileUtils.appendLineNumbers("line one", "source.unknown", 0, "UNMAPPED_LANGUAGE"));
            assertEquals("line two", fileUtils.appendLineNumbers("line two", "source.unknown", 1, "UNMAPPED_LANGUAGE"));
            assertEquals(1, appender.list.size());
            assertEquals(Level.DEBUG, appender.list.get(0).getLevel());
            assertEquals("No comment symbol for language UNMAPPED_LANGUAGE; line numbers not appended",
                    appender.list.get(0).getFormattedMessage());
        } finally {
            logger.setLevel(previousLevel);
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
