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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.fortify.cli.aviator.audit.model.AuditResponse;
import com.fortify.cli.aviator.audit.model.AuditResult;
import com.fortify.cli.aviator.config.IAviatorLogger;
import com.fortify.cli.aviator.config.TagMappingConfig;
import com.fortify.cli.aviator.util.Constants;
import com.fortify.cli.aviator.util.ResourceUtil;
import com.fortify.cli.common.fpr.util.FprHandle;

class AuditProcessorSuppressionHistoryTest {
    private static final String AUDIT_NAMESPACE_URI = "xmlns://www.fortify.com/schema/audit";
    private static final String INSTANCE_ID = "ISSUE-1";

    @TempDir
    Path tempDir;

    private FprHandle fprHandle;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void blankMappedValuesDoNotBypassNoOutputValidation(boolean existingIssue) throws Exception {
        fprHandle = new FprHandle(createTestFpr(existingIssue ? minimalAuditXml() : emptyAuditXml()));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        TagMappingConfig mapping = ResourceUtil.loadYamlResource("prediction_only_tag_mapping.yaml", TagMappingConfig.class);
        mapping.getMapping().getTier_1().getFp().setValue(" ");
        mapping = mapping.resolveForSast();
        assertEquals(0, mapping.getMappedValues().size());
        if (existingIssue) {
            processor.updateIssueElement(processor.findIssueElement(INSTANCE_ID),
                    createAuditResponse("GOLD", Constants.NOT_AN_ISSUE), mapping, Map.of());
        } else {
            processor.addNewIssueElement(INSTANCE_ID, createAuditResponse("GOLD", Constants.NOT_AN_ISSUE), mapping, Map.of());
        }
        Element issue = processor.findIssueElement(INSTANCE_ID);
        assertNull(currentTagValue(issue, Constants.ANALYSIS_TAG_ID));
        assertEquals(0, countTagHistory(issue, Constants.ANALYSIS_TAG_ID));
        assertEquals(1, countTagHistory(issue, Constants.AVIATOR_PREDICTION_TAG_ID));
    }

    @ParameterizedTest
    @CsvSource({
        "GOLD,Not an Issue,true", "GOLD,Exploitable,true", "GOLD,Unsure,true",
        "SILVER,Not an Issue,true", "SILVER,Exploitable,true", "SILVER,Unsure,true",
        "GOLD,Not an Issue,false", "GOLD,Exploitable,false", "GOLD,Unsure,false",
        "SILVER,Not an Issue,false", "SILVER,Exploitable,false", "SILVER,Unsure,false"
    })
    void predictionOnlyRetainsPrimaryAndDeveloperStatusWithoutMappedHistory(String tier, String result,
            boolean existingIssue) throws Exception {
        String primaryGuid = "eff11785-369a-4b8f-9c6a-eb1e388c17b1";
        String auditXml = existingIssue ? """
                <Audit xmlns="xmlns://www.fortify.com/schema/audit"><IssueList>
                  <Issue instanceId="ISSUE-1" revision="0">
                    <Tag id="%s"><Value>Pending Review</Value></Tag>
                    <Tag id="%s"><Value>Developer decision</Value></Tag>
                  </Issue>
                </IssueList></Audit>
                """.formatted(primaryGuid, Constants.ANALYSIS_TAG_ID) : emptyAuditXml();
        fprHandle = new FprHandle(createTestFpr(auditXml));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        TagMappingConfig mapping = ResourceUtil.loadYamlResource("prediction_only_tag_mapping.yaml", TagMappingConfig.class)
                .resolveForSast();
        if (existingIssue) {
            processor.updateIssueElement(processor.findIssueElement(INSTANCE_ID), createAuditResponse(tier, result), mapping, Map.of());
        } else {
            processor.addNewIssueElement(INSTANCE_ID, createAuditResponse(tier, result), mapping, Map.of());
        }
        Element issue = processor.findIssueElement(INSTANCE_ID);
        assertEquals(existingIssue ? "Pending Review" : null, currentTagValue(issue, primaryGuid));
        assertEquals(existingIssue ? "Developer decision" : null, currentTagValue(issue, Constants.ANALYSIS_TAG_ID));
        assertEquals(0, countTagHistory(issue, primaryGuid));
        assertEquals(0, countTagHistory(issue, Constants.ANALYSIS_TAG_ID));
        String prediction = Constants.UNSURE.equals(result) ? Constants.AVIATOR_UNSURE
                : Constants.NOT_AN_ISSUE.equals(result)
                        ? ("GOLD".equals(tier) ? Constants.AVIATOR_NOT_AN_ISSUE : Constants.AVIATOR_LIKELY_FP)
                        : ("GOLD".equals(tier) ? Constants.AVIATOR_REMEDIATION_REQUIRED : Constants.AVIATOR_LIKELY_TP);
        assertEquals(prediction, currentTagValue(issue, Constants.AVIATOR_PREDICTION_TAG_ID));
        assertEquals(1, countTagHistory(issue, Constants.AVIATOR_PREDICTION_TAG_ID, prediction));
        assertEquals(Constants.PROCESSED_BY_AVIATOR, currentTagValue(issue, Constants.AVIATOR_STATUS_TAG_ID));
        assertEquals(1, countTagHistory(issue, Constants.AVIATOR_STATUS_TAG_ID));
        assertNotEquals("true", issue.getAttribute("suppressed"));
        assertEquals(0, countTagHistory(issue, Constants.SUPPRESSED_TAG_ID));
        assertEquals(1, issue.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "Comment").getLength());
    }

    private String currentTagValue(Element issue, String tagId) {
        NodeList tags = issue.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "Tag");
        for (int index = 0; index < tags.getLength(); index++) {
            Element tag = (Element) tags.item(index);
            if (tag.getParentNode() == issue && tagId.equalsIgnoreCase(tag.getAttribute("id"))) {
                return tag.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "Value").item(0).getTextContent();
            }
        }
        return null;
    }

    @ParameterizedTest
    @CsvSource({
        "Pending Review,true,analyst.user,true",
        "Not Set,true,analyst.user,true",
        "'',true,analyst.user,true",
        "Pending Review,true,'',true",
        "Not Set,true,'',true",
        "Pending Review,false,,false",
        "Not Set,false,,false",
        "'',false,,false",
        ",false,,false",
        "Developer decision,false,,true",
        "Pending Review,true,Fortify Remediation Aviator,false",
        "Not Set,true,Fortify Remediation Aviator,false",
        "Pending Review,true,Fortify Aviator,false",
        "Not Set,true,Fortify Aviator,false"
    })
    void mappedOutputRespectsOwnershipEvenForPendingValues(String currentValue, boolean hasHistory,
            String username, boolean preserved) throws Exception {
        String currentTagXml = currentValue == null ? ""
                : "<Tag id=\"%s\"><Value>%s</Value></Tag>".formatted(Constants.ANALYSIS_TAG_ID, currentValue);
        String historyXml = !hasHistory ? "" : """
                <ClientAuditTrail><TagHistory><Tag id="%s"><Value>%s</Value></Tag>
                  <Username>%s</Username></TagHistory></ClientAuditTrail>
                """.formatted(Constants.ANALYSIS_TAG_ID, currentValue, username);
        fprHandle = new FprHandle(createTestFpr("""
                <Audit xmlns="xmlns://www.fortify.com/schema/audit"><IssueList>
                  <Issue instanceId="ISSUE-1" revision="0">%s%s</Issue>
                </IssueList></Audit>
                """.formatted(currentTagXml, historyXml)));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        Element issue = processor.findIssueElement(INSTANCE_ID);
        processor.updateIssueElement(issue, createAuditResponse("GOLD", Constants.NOT_AN_ISSUE), createTagMappingConfig(), Map.of());

        NodeList tags = issue.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "Tag");
        String mappedValue = null;
        for (int index = 0; index < tags.getLength(); index++) {
            Element tag = (Element) tags.item(index);
            if (tag.getParentNode() == issue && Constants.ANALYSIS_TAG_ID.equals(tag.getAttribute("id"))) {
                mappedValue = tag.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "Value").item(0).getTextContent();
            }
        }
        assertEquals(preserved ? currentValue : Constants.NOT_AN_ISSUE, mappedValue);
        assertEquals((hasHistory ? 1 : 0) + (preserved ? 0 : 1), countTagHistory(issue, Constants.ANALYSIS_TAG_ID));
        assertEquals(preserved ? 0 : 1, countTagHistory(issue, Constants.ANALYSIS_TAG_ID, Constants.NOT_AN_ISSUE),
                "Client history must record only an actual mapped-result write");
        if (hasHistory) {
            assertEquals(1, countTagHistory(issue, Constants.ANALYSIS_TAG_ID, currentValue),
                    "Existing history must remain unchanged");
        }
        assertEquals(1, countTagHistory(issue, Constants.AVIATOR_PREDICTION_TAG_ID));
        assertEquals(1, countTagHistory(issue, Constants.AVIATOR_STATUS_TAG_ID));
        assertEquals("true", issue.getAttribute("suppressed"));
        assertEquals(1, countTagHistory(issue, Constants.SUPPRESSED_TAG_ID));
        assertEquals(1, issue.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "Comment").getLength());
    }

    @ParameterizedTest
    @CsvSource({"analyst.user,true", "'',true", "Fortify Remediation Aviator,false", "Fortify Aviator,false"})
    void preservesHumanOrUnknownMappedValueWithoutFabricatingHistory(String username, boolean preserved) throws Exception {
        String xml = """
                <Audit xmlns="xmlns://www.fortify.com/schema/audit"><IssueList>
                  <Issue instanceId="ISSUE-1" revision="0">
                    <ClientAuditTrail><TagHistory><Tag id="%s"><Value>Developer decision</Value></Tag>
                      <Username>%s</Username></TagHistory></ClientAuditTrail>
                    <Tag id="%s"><Value>Developer decision</Value></Tag>
                  </Issue>
                </IssueList></Audit>
                """.formatted(Constants.ANALYSIS_TAG_ID, username, Constants.ANALYSIS_TAG_ID);
        fprHandle = new FprHandle(createTestFpr(xml));
        AuditProcessor processor = new AuditProcessor(fprHandle);
        processor.processAuditXML();
        var warnings = new ArrayList<String>();
        processor.setAuditLogger(new IAviatorLogger() {
            @Override public void progress(String format, Object... args) {}
            @Override public void info(String format, Object... args) {}
            @Override public void warn(String format, Object... args) { warnings.add(String.format(format, args)); }
            @Override public void error(String format, Object... args) {}
        });
        Element issue = processor.findIssueElement(INSTANCE_ID);
        processor.updateIssueElement(issue, createAuditResponse("GOLD", Constants.NOT_AN_ISSUE), createTagMappingConfig(), Map.of());
        Element currentTag = null;
        NodeList tags = issue.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "Tag");
        for (int index = 0; index < tags.getLength(); index++) {
            Element tag = (Element) tags.item(index);
            if (tag.getParentNode() == issue && Constants.ANALYSIS_TAG_ID.equals(tag.getAttribute("id"))) {
                currentTag = tag;
            }
        }
        assertEquals(preserved ? "Developer decision" : Constants.NOT_AN_ISSUE,
                currentTag.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "Value").item(0).getTextContent());
        assertEquals(preserved ? 1 : 2, countTagHistory(issue, Constants.ANALYSIS_TAG_ID));
        assertEquals(1, countTagHistory(issue, Constants.ANALYSIS_TAG_ID, "Developer decision"),
                "Existing history must never be rewritten");
        assertEquals(preserved ? 1 : 0, warnings.size());
        assertEquals("true", issue.getAttribute("suppressed"));
        assertEquals(1, countTagHistory(issue, Constants.SUPPRESSED_TAG_ID));
        assertEquals(1, countTagHistory(issue, Constants.AVIATOR_STATUS_TAG_ID));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (fprHandle != null) {
            fprHandle.close();
        }
    }

    @Test
    void shouldAddSuppressionHistoryWhenAviatorSuppressesAnExistingIssue() throws Exception {
        fprHandle = new FprHandle(createTestFpr(minimalAuditXml()));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Element issueElement = auditProcessor.findIssueElement(INSTANCE_ID);
        auditProcessor.updateIssueElement(issueElement, createAuditResponse("GOLD", Constants.NOT_AN_ISSUE), createTagMappingConfig(), Map.of());

        assertEquals("true", issueElement.getAttribute("suppressed"));
        assertEquals(1, countTagHistory(issueElement, Constants.SUPPRESSED_TAG_ID));
        assertEquals(1, countTagHistory(issueElement, Constants.SUPPRESSED_TAG_ID, Boolean.TRUE.toString()));
    }

    @Test
    void shouldNotAddSuppressionHistoryWhenMappingDoesNotSuppress() throws Exception {
        fprHandle = new FprHandle(createTestFpr(minimalAuditXml()));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Element issueElement = auditProcessor.findIssueElement(INSTANCE_ID);
        auditProcessor.updateIssueElement(issueElement, createAuditResponse("SILVER", Constants.NOT_AN_ISSUE), createTagMappingConfig(), Map.of());

        assertNotEquals("true", issueElement.getAttribute("suppressed"));
        assertEquals(0, countTagHistory(issueElement, Constants.SUPPRESSED_TAG_ID));
        assertEquals(0, countTagHistory(issueElement, Constants.SUPPRESSED_TAG_ID, Boolean.TRUE.toString()));
    }

    @Test
    void shouldAddUnsuppressionHistoryWhenAviatorClearsAPreviouslySuppressedIssue() throws Exception {
        fprHandle = new FprHandle(createTestFpr(minimalAuditXml(true)));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Element issueElement = auditProcessor.findIssueElement(INSTANCE_ID);
        auditProcessor.updateIssueElement(issueElement, createAuditResponse("SILVER", Constants.NOT_AN_ISSUE), createTagMappingConfig(), Map.of());

        assertEquals("false", issueElement.getAttribute("suppressed"));
        assertEquals(1, countTagHistory(issueElement, Constants.SUPPRESSED_TAG_ID));
        assertEquals(1, countTagHistory(issueElement, Constants.SUPPRESSED_TAG_ID, Boolean.FALSE.toString()));
    }

    @Test
    void shouldNotAddSuppressionHistoryWhenIssueIsAlreadySuppressedAndRemainsSuppressed() throws Exception {
        fprHandle = new FprHandle(createTestFpr(minimalAuditXml(true)));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        Element issueElement = auditProcessor.findIssueElement(INSTANCE_ID);
        auditProcessor.updateIssueElement(issueElement, createAuditResponse("GOLD", Constants.NOT_AN_ISSUE), createTagMappingConfig(), Map.of());

        assertEquals("true", issueElement.getAttribute("suppressed"));
        assertEquals(0, countTagHistory(issueElement, Constants.SUPPRESSED_TAG_ID));
    }

    @Test
    void shouldAddSuppressionHistoryWhenAviatorSuppressesANewIssue() throws Exception {
        fprHandle = new FprHandle(createTestFpr(emptyAuditXml()));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        auditProcessor.addNewIssueElement(INSTANCE_ID, createAuditResponse("GOLD", Constants.NOT_AN_ISSUE), createTagMappingConfig(), Map.of());

        Element issueElement = auditProcessor.findIssueElement(INSTANCE_ID);
        assertEquals("true", issueElement.getAttribute("suppressed"));
        assertEquals(1, countTagHistory(issueElement, Constants.SUPPRESSED_TAG_ID));
        assertEquals(1, countTagHistory(issueElement, Constants.SUPPRESSED_TAG_ID, Boolean.TRUE.toString()));
    }

    @Test
    void shouldNotAddSuppressionHistoryWhenANewIssueRemainsUnsuppressed() throws Exception {
        fprHandle = new FprHandle(createTestFpr(emptyAuditXml()));
        AuditProcessor auditProcessor = new AuditProcessor(fprHandle);
        auditProcessor.processAuditXML();

        auditProcessor.addNewIssueElement(INSTANCE_ID, createAuditResponse("SILVER", Constants.NOT_AN_ISSUE), createTagMappingConfig(), Map.of());

        Element issueElement = auditProcessor.findIssueElement(INSTANCE_ID);
        assertEquals("false", issueElement.getAttribute("suppressed"));
        assertEquals(0, countTagHistory(issueElement, Constants.SUPPRESSED_TAG_ID));
    }

    private Path createTestFpr(String auditXml) throws Exception {
        Path fprPath = Files.createTempFile(tempDir, "audit-processor", ".fpr");
        try (ZipOutputStream zipOutputStream = new ZipOutputStream(Files.newOutputStream(fprPath))) {
            zipOutputStream.putNextEntry(new ZipEntry("audit.xml"));
            zipOutputStream.write(auditXml.getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();

            zipOutputStream.putNextEntry(new ZipEntry("src-archive/index.xml"));
            zipOutputStream.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?><index/>".getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();
        }
        return fprPath;
    }

    private AuditResponse createAuditResponse(String tier, String tagValue) {
        return AuditResponse.builder()
                .issueId(INSTANCE_ID)
                .tier(tier)
                .auditResult(AuditResult.builder()
                        .tagValue(tagValue)
                        .comment("Processed by Aviator")
                        .build())
                .build();
    }

    private TagMappingConfig createTagMappingConfig() {
        TagMappingConfig.Result goldFp = new TagMappingConfig.Result();
        goldFp.setValue(Constants.NOT_AN_ISSUE);
        goldFp.setSuppress(true);

        TagMappingConfig.Result silverFp = new TagMappingConfig.Result();
        silverFp.setValue(Constants.PROPOSED_NOT_AN_ISSUE);
        silverFp.setSuppress(false);

        TagMappingConfig.Tier tier1 = new TagMappingConfig.Tier();
        tier1.setFp(goldFp);

        TagMappingConfig.Tier tier2 = new TagMappingConfig.Tier();
        tier2.setFp(silverFp);

        TagMappingConfig.Mapping mapping = new TagMappingConfig.Mapping();
        mapping.setTier_1(tier1);
        mapping.setTier_2(tier2);

        TagMappingConfig config = new TagMappingConfig();
        config.setTag_id(Constants.ANALYSIS_TAG_ID);
        config.setMapping(mapping);
        return config;
    }

    private int countTagHistory(Element issueElement, String tagId) {
        return countTagHistory(issueElement, tagId, null);
    }

    private int countTagHistory(Element issueElement, String tagId, String value) {
        NodeList tagHistories = issueElement.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "TagHistory");
        int count = 0;
        for (int index = 0; index < tagHistories.getLength(); index++) {
            Element tagHistory = (Element) tagHistories.item(index);
            NodeList tags = tagHistory.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "Tag");
            if (tags.getLength() == 0) {
                continue;
            }

            Element tag = (Element) tags.item(0);
            if (!tagId.equals(tag.getAttribute("id"))) {
                continue;
            }

            NodeList values = tag.getElementsByTagNameNS(AUDIT_NAMESPACE_URI, "Value");
            if (value == null) {
                count++;
            } else if (values.getLength() > 0 && value.equals(values.item(0).getTextContent())) {
                count++;
            }
        }
        return count;
    }

    private String minimalAuditXml() {
        return minimalAuditXml(false);
    }

    private String emptyAuditXml() {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <ns2:Audit xmlns:ns2="xmlns://www.fortify.com/schema/audit" version="4.4">
                  <ns2:IssueList/>
                </ns2:Audit>
                """;
    }

    private String minimalAuditXml(boolean suppressed) {
        String suppressedAttribute = suppressed ? " suppressed=\"true\"" : "";
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <ns2:Audit xmlns:ns2="xmlns://www.fortify.com/schema/audit" version="4.4">
                  <ns2:IssueList>
                    <ns2:Issue instanceId="ISSUE-1" revision="0"%s/>
                  </ns2:IssueList>
                </ns2:Audit>
                """.formatted(suppressedAttribute);
    }
}