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

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import com.fortify.cli.common.exception.FcliBugException;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.exception.FcliTechnicalException;

public final class AviatorSSCFprFilterHelper {
    private static final String VERSION = "VERSION";
    private static final String AUDIT_XML = "audit.xml";
    private static final String AUDIT_FVDL = "audit.fvdl";
    private static final String AUDIT_FVDL_MAC = "audit.fvdl.mac";
    private static final String REMEDIATIONS_XML = "remediations.xml";
    private static final String IID_MIGRATION_PROPERTIES = "iidmigration.properties";
    private static final String AUDIT_PROPERTIES = "audit.properties";
    private static final String WEBINSPECT_XML = "webinspect.xml";
    private static final String SRC_ARCHIVE_PREFIX = "src-archive/";
    private static final String SRC_XREFDATA_PREFIX = "src-xrefdata/";

    private AviatorSSCFprFilterHelper() {}

    public enum Engine {
        SAST(
            Set.of(VERSION, AUDIT_FVDL, AUDIT_FVDL_MAC, AUDIT_XML, REMEDIATIONS_XML,
                IID_MIGRATION_PROPERTIES, AUDIT_PROPERTIES),
            List.of(SRC_ARCHIVE_PREFIX, SRC_XREFDATA_PREFIX),
            List.of(AUDIT_FVDL, AUDIT_XML)),
        DAST(
            Set.of(VERSION, WEBINSPECT_XML, AUDIT_XML),
            List.of(),
            List.of(WEBINSPECT_XML, AUDIT_XML));

        private final Set<String> allowedRootEntries;
        private final List<String> allowedDirectoryPrefixes;
        private final List<String> requiredEntries;

        Engine(Set<String> allowedRootEntries, List<String> allowedDirectoryPrefixes, List<String> requiredEntries) {
            this.allowedRootEntries = allowedRootEntries;
            this.allowedDirectoryPrefixes = allowedDirectoryPrefixes;
            this.requiredEntries = requiredEntries;
        }

        private boolean isAllowedEntry(String entryName) {
            if (allowedRootEntries.contains(entryName)) {
                return true;
            }
            for (String prefix : allowedDirectoryPrefixes) {
                if (entryName.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Writes an engine-specific FPR containing only whitelisted regular-file entries from
     * {@code sourceFpr}.
     */
    public static void filterEngineSpecificFpr(Path sourceFpr, Path targetFpr, Engine engine) {
        if (sourceFpr == null || targetFpr == null || engine == null) {
            throw new FcliBugException("Source FPR, target FPR, and engine must not be null");
        }
        if (sourceFpr.toAbsolutePath().normalize().equals(targetFpr.toAbsolutePath().normalize())) {
            throw new FcliBugException("Source FPR and target FPR must be different paths");
        }
        try (ZipFile sourceZip = new ZipFile(sourceFpr.toFile())) {
            validateRequiredEntries(sourceZip, engine);
            try (ZipOutputStream targetZip = new ZipOutputStream(Files.newOutputStream(targetFpr))) {
                Enumeration<? extends ZipEntry> entries = sourceZip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry sourceEntry = entries.nextElement();
                    String entryName = sourceEntry.getName();
                    if (!sourceEntry.isDirectory() && engine.isAllowedEntry(entryName)) {
                        targetZip.putNextEntry(new ZipEntry(entryName));
                        try (InputStream in = sourceZip.getInputStream(sourceEntry)) {
                            in.transferTo(targetZip);
                        }
                        targetZip.closeEntry();
                    }
                }
            }
        } catch (IOException e) {
            throw new FcliTechnicalException("Failed to filter FPR for " + engine + " upload", e);
        }
    }

    private static void validateRequiredEntries(ZipFile sourceZip, Engine engine) {
        for (String requiredEntry : engine.requiredEntries) {
            ZipEntry entry = sourceZip.getEntry(requiredEntry);
            if (entry == null || entry.isDirectory()) {
                throw new FcliSimpleException(
                    "FPR does not contain the required " + engine + " engine payload: " + requiredEntry);
            }
        }
    }
}
