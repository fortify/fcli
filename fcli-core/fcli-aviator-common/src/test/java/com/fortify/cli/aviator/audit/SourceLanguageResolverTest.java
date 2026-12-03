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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.fortify.cli.common.fpr.Vulnerability;
import com.fortify.cli.common.fpr.model.FVDLMetadata;
import com.fortify.cli.common.fpr.model.StackTraceElement;

class SourceLanguageResolverTest {
    @ParameterizedTest
    @CsvSource({"'src/header.hpp',SECONDARY,SECONDARY,hpp", "'src/header.hpp',CPP,CPP,hpp",
        "'src/header.hpp',JAVA,JAVA,hpp", "'src/header.hpp',Unknown,SECONDARY,hpp",
        "'',Unknown,SECONDARY,Unknown"})
    void secondaryIdentityUsesOnlyPrimaryPath(String primary, String exactType, String language, String extension) {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("src/other.cpp", "CPP");
        metadata.registerSourceFileType(primary, exactType);
        SourceLanguageResolver resolver = new SourceLanguageResolver(metadata);
        Vulnerability vulnerability = Vulnerability.builder().filetype("SECONDARY")
            .lastStackTraceElement(stackTraceElement(primary))
            .stackTrace(List.of(List.of(stackTraceElement("src/other.cpp")))).build();
        assertEquals(language, resolver.resolvePrimaryLanguage(vulnerability));
        assertEquals(extension, resolver.resolvePrimaryFileExtension(vulnerability));
    }

    @Test
    void secondaryFallbackDoesNotUseBasenameOrCaseAmbiguousPath() {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("a/Header.hpp", "CPP");
        metadata.registerSourceFileType("a/header.hpp", "JAVA");
        SourceLanguageResolver resolver = new SourceLanguageResolver(metadata);
        for (String primary : List.of("b/Header.hpp", "a/HEADER.hpp")) {
            Vulnerability vulnerability = Vulnerability.builder().filetype("SECONDARY")
                .lastStackTraceElement(stackTraceElement(primary)).build();
            assertEquals("SECONDARY", resolver.resolvePrimaryLanguage(vulnerability));
            assertEquals("hpp", resolver.resolvePrimaryFileExtension(vulnerability));
        }
    }

    @Test
    void secondaryWithoutLocationDoesNotSelectFirstFile() {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("other.cpp", "CPP");
        var vulnerability = Vulnerability.builder().filetype("SECONDARY")
            .stackTrace(List.of(List.of(stackTraceElement("other.cpp")))).build();
        var resolver = new SourceLanguageResolver(metadata);
        assertEquals("SECONDARY", resolver.resolvePrimaryLanguage(vulnerability));
        assertEquals("Unknown", resolver.resolvePrimaryFileExtension(vulnerability));
    }

    @Test
    void conflictingExactPathIsNotRescuedByFoldedOrBasenameLookup() {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("src/header.hpp", "CPP");
        metadata.registerSourceFileType("./src\\header.hpp", "SECONDARY");
        var vulnerability = Vulnerability.builder().filetype("SECONDARY")
            .lastStackTraceElement(stackTraceElement("src/header.hpp")).build();
        assertEquals("SECONDARY", new SourceLanguageResolver(metadata).resolvePrimaryLanguage(vulnerability));
    }

    @Test
    void exactSecondaryOverridesOtherTraceAndFallback() {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("src/header.h", "SECONDARY");
        metadata.registerSourceFileType("src/other.cpp", "CPP");
        SourceLanguageResolver resolver = new SourceLanguageResolver(metadata);
        Vulnerability vulnerability = Vulnerability.builder().filetype("CPP")
            .lastStackTraceElement(stackTraceElement("./src\\header.h"))
            .stackTrace(List.of(List.of(stackTraceElement("src/other.cpp")))).build();
        assertEquals("SECONDARY", resolver.resolvePrimaryLanguage(vulnerability));
        assertEquals("h", resolver.resolvePrimaryFileExtension(vulnerability));
    }

    @Test
    void shouldPreferExactFprFileTypeOverWeakerFallbacks() {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("db/package_body.pls", "PLSQL");
        metadata.registerSourceFileType("db/other.sql", "TSQL");

        SourceLanguageResolver resolver = new SourceLanguageResolver(metadata);
        Vulnerability vulnerability = Vulnerability.builder()
                .filetype("SQL")
                .lastStackTraceElement(stackTraceElement("db/missing.sql"))
                .stackTrace(List.of(List.of(stackTraceElement("db/package_body.pls"))))
                .build();

        assertEquals("PLSQL", resolver.resolvePrimaryLanguage(vulnerability));
        assertEquals("pls", resolver.resolvePrimaryFileExtension(vulnerability));
        assertEquals(Set.of("PLSQL"), resolver.resolveProgrammingLanguages(vulnerability));
    }

    @Test
    void shouldUseUnambiguousFprExtensionBeforeVulnerabilityFileType() {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("db/first.sql", "PLSQL");
        metadata.registerSourceFileType("db/second.sql", "PLSQL");

        SourceLanguageResolver resolver = new SourceLanguageResolver(metadata);
        Vulnerability vulnerability = Vulnerability.builder()
                .filetype("SQL")
                .lastStackTraceElement(stackTraceElement("scratch/third.sql"))
                .build();

        assertEquals("PLSQL", resolver.resolvePrimaryLanguage(vulnerability));
        assertEquals("sql", resolver.resolvePrimaryFileExtension(vulnerability));
        assertEquals(Set.of("PLSQL"), resolver.resolveProgrammingLanguages(vulnerability));
    }

    @Test
    void shouldFallBackToYamlExtensionMappingWhenFprAndFileTypeMissing() {
        SourceLanguageResolver resolver = new SourceLanguageResolver(new FVDLMetadata());
        Vulnerability vulnerability = Vulnerability.builder()
                .lastStackTraceElement(stackTraceElement("src/Test.java"))
                .build();

        assertEquals("JAVA", resolver.resolvePrimaryLanguage(vulnerability));
        assertTrue(resolver.resolveProgrammingLanguages(vulnerability).contains("JAVA"));
        assertEquals("java", resolver.resolvePrimaryFileExtension(vulnerability));
    }

    @Test
    void shouldPreserveExactBasenameCaseBeforeFoldedCaseFallback() {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("db/Case.sql", "PLSQL");
        metadata.registerSourceFileType("db/case.sql", "TSQL");

        SourceLanguageResolver resolver = new SourceLanguageResolver(metadata);

        assertEquals("PLSQL", resolver.resolveLanguage("Case.sql", ""));
        assertEquals("TSQL", resolver.resolveLanguage("case.sql", ""));
        assertEquals("PLSQL", resolver.resolveLanguage("CASE.sql", "PLSQL"));
    }

    @ParameterizedTest
    @CsvSource({
        "svg, XML", "ipynb, JUPYTER", "jinja, JINJA", "jinja2, JINJA", "j2, JINJA",
        "ada, ADA", "adb, ADA", "ads, ADA",
        "mdc, AI_RULES_FILES", "cursorrules, AI_RULES_FILES", "windsurfrules, AI_RULES_FILES",
        "sh, BASH", "bash, BASH",
        "CBL, COBOL", "cobol, COBOL", "cpy, COBOL", "CPY, COBOL", "copy, COBOL", "cobcopy, COBOL", "copybook, COBOL",
        "pas, DELPHI", "dpr, DELPHI", "dpk, DELPHI", "ex, ELIXIR", "exs, ELIXIR", "erl, ERLANG", "hrl, ERLANG",
        "f90, FORTRAN", "f95, FORTRAN", "f03, FORTRAN", "f08, FORTRAN", "f15, FORTRAN", "f18, FORTRAN",
        "f, FORTRAN", "for, FORTRAN", "ftn, FORTRAN",
        "groovy, GROOVY", "gvy, GROOVY", "gy, GROOVY", "gsh, GROOVY", "ksh, KSH", "lua, LUA", "pl, PERL", "pm, PERL",
        "ps1, POWERSHELL", "psm1, POWERSHELL", "psd1, POWERSHELL", "ps1xml, POWERSHELL", "qs, QSHARP",
        "r, R", "R, R", "rs, RUST",
        "hcl, HCL", "tf, HCL", "sol, SOLIDITY", "template, CLOUDFORMATION",
        "c, C", "cpp, C++", "m, OBJECTIVE_C", "key, KEY_FILE", "SqlLanguage, TSQL", "cls, APEX",
        "java, JAVA", "js, TYPESCRIPT", "py, PYTHON", "sql, SQL", "md, MARKDOWN"
    })
    void shouldResolveBundledSourceMappingsWithoutChangingExtensions(String extension, String language) {
        SourceLanguageResolver resolver = new SourceLanguageResolver(new FVDLMetadata());
        String fileName = "src/example." + extension;
        Vulnerability vulnerability = Vulnerability.builder()
                .lastStackTraceElement(stackTraceElement(fileName))
                .build();

        assertEquals(language, resolver.resolveLanguage(fileName, null));
        assertEquals(language, resolver.resolvePrimaryLanguage(vulnerability));
        assertEquals(Set.of(language), resolver.resolveProgrammingLanguages(vulnerability));
        assertEquals(extension.toLowerCase(Locale.ROOT), resolver.resolvePrimaryFileExtension(vulnerability));
    }

    @ParameterizedTest
    @CsvSource({"tf, FLIGHT", "sol, SOLANA", "template, ARM", "cls, VB6", "c, CPP", "cpp, CPP", "custom, HCL"})
    void shouldPreserveExactAndCustomFprTypesOverBundledMappings(String extension, String fprType) {
        FVDLMetadata metadata = new FVDLMetadata();
        String fileName = "src/exact." + extension;
        metadata.registerSourceFileType(fileName, fprType);
        SourceLanguageResolver resolver = new SourceLanguageResolver(metadata);
        Vulnerability vulnerability = Vulnerability.builder()
                .filetype("JAVA")
                .lastStackTraceElement(stackTraceElement(fileName))
                .build();

        assertEquals(fprType, resolver.resolveLanguage(fileName, "JAVA"));
        assertEquals(fprType, resolver.resolvePrimaryLanguage(vulnerability));
        assertEquals(Set.of(fprType), resolver.resolveProgrammingLanguages(vulnerability));
        assertEquals(extension, resolver.resolvePrimaryFileExtension(vulnerability));
        assertEquals(fprType, resolver.resolveLanguage("other/new." + extension, "JAVA"));
    }

    @Test
    void shouldUseIssueFallbackWhenFprExtensionIsAmbiguous() {
        FVDLMetadata metadata = new FVDLMetadata();
        metadata.registerSourceFileType("src/first.tf", "HCL");
        metadata.registerSourceFileType("src/second.tf", "FLIGHT");
        SourceLanguageResolver resolver = new SourceLanguageResolver(metadata);
        Vulnerability vulnerability = Vulnerability.builder()
                .filetype("SECONDARY")
                .lastStackTraceElement(stackTraceElement("src/third.tf"))
                .build();

        assertEquals("SECONDARY", resolver.resolveLanguage("src/third.tf", "SECONDARY"));
        assertEquals("SECONDARY", resolver.resolvePrimaryLanguage(vulnerability));
        assertEquals(Set.of("SECONDARY"), resolver.resolveProgrammingLanguages(vulnerability));
        assertEquals("tf", resolver.resolvePrimaryFileExtension(vulnerability));
        assertEquals("HCL", resolver.resolveLanguage("src/third.tf", "Unknown"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"class", "jar", "bc", "h", "hpp", "unmapped"})
    void shouldNotInventSourceMappings(String extension) {
        SourceLanguageResolver resolver = new SourceLanguageResolver(new FVDLMetadata());
        Vulnerability vulnerability = Vulnerability.builder()
                .lastStackTraceElement(stackTraceElement("src/file." + extension))
                .build();

        assertEquals("Unknown", resolver.resolvePrimaryLanguage(vulnerability));
        assertEquals(Set.of("Unknown"), resolver.resolveProgrammingLanguages(vulnerability));
        assertEquals(extension, resolver.resolvePrimaryFileExtension(vulnerability));
    }

    private static StackTraceElement stackTraceElement(String fileName) {
        return new StackTraceElement(fileName, 1, null, null, null, null, null);
    }
}
