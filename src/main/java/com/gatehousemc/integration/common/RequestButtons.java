package com.gatehousemc.integration.common;

import com.gatehousemc.application.ConfirmationStore;
import com.gatehousemc.application.DecisionService;
import com.gatehousemc.application.admin.AdminCommand;
import com.gatehousemc.application.admin.AdminCommandService;
import com.gatehousemc.application.admin.AdminResultRenderer;
import com.gatehousemc.application.admin.RequestAction;
import com.gatehousemc.application.admin.RequestActionPolicy;
import com.gatehousemc.application.admin.RequestReference;
import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.domain.DecisionAction;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.domain.RequestView;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.integration.common.CallbackActionParser.ParsedCallback;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * What the buttons under a request do in Discord and Telegram. Every press leaves a message with
 * working buttons, also when the confirmation expired or the server restarted in between.
 */
public final class RequestButtons {
    /** The question shown instead of the request until someone confirms or cancels. */
    public record Prompt(String text, String token, UUID requestId) {}

    /** Show the card, show the prompt, or leave the message alone. The note goes only to the person who pressed. */
    public record Result(Optional<RequestView> card, Optional<Prompt> prompt, String note) {
        static Result card(RequestView request, String note) {
            return new Result(Optional.of(request), Optional.empty(), note);
        }

        static Result note(String note) {
            return new Result(Optional.empty(), Optional.empty(), note);
        }
    }

    private final DecisionService decisions;
    private final AdminCommandService commands;
    private final ConfirmationStore confirmations;
    private final boolean confirm;

    public RequestButtons(DecisionService decisions, AdminCommandService commands, ConfirmationStore confirmations) {
        this(decisions, commands, confirmations, true);
    }

    /** Without {@code confirm} one press decides. */
    public RequestButtons(DecisionService decisions, AdminCommandService commands, ConfirmationStore confirmations,
                          boolean confirm) {
        this.confirm = confirm;
        this.decisions = decisions;
        this.commands = commands;
        this.confirmations = confirmations;
    }

    public CompletionStage<Result> press(ParsedCallback callback, AdminPrincipal actor) {
        Optional<ConfirmationStore.Confirmation> pending =
                Optional.ofNullable(callback.token()).flatMap(confirmations::find);
        UUID requestId = callback.requestId() != null ? callback.requestId()
                : pending.map(ConfirmationStore.Confirmation::requestId).orElse(null);
        // Buttons from before 1.3.1 carry no request, so an expired one cannot be restored.
        if (requestId == null) return done(Result.note(Messages.get("confirm.expired")));
        Optional<RequestView> found = decisions.findRequest(requestId);
        if (found.isEmpty()) return done(Result.note(Messages.get("command.request_not_found")));
        RequestView request = found.get();
        return switch (callback.kind()) {
            case PRIMARY -> confirm ? done(ask(request, callback.action(), actor))
                    : decideAtOnce(request, callback.action(), actor);
            case CONFIRM -> confirm(request, callback.token(), actor);
            case CANCEL -> {
                // Anyone who may decide can cancel, so one person cannot leave a request blocked for the others.
                if (callback.token() != null) confirmations.discard(callback.token());
                yield done(Result.card(request, ""));
            }
        };
    }

    private Result ask(RequestView request, DecisionAction pressed, AdminPrincipal actor) {
        RequestAction action = action(pressed, request.status());
        if (!RequestActionPolicy.allows(request.status(), action)) {
            return Result.card(request, Messages.get("decision.already_resolved"));
        }
        ConfirmationStore.Confirmation confirmation = confirmations.issue(
                actor.provider(), actor.externalId(), request.id(), action, request.status());
        String text = Messages.get("confirm." + action.name().toLowerCase(java.util.Locale.ROOT),
                request.identity().exactUsername(), request.id().toString().substring(0, 8));
        return new Result(Optional.empty(), Optional.of(new Prompt(text, confirmation.token(), request.id())), "");
    }

    private CompletionStage<Result> decideAtOnce(RequestView request, DecisionAction pressed, AdminPrincipal actor) {
        RequestAction action = action(pressed, request.status());
        if (!RequestActionPolicy.allows(request.status(), action)) {
            return done(Result.card(request, Messages.get("decision.already_resolved")));
        }
        return decide(action, request, actor);
    }

    private CompletionStage<Result> confirm(RequestView request, String token, AdminPrincipal actor) {
        if (token == null) return done(Result.card(request, Messages.get("confirm.expired")));
        ConfirmationStore.ConsumeResult consumed = confirmations.consume(
                token, actor.provider(), actor.externalId(), request.status());
        return switch (consumed.status()) {
            case CONSUMED -> decide(consumed.confirmation().orElseThrow().action(), request, actor);
            case WRONG_ACTOR, WRONG_PROVIDER -> done(Result.note(Messages.get("confirm.wrong_person")));
            case STALE -> done(Result.card(request, Messages.get("decision.already_resolved")));
            case EXPIRED, MISSING, MISSING_REQUEST -> done(Result.card(request, Messages.get("confirm.expired")));
        };
    }

    private CompletionStage<Result> decide(RequestAction action, RequestView before, AdminPrincipal actor) {
        AdminCommand command = AdminCommand.base(AdminCommand.Kind.valueOf(action.name()))
                .withRequest(RequestReference.parse(before.id().toString()), null);
        return commands.execute(command, actor).handle((result, error) -> {
            String note = error == null ? AdminResultRenderer.render(result) : Messages.get("provider.decision_failed");
            return Result.card(decisions.findRequest(before.id()).orElse(before), note);
        });
    }

    private static RequestAction action(DecisionAction pressed, RequestStatus status) {
        return switch (pressed) {
            case APPROVE -> RequestAction.APPROVE;
            case DENY -> RequestAction.DENY;
            case BLOCK -> RequestAction.BLOCK;
            case UNDO -> status == RequestStatus.APPROVED ? RequestAction.UNDO : RequestAction.REOPEN;
        };
    }

    private static CompletionStage<Result> done(Result result) {
        return CompletableFuture.completedFuture(result);
    }
}
