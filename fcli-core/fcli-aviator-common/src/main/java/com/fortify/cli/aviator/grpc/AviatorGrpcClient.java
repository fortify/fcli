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
package com.fortify.cli.aviator.grpc;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fortify.aviator.application.Application;
import com.fortify.aviator.application.ApplicationById;
import com.fortify.aviator.application.ApplicationByTenantName;
import com.fortify.aviator.application.ApplicationList;
import com.fortify.aviator.application.ApplicationResponseMessage;
import com.fortify.aviator.application.ApplicationServiceGrpc;
import com.fortify.aviator.application.CreateApplicationRequest;
import com.fortify.aviator.application.GetApplicationByTokenRequest;
import com.fortify.aviator.application.GetDefaultQuotaRequest;
import com.fortify.aviator.application.GetDefaultQuotaResponse;
import com.fortify.aviator.application.UpdateApplicationRequest;
import com.fortify.aviator.application.ValidateAdminSessionRequest;
import com.fortify.aviator.dastaudit.DastAuditServiceGrpc;
import com.fortify.aviator.dastentitlement.DastEntitlement;
import com.fortify.aviator.dastentitlement.DastEntitlementServiceGrpc;
import com.fortify.aviator.dastentitlement.ListDastEntitlementsByTenantRequest;
import com.fortify.aviator.dastentitlement.ListDastEntitlementsByTenantResponse;
import com.fortify.aviator.entitlement.Entitlement;
import com.fortify.aviator.entitlement.EntitlementServiceGrpc;
import com.fortify.aviator.entitlement.ListEntitlementsByTenantRequest;
import com.fortify.aviator.entitlement.ListEntitlementsByTenantResponse;
import com.fortify.aviator.grpc.AuditorServiceGrpc;
import com.fortify.aviator.grpc.CorrelationServiceGrpc;
import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator._common.exception.AviatorTechnicalException;
import com.fortify.cli.aviator.audit.model.UserPrompt;
import com.fortify.cli.aviator.config.AviatorTimeout;
import com.fortify.cli.aviator.config.IAviatorLogger;
import com.fortify.cli.aviator.util.Constants;
import com.fortify.cli.common.fpr.model.FVDLMetadata;
import com.fortify.cli.common.fpr.util.FprHandle;
import com.fortify.cli.common.fpr.util.StringUtil;
import com.fortify.cli.common.fpr.utils.ISourceDecoder;
import com.fortify.grpc.token.DeleteTokenRequest;
import com.fortify.grpc.token.DeleteTokenResponse;
import com.fortify.grpc.token.ListTokensByDeveloperRequest;
import com.fortify.grpc.token.ListTokensRequest;
import com.fortify.grpc.token.ListTokensResponse;
import com.fortify.grpc.token.RevokeTokenRequest;
import com.fortify.grpc.token.RevokeTokenResponse;
import com.fortify.grpc.token.TokenGenerationRequest;
import com.fortify.grpc.token.TokenGenerationResponse;
import com.fortify.grpc.token.TokenServiceGrpc;
import com.fortify.grpc.token.TokenValidationRequest;
import com.fortify.grpc.token.TokenValidationResponse;
import com.fortify.grpc.token.ValidateUserTokenRequest;

import io.grpc.ManagedChannel;

public class AviatorGrpcClient implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AviatorGrpcClient.class);

    private final IAviatorLogger logger;
    private final ManagedChannel channel;
    private final AuditorServiceGrpc.AuditorServiceStub asyncStub;
    private final ApplicationServiceGrpc.ApplicationServiceBlockingStub blockingStub;
    private final TokenServiceGrpc.TokenServiceBlockingStub tokenServiceBlockingStub;
    private final EntitlementServiceGrpc.EntitlementServiceBlockingStub entitlementServiceBlockingStub;
    private final DastEntitlementServiceGrpc.DastEntitlementServiceBlockingStub dastEntitlementServiceBlockingStub;
    private final CorrelationServiceGrpc.CorrelationServiceStub correlationAsyncStub;
    private final DastAuditServiceGrpc.DastAuditServiceStub dastAuditAsyncStub;
    private final long defaultTimeoutSeconds;
    private final java.util.concurrent.ExecutorService processingExecutor;
    private final long pingIntervalSeconds;
    private final java.util.concurrent.ScheduledExecutorService pingScheduler;
    final AtomicBoolean isShutdown = new AtomicBoolean(false);
    private final Object streamProcessorsLock = new Object();
    private final Set<AviatorStreamProcessor> activeStreamProcessors = new HashSet<>();

    /** Fail-fast clients require a connection context for error messages. */
    AviatorGrpcClient(ManagedChannel channel, long defaultTimeoutSeconds, IAviatorLogger logger, long pingIntervalSeconds,
            AviatorRequestPolicy requestPolicy, AviatorConnectionContext connectionContext) {
        this(channel, defaultTimeoutSeconds, logger, pingIntervalSeconds, requestPolicy, connectionContext, createPingScheduler());
    }

    AviatorGrpcClient(ManagedChannel channel, long defaultTimeoutSeconds, IAviatorLogger logger, long pingIntervalSeconds,
            AviatorRequestPolicy requestPolicy, AviatorConnectionContext connectionContext,
            ScheduledExecutorService pingScheduler) {
        LOG.debug("Initializing AviatorGrpcClient with ManagedChannel");
        Objects.requireNonNull(requestPolicy, "requestPolicy");
        this.logger = logger;
        this.channel = channel;
        this.asyncStub = AuditorServiceGrpc.newStub(channel).withCompression("gzip").withMaxInboundMessageSize(Constants.MAX_MESSAGE_SIZE).withMaxOutboundMessageSize(Constants.MAX_MESSAGE_SIZE).withWaitForReady();
        this.blockingStub = requestPolicy.configureNewStub(ApplicationServiceGrpc.newBlockingStub(channel)
            .withCompression("gzip").withMaxInboundMessageSize(Constants.MAX_MESSAGE_SIZE)
            .withMaxOutboundMessageSize(Constants.MAX_MESSAGE_SIZE), connectionContext);
        this.tokenServiceBlockingStub = requestPolicy.configureNewStub(TokenServiceGrpc.newBlockingStub(channel)
            .withCompression("gzip").withMaxInboundMessageSize(Constants.MAX_MESSAGE_SIZE)
            .withMaxOutboundMessageSize(Constants.MAX_MESSAGE_SIZE), connectionContext);
        this.entitlementServiceBlockingStub = requestPolicy.configureNewStub(EntitlementServiceGrpc.newBlockingStub(channel)
            .withCompression("gzip").withMaxInboundMessageSize(Constants.MAX_MESSAGE_SIZE)
            .withMaxOutboundMessageSize(Constants.MAX_MESSAGE_SIZE), connectionContext);
        this.dastEntitlementServiceBlockingStub = requestPolicy.configureNewStub(DastEntitlementServiceGrpc.newBlockingStub(channel)
            .withCompression("gzip").withMaxInboundMessageSize(Constants.MAX_MESSAGE_SIZE)
            .withMaxOutboundMessageSize(Constants.MAX_MESSAGE_SIZE), connectionContext);
        this.correlationAsyncStub = CorrelationServiceGrpc.newStub(channel).withCompression("gzip").withMaxInboundMessageSize(Constants.MAX_MESSAGE_SIZE).withMaxOutboundMessageSize(Constants.MAX_MESSAGE_SIZE).withWaitForReady();
        this.dastAuditAsyncStub = DastAuditServiceGrpc.newStub(channel)
            .withCompression("gzip")
            .withMaxInboundMessageSize(Constants.MAX_MESSAGE_SIZE)
            .withMaxOutboundMessageSize(Constants.MAX_MESSAGE_SIZE)
            .withWaitForReady();
        this.defaultTimeoutSeconds = defaultTimeoutSeconds;
        this.processingExecutor = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "aviator-client-processing-" + r.hashCode());
            t.setDaemon(true);
            return t;
        });
        this.pingIntervalSeconds = pingIntervalSeconds;
        this.pingScheduler = Objects.requireNonNull(pingScheduler, "pingScheduler");
    }

    private static ScheduledExecutorService createPingScheduler() {
        return new ClientScheduler(r -> {
            Thread t = new Thread(r, "aviator-client-ping-" + r.hashCode());
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Processes SAST requests, returning received responses and explicit stream completion or failure.
     * Quota filtering, interruption and unexpected local failures complete the future exceptionally.
     *
     * @return the stream outcome; normal stream completion does not imply every audit succeeded
     */
    public CompletableFuture<SastStreamOutcome> processBatchRequests(Queue<UserPrompt> requests, String projectName,
            String FPRBuildId, String SSCApplicationName, String SSCApplicationVersion, String token, FprHandle fprHandle,
            List<String> customPriorityOrder, ISourceDecoder sourceDecoder, FVDLMetadata fvdlMetadata) {
        return processBatchRequests(requests, projectName, FPRBuildId, SSCApplicationName, SSCApplicationVersion,
                token, fprHandle, customPriorityOrder, sourceDecoder, fvdlMetadata, AviatorTimeout.DEFAULT);
    }

    /**
     * Processes SAST requests with one overall deadline across initialization and recovery attempts.
     * Timeout failures retain a detached snapshot of completed audits.
     */
    public CompletableFuture<SastStreamOutcome> processBatchRequests(Queue<UserPrompt> requests, String projectName,
            String FPRBuildId, String SSCApplicationName, String SSCApplicationVersion, String token, FprHandle fprHandle,
            List<String> customPriorityOrder, ISourceDecoder sourceDecoder, FVDLMetadata fvdlMetadata, Duration streamTimeout) {
        AviatorStreamProcessor processor = new AviatorStreamProcessor(this, logger, asyncStub, processingExecutor, pingScheduler,
                pingIntervalSeconds, defaultTimeoutSeconds, fprHandle, sourceDecoder, fvdlMetadata, streamTimeout);
        synchronized (streamProcessorsLock) {
            if (isShutdown.get()) {
                processor.close();
                return CompletableFuture.failedFuture(new AviatorTechnicalException("Audit stream closed"));
            }
            activeStreamProcessors.add(processor);
        }
        CompletableFuture<SastStreamOutcome> future;
        try {
            future = processor.processBatchRequests(requests, projectName, FPRBuildId,
                    SSCApplicationName, SSCApplicationVersion, token, customPriorityOrder);
        } catch (RuntimeException e) {
            processor.close();
            synchronized (streamProcessorsLock) {
                activeStreamProcessors.remove(processor);
            }
            throw e;
        }
        future.whenComplete((res, th) -> {
            processor.close();
            synchronized (streamProcessorsLock) {
                activeStreamProcessors.remove(processor);
            }
        });
        return future.exceptionally(ex -> {
            Throwable cause = (ex instanceof CompletionException || ex instanceof ExecutionException) && ex.getCause() != null ? ex.getCause() : ex;
            if (cause instanceof AviatorSimpleException) throw (AviatorSimpleException) cause;
            if (cause instanceof AviatorTechnicalException) throw (AviatorTechnicalException) cause;
            throw new AviatorTechnicalException("Processing FPR failed", cause);
        });
    }

    @Override
    public void close() {
        LOG.debug("Closing client...");
        List<AviatorStreamProcessor> processorsToClose;
        synchronized (streamProcessorsLock) {
            isShutdown.set(true);
            processorsToClose = List.copyOf(activeStreamProcessors);
        }
        processorsToClose.forEach(AviatorStreamProcessor::close);
        if (pingScheduler instanceof ClientScheduler scheduler) scheduler.closeStreams();
        if (channel != null && !channel.isShutdown()) {
            try {
                channel.shutdown().awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                LOG.warn("WARN: Interrupted during channel shutdown");
            } finally {
                processingExecutor.shutdown();
                try {
                    if (!processingExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                        processingExecutor.shutdownNow();
                        LOG.debug("Processing executor forcibly shut down");
                    }
                } catch (InterruptedException e) {
                    processingExecutor.shutdownNow();
                    Thread.currentThread().interrupt();
                    LOG.warn("WARN: Interrupted during executor shutdown");
                }
            }
        }

        if (pingScheduler != null && !pingScheduler.isShutdown()) {
            try {
                pingScheduler.shutdown();
                if (!pingScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                    pingScheduler.shutdownNow();
                }
            } catch (InterruptedException e) {
                pingScheduler.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }

        LOG.debug("Client closed");
    }

    static void registerStream(ScheduledExecutorService scheduler, Runnable close, CompletableFuture<?> result) {
        if (!(scheduler instanceof ClientScheduler owner) || result.isDone()) return;
        Runnable unregister = owner.register(close);
        result.whenComplete((value, error) -> unregister.run());
    }

    private static final class ClientScheduler extends ScheduledThreadPoolExecutor {
        private final Set<Runnable> streams = new HashSet<>();
        private boolean closing;

        private ClientScheduler(java.util.concurrent.ThreadFactory threads) {
            super(1, threads);
        }

        private Runnable register(Runnable close) {
            synchronized (this) {
                if (!closing && !isShutdown()) {
                    streams.add(close);
                    return () -> {
                        synchronized (this) {
                            streams.remove(close);
                        }
                    };
                }
            }
            close.run();
            return () -> {};
        }

        private void closeStreams() {
            Set<Runnable> snapshot;
            synchronized (this) {
                closing = true;
                snapshot = Set.copyOf(streams);
                streams.clear();
            }
            snapshot.forEach(Runnable::run);
        }
    }

    public Application createApplication(String name, String tenantName, String signature, String message) {
        CreateApplicationRequest request = CreateApplicationRequest.newBuilder().setName(name).setTenantName(tenantName).setSignature(signature).setMessage(message).build();
        return GrpcUtil.executeGrpcCall(blockingStub, ApplicationServiceGrpc.ApplicationServiceBlockingStub::createApplication, request, Constants.OP_CREATE_APP);
    }

    public Application updateApplication(String projectId, String newName, String signature, String message, String tenantName) {
        UpdateApplicationRequest request = UpdateApplicationRequest.newBuilder().setId(Long.parseLong(projectId)).setName(newName).setTenantName(tenantName).setSignature(signature).setMessage(message).build();
        return GrpcUtil.executeGrpcCall(blockingStub, ApplicationServiceGrpc.ApplicationServiceBlockingStub::updateApplication, request, Constants.OP_UPDATE_APP);
    }

    public Application addEntitlement(String projectId, String signature, String message, String tenantName) {
        ApplicationById request = ApplicationById.newBuilder().setId(Long.parseLong(projectId)).setSignature(signature).setMessage(message).setTenantName(tenantName).build();
        return GrpcUtil.executeGrpcCall(blockingStub, ApplicationServiceGrpc.ApplicationServiceBlockingStub::addEntitlement, request, Constants.OP_ADD_APP_ENTITLEMENT);
    }

    public ApplicationResponseMessage deleteApplication(String projectId, String signature, String message, String tenantName) {
        ApplicationById request = ApplicationById.newBuilder().setId(Long.parseLong(projectId)).setSignature(signature).setMessage(message).setTenantName(tenantName).build();
        return GrpcUtil.executeGrpcCall(blockingStub, ApplicationServiceGrpc.ApplicationServiceBlockingStub::deleteApplication, request, Constants.OP_DELETE_APP);
    }

    public Application getApplication(String projectId, String signature, String message, String tenantName) {
        ApplicationById request = ApplicationById.newBuilder().setId(Long.parseLong(projectId)).setSignature(signature).setMessage(message).setTenantName(tenantName).build();
        return GrpcUtil.executeGrpcCall(blockingStub, ApplicationServiceGrpc.ApplicationServiceBlockingStub::getApplication, request, Constants.OP_GET_APP);
    }

    public Application getApplicationByToken(String token, String appName) {
        GetApplicationByTokenRequest request = GetApplicationByTokenRequest.newBuilder()
            .setToken(token)
            .setAppName(appName)
            .build();
        return GrpcUtil.executeGrpcCall(blockingStub, ApplicationServiceGrpc.ApplicationServiceBlockingStub::getApplicationByToken, request, Constants.OP_GET_APP_BY_TOKEN);
    }

    public long getDefaultQuota(String token) {
        GetDefaultQuotaRequest request = GetDefaultQuotaRequest.newBuilder()
            .setToken(token)
            .build();
        GetDefaultQuotaResponse response = GrpcUtil.executeGrpcCall(blockingStub,
            ApplicationServiceGrpc.ApplicationServiceBlockingStub::getDefaultQuota,
            request, Constants.OP_GET_DEFAULT_QUOTA);
        return response.getDefaultQuota();
    }

    public void probeGetDefaultQuota(long timeoutSeconds) {
        blockingStub.withDeadlineAfter(timeoutSeconds, TimeUnit.SECONDS)
            .getDefaultQuota(GetDefaultQuotaRequest.getDefaultInstance());
    }

    public void validateAdminSession(String tenantName, String signature, String message) {
        ValidateAdminSessionRequest request = ValidateAdminSessionRequest.newBuilder()
            .setTenantName(tenantName)
            .setSignature(signature)
            .setMessage(message)
            .build();
        GrpcUtil.executeGrpcCall(
            blockingStub,
            ApplicationServiceGrpc.ApplicationServiceBlockingStub::validateAdminSession,
            request,
            Constants.OP_VALIDATE_ADMIN_SESSION);
    }

    public List<Application> listApplication(String tenantName, String signature, String message) {
        ApplicationByTenantName request = ApplicationByTenantName.newBuilder().setName(tenantName).setSignature(signature).setMessage(message).build();
        ApplicationList applicationList = GrpcUtil.executeGrpcCall(blockingStub, ApplicationServiceGrpc.ApplicationServiceBlockingStub::listApplications, request, Constants.OP_LIST_APPS);
        return applicationList.getApplicationsList();
    }

    public TokenGenerationResponse generateToken(String email, String tokenName, String signature, String message, String tenantName, String endDate) {
        TokenGenerationRequest request = TokenGenerationRequest.newBuilder().setEmail(email != null ? email : "").setCustomTokenName(tokenName != null ? tokenName : "").setRequestSignature(signature).setEndDate(StringUtil.isEmpty(endDate) ? "" : endDate).setMessage(message).setTenantName(tenantName).build();
        return GrpcUtil.executeGrpcCall(tokenServiceBlockingStub, TokenServiceGrpc.TokenServiceBlockingStub::generateToken, request, Constants.OP_GENERATE_TOKEN);
    }

    public ListTokensResponse listTokens(String email, String tenantName, String signature, String message) {
        ListTokensRequest request = ListTokensRequest.newBuilder().setRequestSignature(signature).setMessage(message).setTenantName(tenantName).setIgnorePagination(true).build();
        return GrpcUtil.executeGrpcCall(tokenServiceBlockingStub, TokenServiceGrpc.TokenServiceBlockingStub::listTokens, request, Constants.OP_LIST_TOKENS);
    }

    public ListTokensResponse listTokensByDeveloper(String tenantName, String developerEmail, String signature, String message) {
        ListTokensByDeveloperRequest.Builder requestBuilder = ListTokensByDeveloperRequest.newBuilder().setTenantName(tenantName).setRequestSignature(signature).setMessage(message).setIgnorePagination(true);
        if (developerEmail != null) {
            requestBuilder.setDeveloperEmail(developerEmail);
        }
        ListTokensByDeveloperRequest request = requestBuilder.build();
        return GrpcUtil.executeGrpcCall(tokenServiceBlockingStub, TokenServiceGrpc.TokenServiceBlockingStub::listTokensByDeveloper, request, Constants.OP_LIST_TOKENS_BY_DEVELOPER);
    }

    public RevokeTokenResponse revokeToken(String token, String email, String tenantName, String signature, String message) {
        RevokeTokenRequest request = RevokeTokenRequest.newBuilder().setToken(token).setTenantName(tenantName).setRequestSignature(signature).setMessage(message).build();
        return GrpcUtil.executeGrpcCall(tokenServiceBlockingStub, TokenServiceGrpc.TokenServiceBlockingStub::revokeToken, request, Constants.OP_REVOKE_TOKEN);
    }

    public DeleteTokenResponse deleteToken(String token, String email, String tenantName, String signature, String message) {
        DeleteTokenRequest request = DeleteTokenRequest.newBuilder().setToken(token).setTenantName(tenantName).setRequestSignature(signature).setMessage(message).build();
        return GrpcUtil.executeGrpcCall(tokenServiceBlockingStub, TokenServiceGrpc.TokenServiceBlockingStub::deleteToken, request, Constants.OP_DELETE_TOKEN);
    }

    public TokenValidationResponse validateToken(String token, String tenantName, String signature, String message) {
        TokenValidationRequest request = TokenValidationRequest.newBuilder().setToken(token).setTenantName(tenantName).setRequestSignature(signature).setMessage(message).build();
        return GrpcUtil.executeGrpcCall(tokenServiceBlockingStub, TokenServiceGrpc.TokenServiceBlockingStub::validateToken, request, Constants.OP_VALIDATE_TOKEN);
    }

    public TokenValidationResponse validateUserToken(String token, String tenantName) {
        ValidateUserTokenRequest request = ValidateUserTokenRequest.newBuilder().setToken(token).setTenantName(tenantName != null ? tenantName : "").build();
        return GrpcUtil.executeGrpcCall(tokenServiceBlockingStub, TokenServiceGrpc.TokenServiceBlockingStub::validateUserToken, request, Constants.OP_VALIDATE_USER_TOKEN);
    }

    public List<Entitlement> listEntitlements(String tenantName, String signature, String message) {
        ListEntitlementsByTenantRequest request = ListEntitlementsByTenantRequest.newBuilder().setTenantName(tenantName).setSignature(signature).setMessage(message).build();
        ListEntitlementsByTenantResponse response = GrpcUtil.executeGrpcCall(entitlementServiceBlockingStub, EntitlementServiceGrpc.EntitlementServiceBlockingStub::listEntitlementsByTenant, request, Constants.OP_LIST_ENTITLEMENTS);
        return response.getEntitlementsList();
    }

    public List<DastEntitlement> listDastEntitlements(String tenantName, String signature, String message) {
        ListDastEntitlementsByTenantRequest request = ListDastEntitlementsByTenantRequest.newBuilder().setTenantName(tenantName).setSignature(signature).setMessage(message).build();
        ListDastEntitlementsByTenantResponse response = GrpcUtil.executeGrpcCall(dastEntitlementServiceBlockingStub, DastEntitlementServiceGrpc.DastEntitlementServiceBlockingStub::listDastEntitlementsByTenant, request, Constants.OP_LIST_DAST_ENTITLEMENTS);
        return response.getEntitlementsList();
    }

    public CorrelationServiceGrpc.CorrelationServiceStub getCorrelationAsyncStub() {
        return correlationAsyncStub;
    }

    public DastAuditServiceGrpc.DastAuditServiceStub getDastAuditAsyncStub() {
        return dastAuditAsyncStub;
    }

    public java.util.concurrent.ScheduledExecutorService getPingScheduler() {
        return pingScheduler;
    }

    public long getPingIntervalSeconds() {
        return pingIntervalSeconds;
    }

    public long getDefaultTimeoutSeconds() {
        return defaultTimeoutSeconds;
    }
}
