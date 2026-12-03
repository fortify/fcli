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
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fortify.aviator.dastaudit.DastAuditClientMessage;
import com.fortify.aviator.dastaudit.DastAuditErrorResponse;
import com.fortify.aviator.dastaudit.DastAuditInitResponse;
import com.fortify.aviator.dastaudit.DastAuditPingRequest;
import com.fortify.aviator.dastaudit.DastAuditPongResponse;
import com.fortify.aviator.dastaudit.DastAuditRequest;
import com.fortify.aviator.dastaudit.DastAuditResponse;
import com.fortify.aviator.dastaudit.DastAuditServerMessage;
import com.fortify.aviator.dastaudit.DastAuditServiceGrpc;
import com.fortify.aviator.dastaudit.DastAuditStreamInitRequest;
import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator._common.exception.AviatorTechnicalException;
import com.fortify.cli.aviator.config.AviatorTimeout;
import com.fortify.cli.aviator.config.IAviatorLogger;
import com.fortify.cli.aviator.util.Constants;

import io.grpc.Status;
import io.grpc.stub.ClientCallStreamObserver;
import io.grpc.stub.ClientResponseObserver;
import io.grpc.stub.StreamObserver;

/**
 * Processes DAST findings through the Aviator DAST audit bidirectional stream.
 */
public class DastAuditStreamProcessor implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(DastAuditStreamProcessor.class);

    private final IAviatorLogger logger;
    private final DastAuditServiceGrpc.DastAuditServiceStub asyncStub;
    private final ScheduledExecutorService pingScheduler;
    private final long pingIntervalSeconds;
    private final Duration streamTimeout;
    private final AtomicBoolean isPinging = new AtomicBoolean(false);
    private final AtomicBoolean isClosed = new AtomicBoolean(false);
    private final AtomicBoolean isRpcCompleted = new AtomicBoolean(false);
    private final AtomicBoolean isRetryScheduled = new AtomicBoolean(false);
    private final AtomicInteger streamRetryCount = new AtomicInteger();
    private final AtomicInteger stagnantRetryCount = new AtomicInteger();
    private final AtomicLong streamGeneration = new AtomicLong();

    private volatile RequestHandler<DastAuditClientMessage> requestHandler;
    private ScheduledFuture<?> pingTask;
    private ScheduledFuture<?> retryTask;
    private volatile ClientCallStreamObserver<DastAuditClientMessage> activeRequestStream;
    private String streamId;
    private DastAuditStreamConfig config;
    private List<DastAuditWorkItem> workItems;
    private int totalReportedIssues;
    private int lastRetryCompletedCount;
    private StreamDeadline<DastAuditStreamResult> resultFuture;
    private final List<DastAuditResult> results = Collections.synchronizedList(new ArrayList<>());
    private final Map<String, String> requestIssueIds = new ConcurrentHashMap<>();
    private final Map<String, String> requestIdsByIssue = new ConcurrentHashMap<>();
    private final Set<String> completedRequestIds = ConcurrentHashMap.newKeySet();
    private final Set<String> pendingIssueIds = ConcurrentHashMap.newKeySet();
    private final RequestSendWindow<DastAuditClientMessage> sendWindow = new RequestSendWindow<>(
        Constants.INITIAL_REQUEST_WINDOW, message -> message.getAudit().getRequestId());
    private final Map<String, DastAuditClientMessage> requestMessages = new ConcurrentHashMap<>();
    private final Map<String, Integer> serverBusyAttempts = new ConcurrentHashMap<>();
    private volatile StreamInitializationTimeout initializationTimeout;
    private int reservedQuota;
    private int exceededCount;
    private boolean unlimitedQuota;
    private boolean quotaMetadataInitialized;
    private String quotaLastUpdated;
    private String nextQuotaUpdateMessage;

    public DastAuditStreamProcessor(
            IAviatorLogger logger,
            DastAuditServiceGrpc.DastAuditServiceStub asyncStub,
            ScheduledExecutorService pingScheduler,
            long pingIntervalSeconds) {
        this(logger, asyncStub, pingScheduler, pingIntervalSeconds, AviatorTimeout.DEFAULT);
    }


    public DastAuditStreamProcessor(
            IAviatorLogger logger,
            DastAuditServiceGrpc.DastAuditServiceStub asyncStub,
            ScheduledExecutorService pingScheduler,
            long pingIntervalSeconds,
            Duration streamTimeout) {
        this.logger = logger;
        this.asyncStub = asyncStub;
        this.pingScheduler = pingScheduler;
        this.pingIntervalSeconds = pingIntervalSeconds;
        this.streamTimeout = AviatorTimeout.requirePositive(streamTimeout);
    }

    public CompletableFuture<DastAuditStreamResult> process(
            DastAuditStreamConfig config,
            List<DastAuditWorkItem> workItems,
            int totalReportedIssues) {
        this.config = config;
        this.totalReportedIssues = totalReportedIssues;
        this.resultFuture = new StreamDeadline<>(streamTimeout, "Aviator DAST audit", pingScheduler, System::nanoTime);
        resultFuture.onTimeoutSnapshot(() -> createResultSnapshot(true));
        this.requestIdsByIssue.clear();
        this.completedRequestIds.clear();
        this.results.clear();
        this.streamRetryCount.set(0);
        this.stagnantRetryCount.set(0);
        this.lastRetryCompletedCount = 0;
        this.isClosed.set(false);
        this.quotaMetadataInitialized = false;
        initializeWorkItems(workItems);
        resultFuture.whenComplete((result, error) -> {
            closeInitializationTimeout();
            if (error == null) return;
            stopPingPong();
            if (retryTask != null) retryTask.cancel(false);
            if (requestHandler != null) requestHandler.abort();
        });
        resultFuture.arm();
        startStream();
        return resultFuture;
    }

    void initializeWorkItems(List<DastAuditWorkItem> items) {
        this.workItems = List.copyOf(items);
        this.pendingIssueIds.clear();
        items.forEach(item -> pendingIssueIds.add(item.issue().getId()));
    }

    private void startStream() {
        if (resultFuture.isDone() || isClosed.get()) return;
        this.streamId = UUID.randomUUID().toString();
        this.requestIssueIds.clear();
        this.sendWindow.clear();
        this.requestMessages.clear();
        this.serverBusyAttempts.clear();
        this.requestHandler = new RequestHandler<>(streamId);
        this.activeRequestStream = null;
        this.isRpcCompleted.set(false);
        this.isRetryScheduled.set(false);
        long generation = streamGeneration.incrementAndGet();
        LOG.debug("Starting DAST audit stream {} with {} pending findings and {} reported findings",
            streamId, pendingIssueIds.size(), totalReportedIssues);

        try {
            var attemptHandler = requestHandler;
            resultFuture.whenComplete((result, error) -> {
                if (error != null) attemptHandler.abort();
            });
            if (resultFuture.isDone()) return;
            var attemptTimeout = new StreamInitializationTimeout(pingScheduler,
                () -> attemptHandler.sendError(StreamInitializationTimeout.expiredError("DAST audit")));
            resultFuture.whenComplete((result, error) -> attemptTimeout.close());
            initializationTimeout = attemptTimeout;
            StreamObserver<DastAuditClientMessage> requestObserver =
                asyncStub.processDastAuditStream(new ResponseObserver(generation, attemptTimeout));
            if (generation != streamGeneration.get() || resultFuture.isDone()) return;
            attemptHandler.initialize(requestObserver);
            startPingPong();
            sendInit();
            attemptTimeout.arm();
        } catch (RuntimeException exception) {
            handleStreamError(exception);
        }
    }

    private void sendInit() {
        var init = DastAuditStreamInitRequest.newBuilder()
            .setToken(value(config.token()))
            .setApplicationName(value(config.applicationName()))
            .setStreamId(streamId)
            .setRequestId(UUID.randomUUID().toString())
            .setTotalReportedIssues(totalReportedIssues)
            .setTotalIssuesToAudit(pendingIssueIds.size());
        if (config.fprBuildId() != null) init.setFprBuildId(config.fprBuildId());
        if (config.sscApplicationName() != null) init.setSscApplicationName(config.sscApplicationName());
        if (config.sscApplicationVersion() != null) init.setSscApplicationVersion(config.sscApplicationVersion());
        sendRequest(DastAuditClientMessage.newBuilder().setInit(init).build());
    }

    private void handleInit(DastAuditInitResponse response) {
        if (!initializationTimeout.initialized()) return;
        if (!isSuccess(response.getStatus())) {
            fail(new AviatorSimpleException("DAST audit initialization failed: " + response.getStatusMessage()));
            return;
        }
        if (!quotaMetadataInitialized) {
            reservedQuota = response.getReservedQuota();
            exceededCount = response.getExceededCount();
            unlimitedQuota = response.getUnlimitedQuota();
            quotaLastUpdated = response.hasQuotaLastUpdated() ? response.getQuotaLastUpdated() : null;
            nextQuotaUpdateMessage = response.hasNextQuotaUpdateMessage() ? response.getNextQuotaUpdateMessage() : null;
            quotaMetadataInitialized = true;
        }
        List<DastAuditWorkItem> remainingWorkItems = remainingWorkItems();
        logger.info("DAST audit stream initialized; submitting " + remainingWorkItems.size() + " findings");
        sendWindow.enqueue(prepareAuditRequests(remainingWorkItems, streamId));
        sendQueuedRequests();
    }

    /** Sends queued audit requests while the in-flight window has free slots. */
    private void sendQueuedRequests() {
        if (requestHandler == null || requestHandler.isCompleted() || resultFuture.isDone()) return;
        for (DastAuditClientMessage request : sendWindow.drainSendable()) {
            sendRequest(request);
        }
    }

    List<DastAuditClientMessage> prepareAuditRequests(List<DastAuditWorkItem> items, String requestStreamId) {
        List<DastAuditClientMessage> requests = new ArrayList<>(items.size());
        for (DastAuditWorkItem item : items) {
            if (resultFuture != null && resultFuture.isDone()) break;
            String issueId = item.issue().getId();
            String requestId = requestIdsByIssue.computeIfAbsent(issueId, ignored -> UUID.randomUUID().toString());
            var request = DastAuditRequest.newBuilder()
                .setRequestId(requestId)
                .setStreamId(requestStreamId)
                .setFinding(DastAuditRequestMapper.toFindingContext(item.session(), item.issue()))
                .build();
            pendingIssueIds.add(issueId);
            requestIssueIds.put(requestId, issueId);
            LOG.debug("Preparing DAST issue {} with request {} on stream {}",
                issueId, requestId, requestStreamId);
            var message = DastAuditClientMessage.newBuilder().setAudit(request).build();
            requestMessages.put(requestId, message);
            requests.add(message);
        }
        return List.copyOf(requests);
    }

    int pendingRequestCount() {
        return pendingIssueIds.size();
    }

    List<DastAuditWorkItem> remainingWorkItems() {
        return workItems.stream()
            .filter(item -> pendingIssueIds.contains(item.issue().getId()))
            .toList();
    }

    String completeRequest(String requestId) {
        String issueId = requestIssueIds.remove(requestId);
        if (issueId != null) {
            pendingIssueIds.remove(issueId);
            completedRequestIds.add(requestId);
            requestMessages.remove(requestId);
            serverBusyAttempts.remove(requestId);
        }
        sendWindow.release(requestId);
        return issueId;
    }

    private void handleAudit(DastAuditResponse response) {
        synchronized (resultFuture) {
            if (!resultFuture.isActive()) return;
            String issueId = requestIssueIds.get(response.getRequestId());
            if (issueId == null) {
                LOG.warn("Ignoring DAST audit response for unknown or completed request {}", response.getRequestId());
                return;
            }
            var decision = response.hasDecision() ? response.getDecision() : null;
            LOG.debug("Received DAST audit response: issueId={}, requestId={}, status={}, confidence={}, tier={}, hasDecision={}",
                issueId, response.getRequestId(), response.getStatus(),
                decision != null ? decision.getConfidence() : null,
                decision != null ? decision.getTier() : null, decision != null);
            var result = DastAuditResponseMapper.map(response, issueId);
            if (!resultFuture.isActive()) return;
            results.add(result);
            completeRequest(response.getRequestId());
        }
        logger.progress("Audited %d of %d DAST findings", results.size(), workItems.size());
        completeRequestsIfDone();
        sendQueuedRequests();
    }

    private void handleError(DastAuditErrorResponse response) {
        if (ServerBusyBackoff.isServerBusy(response.getStatus()) && scheduleServerBusyRetry(response.getRequestId())) {
            return;
        }
        String issueId;
        synchronized (resultFuture) {
            if (!resultFuture.isActive()) return;
            issueId = requestIssueIds.get(response.getRequestId());
            if (issueId != null) {
                LOG.debug("Received DAST audit error response: issueId={}, requestId={}, status={}, statusMessage={}",
                    issueId, response.getRequestId(), response.getStatus(), response.getStatusMessage());
                DastAuditResult result = "SKIPPED".equalsIgnoreCase(response.getStatus())
                    ? DastAuditResult.Skipped.builder()
                        .issueId(issueId)
                        .statusMessage(response.getStatusMessage())
                        .build()
                    : DastAuditResult.Failure.builder()
                        .issueId(issueId)
                        .status(response.getStatus())
                        .statusMessage(response.getStatusMessage())
                        .build();
                if (!resultFuture.isActive()) return;
                results.add(result);
                completeRequest(response.getRequestId());
            }
        }
        if (issueId != null) {
            logger.progress("Audited %d of %d DAST findings", results.size(), workItems.size());
            completeRequestsIfDone();
            sendQueuedRequests();
        } else {
            if (completedRequestIds.contains(response.getRequestId())) {
                LOG.debug("Ignoring duplicate DAST audit error for completed request {}", response.getRequestId());
                return;
            }
            fail(new AviatorSimpleException("DAST audit error: " + response.getStatusMessage()));
        }
    }

    /**
     * Re-sends a request the server rejected as overloaded, after a backoff. The request keeps its
     * window slot while waiting, so retries cannot push in-flight work above the window.
     * Returns false when the request is unknown or has exhausted its retries.
     */
    private boolean scheduleServerBusyRetry(String requestId) {
        DastAuditClientMessage message = requestMessages.get(requestId);
        if (message == null || !requestIssueIds.containsKey(requestId)) return false;

        int attempt = serverBusyAttempts.merge(requestId, 1, Integer::sum);
        if (attempt > Constants.MAX_RETRIES) {
            LOG.warn("DAST audit request {} rejected as server busy {} times; giving up", requestId, attempt - 1);
            return false;
        }

        long delay = ServerBusyBackoff.delayMs(attempt);
        LOG.warn("Server busy for DAST audit request {}; retrying in {} ms (attempt {}/{})",
            requestId, delay, attempt, Constants.MAX_RETRIES);

        long generation = streamGeneration.get();
        Runnable resend = () -> {
            if (generation != streamGeneration.get() || resultFuture.isDone() || isClosed.get()
                    || !requestIssueIds.containsKey(requestId)) return;
            sendRequest(message);
        };
        resultFuture.schedule(resend, delay, TimeUnit.MILLISECONDS);
        return true;
    }

    private void handlePong(DastAuditPongResponse response) {
        LOG.debug("DAST audit pong received in {} ms", System.currentTimeMillis() - response.getClientTimestamp());
    }

    private void completeRequestsIfDone() {
        if (pendingIssueIds.isEmpty() && requestHandler != null && !requestHandler.isCompleted()) {
            requestHandler.complete();
        }
    }

    private class ResponseObserver implements ClientResponseObserver<DastAuditClientMessage, DastAuditServerMessage> {
        private final long generation;
        private final StreamInitializationTimeout attemptTimeout;

        private ResponseObserver(long generation, StreamInitializationTimeout attemptTimeout) {
            this.generation = generation;
            this.attemptTimeout = attemptTimeout;
        }

        private boolean isCurrent() {
            return generation == streamGeneration.get();
        }

        @Override
        public void beforeStart(ClientCallStreamObserver<DastAuditClientMessage> requestStream) {
            resultFuture.cancelOnFailure(requestStream);
            if (isCurrent()) {
                activeRequestStream = requestStream;
                if (resultFuture.isDone()) {
                    requestStream.cancel("Aviator DAST audit has already ended", null);
                }
            } else {
                requestStream.cancel("Obsolete Aviator DAST audit stream", null);
            }
        }

        @Override
        public void onNext(DastAuditServerMessage message) {
            if (!isCurrent() || resultFuture.isDone()) return;
            switch (message.getResponseTypeCase()) {
                case INIT -> handleInit(message.getInit());
                case AUDIT -> handleAudit(message.getAudit());
                case ERROR -> handleError(message.getError());
                case PONG -> handlePong(message.getPong());
                default -> LOG.warn("Unknown DAST audit response type: {}", message.getResponseTypeCase());
            }
        }

        @Override
        public void onError(Throwable throwable) {
            if (!isCurrent()) return;
            isRpcCompleted.set(true);
            if (resultFuture.isDone()) return;
            if (attemptTimeout.isExpired()) {
                stopPingPong();
                completeExceptionally(StreamInitializationTimeout.expiredError("DAST audit"));
                return;
            }
            handleStreamError(throwable);
        }

        @Override
        public void onCompleted() {
            if (!isCurrent()) return;
            isRpcCompleted.set(true);
            stopPingPong();
            if (resultFuture.isDone()) return;
            LOG.debug("DAST audit stream {} completed with {} terminal responses for {} submitted findings",
                streamId, results.size(), workItems.size());
            if (!pendingIssueIds.isEmpty()) {
                handleStreamError(Status.UNAVAILABLE
                    .withDescription("DAST audit stream completed before all findings received terminal responses")
                    .asRuntimeException());
                return;
            }
            completeSuccessfully();
        }
    }

    private void startPingPong() {
        if (pingScheduler == null || pingIntervalSeconds <= 0) return;
        pingTask = resultFuture.track(pingScheduler.scheduleAtFixedRate(() -> {
            if (resultFuture.isDone()) return;
            if (isPinging.compareAndSet(false, true)) {
                try {
                    if (requestHandler != null && requestHandler.isReady()) {
                        var ping = DastAuditPingRequest.newBuilder()
                            .setStreamId(streamId)
                            .setTimestamp(System.currentTimeMillis())
                            .build();
                        sendRequest(DastAuditClientMessage.newBuilder().setPing(ping).build());
                    }
                } finally {
                    isPinging.set(false);
                }
            }
        }, pingIntervalSeconds, pingIntervalSeconds, TimeUnit.SECONDS));
    }

    private void handleStreamError(Throwable throwable) {
        closeInitializationTimeout();
        stopPingPong();
        if (resultFuture.isDone() || isClosed.get() || isRetryScheduled.get()) return;

        synchronized (resultFuture) {
            if (!resultFuture.isActive()) return;
            if (pendingIssueIds.isEmpty()) {
                completeSuccessfully();
                return;
            }
        }

        if (isRetryableError(throwable) && canRetry(throwable)) {
            if (!isRetryScheduled.compareAndSet(false, true)) return;
            int retryAttempt = streamRetryCount.incrementAndGet();
            long delay = calculateStreamRetryDelay(retryAttempt);
            String maxAttempts = isInfiniteRetryError(throwable)
                ? "infinite" : String.valueOf(Constants.MAX_STREAM_RETRIES);
            logger.info("Retrying DAST audit stream (attempt %d/%s) after %d ms; %d findings remain",
                retryAttempt, maxAttempts, delay, pendingIssueIds.size());
            scheduleRetry(delay);
            return;
        }

        Status status = Status.fromThrowable(throwable);
        completeExceptionally(new AviatorTechnicalException(
            "DAST audit stream failed: " + status.getDescription(), throwable));
    }

    private boolean canRetry(Throwable throwable) {
        int completedCount = workItems.size() - pendingIssueIds.size();
        if (completedCount == lastRetryCompletedCount) {
            if (stagnantRetryCount.incrementAndGet() >= 3) {
                LOG.error("DAST audit stream made no progress after multiple retries");
                return false;
            }
        } else {
            stagnantRetryCount.set(0);
        }
        lastRetryCompletedCount = completedCount;
        return isInfiniteRetryError(throwable) || streamRetryCount.get() < Constants.MAX_STREAM_RETRIES;
    }

    private void scheduleRetry(long delay) {
        Runnable retry = () -> {
            if (!resultFuture.isDone() && !isClosed.get()) {
                isRetryScheduled.set(false);
                startStream();
            }
        };
        if (!isRpcCompleted.get() && activeRequestStream != null) {
            activeRequestStream.cancel("Retrying DAST audit stream", null);
        }
        retryTask = resultFuture.schedule(retry, delay, TimeUnit.MILLISECONDS);
    }

    static boolean isRetryableError(Throwable throwable) {
        Status status = Status.fromThrowable(throwable);
        String description = status.getDescription();
        return status.getCode() == Status.Code.UNAVAILABLE ||
            status.getCode() == Status.Code.INTERNAL && description != null &&
                (description.contains("RST_STREAM") || description.contains("PROTOCOL_ERROR"));
    }

    static boolean isInfiniteRetryError(Throwable throwable) {
        Status status = Status.fromThrowable(throwable);
        String description = status.getDescription();
        return status.getCode() == Status.Code.INTERNAL && description != null &&
            description.contains("PROTOCOL_ERROR");
    }

    static long calculateStreamRetryDelay(int retryCount) {
        long delay = (long) (Constants.STREAM_RETRY_BASE_DELAY_MS * Math.pow(2, retryCount - 1));
        return Math.min(delay, Constants.STREAM_RETRY_MAX_DELAY_MS) +
            ThreadLocalRandom.current().nextLong(1000);
    }

    private void sendRequest(DastAuditClientMessage request) {
        if (!resultFuture.isActive()) return;
        RequestHandler<DastAuditClientMessage> currentHandler = requestHandler;
        currentHandler.sendRequest(request).whenComplete((sent, throwable) -> {
            if (currentHandler != requestHandler || resultFuture.isDone() || isClosed.get()) return;
            if (throwable != null || !Boolean.TRUE.equals(sent)) {
                Throwable cause = throwable != null ? throwable : Status.UNAVAILABLE
                    .withDescription("Unable to send DAST audit stream request")
                    .asRuntimeException();
                handleStreamError(cause);
            }
        });
    }

    private void fail(RuntimeException exception) {
        stopPingPong();
        if (requestHandler != null && !requestHandler.isCompleted()) {
            requestHandler.sendError(exception);
        }
        completeExceptionally(exception);
    }

    private void completeExceptionally(RuntimeException exception) {
        if (!resultFuture.isDone()) resultFuture.completeExceptionally(exception);
    }

    private void completeSuccessfully() {
        synchronized (resultFuture) {
            if (!resultFuture.isDone()) {
                resultFuture.complete(createResultSnapshot(false));
            }
        }
    }

    private DastAuditStreamResult createResultSnapshot(boolean completedOnly) {
        synchronized (results) {
            return DastAuditStreamResult.builder()
                .results(results.stream()
                    .filter(result -> !completedOnly || result instanceof DastAuditResult.Success)
                    .toList())
                .reservedQuota(reservedQuota)
                .exceededCount(exceededCount)
                .unlimitedQuota(unlimitedQuota)
                .quotaLastUpdated(quotaLastUpdated)
                .nextQuotaUpdateMessage(nextQuotaUpdateMessage)
                .build();
        }
    }

    private void stopPingPong() {
        if (pingTask != null) pingTask.cancel(false);
    }

    private void closeInitializationTimeout() {
        var timeout = initializationTimeout;
        if (timeout != null) timeout.close();
    }

    private boolean isSuccess(String status) {
        return "SUCCESS".equalsIgnoreCase(status) || "OK".equalsIgnoreCase(status);
    }

    private String value(String value) {
        return value != null ? value : "";
    }

    @Override
    public void close() {
        isClosed.set(true);
        closeInitializationTimeout();
        stopPingPong();
        if (retryTask != null) retryTask.cancel(false);
        if (!isRpcCompleted.get() && activeRequestStream != null) {
            activeRequestStream.cancel("DAST audit stream processor closed", null);
        } else if (requestHandler != null && !requestHandler.isCompleted()) {
            requestHandler.sendError(new AviatorTechnicalException("DAST audit stream processor closed"));
        }
        if (resultFuture != null && !resultFuture.isDone()) {
            completeExceptionally(new AviatorTechnicalException("DAST audit stream processor closed"));
        }
    }
}