package com.gatehousemc.application.admin;

import com.gatehousemc.application.DecisionService;
import com.gatehousemc.application.RequestAdmissionCache;
import com.gatehousemc.config.ConfigWriter;
import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.persistence.sqlite.SqliteDatabase;
import com.gatehousemc.persistence.sqlite.SqliteWorkflowRepository;
import com.gatehousemc.port.VanillaWhitelistPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import static org.junit.jupiter.api.Assertions.*;

/** /gatehouse config from the typed text to the file. */
class SettingsServiceTest {
    private static final AdminPrincipal CONSOLE = new AdminPrincipal("minecraft", "access:MANAGE:console", "Server");
    private static final String TOKEN = "very-secret-token";

    @TempDir Path dir;
    private Path file;
    private SqliteWorkflowRepository repository;
    private AdminCommandService commands;
    private int reloads;
    private final Deque<AdminCommandResult> reloadAnswers = new ArrayDeque<>();

    @BeforeEach
    void start() throws Exception {
        file = dir.resolve("config.json");
        Files.writeString(file, "{ \"discord\": { \"token\": \"" + TOKEN + "\" } }");
        Messages.load(dir, "en_us");
        repository = new SqliteWorkflowRepository(new SqliteDatabase(dir.resolve("requests.sqlite"), 5000));
        commands = commands(true);
    }

    @AfterEach
    void close() throws Exception {
        repository.close();
        Messages.load("en_us");
    }

    @Test
    void setWritesTheFileReloadsAndSaysWhatChanged() throws Exception {
        assertEquals("requests.denialCooldownMinutes is now 60. It was 1440. It counts from now on.",
                run("config set requests.denialCooldownMinutes 60"));
        assertEquals(1, reloads);
        assertTrue(Files.readString(file).contains("\"denialCooldownMinutes\": 60"));
        assertTrue(run("config").contains("* requests.denialCooldownMinutes = 60"));
        assertTrue(run("config get requests.denialcooldownminutes").contains("Default: 1440. Allowed: a whole number of at least 0."));
        assertEquals("requests.denialCooldownMinutes is now 1440. It was 60. It counts from now on.",
                run("config reset requests.denialCooldownMinutes"));
        assertTrue(run("config list requests").contains("\n  requests.denialCooldownMinutes = 1440"));
        assertFalse(run("config list requests").contains("discord."));
    }

    @Test
    void settingTheSameValueDoesNotReload() {
        assertEquals("buttons.confirm is already true.", run("config set buttons.confirm true"));
        assertEquals(0, reloads);
    }

    @Test
    void listsTakeSingleEntries() throws Exception {
        run("config add requests.ignoredNames Bot*");
        run("config add requests.ignoredNames Scanner");
        assertTrue(run("config get requests.ignoredNames").startsWith("requests.ignoredNames = Bot*, Scanner"));
        assertTrue(run("config remove requests.ignoredNames bot*").startsWith("requests.ignoredNames is now Scanner."));
        assertEquals("requests.ignoredNames does not contain Nobody.", run("config remove requests.ignoredNames Nobody"));
        assertTrue(run("config add buttons.confirm true").contains("is not a list"));
    }

    @Test
    void aWrongValueIsExplainedAndNotSaved() throws Exception {
        String before = Files.readString(file);
        assertEquals("buttons.confirmSeconds must be a whole number from 10 to 3600", run("config set buttons.confirmSeconds 5"));
        assertEquals("There is no setting called requests.nothing. /gatehouse config lists them.", run("config set requests.nothing 5"));
        assertEquals("There is no group called nothing. The groups are requests, minecraft, buttons, setup, routing, "
                + "discord, telegram, database and text.", run("config list nothing"));
        assertEquals(before, Files.readString(file));
        assertEquals(0, reloads);
    }

    @Test
    void theTokenIsNeverShownOrSet() throws Exception {
        for (String input : new String[]{"config", "config list discord", "config get discord.token",
                "config set discord.token other", "config reset discord.token"}) {
            assertFalse(run(input).contains(TOKEN), input);
        }
        assertTrue(run("config get discord.token").startsWith("discord.token = set (hidden)"));
        assertTrue(run("config get telegram.token").startsWith("telegram.token = not set"));
        assertTrue(Files.readString(file).contains(TOKEN));
        assertTrue(run("config set database.path other.sqlite").contains("can only be changed in"));
    }

    @Test
    void settingsCannotBeReachedFromAChat() {
        AdminPrincipal remote = new AdminPrincipal("discord", "1", "Mallory");
        for (String input : new String[]{"config", "config get language", "config set minecraft.managePermissionLevel 0"}) {
            AdminCommandResult result = commands.execute(parse(input), remote).toCompletableFuture().join();
            assertEquals(AdminCommandResultCode.UNAUTHORIZED, result.code(), input);
        }
    }

    @Test
    void theOwnerCanSwitchTheCommandOff() throws Exception {
        commands = commands(false);
        assertTrue(run("config set buttons.confirm false").contains("switched off"));
        assertTrue(run("config set text.button.approve Yes").contains("switched off"));
        assertTrue(run("config get buttons.confirm").startsWith("buttons.confirm = true"));
    }

    @Test
    void waitsForAReloadThatIsStillRunning() {
        reloadAnswers.add(AdminCommandResult.error(AdminCommandResultCode.INVALID_STATE, "busy"));
        reloadAnswers.add(AdminCommandResult.error(AdminCommandResultCode.INVALID_STATE, "busy"));
        assertTrue(run("config set buttons.confirm false").endsWith("It counts from now on."));
        assertEquals(3, reloads);
    }

    @Test
    void saysWhenAReloadFailed() {
        reloadAnswers.add(AdminCommandResult.error(AdminCommandResultCode.FAILED, "Reload failed."));
        assertEquals("buttons.confirm is now false. It was true. It is saved, but not in use yet: Reload failed. "
                + "Run /gatehouse reload to try again.", run("config set buttons.confirm false"));
    }

    @Test
    void textsChangeAtOnceAndCanBeTakenBack() throws Exception {
        String original = Messages.get("reject.unknown");
        assertEquals("text.reject.unknown now reads: &6Hi {0}\\nJoin our Discord",
                run("config set text.reject.unknown &6Hi {0}\\nJoin our Discord"));
        assertEquals("\u00a76Hi Steve\nJoin our Discord", Messages.colored("reject.unknown", "Steve"));
        assertEquals(0, reloads);
        assertTrue(run("config list text").contains("* text.reject.unknown = &6Hi {0}\\nJoin our Discord"));
        assertTrue(Files.readString(dir.resolve("lang/en_us.json")).contains("reject.unknown"));
        run("config reset text.reject.unknown");
        assertEquals(original, Messages.get("reject.unknown"));
        assertTrue(run("config set text.reject.nothing Hi").contains("no setting called text.reject.nothing"));
        assertTrue(run("config set text.reject.unknown").contains("Write the new text"));
    }

    @Test
    void suggestionsNeverOfferASecret() {
        assertFalse(SettingsService.keys(AdminCommand.Kind.CONFIG_SET).contains("discord.token"));
        assertTrue(SettingsService.keys(AdminCommand.Kind.CONFIG_SET).contains("text.reject.closed"));
        assertEquals(java.util.List.of("requests.ignoredNames", "buttons.actions", "routing.providers"),
                SettingsService.keys(AdminCommand.Kind.CONFIG_ADD));
        assertEquals(java.util.List.of("true", "false"),
                SettingsService.suggestions(null, AdminCommand.Kind.CONFIG_SET, "requests.acceptNew"));
    }

    private AdminCommandService commands(boolean changesAllowed) {
        DecisionService decisions = new DecisionService(repository, new NoWhitelist(), Instant::now, new RequestAdmissionCache());
        return new AdminCommandService(repository, decisions, new DefaultRequestResolver(repository),
                new AdminAuthorizationService(actor -> Optional.of(AdminCapability.MANAGE)), null, null, new Control(),
                new SettingsService(file, new ConfigWriter(), changesAllowed), 10);
    }

    private String run(String input) {
        return AdminResultRenderer.render(commands.execute(parse(input), CONSOLE).toCompletableFuture().join());
    }

    private static AdminCommand parse(String input) {
        AdminCommandResult parsed = AdminCommandParser.parse(input);
        return (AdminCommand) parsed.value().orElseThrow(() -> new AssertionError(parsed.message()));
    }

    private final class Control implements RuntimeControlPort {
        @Override public CompletionStage<AdminCommandResult> reload() {
            reloads++;
            AdminCommandResult next = reloadAnswers.poll();
            return CompletableFuture.completedFuture(next == null ? ReloadResult.done() : next);
        }
        @Override public CompletionStage<AdminCommandResult> providerStatus(Optional<String> provider) { throw new AssertionError(); }
        @Override public CompletionStage<AdminCommandResult> providerTest(String provider) { throw new AssertionError(); }
    }

    private static final class NoWhitelist implements VanillaWhitelistPort {
        @Override public CompletableFuture<Boolean> isWhitelisted(PlayerIdentity identity) { return CompletableFuture.completedFuture(false); }
        @Override public CompletableFuture<Void> addExactProfile(PlayerIdentity identity) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Void> removeExactProfile(PlayerIdentity identity) { return CompletableFuture.completedFuture(null); }
    }
}
