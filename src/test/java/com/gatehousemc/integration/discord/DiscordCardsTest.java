package com.gatehousemc.integration.discord;

import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.i18n.Messages;
import net.dv8tion.jda.api.utils.data.DataObject;
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Checks what goes to Discord, as the JSON that Discord receives. */
class DiscordCardsTest {
    private static final UUID ID = UUID.randomUUID();
    private static final String TEXT = "Whitelist request\nPlayer: Steve";
    private static final String ROLE = "123456789012345678";

    @BeforeEach
    void english() {
        Messages.load("en_us");
    }

    @Test
    void theOriginalLookIsPlainTextWithThreeButtons() {
        DataObject message = sent(DiscordCards.DEFAULT, RequestStatus.PENDING);
        assertEquals(TEXT, message.getString("content"));
        assertEquals(0, message.getArray("embeds").length());
        assertEquals(List.of("Approve", "Deny", "Block"), labels(message));
        assertEquals(List.of("Undo"), labels(sent(DiscordCards.DEFAULT, RequestStatus.APPROVED)));
        assertEquals(0, DiscordCards.DEFAULT.cardButtons(ID, RequestStatus.APPROVED).length);
    }

    @Test
    void aColoredCardCarriesTheTextAndTheMentionStaysOutside() {
        DiscordCards cards = cards(ROLE, true, true, "approve", "deny", "block");
        DataObject message = sent(cards, RequestStatus.PENDING);
        assertEquals("<@&" + ROLE + ">", message.getString("content"));
        DataObject card = message.getArray("embeds").getObject(0);
        assertEquals("Whitelist request", card.getString("title"));
        assertEquals("Player: Steve", card.getString("description"));
        assertEquals(0xF1C40F, card.getInt("color"));
        assertEquals("", sent(cards, RequestStatus.DENIED).getString("content", ""));
    }

    @Test
    void anEditClearsTheEarlierLook() {
        DataObject colored = cards("", true, true).fill(new MessageEditBuilder(), TEXT, RequestStatus.APPROVED).build().toData();
        assertEquals("", colored.getString("content"));
        assertEquals(0x2ECC71, colored.getArray("embeds").getObject(0).getInt("color"));
        DataObject plain = DiscordCards.DEFAULT.fill(new MessageEditBuilder(), TEXT, RequestStatus.APPROVED).build().toData();
        assertEquals(TEXT, plain.getString("content"));
        assertEquals(0, plain.getArray("embeds").length());
    }

    @Test
    void theMentionLeadsAPlainMessageAndOnlyANewOne() {
        DiscordCards cards = cards(ROLE, false, true, "approve");
        assertEquals("<@&" + ROLE + ">\n" + TEXT, sent(cards, RequestStatus.PENDING).getString("content"));
        assertEquals(TEXT, sent(cards, RequestStatus.APPROVED).getString("content"));
    }

    @Test
    void buttonsFollowTheConfig() {
        assertEquals(List.of("Approve"), labels(sent(cards("", false, true, "approve"), RequestStatus.PENDING)));
        assertEquals(0, sent(cards("", false, true), RequestStatus.PENDING).optArray("components").map(rows -> rows.length()).orElse(0));
        assertEquals("Reopen", cards("", false, false).cardButtons(ID, RequestStatus.BLOCKED)[0].getLabel());
    }

    @Test
    void aLongFirstLineStillFits() {
        String text = "x".repeat(300) + "\nPlayer: Steve";
        assertEquals(text, DiscordCards.card(text, RequestStatus.PENDING).getDescription());
        assertEquals("one line", DiscordCards.card("one line", RequestStatus.PENDING).getDescription());
    }

    private static DataObject sent(DiscordCards cards, RequestStatus status) {
        return cards.message(cards.ping(status), TEXT, ID, status).toData();
    }

    private static List<String> labels(DataObject message) {
        var buttons = message.getArray("components").getObject(0).getArray("components");
        return java.util.stream.IntStream.range(0, buttons.length()).mapToObj(i -> buttons.getObject(i).getString("label")).toList();
    }

    private static DiscordCards cards(String role, boolean colored, boolean reply, String... actions) {
        return new DiscordCards(new ModConfig.Discord(true, "t", "1", "2", "", List.of(), List.of(), List.of(), role, colored, reply),
                new ModConfig.Buttons(true, 60, List.of(actions)));
    }
}
