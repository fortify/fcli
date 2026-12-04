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
package com.fortify.cli.aviator.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.fortify.cli.aviator.audit.model.UserPrompt;
import com.fortify.cli.common.fpr.Vulnerability;
import com.fortify.cli.common.fpr.model.FVDLMetadata;
import com.fortify.cli.common.fpr.model.StackTraceElement;

class IssueObjBuilderTest {
    @ParameterizedTest
    @ValueSource(strings = {".cursorrules", ".WINDSURFRULES", "./.cursorrules", "src/.windsurfrules", "src\\.cursorrules"})
    void standaloneRulesReachActualRequest(String path) {
        var vulnerability = Vulnerability.builder().lastStackTraceElement(stackTraceElement(path)).build();
        var prompt = IssueObjBuilder.buildIssueObj(vulnerability, new SourceLanguageResolver(new FVDLMetadata()));
        assertEquals("AI_RULES_FILES", prompt.getLanguage());
        assertEquals(path.toLowerCase(java.util.Locale.ROOT).contains("windsurfrules") ? "windsurfrules" : "cursorrules",
            prompt.getFileExtension());
        assertEquals("", prompt.getTier());
    }

    @Test
    void secondaryRequestDoesNotBorrowOtherFileIdentityOrChangeMetadata() {
        var metadata = new FVDLMetadata();
        metadata.registerSourceFileType("src/other.cpp", "CPP");
        var vulnerability = Vulnerability.builder().filetype("SECONDARY").instanceID("primary-header")
            .lastStackTraceElement(stackTraceElement("src/header.hpp"))
            .stackTrace(List.of(List.of(stackTraceElement("src/other.cpp")))).build();
        var prompt = IssueObjBuilder.buildIssueObj(vulnerability, new SourceLanguageResolver(metadata));
        assertEquals("SECONDARY", prompt.getLanguage());
        assertEquals("hpp", prompt.getFileExtension());
        assertEquals("", prompt.getTier());
        assertEquals("SECONDARY", prompt.getIssueData().getFiletype());
        assertIterableEquals(List.of("CPP"), List.copyOf(prompt.getProgrammingLanguages()));
    }

    @Test
    void unrelatedSecondaryHeaderDoesNotDeterminePrimaryRequestIdentity() {
        var metadata = new FVDLMetadata();
        metadata.registerSourceFileType("src/header.hpp", "SECONDARY");
        var vulnerability = Vulnerability.builder().filetype("Unknown")
            .lastStackTraceElement(stackTraceElement("src/source.rs"))
            .stackTrace(List.of(List.of(stackTraceElement("src/header.hpp")))).build();

        UserPrompt prompt = IssueObjBuilder.buildIssueObj(vulnerability, new SourceLanguageResolver(metadata));

        assertEquals("RUST", prompt.getLanguage());
        assertEquals("rs", prompt.getFileExtension());
    }

    @Test
    void shouldUseFprSourceTypeForSqlFiles() {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("db/t1.sql", "PLSQL");
        SourceLanguageResolver resolver = new SourceLanguageResolver(metadata);

        Vulnerability vulnerability = Vulnerability.builder()
                .instanceID("ISSUE-1")
                .category("SQL Injection")
                .filetype("SQL")
                .lastStackTraceElement(stackTraceElement("db/t1.sql"))
                .stackTrace(List.of(List.of(stackTraceElement("db/t1.sql"))))
                .build();

        UserPrompt userPrompt = IssueObjBuilder.buildIssueObj(vulnerability, resolver);

        assertEquals("PLSQL", userPrompt.getLanguage());
        assertEquals("sql", userPrompt.getFileExtension());
        assertIterableEquals(List.of("PLSQL"), List.copyOf(userPrompt.getProgrammingLanguages()));
    }

    @Test
    void shouldUseExactFprMatchFromStackTraceWhenLastStackFileDoesNotMatch() {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("db/package_body.pls", "PLSQL");
        SourceLanguageResolver resolver = new SourceLanguageResolver(metadata);

        Vulnerability vulnerability = Vulnerability.builder()
                .instanceID("ISSUE-2")
                .category("Data Flow")
                .filetype("SQL")
                .lastStackTraceElement(stackTraceElement("db/unknown.sql"))
                .stackTrace(List.of(List.of(stackTraceElement("db/package_body.pls"))))
                .build();

        UserPrompt userPrompt = IssueObjBuilder.buildIssueObj(vulnerability, resolver);

        assertEquals("PLSQL", userPrompt.getLanguage());
        assertEquals("pls", userPrompt.getFileExtension());
        assertIterableEquals(List.of("PLSQL"), List.copyOf(userPrompt.getProgrammingLanguages()));
    }

    @ParameterizedTest
    @CsvSource({
        "adb, ADA", "mdc, AI_RULES_FILES", "sh, BASH", "template, CLOUDFORMATION",
        "pas, DELPHI", "ex, ELIXIR", "erl, ERLANG", "f90, FORTRAN", "groovy, GROOVY", "ksh, KSH",
        "lua, LUA", "pl, PERL", "ps1, POWERSHELL", "qs, QSHARP", "r, R", "rs, RUST",
        "tf, HCL", "hcl, HCL", "sol, SOLIDITY", "c, C", "cpp, C++", "java, JAVA", "py, PYTHON"
    })
    void shouldSendMappedLanguageAndRealExtensionWithoutAssigningTier(String extension, String language) {
        String fileName = "src/file." + extension;
        StackTraceElement location = stackTraceElement(fileName);
        Vulnerability vulnerability = Vulnerability.builder()
                .instanceID("MAPPED-ISSUE")
                .category("Data Flow")
                .lastStackTraceElement(location)
                .stackTrace(List.of(List.of(location)))
                .build();

        UserPrompt prompt = IssueObjBuilder.buildIssueObj(vulnerability, new SourceLanguageResolver(new FVDLMetadata()));

        assertEquals(language, prompt.getLanguage());
        assertIterableEquals(List.of(language), prompt.getProgrammingLanguages());
        assertEquals(extension, prompt.getFileExtension());
        assertEquals("", prompt.getTier());
        assertEquals(vulnerability.getStackTrace(), prompt.getStackTrace());
        assertEquals(location, prompt.getLastStackTraceElement());
        assertEquals("MAPPED-ISSUE", prompt.getIssueData().getInstanceID());
    }

    @ParameterizedTest
    @ValueSource(strings = {"h", "hpp", "hxx", "hh", "inc", "inl"})
    void shouldKeepSecondaryHeadersDespiteNeighboringCppMetadata(String extension) {
        String header = "include/shared." + extension;
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType(header, "SECONDARY");
        metadata.registerSourceFileType("src/main.cpp", "CPP");
        Vulnerability vulnerability = Vulnerability.builder()
                .filetype("CPP")
                .lastStackTraceElement(stackTraceElement(header))
                .stackTrace(List.of(List.of(stackTraceElement(header), stackTraceElement("src/main.cpp"))))
                .build();

        UserPrompt prompt = IssueObjBuilder.buildIssueObj(vulnerability, new SourceLanguageResolver(metadata));

        assertEquals("SECONDARY", prompt.getLanguage());
        assertIterableEquals(List.of("SECONDARY", "CPP"), prompt.getProgrammingLanguages());
        assertEquals(extension, prompt.getFileExtension());
        assertEquals("CPP", prompt.getIssueData().getFiletype());
        assertEquals("", prompt.getTier());
    }

    @Test
    void shouldKeepSecondaryIssueFallbackWithoutPromotingHeaderExtension() {
        Vulnerability vulnerability = Vulnerability.builder()
                .filetype("SECONDARY")
                .lastStackTraceElement(stackTraceElement("include/shared.hpp"))
                .stackTrace(List.of(List.of(stackTraceElement("src/main.cpp"))))
                .build();

        UserPrompt prompt = IssueObjBuilder.buildIssueObj(vulnerability, new SourceLanguageResolver(new FVDLMetadata()));

        assertEquals("SECONDARY", prompt.getLanguage());
        assertIterableEquals(List.of("SECONDARY"), prompt.getProgrammingLanguages());
        assertEquals("hpp", prompt.getFileExtension());
        assertEquals("", prompt.getTier());
    }

    private static StackTraceElement stackTraceElement(String fileName) {
        return new StackTraceElement(fileName, 1, null, null, null, null, null);
    }
}
