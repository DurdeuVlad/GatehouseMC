package com.gatehousemc.application.chat;

import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.admin.AdminCommand;
import com.gatehousemc.application.admin.AdminCommandResult;
import com.gatehousemc.application.chat.ChatText.Click;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.WhitelistRequest;
import com.gatehousemc.i18n.Messages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaffChatTest {
    private static final UUID ID = UUID.fromString("83df1c4b-f361-400b-bc21-756010e3fee6");

    @BeforeEach
    void english() {
        Messages.load("en_us");
    }

    @Test
    void newRequestOffersEveryDecision() {
        ChatText chat = StaffChat.newRequest(request(RequestStatus.PENDING), ModConfig.Buttons.DEFAULT);

        assertTrue(chat.plain().startsWith("Alice wants to join the server."), chat.plain());
        assertEquals(List.of("/gatehouse approve " + ID, "/gatehouse deny " + ID, "/gatehouse block " + ID + " "),
                commands(chat));
    }

    @Test
    void blockingIsNeverOneClickAway() {
        ChatText chat = StaffChat.newRequest(request(RequestStatus.PENDING), ModConfig.Buttons.DEFAULT);

        assertEquals(List.of(Click.SUGGEST), chat.parts().stream()
                .filter(part -> part.command().startsWith("/gatehouse block")).map(ChatText.Part::click).toList());
    }

    @Test
    void listShowsPlayersAndHidesButtonsFromViewers() {
        AdminCommandResult result = AdminCommandResult.success(AdminCommand.Kind.REQUESTS,
                List.of(request(RequestStatus.PENDING), request(RequestStatus.APPROVED)), "Requests page 1");

        assertEquals(List.of(), commands(StaffChat.result(result, AdminCapability.VIEW, ModConfig.Buttons.DEFAULT)));
        assertTrue(commands(StaffChat.result(result, AdminCapability.DECIDE, ModConfig.Buttons.DEFAULT)).contains("/gatehouse undo " + ID));
        assertTrue(StaffChat.result(result, AdminCapability.VIEW, ModConfig.Buttons.DEFAULT).plain().contains("Alice PENDING x3"));
    }

    @Test
    void reminderCountsPlayers() {
        assertTrue(StaffChat.waiting(1).plain().startsWith("1 whitelist request is waiting."));
        assertTrue(StaffChat.waiting(4).plain().startsWith("4 whitelist requests are waiting."));
    }

    private static List<String> commands(ChatText chat) {
        return chat.parts().stream().map(ChatText.Part::command).filter(command -> !command.isEmpty()).toList();
    }

    private static WhitelistRequest request(RequestStatus status) {
        boolean resolved = status != RequestStatus.PENDING;
        return new WhitelistRequest(ID, PlayerIdentity.of("Alice"), status, Instant.EPOCH, Instant.EPOCH,
                Instant.EPOCH, Instant.EPOCH, 3, resolved ? Instant.EPOCH : null,
                resolved ? new AdminPrincipal("minecraft", "console", "Console") : null, null, null, null);
    }
}
