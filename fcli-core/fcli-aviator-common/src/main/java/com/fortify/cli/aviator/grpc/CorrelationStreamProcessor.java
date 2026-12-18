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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fortify.aviator.grpc.CorrelationCandidateMatch;
import com.fortify.aviator.grpc.CorrelationClientMessage;
import com.fortify.aviator.grpc.CorrelationErrorResponse;
import com.fortify.aviator.grpc.CorrelationInitResponse;
import com.fortify.aviator.grpc.CorrelationPingRequest;
import com.fortify.aviator.grpc.CorrelationPongResponse;
import com.fortify.aviator.grpc.CorrelationRequest;
import com.fortify.aviator.grpc.CorrelationResponse;
import com.fortify.aviator.grpc.CorrelationServerMessage;
import com.fortify.aviator.grpc.CorrelationServiceGrpc;
import com.fortify.aviator.grpc.CorrelationStreamInitRequest;
import com.fortify.aviator.grpc.CorrelationValidationRequest;
import com.fortify.aviator.grpc.CorrelationValidationResponse;
import com.fortify.aviator.grpc.DastIssueContext;
import com.fortify.aviator.grpc.DastUrlCandidate;
import com.fortify.aviator.grpc.SastCodeFile;
import com.fortify.aviator.grpc.SastCodeLocation;
import com.fortify.aviator.grpc.SastFindingContext;
import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator._common.exception.AviatorTechnicalException;
import com.fortify.cli.aviator.config.AviatorTimeout;
import com.fortify.cli.aviator.config.IAviatorLogger;
import com.fortify.cli.aviator.grpc.CorrelationStreamState.CandidateMatch;
import com.fortify.cli.aviator.util.Constants;
import com.fortify.cli.common.fpr.Vulnerability;
import com.fortify.cli.common.fpr.dast.DastIssue;

import io.grpc.Status;
import io.grpc.stub.ClientCallStreamObserver;
import io.grpc.stub.ClientResponseObserver;
import io.grpc.stub.StreamObserver;

/**
 * Processes SAST–DAST correlation via a gRPC bidirectional stream to the
 * Aviator server's CorrelationService. Follows the same patterns as
 * {@link AviatorStreamProcessor} for the audit flow.
 *
 * <p>The stream operates in two sequential phases:
 * <ol>
 *   <li><b>Correlation:</b> Send one {@link CorrelationRequest} per SAST finding,
 *       receive {@link CorrelationResponse} with candidate URL matches.</li>
 *   <li><b>Validation:</b> For each candidate match, send a
 *       {@link CorrelationValidationRequest} with full DAST issue context,
 *       receive confirmation/rejection.</li>
 * </ol>
 */
public class CorrelationStreamProcessor implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(CorrelationStreamProcessor.class);
    private static final int MAX_SOURCE_CONTENT_LENGTH = 5000;

    private final AviatorGrpcClient client;
    private final IAviatorLogger logger;
    private final CorrelationServiceGrpc.CorrelationServiceStub asyncStub;
    private final ScheduledExecutorService pingScheduler;
    private final long pingIntervalSeconds;
    private final long defaultTimeoutSeconds;
    private final Duration streamTimeout;
    private final LongSupplier nanoTime;

    private volatile RequestHandler<CorrelationClientMessage> requestHandler;
    private ScheduledFuture<?> pingTask;

    private volatile CorrelationStreamState state;
    private CountDownLatch streamLatch;

    // Input data retained for building validation requests
    private List<CorrelationWorkItem> correlationWorkItems;
    private Map<String, List<DastIssue>> urlToDastIssues;
    private final Set<String> pendingCorrelationRequestIds = ConcurrentHashMap.newKeySet();
    private final Set<String> pendingValidationRequestIds = ConcurrentHashMap.newKeySet();
    private final Set<String> completedRequestIds = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, String> validationRequestToDastId = new ConcurrentHashMap<>();
    private final RequestSendWindow<CorrelationClientMessage> sendWindow = new RequestSendWindow<>(
        Constants.INITIAL_REQUEST_WINDOW, CorrelationStreamProcessor::requestIdOf);
    private final Map<String, CorrelationClientMessage> requestMessages = new ConcurrentHashMap<>();
    private final Map<String, Integer> serverBusyAttempts = new ConcurrentHashMap<>();
    private volatile StreamDeadline<CorrelationResult> resultFuture;
    private volatile StreamInitializationTimeout initializationTimeout;
    private volatile CorrelationResponseObserver currentObserver;
    private volatile String scanGuid;
    private int busyStartRetryCount;
    private final AtomicBoolean isClosed = new AtomicBoolean(false);
    private volatile ScheduledFuture<?> retryTask;
    private ClientCallStreamObserver<CorrelationClientMessage> activeRequestStream;
    private boolean rpcCompleted;
    private final StreamConnectionRecovery recovery;

    /**
     * Keys of SAST–DAST pairs that were confirmed or rejected in a previous run.
     * Each key is formatted as {@code "sastInstanceId::dastIssueId"}.
     */
    private Set<String> previouslyTriedPairKeys = Set.of();

    public CorrelationStreamProcessor(
            AviatorGrpcClient client,
            IAviatorLogger logger,
            CorrelationServiceGrpc.CorrelationServiceStub asyncStub,
            ScheduledExecutorService pingScheduler,
            long pingIntervalSeconds,
            long defaultTimeoutSeconds) {
        this(client, logger, asyncStub, pingScheduler, pingIntervalSeconds, defaultTimeoutSeconds, System::nanoTime);
    }

    CorrelationStreamProcessor(AviatorGrpcClient client, IAviatorLogger logger,
            CorrelationServiceGrpc.CorrelationServiceStub asyncStub, ScheduledExecutorService pingScheduler,
            long pingIntervalSeconds, long defaultTimeoutSeconds, LongSupplier nanoTime) {
        this(client, logger, asyncStub, pingScheduler, pingIntervalSeconds, defaultTimeoutSeconds,
                AviatorTimeout.DEFAULT, nanoTime);
    }

    public CorrelationStreamProcessor(AviatorGrpcClient client, IAviatorLogger logger,
            CorrelationServiceGrpc.CorrelationServiceStub asyncStub, ScheduledExecutorService pingScheduler,
            long pingIntervalSeconds, long defaultTimeoutSeconds, Duration streamTimeout) {
        this(client, logger, asyncStub, pingScheduler, pingIntervalSeconds, defaultTimeoutSeconds,
                streamTimeout, System::nanoTime);
    }

    CorrelationStreamProcessor(AviatorGrpcClient client, IAviatorLogger logger,
            CorrelationServiceGrpc.CorrelationServiceStub asyncStub, ScheduledExecutorService pingScheduler,
            long pingIntervalSeconds, long defaultTimeoutSeconds, Duration streamTimeout, LongSupplier nanoTime) {
        this.client = client;
        this.logger = logger;
        this.asyncStub = asyncStub;
        this.pingScheduler = pingScheduler;
        this.pingIntervalSeconds = pingIntervalSeconds;
        this.defaultTimeoutSeconds = defaultTimeoutSeconds;
        this.streamTimeout = AviatorTimeout.requirePositive(streamTimeout);
        this.nanoTime = nanoTime;
        this.recovery = new StreamConnectionRecovery(pingScheduler, this, nanoTime, () ->
            resultFuture.completeExceptionally(new AviatorTechnicalException("Correlation connection recovery timed out")));
    }

    /**
     * Entry point: run correlation on the provided mixed-category buckets.
    * Previously tried pairs (from prior runs) are not re-processed.
     *
     * @param config                      stream init configuration (token, app name, etc.)
     * @param mixedBuckets                category buckets containing both SAST and DAST findings
     * @param scanGuid                    SAST scan UUID for building CorrelatedPair results
    * @param previouslyTriedPairKeys keys of already-tried pairs to skip, each formatted as
    *                                {@code "sastInstanceId::dastIssueId"}; may be {@code null}
     * @return future that completes with the list of confirmed correlated pairs
     */
    public synchronized CompletableFuture<CorrelationResult> processCorrelation(
            CorrelationStreamConfig config,
            List<? extends Object> mixedBuckets,
            String scanGuid,
            Set<String> previouslyTriedPairKeys) {

        var resultFuture = new StreamDeadline<CorrelationResult>(
                streamTimeout, "Aviator correlation", pingScheduler, nanoTime, this);
        this.resultFuture = resultFuture;
        this.previouslyTriedPairKeys =
            previouslyTriedPairKeys != null ? previouslyTriedPairKeys : Set.of();
        pendingCorrelationRequestIds.clear();
        pendingValidationRequestIds.clear();
        completedRequestIds.clear();
        validationRequestToDastId.clear();
        sendWindow.clear();
        requestMessages.clear();
        serverBusyAttempts.clear();
        this.scanGuid = scanGuid;
        this.busyStartRetryCount = 0;
        this.isClosed.set(false);

        // Build URL→DAST map first; needed to evaluate Phase 1 skip eligibility
        this.urlToDastIssues = buildUrlToDastMap(mixedBuckets);
        var workItems = buildCorrelationWorkItems(mixedBuckets);
        this.correlationWorkItems = workItems;

        LOG.debug("Checking URL to DAST issue map");
        urlToDastIssues.forEach((k,v)->LOG.debug(" For url {} no. of dast issues {}", k, v.size()));
        if (workItems.isEmpty()) {
            LOG.info("No SAST findings in mixed buckets; skipping correlation stream.");
            return CompletableFuture.completedFuture(CorrelationResult.empty());
        }

        String streamId = UUID.randomUUID().toString();
        this.state = new CorrelationStreamState(streamId, config);
        state.totalCorrelationRequests = workItems.size();

        logger.info("Starting correlation stream — " + workItems.size() + " SAST findings to correlate");

        resultFuture.onTimeoutSnapshot(this::createResultSnapshot);
        this.streamLatch = new CountDownLatch(1);

        resultFuture.whenComplete((result, error) -> {
            synchronized (this) {
                recovery.end();
                closeInitializationTimeout();
                stopPingPong();
                if (retryTask != null) retryTask.cancel(false);
                currentObserver = null;
                if (error != null && !rpcCompleted && activeRequestStream != null) {
                    activeRequestStream.cancel("Correlation run ended", error);
                }
                if (requestHandler != null && error != null) requestHandler.abort(error);
                streamLatch.countDown();
            }
        });
        AviatorGrpcClient.registerStream(pingScheduler, this::close, resultFuture);
        resultFuture.arm();
        startStream(resultFuture, scanGuid);

        return resultFuture;
    }

    private CorrelationResult createResultSnapshot() {
        return CorrelationResult.builder()
            .confirmedPairs(new ArrayList<>(state.confirmedPairs))
            .rejectedPairs(new ArrayList<>(state.rejectedPairs))
            .submittedCorrelationRequests(state.totalCorrelationRequests)
            .successfulCorrelationResponses(state.successfulCorrelations.get())
            .skippedCorrelationResponses(state.skippedCorrelations.get())
            .failedCorrelationResponses(state.failedCorrelations.get())
            .failedValidationResponses(state.failedValidations.get())
            .build();
    }

    /**
     * Convenience overload for callers that have no previously confirmed pairs to skip.
     */
    public CompletableFuture<CorrelationResult> processCorrelation(
            CorrelationStreamConfig config,
            List<? extends Object> mixedBuckets,
            String scanGuid) {
        return processCorrelation(config, mixedBuckets, scanGuid, null);
    }

    // ─── Stream lifecycle ──────────────────────────────────────────────

    private synchronized void startStream(CompletableFuture<CorrelationResult> resultFuture, String scanGuid) {
        if (isClosed.get() || !this.resultFuture.isActive() || recovery.expireIfOverdue()) return;
        rpcCompleted = false;
        activeRequestStream = null;
        var attemptHandler = new RequestHandler<CorrelationClientMessage>(state.streamId);
        requestHandler = attemptHandler;
        state.isStreamInitialized = false;
        var attemptTimeout = new StreamInitializationTimeout(pingScheduler, () -> {
            synchronized (this) {
                if (attemptHandler != requestHandler || currentObserver == null || resultFuture.isDone()) return;
                handleStreamError(StreamInitializationTimeout.expiredError("Correlation"), recovery.active());
            }
        });
        initializationTimeout = attemptTimeout;
        var observer = new CorrelationResponseObserver(resultFuture, scanGuid);
        currentObserver = observer;
        attemptHandler.getSendFailure().thenAcceptAsync(error -> {
            synchronized (this) {
                if (observer == currentObserver && !resultFuture.isDone()) handleStreamError(error);
            }
        });
        try {
            StreamObserver<CorrelationClientMessage> requestObserver = asyncStub.processCorrelationStream(observer);
            if (observer != currentObserver || resultFuture.isDone()) return;
            requestHandler.initialize(requestObserver);
            startPingPong();
            sendInit();
            attemptTimeout.arm();
        } catch (RuntimeException error) {
            handleStreamError(error);
        }
    }

    private void sendInit() {
        var initReq = CorrelationStreamInitRequest.newBuilder()
            .setToken(state.token)
            .setApplicationName(state.applicationName != null ? state.applicationName : "")
            .setStreamId(state.streamId)
            .setRequestId(UUID.randomUUID().toString())
            .setOperationId(AviatorOperationId.generate())
            .setSupportsFlowControl(true)
            .setTotalReportedIssues(state.totalCorrelationRequests)
            .setTotalIssuesToCorrelate(state.totalCorrelationRequests);

        if (state.fprBuildId != null) {
            initReq.setFprBuildId(state.fprBuildId);
        }
        if (state.sscApplicationName != null) {
            initReq.setSscApplicationName(state.sscApplicationName);
        }
        if (state.sscApplicationVersion != null) {
            initReq.setSscApplicationVersion(state.sscApplicationVersion);
        }

        sendRequest(CorrelationClientMessage.newBuilder().setInit(initReq.build()).build());
    }

    private void closeInitializationTimeout() {
        var timeout = initializationTimeout;
        if (timeout != null) timeout.close();
    }

    // ─── Phase 1: Send correlation requests ────────────────────────────

    private void sendCorrelationRequests() {
        state.currentPhase = CorrelationStreamState.Phase.CORRELATING;
        logger.info("Sending " + correlationWorkItems.size() + " correlation requests...");

        List<CorrelationClientMessage> messages = new ArrayList<>(correlationWorkItems.size());
        for (var item : correlationWorkItems) {
            if (!resultFuture.isActive()) return;
            var req = buildCorrelationRequest(state.streamId, item);
            pendingCorrelationRequestIds.add(req.getRequestId());
            messages.add(CorrelationClientMessage.newBuilder().setCorrelation(req).build());
        }
        enqueueRequests(messages);
        sendQueuedRequests();
    }

    // ─── Phase 2: Send validation requests ─────────────────────────────

    private void transitionToValidation(String scanGuid) {
        state.currentPhase = CorrelationStreamState.Phase.VALIDATING;

        var validationItems = buildValidationWorkItems();
        state.totalValidationRequests = validationItems.size();

        if (validationItems.isEmpty()) {
            logger.info("No candidates to validate. Completing stream.");
            if (!resultFuture.isDone()) {
                resultFuture.complete(createResultSnapshot());
            }
            requestHandler.complete();
            streamLatch.countDown();
            return;
        }

        logger.info("Sending " + validationItems.size() + " validation requests...");
        List<CorrelationClientMessage> messages = new ArrayList<>(validationItems.size());
        for (var item : validationItems) {
            if (!resultFuture.isActive()) return;
            var req = buildValidationRequest(state.streamId, item);
            pendingValidationRequestIds.add(req.getRequestId());
            validationRequestToDastId.put(req.getRequestId(),
                item.dastIssue().getId() != null ? item.dastIssue().getId() : "");
            messages.add(CorrelationClientMessage.newBuilder().setValidation(req).build());
        }
        enqueueRequests(messages);
        sendQueuedRequests();
    }

    // ─── Windowed sending ──────────────────────────────────────────────

    private static String requestIdOf(CorrelationClientMessage message) {
        return switch (message.getRequestTypeCase()) {
            case CORRELATION -> message.getCorrelation().getRequestId();
            case VALIDATION -> message.getValidation().getRequestId();
            default -> "";
        };
    }

    private void enqueueRequests(List<CorrelationClientMessage> messages) {
        messages.forEach(message -> requestMessages.put(requestIdOf(message), message));
        sendWindow.enqueue(messages);
    }

    /** Sends queued requests while the in-flight window has free slots. */
    private void sendQueuedRequests() {
        var currentFuture = resultFuture;
        if (!state.isStreamInitialized || currentObserver == null || requestHandler == null
                || requestHandler.isCompleted() || currentFuture == null || currentFuture.isDone()) {
            return;
        }
        for (var message : sendWindow.drainSendable()) {
            sendRequest(message);
            if (message.getRequestTypeCase() == CorrelationClientMessage.RequestTypeCase.CORRELATION) {
                state.sentCorrelations.incrementAndGet();
            } else {
                state.sentValidations.incrementAndGet();
            }
        }
    }

    /** Marks a request as finished: frees its window slot and drops its retry state. */
    private void completeRequest(String requestId) {
        completedRequestIds.add(requestId);
        requestMessages.remove(requestId);
        serverBusyAttempts.remove(requestId);
        sendWindow.release(requestId);
    }

    /**
     * Re-sends a request the server rejected as overloaded, after a backoff. The request keeps its
     * window slot while waiting, so retries cannot push in-flight work above the window.
     * Returns false when the request is unknown or has exhausted its retries.
     */
    private boolean scheduleServerBusyRetry(String requestId, long retryAfterMs) {
        CorrelationClientMessage message = requestMessages.get(requestId);
        if (message == null) return false;

        int attempt = serverBusyAttempts.merge(requestId, 1, Integer::sum);
        if (attempt > Constants.MAX_RETRIES) {
            LOG.warn("Correlation request {} rejected as server busy {} times; giving up", requestId, attempt - 1);
            return false;
        }

        long delay = ServerBusyBackoff.delayMs(attempt, retryAfterMs);
        LOG.warn("Server busy for correlation request {}; retrying in {} ms (attempt {}/{})",
            requestId, delay, attempt, Constants.MAX_RETRIES);

        var run = resultFuture;
        var observer = currentObserver;
        Runnable resend = () -> {
            synchronized (this) {
                if (run != resultFuture || run.isDone() || requestHandler.isCompleted()
                        || observer != currentObserver || !requestMessages.containsKey(requestId)) return;
                sendRequest(message);
            }
        };
        run.schedule(resend, delay, TimeUnit.MILLISECONDS);
        return true;
    }

    // ─── Response observer ─────────────────────────────────────────────

    private class CorrelationResponseObserver
            implements ClientResponseObserver<CorrelationClientMessage, CorrelationServerMessage> {

        private final CompletableFuture<CorrelationResult> resultFuture;
        private final String scanGuid;

        CorrelationResponseObserver(CompletableFuture<CorrelationResult> resultFuture, String scanGuid) {
            this.resultFuture = resultFuture;
            this.scanGuid = scanGuid;
        }

        @Override
        public void beforeStart(ClientCallStreamObserver<CorrelationClientMessage> requestStream) {
            synchronized (CorrelationStreamProcessor.this) {
                if (this == currentObserver && !resultFuture.isDone()) activeRequestStream = requestStream;
                else requestStream.cancel("Correlation attempt retired", null);
            }
        }

        @Override
        public void onNext(CorrelationServerMessage message) {
            synchronized (CorrelationStreamProcessor.this) {
                if (this != currentObserver || !CorrelationStreamProcessor.this.resultFuture.isActive()
                        || recovery.expireIfOverdue()) return;
                try {
                    switch (message.getResponseTypeCase()) {
                        case INIT -> handleInitResponse(message.getInit());
                        case CORRELATION -> handleCorrelationResponse(message.getCorrelation());
                        case VALIDATION -> handleValidationResponse(message.getValidation(), scanGuid);
                        case ERROR -> handleErrorResponse(message.getError(), resultFuture);
                        case PONG -> handlePongResponse(message.getPong());
                        default -> logger.warn("Unknown correlation response type: %s", message.getResponseTypeCase());
                    }
                } catch (Exception e) {
                    resultFuture.completeExceptionally(new AviatorTechnicalException("Error handling correlation response", e));
                }
            }
        }

        @Override
        public void onError(Throwable t) {
            synchronized (CorrelationStreamProcessor.this) {
                if (this != currentObserver) return;
                rpcCompleted = true;
                stopPingPong();
                handleStreamError(t);
            }
        }

        @Override
        public void onCompleted() {
            synchronized (CorrelationStreamProcessor.this) {
                if (this != currentObserver) return;
                rpcCompleted = true;
                if (!state.isStreamInitialized || !requestMessages.isEmpty()) {
                    handleStreamError(Status.UNAVAILABLE.withDescription("Correlation stream completed before all responses")
                        .asRuntimeException());
                    return;
                }
                stopPingPong();
                state.currentPhase = CorrelationStreamState.Phase.COMPLETE;
                logger.info("Correlation stream completed — " + state.confirmedPairs.size() + " confirmed pairs");
                if (!resultFuture.isDone()) resultFuture.complete(createResultSnapshot());
                streamLatch.countDown();
            }
        }
    }

    // ─── Response handlers ─────────────────────────────────────────────

    private void handleInitResponse(CorrelationInitResponse resp) {
        if (state.isStreamInitialized || recovery.expireIfOverdue()) return;
        if (StreamConnectionRecovery.APPLICATION_BUSY_STATUS.equals(resp.getStatus())) {
            handleStreamError(new AviatorSimpleException(
                StreamConnectionRecovery.applicationBusyMessage(state.applicationName, resp.getStatusMessage())),
                recovery.active());
            return;
        }
        if (!initializationTimeout.initialized()) return;
        LOG.info("Correlation stream initialized. Server stream ID: {}, Reserved quota: {}, Status: {}",
            resp.getServerStreamId(), resp.getReservedQuota(), resp.getStatus());

        if (!"OK".equalsIgnoreCase(resp.getStatus()) && !"SUCCESS".equalsIgnoreCase(resp.getStatus())) {
            resultFuture.completeExceptionally(new AviatorSimpleException(
                "Correlation initialization failed: " + resp.getStatusMessage()));
            return;
        }
        state.isStreamInitialized = true;
        recovery.end();
        state.quota = resp.getReservedQuota();
        if (resp.hasRecommendedWindow()) sendWindow.recommend(resp.getRecommendedWindow());
        if (state.currentPhase == CorrelationStreamState.Phase.INIT) {
            sendCorrelationRequests();
        } else {
            sendWindow.clear();
            List<CorrelationClientMessage> replay = requestMessages.values().stream().map(message ->
                switch (message.getRequestTypeCase()) {
                    case CORRELATION -> message.toBuilder().setCorrelation(
                        message.getCorrelation().toBuilder().setStreamId(state.streamId)).build();
                    case VALIDATION -> message.toBuilder().setValidation(
                        message.getValidation().toBuilder().setStreamId(state.streamId)).build();
                    default -> message;
                }).toList();
            enqueueRequests(replay);
            sendQueuedRequests();
        }
    }

    private void sendRequest(CorrelationClientMessage message) {
        if (!resultFuture.isActive()) return;
        var handler = requestHandler;
        var observer = currentObserver;
        handler.sendRequest(message).whenComplete((sent, error) -> {
            synchronized (this) {
                if (observer != currentObserver || resultFuture.isDone() || isClosed.get()) return;
                if (error != null || !Boolean.TRUE.equals(sent)) {
                    Throwable cause = error != null ? error : handler.getSendFailure().getNow(null);
                    handleStreamError(cause != null ? cause : Status.UNAVAILABLE
                        .withDescription("Unable to send correlation request").asRuntimeException());
                }
            }
        });
    }

    private void handleStreamError(Throwable error) {
        handleStreamError(error, StreamConnectionRecovery.isRetryable(error));
    }

    private void handleStreamError(Throwable error, boolean retryable) {
        if (!resultFuture.isActive() || isClosed.get() || currentObserver == null) return;
        if (recovery.expireIfOverdue()) return;
        if (!retryable) {
            resultFuture.completeExceptionally(error instanceof AviatorSimpleException simple ? simple
                : new AviatorTechnicalException("Correlation stream failed: " + Status.fromThrowable(error).getDescription(), error));
            return;
        }
        recovery.begin();
        long delay = recovery.nextDelayMs();
        logger.warn("WARN: Retrying correlation stream connection after %d ms delay", delay);
        currentObserver = null;
        state.isStreamInitialized = false;
        if (initializationTimeout != null) initializationTimeout.close();
        stopPingPong();
        if (requestHandler != null) requestHandler.abort(error);
        if (!rpcCompleted && activeRequestStream != null) activeRequestStream.cancel("Correlation attempt retired", null);
        state.streamId = UUID.randomUUID().toString();
        var run = resultFuture;
        Runnable restart = () -> {
            synchronized (this) {
                if (isClosed.get() || run != resultFuture || run.isDone()) return;
                startStream(run, scanGuid);
            }
        };
        retryTask = run.schedule(restart, delay, TimeUnit.MILLISECONDS);
    }

    private void handleCorrelationResponse(CorrelationResponse resp) {
        if (!resultFuture.isActive()) return;
        if (resp.hasRecommendedWindow()) sendWindow.recommend(resp.getRecommendedWindow());
        if (!pendingCorrelationRequestIds.remove(resp.getRequestId())) {
            logger.warn("Ignoring correlation response for unknown or completed request %s", resp.getRequestId());
            return;
        }
        completeRequest(resp.getRequestId());
        int received = state.receivedCorrelations.incrementAndGet();
        LOG.debug("Correlation response {}/{} for SAST {}: status={}",
            received, state.totalCorrelationRequests, resp.getSastId(), resp.getStatus());

        logger.progress("Correlating " + received + " of " + state.totalCorrelationRequests + " SAST findings");

        if ("OK".equalsIgnoreCase(resp.getStatus()) || "SUCCESS".equalsIgnoreCase(resp.getStatus())) {
            state.successfulCorrelations.incrementAndGet();
            for (CorrelationCandidateMatch match : resp.getMatchesList()) {
                state.candidateMatches.add(new CandidateMatch(
                    resp.getSastId(),
                    match.getUrl(),
                    match.getConfidence(),
                    match.getRationale()
                ));
            }
        } else if ("SKIPPED".equalsIgnoreCase(resp.getStatus())) {
            state.skippedCorrelations.incrementAndGet();
            LOG.debug("Skipped correlation for SAST {}: {}", resp.getSastId(), resp.getNoCorrelationReason());
        } else {
            state.failedCorrelations.incrementAndGet();
            LOG.debug("Non-OK correlation for SAST {}: {} — {}",
                resp.getSastId(), resp.getStatus(), resp.getNoCorrelationReason());
        }
        onCorrelationRequestFinished(received);
    }

    private void onCorrelationRequestFinished(int received) {
        if (received >= state.totalCorrelationRequests) {
            logger.info("All " + received + " correlation responses received. " +
                state.candidateMatches.size() + " candidate matches found.");
            // scanGuid is captured in the observer
            transitionToValidation(null); // scanGuid will come from observer; use state
        }
        sendQueuedRequests();
    }

    private void handleValidationResponse(CorrelationValidationResponse resp, String scanGuid) {
        if (!resultFuture.isActive()) return;
        if (resp.hasRecommendedWindow()) sendWindow.recommend(resp.getRecommendedWindow());
        if (!pendingValidationRequestIds.contains(resp.getRequestId())) {
            LOG.warn("Ignoring validation response for unknown or completed request {}", resp.getRequestId());
            return;
        }
        var request = requestMessages.get(resp.getRequestId());
        String dastIssueId = findDastIssueIdForValidation(resp);
        boolean successful = "OK".equalsIgnoreCase(resp.getStatus()) || "SUCCESS".equalsIgnoreCase(resp.getStatus());
        String expectedDastId = validationRequestToDastId.get(resp.getRequestId());
        boolean validPair = request != null && request.hasValidation()
            && resp.getSastId().equals(request.getValidation().getSastFinding().getInstanceId())
            && !resp.getSastId().isEmpty() && dastIssueId != null && !dastIssueId.isEmpty()
            && dastIssueId.equals(expectedDastId);
        if (!resultFuture.isActive()) return;
        if (successful && resp.hasDecision() && validPair) {
            var pair = new CorrelatedPair(
                resp.getSastId(), dastIssueId, scanGuid != null ? scanGuid : "",
                resp.getDecision().getConfidence(), resp.getDecision().getRationale());
            if (resp.getDecision().getConfirmed()) {
                state.confirmedPairs.add(pair);
            } else {
                state.rejectedPairs.add(pair);
            }
        } else {
            state.failedValidations.incrementAndGet();
        }
        pendingValidationRequestIds.remove(resp.getRequestId());
        validationRequestToDastId.remove(resp.getRequestId());
        completeRequest(resp.getRequestId());
        int received = state.receivedValidations.incrementAndGet();
        LOG.info("Validation response {}/{} for SAST {}: confirmed={}",
            received, state.totalValidationRequests, resp.getSastId(),
            resp.hasDecision() && resp.getDecision().getConfirmed());
        logger.progress("Validating " + received + " of " + state.totalValidationRequests + " correlation candidates");
        onValidationRequestFinished(received);
    }

    private void onValidationRequestFinished(int received) {
        if (received >= state.totalValidationRequests) {
            logger.info("All " + received + " validation responses received. " +
                state.confirmedPairs.size() + " confirmed pairs, " +
                state.rejectedPairs.size() + " rejected pairs, " +
                state.failedValidations.get() + " failed.");
            if (!resultFuture.isDone()) {
                resultFuture.complete(createResultSnapshot());
            }
            requestHandler.complete();
            streamLatch.countDown();
        }
        sendQueuedRequests();
    }

    private void handleErrorResponse(CorrelationErrorResponse resp,
                                      CompletableFuture<CorrelationResult> resultFuture) {
        if (!this.resultFuture.isActive()) return;
        String requestId = resp.getRequestId();
        if (resp.hasRecommendedWindow()) sendWindow.recommend(resp.getRecommendedWindow());
        long retryAfterMs = resp.hasRetryAfterMs() ? resp.getRetryAfterMs() : 0;
        if (!state.isStreamInitialized && StreamConnectionRecovery.APPLICATION_BUSY_STATUS.equals(resp.getStatus())) {
            handleStreamError(new AviatorSimpleException(
                StreamConnectionRecovery.applicationBusyMessage(state.applicationName, resp.getStatusMessage())),
                recovery.active());
            return;
        }
        if (!state.isStreamInitialized && recovery.active() && ServerBusyBackoff.isServerBusy(resp.getStatus())) {
            handleStreamError(new AviatorSimpleException("Aviator server is busy"), true);
            return;
        }
        if (ServerBusyBackoff.isServerBusy(resp.getStatus()) && !state.isStreamInitialized) {
            retryBusyStreamStart(resp.getStatusMessage(), retryAfterMs, resultFuture);
            return;
        }
        if (ServerBusyBackoff.isServerBusy(resp.getStatus()) && scheduleServerBusyRetry(requestId, retryAfterMs)) {
            return;
        }
        if (pendingCorrelationRequestIds.remove(requestId)) {
            completeRequest(requestId);
            state.failedCorrelations.incrementAndGet();
            int received = state.receivedCorrelations.incrementAndGet();
            LOG.warn("Correlation request {} failed: {} — {}", requestId, resp.getStatus(), resp.getStatusMessage());
            logger.progress("Correlating " + received + " of " + state.totalCorrelationRequests + " SAST findings");
            onCorrelationRequestFinished(received);
            return;
        }
        if (pendingValidationRequestIds.remove(requestId)) {
            completeRequest(requestId);
            // Not recorded as rejected, so the pair is retried on the next run
            state.failedValidations.incrementAndGet();
            int received = state.receivedValidations.incrementAndGet();
            LOG.warn("Validation request {} failed: {} — {}", requestId, resp.getStatus(), resp.getStatusMessage());
            logger.progress("Validating " + received + " of " + state.totalValidationRequests + " correlation candidates");
            onValidationRequestFinished(received);
            return;
        }
        if (completedRequestIds.contains(requestId)) return;
        LOG.error("Correlation stream error from server: {} — {}",
            resp.getStatus(), resp.getStatusMessage());
        resultFuture.completeExceptionally(
            new AviatorSimpleException("Correlation error: " + resp.getStatusMessage())
        );
        close();
        streamLatch.countDown();
    }

    private void handlePongResponse(CorrelationPongResponse pong) {
        if (pong.hasRecommendedWindow()) sendWindow.recommend(pong.getRecommendedWindow());
        long latency = System.currentTimeMillis() - pong.getClientTimestamp();
        LOG.debug("Correlation pong received. Latency: {} ms", latency);
    }

    /** The server refused to start the stream because it is at capacity: re-open it after the hinted delay. */
    private void retryBusyStreamStart(String statusMessage, long retryAfterMs,
                                      CompletableFuture<CorrelationResult> resultFuture) {
        int attempt = ++busyStartRetryCount;
        if (attempt > Constants.MAX_BUSY_STREAM_START_RETRIES) {
            resultFuture.completeExceptionally(new AviatorSimpleException(
                "Correlation could not start, Aviator server is busy: " + statusMessage));
            close();
            streamLatch.countDown();
            return;
        }
        // Ignore the refused stream's completion; a fresh stream takes over
        currentObserver = null;
        closeInitializationTimeout();
        stopPingPong();
        if (requestHandler != null) requestHandler.abort(new AviatorSimpleException("Aviator server is busy: " + statusMessage));
        if (!rpcCompleted && activeRequestStream != null) activeRequestStream.cancel("Correlation attempt retired", null);
        long delay = ServerBusyBackoff.streamStartDelayMs(attempt, retryAfterMs);
        logger.info("Aviator server is busy ({}); retrying correlation start in {} ms (attempt {}/{})",
            statusMessage, delay, attempt, Constants.MAX_BUSY_STREAM_START_RETRIES);
        Runnable restart = () -> {
            synchronized (this) {
                // close() may run during the delay; never open a new RPC after that.
                if (isClosed.get() || resultFuture != this.resultFuture || resultFuture.isDone()) return;
                startStream(resultFuture, scanGuid);
            }
        };
        retryTask = this.resultFuture.schedule(restart, delay, TimeUnit.MILLISECONDS);
    }

    // ─── Ping/pong keepalive ───────────────────────────────────────────

    private void startPingPong() {
        if (pingIntervalSeconds <= 0 || pingScheduler == null) return;

        var observer = currentObserver;
        // Fixed delay: a fixed rate would replay every missed ping at once after a system sleep.
        pingTask = resultFuture.track(pingScheduler.scheduleWithFixedDelay(() -> {
            synchronized (this) {
                if (observer != currentObserver || resultFuture.isDone() || isClosed.get()) return;
                if (requestHandler != null && requestHandler.isReady()) {
                    var ping = CorrelationPingRequest.newBuilder()
                        .setStreamId(state.streamId)
                        .setTimestamp(System.currentTimeMillis())
                        .build();
                    sendRequest(CorrelationClientMessage.newBuilder().setPing(ping).build());
                }
            }
        }, pingIntervalSeconds, pingIntervalSeconds, TimeUnit.SECONDS));
    }

    private void stopPingPong() {
        if (pingTask != null && !pingTask.isCancelled()) {
            pingTask.cancel(false);
        }
    }

    // ─── Request builders ──────────────────────────────────────────────

    private CorrelationRequest buildCorrelationRequest(String streamId, CorrelationWorkItem item) {
        var sastFinding = buildSastFindingContext(item.vuln());

        var builder = CorrelationRequest.newBuilder()
            .setRequestId(UUID.randomUUID().toString())
            .setStreamId(streamId)
            .setCategory(item.category())
            .setSastFinding(sastFinding);

        for (String url : item.dastUrls()) {
            builder.addDastUrlCandidates(DastUrlCandidate.newBuilder().setUrl(url).build());
        }

        return builder.build();
    }

    private CorrelationValidationRequest buildValidationRequest(String streamId, ValidationWorkItem item) {
        var sastFinding = buildSastFindingContext(item.vuln());

        var dastContext = DastIssueContext.newBuilder()
            .setDastIssueId(item.dastIssue().getId() != null ? item.dastIssue().getId() : "")
            .setIssueName(item.dastIssue().getName() != null ? item.dastIssue().getName() : "")
            .setSeverity(String.valueOf(item.dastIssue().getSeverity()))
            .setUrl(item.dastIssue().getSessionUrl() != null ? item.dastIssue().getSessionUrl() : "")
            .setCweId(item.dastIssue().getCweId() != null ? item.dastIssue().getCweId() : "")
            .setSummary(item.dastIssue().getSummary() != null ? item.dastIssue().getSummary() : "");

        if (item.dastIssue().getReproStepUrls() != null) {
            dastContext.addAllReproStepUrls(item.dastIssue().getReproStepUrls());
        }

        return CorrelationValidationRequest.newBuilder()
            .setRequestId(UUID.randomUUID().toString())
            .setStreamId(streamId)
            .setCategory(item.category())
            .setSastFinding(sastFinding)
            .setDastIssue(dastContext.build())
            .build();
    }

    private SastFindingContext buildSastFindingContext(Vulnerability vuln) {
        var builder = SastFindingContext.newBuilder()
            .setInstanceId(vuln.getInstanceID() != null ? vuln.getInstanceID() : "")
            .setCategory(vuln.getType() != null ? vuln.getType() : "")
            .setType(vuln.getType() != null ? vuln.getType() : "")
            .setSubType(vuln.getSubType() != null ? vuln.getSubType() : "")
            .setShortDescription(vuln.getShortDescription() != null ? vuln.getShortDescription() : "");

        if (vuln.getSource() != null) {
            builder.setSource(SastCodeLocation.newBuilder()
                .setFilename(vuln.getSource().getFilename() != null ? vuln.getSource().getFilename() : "")
                .setLine(vuln.getSource().getLine())
                .setCode(vuln.getSource().getCode() != null ? vuln.getSource().getCode() : "")
                .build());
        }

        if (vuln.getSink() != null) {
            builder.setSink(SastCodeLocation.newBuilder()
                .setFilename(vuln.getSink().getFilename() != null ? vuln.getSink().getFilename() : "")
                .setLine(vuln.getSink().getLine())
                .setCode(vuln.getSink().getCode() != null ? vuln.getSink().getCode() : "")
                .build());
        }

        if (vuln.getFiles() != null) {
            for (var file : vuln.getFiles()) {
                String content = file.getContent();
                if (content != null && content.length() > MAX_SOURCE_CONTENT_LENGTH) {
                    content = content.substring(0, MAX_SOURCE_CONTENT_LENGTH);
                }
                builder.addFiles(SastCodeFile.newBuilder()
                    .setName(file.getName() != null ? file.getName() : "")
                    .setContent(content != null ? content : "")
                    .build());
            }
        }

        if (vuln.getFiles() != null && !vuln.getFiles().isEmpty()) {
            builder.setFullSourceFileName(vuln.getFiles().get(0).getName() != null
                ? vuln.getFiles().get(0).getName() : "");
        }

        return builder.build();
    }

    // ─── Work item construction ────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private List<CorrelationWorkItem> buildCorrelationWorkItems(List<? extends Object> mixedBuckets) {
        List<CorrelationWorkItem> items = new ArrayList<>();

        for (Object bucketObj : mixedBuckets) {
            if (bucketObj instanceof CorrelationBucketData data) {
                Set<String> dastUrls = new LinkedHashSet<>();
                for (var dastIssue : data.dastFindings()) {
                    if (dastIssue.getSessionUrl() != null && !dastIssue.getSessionUrl().isEmpty()) {
                        dastUrls.add(dastIssue.getSessionUrl());
                    }
                }
                if (dastUrls.isEmpty()) continue;
                List<String> urlList = new ArrayList<>(dastUrls);
                for (Vulnerability vuln : data.sastFindings()) {
                    // Strip URLs where every mapped DAST issue was already tried with this SAST finding.
                    List<String> newUrls = filterNewUrls(vuln.getInstanceID(), urlList);
                    if (newUrls.isEmpty()) {
                        LOG.debug("Skipping SAST finding {} from Phase 1 — all reachable DAST issues already tried",
                            vuln.getInstanceID());
                        continue;
                    }
                    items.add(new CorrelationWorkItem(data.category(), vuln, newUrls));
                }
            }
        }

        return items;
    }

    /**
     * Returns the subset of {@code urls} for which at least one mapped DAST issue
    * has NOT yet been tried with {@code sastInstanceId}.
     *
     * <ul>
     *   <li>URLs with no mapped DAST issues are kept (the server may resolve them).</li>
     *   <li>URLs where every mapped DAST issue is already in
    *       {@link #previouslyTriedPairKeys} are excluded — they add no new work.</li>
     * </ul>
     */
    private List<String> filterNewUrls(String sastInstanceId, List<String> urls) {
        if (previouslyTriedPairKeys.isEmpty()) return urls;
        List<String> result = new ArrayList<>();
        for (String url : urls) {
            List<DastIssue> issues = urlToDastIssues.getOrDefault(url, List.of());
            if (issues.isEmpty()) {
                result.add(url); // no mapping known locally — let server decide
                continue;
            }
            boolean hasUncorrelated = issues.stream()
                .filter(d -> d.getId() != null && !d.getId().isEmpty())
                .anyMatch(d -> !previouslyTriedPairKeys.contains(sastInstanceId + "::" + d.getId()));
            if (hasUncorrelated) {
                result.add(url);
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, List<DastIssue>> buildUrlToDastMap(List<? extends Object> mixedBuckets) {
        Map<String, List<DastIssue>> map = new LinkedHashMap<>();
        for (Object bucketObj : mixedBuckets) {
            if (bucketObj instanceof CorrelationBucketData data) {
                for (DastIssue issue : data.dastFindings()) {
                    String url = issue.getSessionUrl();
                    if (url != null && !url.isEmpty()) {
                        map.computeIfAbsent(url, k -> new ArrayList<>()).add(issue);
                    }
                }
            }
        }
        return map;
    }

    private List<ValidationWorkItem> buildValidationWorkItems() {
        List<ValidationWorkItem> items = new ArrayList<>();

        for (CandidateMatch match : state.candidateMatches) {
            if (!resultFuture.isActive()) return items;
            LOG.debug("Match URL {}", match.url());

            List<DastIssue> issues = urlToDastIssues.get(match.url());
            if (issues == null || issues.isEmpty()) continue;

            // Find the original Vulnerability for this SAST instanceId
            Vulnerability vuln = findVulnerabilityById(match.sastInstanceId());
            if (vuln == null) continue;

            String category = findCategoryForSast(match.sastInstanceId());

            for (DastIssue dastIssue : issues) {
                String pairKey = match.sastInstanceId() + "::" + dastIssue.getId();
                if (previouslyTriedPairKeys.contains(pairKey)) {
                    LOG.debug("Skipping already-tried pair sast={} dast={} from Phase 2 validation",
                        match.sastInstanceId(), dastIssue.getId());
                    continue;
                }
                items.add(new ValidationWorkItem(category, vuln, dastIssue));
            }
        }

        return items;
    }

    private Vulnerability findVulnerabilityById(String instanceId) {
        if (correlationWorkItems == null) return null;
        return correlationWorkItems.stream()
            .filter(item -> instanceId.equals(item.vuln().getInstanceID()))
            .map(CorrelationWorkItem::vuln)
            .findFirst()
            .orElse(null);
    }

    private String findCategoryForSast(String instanceId) {
        if (correlationWorkItems == null) return "";
        return correlationWorkItems.stream()
            .filter(item -> instanceId.equals(item.vuln().getInstanceID()))
            .map(CorrelationWorkItem::category)
            .findFirst()
            .orElse("");
    }


    private String findDastIssueIdForValidation(CorrelationValidationResponse resp) {
        // Use the dastId field added to CorrelationValidationResponse proto,
        // falling back to the requestId-to-dastIssueId tracking map
        String dastId = resp.getDastId();
        if (dastId != null && !dastId.isEmpty()) {
            return dastId;
        }
        return validationRequestToDastId.get(resp.getRequestId());
    }

    // ─── Data transfer records ─────────────────────────────────────────

    record CorrelationWorkItem(String category, Vulnerability vuln, List<String> dastUrls) {}

    record ValidationWorkItem(String category, Vulnerability vuln, DastIssue dastIssue) {}

    /**
     * Interface for passing bucket data from the fcli-aviator module
     * into this fcli-aviator-common processor without a direct dependency
     * on {@code CategoryBucket}.
     */
    public record CorrelationBucketData(
        String category,
        List<Vulnerability> sastFindings,
        List<DastIssue> dastFindings
    ) {}

    // ─── Cleanup ───────────────────────────────────────────────────────

    @Override
    public synchronized void close() {
        isClosed.set(true);
        if (resultFuture != null && !resultFuture.isDone()) {
            resultFuture.completeExceptionally(new AviatorTechnicalException("Correlation stream processor closed"));
        }
    }
}
