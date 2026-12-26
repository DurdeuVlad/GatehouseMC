package com.gatehousemc.integration.common;

import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.domain.RequestView;
import com.gatehousemc.i18n.Messages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApprovalMessageRendererTest {
    private static final UUID ID = UUID.fromString("88e56047-7f6f-4c8c-b1f9-123456789abc");
    @TempDir Path dir;

    @AfterEach
    void restore() {
        Messages.load("en_us");
    }

    @Test
    void theOriginalMessageIsUnchanged() {
        Messages.load("en_us");
        PlayerIdentity steve = PlayerIdentity.of("Steve");
        assertEquals("Whitelist request\nPlayer: Steve\nUUID: " + steve.uuid() + "\nIdentity: offline mode, not verified\n"
                + "Attempts: 3\nRequest: " + ID + "\nStatus: PENDING", ApprovalMessageRenderer.render(request(RequestStatus.PENDING, null)));
        assertEquals("Whitelist request\nPlayer: Steve\nUUID: " + steve.uuid() + "\nIdentity: offline mode, not verified\n"
                + "Attempts: 3\nRequest: " + ID + "\nStatus: DENIED\nResolved by: Anna\nReason: $1 griefing",
                ApprovalMessageRenderer.render(request(RequestStatus.DENIED, "$1 griefing")));
    }

    @Test
    void aServerCanLayItOutItself() throws Exception {
        Files.createDirectories(dir.resolve("lang"));
        Files.writeString(dir.resolve("lang/en_us.json"), """
                { "request.card": "{player} wants in ({status}, {nothing})\\n\\nBy {staff}\\nWhy: {reason}",
                  "status.name.denied": "said no" }""");
        Messages.load(dir, "en_us");
        assertEquals("Steve wants in (PENDING, {nothing})\n", ApprovalMessageRenderer.render(request(RequestStatus.PENDING, null)));
        assertEquals("Steve wants in (said no, {nothing})\n\nBy Anna\nWhy: $1 {player}",
                ApprovalMessageRenderer.render(request(RequestStatus.DENIED, "$1 {player}")));
    }

    private static RequestView request(RequestStatus status, String reason) {
        return new RequestView(ID, PlayerIdentity.of("Steve"), status, 3, Instant.EPOCH, Instant.EPOCH,
                status.isTerminal() ? Instant.EPOCH : null,
                status.isTerminal() ? new AdminPrincipal("discord", "1", "Anna") : null, reason);
    }
}
