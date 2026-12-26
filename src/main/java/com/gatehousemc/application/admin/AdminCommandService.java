package com.gatehousemc.application.admin;

import com.gatehousemc.application.DecisionService;
import com.gatehousemc.application.GatehouseStatusService;
import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.domain.DecisionAction;
import com.gatehousemc.domain.DecisionOutcome;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.domain.WhitelistRequest;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.port.WorkflowRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

/** Canonical application owner for all textual administrative commands. */
public final class AdminCommandService {
    private static final Logger LOGGER = LoggerFactory.getLogger(AdminCommandService.class);
    private static final int PAGE_SIZE = 10;
    private static final int RELOAD_TRIES = 40;

    private final WorkflowRepository repository;
    private final DecisionService decisions;
    private final RequestResolver resolver;
    private final AdminAuthorizationService authorization;
    private final ProviderPrincipalRegistry principals;
    private final SetupService setup;
    private final RuntimeControlPort runtimeControl;
    private final SettingsService settings;
    private final int pageSize;

    public AdminCommandService(WorkflowRepository repository, DecisionService decisions,
                               RequestResolver resolver, AdminAuthorizationService authorization) {
        this(repository, decisions, resolver, authorization, null, null, null);
    }

    public AdminCommandService(WorkflowRepository repository, DecisionService decisions,
                               RequestResolver resolver, AdminAuthorizationService authorization,
                               ProviderPrincipalRegistry principals) {
        this(repository, decisions, resolver, authorization, principals, null, null);
    }

    public AdminCommandService(WorkflowRepository repository, DecisionService decisions,
                               RequestResolver resolver, AdminAuthorizationService authorization,
                               ProviderPrincipalRegistry principals, SetupService setup) {
        this(repository, decisions, resolver, authorization, principals, setup, null);
    }

    public AdminCommandService(WorkflowRepository repository, DecisionService decisions,
                               RequestResolver resolver, AdminAuthorizationService authorization,
                               ProviderPrincipalRegistry principals, SetupService setup,
                               RuntimeControlPort runtimeControl) {
        this(repository, decisions, resolver, authorization, principals, setup, runtimeControl, null, PAGE_SIZE);
    }

    public AdminCommandService(WorkflowRepository repository, DecisionService decisions,
                               RequestResolver resolver, AdminAuthorizationService authorization,
                               ProviderPrincipalRegistry principals, SetupService setup,
                               RuntimeControlPort runtimeControl, SettingsService settings, int pageSize) {
        this.settings = settings;
        this.pageSize = pageSize;
        this.repository = Objects.requireNonNull(repository, "repository");
        this.decisions = Objects.requireNonNull(decisions, "decisions");
        this.resolver = Objects.requireNonNull(resolver, "resolver");
        this.authorization = Objects.requireNonNull(authorization, "authorization");
        this.principals = principals;
        this.setup = setup;
        this.runtimeControl = runtimeControl;
    }

    public CompletionStage<AdminCommandResult> execute(AdminCommand command, AdminPrincipal actor) {
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(actor, "actor");
        AdminCommandResult access = authorization.authorize(actor, command);
        if (!access.succeeded()) return CompletableFuture.completedFuture(access);
        try {
            return switch (command.kind()) {
                case HELP -> complete(AdminCommandResult.success(command, "Gatehouse administration: /gatehouse help"));
                case REQUESTS -> complete(requests(command));
                case SHOW -> complete(show(command));
                case APPROVE, DENY, BLOCK, REOPEN, UNDO -> decide(command, actor);
                case UNBLOCK -> complete(unblock(command, actor));
                case STATUS -> complete(status());
                case RELOAD -> runtimeControl == null ? complete(unavailable()) : runtimeControl.reload();
                case PROVIDER_STATUS -> runtimeControl == null ? complete(unavailable())
                        : runtimeControl.providerStatus(command.provider());
                case PROVIDER_TEST -> runtimeControl == null ? complete(unavailable())
                        : runtimeControl.providerTest(command.provider().orElseThrow());
                case ADMIN_LIST -> complete(adminList(command));
                case ADMIN_ADD, ADMIN_REMOVE -> complete(changeAdmins(command, actor));
                case SETUP_STATUS -> complete(setup == null ? unavailable() : setup.status(provider -> runtimeControl.botLink(provider).isPresent()));
                case SETUP_PROVIDER -> complete(setup == null ? unavailable() : setup.guide(command.provider().orElseThrow(),
                        runtimeControl == null ? Optional.empty() : runtimeControl.botLink(command.provider().orElseThrow())));
                case SETUP_BIND -> complete(AdminCommandResult.error(AdminCommandResultCode.INVALID_ARGUMENT,
                        Messages.get("setup.wrong_place")));
                case SETUP_CANCEL -> complete(setup == null ? unavailable() : setup.cancel(command.provider().orElseThrow()));
                case CONFIG_LIST, CONFIG_GET, CONFIG_SET, CONFIG_RESET, CONFIG_ADD, CONFIG_REMOVE -> config(command, actor);
                default -> complete(AdminCommandResult.error(AdminCommandResultCode.UNAVAILABLE,
                        "This Gatehouse command is not available in the current runtime."));
            };
        } catch (SecurityException error) {
            return complete(AdminCommandResult.error(AdminCommandResultCode.UNAUTHORIZED, error.getMessage()));
        } catch (RuntimeException error) {
            return complete(AdminCommandResult.error(AdminCommandResultCode.FAILED,
                    "Gatehouse command failed: " + error.getClass().getSimpleName()));
        }
    }

    /**
     * Completes a setup started in the game. Anyone may call this: the one-time code is the proof.
     * Call {@link #reloadAfterPairing()} once the answer has reached the chat.
     */
    public AdminCommandResult pair(SetupService.Pairing pairing) {
        return setup == null ? unavailable() : setup.pair(pairing);
    }

    public void reloadAfterPairing() {
        if (runtimeControl != null) runtimeControl.reload();
    }

    private CompletionStage<AdminCommandResult> config(AdminCommand command, AdminPrincipal actor) {
        // A chat manager may only manage that chat, and these settings reach into the game.
        if (!actor.provider().equals("minecraft") && !actor.provider().equals("console")) {
            throw new SecurityException(Messages.get("config.game_only"));
        }
        if (settings == null) return complete(unavailable());
        SettingsService.Change change = settings.execute(command);
        if (change.result().succeeded() && command.kind() != AdminCommand.Kind.CONFIG_LIST
                && command.kind() != AdminCommand.Kind.CONFIG_GET) {
            LOGGER.info("{}: {}", actor.displayName(), change.result().message());
        }
        if (!change.reload() || runtimeControl == null) return complete(change.result());
        return reload(RELOAD_TRIES).thenApply(reloaded -> reloaded.succeeded()
                ? AdminCommandResult.success(change.result().message() + " " + Messages.get("config.applied"))
                : AdminCommandResult.error(reloaded.code(), change.result().message() + " "
                        + Messages.get("config.not_applied", reloaded.message())));
    }

    /** Several settings are often changed in a row, so this waits for the reload before it instead of giving up. */
    private CompletionStage<AdminCommandResult> reload(int triesLeft) {
        return runtimeControl.reload().thenCompose(result -> {
            if (result.code() != AdminCommandResultCode.INVALID_STATE || triesLeft <= 1) return complete(result);
            return CompletableFuture.supplyAsync(() -> triesLeft - 1,
                    CompletableFuture.delayedExecutor(250, TimeUnit.MILLISECONDS)).thenCompose(this::reload);
        });
    }

    private AdminCommandResult requests(AdminCommand command) {
        int page = Math.max(1, command.page());
        int limit = Math.multiplyExact(page, pageSize);
        List<WhitelistRequest> all = repository.findByStatus(command.status(), limit);
        int from = Math.min((page - 1) * pageSize, all.size());
        int to = Math.min(from + pageSize, all.size());
        return AdminCommandResult.success(AdminCommand.Kind.REQUESTS,
                List.copyOf(all.subList(from, to)), Messages.get("command.requests_page", page));
    }

    private AdminCommandResult show(AdminCommand command) {
        RequestResolution resolution = resolver.resolve(command.request().orElseThrow(), RequestResolver.ResolutionPurpose.SHOW);
        return resultForResolution(resolution, command.kind());
    }

    private CompletionStage<AdminCommandResult> decide(AdminCommand command, AdminPrincipal actor) {
        RequestResolver.ResolutionPurpose purpose = RequestResolver.ResolutionPurpose.valueOf(command.kind().name());
        RequestResolution resolution = resolver.resolve(command.request().orElseThrow(), purpose);
        if (resolution.outcome() != RequestResolution.Outcome.FOUND) {
            return complete(resultForResolution(resolution, command.kind()));
        }
        WhitelistRequest request = resolution.request().orElseThrow();
        Optional<String> reason = command.reason();
        CompletionStage<com.gatehousemc.domain.DecisionResult> result;
        if (command.kind() == AdminCommand.Kind.REOPEN) {
            result = decisions.reopen(request.id(), actor, reason);
        } else {
            DecisionAction action = command.kind() == AdminCommand.Kind.UNDO
                    ? DecisionAction.UNDO : DecisionAction.valueOf(command.kind().name());
            result = decisions.decide(request.id(), action, actor, reason);
        }
        return result.handle((decision, error) -> {
            if (error != null) return AdminCommandResult.error(AdminCommandResultCode.FAILED, "Gatehouse decision failed");
            return decisionResult(decision, command.kind());
        });
    }

    private AdminCommandResult unblock(AdminCommand command, AdminPrincipal actor) {
        String username = command.username().orElseThrow();
        boolean removed = decisions.unblock(username.toLowerCase(java.util.Locale.ROOT), actor, command.reason().orElse(""));
        return removed ? AdminCommandResult.success(Messages.get("command.unblocked", username, actor.displayName()))
                : AdminCommandResult.error(AdminCommandResultCode.NOT_FOUND, Messages.get("command.no_block", username));
    }

    private AdminCommandResult status() {
        try {
            Optional<GatehouseStatusService.Snapshot> snapshot =
                    runtimeControl == null ? Optional.empty() : runtimeControl.status();
            if (snapshot.isPresent()) return AdminCommandResult.success(StatusText.render(snapshot.get()));
            long outbox = repository.pendingOutboxCount();
            int requests = repository.findByStatus(Optional.empty(), 500).size();
            return AdminCommandResult.success("health=HEALTHY requests=" + requests + " outbox=" + outbox);
        } catch (RuntimeException error) {
            return AdminCommandResult.error(AdminCommandResultCode.UNAVAILABLE,
                    "Gatehouse status unavailable: " + error.getClass().getSimpleName());
        }
    }

    private AdminCommandResult adminList(AdminCommand command) {
        if (principals == null) return unavailable();
        return AdminCommandResult.success(AdminCommand.Kind.ADMIN_LIST,
                principals.list(command.provider().orElseThrow()),
                "Configured principals for " + command.provider().orElseThrow());
    }

    private AdminCommandResult changeAdmins(AdminCommand command, AdminPrincipal actor) {
        try {
            return command.kind() == AdminCommand.Kind.ADMIN_ADD ? adminAdd(command, actor) : adminRemove(command, actor);
        } catch (IllegalArgumentException | IllegalStateException refused) {
            // These say what is wrong, for example that an ID is not a Discord ID.
            return AdminCommandResult.error(AdminCommandResultCode.INVALID_ARGUMENT, refused.getMessage());
        }
    }

    private AdminCommandResult adminAdd(AdminCommand command, AdminPrincipal actor) {
        if (principals == null) return unavailable();
        return AdminCommandResult.success(principals.add(actor, command.provider().orElseThrow(),
                command.principal().orElseThrow(), command.access().orElseThrow())
                + " " + Messages.get("command.reload_to_apply"));
    }

    private AdminCommandResult adminRemove(AdminCommand command, AdminPrincipal actor) {
        if (principals == null) return unavailable();
        return AdminCommandResult.success(principals.remove(actor, command.provider().orElseThrow(),
                command.principal().orElseThrow())
                + " " + Messages.get("command.reload_to_apply"));
    }

    private static AdminCommandResult unavailable() {
        return AdminCommandResult.error(AdminCommandResultCode.UNAVAILABLE,
                "This Gatehouse command is not available in the current runtime.");
    }

    private AdminCommandResult resultForResolution(RequestResolution resolution, AdminCommand.Kind kind) {
        return switch (resolution.outcome()) {
            case FOUND -> AdminCommandResult.success(kind, resolution.request().orElseThrow(), resolution.message());
            case NOT_FOUND -> AdminCommandResult.error(AdminCommandResultCode.NOT_FOUND, resolution.message());
            case AMBIGUOUS -> AdminCommandResult.error(AdminCommandResultCode.INVALID_ARGUMENT, resolution.message());
            case ACTIVE_CONFLICT -> AdminCommandResult.error(AdminCommandResultCode.CONFLICT, resolution.message());
            case INVALID_STATE -> AdminCommandResult.error(AdminCommandResultCode.INVALID_STATE, resolution.message());
        };
    }

    private AdminCommandResult decisionResult(com.gatehousemc.domain.DecisionResult result, AdminCommand.Kind kind) {
        AdminCommandResultCode code = switch (result.outcome()) {
            case APPROVED, DENIED, BLOCKED, UNDONE -> AdminCommandResultCode.SUCCESS;
            case ALREADY_PENDING, ALREADY_RESOLVED, RESOLVING -> AdminCommandResultCode.INVALID_STATE;
            case CONFLICT -> AdminCommandResultCode.CONFLICT;
            case NOT_FOUND -> AdminCommandResultCode.NOT_FOUND;
            case FAILED -> AdminCommandResultCode.FAILED;
        };
        return new AdminCommandResult(code, java.util.Optional.ofNullable(kind), result.request(), result.message());
    }

    private static CompletionStage<AdminCommandResult> complete(AdminCommandResult result) {
        return CompletableFuture.completedFuture(result);
    }
}
