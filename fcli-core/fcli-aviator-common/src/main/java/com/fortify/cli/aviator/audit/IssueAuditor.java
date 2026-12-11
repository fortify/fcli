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

import static com.fortify.cli.aviator.util.Constants.DEFAULT_PING_INTERVAL_SECONDS;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fortify.cli.aviator._common.config.AviatorConfigManager;
import com.fortify.cli.aviator._common.exception.AviatorQuotaFilterException;
import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator._common.exception.AviatorStreamTimeoutException;
import com.fortify.cli.aviator._common.exception.AviatorTechnicalException;
import com.fortify.cli.aviator.audit.model.AuditFprOptions;
import com.fortify.cli.aviator.audit.model.AuditOutcome;
import com.fortify.cli.aviator.audit.model.AuditResponse;
import com.fortify.cli.aviator.audit.model.UserPrompt;
import com.fortify.cli.aviator.audit.processor.AuditProcessor;
import com.fortify.cli.aviator.config.TagMappingConfig;
import com.fortify.cli.aviator.grpc.AviatorGrpcClient;
import com.fortify.cli.aviator.grpc.AviatorGrpcClientHelper;
import com.fortify.cli.aviator.grpc.AviatorRequestPolicy;
import com.fortify.cli.aviator.grpc.SastStreamOutcome;
import com.fortify.cli.aviator.util.Constants;
import com.fortify.cli.aviator.util.ResourceUtil;
import com.fortify.cli.common.fpr.Vulnerability;
import com.fortify.cli.common.fpr.filter.Filter;
import com.fortify.cli.common.fpr.filter.FilterSelection;
import com.fortify.cli.common.fpr.filter.FilterSet;
import com.fortify.cli.common.fpr.filter.FolderDefinition;
import com.fortify.cli.common.fpr.filter.TagDefinition;
import com.fortify.cli.common.fpr.filter.VulnerabilityFilterer;
import com.fortify.cli.common.fpr.model.AuditIssue;
import com.fortify.cli.common.fpr.model.FPRInfo;
import com.fortify.cli.common.fpr.model.FVDLMetadata;
import com.fortify.cli.common.fpr.util.StringUtil;
import com.fortify.cli.common.fpr.utils.FileUtils;

import lombok.Builder;


public class IssueAuditor {

    private static final Logger LOG = LoggerFactory.getLogger(IssueAuditor.class);

    public final int MAX_PER_CATEGORY;
    public final int MAX_TOTAL;
    public final String MAX_PER_CATEGORY_EXCEEDED;
    public final String MAX_TOTAL_EXCEEDED;

    public final String SSCApplicationName;
    public final String SSCApplicationVersion;

    private List<Vulnerability> vulnerabilities;
    private List<UserPrompt> userPrompts;
    private final AuditProcessor auditProcessor;
    private final Map<String, AuditIssue> auditIssueMap;
    private final FPRInfo fprInfo;
    private final FilterSelection filterSelection;

    private final String primaryTagId;
    private final String mappedTagId;
    private TagDefinition humanAuditTag;
    private TagDefinition aviatorStatusTag;
    private final SourceLanguageResolver sourceLanguageResolver;
    private final FVDLMetadata fvdlMetadata;
    private final AuditFprOptions options;
    private final Set<String> resultTagIds;
    private final EvidenceFingerprinter fingerprinter;
    private final Map<String, Optional<String>> fingerprintCache = new ConcurrentHashMap<>();

    @Builder
    public IssueAuditor(List<Vulnerability> vulnerabilities, AuditProcessor auditProcessor, Map<String, AuditIssue> auditIssueMap,
            FPRInfo fprInfo, FilterSelection filterSelection, SourceLanguageResolver sourceLanguageResolver,
            FVDLMetadata fvdlMetadata, AuditFprOptions options) {
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(options.getSourceDecoder(), "sourceDecoder");
        this.options = options;
        this.MAX_PER_CATEGORY = Constants.MAX_PER_CATEGORY;
        this.MAX_TOTAL = Constants.MAX_TOTAL;
        this.MAX_PER_CATEGORY_EXCEEDED = Constants.MAX_PER_CATEGORY_EXCEEDED;
        this.MAX_TOTAL_EXCEEDED = Constants.MAX_TOTAL_EXCEEDED;
        this.vulnerabilities = vulnerabilities;
        this.userPrompts = new ArrayList<>();
        this.auditProcessor = auditProcessor;
        this.auditIssueMap = auditIssueMap;
        this.fprInfo = fprInfo;
        this.filterSelection = filterSelection;
        this.SSCApplicationName = options.getSscAppName();
        this.SSCApplicationVersion = options.getSscAppVersion();
        this.sourceLanguageResolver = sourceLanguageResolver;
        this.fvdlMetadata = fvdlMetadata;
        this.primaryTagId = fprInfo.getFilterTemplate() == null ? null : fprInfo.getFilterTemplate().getPrimaryTagId();
        this.mappedTagId = resolveMappedTagId();
        this.resultTagIds = resolveResultTagIds();
        this.fingerprinter = new EvidenceFingerprinter(options.getFprHandle(),
                new FileUtils(options.getSourceDecoder(), fvdlMetadata));
        if (primaryTagId == null) {
            options.getLogger().warn("FPR primary-tag metadata is unavailable or unreliable; "
                    + "preserving set human/unknown tag values conservatively");
        }
    }

    private TagDefinition resolveAviatorPredictionTag() {
        String name = "Aviator prediction";
        String id = "C2D6EC66-CCB3-4FB9-9EE0-0BB02F51008F";

        List<String> values = Arrays.asList(Constants.AVIATOR_NOT_AN_ISSUE, Constants.AVIATOR_REMEDIATION_REQUIRED, Constants.AVIATOR_UNSURE, Constants.AVIATOR_EXCLUDED, Constants.AVIATOR_LIKELY_TP, Constants.AVIATOR_LIKELY_FP);
        return new TagDefinition(name, id, values, false);
    }

    private TagDefinition resolveAviatorStatusTag() {
        String name = "Aviator status";
        String id = "FB7B0462-2C2E-46D9-811A-DCC1F3C83051";

        return new TagDefinition(name, id, Constants.AVIATOR_STATUS_VALUES, false);
    }

    private TagDefinition resolveHumanAuditStatus() {
        String name = "FoD";
        String id = "604f0fbe-b5fe-47cd-a9cb-587ad8ebe93a";

        List<String> values = Arrays.asList(Constants.PENDING_REVIEW, Constants.FALSE_POSITIVE, Constants.EXPLOITABLE, Constants.SUSPICIOUS, Constants.SANITIZED);
        return new TagDefinition(name, id, values, false);
    }

    public AuditOutcome performAudit(Map<String, AuditResponse> auditResponses) {
        String projectName = StringUtil.isEmpty(options.getAppVersion()) ? fprInfo.getBuildId() : options.getAppVersion();
        options.getLogger().progress("Starting audit for project: %s", projectName);

        ConcurrentLinkedDeque<UserPrompt> promptsToAudit = prepareAndFilterPrompts();
        int totalIssuesToAudit = promptsToAudit.size();
        options.getLogger().progress("Final count of issues to be audited: %d", totalIssuesToAudit);
        AuditOutcome outcome = new AuditOutcome(auditResponses, totalIssuesToAudit);

        if (promptsToAudit.isEmpty()) {
            options.getLogger().progress("Audit skipped - no issues to process after filtering.");
        } else {
            try (AviatorGrpcClient client = AviatorGrpcClientHelper.createClient(options.getUrl(), options.getLogger(), DEFAULT_PING_INTERVAL_SECONDS, AviatorRequestPolicy.WAIT_FOR_READY)) {
                CompletableFuture<SastStreamOutcome> future =
                        client.processBatchRequests(promptsToAudit, projectName, fprInfo.getBuildId(), SSCApplicationName,
                            SSCApplicationVersion, options.getToken(), options.getFprHandle(),
                            options.getFolderPriorityOrder(), options.getSourceDecoder(), fvdlMetadata, options.getAviatorTimeout());
                outcome = collectAuditOutcome(future, auditResponses, totalIssuesToAudit);
            }
        }

        return outcome;
    }

    AuditOutcome collectAuditOutcome(CompletableFuture<SastStreamOutcome> future,
            Map<String, AuditResponse> auditResponses, int totalIssuesToAudit) {
        String timeoutMessage = null;
        try {
            SastStreamOutcome streamOutcome = future.get();
            if (streamOutcome instanceof SastStreamOutcome.Failed failed) {
                boolean hasUsableSuccess = failed.responses().values().stream().anyMatch(response ->
                        "SUCCESS".equalsIgnoreCase(response.getStatus())
                                && response.getAuditResult() != null
                                && !StringUtil.isEmpty(response.getAuditResult().getTagValue()));
                if (!hasUsableSuccess) {
                    throw failed.failure();
                }
                LOG.debug("Audit stream failure details", failed.failure());
                options.getLogger().warn(
                        "WARN: Audit stream failed. Received responses: %d. Remaining responses are unavailable.",
                        failed.responses().size());
            } else {
                options.getLogger().progress("Audit stream completed");
            }
            auditResponses.putAll(streamOutcome.responses());
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof AviatorStreamTimeoutException timeout) {
                var partial = timeout.getPartialResult(AuditOutcome.class);
                partial.getAuditResponses().values().forEach(response -> auditResponses.put(response.getIssueId(), response));
                timeoutMessage = "TIMEOUT: " + timeout.getMessage();
                options.getLogger().error("%s; preserving %d completed audits", timeoutMessage, auditResponses.size());
            } else if (cause instanceof AviatorQuotaFilterException) {
                options.getLogger().progress("All issues filtered out due to quota constraints: %s", cause.getMessage());
                totalIssuesToAudit = 0;
            } else if (cause instanceof AviatorSimpleException) {
                throw (AviatorSimpleException) cause;
            } else if (cause instanceof AviatorTechnicalException) {
                throw (AviatorTechnicalException) cause;
            } else {
                throw new AviatorTechnicalException("Unexpected error during audit execution", cause);
            }
        } catch (InterruptedException e) {
            options.getLogger().error("Audit failed due to interruption");
            Thread.currentThread().interrupt();
            throw new AviatorTechnicalException("Audit interrupted", e);
        }
        var outcome = new AuditOutcome(auditResponses, totalIssuesToAudit);
        outcome.setTimeoutMessage(timeoutMessage);
        return outcome;
    }

    private ConcurrentLinkedDeque<UserPrompt> prepareAndFilterPrompts() {
        aviatorStatusTag = resolveAviatorStatusTag();
        humanAuditTag = resolveHumanAuditStatus();

        FilterSet activeFilterSet = filterSelection.getActiveFilterSet();
        List<Vulnerability> filteredVulnerabilities;

        if (activeFilterSet != null) {
            filteredVulnerabilities = filterVulnerabilities(this.vulnerabilities, activeFilterSet);
        } else {
            LOG.info("No active filter set. All applicable issues will be considered.");
            filteredVulnerabilities = new ArrayList<>(this.vulnerabilities);
        }

        // Convert the filtered vulnerabilities to UserPrompts
        List<UserPrompt> prompts = filteredVulnerabilities.stream()
            .map(vulnerability -> IssueObjBuilder.buildIssueObj(vulnerability, sourceLanguageResolver))
                .collect(Collectors.toList());

        // Apply secondary checks (like 'isAudited')
        List<UserPrompt> promptsToAudit = prompts.stream()
                .filter(this::shouldInclude)
                .collect(Collectors.toList());

        // Already-audited issues whose source evidence changed since they were last audited
        Set<String> includedIds = promptsToAudit.stream().map(IssueAuditor::instanceId).collect(Collectors.toSet());
        List<UserPrompt> reauditPrompts = selectReauditPrompts(prompts, includedIds);
        Set<String> reauditIds = reauditPrompts.stream().map(IssueAuditor::instanceId).collect(Collectors.toSet());
        promptsToAudit.addAll(reauditPrompts);

        promptsToAudit.forEach(prompt -> {
            prompt.setReaudit(reauditIds.contains(instanceId(prompt)) || isAviatorWork(auditIssue(prompt)));
            if (auditProcessor != null) {
                fingerprintFor(prompt).ifPresent(fingerprint ->
                        auditProcessor.registerEvidenceFingerprint(instanceId(prompt), fingerprint));
            }
        });

        return promptsToAudit.stream().collect(Collectors.toCollection(ConcurrentLinkedDeque::new));
    }

    private static String instanceId(UserPrompt userPrompt) {
        return userPrompt.getIssueData().getInstanceID();
    }

    private Optional<String> fingerprintFor(UserPrompt userPrompt) {
        return fingerprintCache.computeIfAbsent(instanceId(userPrompt),
                id -> fingerprinter.compute(userPrompt.getStackTrace()));
    }

    /**
     * Finds already-audited issues whose source evidence changed since the stored fingerprint was recorded and
     * returns them for auditing again. Issues that have no usable stored fingerprint get one recorded now instead
     * of being re-audited, so only changes made after the fingerprint was first recorded trigger a re-audit.
     */
    private List<UserPrompt> selectReauditPrompts(List<UserPrompt> candidates, Set<String> includedIds) {
        List<UserPrompt> selected = new ArrayList<>();
        int baselined = 0;
        int unchanged = 0;
        int unavailable = 0;
        int notEligible = 0;
        for (UserPrompt prompt : candidates) {
            String id = instanceId(prompt);
            AuditIssue auditIssue = auditIssueMap.get(id);
            if (includedIds.contains(id) || auditIssue == null) {
                continue;
            }
            if (!isReauditEligible(auditIssue)) {
                notEligible++;
                continue;
            }
            Optional<String> current = fingerprintFor(prompt);
            String stored = auditIssue.getTags() == null ? null
                    : auditIssue.getTags().get(Constants.AVIATOR_SOURCE_FINGERPRINT_TAG_ID);
            switch (ReauditClassifier.classify(current, stored)) {
                case UNAVAILABLE -> unavailable++;
                case SKIP -> unchanged++;
                case BASELINE -> {
                    if (auditProcessor != null && auditProcessor.writeBaselineFingerprint(id, current.get())) {
                        baselined++;
                    }
                }
                case REAUDIT -> {
                    selected.add(prompt);
                    if (auditProcessor != null) {
                        auditProcessor.registerReaudit(id, previousVerdict(auditIssue));
                    }
                }
            }
        }
        LOG.info("Re-audit on code change: {} changed, {} baselined, {} unchanged, {} not eligible, {} without readable source",
                selected.size(), baselined, unchanged, notEligible, unavailable);
        if (!selected.isEmpty() || baselined > 0) {
            options.getLogger().progress("Re-audit on code change: %d issue(s) changed since their last audit, "
                    + "%d issue(s) had their source baseline recorded.", selected.size(), baselined);
        }
        return selected;
    }

    private boolean isReauditEligible(AuditIssue auditIssue) {
        if (auditIssue.getTags() != null
                && Constants.AVIATOR_EXCLUDED.equalsIgnoreCase(auditIssue.getTags().get(Constants.AVIATOR_PREDICTION_TAG_ID))) {
            return false; // skipped by the issue limits: it never received a verdict to re-audit
        }
        return options.isAllIssues() || (isAviatorWork(auditIssue) && !hasHumanTriage(auditIssue));
    }

    private String previousVerdict(AuditIssue auditIssue) {
        Map<String, String> tags = auditIssue.getTags();
        if (tags == null) {
            return "";
        }
        String prediction = tags.get(Constants.AVIATOR_PREDICTION_TAG_ID);
        if (!StringUtil.isEmpty(prediction)) {
            return prediction;
        }
        for (String tagId : resultTagIds) {
            if (isResultTagSet(auditIssue, tagId)) {
                return tags.get(tagId);
            }
        }
        return "";
    }


    private boolean shouldInclude(UserPrompt userPrompt) {
        AuditIssue auditIssue = auditIssue(userPrompt);
        if (hasHumanTriage(auditIssue)) {
            LOG.debug("Skipping suppressed or human-triaged issue ID: {}", userPrompt.getIssueData().getInstanceID());
            return false;
        }
        if (options.isForceReaudit()) {
            if (isAviatorWork(auditIssue)) {
                LOG.debug("Including previously processed Aviator issue for force re-audit: {}",
                        userPrompt.getIssueData().getInstanceID());
                return true;
            }
        }

        if (isAudited(userPrompt)) {
            LOG.debug("Skipping already audited issue ID: {}", userPrompt.getIssueData().getInstanceID());
            return false;
        }

        if (humanAuditTag != null && isManuallyAudited(auditIssue)) {
            LOG.debug("Skipping because already manually audited: {}", userPrompt.getIssueData().getInstanceID());
            return false;
        }

        if (aviatorStatusTag != null && isProcessedByAviator(auditIssue)) {
            LOG.debug("Skipping already processed by Aviator: {}", userPrompt.getIssueData().getInstanceID());
            return false;
        }

        return true;
    }

    private AuditIssue auditIssue(UserPrompt userPrompt) {
        return auditIssueMap.get(userPrompt.getIssueData().getInstanceID());
    }

    private static boolean isManuallyAudited(AuditIssue auditIssue) {
        if (auditIssue == null || auditIssue.getTags() == null) {
            return false;
        }
        return !StringUtil.isPendingReviewValue(auditIssue.getTags().get(Constants.FOD_TAG_ID));
    }

    private boolean isProcessedByAviator(AuditIssue auditIssue) {
        if (auditIssue == null || auditIssue.getTags() == null) {
            return false;
        }
        return Constants.isAviatorStatus(auditIssue.getTagValue(Constants.AVIATOR_STATUS_TAG_ID));
    }

    private boolean hasHumanTriage(AuditIssue auditIssue) {
        if (auditIssue == null) {
            return false;
        }
        if (auditIssue.isSuppressed()
                && !Constants.isAviatorAuditUsername(lastWriterUsername(auditIssue, Constants.SUPPRESSED_TAG_ID))) {
            return true;
        }
        Set<String> triageTagIds = primaryTagId == null ? new LinkedHashSet<>(resultTagIds)
                : new LinkedHashSet<>(List.of(primaryTagId, Constants.AUDITOR_STATUS_TAG_ID, Constants.FOD_TAG_ID));
        if (primaryTagId == null && auditIssue.getTags() != null) {
            triageTagIds.addAll(auditIssue.getTags().keySet());
            triageTagIds.removeIf(tagId -> Constants.AVIATOR_STATUS_TAG_ID.equalsIgnoreCase(tagId)
                    || Constants.AVIATOR_PREDICTION_TAG_ID.equalsIgnoreCase(tagId)
                    || Constants.AVIATOR_EXPECTED_OUTCOME_TAG_ID.equalsIgnoreCase(tagId)
                    || Constants.AVIATOR_SOURCE_FINGERPRINT_TAG_ID.equalsIgnoreCase(tagId));
        } else if (!StringUtil.isEmpty(mappedTagId)) {
            triageTagIds.add(mappedTagId);
        }
        for (String tagId : triageTagIds) {
            if (!isResultTagSet(auditIssue, tagId)) {
                continue;
            }
            String username = lastWriterUsername(auditIssue, tagId);
            if (Constants.isAviatorAuditUsername(username)) {
                continue;
            }
            if (StringUtil.isEmpty(username)) {
                options.getLogger().warn("Skipping issue '%s': set triage tag '%s' has an unknown writer; "
                        + "an Aviator processed marker does not establish ownership", auditIssue.getInstanceId(), tagId);
            }
            return true;
        }
        return false;
    }

    private boolean isAviatorWork(AuditIssue auditIssue) {
        if (isProcessedByAviator(auditIssue)) {
            return true;
        }
        for (String tagId : resultTagIds) {
            if (isResultTagSet(auditIssue, tagId) && Constants.isAviatorAuditUsername(lastWriterUsername(auditIssue, tagId))) {
                return true;
            }
        }
        return false;
    }

    private boolean isResultTagSet(AuditIssue auditIssue, String tagId) {
        if (auditIssue == null) {
            return false;
        }
        return !StringUtil.isPendingReviewValue(auditIssue.getTagValue(tagId));
    }

    private String lastWriterUsername(AuditIssue auditIssue, String tagId) {
        String username = auditIssue.getLastTagUsername(tagId);
        return StringUtil.isEmpty(username) ? null : username;
    }

    private Set<String> resolveResultTagIds() {
        Set<String> tagIds = new LinkedHashSet<>(List.of(
                Constants.ANALYSIS_TAG_ID, Constants.AUDITOR_STATUS_TAG_ID, Constants.FOD_TAG_ID));
        if (primaryTagId != null) {
            tagIds.add(primaryTagId);
        }
        if (!StringUtil.isEmpty(mappedTagId)) {
            tagIds.add(mappedTagId);
        }
        return tagIds;
    }

    private String resolveMappedTagId() {
        String tagMappingPath = options.getTagMappingPath();
        TagMappingConfig config;
        if (tagMappingPath == null || tagMappingPath.isBlank()) {
            config = AviatorConfigManager.getInstance().getDefaultTagMappingConfig();
        } else {
            try {
                config = ResourceUtil.loadYamlFile(new File(tagMappingPath), TagMappingConfig.class);
            } catch (Exception e) {
                throw new AviatorTechnicalException("Could not read tag mapping file " + tagMappingPath, e);
            }
            if (config == null) {
                throw new AviatorSimpleException("Empty tag mapping configuration: " + tagMappingPath);
            }
        }
        return config.getSast() != null && config.getSast().getTag_id() != null
                ? config.getSast().getTag_id() : config.getTag_id();
    }

    private boolean isAudited(UserPrompt userPrompt) {
        String issueId = userPrompt.getIssueData().getInstanceID();
        AuditIssue auditIssue = auditIssueMap.get(issueId);

        if (auditIssue == null) return false;

        Map<String, String> tags = auditIssue.getTags();
        if (tags == null) return false;

        String auditorStatusTag = Constants.AUDITOR_STATUS_TAG_ID;

        String auditorStatusValue = tags.get(auditorStatusTag);
        if (!StringUtil.isPendingReviewValue(auditorStatusValue)) {
            return true;
        }

        String aviatorExpectedOutcome = Constants.AVIATOR_EXPECTED_OUTCOME_TAG_ID;

        if (auditIssueMap.containsKey(issueId)) {
            if (auditIssue.isSuppressed()){
                return true;
            }
            if (tags.containsKey(aviatorExpectedOutcome)) {
                return true;
            }

            String triageTagId = primaryTagId == null ? Constants.ANALYSIS_TAG_ID : primaryTagId;
            if (!StringUtil.isPendingReviewValue(auditIssue.getTagValue(triageTagId))) {
                return true;
            }
        }
        return false;
    }

    private List<Vulnerability> filterVulnerabilities(List<Vulnerability> allVulnerabilities, FilterSet fs) {
        List<String> targetFolderNames = filterSelection.getTargetFolderNames();

        List<Filter> folderFilters = fs.getFilters().stream()
            .filter(f -> "setFolder".equalsIgnoreCase(f.getAction()))
            .collect(Collectors.toList());

        List<Filter> hideFilters = fs.getFilters().stream()
            .filter(f -> "hide".equalsIgnoreCase(f.getAction()))
            .collect(Collectors.toList());

        Map<String, List<Vulnerability>> folderContents = new HashMap<>();

        // 1. Process "setFolder" filters
        if (folderFilters.isEmpty()) {
            folderContents.put("Default", new ArrayList<>(allVulnerabilities));
        } else {
            for (Filter folderFilter : folderFilters) {
                List<Vulnerability> matches = VulnerabilityFilterer.filter(allVulnerabilities, folderFilter.getQuery());
                folderContents.computeIfAbsent(folderFilter.getActionParam(), k -> new ArrayList<>()).addAll(matches);
            }
        }

        // 2. Process "hide" filters
        for (Filter hideFilter : hideFilters) {
            for (List<Vulnerability> folderList : folderContents.values()) {
                if (folderList.isEmpty()) continue;

                List<Vulnerability> toHide = VulnerabilityFilterer.filter(folderList, hideFilter.getQuery());
                if (!toHide.isEmpty()) {
                    folderList.removeAll(toHide);
                }
            }
        }

        // 3. Selection Logic (Flatten all or select specific folders)
        if (!filterSelection.isFilteringByFolder()) {
            List<Vulnerability> result = folderContents.values().stream()
                .flatMap(List::stream)
                .distinct()
                .collect(Collectors.toList());
            options.getLogger().info("FilterSet '{}' applied. {} of {} total vulnerabilities remain.", fs.getTitle(), result.size(), allVulnerabilities.size());
            return result;
        } else {
            Set<String> targetFolderIds = fs.getFolderDefinitions().stream()
                .filter(fd -> targetFolderNames.stream().anyMatch(name -> name.equalsIgnoreCase(fd.getName())))
                .map(FolderDefinition::getId)
                .collect(Collectors.toSet());

            if (targetFolderIds.isEmpty()) {
                String available = fs.getFolderDefinitions().stream().map(FolderDefinition::getName).collect(Collectors.joining("', '", "'", "'"));
                throw new AviatorSimpleException("Folder(s) not found in FilterSet '"+fs.getTitle()+"'. Available folders: "+available);
            }

            List<Vulnerability> result = folderContents.entrySet().stream()
                .filter(entry -> targetFolderIds.contains(entry.getKey()))
                .flatMap(entry -> entry.getValue().stream())
                .distinct()
                .collect(Collectors.toList());

            options.getLogger().info("Filtered by folder(s) '{}'. {} vulnerabilities remain.", targetFolderNames, result.size());
            return result;
        }
    }
}
