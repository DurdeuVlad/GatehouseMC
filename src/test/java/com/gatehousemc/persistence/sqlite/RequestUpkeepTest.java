package com.gatehousemc.persistence.sqlite;

import com.gatehousemc.application.RequestAdmissionCache;
import com.gatehousemc.application.WhitelistRequestService;
import com.gatehousemc.application.admin.DefaultRequestResolver;
import com.gatehousemc.application.admin.RequestReference;
import com.gatehousemc.application.admin.RequestResolution;
import com.gatehousemc.application.admin.RequestResolver.ResolutionPurpose;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.domain.WhitelistRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Behavior that only shows up on servers that keep their database across updates and months. */
class RequestUpkeepTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID MOJANG = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    @TempDir Path temp;
    private SqliteDatabase database;
    private SqliteWorkflowRepository repository;
    private final List<WhitelistRequest> announced = new ArrayList<>();
    private WhitelistRequestService service;

    @BeforeEach
    void open() throws Exception {
        database = new SqliteDatabase(temp.resolve("requests.sqlite"), 5000);
        repository = new SqliteWorkflowRepository(database);
        service = new WhitelistRequestService(repository, () -> NOW, Duration.ofHours(24),
                new RequestAdmissionCache(() -> NOW), announced::add);
    }

    @AfterEach
    void close() throws Exception {
        repository.close();
    }

    @Test
    void staffHearAboutANewRequestOnce() {
        service.recordAttempt(PlayerIdentity.of("Alice"));
        service.recordAttempt(PlayerIdentity.of("Alice"));

        assertEquals(List.of("Alice"), announced.stream().map(request -> request.identity().exactUsername()).toList());
    }

    @Test
    void requestFromAnOlderVersionPicksUpTheRealUuid() {
        service.recordAttempt(PlayerIdentity.of("Notch"));

        service.recordAttempt(PlayerIdentity.of(MOJANG, "Notch"));

        assertEquals(MOJANG, repository.findActiveByName("notch").orElseThrow().identity().uuid());
    }

    @Test
    void anOfflineAttemptNeverReplacesAVerifiedUuid() {
        service.recordAttempt(PlayerIdentity.of(MOJANG, "Notch"));

        service.recordAttempt(PlayerIdentity.of("Notch"));

        assertEquals(MOJANG, repository.findActiveByName("notch").orElseThrow().identity().uuid());
    }

    @Test
    void namesThatLookLikeRequestIdsStillResolve() {
        service.recordAttempt(PlayerIdentity.of("DeadBeef"));

        RequestResolution resolution = new DefaultRequestResolver(repository)
                .resolve(RequestReference.parse("DeadBeef"), ResolutionPurpose.APPROVE);

        assertEquals(RequestResolution.Outcome.FOUND, resolution.outcome());
    }

    @Test
    void requestsMadeWithoutAProviderAreQueuedOnceWhenOneIsSetUp() throws Exception {
        service.recordAttempt(PlayerIdentity.of("Alice"));
        execute("UPDATE integration_outbox SET state='COMPLETE'");

        assertEquals(1, repository.requeueUnpublished(NOW));
        assertEquals(0, repository.requeueUnpublished(NOW));
        assertEquals(1, repository.pendingOutboxCount());
    }

    @Test
    void pruneRemovesOldNoiseAndKeepsDecisions() throws Exception {
        service.recordAttempt(PlayerIdentity.of("Alice"));
        service.recordAttempt(PlayerIdentity.of("Alice"));
        long everything = count("audit_log");
        execute("UPDATE integration_outbox SET state='COMPLETE'");

        assertEquals(0, repository.prune(NOW, NOW));
        assertEquals(everything, count("audit_log"));

        repository.prune(NOW.plusSeconds(1), NOW.plusSeconds(1));
        assertEquals(0, count("integration_outbox"));
        assertEquals(1, count("audit_log WHERE event_type='REQUEST_CREATED'"));
        assertEquals(0, count("audit_log WHERE event_type='ATTEMPT_UPDATED'"));
        assertEquals(1, count("whitelist_requests"));
    }

    private void execute(String sql) throws SQLException {
        try (Statement statement = database.connection().createStatement()) {
            statement.execute(sql);
        }
    }

    private long count(String from) throws SQLException {
        try (Statement statement = database.connection().createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM " + from)) {
            return result.getLong(1);
        }
    }
}
