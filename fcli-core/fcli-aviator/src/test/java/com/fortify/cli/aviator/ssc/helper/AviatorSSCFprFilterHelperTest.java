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
package com.fortify.cli.aviator.ssc.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fortify.cli.common.exception.FcliBugException;
import com.fortify.cli.common.exception.FcliSimpleException;

class AviatorSSCFprFilterHelperTest {
    @TempDir
    Path tempDir;

    @Test
    void filtersSastFprToAcceptedRootPayloadOnly() throws Exception {
        Map<String, String> sourceEntries = new LinkedHashMap<>();
        sourceEntries.put("VERSION", "1");
        sourceEntries.put("audit.fvdl", "sast");
        sourceEntries.put("audit.fvdl.mac", "mac");
        sourceEntries.put("audit.xml", "audit");
        sourceEntries.put("remediations.xml", "remediations");
        sourceEntries.put("iidmigration.properties", "migration");
        sourceEntries.put("audit.properties", "props");
        sourceEntries.put("webinspect.xml", "root dast");
        sourceEntries.put("webinspect.old.xml", "old dast");
        sourceEntries.put("audit.fvdl.old", "old sast");
        sourceEntries.put("runtime.fvdl", "runtime");
        sourceEntries.put("rta.fvdl", "rta");
        sourceEntries.put("pta.fvdl", "pta");
        sourceEntries.put("pentest.xml", "pentest");
        sourceEntries.put("plugin-scan.zip", "plugin");
        sourceEntries.put("filtertemplate.xml", "template");
        sourceEntries.put("attachments.xml", "attachments");
        sourceEntries.put("attachments/file.txt", "attachment data");
        sourceEntries.put("metatable", "meta");
        sourceEntries.put("src-archive/index.xml", "src index");
        sourceEntries.put("src-xrefdata/0", "xref");
        sourceEntries.put("ExternalMetadata/rulepack.xml", "ext meta");
        sourceEntries.put("nested/webinspect.xml", "nested dast");
        sourceEntries.put("nested/audit.fvdl", "nested sast");
        Path source = createFpr(sourceEntries);
        Path target = tempDir.resolve("filtered-sast.fpr");

        AviatorSSCFprFilterHelper.filterEngineSpecificFpr(
            source, target, AviatorSSCFprFilterHelper.Engine.SAST);

        assertEquals(Set.of(
            "VERSION", "audit.fvdl", "audit.fvdl.mac", "audit.xml",
            "remediations.xml", "iidmigration.properties", "audit.properties",
            "src-archive/index.xml", "src-xrefdata/0"),
            entries(target));
        assertEquals("sast", entryContent(target, "/audit.fvdl"));
        assertEquals("remediations", entryContent(target, "/remediations.xml"));
        assertEquals("src index", entryContent(target, "/src-archive/index.xml"));
        assertEquals("xref", entryContent(target, "/src-xrefdata/0"));
        assertEquals(sourceEntries.keySet(), entries(source));
    }

    @Test
    void filtersDastFprToAcceptedRootPayloadOnly() throws Exception {
        Path source = createFpr(Map.ofEntries(
            Map.entry("VERSION", "1"),
            Map.entry("webinspect.xml", "dast"),
            Map.entry("webinspect.old.xml", "old dast"),
            Map.entry("audit.xml", "audit"),
            Map.entry("attachments.xml", "attachments"),
            Map.entry("attachments/file.txt", "attachment data"),
            Map.entry("audit.fvdl", "sast"),
            Map.entry("filtertemplate.xml", "template"),
            Map.entry("src-archive/index.xml", "src index"),
            Map.entry("src-xrefdata/0", "xref"),
            Map.entry("nested/webinspect.xml", "nested dast")));
        Path target = tempDir.resolve("filtered-dast.fpr");

        AviatorSSCFprFilterHelper.filterEngineSpecificFpr(
            source, target, AviatorSSCFprFilterHelper.Engine.DAST);

        assertEquals(Set.of("VERSION", "webinspect.xml", "audit.xml"), entries(target));
        assertEquals("dast", entryContent(target, "/webinspect.xml"));
        assertEquals("audit", entryContent(target, "/audit.xml"));
    }

    @Test
    void excludesDirectoriesNamedLikeWhitelistedEntries() throws Exception {
        Path source = createFpr(Map.of(
            "audit.fvdl", "sast",
            "webinspect.xml", "dast",
            "audit.xml", "audit",
            "VERSION/nested/file.txt", "not a root regular file",
            "remediations.xml/nested/file.txt", "not a root regular file"));
        Path sastTarget = tempDir.resolve("filtered-sast.fpr");
        Path dastTarget = tempDir.resolve("filtered-dast.fpr");

        AviatorSSCFprFilterHelper.filterEngineSpecificFpr(
            source, sastTarget, AviatorSSCFprFilterHelper.Engine.SAST);
        AviatorSSCFprFilterHelper.filterEngineSpecificFpr(
            source, dastTarget, AviatorSSCFprFilterHelper.Engine.DAST);

        assertEquals(Set.of("audit.fvdl", "audit.xml"), entries(sastTarget));
        assertEquals(Set.of("webinspect.xml", "audit.xml"), entries(dastTarget));
        try (var fileSystem = FileSystems.newFileSystem(dastTarget, (ClassLoader) null);
                var paths = Files.walk(fileSystem.getPath("/"))) {
            assertEquals(3, paths.count());
        }
    }

    @Test
    void rejectsMissingRequiredSastEntries() throws Exception {
        Path missingFvdl = createFpr(Map.of("audit.xml", "audit", "webinspect.xml", "dast"));
        Path missingAuditXml = createFpr(Map.of("audit.fvdl", "sast"));
        Path dirAuditXml = createFpr(Map.of("audit.fvdl", "sast", "audit.xml/nested/file.txt", "not a file"));
        Path target = tempDir.resolve("filtered.fpr");

        assertThrows(FcliSimpleException.class, () -> AviatorSSCFprFilterHelper.filterEngineSpecificFpr(
            missingFvdl, target, AviatorSSCFprFilterHelper.Engine.SAST));
        assertThrows(FcliSimpleException.class, () -> AviatorSSCFprFilterHelper.filterEngineSpecificFpr(
            missingAuditXml, target, AviatorSSCFprFilterHelper.Engine.SAST));
        assertThrows(FcliSimpleException.class, () -> AviatorSSCFprFilterHelper.filterEngineSpecificFpr(
            dirAuditXml, target, AviatorSSCFprFilterHelper.Engine.SAST));
    }

    @Test
    void rejectsMissingRequiredDastEntries() throws Exception {
        Path missingWebInspect = createFpr(Map.of("VERSION", "1", "audit.xml", "audit"));
        Path missingAuditXml = createFpr(Map.of("VERSION", "1", "webinspect.xml", "dast"));
        Path target = tempDir.resolve("filtered.fpr");

        assertThrows(FcliSimpleException.class, () -> AviatorSSCFprFilterHelper.filterEngineSpecificFpr(
            missingWebInspect, target, AviatorSSCFprFilterHelper.Engine.DAST));
        assertThrows(FcliSimpleException.class, () -> AviatorSSCFprFilterHelper.filterEngineSpecificFpr(
            missingAuditXml, target, AviatorSSCFprFilterHelper.Engine.DAST));
    }

    @Test
    void rejectsSameSourceAndTargetPath() throws Exception {
        Path fpr = createFpr(Map.of("audit.fvdl", "sast", "audit.xml", "audit"));

        assertThrows(FcliBugException.class, () -> AviatorSSCFprFilterHelper.filterEngineSpecificFpr(
            fpr, fpr, AviatorSSCFprFilterHelper.Engine.SAST));
    }

    private Path createFpr(Map<String, String> entries) throws Exception {
        Path fpr = Files.createTempFile(tempDir, "source-", ".fpr");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(fpr))) {
            for (var entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return fpr;
    }

    private static Set<String> entries(Path fpr) throws Exception {
        try (var fileSystem = FileSystems.newFileSystem(fpr, (ClassLoader) null)) {
            try (var paths = Files.walk(fileSystem.getPath("/"))) {
                return paths.filter(path -> !Files.isDirectory(path))
                    .map(path -> fileSystem.getPath("/").relativize(path).toString().replace('\\', '/'))
                    .collect(Collectors.toSet());
            }
        }
    }

    private static String entryContent(Path fpr, String entry) throws Exception {
        try (var fileSystem = FileSystems.newFileSystem(fpr, (ClassLoader) null)) {
            return Files.readString(fileSystem.getPath(entry), StandardCharsets.UTF_8);
        }
    }
}
