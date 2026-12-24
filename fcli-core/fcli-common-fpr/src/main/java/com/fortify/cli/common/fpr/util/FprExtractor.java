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

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fortify.cli.common.cli.util.FcliShutdownHooks;
import com.fortify.cli.common.exception.FcliBugException;
import com.fortify.cli.common.exception.FcliTechnicalException;

public class FprExtractor implements Closeable, AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(FprExtractor.class);
    private final Path zipFilePath;
    private final Path extractedPath;
    private FcliShutdownHooks.Registration shutdownRegistration;

    public FprExtractor(Path zipFilePath) throws IOException {
        this.zipFilePath = zipFilePath;
        this.extractedPath = Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(), "fpr-extraction-");
        try {
            this.shutdownRegistration = FcliShutdownHooks.register("Delete extracted FPR contents", this::deleteExtractedPath);
        } catch ( IllegalStateException e ) {
            deleteExtractedPath();
            throw e;
        }
        extract();
    }

    public Path getExtractedPath() {
        return extractedPath;
    }

    @Override
    public void close() {
        if (shutdownRegistration!=null) {
            shutdownRegistration.runAndUnregister(this::deleteExtractedPath);
        }
        this.shutdownRegistration = null;
    }

    private void deleteExtractedPath() {
        FileUtil.deleteDirectoryRecursive(extractedPath.toFile());
    }

    private void extract() throws IOException {
        LOG.debug("Starting extraction of zip file: {}", zipFilePath);
        try (ZipFile zipFile = new ZipFile(zipFilePath.toFile())) {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                Path extractedFilePath = extractedPath.resolve(entry.getName());
                if (!extractedFilePath.normalize().startsWith(extractedPath.normalize())) {
                    throw new FcliBugException("Bad zip entry: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(extractedFilePath);
                } else {
                    Files.createDirectories(extractedFilePath.getParent());
                    if (entry.getSize() == 0) {
                        Files.createFile(extractedFilePath);
                    } else {
                        try (InputStream is = zipFile.getInputStream(entry)) {
                            Files.copy(is, extractedFilePath, StandardCopyOption.REPLACE_EXISTING);
                        }
                    }
                }
            }
        } catch (IOException e) {
            close();
            throw new FcliTechnicalException("Failed to extract zip file: " + e.getMessage(), e);
        }
        LOG.debug("Successfully extracted zip file to: {}", extractedPath);
    }
}