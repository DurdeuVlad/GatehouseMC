package com.gatehousemc.integration.discord;

import com.gatehousemc.domain.*;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.integration.common.CallbackActionParser;
import com.gatehousemc.port.ProviderHealth;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.events.session.SessionDisconnectEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;

class DiscordApprovalInterfaceTest {

    @Test
    void publishReturnsPublicationRefWithMessageId() {
        UUID requestId = UUID.randomUUID();
        RequestView request = new RequestView(requestId, PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);
        FakeDiscordTransport transport = new FakeDiscordTransport();
        transport.nextMessageId = "msg123";
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of(), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, transport);

        PublicationRef ref = discord.publish(request).toCompletableFuture().join();

        assertEquals("discord", ref.provider());
        assertEquals("channel1", ref.containerId());
        assertEquals("msg123", ref.messageId());
        assertTrue(transport.lastText.contains("TestPlayer"));
        assertTrue(transport.lastText.contains("offline mode, not verified"));
        assertEquals(requestId, transport.lastRequestId);
        assertEquals(RequestStatus.PENDING, transport.lastStatus);
    }

    @Test
    void updateToApprovedSendsUndoFollowUpReply() {
        UUID requestId = UUID.randomUUID();
        RequestView approved = new RequestView(requestId, PlayerIdentity.of("TestPlayer"), RequestStatus.APPROVED,
                1, Instant.EPOCH, Instant.EPOCH, Instant.EPOCH, new AdminPrincipal("discord", "mod", "mod"), null);
        FakeDiscordTransport transport = new FakeDiscordTransport();
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of(), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, transport);
        PublicationRef publication = new PublicationRef("discord", "channel1", "cardMsg1");

        discord.update(publication, approved).toCompletableFuture().join();

        assertEquals(RequestStatus.APPROVED, transport.lastStatus);
        assertEquals(1, transport.followUpCalls);
        assertEquals("cardMsg1", transport.lastReferenceMessageId);
        assertEquals(RequestStatus.APPROVED, transport.lastFollowUpStatus);
    }

    @Test
    void updateToPendingDoesNotSendFollowUp() {
        UUID requestId = UUID.randomUUID();
        RequestView pending = new RequestView(requestId, PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);
        FakeDiscordTransport transport = new FakeDiscordTransport();
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of(), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, transport);
        PublicationRef publication = new PublicationRef("discord", "channel1", "cardMsg1");

        discord.update(publication, pending).toCompletableFuture().join();

        assertEquals(RequestStatus.PENDING, transport.lastStatus);
        assertEquals(0, transport.followUpCalls);
    }

    @Test
    void publishUsesConfiguredDmRecipientAsDestination() {
        UUID requestId = UUID.randomUUID();
        RequestView request = new RequestView(requestId, PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);
        FakeDiscordTransport transport = new FakeDiscordTransport();
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "", "user1", List.of("user1"), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, transport);

        PublicationRef ref = discord.publish(request).toCompletableFuture().join();

        assertEquals("user1", ref.containerId());
        assertEquals("user1", transport.lastChannelId);
    }

    @Test
    void publishFailsWhenTransportUnavailable() {
        RequestView request = new RequestView(UUID.randomUUID(), PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of(), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, (DiscordTransport) null);

        assertThrows(java.util.concurrent.CompletionException.class,
                () -> discord.publish(request).toCompletableFuture().join());
    }

    @Test
    void parseActionDecodesValidButtonIds() {
        UUID id = UUID.randomUUID();
        DiscordApprovalInterface.ParsedAction approve = DiscordApprovalInterface.parseAction("wr:a:" + id);
        assertEquals(DecisionAction.APPROVE, approve.action());
        assertEquals(id, approve.requestId());

        DiscordApprovalInterface.ParsedAction deny = DiscordApprovalInterface.parseAction("wr:d:" + id);
        assertEquals(DecisionAction.DENY, deny.action());

        DiscordApprovalInterface.ParsedAction block = DiscordApprovalInterface.parseAction("wr:b:" + id);
        assertEquals(DecisionAction.BLOCK, block.action());

        DiscordApprovalInterface.ParsedAction undo = DiscordApprovalInterface.parseAction("wr:u:" + id);
        assertEquals(DecisionAction.UNDO, undo.action());
        assertEquals(id, undo.requestId());
    }

    @Test
    void parseActionRejectsMalformedIds() {
        assertNull(DiscordApprovalInterface.parseAction(null));
        assertNull(DiscordApprovalInterface.parseAction("wr:x:" + UUID.randomUUID()));
        assertNull(DiscordApprovalInterface.parseAction("wr:a:not-a-uuid"));
        assertNull(DiscordApprovalInterface.parseAction("invalid"));
    }

    @Test
    void parseCallbackHandlesConfirmAndCancelFormats() {
        UUID id = UUID.randomUUID();
        CallbackActionParser.ParsedCallback primary = CallbackActionParser.parse("wr:a:" + id);
        assertEquals(CallbackActionParser.CallbackKind.PRIMARY, primary.kind());
        assertEquals(DecisionAction.APPROVE, primary.action());
        assertEquals(id, primary.requestId());

        CallbackActionParser.ParsedCallback confirm = CallbackActionParser.parse("wr:c:d:" + id);
        assertEquals(CallbackActionParser.CallbackKind.CONFIRM, confirm.kind());
        assertEquals(DecisionAction.DENY, confirm.action());
        assertEquals(id, confirm.requestId());

        CallbackActionParser.ParsedCallback cancel = CallbackActionParser.parse("wr:x:" + id);
        assertEquals(CallbackActionParser.CallbackKind.CANCEL, cancel.kind());
        assertEquals(id, cancel.requestId());
    }

    @Test
    void formatCallbacksProduceCorrectStrings() {
        UUID id = UUID.randomUUID();
        assertEquals("wr:a:" + id, CallbackActionParser.formatPrimary(DecisionAction.APPROVE, id));
        assertEquals("wr:c:a:" + id, CallbackActionParser.formatConfirm(DecisionAction.APPROVE, id));
        assertEquals("wr:x:" + id, CallbackActionParser.formatCancel(id));
    }

    @Test
    void legacyParseActionIgnoresConfirmAndCancel() {
        UUID id = UUID.randomUUID();
        assertNull(CallbackActionParser.parseAction("wr:c:a:" + id));
        assertNull(CallbackActionParser.parseAction("wr:x:" + id));
    }

    @Test
    void healthIsHealthyWithInjectedTransport() {
        FakeDiscordTransport transport = new FakeDiscordTransport();
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of(), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, transport);
        assertEquals(ProviderHealth.HEALTHY, discord.health());
    }

    @Test
    void gatewayLifecycleControlsProviderHealth() {
        FakeDiscordTransport transport = new FakeDiscordTransport();
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of("mod"), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, transport);

        discord.onSessionDisconnect(null);
        assertEquals(ProviderHealth.STARTING, discord.health());

        discord.onReady(null);
        assertEquals(ProviderHealth.HEALTHY, discord.health());

        discord.onSessionDisconnect(null);
        discord.onSessionResume(null);
        assertEquals(ProviderHealth.HEALTHY, discord.health());
    }

    @Test
    void connectedBotWithoutAChatWaitsForSetup() {
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "", "", List.of(), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, new FakeDiscordTransport());

        discord.start();
        assertEquals(ProviderHealth.SETUP_REQUIRED, discord.health());
        discord.onReady(null);
        assertEquals(ProviderHealth.SETUP_REQUIRED, discord.health());
    }

    @Test
    void theStrongestRoleCounts() {
        List<ModConfig.Principal> principals = List.of(new ModConfig.Principal("ROLE", "1", "VIEW"),
                new ModConfig.Principal("ROLE", "2", "MANAGE"), new ModConfig.Principal("USER", "42", "DECIDE"));

        assertEquals("role:2", DiscordApprovalInterface.strongest(principals, "7", List.of("1", "2"), "Alex").externalId());
        assertEquals("42", DiscordApprovalInterface.strongest(principals, "42", List.of("1"), "Alex").externalId());
        assertEquals("7", DiscordApprovalInterface.strongest(principals, "7", List.of(), "Alex").externalId());
    }

    @Test
    void namesAreShownExactlyAsWritten() {
        assertEquals("Player: \\_Steve\\_", DiscordApprovalInterface.plain("Player: _Steve_"));
        assertEquals("https://discord.com/?client_id=1&guild_id=2",
                DiscordApprovalInterface.plain("https://discord.com/?client_id=1&guild_id=2"));
    }

    @Test
    void aMessageInAChannelThatIsNoLongerUsedIsLeftAlone() {
        FakeDiscordTransport transport = new FakeDiscordTransport() {
            @Override
            public CompletableFuture<Void> editMessage(String channelId, String messageId, String text, UUID requestId, RequestStatus status) {
                return CompletableFuture.failedFuture(new IllegalStateException("no such channel"));
            }
        };
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of("mod"), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, transport);
        RequestView request = new RequestView(UUID.randomUUID(), PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);

        discord.update(new PublicationRef("discord", "old-channel", "5"), request).toCompletableFuture().join();
        assertEquals(ProviderHealth.HEALTHY, discord.health());

        assertThrows(java.util.concurrent.CompletionException.class, () ->
                discord.update(new PublicationRef("discord", "channel1", "5"), request).toCompletableFuture().join());
        assertEquals(ProviderHealth.DEGRADED, discord.health());
    }

    @Test
    void connectsByItselfOnceDiscordIsReachable() throws Exception {
        java.util.concurrent.atomic.AtomicInteger attempts = new java.util.concurrent.atomic.AtomicInteger();
        CompletableFuture<Void> connected = new CompletableFuture<>();
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of("mod"), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null).connectWith(() -> {
            if (attempts.incrementAndGet() < 3) throw new IllegalStateException("Discord is down");
            connected.complete(null);
            return new FakeDiscordTransport();
        }, java.time.Duration.ofMillis(5));

        discord.start();
        assertEquals(ProviderHealth.UNAVAILABLE, discord.health());
        assertEquals("Discord is down", discord.lastActionableError());

        connected.get(5, java.util.concurrent.TimeUnit.SECONDS);
        discord.onReady(null);
        assertEquals(ProviderHealth.HEALTHY, discord.health());
        assertEquals("", discord.lastActionableError());
        discord.stop();
        assertEquals(3, attempts.get());
    }

    @Test
    void oneFailedMessageDoesNotLeaveDiscordDegraded() {
        FakeDiscordTransport transport = new FakeDiscordTransport();
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of("mod"), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, transport);
        RequestView request = new RequestView(UUID.randomUUID(), PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);

        transport.failNext = true;
        assertThrows(java.util.concurrent.CompletionException.class,
                () -> discord.publish(request).toCompletableFuture().join());
        assertEquals(ProviderHealth.DEGRADED, discord.health());

        discord.publish(request).toCompletableFuture().join();
        assertEquals(ProviderHealth.HEALTHY, discord.health());
    }

    @Test
    void disabledProviderReportsDisabledOnStart() {
        ModConfig.Discord config = new ModConfig.Discord(false, "", "guild1", "channel1", List.of(), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null);
        discord.start();
        assertEquals(ProviderHealth.DISABLED, discord.health());
    }

    @Test
    void onReadyWithJdaTransportValidatesConfiguredChannelProactively() {
        net.dv8tion.jda.api.entities.Guild[] guildHolder = new net.dv8tion.jda.api.entities.Guild[1];
        net.dv8tion.jda.api.entities.channel.concrete.TextChannel textChannel =
                (net.dv8tion.jda.api.entities.channel.concrete.TextChannel) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[]{net.dv8tion.jda.api.entities.channel.concrete.TextChannel.class},
                        (p, method, args) -> {
                            if (method.getName().equals("getId")) return "channel1";
                            if (method.getName().equals("getName")) return "whitelist";
                            if (method.getName().equals("getType")) return net.dv8tion.jda.api.entities.channel.ChannelType.TEXT;
                            if (method.getName().equals("getGuild")) return guildHolder[0];
                            return null;
                        });

        net.dv8tion.jda.api.entities.SelfMember selfMember =
                (net.dv8tion.jda.api.entities.SelfMember) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[]{net.dv8tion.jda.api.entities.SelfMember.class},
                        (p, method, args) -> method.getName().equals("hasPermission") ? true : null);

        net.dv8tion.jda.api.entities.Guild guild =
                (net.dv8tion.jda.api.entities.Guild) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[]{net.dv8tion.jda.api.entities.Guild.class},
                        (p, method, args) -> {
                            if (method.getName().equals("getId")) return "guild1";
                            if (method.getName().equals("getName")) return "GuildName";
                            if (method.getName().equals("getGuildChannelById")) return textChannel;
                            if (method.getName().equals("getSelfMember")) return selfMember;
                            return null;
                        });
        guildHolder[0] = guild;

        JDA jda = (JDA) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{JDA.class},
                (p, method, args) -> {
                    if (method.getName().equals("getGuildById")) return guild;
                    if (method.getName().equals("getGuildChannelById")) return textChannel;
                    return null;
                });

        JdaDiscordTransport jdaTransport = new JdaDiscordTransport(jda, "guild1", null);
        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of("mod"), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, jdaTransport);

        assertDoesNotThrow(() -> discord.onReady(null));
        assertEquals(ProviderHealth.HEALTHY, discord.health());
    }

    @Test
    void publishPropagatesTransportFailureException() {
        RequestView request = new RequestView(UUID.randomUUID(), PlayerIdentity.of("TestPlayer"), RequestStatus.PENDING,
                1, Instant.EPOCH, Instant.EPOCH, null, null, null);
        DiscordTransport failingTransport = new DiscordTransport() {
            @Override
            public CompletableFuture<String> sendMessage(String channelId, String text, UUID requestId, RequestStatus status) {
                return CompletableFuture.failedFuture(new IllegalStateException("Discord bot lacks View Channel permission there"));
            }

            @Override
            public CompletableFuture<Void> editMessage(String channelId, String messageId, String text, UUID requestId, RequestStatus status) {
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public CompletableFuture<String> sendActionFollowUp(String channelId, String referenceMessageId, String text,
                                                                UUID requestId, RequestStatus status) {
                return CompletableFuture.completedFuture("followup");
            }

            @Override public void start() {}
            @Override public void stop() {}
        };

        ModConfig.Discord config = new ModConfig.Discord(true, "token", "guild1", "channel1", List.of(), List.of());
        DiscordApprovalInterface discord = new DiscordApprovalInterface(config, null, failingTransport);

        CompletionException ex = assertThrows(CompletionException.class,
                () -> discord.publish(request).toCompletableFuture().join());

        assertTrue(ex.getCause() instanceof IllegalStateException);
        assertTrue(ex.getCause().getMessage().contains("Discord bot lacks View Channel permission there"));
    }

    private static class FakeDiscordTransport implements DiscordTransport {
        boolean failNext;
        String nextMessageId = "default";
        String lastText;
        String lastChannelId;
        String lastReferenceMessageId;
        UUID lastRequestId;
        RequestStatus lastStatus;
        RequestStatus lastFollowUpStatus;
        int followUpCalls;

        @Override
        public CompletableFuture<String> sendMessage(String channelId, String text, UUID requestId, RequestStatus status) {
            if (failNext) {
                failNext = false;
                return CompletableFuture.failedFuture(new IllegalStateException("network"));
            }
            lastChannelId = channelId;
            lastText = text;
            lastRequestId = requestId;
            lastStatus = status;
            return CompletableFuture.completedFuture(nextMessageId);
        }

        @Override
        public CompletableFuture<Void> editMessage(String channelId, String messageId, String text, UUID requestId, RequestStatus status) {
            lastText = text;
            lastRequestId = requestId;
            lastStatus = status;
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<String> sendActionFollowUp(String channelId, String referenceMessageId, String text,
                                                            UUID requestId, RequestStatus status) {
            followUpCalls++;
            lastChannelId = channelId;
            lastReferenceMessageId = referenceMessageId;
            lastText = text;
            lastRequestId = requestId;
            lastFollowUpStatus = status;
            return CompletableFuture.completedFuture("followup-" + followUpCalls);
        }

        @Override
        public void start() {}

        @Override
        public void stop() {}
    }
}
