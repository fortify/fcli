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
package com.fortify.cli.aviator.ssc.cli.cmd;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fortify.cli.aviator._common.cli.mixin.SourceEncodingsMixin;
import com.fortify.cli.aviator._common.config.AviatorConfigManager;
import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator._common.session.user.cli.mixin.AviatorUserSessionDescriptorSupplier;
import com.fortify.cli.aviator._common.session.user.helper.AviatorUserSessionDescriptor;
import com.fortify.cli.aviator.app.cli.mixin.AviatorAppResolverMixin;
import com.fortify.cli.aviator.audit.AuditFPR;
import com.fortify.cli.aviator.audit.model.AuditFprOptions;
import com.fortify.cli.aviator.audit.model.FPRAuditResult;
import com.fortify.cli.aviator.config.AviatorLoggerImpl;
import com.fortify.cli.aviator.config.TagMappingConfig;
import com.fortify.cli.aviator.ssc.cli.mixin.AviatorTimeoutMixin;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCAttributeHelper;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCAuditHelper;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCAuditHelper.AuditableIssuePresence;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCFprFilterHelper;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCFprTransferHelper;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCFprTransferHelper.UploadResult;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCRefreshHelper;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCTagValidator;
import com.fortify.cli.aviator.util.ResourceUtil;
import com.fortify.cli.common.fpr.util.FprHandle;
import com.fortify.cli.common.json.producer.IObjectNodeProducer;
import com.fortify.cli.common.json.producer.ObjectNodeProducerApplyFrom;
import com.fortify.cli.common.output.cli.mixin.OutputHelperMixins;
import com.fortify.cli.common.output.transform.IActionCommandResultSupplier;
import com.fortify.cli.common.progress.cli.mixin.ProgressWriterFactoryMixin;
import com.fortify.cli.common.progress.helper.IProgressWriter;
import com.fortify.cli.common.rest.unirest.UnexpectedHttpResponseException;
import com.fortify.cli.common.util.DisableTest;
import com.fortify.cli.ssc._common.output.cli.cmd.AbstractSSCJsonNodeOutputCommand;
import com.fortify.cli.ssc._common.rest.ssc.SSCUrls;
import com.fortify.cli.ssc._common.rest.ssc.transfer.SSCFileTransferHelper;
import com.fortify.cli.ssc.appversion.cli.mixin.SSCAppVersionRefreshOptions;
import com.fortify.cli.ssc.appversion.cli.mixin.SSCAppVersionResolverMixin;
import com.fortify.cli.ssc.appversion.helper.SSCAppVersionDescriptor;
import com.fortify.cli.ssc.issue.cli.mixin.SSCIssueFilterSetOptionMixin;
import com.fortify.cli.ssc.issue.helper.SSCIssueFilterSetHelper;

import kong.unirest.UnirestInstance;
import lombok.Getter;
import lombok.SneakyThrows;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

abstract class AbstractAviatorSSCSastAuditCommand extends AbstractSSCJsonNodeOutputCommand
    implements IActionCommandResultSupplier {
    @Getter @Mixin private OutputHelperMixins.DetailsNoQuery outputHelper;
    @Mixin private ProgressWriterFactoryMixin progressWriterFactoryMixin;
    @Mixin private SSCAppVersionResolverMixin.RequiredOption appVersionResolver;
    @Mixin private AviatorUserSessionDescriptorSupplier sessionDescriptorSupplier;
    @Mixin private SSCAppVersionRefreshOptions refreshOptions;
    @Mixin private SSCIssueFilterSetOptionMixin filterSetOptions;
    @Mixin private AviatorAppResolverMixin.NameOnlyOption appResolver;
    @Mixin private AviatorTimeoutMixin aviatorTimeout;
    @Option(names = {"--tag-mapping"}) private String tagMapping;
    @Option(names = {"--no-filterset"}) private boolean noFilterSet;
    @Option(names = {"--folder"}, split = ",") @DisableTest(DisableTest.TestType.MULTI_OPT_PLURAL_NAME) private List<String> folderNames;
    @ArgGroup(exclusive = true, multiplicity = "0..1") private QuotaHandlingArgGroup quotaHandlingArgGroup = new QuotaHandlingArgGroup();
    @Option(names = {"--test-exceeding-quota"}) private boolean testExceedingQuota;
    @Option(names = {"--default-quota-fallback"}) private boolean defaultQuotaFallback;
    @Option(names = {"--force-reaudit"}) private boolean forceReaudit;
    @Option(names = {"--all-issues"}) private boolean allIssues;
    @Mixin private SourceEncodingsMixin sourceEncodingsMixin;
    private static final Logger LOG = LoggerFactory.getLogger(AbstractAviatorSSCSastAuditCommand.class);
    private Long checkedQuotaBefore;
    private String sscPrimaryTagId;

    @Override
    protected IObjectNodeProducer getObjectNodeProducer(UnirestInstance unirest) {
        JsonNode result = getJsonNode(unirest);
        return simpleObjectNodeProducerBuilder(ObjectNodeProducerApplyFrom.SPEC)
            .source(result).exitCode(AviatorSSCAuditHelper.getAuditExitCode(result)).build();
    }

    private static final class QuotaHandlingArgGroup {
        @Option(names = {"--skip-if-exceeding-quota"}) private boolean skipIfExceedingQuota;
        @Option(names = {"--folder-priority-order"}, split = ",")
        @DisableTest(DisableTest.TestType.MULTI_OPT_PLURAL_NAME)
        private List<String> folderPriorityOrder;
    }

    @Override
    @SneakyThrows
    public JsonNode getJsonNode(UnirestInstance unirest) {
        var sessionDescriptor = sessionDescriptorSupplier.getSessionDescriptor();
        Path downloadedFprPath = null;
        try (IProgressWriter progressWriter = progressWriterFactoryMixin.create()) {
            AviatorLoggerImpl logger = new AviatorLoggerImpl(progressWriter);
            SSCAppVersionDescriptor av = appVersionResolver.getAppVersionDescriptor(unirest);

            AviatorSSCRefreshHelper.refreshMetricsIfNeeded(
                unirest, av, refreshOptions.isRefresh(), refreshOptions.getRefreshTimeout(), logger);

            long auditableIssueCount = getPreflightIssueCount(unirest, av, logger);
            if (auditableIssueCount == 0) {
                AviatorSSCAuditHelper.failIfNoSastResults(unirest, av);
            }
            if (auditableIssueCount == 0 && !mayHaveReauditCandidates(unirest, av, logger)) {
                logger.progress("Audit skipped - no auditable issues found matching the specified filters.");
                ObjectNode result = AviatorSSCAuditHelper.buildResultNode(av, null, "SKIPPED");
                AviatorSSCAuditHelper.setOperationMessage(result, "No auditable issues found matching the specified filters");
                recordLastAuditDate(unirest, av);
                return result;
            }

            JsonNode quotaResult = checkQuota(unirest, av, sessionDescriptor, auditableIssueCount, logger);
            if (quotaResult != null) {
                return quotaResult;
            }

            downloadedFprPath = downloadFpr(unirest, av, logger);
            if (downloadedFprPath == null) {
                ObjectNode result = AviatorSSCAuditHelper.buildResultNode(av, null, "SKIPPED");
                AviatorSSCAuditHelper.setOperationMessage(result, "No FPR available to audit");
                return result;
            }

            ObjectNode result = (ObjectNode) processFpr(unirest, av, sessionDescriptor.getAviatorToken(), sessionDescriptor.getAviatorUrl(), logger, downloadedFprPath);
            if (checkedQuotaBefore != null) {
                AviatorSSCAuditHelper.setAvailableQuotaBefore(result, checkedQuotaBefore);
            }
            return result;
        } finally {
            if (downloadedFprPath != null) {
                Files.deleteIfExists(downloadedFprPath);
            }
        }
    }

    String getFilterSetTitleOrId() {
        return filterSetOptions.getFilterSetTitleOrId();
    }

    boolean isNoFilterSet() {
        return noFilterSet;
    }

    /**
     * Quota modes require the full count. Other audits only need a presence check:
     * return an exact zero to skip, or -1 when the total is unknown, including when
     * a candidate was found. This keeps a presence result out of quota comparisons.
     *
     * <p>With --all-issues the count is unknown in quota modes: issues audited by anyone are re-audited when
     * their source code changed, and which ones changed is only known once the FPR has been downloaded. The SSC
     * count cannot include them, so it could be zero or far too low, and the quota check would give the wrong
     * answer. An unknown count makes --skip-if-exceeding-quota skip the audit and --test-exceeding-quota report
     * that the quota could not be checked.
     */
    long getPreflightIssueCount(UnirestInstance unirest, SSCAppVersionDescriptor av, AviatorLoggerImpl logger) {
        if ((isSkipIfExceedingQuota() || testExceedingQuota) && allIssues) {
            logger.progress("Status: With --all-issues the number of issues to re-audit is only known after the FPR "
                    + "has been analyzed, so the quota check cannot count them.");
            return -1;
        }
        TagMappingConfig mapping = loadTagMappingForValidation();
        ArrayNode customTags = fetchCustomTagsForAudit(unirest, av.getVersionId());
        sscPrimaryTagId = AviatorSSCTagValidator.requirePrimaryTag(unirest, av.getVersionId(), customTags);
        AviatorSSCTagValidator.requireValidSastOutput(unirest, av.getVersionId(), mapping.getTag_id(), mapping.getMappedValues(), customTags);
        if (isSkipIfExceedingQuota() || testExceedingQuota) {
            return AviatorSSCAuditHelper.getAuditableIssueCount(
                    unirest, av, logger, isNoFilterSet(), getFilterSetTitleOrId(), folderNames, forceReaudit,
                    mapping.getTag_id(), sscPrimaryTagId);
        }
        AuditableIssuePresence presence = AviatorSSCAuditHelper.getAuditableIssuePresence(
                unirest, av, logger, isNoFilterSet(), getFilterSetTitleOrId(), folderNames, forceReaudit,
                mapping.getTag_id(), sscPrimaryTagId);
        return presence == AuditableIssuePresence.NONE ? 0 : -1;
    }

    private boolean isSkipIfExceedingQuota() {
        return quotaHandlingArgGroup.skipIfExceedingQuota;
    }

    /**
     * An audit with no new issues can still have work to do: already-audited issues whose source code changed are
     * re-audited, and the FPR must be downloaded to know which. That is only possible when Aviator has processed
     * issues, or when --all-issues widens the scope. --force-reaudit already counts Aviator-processed issues.
     * An unknown answer proceeds, so a failed SSC lookup never hides re-audit work.
     */
    boolean mayHaveReauditCandidates(UnirestInstance unirest, SSCAppVersionDescriptor av, AviatorLoggerImpl logger) {
        if (allIssues) {
            return true;
        }
        if (forceReaudit) {
            return false;
        }
        TagMappingConfig mapping = loadTagMappingForValidation();
        return AviatorSSCAuditHelper.getAuditableIssuePresence(
                unirest, av, logger, isNoFilterSet(), getFilterSetTitleOrId(), folderNames, true,
                mapping.getTag_id(), sscPrimaryTagId)
                != AuditableIssuePresence.NONE;
    }

    private List<String> getFolderPriorityOrder() {
        return quotaHandlingArgGroup.folderPriorityOrder;
    }

    /**
     * Checks quota constraints when --skip-if-exceeding-quota or --test-exceeding-quota is active.
     * @return a result JsonNode if the audit should be skipped/reported, or null if the audit should proceed.
     */
    private JsonNode checkQuota(UnirestInstance unirest, SSCAppVersionDescriptor av,
            AviatorUserSessionDescriptor sessionDescriptor,
            long auditableIssueCount, AviatorLoggerImpl logger) {
        if (!isSkipIfExceedingQuota() && !testExceedingQuota) {
            return null;
        }

        String effectiveAppName = appResolver.getAppName() != null ? appResolver.getAppName() : av.getApplicationName();
        long availableQuota = AviatorSSCAuditHelper.getAvailableQuota(
            sessionDescriptor.getAviatorUrl(), sessionDescriptor.getAviatorToken(),
            effectiveAppName, logger);

        // App not found — behavior depends on --default-quota-fallback
        if (availableQuota == AviatorSSCAuditHelper.QUOTA_APP_NOT_FOUND) {
            availableQuota = handleAppNotFound(sessionDescriptor, effectiveAppName, logger);
            if (availableQuota == AviatorSSCAuditHelper.QUOTA_APP_NOT_FOUND) {
                ObjectNode result = AviatorSSCAuditHelper.buildResultNode(av, null, "SKIPPED");
                AviatorSSCAuditHelper.setOperationMessage(result, "Application '" + effectiveAppName + "' not found in Aviator");
                return result;
            }
        }

        // If auditable issue count is unknown (-1), fail closed when quota protection was requested.
        if (auditableIssueCount < 0) {
            if (isSkipIfExceedingQuota()) {
                logger.warn("WARN: Auditable issue count unknown; cannot honor --skip-if-exceeding-quota for %s:%s. Audit skipped.",
                    av.getApplicationName(), av.getVersionName());
                ObjectNode result = AviatorSSCAuditHelper.buildResultNode(av, null, "SKIPPED");
                AviatorSSCAuditHelper.setOperationMessage(result,
                    "Cannot determine issue count; audit skipped per --skip-if-exceeding-quota");
                logger.progress("Audit skipped - issue count unavailable; cannot honor --skip-if-exceeding-quota.");
                return result;
            }
            logger.warn("WARN: Auditable issue count unknown; cannot evaluate --test-exceeding-quota for %s:%s.",
                av.getApplicationName(), av.getVersionName());
            ObjectNode result = AviatorSSCAuditHelper.buildResultNode(av, null, "QUOTA_UNKNOWN");
            AviatorSSCAuditHelper.setOperationMessage(result,
                "Cannot determine issue count; quota check could not be completed");
            logger.progress("Quota check unavailable - issue count unknown; returning QUOTA_UNKNOWN without auditing.");
            return result;
        }

        return evaluateQuota(unirest, av, effectiveAppName, auditableIssueCount, availableQuota, logger);
    }

    /**
     * Handles the case where the application is not found in Aviator.
     * @return the resolved quota (possibly from default), or QUOTA_APP_NOT_FOUND if audit should be skipped.
     */
    private long handleAppNotFound(AviatorUserSessionDescriptor sessionDescriptor,
            String effectiveAppName, AviatorLoggerImpl logger) {
        if (defaultQuotaFallback) {
            logger.progress("Application '%s' not found, using default quota for new applications.", effectiveAppName);
            long defaultQuota = AviatorSSCAuditHelper.getDefaultQuota(
                sessionDescriptor.getAviatorUrl(), sessionDescriptor.getAviatorToken(), logger);
            if (defaultQuota == AviatorSSCAuditHelper.QUOTA_UNKNOWN) {
                if (testExceedingQuota) {
                    // Caller will need to handle this — we return QUOTA_UNKNOWN to signal
                    return AviatorSSCAuditHelper.QUOTA_UNKNOWN;
                }
                if (isSkipIfExceedingQuota()) {
                    logger.warn("WARN: Could not retrieve default quota; cannot honor --skip-if-exceeding-quota. Audit will be skipped.");
                    return AviatorSSCAuditHelper.QUOTA_APP_NOT_FOUND;
                }
                logger.warn("WARN: Could not retrieve default quota, proceeding with audit.");
                return AviatorSSCAuditHelper.QUOTA_UNKNOWN;
            }
            return defaultQuota;
        } else {
            logger.progress("Application '%s' does not exist in Aviator.", effectiveAppName);
            return AviatorSSCAuditHelper.QUOTA_APP_NOT_FOUND;
        }
    }

    /**
     * Evaluates the resolved quota against the auditable issue count and returns
     * a result node if audit should be skipped, or null to proceed with the audit.
     */
    private JsonNode evaluateQuota(UnirestInstance unirest, SSCAppVersionDescriptor av,
            String effectiveAppName, long auditableIssueCount, long availableQuota,
            AviatorLoggerImpl logger) {
        if (availableQuota == AviatorSSCAuditHelper.QUOTA_UNKNOWN) {
            if (testExceedingQuota) {
                ObjectNode result = AviatorSSCAuditHelper.buildResultNode(av, null, "QUOTA_UNKNOWN");
                AviatorSSCAuditHelper.setOperationMessage(result, "Could not retrieve quota for application '" + effectiveAppName + "'");
                return result;
            }
            if (isSkipIfExceedingQuota()) {
                logger.warn("WARN: Could not retrieve quota; cannot honor --skip-if-exceeding-quota for %s:%s. Audit skipped.",
                    av.getApplicationName(), av.getVersionName());
                ObjectNode result = AviatorSSCAuditHelper.buildResultNode(av, null, "SKIPPED");
                AviatorSSCAuditHelper.setOperationMessage(result,
                    "Could not retrieve quota; audit skipped per --skip-if-exceeding-quota");
                return result;
            }
            logger.warn("WARN: Could not retrieve quota for '%s', proceeding with audit.", effectiveAppName);
        } else if (availableQuota >= 0 && auditableIssueCount > availableQuota) {
            checkedQuotaBefore = availableQuota;
            var topCategories = AviatorSSCAuditHelper.getTopUnauditedCategories(unirest, av, logger, 10, forceReaudit);
            String detailedMessage = AviatorSSCAuditHelper.formatQuotaExceededMessage(
                av, auditableIssueCount, availableQuota, topCategories);
            LOG.info(detailedMessage);
            logger.progress("Quota exceeded for %s:%s -- Open issues: %d, Available quota: %d. Audit skipped.",
                av.getApplicationName(), av.getVersionName(), auditableIssueCount, availableQuota);
            return AviatorSSCAuditHelper.buildQuotaExceededResultNode(
                av, auditableIssueCount, availableQuota, topCategories);
        } else if (testExceedingQuota) {
            logger.progress("Quota check passed for %s:%s -- Open issues: %d, Available quota: %s",
                av.getApplicationName(), av.getVersionName(), auditableIssueCount,
                availableQuota < 0 ? "unlimited" : String.valueOf(availableQuota));
            ObjectNode result = AviatorSSCAuditHelper.buildResultNode(av, null, "QUOTA_OK");
            AviatorSSCAuditHelper.setOperationMessage(result, String.format("Quota check passed: %d issues, %s quota available",
                auditableIssueCount, availableQuota < 0 ? "unlimited" : String.valueOf(availableQuota)));
            AviatorSSCAuditHelper.setAvailableQuotaBefore(result, availableQuota);
            return result;
        }
        // Quota was checked and audit is proceeding — capture the value for the final output
        checkedQuotaBefore = availableQuota >= 0 ? availableQuota : null;
        return null;
    }

    @SneakyThrows
    JsonNode processFpr(UnirestInstance unirest, SSCAppVersionDescriptor av, String token, String url,
            AviatorLoggerImpl logger, Path downloadedFprPath) {
        FPRAuditResult auditResult;
        ArrayNode customTags = fetchCustomTagsForAudit(unirest, av.getVersionId());
        String currentPrimaryTagId = AviatorSSCTagValidator.requirePrimaryTag(unirest, av.getVersionId(), customTags);
        if (sscPrimaryTagId != null && !sscPrimaryTagId.equalsIgnoreCase(currentPrimaryTagId)) {
            throw new AviatorSimpleException(
                    "SSC primary tag changed during preflight; no audit performed. Retry with current SSC metadata");
        }
        sscPrimaryTagId = currentPrimaryTagId;
        TagMappingConfig mapping = loadTagMappingForValidation();
        AviatorSSCTagValidator.requireValidSastOutput(unirest, av.getVersionId(), mapping.getTag_id(), mapping.getMappedValues(), customTags);
        boolean useLegacySastStatusForRemediation =
            AviatorSSCTagValidator.shouldUseLegacySastStatus(unirest, av.getVersionId(), logger);

        try (FprHandle fprHandle = new FprHandle(downloadedFprPath)) {
            auditResult = auditFpr(AuditFprOptions.builder()
                    .fprHandle(fprHandle).token(token).url(url)
                    .appVersion(appResolver.getAppName())
                    .sscAppName(av.getApplicationName())
                    .sscAppVersion(av.getVersionName())
                    .sscPrimaryTagId(sscPrimaryTagId)
                    .logger(logger)
                    .tagMappingPath(tagMapping)
                    .filterSetNameOrId(getFilterSetTitleOrId())
                    .noFilterSet(isNoFilterSet())
                    .folderNames(folderNames)
                    .folderPriorityOrder(getFolderPriorityOrder())
                    .forceReaudit(forceReaudit)
                    .allIssues(allIssues)
                    .useLegacySastStatusForRemediation(useLegacySastStatusForRemediation)
                    .aviatorTimeout(aviatorTimeout.getTimeout())
                    .sourceDecoder(sourceEncodingsMixin.getSourceDecoder())
                    .build());
        }

        String action = auditResult.getStatus();
        logger.progress(AviatorSSCAuditHelper.getProgressMessage(auditResult));

        ObjectNode result = AviatorSSCAuditHelper.buildResultNode(av, null, action);
        AviatorSSCAuditHelper.setAuditStats(result, auditResult);
        UploadResult upload = null;
        // A run that only recorded evidence baselines is SKIPPED but still has an FPR to upload
        if (auditResult.getUpdatedFile() != null && !"FAILED".equals(action)
                && (!"SKIPPED".equals(action) || auditResult.getEvidenceBaselines() > 0)) {
            if (auditResult.getLegacyStatusFallbacks() > 0) {
                logger.warn("%s", AviatorSSCTagValidator.legacyStatusFallbackWarning(auditResult.getLegacyStatusFallbacks()));
            }
            try {
                upload = uploadAuditedFprToSSC(unirest, downloadedFprPath, av, logger,
                    AviatorSSCTagValidator.sastStatusValues(useLegacySastStatusForRemediation));
            } catch (RuntimeException e) {
                if (!"TIMEOUT".equals(action)) throw e;
                upload = new UploadResult(null, "Partial-result upload failed: " + e.getMessage());
            }
            AviatorSSCAuditHelper.setUploadResult(result, upload);
        }

        // The date is only written when the run completely evaluated the version and, if an audited FPR
        // was produced, SSC confirmed the upload. Otherwise bulk audit must select the version again.
        if (isAuditRunComplete(auditResult)
                && (auditResult.getUpdatedFile() == null || (upload != null && upload.artifactId() != null))) {
            recordLastAuditDate(unirest, av);
        }

        return result;
    }

    FPRAuditResult auditFpr(AuditFprOptions options) {
        return AuditFPR.auditFPR(options);
    }

    /**
     * A run completely evaluated the version when all issues were audited, or when there was nothing to audit.
     * A run that audited only some issues, for example because the Aviator quota ran out part-way, or that
     * skipped or failed on all of them, is not complete.
     */
    static boolean isAuditRunComplete(FPRAuditResult auditResult) {
        return "AUDITED".equals(auditResult.getStatus())
                || "SKIPPED".equals(auditResult.getStatus()) && auditResult.getTotalIssuesToAudit() == 0;
    }

    /**
     * Records when this version was last completely audited, for bulk audit to compare with the newest scan
     * date. A run limited to some folders or to a non-default filter set, or a quota test, did not look at the
     * whole version.
     */
    private void recordLastAuditDate(UnirestInstance unirest, SSCAppVersionDescriptor av) {
        if (testExceedingQuota || folderNames != null && !folderNames.isEmpty() || !auditsDefaultOrNoFilterSet(unirest, av)) {
            return;
        }
        AviatorSSCAttributeHelper.writeLastSastAuditTimestamp(unirest, av.getVersionId());
    }

    /**
     * Audits normally cover the default filter set, or every issue with --no-filterset. Any other filter set may
     * exclude issues, so the version cannot be recorded as completely audited. If the filter set cannot be
     * resolved, assume it is not the default one.
     */
    boolean auditsDefaultOrNoFilterSet(UnirestInstance unirest, SSCAppVersionDescriptor av) {
        String filterSet = getFilterSetTitleOrId();
        if (filterSet == null || filterSet.isBlank()) {
            return true;
        }
        try {
            var descriptor = new SSCIssueFilterSetHelper(unirest, av.getVersionId()).getDescriptorByTitleOrId(filterSet, false);
            return descriptor != null && descriptor.isDefaultFilterSet();
        } catch (RuntimeException e) {
            LOG.debug("Could not resolve filter set '{}' for version {}", filterSet, av.getVersionId(), e);
            return false;
        }
    }

    /**
     * Validates that SSC has the required custom tags and Analysis tag values
     * before uploading the audited FPR. Emits warnings for any missing tags or
     * values so the user can take corrective action.
     */
    private void validateSSCTagsBeforeUpload(UnirestInstance unirest, SSCAppVersionDescriptor av,
            AviatorLoggerImpl logger, List<String> statusValues) {
        LOG.info("Starting SSC tag validation before FPR upload for app version id={}.", av.getVersionId());
        TagMappingConfig tagMappingConfig = loadTagMappingForValidation();
        ArrayNode customTags = fetchCustomTagsForAudit(unirest, av.getVersionId());
        String currentPrimaryTagId = AviatorSSCTagValidator.requirePrimaryTag(unirest, av.getVersionId(), customTags);
        if (!currentPrimaryTagId.equalsIgnoreCase(sscPrimaryTagId)) {
            throw new AviatorSimpleException(
                    "SSC primary tag changed during audit; audited FPR will not be uploaded. Verify current SSC metadata");
        }
        AviatorSSCTagValidator.requireValidSastOutput(unirest, av.getVersionId(),
                tagMappingConfig.getTag_id(), tagMappingConfig.getMappedValues(), customTags);
        List<String> warnings = AviatorSSCTagValidator.validatePreUpload(
            unirest, av.getVersionId(), null, null, statusValues, logger, customTags);
        LOG.info("Tag validation complete. {} warning(s) found.", warnings.size());
    }

    private ArrayNode fetchCustomTagsForAudit(UnirestInstance unirest, String versionId) {
        try {
            return AviatorSSCTagValidator.fetchCustomTags(unirest, versionId);
        } catch (RuntimeException e) {
            throw new AviatorSimpleException("Cannot determine SSC application version custom tags; "
                    + "verify access to the version's custom tags", e);
        }
    }

    private TagMappingConfig loadTagMappingForValidation() {
        TagMappingConfig tagMappingConfig = tagMapping != null && !tagMapping.isBlank()
                ? ResourceUtil.loadYamlFile(new java.io.File(tagMapping), TagMappingConfig.class)
                : AviatorConfigManager.getInstance().getDefaultTagMappingConfig();
        return tagMappingConfig.resolveForSast();
    }

    private Path downloadFpr(UnirestInstance unirest, SSCAppVersionDescriptor av, AviatorLoggerImpl logger) throws IOException {
        logger.progress("Status: Downloading FPR from SSC for app version: %s:%s (id: %s)", av.getApplicationName(), av.getVersionName(), av.getVersionId());

        String prefix = String.format("aviator_%s_%s_", av.getApplicationName().replaceAll("[^a-zA-Z0-9.-]", "_"), av.getVersionName().replaceAll("[^a-zA-Z0-9.-]", "_"));
        Path tempFpr = Files.createTempFile(prefix, ".fpr");

        try (IProgressWriter progressWriter = progressWriterFactoryMixin.create()) {
            SSCFileTransferHelper.download(
                    unirest,
                    SSCUrls.DOWNLOAD_CURRENT_FPR(av.getVersionId(), true),
                    tempFpr.toFile(),
                    SSCFileTransferHelper.ISSCAddDownloadTokenFunction.ROUTEPARAM_DOWNLOADTOKEN,
                    progressWriter);
            return tempFpr;
        } catch (UnexpectedHttpResponseException e) {
            Files.deleteIfExists(tempFpr);
            if (e.getStatus() == 400) {
                logger.progress("Audit skipped - no FPR available to audit in SSC for app version %s:%s.", av.getApplicationName(), av.getVersionName());
                LOG.info("SSC returned HTTP 400 when downloading FPR for app version id {}. Assuming no FPR is available.", av.getVersionId());
                return null;
            }
            throw e;
        }
    }

    @SneakyThrows
    private UploadResult uploadAuditedFprToSSC(
            UnirestInstance unirest, Path auditedFpr, SSCAppVersionDescriptor av, AviatorLoggerImpl logger,
            List<String> statusValues) {
        try (IProgressWriter progressWriter = progressWriterFactoryMixin.create()) {
            validateSSCTagsBeforeUpload(unirest, av, logger, statusValues);
            return AviatorSSCFprTransferHelper.uploadEngineSpecificFprBestEffort(
                unirest, av, auditedFpr, AviatorSSCFprFilterHelper.Engine.SAST, progressWriter, logger);
        }
    }

    @Override
    public String getActionCommandResult() {
        return "AUDITED";
    }

    @Override
    public boolean isSingular() {
        return true;
    }
}
