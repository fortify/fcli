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

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fortify.cli.aviator._common.config.AviatorConfigManager;
import com.fortify.cli.aviator._common.session.user.cli.mixin.AviatorUserSessionDescriptorSupplier;
import com.fortify.cli.aviator._common.session.user.helper.AviatorUserSessionDescriptor;
import com.fortify.cli.aviator.app.cli.mixin.AviatorAppResolverMixin;
import com.fortify.cli.aviator.audit.DastAuditFPR;
import com.fortify.cli.aviator.audit.DastAuditFprResult;
import com.fortify.cli.aviator.audit.DastAuditFprStatus;
import com.fortify.cli.aviator.config.AviatorLoggerImpl;
import com.fortify.cli.aviator.config.IAviatorLogger;
import com.fortify.cli.aviator.config.TagMappingConfig;
import com.fortify.cli.aviator.grpc.AviatorGrpcClient;
import com.fortify.cli.aviator.grpc.AviatorGrpcClientHelper;
import com.fortify.cli.aviator.grpc.AviatorRequestPolicy;
import com.fortify.cli.aviator.grpc.DastAuditStreamConfig;
import com.fortify.cli.aviator.grpc.DastAuditStreamProcessor;
import com.fortify.cli.aviator.ssc.cli.mixin.AviatorTimeoutMixin;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCAttributeHelper;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCAuditHelper;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCFprFilterHelper;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCFprTransferHelper;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCFprTransferHelper.UploadResult;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCRefreshHelper;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCTagValidator;
import com.fortify.cli.aviator.util.ResourceUtil;
import com.fortify.cli.common.exception.FcliTechnicalException;
import com.fortify.cli.common.fpr.util.FprHandle;
import com.fortify.cli.common.json.producer.IObjectNodeProducer;
import com.fortify.cli.common.json.producer.ObjectNodeProducerApplyFrom;
import com.fortify.cli.common.output.cli.mixin.OutputHelperMixins;
import com.fortify.cli.common.output.transform.IActionCommandResultSupplier;
import com.fortify.cli.common.progress.cli.mixin.ProgressWriterFactoryMixin;
import com.fortify.cli.common.progress.helper.IProgressWriter;
import com.fortify.cli.ssc._common.output.cli.cmd.AbstractSSCJsonNodeOutputCommand;
import com.fortify.cli.ssc.appversion.cli.mixin.SSCAppVersionRefreshOptions;
import com.fortify.cli.ssc.appversion.cli.mixin.SSCAppVersionResolverMixin;
import com.fortify.cli.ssc.appversion.helper.SSCAppVersionDescriptor;

import kong.unirest.UnirestInstance;
import lombok.Getter;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

@Command(name = "audit-dast")
public class AviatorSSCDastAuditCommand extends AbstractSSCJsonNodeOutputCommand implements IActionCommandResultSupplier {
    private static final Logger LOG = LoggerFactory.getLogger(AviatorSSCDastAuditCommand.class);

    @Getter @Mixin private OutputHelperMixins.DetailsNoQuery outputHelper;
    @Mixin private ProgressWriterFactoryMixin progressWriterFactoryMixin;
    @Mixin private SSCAppVersionResolverMixin.RequiredOption appVersionResolver;
    @Mixin private AviatorUserSessionDescriptorSupplier sessionDescriptorSupplier;
    @Mixin private SSCAppVersionRefreshOptions refreshOptions;
    @Mixin private AviatorAppResolverMixin.NameOnlyOption appResolver;
    @Mixin private AviatorTimeoutMixin aviatorTimeout;
    @Option(names = {"--tag-mapping"}) private String tagMapping;

    private String actionResult = "SKIPPED";

    @Override
    protected IObjectNodeProducer getObjectNodeProducer(UnirestInstance unirest) {
        JsonNode result = getJsonNode(unirest);
        return simpleObjectNodeProducerBuilder(ObjectNodeProducerApplyFrom.SPEC)
            .source(result).exitCode(AviatorSSCAuditHelper.getAuditExitCode(result)).build();
    }

    @Override
    public JsonNode getJsonNode(UnirestInstance unirest) {
        Path downloadedFpr = null;
        try (IProgressWriter progressWriter = progressWriterFactoryMixin.create()) {
            var logger = new AviatorLoggerImpl(progressWriter);
            var appVersion = appVersionResolver.getAppVersionDescriptor(unirest);
            var session = sessionDescriptorSupplier.getSessionDescriptor();
            TagMappingConfig tagMappingConfig = loadTagMappingConfig();

            AviatorSSCRefreshHelper.refreshMetricsIfNeeded(
                unirest, appVersion, refreshOptions.isRefresh(), refreshOptions.getRefreshTimeout(), logger);

            downloadedFpr = AviatorSSCFprTransferHelper.downloadCurrentStateFpr(
                unirest, appVersion, logger, progressWriter);

            return processFpr(unirest, appVersion, downloadedFpr, session, logger, tagMappingConfig, progressWriter);
        } catch (RuntimeException e) {
            actionResult = "FAILED";
            throw e;
        } catch (Exception e) {
            actionResult = "FAILED";
            throw new FcliTechnicalException("DAST audit failed", e);
        } finally {
            if (downloadedFpr != null) {
                try {
                    Files.deleteIfExists(downloadedFpr);
                } catch (Exception e) {
                    LOG.warn("WARN: Failed to delete temporary DAST FPR {}", downloadedFpr, e);
                }
            }
        }
    }

    JsonNode processFpr(
            UnirestInstance unirest,
            SSCAppVersionDescriptor appVersion,
            Path downloadedFpr,
            AviatorUserSessionDescriptor session,
            IAviatorLogger logger,
            TagMappingConfig tagMappingConfig,
            IProgressWriter progressWriter) throws Exception {
        DastAuditFprResult result = auditFpr(downloadedFpr, appVersion, session, logger, tagMappingConfig);
        actionResult = result.status().name();
        boolean uploadRequired = result.updatedFile() != null && result.succeeded() > 0;
        ObjectNode output = buildOutput(appVersion, result, null);
        String artifactId = null;
        if (uploadRequired) {
            UploadResult upload;
            try {
                upload = uploadAuditedDastFprToSSC(
                    unirest, appVersion, downloadedFpr, logger, tagMappingConfig, progressWriter);
            } catch (RuntimeException e) {
                if (result.status() != DastAuditFprStatus.TIMEOUT) throw e;
                upload = new UploadResult(null, "Partial-result upload failed: " + e.getMessage());
            }
            AviatorSSCAuditHelper.setUploadResult(output, upload);
            artifactId = upload.artifactId();
            if (artifactId == null && result.status() != DastAuditFprStatus.TIMEOUT) {
                actionResult = AviatorSSCAuditHelper.AUDITED_NOT_UPLOADED;
            }
        }
        if ((!uploadRequired || artifactId != null)
                && (result.status() == DastAuditFprStatus.AUDITED
                    || result.status() == DastAuditFprStatus.SKIPPED)) {
            AviatorSSCAttributeHelper.writeLastDastAuditTimestamp(unirest, appVersion.getVersionId());
        }
        return output;
    }

    private UploadResult uploadAuditedDastFprToSSC(
            UnirestInstance unirest,
            SSCAppVersionDescriptor appVersion,
            Path downloadedFpr,
            IAviatorLogger logger,
            TagMappingConfig tagMappingConfig,
            IProgressWriter progressWriter) {
        validateSSCTagsBeforeUpload(unirest, appVersion, logger, tagMappingConfig);
        logger.progress("Status: Uploading audited DAST FPR to SSC");
        return AviatorSSCFprTransferHelper.uploadEngineSpecificFprBestEffort(
            unirest, appVersion, downloadedFpr, AviatorSSCFprFilterHelper.Engine.DAST, progressWriter, logger);
    }

    DastAuditFprResult auditFpr(
            Path fprPath,
            SSCAppVersionDescriptor appVersion,
            AviatorUserSessionDescriptor session,
            IAviatorLogger logger,
            TagMappingConfig tagMappingConfig) throws Exception {
        String effectiveAppName = appResolver.getAppName() != null ? appResolver.getAppName() : appVersion.getApplicationName();
        var config = DastAuditStreamConfig.builder()
            .token(session.getAviatorToken())
            .applicationName(effectiveAppName)
            .sscApplicationName(appVersion.getApplicationName())
            .sscApplicationVersion(appVersion.getVersionName())
            .build();
        try (var grpcClient = AviatorGrpcClientHelper.createClient(session.getAviatorUrl(), logger, 30, AviatorRequestPolicy.WAIT_FOR_READY);
             var streamProcessor = createStreamProcessor(grpcClient, logger);
             var fprHandle = new FprHandle(fprPath)) {
            return DastAuditFPR.audit(fprHandle, config, tagMappingConfig, (streamConfig, workItems, totalReported) ->
                streamProcessor.process(streamConfig, workItems, totalReported));
        } catch (CompletionException e) {
            throw e.getCause() instanceof Exception exception ? exception : e;
        }
    }

    DastAuditStreamProcessor createStreamProcessor(AviatorGrpcClient grpcClient, IAviatorLogger logger) {
        return new DastAuditStreamProcessor(logger, grpcClient.getDastAuditAsyncStub(), grpcClient.getPingScheduler(),
            grpcClient.getPingIntervalSeconds(), aviatorTimeout.getTimeout());
    }

    ObjectNode buildOutput(
            SSCAppVersionDescriptor appVersion,
            DastAuditFprResult audit,
            String artifactId) {
        ObjectNode result = AviatorSSCAuditHelper.buildResultNode(appVersion, artifactId, audit.status().name());
        AviatorSSCAuditHelper.setDastAuditStats(result, audit);
        return result;
    }

    private TagMappingConfig loadTagMappingConfig() {
        TagMappingConfig tagMappingConfig = tagMapping == null || tagMapping.isBlank()
            ? AviatorConfigManager.getInstance().getDefaultDastTagMappingConfig()
            : ResourceUtil.loadYamlFile(new File(tagMapping), TagMappingConfig.class);
        return tagMappingConfig.resolveForDast();
    }

    private void validateSSCTagsBeforeUpload(UnirestInstance unirest,
            SSCAppVersionDescriptor appVersion, IAviatorLogger logger,
            TagMappingConfig tagMappingConfig) {
        List<String> warnings = AviatorSSCTagValidator.validatePreUpload(
            unirest, appVersion.getVersionId(), tagMappingConfig.getTag_id(),
            tagMappingConfig.getMappedValues(), List.of(), logger);
        LOG.info("DAST tag validation complete. {} warning(s) found.", warnings.size());
    }

    @Override
    public String getActionCommandResult() {
        return actionResult;
    }

    @Override
    public boolean isSingular() {
        return true;
    }
}
