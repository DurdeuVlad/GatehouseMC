package com.gatehousemc.integration.telegram;

import com.gatehousemc.domain.*;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.port.ProviderHealth;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class TelegramApprovalInterfaceTest {

    @Test
    void publishReturnsPublicationRefWithMessageId() {
        UUID requestId = UUID.randomUUID();
        RequestView request = new RequestView(requestId, PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);
        FakeTelegramTransport transport = new FakeTelegramTransport();
        transport.nextMessageId = "42";
        ModConfig.Telegram config = new ModConfig.Telegram(true, "token", "chat1", List.of("user1"));
        TelegramApprovalInterface telegram = new TelegramApprovalInterface(config, null, transport);

        PublicationRef ref = telegram.publish(request).toCompletableFuture().join();

        assertEquals("telegram", ref.provider());
        assertEquals("chat1", ref.containerId());
        assertEquals("42", ref.messageId());
        assertTrue(transport.lastPayload.contains("TestPlayer"));
        assertTrue(transport.lastPayload.contains("offline mode, not verified"));
        assertTrue(transport.lastPayload.contains("wr:a:" + requestId));
    }

    @Test
    void aDeletedMessageIsNotAProblem() {
        TelegramTransport transport = (method, payload) -> CompletableFuture.failedFuture(
                new IllegalStateException("Telegram HTTP 400: Bad Request: message to edit not found"));
        ModConfig.Telegram config = new ModConfig.Telegram(true, "token", "chat1", List.of("user1"));
        TelegramApprovalInterface telegram = new TelegramApprovalInterface(config, null, transport);
        RequestView request = new RequestView(UUID.randomUUID(), PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);

        telegram.update(new PublicationRef("telegram", "chat1", "5"), request).toCompletableFuture().join();
        assertEquals(ProviderHealth.HEALTHY, telegram.health());
    }

    @Test
    void publishFailsWhenTransportNull() {
        RequestView request = new RequestView(UUID.randomUUID(), PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);
        ModConfig.Telegram config = new ModConfig.Telegram(true, "token", "chat1", List.of());
        TelegramApprovalInterface telegram = new TelegramApprovalInterface(config, null);

        assertThrows(java.util.concurrent.CompletionException.class,
                () -> telegram.publish(request).toCompletableFuture().join());
    }

    @Test
    void disabledProviderReportsDisabledOnStart() {
        ModConfig.Telegram config = new ModConfig.Telegram(false, "", "chat1", List.of());
        TelegramApprovalInterface telegram = new TelegramApprovalInterface(config, null);
        telegram.start();
        assertEquals(ProviderHealth.DISABLED, telegram.health());
    }

    @Test
    void healthIsHealthyWithInjectedTransport() {
        FakeTelegramTransport transport = new FakeTelegramTransport();
        ModConfig.Telegram config = new ModConfig.Telegram(true, "token", "chat1", List.of("user1"));
        TelegramApprovalInterface telegram = new TelegramApprovalInterface(config, null, transport);
        assertEquals(ProviderHealth.HEALTHY, telegram.health());
    }

    @Test
    void stopClosesTransportAndUnblocksLongPoll() throws Exception {
        CountDownLatch pollStarted = new CountDownLatch(1);
        CompletableFuture<JsonObject> pendingUpdates = new CompletableFuture<>();
        AtomicBoolean closed = new AtomicBoolean();
        TelegramTransport transport = new TelegramTransport() {
            @Override
            public CompletableFuture<JsonObject> post(String method, String payload) {
                if (method.equals("getUpdates")) {
                    pollStarted.countDown();
                    return pendingUpdates;
                }
                return CompletableFuture.completedFuture(okResponse());
            }

            @Override
            public void close() {
                closed.set(true);
                pendingUpdates.cancel(false);
            }
        };
        ModConfig.Telegram config = new ModConfig.Telegram(true, "token", "chat1", List.of("user1"));
        TelegramApprovalInterface telegram = new TelegramApprovalInterface(config, null, transport);

        telegram.start();
        assertTrue(pollStarted.await(1, TimeUnit.SECONDS));
        assertTimeout(Duration.ofSeconds(2), telegram::stop);

        assertTrue(closed.get());
        assertEquals(ProviderHealth.STOPPED, telegram.health());
    }

    @Test
    void topicSoundAndButtonsFollowTheConfig() {
        FakeTelegramTransport transport = new FakeTelegramTransport();
        RequestView request = new RequestView(UUID.randomUUID(), PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);
        new TelegramApprovalInterface(new ModConfig.Telegram(true, "token", "chat1", List.of(), List.of(), 12, true), null,
                transport, null, new ModConfig.Buttons(true, 60, List.of("deny"))).publish(request).toCompletableFuture().join();

        JsonObject sent = com.google.gson.JsonParser.parseString(transport.lastPayload).getAsJsonObject();
        assertEquals("chat1", sent.get("chat_id").getAsString());
        assertEquals(12, sent.get("message_thread_id").getAsInt());
        assertTrue(sent.get("disable_notification").getAsBoolean());
        assertEquals(1, sent.getAsJsonObject("reply_markup").getAsJsonArray("inline_keyboard").get(0).getAsJsonArray().size());
        assertTrue(transport.lastPayload.contains("wr:d:"));

        new TelegramApprovalInterface(new ModConfig.Telegram(true, "token", "chat1", List.of()), null, transport)
                .publish(request).toCompletableFuture().join();
        sent = com.google.gson.JsonParser.parseString(transport.lastPayload).getAsJsonObject();
        assertEquals(java.util.Set.of("chat_id", "text", "reply_markup"), sent.keySet());
    }

    private static JsonObject okResponse() {
        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        return response;
    }

    private static final class FakeTelegramTransport implements TelegramTransport {
        String nextMessageId = "1";
        String lastPayload;

        @Override
        public CompletableFuture<JsonObject> post(String method, String payload) {
            lastPayload = payload;
            JsonObject result = new JsonObject();
            result.addProperty("ok", true);
            JsonObject message = new JsonObject();
            message.addProperty("message_id", nextMessageId);
            result.add("result", message);
            return CompletableFuture.completedFuture(result);
        }
    }
}
