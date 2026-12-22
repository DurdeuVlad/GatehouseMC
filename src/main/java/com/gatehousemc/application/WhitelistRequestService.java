package com.gatehousemc.application;

import com.gatehousemc.domain.AttemptOutcome;
import com.gatehousemc.domain.AttemptState;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.domain.WhitelistRequest;
import com.gatehousemc.port.ClockPort;
import com.gatehousemc.port.StaffNotifier;
import com.gatehousemc.port.WorkflowRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class WhitelistRequestService {
    private static final Logger LOGGER = LoggerFactory.getLogger(WhitelistRequestService.class);
    private final WorkflowRepository repository;
    private final ClockPort clock;
    private final Duration denialCooldown;
    private final RequestAdmissionCache cache;
    private final StaffNotifier staff;

    public WhitelistRequestService(WorkflowRepository repository, ClockPort clock, Duration denialCooldown,
                                   RequestAdmissionCache cache) {
        this(repository, clock, denialCooldown, cache, StaffNotifier.NONE);
    }

    public WhitelistRequestService(WorkflowRepository repository, ClockPort clock, Duration denialCooldown,
                                   RequestAdmissionCache cache, StaffNotifier staff) {
        this.staff = Objects.requireNonNull(staff, "staff");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.denialCooldown = Objects.requireNonNull(denialCooldown, "denialCooldown");
        this.cache = Objects.requireNonNull(cache, "cache");
    }

    public AttemptOutcome recordAttempt(PlayerIdentity identity) {
        return recordAttempt(identity, 1, clock.now());
    }

    public AttemptOutcome recordAttempt(PlayerIdentity identity, long attemptDelta, Instant observedAt) {
        if (attemptDelta < 1) throw new IllegalArgumentException("attemptDelta must be positive");
        // The degraded latch must not short-circuit here: AdmissionWorker only lets
        // a bounded probe reach this method while degraded, and a successful probe
        // is the only way the latch can clear without a reload/restart.
        AttemptOutcome outcome = repository.recordAttempt(identity, observedAt, denialCooldown, attemptDelta);
        switch (outcome.state()) {
            case CREATED, PENDING -> cache.put(identity.normalizedUsername(), AdmissionState.pending());
            case DENIED_COOLDOWN -> cache.put(identity.normalizedUsername(), AdmissionState.deniedUntil(outcome.cooldownUntil()));
            case BLOCKED -> cache.put(identity.normalizedUsername(), AdmissionState.blocked());
            case DEGRADED -> {
                cache.put(identity.normalizedUsername(), AdmissionState.degraded());
                cache.markDegraded(true);
            }
        }
        if (outcome.state() != AttemptState.DEGRADED) cache.markDegraded(false);
        if (outcome.state() == AttemptState.CREATED) outcome.request().ifPresent(this::announce);
        return outcome;
    }

    private void announce(WhitelistRequest request) {
        LOGGER.info("{} asked to join. Approve with: /gatehouse approve {}",
                request.identity().exactUsername(), request.identity().exactUsername());
        try {
            staff.requestCreated(request);
        } catch (RuntimeException error) {
            LOGGER.warn("Could not notify online staff about a new request", error);
        }
    }

    public RequestAdmissionCache cache() {
        return cache;
    }

    public void hydrateCache() {
        repository.findByStatus(Optional.of(RequestStatus.PENDING), Integer.MAX_VALUE)
                .forEach(request -> cache.put(request.identity().normalizedUsername(), AdmissionState.pending()));
        List<WhitelistRequest> blockedRequests = repository.findByStatus(Optional.of(RequestStatus.BLOCKED), Integer.MAX_VALUE);
        for (WhitelistRequest request : blockedRequests) {
            try {
                if (repository.isBlocked(request.identity().normalizedUsername())) {
                    cache.put(request.identity().normalizedUsername(), AdmissionState.blocked());
                }
            } catch (RuntimeException error) {
                LOGGER.warn("Failed to check block status for {} during cache hydration", request.identity().normalizedUsername(), error);
            }
        }
        repository.findByStatus(Optional.of(RequestStatus.DENIED), Integer.MAX_VALUE)
                .forEach(request -> {
                    Instant deniedUntil = request.resolvedAt().plus(denialCooldown);
                    if (deniedUntil.isAfter(clock.now())) {
                        cache.put(request.identity().normalizedUsername(), AdmissionState.deniedUntil(deniedUntil));
                    }
                });
    }
}
