package com.gatehousemc.integration.common;

import com.gatehousemc.application.ConfirmationStore;
import com.gatehousemc.application.DecisionService;
import com.gatehousemc.application.RequestAdmissionCache;
import com.gatehousemc.application.admin.AdminAuthorizationService;
import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.admin.AdminCommandService;
import com.gatehousemc.application.admin.DefaultRequestResolver;
import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.domain.DecisionAction;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.integration.common.RequestButtons.Prompt;
import com.gatehousemc.integration.common.RequestButtons.Result;
import com.gatehousemc.persistence.sqlite.SqliteDatabase;
import com.gatehousemc.persistence.sqlite.SqliteWorkflowRepository;
import com.gatehousemc.port.VanillaWhitelistPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestButtonsTest {
    private static final AdminPrincipal ANNA = new AdminPrincipal("telegram", "1", "Anna");
    private static final AdminPrincipal BEN = new AdminPrincipal("telegram", "2", "Ben");
    private static final AdminPrincipal VIEWER = new AdminPrincipal("telegram", "3", "Vera");

    @TempDir Path temp;
    private final Set<String> whitelist = new HashSet<>();
    private Instant now = Instant.parse("2026-12-22T12:00:00Z");
    private SqliteWorkflowRepository repository;
    private DecisionService decisions;
    private AdminCommandService commands;
    private RequestButtons buttons;
    private UUID requestId;

    @BeforeEach
    void someoneIsWaiting() throws Exception {
        Messages.load("en_us");
        repository = new SqliteWorkflowRepository(new SqliteDatabase(temp.resolve("requests.sqlite"), 5000));
        decisions = new DecisionService(repository, new Whitelist(), () -> now, new RequestAdmissionCache());
        commands = new AdminCommandService(repository, decisions, new DefaultRequestResolver(repository),
                new AdminAuthorizationService(actor -> Optional.of(
                        actor.equals(VIEWER) ? AdminCapability.VIEW : AdminCapability.DECIDE)), null, null, null);
        restart();
        repository.recordAttempt(PlayerIdentity.of("Steve"), now, Duration.ZERO);
        requestId = repository.findActiveByName("steve").orElseThrow().id();
    }

    @AfterEach
    void close() throws Exception {
        repository.close();
    }

    @Test
    void approvingTakesAConfirmation() {
        Prompt prompt = ask(DecisionAction.APPROVE, ANNA);
        assertTrue(prompt.text().contains("Steve"));
        assertFalse(whitelist.contains("Steve"));

        assertEquals(RequestStatus.APPROVED, card(confirm(prompt, ANNA)));
        assertTrue(whitelist.contains("Steve"));
    }

    @Test
    void aForgottenConfirmationGivesTheButtonsBack() {
        Prompt prompt = ask(DecisionAction.APPROVE, ANNA);
        now = now.plus(ConfirmationStore.TTL).plusSeconds(1);

        Result result = confirm(prompt, ANNA);

        assertEquals(RequestStatus.PENDING, card(result));
        assertEquals("That took too long. Press the button again.", result.note());
        assertFalse(whitelist.contains("Steve"));
    }

    @Test
    void aRestartGivesTheButtonsBack() {
        Prompt prompt = ask(DecisionAction.DENY, ANNA);
        restart();

        assertEquals(RequestStatus.PENDING, card(confirm(prompt, ANNA)));
        assertEquals(RequestStatus.PENDING, card(press(CallbackActionParser.formatCancelToken(prompt.token(), requestId), ANNA)));
    }

    @Test
    void someoneElseCanCancelButNotConfirm() {
        Prompt prompt = ask(DecisionAction.APPROVE, ANNA);

        Result refused = confirm(prompt, BEN);
        assertTrue(refused.card().isEmpty() && refused.prompt().isEmpty());
        assertTrue(refused.note().startsWith("Someone else pressed this button first"));

        assertEquals(RequestStatus.PENDING, card(press(CallbackActionParser.formatCancelToken(prompt.token(), requestId), BEN)));
        assertEquals(RequestStatus.PENDING, card(confirm(prompt, ANNA)));
        assertFalse(whitelist.contains("Steve"));
    }

    @Test
    void aViewerIsToldAndTheButtonsStay() {
        Result result = confirm(ask(DecisionAction.APPROVE, VIEWER), VIEWER);

        assertEquals(RequestStatus.PENDING, card(result));
        assertTrue(result.note().contains("requires DECIDE access"), result.note());
        assertFalse(whitelist.contains("Steve"));
    }

    @Test
    void aSecondDecisionShowsTheFirst() {
        Prompt slow = ask(DecisionAction.DENY, BEN);
        confirm(ask(DecisionAction.APPROVE, ANNA), ANNA);

        assertEquals(RequestStatus.APPROVED, card(confirm(slow, BEN)));
        assertEquals(RequestStatus.APPROVED, card(press(CallbackActionParser.formatPrimary(DecisionAction.DENY, requestId), BEN)));
        assertTrue(whitelist.contains("Steve"));
    }

    @Test
    void anOldConfirmButtonNeverDecides() {
        assertEquals(RequestStatus.PENDING, card(press(CallbackActionParser.formatConfirm(DecisionAction.APPROVE, requestId), VIEWER)));
        assertEquals("That took too long. Press the button again.", press("wr:k:0123456789abcdef", ANNA).note());
    }

    @Test
    void buttonsFitTelegramsLimit() {
        Prompt prompt = ask(DecisionAction.APPROVE, ANNA);
        assertTrue(CallbackActionParser.formatConfirmToken(prompt.token(), requestId).length() <= 64);
    }

    @Test
    void withoutConfirmationOnePressDecides() {
        buttons = new RequestButtons(decisions, commands, new ConfirmationStore(() -> now), false);
        Result result = press(CallbackActionParser.formatPrimary(DecisionAction.APPROVE, requestId), ANNA);
        assertTrue(result.prompt().isEmpty());
        assertEquals(RequestStatus.APPROVED, card(result));
        assertTrue(whitelist.contains("Steve"));

        Result late = press(CallbackActionParser.formatPrimary(DecisionAction.DENY, requestId), BEN);
        assertEquals(RequestStatus.APPROVED, card(late));
        assertTrue(whitelist.contains("Steve"));
    }

    private void restart() {
        buttons = new RequestButtons(decisions, commands, new ConfirmationStore(() -> now));
    }

    private Prompt ask(DecisionAction action, AdminPrincipal actor) {
        return press(CallbackActionParser.formatPrimary(action, requestId), actor).prompt().orElseThrow();
    }

    private Result confirm(Prompt prompt, AdminPrincipal actor) {
        return press(CallbackActionParser.formatConfirmToken(prompt.token(), prompt.requestId()), actor);
    }

    private Result press(String button, AdminPrincipal actor) {
        return buttons.press(CallbackActionParser.parse(button), actor).toCompletableFuture().join();
    }

    private static RequestStatus card(Result result) {
        return result.card().orElseThrow().status();
    }

    private final class Whitelist implements VanillaWhitelistPort {
        @Override public CompletableFuture<Boolean> isWhitelisted(PlayerIdentity identity) {
            return CompletableFuture.completedFuture(whitelist.contains(identity.exactUsername()));
        }
        @Override public CompletableFuture<Void> addExactProfile(PlayerIdentity identity) {
            whitelist.add(identity.exactUsername());
            return CompletableFuture.completedFuture(null);
        }
        @Override public CompletableFuture<Void> removeExactProfile(PlayerIdentity identity) {
            whitelist.remove(identity.exactUsername());
            return CompletableFuture.completedFuture(null);
        }
    }
}
