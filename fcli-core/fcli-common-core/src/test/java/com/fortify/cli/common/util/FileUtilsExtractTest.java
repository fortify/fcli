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
package com.fortify.cli.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fortify.cli.common.exception.FcliSimpleException;

class FileUtilsExtractTest {
    private enum Format {
        ZIP(".zip", FileUtils::extractZip),
        TAR_GZ(".tar.gz", FileUtils::extractTarGZ);

        private final String extension;
        private final BiConsumer<File, Path> extractor;
        Format(String extension, BiConsumer<File, Path> extractor) {
            this.extension = extension;
            this.extractor = extractor;
        }
    }

    @TempDir Path tempDir;

    @Test
    @DisplayName("Entries escaping the target directory are rejected and nothing is written outside")
    void testIllegalEntriesRejected() throws Exception {
        for ( var format : Format.values() ) {
            var target = Files.createDirectories(tempDir.resolve("target-"+format));
            var parent = target.getParent();
            for ( var entry : new String[] {"../evil", "a/../../evil"} ) {
                assertThrows(FcliSimpleException.class, ()->extract(format, target, entry));
                assertFalse(Files.exists(parent.resolve("evil")));
            }
        }
    }

    @Test
    @DisplayName("Absolute entries are rejected")
    void testAbsoluteEntryRejected() throws Exception {
        for ( var format : Format.values() ) {
            var target = Files.createDirectories(tempDir.resolve("target-"+format));
            var absoluteEntry = tempDir.resolve("abs-evil-"+format).toAbsolutePath().toString();
            assertThrows(FcliSimpleException.class, ()->extract(format, target, absoluteEntry));
            assertFalse(Files.exists(tempDir.resolve("abs-evil-"+format)));
        }
    }

    @Test
    @DisplayName("Benign entries containing dot segments are extracted within the target directory")
    void testBenignEntryWithDotSegments() throws Exception {
        for ( var format : Format.values() ) {
            var target = Files.createDirectories(tempDir.resolve("target-"+format));
            extract(format, target, "a/./b/../c.txt");
            assertEquals("content", Files.readString(target.resolve("a/c.txt")));
        }
    }

    @Test
    @DisplayName("A relative target directory is supported")
    void testRelativeTargetDir() throws Exception {
        var relativeTarget = Path.of("fcli-extract-test-"+UUID.randomUUID());
        try {
            for ( var format : Format.values() ) {
                format.extractor.accept(createArchive(format, "dir/ok.txt"), relativeTarget);
            }
            assertTrue(Files.exists(relativeTarget.resolve("dir/ok.txt")));
            assertThrows(FcliSimpleException.class, ()->extract(Format.ZIP, relativeTarget, "../evil"));
            assertFalse(Files.exists(relativeTarget.resolveSibling("evil")));
        } finally {
            FileUtils.deleteRecursive(relativeTarget);
        }
    }

    @Test
    @DisplayName("Source path rewriters returning illegal paths are rejected")
    void testRewriterIllegalPathRejected() throws Exception {
        var target = Files.createDirectories(tempDir.resolve("target"));
        var zip = createArchive(Format.ZIP, "x.txt");
        var tgz = createArchive(Format.TAR_GZ, "x.txt");
        assertThrows(FcliSimpleException.class, ()->FileUtils.extractZip(zip, target, p->Path.of("../x")));
        assertThrows(FcliSimpleException.class, ()->FileUtils.extractTarGZ(tgz, target, p->Path.of("../x")));
        assertFalse(Files.exists(tempDir.resolve("x")));
        FileUtils.extractZip(zip, target, p->Path.of("rewritten", p.toString()));
        assertTrue(Files.exists(target.resolve("rewritten/x.txt")));
    }

    @Test
    @DisplayName("Entries are not written through a pre-existing symlinked directory inside the target")
    void testSymlinkedDirectoryInTarget() throws Exception {
        for ( var format : Format.values() ) {
            var target = Files.createDirectories(tempDir.resolve("target-"+format));
            var outside = Files.createDirectories(tempDir.resolve("outside-"+format));
            createSymbolicLink(target.resolve("a"), outside);
            for ( var entry : new String[] {"a/evil.txt", "a/sub/evil.txt", "a/"} ) {
                assertThrows(FcliSimpleException.class, ()->extract(format, target, entry));
            }
            try ( Stream<Path> list = Files.list(outside) ) {
                assertEquals(0, list.count());
            }
        }
    }

    @Test
    @DisplayName("A symlink as final path component is replaced and not followed")
    void testSymlinkAsFinalComponent() throws Exception {
        for ( var format : Format.values() ) {
            var target = Files.createDirectories(tempDir.resolve("target-"+format));
            var outsideFile = Files.writeString(tempDir.resolve("outside-"+format+".txt"), "original");
            createSymbolicLink(target.resolve("evil.txt"), outsideFile);
            extract(format, target, "evil.txt");
            assertEquals("original", Files.readString(outsideFile));
            assertFalse(Files.isSymbolicLink(target.resolve("evil.txt")));
            assertEquals("content", Files.readString(target.resolve("evil.txt")));
        }
    }

    @Test
    @DisplayName("A symlinked target directory is supported")
    void testSymlinkedTargetDir() throws Exception {
        for ( var format : Format.values() ) {
            var realTarget = Files.createDirectories(tempDir.resolve("real-"+format));
            var linkedTarget = tempDir.resolve("link-"+format);
            createSymbolicLink(linkedTarget, realTarget);
            extract(format, linkedTarget, "dir/ok.txt");
            assertEquals("content", Files.readString(realTarget.resolve("dir/ok.txt")));
        }
    }

    @Test
    @DisplayName("Entries are not written through a pre-existing Windows junction inside the target")
    void testJunctionInTarget() throws Exception {
        for ( var format : Format.values() ) {
            var target = Files.createDirectories(tempDir.resolve("target-"+format));
            var outside = Files.createDirectories(tempDir.resolve("outside-"+format));
            createJunction(target.resolve("a"), outside);
            for ( var entry : new String[] {"a/evil.txt", "a/sub/evil.txt"} ) {
                assertThrows(FcliSimpleException.class, ()->extract(format, target, entry));
            }
            try ( Stream<Path> list = Files.list(outside) ) {
                assertEquals(0, list.count());
            }
        }
    }

    @Test
    @DisplayName("A Windows junction as target directory is supported")
    void testJunctionTargetDir() throws Exception {
        for ( var format : Format.values() ) {
            var realTarget = Files.createDirectories(tempDir.resolve("real-"+format));
            var junctionTarget = tempDir.resolve("junction-"+format);
            createJunction(junctionTarget, realTarget);
            extract(format, junctionTarget, "dir/ok.txt");
            assertEquals("content", Files.readString(realTarget.resolve("dir/ok.txt")));
        }
    }

    private void extract(Format format, Path target, String entryName) throws IOException {
        format.extractor.accept(createArchive(format, entryName), target);
    }

    // Junctions can be created without the privileges that Windows requires for symbolic links
    private static void createJunction(Path link, Path linkTarget) throws IOException, InterruptedException {
        Assumptions.assumeTrue(System.getProperty("os.name").toLowerCase().startsWith("windows"), "Junctions are Windows-only");
        var process = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), linkTarget.toString())
                .redirectErrorStream(true).start();
        process.getInputStream().transferTo(OutputStream.nullOutputStream());
        Assumptions.assumeTrue(process.waitFor()==0 && Files.isDirectory(link), "Unable to create junction");
    }

    private static void createSymbolicLink(Path link, Path linkTarget) throws IOException {
        try {
            Files.createSymbolicLink(link, linkTarget);
        } catch ( UnsupportedOperationException | IOException | SecurityException e ) {
            Assumptions.assumeTrue(false, "Symbolic links not supported: "+e);
        }
    }

    private File createArchive(Format format, String entryName) throws IOException {
        var file = Files.createTempFile(tempDir, "archive", format.extension);
        try ( var out = Files.newOutputStream(file) ) {
            if ( format==Format.ZIP ) {
                writeZip(out, entryName);
            } else {
                writeTarGZ(out, entryName);
            }
        }
        return file.toFile();
    }

    private static void writeZip(OutputStream out, String entryName) throws IOException {
        try ( var zos = new ZipOutputStream(out) ) {
            zos.putNextEntry(new ZipEntry(entryName));
            if ( !entryName.endsWith("/") ) { zos.write("content".getBytes(StandardCharsets.UTF_8)); }
            zos.closeEntry();
        }
    }

    private static void writeTarGZ(OutputStream out, String entryName) throws IOException {
        // Preserve absolute paths, so the archive contains entry names exactly as given
        try ( var tar = new TarArchiveOutputStream(new GZIPOutputStream(out)) ) {
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            var entry = new TarArchiveEntry(entryName, true);
            var content = "content".getBytes(StandardCharsets.UTF_8);
            if ( !entry.isDirectory() ) { entry.setSize(content.length); }
            tar.putArchiveEntry(entry);
            if ( !entry.isDirectory() ) { tar.write(content); }
            tar.closeArchiveEntry();
        }
    }
}
