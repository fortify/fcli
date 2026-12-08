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
package com.fortify.cli.aviator.audit.processor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.fortify.cli.aviator.audit.model.AuditResponse;
import com.fortify.cli.aviator.audit.model.AuditResult;
import com.fortify.cli.aviator.audit.model.Autoremediation;
import com.fortify.cli.aviator.audit.model.Change;
import com.fortify.cli.aviator.config.TagMappingConfig;
import com.fortify.cli.aviator.util.Constants;
import com.fortify.cli.common.fpr.model.FPRInfo;
import com.fortify.cli.common.fpr.util.FprHandle;

/**
 * Verifies that {@link AuditProcessor#updateAndSaveAuditAndRemediationsXml} prunes
 * {@code audit.xml} Issue entries that Aviator did not modify, so SSC upload isolation
 * preserves concurrent tag edits on Non-SAST / non-audited SAST findings.
 */
class AuditProcessorAuditIsolationTest {
    @ParameterizedTest
    @CsvSource({"rs,RUST,//", "custom,RUST,//", "sh,BASH,#"})
    void generationLeavesTextUnchangedWithoutConfiguredExtensionSyntax(String extension, String language, String symbol) throws Exception {
        String file = "example." + extension;
        String closing = "<!--".equals(symbol) ? " -->" : "";
        String literal = "let message = r#\"first " + symbol + " L12" + closing + "\nsecond\"#;";
        String originalSource = literal.replace("\n", "\r\n");
        createTestFprWithSource(multiIssueAuditXml("instance-A"), file, originalSource);
        var metadata = new com.fortify.cli.common.fpr.model.FVDLMetadata();
        metadata.registerSourceFileType(file, language);
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        // Neither one nor two marker-shaped literal suffixes acquire cleanup semantics.
        for (String proposed : List.of(literal, literal.replace(" L12" + closing, " L12" + closing + " " + symbol + " L1" + closing))) {
            for (int repeat = 0; repeat < 2; repeat++) {
                processor.updateAndSaveAuditAndRemediationsXml(Map.of("instance-A",
                    fixResponse("instance-A", file, 1, 2, proposed, List.of())), createTagMappingConfig(),
                    Map.of("instance-A", "SQL Injection"), new FPRInfo(fprHandle), metadata);
                assertEquals(0, processor.getLastRemediationGenerationMetric().skippedRemediations());
                assertEquals(proposed, readRemediationEntries().get("instance-A")
                    .getElementsByTagNameNS(REMEDIATIONS_NS, "NewCode").item(0).getTextContent());
                assertEquals(originalSource, Files.readString(fprHandle.getPath("/src-archive/" + file)));
            }
        }
    }

    @Test
    void rustGenerationWithoutMarkerShapedSuffixPreservesLiteral() throws Exception {
        String literal = "let message = r#\"first // L12 second\"#;";
        createTestFprWithSource(multiIssueAuditXml("instance-A"), "example.rs", "TARGET\n");
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        processor.updateAndSaveAuditAndRemediationsXml(Map.of("instance-A",
            fixResponse("instance-A", "example.rs", 1, 1, literal, List.of())), createTagMappingConfig(),
            Map.of("instance-A", "SQL Injection"), new FPRInfo(fprHandle));
        assertEquals(0, processor.getLastRemediationGenerationMetric().skippedRemediations());
        assertEquals(literal, readRemediationEntries().get("instance-A")
            .getElementsByTagNameNS(REMEDIATIONS_NS, "NewCode").item(0).getTextContent());
    }

    @ParameterizedTest
    @CsvSource({"custom,XML,'value <!-- L2 -->','value <!-- L2 -->'",
        "template,CLOUDFORMATION,'value // L2',value", "cob,COBOL,'value * L2',value",
        "cpp,SECONDARY,'value // L2',value", "java,PYTHON,'value # L2','value # L2'",
        "rs,JAVA,'value // L2','value // L2'", "cpy,COBOL,'value * L2',value",
        "svg,XML,'value <!-- L2 -->',value", "tf,HCL,'value # L2',value",
        "hcl,HCL,'value # L2',value", "sol,SOLIDITY,'value // L2',value"})
    void generatedRemediationCleanupUsesConfiguredExtensionSyntax(String extension, String language, String newCode, String expected) throws Exception {
        String file = "example." + extension;
        createTestFprWithSource(multiIssueAuditXml("instance-A"), file, "before\nTARGET\nafter\n");
        var metadata = new com.fortify.cli.common.fpr.model.FVDLMetadata();
        metadata.registerSourceFileType(file, language);
        metadata.registerSourceFileType("other/" + file, "PYTHON");
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        processor.updateAndSaveAuditAndRemediationsXml(Map.of("instance-A",
            fixResponse("instance-A", file, 2, 2, newCode, List.of())), createTagMappingConfig(),
            Map.of("instance-A", "SQL Injection"), new FPRInfo(fprHandle), metadata);
        Element entry = readRemediationEntries().get("instance-A");
        assertEquals(expected, entry.getElementsByTagNameNS(REMEDIATIONS_NS, "NewCode").item(0).getTextContent());
    }
    private static final String AUDIT_NS = "xmlns://www.fortify.com/schema/audit";

    private Path tempFprFile;
    private FprHandle fprHandle;

    @AfterEach
    void tearDown() throws Exception {
        if (fprHandle != null) {
            fprHandle.close();
        }
        if (tempFprFile != null) {
            Files.deleteIfExists(tempFprFile);
        }
    }

    @Test
    void testPrunesUntouchedIssuesAndKeepsAuditedIssueState() throws Exception {
        createTestFpr(multiIssueAuditXml("instance-A", "instance-B", "instance-C"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                Map.of("instance-A", successResponse("instance-A")),
                createTagMappingConfig(),
                Map.of("instance-A", "Cross-Site Scripting"),
                new FPRInfo(fprHandle));

        Set<String> retainedIds = readIssueInstanceIds();
        assertEquals(Set.of("instance-A"), retainedIds);

        Element audited = readIssueElement("instance-A");
        assertEquals("1", audited.getAttribute("revision"));
        assertTrue(readTagValues(audited).contains(Constants.PROCESSED_BY_AVIATOR));
        assertTrue(readTagValues(audited).contains(Constants.NOT_AN_ISSUE)
                || readTagValues(audited).contains(Constants.AVIATOR_NOT_AN_ISSUE));
        assertTrue(readComments(audited).stream().anyMatch(c -> c.contains("Reviewed by Aviator")));
        assertTrue(hasTagHistory(audited));
    }

    @Test
    void testCoveredIssueWhoseFixIsNotWrittenIsNotWrittenToRemediationsXml() throws Exception {
        createTestFpr(multiIssueAuditXml("instance-B"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                Map.of("instance-B", coveredResponse("instance-B", List.of("instance-A"))),
                createTagMappingConfig(),
                Map.of("instance-B", "SQL Injection"),
                new FPRInfo(fprHandle));

        // instance-A has no entry of its own, so the covered issue would reference nothing and is not written.
        // There is no earlier remediations.xml to replace, so none is written.
        assertTrue(!Files.exists(fprHandle.getPath("/remediations.xml")));
    }

    @Test
    void testFlippingExploitableToNotAnIssueRemovesTheIssuesOldAdviceFromTheUpload() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A"), "Example.java", "line1\nline2\nline3\nline4\n");
        saveWithFreshProcessor(Map.of("instance-A", exploitableFixResponse("instance-A", 2, "A-CODE")));
        assertEquals(Set.of("instance-A"), readRemediationEntries().keySet(), "the first run leaves advice in the FPR");

        // A later run starts from an FPR that already carries that advice and flips the verdict without new advice.
        reopenFpr();
        saveWithFreshProcessor(Map.of("instance-A", successResponse("instance-A")));

        assertEquals(Set.of(), readRemediationEntries().keySet());
        assertRemediationsFileIsSchemaValid();
    }

    @Test
    void testRemediationsXmlHoldsOnlyTheAdviceFromTheCurrentRun() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A", "instance-B"), "Example.java",
                "line1\nline2\nline3\nline4\n");
        saveWithFreshProcessor(Map.of("instance-A", exploitableFixResponse("instance-A", 2, "A-CODE")));
        assertEquals(Set.of("instance-A"), readRemediationEntries().keySet());

        reopenFpr();
        saveWithFreshProcessor(Map.of("instance-B", exploitableFixResponse("instance-B", 3, "B-CODE")));

        assertEquals(Set.of("instance-B"), readRemediationEntries().keySet());
        assertRemediationsFileIsSchemaValid();
    }

    @Test
    void testRunThatOnlyRecordsBaselinesDoesNotCarryOverOldAdvice() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A"), "Example.java", "line1\nline2\nline3\nline4\n");
        saveWithFreshProcessor(Map.of("instance-A", exploitableFixResponse("instance-A", 2, "A-CODE")));
        assertEquals(Set.of("instance-A"), readRemediationEntries().keySet());

        reopenFpr();
        saveWithFreshProcessor(Map.of());

        assertEquals(Set.of(), readRemediationEntries().keySet());
        assertRemediationsFileIsSchemaValid();
    }

    @Test
    void testSupersededAndCoveredIssuesAreWrittenAsReferencesToTheSupersedingFix() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A", "instance-D", "instance-C"),
                "Example.java", "line1\nline2\nline3\nline4\n");
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("instance-D", fixResponse("instance-D", 2, 2, "D-CODE", List.of()));
        responses.put("instance-A", fixResponse("instance-A", 1, 3, "A-CODE", List.of("instance-D")));
        responses.put("instance-C", coveredResponse("instance-C", List.of("instance-D")));

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                responses,
                createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection", "instance-D", "SQL Injection", "instance-C", "SQL Injection"),
                new FPRInfo(fprHandle));

        Map<String, Element> entries = readRemediationEntries();
        assertEquals(Set.of("instance-A", "instance-D", "instance-C"), entries.keySet());

        Element fix = entries.get("instance-A");
        assertEquals(1, fix.getElementsByTagNameNS(REMEDIATIONS_NS, "FileChanges").getLength());
        assertEquals(List.of("instance-D"), referencedIds(fix, "SupersedesPriorFix"));
        assertEquals(List.of(), referencedIds(fix, "CoveredByPriorFix"));

        // The superseded issue keeps no fix of its own, only a reference to the superseding fix.
        Element superseded = entries.get("instance-D");
        assertEquals(0, superseded.getElementsByTagNameNS(REMEDIATIONS_NS, "FileChanges").getLength());
        assertEquals(List.of("instance-A"), referencedIds(superseded, "CoveredByPriorFix"));

        // A reference to a superseded issue is redirected to the fix that superseded it.
        Element covered = entries.get("instance-C");
        assertEquals(0, covered.getElementsByTagNameNS(REMEDIATIONS_NS, "FileChanges").getLength());
        assertEquals(List.of("instance-A"), referencedIds(covered, "CoveredByPriorFix"));
    }

    @Test
    void testSupersededIssueIsResolvedToTheWidestFixInAChain() {
        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("D", fixResponse("D", 2, 2, "d", List.of()));
        responses.put("A", fixResponse("A", 1, 3, "a", List.of("D")));
        responses.put("E", fixResponse("E", 1, 5, "e", List.of("A")));
        Map<String, String> timestamps = Map.of("D", "t", "A", "t", "E", "t");

        Map<String, String> direct = SupersedeGraph.resolveDirectSupersededBy(responses, timestamps::containsKey);

        assertEquals(Map.of("D", "A", "A", "E"), direct);
        assertEquals("E", SupersedeGraph.writtenFixFrom("D", direct, Set.of("E")));
    }

    @Test
    void testSupersedeCyclesAndUnknownIssuesAreIgnored() {
        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("A", fixResponse("A", 1, 3, "a", List.of("B", "MISSING")));
        responses.put("B", fixResponse("B", 1, 3, "b", List.of("A")));
        Map<String, String> timestamps = Map.of("A", "t", "B", "t");

        assertEquals(Map.of(), SupersedeGraph.resolveDirectSupersededBy(responses, timestamps::containsKey));
    }

    @Test
    void testCoveredNoteNamesTheFixThatSupersededTheCoveringFix() {
        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("A", fixResponse("A", 1, 3, "a", List.of()));
        responses.put("B", fixResponse("B", 1, 3, "b", List.of("A")));
        responses.put("C", coveredResponse("C", List.of("A")));
        responses.get("C").getAuditResult().setComment("Text. Note: No separate automated remediation was generated "
                + "for this finding because it is already addressed by the fix for issue A.");
        responses.put("E", coveredResponse("E", List.of("A", "B")));
        responses.get("E").getAuditResult().setComment("Note: It is already addressed by the fixes for issues A, B.");
        responses.put("F", coveredResponse("F", List.of("X")));
        responses.get("F").getAuditResult().setComment("Note: It is already addressed by the fix for issue X.");

        Map<String, AuditResponse> resolved = PriorFixNotes.withResolvedPriorFixNotes(responses, Set.of("B"));

        assertEquals("Text. Note: No separate automated remediation was generated for this finding because it is "
                + "already addressed by the fix for issue B.", resolved.get("C").getAuditResult().getComment());
        assertEquals("Note: It is already addressed by the fix for issue B.", resolved.get("E").getAuditResult().getComment());
        assertEquals("Note: It is already addressed by the fix for issue X.", resolved.get("F").getAuditResult().getComment());
    }

    @Test
    void testSupersedeNoteListsEveryAbsorbedIssueIncludingChains() {
        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("D", fixResponse("D", 2, 2, "d", List.of()));
        responses.put("A", fixResponse("A", 1, 3, "a", List.of("D")));
        responses.put("E", fixResponse("E", 1, 5, "e", List.of("A")));
        responses.get("E").getAuditResult().setComment("Note: The automated remediation for this finding also contains "
                + "the fix for issue A, which falls within the lines it changes.");

        Map<String, AuditResponse> resolved = PriorFixNotes.withResolvedPriorFixNotes(responses, Set.of("E"));

        assertEquals("Note: The automated remediation for this finding also contains the fixes for issues A, D, "
                + "which falls within the lines it changes.", resolved.get("E").getAuditResult().getComment());
    }

    @Test
    void testNotesAreLeftAloneWhenNothingWasSuperseded() {
        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("A", fixResponse("A", 1, 3, "a", List.of()));
        responses.put("C", coveredResponse("C", List.of("A")));
        responses.get("C").getAuditResult().setComment("Note: It is already addressed by the fix for issue A.");

        Map<String, AuditResponse> resolved = PriorFixNotes.withResolvedPriorFixNotes(responses, Set.of("A"));

        assertEquals("Note: It is already addressed by the fix for issue A.", resolved.get("C").getAuditResult().getComment());
    }

    @Test
    void testNarrowerFixIsKeptWhenTheWiderFixCannotBeWritten() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A", "instance-D", "instance-C"),
                "Example.java", "line1\nline2\nline3\nline4\n");
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("instance-D", fixResponse("instance-D", 2, 2, "D-CODE", List.of()));
        // The wider fix is for a file that is not in the source archive, so it cannot be written.
        responses.put("instance-A", fixResponse("instance-A", "Missing.java", 1, 3, "A-CODE", List.of("instance-D")));
        responses.put("instance-C", coveredResponse("instance-C", List.of("instance-D")));

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                responses,
                createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection", "instance-D", "SQL Injection", "instance-C", "SQL Injection"),
                new FPRInfo(fprHandle));

        Map<String, Element> entries = readRemediationEntries();
        assertEquals(Set.of("instance-D", "instance-C"), entries.keySet());
        Element narrower = entries.get("instance-D");
        assertEquals(1, narrower.getElementsByTagNameNS(REMEDIATIONS_NS, "FileChanges").getLength());
        assertEquals(List.of(), referencedIds(narrower, "CoveredByPriorFix"));
        assertEquals(List.of(), referencedIds(narrower, "SupersedesPriorFix"));
        assertEquals(List.of("instance-D"), referencedIds(entries.get("instance-C"), "CoveredByPriorFix"));
    }

    @Test
    void testSupersededChainFallsBackToTheNearestWrittenFix() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A", "instance-D", "instance-E"),
                "Example.java", "line1\nline2\nline3\nline4\n");
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("instance-D", fixResponse("instance-D", 2, 2, "D-CODE", List.of()));
        responses.put("instance-A", fixResponse("instance-A", 1, 3, "A-CODE", List.of("instance-D")));
        // The widest fix cannot be written, so A stays a fix and D references A instead of E.
        responses.put("instance-E", fixResponse("instance-E", "Missing.java", 1, 4, "E-CODE", List.of("instance-A")));

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                responses,
                createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection", "instance-D", "SQL Injection", "instance-E", "SQL Injection"),
                new FPRInfo(fprHandle));

        Map<String, Element> entries = readRemediationEntries();
        assertEquals(Set.of("instance-A", "instance-D"), entries.keySet());
        Element fix = entries.get("instance-A");
        assertEquals(1, fix.getElementsByTagNameNS(REMEDIATIONS_NS, "FileChanges").getLength());
        assertEquals(List.of("instance-D"), referencedIds(fix, "SupersedesPriorFix"));
        Element narrower = entries.get("instance-D");
        assertEquals(0, narrower.getElementsByTagNameNS(REMEDIATIONS_NS, "FileChanges").getLength());
        assertEquals(List.of("instance-A"), referencedIds(narrower, "CoveredByPriorFix"));
    }

    @Test
    void testNotesFollowTheFixesThatWereActuallyWritten() {
        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("D", fixResponse("D", 2, 2, "d", List.of()));
        responses.put("A", fixResponse("A", 1, 3, "a", List.of("D")));
        responses.get("A").getAuditResult().setComment("Fix.\n\nNote: The automated remediation for this finding also "
                + "contains the fix for issue D, which falls within the lines it changes.");
        responses.put("C", coveredResponse("C", List.of("D")));
        responses.get("C").getAuditResult().setComment("Note: It is already addressed by the fix for issue D.");

        // A could not be written, so D keeps its own fix: C stays covered by D and A claims nothing.
        Map<String, AuditResponse> resolved = PriorFixNotes.withResolvedPriorFixNotes(responses, Set.of("D"));

        assertEquals("Note: It is already addressed by the fix for issue D.", resolved.get("C").getAuditResult().getComment());
        assertEquals("Fix.", resolved.get("A").getAuditResult().getComment());
    }

    @Test
    void testNotesAreNotRewrittenWhenNothingWasSuperseded() {
        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("C", coveredResponse("C", List.of("A")));
        responses.get("C").getAuditResult().setComment("Note: It is already addressed by the fix for issue A.");

        Map<String, AuditResponse> resolved = PriorFixNotes.withResolvedPriorFixNotes(responses, null);

        assertEquals("Note: It is already addressed by the fix for issue A.", resolved.get("C").getAuditResult().getComment());
    }

    @Test
    void testAuditCommentsNameTheFixThatIsWrittenWhenTheWiderFixCannotBeWritten() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A", "instance-D", "instance-C"),
                "Example.java", "line1\nline2\nline3\nline4\n");
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("instance-D", fixResponse("instance-D", 2, 2, "D-CODE", List.of()));
        // The wider fix contains the narrower one but has a character XML does not allow, so it cannot be written.
        responses.put("instance-A", fixResponse("instance-A", 1, 3, "A-CODE", List.of("instance-D")));
        responses.get("instance-A").getAuditResult().setComment("Wider fix.\n\nNote: The automated remediation for this "
                + "finding also contains the fix for issue instance-D, which falls within the lines it changes.");
        responses.put("instance-C", coveredResponse("instance-C", List.of("instance-D")));
        responses.get("instance-C").getAuditResult().setComment("Covered.\n\nNote: No separate automated remediation was "
                + "generated for this finding because it is already addressed by the fix for issue instance-D.");

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                responses,
                createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection", "instance-D", "SQL Injection", "instance-C", "SQL Injection"),
                new FPRInfo(fprHandle));

        // remediations.xml has the narrower fix and the issue it covers, and no entry for the wider fix.
        assertEquals(Set.of("instance-D", "instance-C"), readRemediationEntries().keySet());
        // The covered note must keep naming instance-D (it was not redirected to the unwritten instance-A) and the
        // unwritten wider fix must not claim to contain it.
        assertTrue(readComments(readIssueElement("instance-C")).stream()
                .anyMatch(c -> c.contains("fix for issue instance-D.")));
        assertTrue(readComments(readIssueElement("instance-A")).stream().noneMatch(c -> c.contains("also contains")));
    }

    @Test
    void testIssueClaimedByTwoFixesGoesToTheWidestRegardlessOfIterationOrder() {
        Map<String, AuditResponse> narrowFirst = new LinkedHashMap<>();
        narrowFirst.put("X", fixResponse("X", 4, 4, "x", List.of()));
        narrowFirst.put("A-narrow", fixResponse("A-narrow", 3, 5, "n", List.of("X")));
        narrowFirst.put("B-wide", fixResponse("B-wide", 1, 9, "w", List.of("X")));
        Map<String, AuditResponse> wideFirst = new LinkedHashMap<>();
        wideFirst.put("B-wide", narrowFirst.get("B-wide"));
        wideFirst.put("A-narrow", narrowFirst.get("A-narrow"));
        wideFirst.put("X", narrowFirst.get("X"));

        assertEquals(Map.of("X", "B-wide"), SupersedeGraph.resolveDirectSupersededBy(narrowFirst, id -> true));
        assertEquals(Map.of("X", "B-wide"), SupersedeGraph.resolveDirectSupersededBy(wideFirst, id -> true));
    }

    @Test
    void testIssueClaimedByEquallyWideFixesGoesToTheSmallestId() {
        Map<String, AuditResponse> first = new LinkedHashMap<>();
        first.put("X", fixResponse("X", 4, 4, "x", List.of()));
        first.put("F2", fixResponse("F2", 1, 9, "b", List.of("X")));
        first.put("F1", fixResponse("F1", 1, 9, "a", List.of("X")));
        Map<String, AuditResponse> second = new LinkedHashMap<>();
        second.put("F1", first.get("F1"));
        second.put("X", first.get("X"));
        second.put("F2", first.get("F2"));

        assertEquals(Map.of("X", "F1"), SupersedeGraph.resolveDirectSupersededBy(first, id -> true));
        assertEquals(Map.of("X", "F1"), SupersedeGraph.resolveDirectSupersededBy(second, id -> true));
    }

    @Test
    void testServerNoteWordingIsPinned() {
        // The exact sentences the aviator server appends (PriorFixSkipSupport and PriorFixSupersedeSupport). If the server
        // changes them, the audit comment rewrite stops working, so this test must be updated together with the server.
        String serverCoveredNote = "Note: No separate automated remediation was generated for this finding because it is "
                + "already addressed by the fixes for issues D, X.";
        String serverSupersedeNote = "Note: The automated remediation for this finding also contains the fix for issue D, "
                + "which falls within the lines it changes.";

        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("D", fixResponse("D", 2, 2, "d", List.of()));
        responses.put("A", fixResponse("A", 1, 3, "a", List.of("D")));
        responses.get("A").getAuditResult().setComment("Wider fix.\n\n" + serverSupersedeNote);
        responses.put("C", coveredResponse("C", List.of("D", "X")));
        responses.get("C").getAuditResult().setComment("Covered.\n\n" + serverCoveredNote);
        responses.put("X", fixResponse("X", 20, 21, "x", List.of()));

        Map<String, AuditResponse> resolved = PriorFixNotes.withResolvedPriorFixNotes(responses, Set.of("A", "X"));

        assertEquals("Covered.\n\nNote: No separate automated remediation was generated for this finding because it is "
                + "already addressed by the fixes for issues A, X.", resolved.get("C").getAuditResult().getComment());
        assertEquals("Wider fix.\n\nNote: The automated remediation for this finding also contains the fix for issue D, "
                + "which falls within the lines it changes.", resolved.get("A").getAuditResult().getComment());
    }

    @Test
    void testResolvingNotesDoesNotModifyTheCallersResponses() {
        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("D", fixResponse("D", 2, 2, "d", List.of()));
        responses.put("A", fixResponse("A", 1, 3, "a", List.of("D")));
        responses.put("C", coveredResponse("C", List.of("D")));
        responses.get("C").getAuditResult().setComment("Note: It is already addressed by the fix for issue D.");

        Map<String, AuditResponse> resolved = PriorFixNotes.withResolvedPriorFixNotes(responses, Set.of("A"));

        assertEquals("Note: It is already addressed by the fix for issue A.", resolved.get("C").getAuditResult().getComment());
        assertEquals("Note: It is already addressed by the fix for issue D.", responses.get("C").getAuditResult().getComment());
    }

    @Test
    void testCommentWithoutARecognizableNoteIsLeftUnchanged() {
        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("D", fixResponse("D", 2, 2, "d", List.of()));
        responses.put("A", fixResponse("A", 1, 3, "a", List.of("D")));
        responses.put("C", coveredResponse("C", List.of("D")));
        responses.get("C").getAuditResult().setComment("Reworded: this is covered by the fix for D.");

        Map<String, AuditResponse> resolved = PriorFixNotes.withResolvedPriorFixNotes(responses, Set.of("A"));

        assertEquals("Reworded: this is covered by the fix for D.", resolved.get("C").getAuditResult().getComment());
    }

    private static final String REMEDIATIONS_NS = "xmlns://www.fortify.com/schema/remediations";

    private static String linesWithControlCharacterOnLineTwo() {
        StringBuilder source = new StringBuilder();
        for (int line = 1; line <= 12; line++) {
            source.append(line == 2 ? "li\u0018ne" + line : "line" + line).append('\n');
        }
        return source.toString();
    }

    @Test
    void testFixWhoseSourceCodeContainsAControlCharacterIsSkippedAndTheFileStaysParseable() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A", "instance-B"), "Example.java",
                linesWithControlCharacterOnLineTwo());
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("instance-A", fixResponse("instance-A", 2, 2, "A-CODE", List.of()));
        responses.put("instance-B", fixResponse("instance-B", 12, 12, "B-CODE", List.of()));

        auditProcessor.updateAndSaveAuditAndRemediationsXml(responses, createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection", "instance-B", "SQL Injection"), new FPRInfo(fprHandle));

        // reading it parses the saved file, so a character reference XML does not allow would fail here
        Map<String, Element> entries = readRemediationEntries();
        assertEquals(Set.of("instance-B"), entries.keySet());
        assertEquals(1, auditProcessor.getLastRemediationGenerationMetric().skippedRemediations());
        assertEquals(Map.of("Contains a character that is not allowed in XML", 1),
                auditProcessor.getLastRemediationGenerationMetric().skippedByReason());
    }

    @Test
    void testFixWhoseNewCodeContainsAControlCharacterIsSkipped() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A", "instance-B"), "Example.java",
                "line1\nline2\nline3\nline4\n");
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Map<String, AuditResponse> responses = new LinkedHashMap<>();
        responses.put("instance-A", fixResponse("instance-A", 1, 1, "bad\u0018code", List.of()));
        responses.put("instance-B", fixResponse("instance-B", 3, 3, "B-CODE", List.of()));

        auditProcessor.updateAndSaveAuditAndRemediationsXml(responses, createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection", "instance-B", "SQL Injection"), new FPRInfo(fprHandle));

        assertEquals(Set.of("instance-B"), readRemediationEntries().keySet());
        assertEquals(1, auditProcessor.getLastRemediationGenerationMetric().skippedRemediations());
    }

    @Test
    void testAFixWithSeveralChangesIsSkippedEntirelyWhenOneChangeContainsAControlCharacter() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A"), "Example.java", linesWithControlCharacterOnLineTwo());
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        AuditResponse response = AuditResponse.builder()
                .issueId("instance-A")
                .status("SUCCESS")
                .tier("GOLD")
                .auditResult(AuditResult.builder()
                        .tagValue(Constants.NOT_AN_ISSUE)
                        .comment("Fix for instance-A")
                        .autoremediation(Autoremediation.builder()
                                .changes(List.of(
                                        Change.builder().file("Example.java").fromLine("12").toLine("12").replaceWith("A-CODE").build(),
                                        Change.builder().file("Example.java").fromLine("2").toLine("2").replaceWith("A-CODE-2").build()))
                                .supersededIssueIds(List.of())
                                .build())
                        .build())
                .build();

        auditProcessor.updateAndSaveAuditAndRemediationsXml(new LinkedHashMap<>(Map.of("instance-A", response)),
                createTagMappingConfig(), Map.of("instance-A", "SQL Injection"), new FPRInfo(fprHandle));

        // no half of the fix is written
        assertEquals(1, auditProcessor.getLastRemediationGenerationMetric().skippedRemediations());
        assertTrue(!Files.exists(fprHandle.getPath("/remediations.xml")));
    }

    @Test
    void testControlCharactersInAnAuditCommentAreLeftOutAndBothFilesStayParseable() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A"), "Example.java", "line1\nline2\nline3\n");
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        AuditResponse response = fixResponse("instance-A", 2, 2, "A-CODE", List.of());
        response.getAuditResult().setComment("bad\u0018 comment");

        auditProcessor.updateAndSaveAuditAndRemediationsXml(new LinkedHashMap<>(Map.of("instance-A", response)),
                createTagMappingConfig(), Map.of("instance-A", "SQL Injection"), new FPRInfo(fprHandle));

        Element entry = readRemediationEntries().get("instance-A");
        assertEquals("bad comment", entry.getElementsByTagNameNS(REMEDIATIONS_NS, "AuditComment").item(0).getTextContent());
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        try (var auditStream = Files.newInputStream(fprHandle.getPath("/audit.xml"))) {
            factory.newDocumentBuilder().parse(auditStream);
        }
    }

    private static AuditResponse coveredResponse(String issueId, List<String> coveredBy) {
        return AuditResponse.builder()
                .issueId(issueId)
                .status("SUCCESS")
                .tier("GOLD")
                .auditResult(AuditResult.builder()
                        .tagValue(Constants.NOT_AN_ISSUE)
                        .comment("Covered by the fix for " + coveredBy)
                        .autoremediation(Autoremediation.builder()
                                .skipReason("Covered by prior fix")
                                .coveredByIssueIds(coveredBy)
                                .build())
                        .build())
                .build();
    }

    private static AuditResponse fixResponse(String issueId, int from, int to, String newCode, List<String> supersedes) {
        return fixResponse(issueId, "Example.java", from, to, newCode, supersedes);
    }

    private static AuditResponse fixResponse(String issueId, String file, int from, int to, String newCode,
            List<String> supersedes) {
        return AuditResponse.builder()
                .issueId(issueId)
                .status("SUCCESS")
                .tier("GOLD")
                .auditResult(AuditResult.builder()
                        .tagValue(Constants.NOT_AN_ISSUE)
                        .comment("Fix for " + issueId)
                        .autoremediation(Autoremediation.builder()
                                .changes(List.of(Change.builder()
                                        .file(file)
                                        .fromLine(String.valueOf(from))
                                        .toLine(String.valueOf(to))
                                        .replaceWith(newCode)
                                        .build()))
                                .supersededIssueIds(supersedes)
                                .build())
                        .build())
                .build();
    }

    private void saveWithFreshProcessor(Map<String, AuditResponse> responses) throws Exception {
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();
        Map<String, String> categories = new HashMap<>();
        responses.keySet().forEach(id -> categories.put(id, "SQL Injection"));
        auditProcessor.updateAndSaveAuditAndRemediationsXml(responses, createTagMappingConfig(), categories,
                new FPRInfo(fprHandle));
    }

    /** Closes and reopens the FPR so the next save starts from what the previous save wrote to disk. */
    private void reopenFpr() throws Exception {
        fprHandle.close();
        fprHandle = new FprHandle(tempFprFile);
    }

    private static AuditResponse exploitableFixResponse(String issueId, int line, String newCode) {
        return AuditResponse.builder()
                .issueId(issueId)
                .status("SUCCESS")
                .tier("GOLD")
                .auditResult(AuditResult.builder()
                        .tagValue(Constants.EXPLOITABLE)
                        .comment("Fix for " + issueId)
                        .autoremediation(Autoremediation.builder()
                                .changes(List.of(Change.builder()
                                        .file("Example.java")
                                        .fromLine(String.valueOf(line))
                                        .toLine(String.valueOf(line))
                                        .replaceWith(newCode)
                                        .build()))
                                .supersededIssueIds(List.of())
                                .build())
                        .build())
                .build();
    }

    private void assertRemediationsFileIsSchemaValid() throws Exception {
        var schemaFactory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        try (var xsd = AuditProcessor.class.getResourceAsStream("/remediations.xsd");
                var xml = Files.newInputStream(fprHandle.getPath("/remediations.xml"))) {
            schemaFactory.newSchema(new StreamSource(xsd)).newValidator().validate(new StreamSource(xml));
        }
    }

    private Map<String, Element> readRemediationEntries() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        Document remediations;
        try (var inputStream = Files.newInputStream(fprHandle.getPath("/remediations.xml"))) {
            remediations = factory.newDocumentBuilder().parse(inputStream);
        }
        Map<String, Element> entries = new LinkedHashMap<>();
        NodeList nodes = remediations.getElementsByTagNameNS(REMEDIATIONS_NS, "Remediation");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element entry = (Element) nodes.item(i);
            entries.put(entry.getAttribute("instanceId"), entry);
        }
        return entries;
    }

    private static List<String> referencedIds(Element entry, String elementName) {
        List<String> ids = new ArrayList<>();
        NodeList nodes = entry.getElementsByTagNameNS(REMEDIATIONS_NS, elementName);
        for (int i = 0; i < nodes.getLength(); i++) {
            ids.add(((Element) nodes.item(i)).getAttribute("instanceId"));
        }
        return ids;
    }

    private void createTestFprWithSource(String auditXml, String fileName, String content) throws Exception {
        tempFprFile = Files.createTempFile("audit-processor-isolation", ".fpr");
        try (ZipOutputStream zipOutputStream = new ZipOutputStream(Files.newOutputStream(tempFprFile))) {
            zipOutputStream.putNextEntry(new ZipEntry("audit.fvdl"));
            zipOutputStream.write(minimalAuditFvdl().getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();

            zipOutputStream.putNextEntry(new ZipEntry("audit.xml"));
            zipOutputStream.write(auditXml.getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();

            zipOutputStream.putNextEntry(new ZipEntry("src-archive/index.xml"));
            zipOutputStream.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?><index><entry key=\"" + fileName
                    + "\">src-archive/" + fileName + "</entry></index>").getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();

            zipOutputStream.putNextEntry(new ZipEntry("src-archive/" + fileName));
            zipOutputStream.write(content.getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();
        }
        fprHandle = new FprHandle(tempFprFile);
    }

    @Test
    void statusTracksRemediationAvailabilityAndReauditTransitions() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                Map.of("instance-A", responseWithChanges("instance-A", List.of(
                        Change.builder().file("src/Example.java").fromLine("1").toLine("1").replaceWith("fixed").build()))),
                createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection"),
                new FPRInfo(fprHandle));

        Element audited = readIssueElement("instance-A");
        assertEquals("PROCESSED_BY_AVIATOR_WITH_REMEDIATION", readAviatorStatus(audited));
        assertEquals(List.of("PROCESSED_BY_AVIATOR_WITH_REMEDIATION"), readAviatorStatusHistory(audited));

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                Map.of("instance-A", responseWithChanges("instance-A", List.of())),
                createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection"),
                new FPRInfo(fprHandle));

        audited = readIssueElement("instance-A");
        assertEquals(Constants.PROCESSED_BY_AVIATOR, readAviatorStatus(audited));
        assertEquals(List.of(
                "PROCESSED_BY_AVIATOR_WITH_REMEDIATION",
                Constants.PROCESSED_BY_AVIATOR), readAviatorStatusHistory(audited));

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
            Map.of("instance-A", responseWithChanges("instance-A", List.of(validChange()))),
            createTagMappingConfig(), Map.of(), new FPRInfo(fprHandle));
        audited = readIssueElement("instance-A");
        assertEquals(Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION, readAviatorStatus(audited));
        assertEquals(List.of(Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION, Constants.PROCESSED_BY_AVIATOR,
            Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION), readAviatorStatusHistory(audited));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void missingSourceDoesNotClaimRemediationOrCountFallback(boolean legacyStatus) throws Exception {
        createTestFpr(multiIssueAuditXml("instance-A"));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();

        processor.updateAndSaveAuditAndRemediationsXml(
            Map.of("instance-A", responseWithChanges("instance-A", List.of(validChange()))),
            createTagMappingConfig(), Map.of(), new FPRInfo(fprHandle), null, legacyStatus);

        assertStatusAndHistory("instance-A", Constants.PROCESSED_BY_AVIATOR);
        assertEquals(0, processor.getLastRemediationGenerationMetric().legacyStatusFallbacks());
        assertTrue(Files.notExists(fprHandle.getPath("/remediations.xml")));
        assertTrue(processor.getLastRemediationGenerationMetric().skippedByReason()
            .containsKey("Source file read/decode failed"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mixedIssuesAndChangesTrackOnlyEmittedRemediations(boolean legacyStatus) throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A", "untouched"));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        Change invalid = Change.builder().file("src/Example.java").fromLine("invalid").toLine("1").build();
        Change negative = Change.builder().file("src/Example.java").fromLine("-1").toLine("1").build();
        Change missing = Change.builder().file("src/Missing.java").fromLine("1").toLine("1").build();

        processor.updateAndSaveAuditAndRemediationsXml(Map.of(
            "instance-A", responseWithChanges("instance-A", List.of(invalid, negative, missing, validChange())),
            "new-valid", responseWithChanges("new-valid", List.of(validChange())),
            "new-invalid", responseWithChanges("new-invalid", List.of(invalid, negative)),
            "new-missing", responseWithChanges("new-missing", List.of(missing))),
            createTagMappingConfig(), Map.of(), new FPRInfo(fprHandle), null, legacyStatus);

        String emittedStatus = legacyStatus ? Constants.PROCESSED_BY_AVIATOR
            : Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION;
        assertStatusAndHistory("instance-A", emittedStatus);
        assertStatusAndHistory("new-valid", emittedStatus);
        assertStatusAndHistory("new-invalid", Constants.PROCESSED_BY_AVIATOR);
        assertStatusAndHistory("new-missing", Constants.PROCESSED_BY_AVIATOR);
        assertEquals(Set.of("instance-A", "new-valid", "new-invalid", "new-missing"), readIssueInstanceIds());
        assertEquals(legacyStatus ? 2 : 0, processor.getLastRemediationGenerationMetric().legacyStatusFallbacks());
        Document remediations = readRemediationsDocument();
        NodeList emitted = remediations.getElementsByTagNameNS("*", "Remediation");
        Set<String> emittedIds = new HashSet<>();
        for (int i = 0; i < emitted.getLength(); i++) {
            emittedIds.add(((Element) emitted.item(i)).getAttribute("instanceId"));
        }
        assertEquals(Set.of("instance-A", "new-valid"), emittedIds);
        assertEquals(2, remediations.getElementsByTagNameNS("*", "Change").getLength());
        assertTrue(processor.getLastRemediationGenerationMetric().skippedByReason()
            .containsKey("Structurally invalid remediation"));
    }

    @Test
    void auditOnlyEntryPointsDoNotClaimUnwrittenRemediation() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A"));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        processor.updateIssueElement(processor.findIssueElement("instance-A"),
            responseWithChanges("instance-A", List.of(validChange())), createTagMappingConfig(), Map.of());
        processor.addNewIssueElement("new", responseWithChanges("new", List.of(validChange())),
            createTagMappingConfig(), Map.of());

        for (String id : List.of("instance-A", "new")) {
            Element issue = processor.findIssueElement(id);
            assertEquals(Constants.PROCESSED_BY_AVIATOR, readAviatorStatus(issue));
            assertEquals(List.of(Constants.PROCESSED_BY_AVIATOR), readAviatorStatusHistory(issue));
        }
        assertTrue(Files.notExists(fprHandle.getPath("/remediations.xml")));
    }

    @Test
    void statusHistoryWithoutCurrentTagIsNotOverwritten() throws Exception {
        createTestFpr("""
            <Audit xmlns="xmlns://www.fortify.com/schema/audit" version="4.4">
              <IssueList><Issue instanceId="instance-A" revision="1">
                <ClientAuditTrail><TagHistory>
                  <Tag id="%s"><Value>%s</Value></Tag>
                  <EditTime>2026-01-01T00:00:00.000Z</EditTime><Username>previous-user</Username>
                </TagHistory></ClientAuditTrail>
              </Issue></IssueList>
            </Audit>
            """.formatted(Constants.AVIATOR_STATUS_TAG_ID, Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        processor.updateAndSaveAuditAndRemediationsXml(
            Map.of("instance-A", successResponse("instance-A")), createTagMappingConfig(), Map.of(),
            new FPRInfo(fprHandle));

        Element issue = readIssueElement("instance-A");
        assertEquals(Constants.PROCESSED_BY_AVIATOR, readAviatorStatus(issue));
        assertEquals(List.of(Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION, Constants.PROCESSED_BY_AVIATOR),
            readAviatorStatusHistory(issue));
        Element history = (Element) issue.getElementsByTagNameNS(AUDIT_NS, "TagHistory").item(0);
        assertEquals("2026-01-01T00:00:00.000Z", history.getElementsByTagNameNS(AUDIT_NS, "EditTime").item(0).getTextContent());
        assertEquals("previous-user", history.getElementsByTagNameNS(AUDIT_NS, "Username").item(0).getTextContent());
    }

    @Test
    void rejectedReauditPreservesHistoricalRemediationStatus() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A"));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        processor.updateAndSaveAuditAndRemediationsXml(
            Map.of("instance-A", responseWithChanges("instance-A", List.of(validChange()))),
            createTagMappingConfig(), Map.of(), new FPRInfo(fprHandle));
        processor.updateAndSaveAuditAndRemediationsXml(
            Map.of("instance-A", responseWithChanges("instance-A", List.of(
                Change.builder().file("src/Example.java").fromLine("invalid").toLine("1").build()))),
            createTagMappingConfig(), Map.of(), new FPRInfo(fprHandle));

        Element issue = readIssueElement("instance-A");
        assertEquals(Constants.PROCESSED_BY_AVIATOR, readAviatorStatus(issue));
        assertEquals(List.of(Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION, Constants.PROCESSED_BY_AVIATOR),
            readAviatorStatusHistory(issue));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void silentlySkippedChangesDoNotProduceOutputOrFallback(boolean legacyStatus) throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A"));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        AuditResponse skipped = responseWithChanges("instance-A", List.of(validChange()));
        skipped.setStatus("SKIPPED");
        skipped.getAuditResult().setComment(null);
        processor.updateAndSaveAuditAndRemediationsXml(
            Map.of("instance-A", skipped), createTagMappingConfig(), Map.of(),
            new FPRInfo(fprHandle), null, legacyStatus);

        assertEquals(Set.of(), readIssueInstanceIds());
        assertTrue(Files.notExists(fprHandle.getPath("/remediations.xml")));
        assertEquals(0, processor.getLastRemediationGenerationMetric().legacyStatusFallbacks());
    }

    @Test
    void baselinedIssuePreservesExistingRemediationStatus() throws Exception {
        createTestFpr("""
            <Audit xmlns="xmlns://www.fortify.com/schema/audit" version="4.4">
              <IssueList><Issue instanceId="instance-A" revision="1">
                <Tag id="%s"><Value>%s</Value></Tag>
                <ClientAuditTrail><TagHistory>
                  <Tag id="%s"><Value>%s</Value></Tag>
                  <EditTime>2026-01-01T00:00:00.000Z</EditTime><Username>Fortify Remediation Aviator</Username>
                </TagHistory></ClientAuditTrail>
              </Issue></IssueList>
            </Audit>
            """.formatted(
                Constants.AVIATOR_STATUS_TAG_ID, Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION,
                Constants.AVIATOR_STATUS_TAG_ID, Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        assertTrue(processor.writeBaselineFingerprint("instance-A", "fp-123"));

        processor.updateAndSaveAuditAndRemediationsXml(
            Map.of(), createTagMappingConfig(), Map.of(), new FPRInfo(fprHandle));

        assertStatusAndHistory("instance-A", Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION);
    }

    private Change validChange() {
        return Change.builder().file("src/Example.java").fromLine("1").toLine("1").replaceWith("fixed").build();
    }

    private void assertStatusAndHistory(String instanceId, String expected) throws Exception {
        Element issue = readIssueElement(instanceId);
        assertEquals(expected, readAviatorStatus(issue));
        assertEquals(List.of(expected), readAviatorStatusHistory(issue));
    }

    private Document readRemediationsDocument() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        try (var input = Files.newInputStream(fprHandle.getPath("/remediations.xml"))) {
            return factory.newDocumentBuilder().parse(input);
        }
    }

    @Test
    void legacyRemediationStatusFallbackPreservesRemediationsAndHistoricalStatusOnReaudit() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-A"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();
        List<Change> changes = List.of(
            Change.builder().file("src/Example.java").fromLine("1").toLine("1").replaceWith("fixed").build());

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
            Map.of("instance-A", responseWithChanges("instance-A", changes)),
            createTagMappingConfig(),
            Map.of("instance-A", "SQL Injection"),
            new FPRInfo(fprHandle));
        assertEquals(Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION,
            readAviatorStatus(readIssueElement("instance-A")));
        assertEquals(0, auditProcessor.getLastRemediationGenerationMetric().legacyStatusFallbacks());

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
            Map.of("instance-A", responseWithChanges("instance-A", changes)),
            createTagMappingConfig(),
            Map.of("instance-A", "SQL Injection"),
            new FPRInfo(fprHandle), null, true);

        assertEquals(1, auditProcessor.getLastRemediationGenerationMetric().legacyStatusFallbacks());
        Element audited = readIssueElement("instance-A");
        assertEquals(Constants.PROCESSED_BY_AVIATOR, readAviatorStatus(audited));
        assertEquals(List.of(
            Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION,
            Constants.PROCESSED_BY_AVIATOR), readAviatorStatusHistory(audited));
        assertTrue(Files.exists(fprHandle.getPath("/remediations.xml")));
        String remediationsXml = Files.readString(fprHandle.getPath("/remediations.xml"));
        assertTrue(remediationsXml.contains("instance-A"));
        assertTrue(remediationsXml.contains("fixed"));
    }

    @Test
    void legacyStatusFallbackWithoutRemediationIsNotCounted() throws Exception {
        createTestFpr(multiIssueAuditXml("instance-A"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
            Map.of("instance-A", responseWithChanges("instance-A", List.of())),
            createTagMappingConfig(),
            Map.of("instance-A", "SQL Injection"),
            new FPRInfo(fprHandle), null, true);

        assertEquals(Constants.PROCESSED_BY_AVIATOR, readAviatorStatus(readIssueElement("instance-A")));
        assertEquals(0, auditProcessor.getLastRemediationGenerationMetric().legacyStatusFallbacks());
    }

    @Test
    void doesNotResolveExternalEntityInAuditXml() throws Exception {
        Path secret = Files.createTempFile("audit-xxe-sentinel", ".txt");
        try {
            Files.writeString(secret, "PRIVATE-SENTINEL");
            createTestFpr("""
                <!DOCTYPE Audit [<!ENTITY xxe SYSTEM "%s">]>
                <Audit xmlns="xmlns://www.fortify.com/schema/audit">
                                    <IssueList><Issue instanceId="issue-1"><Comment><Content>&xxe;</Content></Comment></Issue></IssueList>
                </Audit>
                """.formatted(secret.toUri()));

                        var issue = new AuditProcessor(fprHandle).processAuditXML().get("issue-1");
                        assertEquals("", issue.getThreadedComments().get(0).getContent());
        } finally {
            Files.deleteIfExists(secret);
        }
    }

    @Test
    void testPartialSuccessRetainsOnlySuccessfulIssue() throws Exception {
        createTestFpr(multiIssueAuditXml("instance-A", "instance-D"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Map<String, AuditResponse> responses = new HashMap<>();
        responses.put("instance-A", successResponse("instance-A"));
        responses.put("instance-D", failedResponse("instance-D"));

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                responses,
                createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection"),
                new FPRInfo(fprHandle));

        assertEquals(Set.of("instance-A"), readIssueInstanceIds());
    }

    @Test
    void testNewIssueIsRetainedAndPreExistingUntouchedArePruned() throws Exception {
        createTestFpr(multiIssueAuditXml("instance-old-1", "instance-old-2"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                Map.of("instance-new", successResponse("instance-new")),
                createTagMappingConfig(),
                Map.of("instance-new", "Path Manipulation"),
                new FPRInfo(fprHandle));

        assertEquals(Set.of("instance-new"), readIssueInstanceIds());
        Element newIssue = readIssueElement("instance-new");
        assertEquals(Constants.PROCESSED_BY_AVIATOR, readAviatorStatus(newIssue));
        assertEquals(List.of(Constants.PROCESSED_BY_AVIATOR), readAviatorStatusHistory(newIssue));
    }

    @Test
    void newIssueReceivesRemediationStatusAndHistory() throws Exception {
        createTestFprWithSource(multiIssueAuditXml("instance-old"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                Map.of("instance-new", responseWithChanges("instance-new", List.of(
                        Change.builder().file("src/Example.java").fromLine("1").toLine("1").replaceWith("fixed").build()))),
                createTagMappingConfig(),
                Map.of("instance-new", "SQL Injection"),
                new FPRInfo(fprHandle));

        assertEquals(Set.of("instance-new"), readIssueInstanceIds());
        Element newIssue = readIssueElement("instance-new");
        assertEquals(Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION, readAviatorStatus(newIssue));
        assertEquals(List.of(Constants.PROCESSED_BY_AVIATOR_WITH_REMEDIATION),
                readAviatorStatusHistory(newIssue));
    }

    @Test
    void testSilentSkippedDoesNotRetainUntouchedDownloadIssue() throws Exception {
        createTestFpr(multiIssueAuditXml("instance-A", "instance-B"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Map<String, AuditResponse> responses = new HashMap<>();
        responses.put("instance-A", successResponse("instance-A"));
        responses.put("instance-B", silentSkippedResponse("instance-B"));

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                responses,
                createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection"),
                new FPRInfo(fprHandle));

        assertEquals(Set.of("instance-A"), readIssueInstanceIds());
    }

    @Test
    void testBlankInstanceIdIssueIsPruned() throws Exception {
        createTestFpr(auditXmlWithBlankAndNamedIssue("instance-A"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                Map.of("instance-A", successResponse("instance-A")),
                createTagMappingConfig(),
                Map.of("instance-A", "SQL Injection"),
                new FPRInfo(fprHandle));

        assertEquals(Set.of("instance-A"), readIssueInstanceIds());
    }

    @Test
    void testAllDownloadedIssuesAuditedResultsInZeroPrune() throws Exception {
        createTestFpr(multiIssueAuditXml("instance-A", "instance-B"));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Map<String, AuditResponse> responses = new HashMap<>();
        responses.put("instance-A", successResponse("instance-A"));
        responses.put("instance-B", successResponse("instance-B"));

        auditProcessor.updateAndSaveAuditAndRemediationsXml(
                responses,
                createTagMappingConfig(),
                Map.of(
                        "instance-A", "SQL Injection",
                        "instance-B", "XSS"),
                new FPRInfo(fprHandle));

        assertEquals(Set.of("instance-A", "instance-B"), readIssueInstanceIds());
    }

    @Test
    void testLargeAuditXmlPruneIsPerformantAndCorrect() throws Exception {
        int totalIssues = 10_000;
        StringBuilder issues = new StringBuilder();
        for (int i = 0; i < totalIssues; i++) {
            issues.append("    <ns2:Issue instanceId=\"issue-").append(i)
                    .append("\" revision=\"0\" suppressed=\"false\"/>\n");
        }
        String auditXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ns2:Audit xmlns:ns2="%s" version="4.4">
                  <ns2:IssueList>
                %s  </ns2:IssueList>
                </ns2:Audit>
                """.formatted(AUDIT_NS, issues);

        createTestFpr(auditXml);
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        assertTimeoutPreemptively(Duration.ofSeconds(15), () ->
                auditProcessor.updateAndSaveAuditAndRemediationsXml(
                        Map.of("issue-42", successResponse("issue-42")),
                        createTagMappingConfig(),
                        Map.of("issue-42", "SQL Injection"),
                        new FPRInfo(fprHandle)));

        assertEquals(Set.of("issue-42"), readIssueInstanceIds());
    }

    private void createTestFpr(String auditXml) throws Exception {
        createTestFpr(auditXml, false);
    }

    private void createTestFprWithSource(String auditXml) throws Exception {
        createTestFpr(auditXml, true);
    }

    private void createTestFpr(String auditXml, boolean includeSource) throws Exception {
        tempFprFile = Files.createTempFile("audit-processor-isolation", ".fpr");
        try (ZipOutputStream zipOutputStream = new ZipOutputStream(Files.newOutputStream(tempFprFile))) {
            zipOutputStream.putNextEntry(new ZipEntry("audit.fvdl"));
            zipOutputStream.write(minimalAuditFvdl().getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();

            zipOutputStream.putNextEntry(new ZipEntry("audit.xml"));
            zipOutputStream.write(auditXml.getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();

            zipOutputStream.putNextEntry(new ZipEntry("src-archive/index.xml"));
            String sourceIndex = includeSource
                ? "<?xml version=\"1.0\" encoding=\"UTF-8\"?><properties>"
                    + "<entry key=\"src/Example.java\">src-archive/1</entry></properties>"
                : "<?xml version=\"1.0\" encoding=\"UTF-8\"?><index/>";
            zipOutputStream.write(sourceIndex.getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();
            if (includeSource) {
                zipOutputStream.putNextEntry(new ZipEntry("src-archive/1"));
                zipOutputStream.write("class Example { int value = 1; }".getBytes(StandardCharsets.UTF_8));
                zipOutputStream.closeEntry();
            }
        }
        fprHandle = new FprHandle(tempFprFile);
    }

    private Document readAuditDocument() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        try (var inputStream = Files.newInputStream(fprHandle.getPath("/audit.xml"))) {
            return factory.newDocumentBuilder().parse(inputStream);
        }
    }

    private Set<String> readIssueInstanceIds() throws Exception {
        Document document = readAuditDocument();
        NodeList nodes = document.getElementsByTagNameNS(AUDIT_NS, "Issue");
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            ids.add(((Element) nodes.item(i)).getAttribute("instanceId"));
        }
        return ids;
    }

    private Element readIssueElement(String instanceId) throws Exception {
        Document document = readAuditDocument();
        NodeList nodes = document.getElementsByTagNameNS(AUDIT_NS, "Issue");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element issue = (Element) nodes.item(i);
            if (instanceId.equals(issue.getAttribute("instanceId"))) {
                return issue;
            }
        }
        throw new AssertionError("Issue not found: " + instanceId);
    }

    private List<String> readTagValues(Element issueElement) {
        List<String> values = new ArrayList<>();
        NodeList tags = issueElement.getElementsByTagNameNS(AUDIT_NS, "Tag");
        for (int i = 0; i < tags.getLength(); i++) {
            Element tag = (Element) tags.item(i);
            NodeList valueNodes = tag.getElementsByTagNameNS(AUDIT_NS, "Value");
            if (valueNodes.getLength() > 0) {
                values.add(valueNodes.item(0).getTextContent());
            }
        }
        return values;
    }

    private List<String> readComments(Element issueElement) {
        List<String> comments = new ArrayList<>();
        NodeList contentNodes = issueElement.getElementsByTagNameNS(AUDIT_NS, "Content");
        for (int i = 0; i < contentNodes.getLength(); i++) {
            comments.add(contentNodes.item(i).getTextContent());
        }
        return comments;
    }

    private boolean hasTagHistory(Element issueElement) {
        return issueElement.getElementsByTagNameNS(AUDIT_NS, "TagHistory").getLength() > 0;
    }

    private String readAviatorStatus(Element issueElement) {
        NodeList tags = issueElement.getElementsByTagNameNS(AUDIT_NS, "Tag");
        for (int i = 0; i < tags.getLength(); i++) {
            Element tag = (Element) tags.item(i);
            if (Constants.AVIATOR_STATUS_TAG_ID.equalsIgnoreCase(tag.getAttribute("id"))) {
                return tag.getElementsByTagNameNS(AUDIT_NS, "Value").item(0).getTextContent();
            }
        }
        return null;
    }

    private List<String> readAviatorStatusHistory(Element issueElement) {
        List<String> values = new ArrayList<>();
        NodeList histories = issueElement.getElementsByTagNameNS(AUDIT_NS, "TagHistory");
        for (int i = 0; i < histories.getLength(); i++) {
            Element history = (Element) histories.item(i);
            NodeList tags = history.getElementsByTagNameNS(AUDIT_NS, "Tag");
            if (tags.getLength() == 0) {
                continue;
            }
            Element tag = (Element) tags.item(0);
            if (Constants.AVIATOR_STATUS_TAG_ID.equalsIgnoreCase(tag.getAttribute("id"))) {
                values.add(tag.getElementsByTagNameNS(AUDIT_NS, "Value").item(0).getTextContent());
            }
        }
        return values;
    }

    private AuditResponse successResponse(String instanceId) {
        return AuditResponse.builder()
                .issueId(instanceId)
                .status("SUCCESS")
                .tier("GOLD")
                .auditResult(AuditResult.builder()
                        .tagValue(Constants.NOT_AN_ISSUE)
                        .comment("Reviewed by Aviator")
                        .build())
                .build();
    }

    private AuditResponse responseWithChanges(String instanceId, List<Change> changes) {
        return AuditResponse.builder()
                        .issueId(instanceId)
                        .status("SUCCESS")
                        .tier("GOLD")
                        .auditResult(AuditResult.builder()
                                .tagValue(Constants.NOT_AN_ISSUE)
                                .comment("Reviewed by Aviator")
                                .autoremediation(Autoremediation.builder().changes(changes).build())
                                .build())
                        .build();
    }

    private AuditResponse failedResponse(String instanceId) {
        return AuditResponse.builder()
                .issueId(instanceId)
                .status("FAILED")
                .statusMessage("backend error")
                .build();
    }

    private AuditResponse silentSkippedResponse(String instanceId) {
        return AuditResponse.builder()
                .issueId(instanceId)
                .status("SKIPPED")
                .auditResult(AuditResult.builder()
                        .tagValue(null)
                        .comment("")
                        .build())
                .build();
    }

    private TagMappingConfig createTagMappingConfig() {
        TagMappingConfig config = new TagMappingConfig();
        TagMappingConfig.Mapping mapping = new TagMappingConfig.Mapping();
        mapping.setTier_1(createTier(true));
        mapping.setTier_2(createTier(false));
        config.setMapping(mapping);
        config.validate();
        return config;
    }

    private TagMappingConfig.Tier createTier(boolean suppressFalsePositives) {
        TagMappingConfig.Tier tier = new TagMappingConfig.Tier();
        tier.setFp(createResult("Not an Issue", suppressFalsePositives));
        tier.setTp(createResult("Exploitable", false));
        tier.setUnsure(createResult(null, false));
        return tier;
    }

    private TagMappingConfig.Result createResult(String value, boolean suppress) {
        TagMappingConfig.Result result = new TagMappingConfig.Result();
        result.setValue(value);
        result.setSuppress(suppress);
        return result;
    }

    private String multiIssueAuditXml(String... instanceIds) {
        StringBuilder issues = new StringBuilder();
        for (String id : instanceIds) {
            issues.append("    <ns2:Issue instanceId=\"").append(id)
                    .append("\" revision=\"0\" suppressed=\"false\"/>\n");
        }
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <ns2:Audit xmlns:ns2="%s" version="4.4">
                  <ns2:IssueList>
                %s  </ns2:IssueList>
                </ns2:Audit>
                """.formatted(AUDIT_NS, issues);
    }

    private String auditXmlWithBlankAndNamedIssue(String namedId) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <ns2:Audit xmlns:ns2="%s" version="4.4">
                  <ns2:IssueList>
                    <ns2:Issue instanceId="" revision="0" suppressed="false"/>
                    <ns2:Issue instanceId="%s" revision="0" suppressed="false"/>
                  </ns2:IssueList>
                </ns2:Audit>
                """.formatted(AUDIT_NS, namedId);
    }

    private String minimalAuditFvdl() {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <FVDL>
                  <UUID>uuid-1</UUID>
                  <Build>
                    <BuildID>build-1</BuildID>
                    <SourceBasePath>.</SourceBasePath>
                    <NumberFiles>1</NumberFiles>
                    <ScanTime>1</ScanTime>
                  </Build>
                </FVDL>
                """;
    }
}
