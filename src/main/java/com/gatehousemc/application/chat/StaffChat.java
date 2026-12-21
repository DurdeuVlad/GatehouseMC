package com.gatehousemc.application.chat;

import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.admin.AdminCommand;
import com.gatehousemc.application.admin.AdminCommandResult;
import com.gatehousemc.application.admin.AdminResultRenderer;
import com.gatehousemc.application.admin.RequestAction;
import com.gatehousemc.application.admin.RequestActionPolicy;
import com.gatehousemc.application.chat.ChatText.Click;
import com.gatehousemc.application.chat.ChatText.Color;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.domain.WhitelistRequest;
import com.gatehousemc.i18n.Messages;

import java.util.List;
import java.util.UUID;

/** Everything Gatehouse writes into staff chat, with clickable actions. */
public final class StaffChat {
    private StaffChat() {}

    /** Sent to online staff the moment a player is turned away for the first time. */
    public static ChatText newRequest(WhitelistRequest request) {
        ChatText.Builder chat = ChatText.builder()
                .hover(Messages.get("staff.new_request", request.identity().exactUsername()), Color.GOLD,
                        identityDetail(request.identity()));
        appendActions(chat, request);
        return chat.build();
    }

    /** Sent to staff when they join while requests are waiting. */
    public static ChatText waiting(int count) {
        return ChatText.builder()
                .text(count == 1 ? Messages.get("staff.waiting_one") : Messages.get("staff.waiting", count), Color.GOLD)
                .button(Messages.get("button.view"), Color.AQUA, Click.RUN, "/gatehouse requests")
                .build();
    }

    /** Command feedback for a player. The console gets {@link AdminResultRenderer} text instead. */
    public static ChatText result(AdminCommandResult result, AdminCapability capability) {
        boolean canDecide = capability != null && capability.includes(AdminCapability.DECIDE);
        Object value = result.value().orElse(null);
        if (value instanceof WhitelistRequest request) {
            ChatText.Builder chat = ChatText.builder().text(AdminResultRenderer.render(result), Color.PLAIN);
            if (canDecide) appendActions(chat, request);
            return chat.build();
        }
        boolean requestList = result.kind().filter(kind -> kind == AdminCommand.Kind.REQUESTS).isPresent();
        if (requestList && value instanceof List<?> rows && !rows.isEmpty()) {
            ChatText.Builder chat = ChatText.builder().text(result.message(), Color.GOLD);
            for (Object row : rows) {
                if (row instanceof WhitelistRequest request) appendRow(chat, request, canDecide);
            }
            return chat.build();
        }
        return ChatText.builder().text(AdminResultRenderer.render(result), Color.PLAIN).build();
    }

    private static void appendRow(ChatText.Builder chat, WhitelistRequest request, boolean canDecide) {
        chat.text("\n", Color.PLAIN)
                .hover(request.identity().exactUsername(), Color.PLAIN, identityDetail(request.identity()))
                .text(" " + request.status() + " x" + request.attemptCount(), color(request.status()));
        if (canDecide) appendActions(chat, request);
    }

    private static void appendActions(ChatText.Builder chat, WhitelistRequest request) {
        UUID id = request.id();
        RequestStatus status = request.status();
        for (RequestAction action : RequestAction.values()) {
            if (!RequestActionPolicy.allows(status, action)) continue;
            switch (action) {
                case APPROVE -> chat.button(Messages.get("button.approve"), Color.GREEN, Click.RUN, "/gatehouse approve " + id);
                case DENY -> chat.button(Messages.get("button.deny"), Color.RED, Click.RUN, "/gatehouse deny " + id);
                // Blocking lasts until someone lifts it, so the click only fills in the command.
                case BLOCK -> chat.button(Messages.get("button.block"), Color.GRAY, Click.SUGGEST, "/gatehouse block " + id + " ");
                case UNDO -> chat.button(Messages.get("button.undo"), Color.GRAY, Click.RUN, "/gatehouse undo " + id);
                case REOPEN -> chat.button(Messages.get("button.reopen"), Color.GRAY, Click.RUN, "/gatehouse reopen " + id);
            }
        }
    }

    private static String identityDetail(PlayerIdentity identity) {
        String origin = switch (identity.origin()) {
            case OFFLINE -> "request.identity";
            case ONLINE -> "request.identity.online";
            case BEDROCK -> "request.identity.bedrock";
        };
        return Messages.get(origin) + "\n" + identity.uuid();
    }

    private static Color color(RequestStatus status) {
        return switch (status) {
            case PENDING, RESOLVING -> Color.GOLD;
            case APPROVED -> Color.GREEN;
            case DENIED, BLOCKED -> Color.RED;
        };
    }
}
