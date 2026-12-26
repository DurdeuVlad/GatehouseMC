package com.gatehousemc.application;

import com.gatehousemc.domain.OutboxEvent;
import com.gatehousemc.domain.RequestView;
import com.gatehousemc.domain.WhitelistRequest;
import com.gatehousemc.port.ClockPort;
import com.gatehousemc.port.RetryLaterException;
import com.gatehousemc.port.WorkflowRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class OutboxWorker implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger(OutboxWorker.class);
    private static final Duration DELIVERED_RETENTION = Duration.ofDays(7);
    private static final Duration ATTEMPT_AUDIT_RETENTION = Duration.ofDays(30);
    private final WorkflowRepository repository;
    private final ApprovalInterfaceRouter router;
    private final ClockPort clock;
    private final Duration providerRefreshCadence;
    private final Duration keepDelivered;
    private final Duration keepAttempts;
    private final ScheduledExecutorService executor;
    private final ConcurrentMap<UUID, FailureTracker> failureTrackers = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Instant> lastAttemptPublication = new ConcurrentHashMap<>();

    static final class FailureTracker {
        String signature;
        final Instant firstFailureTime;
        Instant lastWarnTime;
        int consecutiveFailures;

        FailureTracker(String signature, Instant now) {
            this.signature = signature;
            this.firstFailureTime = now;
            this.lastWarnTime = now;
            this.consecutiveFailures = 1;
        }

        int consecutiveFailures() {
            return consecutiveFailures;
        }
    }

    public OutboxWorker(WorkflowRepository repository, ApprovalInterfaceRouter router, ClockPort clock) {
        this(repository, router, clock, Duration.ZERO);
    }

    public OutboxWorker(WorkflowRepository repository, ApprovalInterfaceRouter router, ClockPort clock,
                        Duration providerRefreshCadence) {
        this(repository, router, clock, providerRefreshCadence, DELIVERED_RETENTION, ATTEMPT_AUDIT_RETENTION);
    }

    public OutboxWorker(WorkflowRepository repository, ApprovalInterfaceRouter router, ClockPort clock,
                        Duration providerRefreshCadence, Duration keepDelivered, Duration keepAttempts) {
        this.keepDelivered = Objects.requireNonNull(keepDelivered, "keepDelivered");
        this.keepAttempts = Objects.requireNonNull(keepAttempts, "keepAttempts");
        this.repository = repository;
        this.router = router;
        this.clock = clock;
        this.providerRefreshCadence = Objects.requireNonNull(providerRefreshCadence, "providerRefreshCadence");
        this.executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "gatehousemc-outbox");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void start() {
        executor.scheduleWithFixedDelay(this::drain, 0, 500, TimeUnit.MILLISECONDS);
        executor.scheduleWithFixedDelay(this::prune, 1, 24 * 60, TimeUnit.MINUTES);
    }

    /** Keeps the database from growing with every reconnect on a long-lived server. */
    void prune() {
        try {
            Instant now = clock.now();
            repository.prune(now.minus(keepDelivered), now.minus(keepAttempts));
        } catch (RuntimeException error) {
            LOGGER.warn("outbox.prune_failed errorType={}", error.getClass().getSimpleName());
        }
    }

    public void drain() {
        List<OutboxEvent> events;
        try {
            events = repository.readyOutbox(clock.now(), 25);
        } catch (RuntimeException error) {
            LOGGER.warn("outbox.poll_failed errorType={}", error.getClass().getSimpleName());
            return;
        }
        for (OutboxEvent event : events) {
            try {
                process(event);
            } catch (RuntimeException error) {
                retry(event, error);
            }
        }
    }

    private void process(OutboxEvent event) {
        WhitelistRequest request = repository.findById(event.aggregateId()).orElse(null);
        if (request == null) {
            failureTrackers.remove(event.id());
            repository.completeOutbox(event.id(), clock.now());
            return;
        }
        switch (event.eventType()) {
            case "REQUEST_CREATED" -> processCreated(event, request);
            case "REQUEST_RESOLVED", "REQUEST_UPDATED", "REQUEST_ATTEMPT_UPDATED" -> processUpdate(event, request);
            default -> {
                failureTrackers.remove(event.id());
                repository.completeOutbox(event.id(), clock.now());
            }
        }
    }

    private void processCreated(OutboxEvent event, WhitelistRequest request) {
        List<com.gatehousemc.domain.PublicationRef> existing = repository.publications(request.id());
        router.publish(RequestView.from(request), existing).whenComplete((publications, error) -> {
            Throwable failure = error;
            try {
                saveSuccessfulPublications(request.id(), publications, error);
            } catch (RuntimeException storageError) {
                failure = storageError;
            }
            finish(event, failure);
        });
    }

    private void processUpdate(OutboxEvent event, WhitelistRequest request) {
        boolean attemptOnly = "REQUEST_ATTEMPT_UPDATED".equals(event.eventType());
        Instant now = clock.now();
        if (attemptOnly && !providerRefreshCadence.isZero()) {
            Instant last = lastAttemptPublication.get(request.id());
            if (last != null && now.isBefore(last.plus(providerRefreshCadence))) {
                repository.deferOutbox(event.id(), last.plus(providerRefreshCadence), now);
                return;
            }
        }
        router.updateAll(repository.publications(request.id()), RequestView.from(request))
                .whenComplete((ignored, error) -> {
                    if (error == null && attemptOnly) lastAttemptPublication.put(request.id(), clock.now());
                    if (error == null && !attemptOnly) lastAttemptPublication.remove(request.id());
                    finish(event, error);
                });
    }

    private void saveSuccessfulPublications(UUID requestId, List<com.gatehousemc.domain.PublicationRef> publications, Throwable error) {
        if (publications != null) {
            publications.forEach(publication -> repository.savePublication(requestId, publication, clock.now()));
        }
        FanoutPublishException partial = findCause(error, FanoutPublishException.class);
        if (partial != null) {
            partial.successfulPublications().forEach(publication -> repository.savePublication(requestId, publication, clock.now()));
        }
    }

    private void retry(OutboxEvent event, Throwable error) {
        logPublishFailure(event, error);
        try {
            repository.retryOutbox(event.id(), nextAttempt(event, error), safeMessage(error), clock.now());
        } catch (RuntimeException storageError) {
            LOGGER.warn("outbox.persistence.failed operation=retry errorType={}",
                    storageError.getClass().getSimpleName());
        }
    }

    private void finish(OutboxEvent event, Throwable error) {
        try {
            if (error == null) {
                failureTrackers.remove(event.id());
                repository.completeOutbox(event.id(), clock.now());
            } else {
                logPublishFailure(event, error);
                repository.retryOutbox(event.id(), nextAttempt(event, error), safeMessage(error), clock.now());
            }
        } catch (RuntimeException storageError) {
            LOGGER.warn("outbox.persistence.failed operation=finish errorType={}",
                    storageError.getClass().getSimpleName());
        }
    }

    private void logPublishFailure(OutboxEvent event, Throwable error) {
        Throwable root = rootCause(error);
        String errorType = root.getClass().getSimpleName();
        String errorMessage = root.getMessage() != null ? root.getMessage() : "";
        String failureSignature = errorType + ": " + errorMessage;
        Instant now = clock.now();

        FailureTracker tracker = failureTrackers.get(event.id());
        if (tracker == null) {
            if (failureTrackers.size() > 1000) {
                failureTrackers.clear();
            }
            failureTrackers.put(event.id(), new FailureTracker(failureSignature, now));
            LOGGER.warn("outbox.publish_failed eventId={} errorType={} message=\"{}\"",
                    event.id(), errorType, errorMessage);
            return;
        }

        boolean causeChanged = !Objects.equals(tracker.signature, failureSignature);
        if (causeChanged) {
            tracker.signature = failureSignature;
            tracker.lastWarnTime = now;
            tracker.consecutiveFailures = 1;
            LOGGER.warn("outbox.publish_failed eventId={} errorType={} message=\"{}\" (failure reason changed)",
                    event.id(), errorType, errorMessage);
            return;
        }

        tracker.consecutiveFailures++;
        boolean thresholdReached = (tracker.consecutiveFailures % 10 == 0)
                || Duration.between(tracker.lastWarnTime, now).compareTo(Duration.ofHours(1)) >= 0;

        if (thresholdReached) {
            tracker.lastWarnTime = now;
            LOGGER.warn("outbox.publish_failed eventId={} attempts={} errorType={} message=\"{}\" (still failing)",
                    event.id(), event.attempts() + 1, errorType, errorMessage);
        } else {
            LOGGER.debug("outbox.publish_retry_failed eventId={} attempts={} errorType={} message=\"{}\"",
                    event.id(), event.attempts() + 1, errorType, errorMessage);
        }
    }

    private Instant nextAttempt(OutboxEvent event, Throwable error) {
        long seconds = Math.max(Math.min(300, 1L << Math.min(event.attempts(), 8)),
                RetryLaterException.waitIn(error).toSeconds());
        return clock.now().plus(Duration.ofSeconds(seconds));
    }

    private static String safeMessage(Throwable error) {
        if (error == null) return "";
        Throwable root = rootCause(error);
        String type = root.getClass().getSimpleName();
        String msg = root.getMessage();
        if (msg == null || msg.isBlank()) return type;
        return type + ": " + (msg.length() > 255 ? msg.substring(0, 255) : msg);
    }

    private static Throwable rootCause(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause;
    }

    private static <T extends Throwable> T findCause(Throwable error, Class<T> type) {
        Throwable current = error;
        while (current != null) {
            if (type.isInstance(current)) return type.cast(current);
            current = current.getCause();
        }
        return null;
    }

    FailureTracker failureTracker(UUID eventId) {
        return failureTrackers.get(eventId);
    }

    void handleFinish(OutboxEvent event, Throwable error) {
        finish(event, error);
    }

    @Override
    public void close() {
        failureTrackers.clear();
        lastAttemptPublication.clear();
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }
}
