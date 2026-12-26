package com.gatehousemc.integration.common;

import com.gatehousemc.domain.RequestView;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.i18n.StatusName;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared plain-text rendering of a whitelist request summary for approval messages.
 * Used by all transport adapters (Discord, Telegram, ...) so the message text stays identical.
 */
public final class ApprovalMessageRenderer {
    private static final Pattern FIELD = Pattern.compile("\\{([a-z]+)}");

    private ApprovalMessageRenderer() {}

    public static String render(RequestView request) {
        String layout = Messages.get("request.card");
        if (!layout.isBlank()) return fill(layout, request);
        return Messages.get("request.title") + "\n" +
                Messages.get("request.player") + ": " + field("player", request) + "\n" +
                Messages.get("request.uuid") + ": " + field("uuid", request) + "\n" +
                field("identity", request) + "\n" +
                Messages.get("request.attempts") + ": " + field("attempts", request) + "\n" +
                Messages.get("request.id") + ": " + field("id", request) + "\n" +
                Messages.get("request.status") + ": " + field("status", request) + terminalMetadata(request);
    }

    /** A server's own layout. A line whose fields are all empty is left out, such as the reason of an open request. */
    private static String fill(String layout, RequestView request) {
        List<String> lines = new ArrayList<>();
        for (String line : layout.split("\n", -1)) {
            boolean fields = false;
            boolean filled = false;
            Matcher matcher = FIELD.matcher(line);
            StringBuilder text = new StringBuilder();
            while (matcher.find()) {
                String value = field(matcher.group(1), request);
                if (value == null) value = matcher.group();
                fields = true;
                filled |= !value.isEmpty();
                matcher.appendReplacement(text, Matcher.quoteReplacement(value));
            }
            matcher.appendTail(text);
            if (!fields || filled) lines.add(text.toString());
        }
        String card = String.join("\n", lines);
        // Discord and Telegram refuse an empty message.
        return card.isBlank() ? request.identity().exactUsername() : card;
    }

    /** Null for a field that does not exist. */
    private static String field(String name, RequestView request) {
        return switch (name) {
            case "player" -> request.identity().exactUsername();
            case "uuid" -> request.identity().uuid().toString();
            case "identity" -> Messages.get(identityKey(request));
            case "attempts" -> String.valueOf(request.attemptCount());
            case "id" -> request.id().toString();
            case "status" -> StatusName.of(request.status());
            case "staff" -> request.status().isTerminal() && request.resolvedBy() != null
                    ? request.resolvedBy().displayName() : "";
            case "reason" -> request.status().isTerminal() && request.resolutionReason() != null
                    ? request.resolutionReason() : "";
            default -> null;
        };
    }

    private static String identityKey(RequestView request) {
        return switch (request.identity().origin()) {
            case OFFLINE -> "request.identity";
            case ONLINE -> "request.identity.online";
            case BEDROCK -> "request.identity.bedrock";
        };
    }

    private static String terminalMetadata(RequestView request) {
        String staff = field("staff", request);
        String reason = field("reason", request);
        return (staff.isEmpty() ? "" : "\n" + Messages.get("request.resolved_by") + ": " + staff)
                + (reason.isBlank() ? "" : "\n" + Messages.get("request.reason") + ": " + reason);
    }
}
