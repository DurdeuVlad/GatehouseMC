package com.gatehousemc.integration.discord;

import com.gatehousemc.application.admin.RequestAction;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.DecisionAction;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.integration.common.CallbackActionParser;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** How a request looks in Discord, as set in the config: plain text or a colored card, and which buttons. */
record DiscordCards(ModConfig.Discord config, ModConfig.Buttons look) {
    static final DiscordCards DEFAULT =
            new DiscordCards(new ModConfig.Discord(false, "", "", "", List.of(), List.of()), ModConfig.Buttons.DEFAULT);

    /** A new message: the request itself, or the reply after a decision. */
    MessageCreateData message(String ping, String text, UUID requestId, RequestStatus status) {
        MessageCreateBuilder message = fill(new MessageCreateBuilder(), text, status);
        if (!ping.isEmpty()) message.setContent(config.coloredCards() ? ping : ping + "\n" + text);
        Button[] buttons = actionButtons(requestId, status);
        if (buttons.length > 0) message.setComponents(ActionRow.of(List.of(buttons)));
        return message.build();
    }

    /** Puts the text into a message. An edit also clears what an earlier look left behind. */
    <R extends MessageRequest<R>> R fill(R message, String text, RequestStatus status) {
        return config.coloredCards() ? message.setContent("").setEmbeds(card(text, status))
                : message.setContent(text).setEmbeds(List.of());
    }

    /** The mention in front of a new request. A mention inside a card would not notify anyone. */
    String ping(RequestStatus status) {
        return status != RequestStatus.PENDING || config.pingRoleId().isEmpty() ? "" : "<@&" + config.pingRoleId() + ">";
    }

    static MessageEmbed card(String text, RequestStatus status) {
        String[] parts = text.split("\n", 2);
        EmbedBuilder card = new EmbedBuilder().setColor(switch (status) {
            case PENDING -> 0xF1C40F;
            case APPROVED -> 0x2ECC71;
            case DENIED, BLOCKED -> 0xE74C3C;
            case RESOLVING -> 0x95A5A6;
        });
        // Discord cuts titles at 256 characters by refusing the message.
        if (parts.length == 1 || parts[0].isBlank() || parts[0].length() > MessageEmbed.TITLE_MAX_LENGTH) {
            return card.setDescription(text).build();
        }
        return card.setTitle(parts[0]).setDescription(parts[1]).build();
    }

    /** Buttons on the request itself. After a decision they sit on the reply, unless there is none. */
    Button[] cardButtons(UUID requestId, RequestStatus status) {
        return status == RequestStatus.PENDING || !config.replyAfterDecision() ? actionButtons(requestId, status) : new Button[0];
    }

    /** Actions valid for a request status; also used on the reply after a decision. */
    Button[] actionButtons(UUID requestId, RequestStatus status) {
        List<Button> buttons = new ArrayList<>();
        switch (status) {
            case PENDING -> {
                if (look.shows(RequestAction.APPROVE)) buttons.add(Button.success(
                        CallbackActionParser.formatPrimary(DecisionAction.APPROVE, requestId), Messages.get("button.approve")));
                if (look.shows(RequestAction.DENY)) buttons.add(Button.danger(
                        CallbackActionParser.formatPrimary(DecisionAction.DENY, requestId), Messages.get("button.deny")));
                if (look.shows(RequestAction.BLOCK)) buttons.add(Button.secondary(
                        CallbackActionParser.formatPrimary(DecisionAction.BLOCK, requestId), Messages.get("button.block")));
            }
            case APPROVED -> buttons.add(Button.secondary(
                    CallbackActionParser.formatPrimary(DecisionAction.UNDO, requestId), Messages.get("button.undo")));
            case DENIED, BLOCKED -> buttons.add(Button.secondary(
                    CallbackActionParser.formatPrimary(DecisionAction.UNDO, requestId), Messages.get("button.reopen")));
            case RESOLVING -> { }
        }
        return buttons.toArray(Button[]::new);
    }
}
