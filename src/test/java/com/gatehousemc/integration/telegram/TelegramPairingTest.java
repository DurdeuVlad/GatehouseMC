package com.gatehousemc.integration.telegram;

import com.gatehousemc.application.DecisionService;
import com.gatehousemc.application.RequestAdmissionCache;
import com.gatehousemc.application.SetupSessionStore;
import com.gatehousemc.application.admin.AdminAuthorizationService;
import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.admin.AdminCommand;
import com.gatehousemc.application.admin.AdminCommandResult;
import com.gatehousemc.application.admin.AdminCommandService;
import com.gatehousemc.application.admin.DefaultRequestResolver;
import com.gatehousemc.application.admin.ProviderPrincipalRegistry;
import com.gatehousemc.application.admin.ProviderRuntimeControl;
import com.gatehousemc.application.admin.SetupService;
import com.gatehousemc.config.ConfigLoader;
import com.gatehousemc.config.ConfigWriter;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.persistence.sqlite.SqliteDatabase;
import com.gatehousemc.persistence.sqlite.SqliteWorkflowRepository;
import com.gatehousemc.port.ApprovalInterface;
import com.gatehousemc.port.ProviderHealth;
import com.gatehousemc.port.VanillaWhitelistPort;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The whole setup as an operator lives it: token in the file, link in the game, one tap in Telegram. */
class TelegramPairingTest {
    private static final AdminPrincipal OWNER = new AdminPrincipal("console", "console", "Console");

    private static final VanillaWhitelistPort NO_WHITELIST = new VanillaWhitelistPort() {
        @Override public CompletableFuture<Void> addExactProfile(PlayerIdentity identity) { throw new AssertionError(); }
        @Override public CompletableFuture<Boolean> isWhitelisted(PlayerIdentity identity) { throw new AssertionError(); }
        @Override public CompletableFuture<Void> removeExactProfile(PlayerIdentity identity) { throw new AssertionError(); }
    };

    @TempDir Path temp;
    private final FakeTelegram telegram = new FakeTelegram();
    private final CountDownLatch reloaded = new CountDownLatch(1);
    private TelegramApprovalInterface provider;
    private AdminCommandService commands;
    private SqliteWorkflowRepository repository;

    @BeforeEach
    void tokenIsInTheConfigFile() throws Exception {
        Messages.load("en_us");
        Files.writeString(temp.resolve("config.json"), """
                {"telegram": {"enabled": true, "token": "123:abc"}}""");
        ModConfig config = ConfigLoader.loadOrDefault(temp);
        ConfigWriter writer = new ConfigWriter();
        Path file = temp.resolve("config.json");
        ProviderPrincipalRegistry principals = new ProviderPrincipalRegistry(config, writer, file);
        List<ApprovalInterface> providers = new ArrayList<>();
        ProviderRuntimeControl control = new ProviderRuntimeControl(providers);
        control.setReloadHandler(() -> {
            reloaded.countDown();
            return CompletableFuture.completedFuture(AdminCommandResult.success("reloaded"));
        });
        repository = new SqliteWorkflowRepository(new SqliteDatabase(temp.resolve("requests.sqlite"), 5000));
        DecisionService decisions = new DecisionService(repository, NO_WHITELIST, Instant::now, new RequestAdmissionCache());
        commands = new AdminCommandService(repository, decisions, new DefaultRequestResolver(repository),
                new AdminAuthorizationService(actor -> Optional.of(AdminCapability.MANAGE)), principals,
                new SetupService(config, new SetupSessionStore(Instant::now), principals, writer, file), control);
        provider = new TelegramApprovalInterface(config.telegram(), null, telegram, commands);
        providers.add(provider);
        provider.start();
    }

    @AfterEach
    void stop() throws Exception {
        provider.stop();
        repository.close();
    }

    @Test
    void openingTheLinkConnectsTheChat() throws Exception {
        assertEquals(ProviderHealth.SETUP_REQUIRED, provider.health());
        String guide = setup();
        Matcher link = Pattern.compile("https://t\\.me/GateBot\\?start=(\\w+)").matcher(guide);
        assertTrue(link.find(), guide);

        telegram.receive(4711, 4711, "/start " + link.group(1));

        assertTrue(telegram.sent.poll(5, TimeUnit.SECONDS).contains("New whitelist requests will appear here"));
        assertTrue(reloaded.await(5, TimeUnit.SECONDS));
        ModConfig.Telegram saved = ConfigLoader.loadOrDefault(temp).telegram();
        assertEquals("4711", saved.chatId());
        assertEquals("123:abc", saved.token());
        assertEquals(List.of(new ModConfig.Principal("USER", "4711", "MANAGE")), saved.principals());
    }

    @Test
    void aGuessedCodeChangesNothing() throws Exception {
        setup();

        telegram.receive(666, 666, "/start AAAAAAAA");

        String answer = telegram.sent.poll(5, TimeUnit.SECONDS);
        assertNotNull(answer);
        assertTrue(answer.contains("not valid any more"), answer);
        assertFalse(reloaded.await(200, TimeUnit.MILLISECONDS));
        assertEquals("", ConfigLoader.loadOrDefault(temp).telegram().chatId());
    }

    @Test
    void aGroupNeverSeesACode() throws Exception {
        provider.stop();
        ModConfig.Telegram group = new ModConfig.Telegram(true, "123:abc", "-100", List.of("4711"));
        provider = new TelegramApprovalInterface(group, null, telegram, commands);
        provider.start();

        telegram.receive(-100, 4711, "/gatehouse setup telegram");

        assertTrue(telegram.sent.poll(5, TimeUnit.SECONDS).contains("Everyone in this group would see the code"));
    }

    @Test
    void readsCodesFromLinksAndTypedCommands() {
        assertEquals(Optional.of("ABC"), TelegramApprovalInterface.parseSetupCode("/start@GateBot ABC"));
        assertEquals(Optional.of("ABC"), TelegramApprovalInterface.parseSetupCode("/gatehouse setup bind ABC"));
        assertEquals(Optional.of("ABC"), TelegramApprovalInterface.parseSetupCode("/gatehouse@GateBot setup bind telegram ABC"));
        assertEquals(Optional.empty(), TelegramApprovalInterface.parseSetupCode("/gatehouse requests"));
        assertEquals(Optional.empty(), TelegramApprovalInterface.parseSetupCode("start ABC"));
    }

    private String setup() {
        return commands.execute(AdminCommand.base(AdminCommand.Kind.SETUP_PROVIDER).withProvider("telegram"), OWNER)
                .toCompletableFuture().join().message();
    }

    private static final class FakeTelegram implements TelegramTransport {
        final BlockingQueue<String> sent = new LinkedBlockingQueue<>();
        private final BlockingQueue<String> updates = new LinkedBlockingQueue<>();

        void receive(long chatId, long userId, String text) {
            updates.add("{\"update_id\":1,\"message\":{\"text\":\"" + text + "\",\"chat\":{\"id\":" + chatId
                    + "},\"from\":{\"id\":" + userId + "}}}");
        }

        @Override
        public CompletableFuture<JsonObject> post(String method, String payload) {
            return switch (method) {
                case "getMe" -> answer("{\"username\":\"GateBot\"}");
                case "getUpdates" -> CompletableFuture.supplyAsync(() -> {
                    try {
                        String update = updates.poll(20, TimeUnit.MILLISECONDS);
                        return answer(update == null ? "[]" : "[" + update + "]").join();
                    } catch (InterruptedException interrupted) {
                        throw new IllegalStateException(interrupted);
                    }
                });
                case "sendMessage" -> {
                    sent.add(payload);
                    yield answer("{\"message_id\":1}");
                }
                default -> answer("{}");
            };
        }

        private static CompletableFuture<JsonObject> answer(String result) {
            return CompletableFuture.completedFuture(
                    JsonParser.parseString("{\"ok\":true,\"result\":" + result + "}").getAsJsonObject());
        }
    }
}
