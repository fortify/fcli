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

import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fortify.cli.aviator._common.config.AviatorConfigManager;
import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator._common.exception.AviatorTechnicalException;
import com.fortify.cli.aviator.audit.model.AuditFprOptions;
import com.fortify.cli.aviator.audit.model.AuditOutcome;
import com.fortify.cli.aviator.audit.model.AuditResponse;
import com.fortify.cli.aviator.audit.model.FPRAuditResult;
import com.fortify.cli.aviator.audit.model.ParsedFprData;
import com.fortify.cli.aviator.audit.processor.AuditProcessor;
import com.fortify.cli.aviator.config.TagMappingConfig;
import com.fortify.cli.aviator.util.ResourceUtil;
import com.fortify.cli.common.fpr.Vulnerability;
import com.fortify.cli.common.fpr.filter.FilterSelection;
import com.fortify.cli.common.fpr.filter.FilterSetSelector;
import com.fortify.cli.common.fpr.filter.FilterTemplate;
import com.fortify.cli.common.fpr.filter.TagDefinition;
import com.fortify.cli.common.fpr.model.FPRInfo;
import com.fortify.cli.common.fpr.processor.StreamingFVDLProcessor;
import com.fortify.cli.common.fpr.util.FprHandle;
import com.fortify.cli.common.fpr.utils.ISourceDecoder;

public class AuditFPR {
    private static final Logger LOG = LoggerFactory.getLogger(AuditFPR.class);

    public static FPRAuditResult auditFPR(AuditFprOptions options)
            throws AviatorSimpleException, AviatorTechnicalException {

        LOG.info("Starting FPR audit process for file: {}", options.getFprHandle().getFprPath());
        options.getFprHandle().validate();
        AviatorConfigManager.getInstance();

        // Non-null: AuditFprOptions defaults via @Builder.Default; CLI mixin always supplies a decoder.
        ISourceDecoder sourceDecoder = options.getSourceDecoder();

        // --- STAGE 1: PARSING ---
        ParsedFprData parsedData = prepareAndParseFpr(options.getFprHandle(), sourceDecoder);
        TagMappingConfig tagMappingConfig = loadTagMappingConfig(options.getTagMappingPath());
        validateSastTags(parsedData.fprInfo.getFilterTemplate(), options.getSscPrimaryTagId(), tagMappingConfig);
        Map<String, String> issueCategoryLookup = tagMappingConfig.requiresCategoryForSuppressionEvaluation()
            ? buildIssueCategoryLookup(parsedData.vulnerabilities)
            : Map.of();

        // --- STAGE 2: FILTER SELECTION (DELEGATED) ---
        FilterSelection filterSelection = FilterSetSelector.select(
                parsedData.fprInfo, options.getFilterSetNameOrId(), options.isNoFilterSet(),
                options.getFolderNames()
        );

        // --- STAGE 3: AUDITING ---
        Map<String, AuditResponse> auditResponses = new ConcurrentHashMap<>();
        AuditOutcome auditOutcome = performAviatorAudit(parsedData, auditResponses, filterSelection, options);

        // --- STAGE 4: FINALIZATION ---
        FPRAuditResult result;
        try {
            result = finalizeFprAudit(
                auditOutcome, auditResponses, parsedData.auditProcessor,
                tagMappingConfig, issueCategoryLookup, parsedData.fprInfo, parsedData.streamingFVDLProcessor,
                options.isUseLegacySastStatusForRemediation());
        } catch (RuntimeException e) {
            if (auditOutcome.getTimeoutMessage() == null) throw e;
            throw new AviatorTechnicalException(auditOutcome.getTimeoutMessage()
                + "; failed to write completed SAST audits; no partial FPR uploaded", e);
        }
        if (auditOutcome.getTimeoutMessage() != null) {
            result.setStatus("TIMEOUT");
            result.setMessage(auditOutcome.getTimeoutMessage() + "; " + result.getIssuesSuccessfullyAudited()
                + " completed audits preserved; unfinished issues can be retried");
        }
        return result;
    }

    private static ParsedFprData prepareAndParseFpr(FprHandle fprHandle, ISourceDecoder sourceDecoder) {
        try {
            return AviatorSastFprParser.parse(fprHandle, sourceDecoder);
        } catch (Exception e) {
            LOG.error("A critical error occurred during FPR processing.", e);
            throw new AviatorTechnicalException("Failed to process FPR contents.", e);
        }
    }

    private static TagMappingConfig loadTagMappingConfig(String tagMappingFilePath) {
        TagMappingConfig tagMappingConfig;
        if (tagMappingFilePath != null && !tagMappingFilePath.trim().isEmpty()) {
            LOG.info("Loading user-provided tag mapping from: {}", tagMappingFilePath);
            tagMappingConfig = ResourceUtil.loadYamlFile(new File(tagMappingFilePath), TagMappingConfig.class);
        } else {
            LOG.info("Using default tag mapping configuration.");
            tagMappingConfig = AviatorConfigManager.getInstance().getDefaultTagMappingConfig();
        }

        return tagMappingConfig.resolveForSast();
    }

    static void validateSastTags(FilterTemplate template, String sscPrimaryTagId, TagMappingConfig mapping) {
        String fprPrimaryTagId = template == null ? null : template.getPrimaryTagId();
        if (sscPrimaryTagId != null && (fprPrimaryTagId == null || !sscPrimaryTagId.equalsIgnoreCase(fprPrimaryTagId))) {
            throw new AviatorSimpleException("SSC and FPR primary-tag metadata is missing, ambiguous or mismatched; "
                    + "no audit results written. Download a current FPR after confirming the application's primary tag in SSC");
        }
        List<TagDefinition> targets = template == null || template.getTagDefinitions() == null ? List.of()
                : template.getTagDefinitions().stream()
                        .filter(tag -> mapping.getTag_id() != null && mapping.getTag_id().equalsIgnoreCase(tag.getId())).toList();
        if (targets.size() != 1) {
            throw new AviatorSimpleException("Output mapping tag '" + mapping.getTag_id()
                    + "' is missing or ambiguous in the FPR; specify a valid --tag-mapping");
        }
        TagDefinition target = targets.get(0);
        if (!"LIST".equalsIgnoreCase(target.getValueType()) && !"TEXT".equalsIgnoreCase(target.getValueType())) {
            throw new AviatorSimpleException("FPR output tag '" + mapping.getTag_id()
                    + "' has an unavailable or unsupported value type; output mapping cannot be validated");
        }
        if ("LIST".equalsIgnoreCase(target.getValueType())
                && (target.getValues() == null || !target.getTagValuesAsString().containsAll(mapping.getMappedValues()))) {
            throw new AviatorSimpleException("Output mapping values are not defined for FPR tag '" + mapping.getTag_id()
                    + "'; specify a valid --tag-mapping. Results will not be redirected to the primary tag");
        }
    }

    private static Map<String, String> buildIssueCategoryLookup(List<Vulnerability> vulnerabilities) {
        Map<String, String> issueCategoryLookup = new HashMap<>();
        for (Vulnerability vulnerability : vulnerabilities) {
            String instanceId = vulnerability.getInstanceID();
            if (instanceId != null && !instanceId.isBlank()) {
                issueCategoryLookup.putIfAbsent(instanceId, vulnerability.getCategory());
            }
        }
        return issueCategoryLookup;
    }

    private static AuditOutcome performAviatorAudit(ParsedFprData parsedData, Map<String, AuditResponse> auditResponsesToFill,
            FilterSelection filterSelection, AuditFprOptions options) {
        // Retain one shared source index for language resolution rather than duplicating a resolver snapshot.
        SourceLanguageResolver sourceLanguageResolver =
            new SourceLanguageResolver(parsedData.streamingFVDLProcessor.getFvdlMetadata());

        IssueAuditor issueAuditor = IssueAuditor.builder()
                .vulnerabilities(parsedData.vulnerabilities)
                .auditProcessor(parsedData.auditProcessor)
                .auditIssueMap(parsedData.auditIssueMap)
                .fprInfo(parsedData.fprInfo)
                .filterSelection(filterSelection)
                .sourceLanguageResolver(sourceLanguageResolver)
                .fvdlMetadata(parsedData.streamingFVDLProcessor.getFvdlMetadata())
                .options(options)
                .build();
        return issueAuditor.performAudit(auditResponsesToFill);
    }

    static FPRAuditResult finalizeFprAudit(
            AuditOutcome auditOutcome, Map<String, AuditResponse> auditResponses,
            AuditProcessor auditProcessor, TagMappingConfig tagMappingConfig,
            Map<String, String> issueCategoryLookup, FPRInfo fprInfo, StreamingFVDLProcessor streamingFVDLProcessor) {
        return finalizeFprAudit(auditOutcome, auditResponses, auditProcessor, tagMappingConfig,
                issueCategoryLookup, fprInfo, streamingFVDLProcessor, false);
    }

    static FPRAuditResult finalizeFprAudit(
            AuditOutcome auditOutcome, Map<String, AuditResponse> auditResponses,
            AuditProcessor auditProcessor, TagMappingConfig tagMappingConfig,
            Map<String, String> issueCategoryLookup, FPRInfo fprInfo, StreamingFVDLProcessor streamingFVDLProcessor,
            boolean useLegacySastStatusForRemediation) {

        int totalIssuesToAudit = auditOutcome.getTotalIssuesToAudit();
        int issuesSubmitted = getSubmittedAuditCount(auditResponses);
        if (auditResponses.isEmpty()) {
            if (totalIssuesToAudit == 0) {
                int baselines = auditProcessor.getBaselinedCount();
                if (baselines > 0) {
                    LOG.info("No issues were audited; saving evidence baselines recorded for {} issue(s)", baselines);
                    File baselineFile = auditProcessor.updateAndSaveAuditAndRemediationsXml(
                            Map.of(), tagMappingConfig, issueCategoryLookup, fprInfo,
                            streamingFVDLProcessor.getFvdlMetadata(), false);
                    FPRAuditResult baselineResult = new FPRAuditResult(baselineFile, "SKIPPED",
                            String.format("No issues to audit; recorded evidence baselines for %d issue(s)", baselines),
                            0, 0, issuesSubmitted, 0, Map.of(), 0, Map.of());
                    baselineResult.setEvidenceBaselines(baselines);
                    return baselineResult;
                }
                LOG.info("No issues were audited, skipping update and upload");
            return new FPRAuditResult(null, "SKIPPED", "No issues to audit", 0, totalIssuesToAudit,
                issuesSubmitted, 0, Map.of(), 0, Map.of());
            } else {
                LOG.error("No audit responses received for {} issues", totalIssuesToAudit);
            return new FPRAuditResult(null, "FAILED", "No audit responses received from server", 0, totalIssuesToAudit,
                issuesSubmitted, 0, Map.of(), 0, Map.of());
            }
        }

        long issuesSuccessfullyAudited = auditResponses.values().stream()
                .filter(response -> "SUCCESS".equalsIgnoreCase(response.getStatus()))
                .count();
        Map<String, Integer> skippedByReason = getSkippedAuditReasons(auditResponses, totalIssuesToAudit);
        int issuesSkipped = skippedByReason.values().stream().mapToInt(Integer::intValue).sum();

        String status;
        String message = null;

        status = determineAuditStatus(issuesSuccessfullyAudited, issuesSkipped, totalIssuesToAudit, auditResponses.size());
        if ("SKIPPED".equals(status)) {
            message = String.format("All %d issues were skipped", totalIssuesToAudit);
        } else if ("FAILED".equals(status)) {
            String commonFailureReason = auditResponses.values().stream()
                    .filter(response -> !"SKIPPED".equalsIgnoreCase(response.getStatus()))
                    .map(AuditResponse::getStatusMessage)
                    .filter(msg -> msg != null && !msg.isBlank())
                    .findFirst()
                    .orElse("see logs for details");

            if (commonFailureReason.startsWith("Client-side pre-processing error: ")) {
                commonFailureReason = commonFailureReason.substring("Client-side pre-processing error: ".length());
            }
            message = String.format("No issues were audited (%d skipped; failure details: %s)",
                    issuesSkipped, commonFailureReason);
        }

        File updatedFile = null;
        if (issuesSuccessfullyAudited > 0) {
            updatedFile = auditProcessor.updateAndSaveAuditAndRemediationsXml(
                    auditResponses, tagMappingConfig, issueCategoryLookup, fprInfo,
                    streamingFVDLProcessor.getFvdlMetadata(), useLegacySastStatusForRemediation);
        }
        AuditProcessor.RemediationGenerationMetric remediationGenerationMetric = auditProcessor.getLastRemediationGenerationMetric();

        if (!skippedByReason.isEmpty()) {
            LOG.info("Skipped audit issues by reason: {}", skippedByReason);
        }
        if (!remediationGenerationMetric.skippedByReason().isEmpty()) {
            LOG.info("Skipped audit remediation generation by reason: {}", remediationGenerationMetric.skippedByReason());
        }

        LOG.info("FPR audit process completed with status: {}", status);
        FPRAuditResult result = new FPRAuditResult(updatedFile, status, message, (int) issuesSuccessfullyAudited, totalIssuesToAudit,
            issuesSubmitted, issuesSkipped, skippedByReason, remediationGenerationMetric.skippedRemediations(),
                remediationGenerationMetric.skippedByReason(), remediationGenerationMetric.legacyStatusFallbacks());
        result.setReauditedIssues((int) auditResponses.entrySet().stream()
                .filter(entry -> "SUCCESS".equalsIgnoreCase(entry.getValue().getStatus()) && auditProcessor.isReaudit(entry.getKey()))
                .count());
        result.setEvidenceBaselines(updatedFile != null ? auditProcessor.getBaselinedCount() : 0);
        return result;
    }

    static int getSubmittedAuditCount(Map<String, AuditResponse> auditResponses) {
        return (int) auditResponses.values().stream()
                .filter(AuditResponse::isSubmittedToAviator)
                .count();
    }

    static String determineAuditStatus(long issuesSuccessfullyAudited, int issuesSkipped,
                                       int totalIssuesToAudit, int responseCount) {
        if (issuesSuccessfullyAudited == totalIssuesToAudit) {
            return "AUDITED";
        }
        if (issuesSuccessfullyAudited > 0) {
            return "PARTIALLY_AUDITED";
        }
        if (issuesSkipped == totalIssuesToAudit && responseCount == totalIssuesToAudit) {
            return "SKIPPED";
        }
        return "FAILED";
    }

    static Map<String, Integer> getSkippedAuditReasons(Map<String, AuditResponse> auditResponses, int totalIssuesToAudit) {
        Map<String, Integer> skippedByReason = new LinkedHashMap<>();
        auditResponses.values().stream()
                .filter(response -> "SKIPPED".equalsIgnoreCase(response.getStatus()))
                .map(AuditFPR::getSkippedAuditReason)
                .forEach(reason -> recordSkipped(skippedByReason, reason));
        int missingResponses = Math.max(0, totalIssuesToAudit - auditResponses.size());
        if (missingResponses > 0) {
            skippedByReason.merge("No audit response received", missingResponses, Integer::sum);
        }
        return skippedByReason;
    }

    private static String getSkippedAuditReason(AuditResponse response) {
        return response.getAuditSkipReason().getDisplayMessage();
    }

    private static void recordSkipped(Map<String, Integer> skippedByReason, String reason) {
        skippedByReason.merge(reason, 1, Integer::sum);
    }
}
