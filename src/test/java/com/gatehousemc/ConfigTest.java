package com.gatehousemc.config;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConfigTest {
    @Test
    void expandsSecretsWithoutWritingThemBack() {
        assertEquals("prefix-secret", EnvExpander.expand("prefix-${TOKEN}", Map.of("TOKEN", "secret")));
    }

    @Test
    void missingSecretIsActionable() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> EnvExpander.expand("${MISSING_TOKEN}", Map.of()));
        assertTrue(error.getMessage().contains("MISSING_TOKEN"));
    }

    @Test
    void incompleteEnabledDiscordProviderRemainsVisibleAsSetupRequired(@TempDir Path configDir) {
        ModConfig config = ConfigLoader.parse(JsonParser.parseString("""
                {
                  "discord": {
                    "enabled": true,
                    "token": "token",
                    "guildId": "123456789012345678",
                    "channelId": "123456789012345678",
                    "allowedUserIds": [],
                    "allowedRoleIds": []
                  }
                }
                """).getAsJsonObject(), configDir);

        assertTrue(config.discord().enabled());
        assertFalse(config.telegram().enabled());
    }

    @Test
    void invalidEnabledTelegramProviderIsDisabledWithoutBreakingCore(@TempDir Path configDir) {
        ModConfig config = ConfigLoader.parse(JsonParser.parseString("""
                {
                  "telegram": {
                    "enabled": true,
                    "token": "",
                    "chatId": "not-a-chat-id",
                    "allowedUserIds": []
                  }
                }
                """).getAsJsonObject(), configDir);

        assertFalse(config.telegram().enabled());
        assertFalse(config.discord().enabled());
    }

    @Test
    void duplicateRoutingProvidersAreRejected(@TempDir Path configDir) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ConfigLoader.parse(JsonParser.parseString("""
                        { "routing": { "providers": ["discord", "discord"] } }
                        """).getAsJsonObject(), configDir));

        assertTrue(error.getMessage().contains("duplicate"));
    }

    @Test
    void blankDatabasePathIsRejected(@TempDir Path configDir) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ConfigLoader.parse(JsonParser.parseString("""
                        { "database": { "path": "" } }
                        """).getAsJsonObject(), configDir));

        assertTrue(error.getMessage().contains("database.path"));
    }

    @Test
    void invalidDiscordAllowlistIsDisabled(@TempDir Path configDir) {
        ModConfig config = ConfigLoader.parse(JsonParser.parseString("""
                {
                  "discord": {
                    "enabled": true,
                    "token": "token",
                    "guildId": "123456789012345678",
                    "channelId": "123456789012345678",
                    "allowedUserIds": ["not-a-snowflake"],
                    "allowedRoleIds": []
                  }
                }
                """).getAsJsonObject(), configDir);

        assertFalse(config.discord().enabled());
    }

    @Test
    void discordDmDeliveryRequiresTheRecipientInTheUserAllowlist(@TempDir Path configDir) {
        ModConfig config = ConfigLoader.parse(JsonParser.parseString("""
                {
                  "discord": {
                    "enabled": true,
                    "token": "token",
                    "guildId": "123456789012345678",
                    "dmUserId": "123456789012345679",
                    "allowedUserIds": ["123456789012345678"],
                    "allowedRoleIds": []
                  }
                }
                """).getAsJsonObject(), configDir);

        assertFalse(config.discord().enabled());
    }

    @Test
    void discordDmDeliveryIsAValidPrivateDestination(@TempDir Path configDir) {
        ModConfig config = ConfigLoader.parse(JsonParser.parseString("""
                {
                  "discord": {
                    "enabled": true,
                    "token": "token",
                    "guildId": "123456789012345678",
                    "dmUserId": "123456789012345678",
                    "allowedUserIds": ["123456789012345678"],
                    "allowedRoleIds": []
                  }
                }
                """).getAsJsonObject(), configDir);

        assertTrue(config.discord().enabled());
        assertEquals("123456789012345678", config.discord().dmUserId());
        assertEquals("", config.discord().channelId());
    }

    @Test
    void discordDmDeliveryDoesNotRequireGuildAccess(@TempDir Path configDir) {
        ModConfig config = ConfigLoader.parse(JsonParser.parseString("""
                {
                  "discord": {
                    "enabled": true,
                    "token": "token",
                    "dmUserId": "123456789012345678",
                    "allowedUserIds": ["123456789012345678"],
                    "allowedRoleIds": []
                  }
                }
                """).getAsJsonObject(), configDir);

        assertTrue(config.discord().enabled());
        assertEquals("", config.discord().guildId());
    }

    @Test
    void malformedProviderFieldIsDisabled(@TempDir Path configDir) {
        ModConfig config = ConfigLoader.parse(JsonParser.parseString("""
                { "discord": { "enabled": {} } }
                """).getAsJsonObject(), configDir);

        assertFalse(config.discord().enabled());
    }

    @Test
    void providerTokensAreRedactedFromRecordStrings(@TempDir Path configDir) {
        ModConfig defaults = ModConfig.defaults(configDir);
        ModConfig config = new ModConfig(defaults.requests(), defaults.database(), defaults.routing(),
                new ModConfig.Discord(true, "discord-secret", "123456789012345678", "123456789012345678",
                        List.of("123456789012345678"), List.of()),
                new ModConfig.Telegram(true, "telegram-secret", "-1001234567890", List.of("123456789")),
                "en_us");

        assertFalse(config.toString().contains("discord-secret"));
        assertFalse(config.toString().contains("telegram-secret"));
        assertFalse(config.discord().toString().contains("discord-secret"));
        assertFalse(config.telegram().toString().contains("telegram-secret"));
    }

    @Test
    void malformedEnvironmentPlaceholderIsRejected() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> EnvExpander.expand("${ DISCORD_TOKEN}", Map.of()));

        assertTrue(error.getMessage().contains("placeholder"));
    }

    @Test
    void databasePathFromAnotherMachineFallsBackToTheConfigFolder(@TempDir Path configDir) {
        for (String path : List.of("C:\\\\Servers\\\\Old\\\\config\\\\gatehousemc\\\\requests.sqlite",
                "/srv/old/config/gatehousemc/requests.sqlite", "requests.sqlite")) {
            assertEquals(configDir.resolve("requests.sqlite"), ConfigLoader.parse(JsonParser.parseString("""
                    { "database": { "path": "%s" } }
                    """.formatted(path)).getAsJsonObject(), configDir).database().path(), path);
        }
    }

    @Test
    void newConfigCanBeCopiedToAnotherServer(@TempDir Path configDir) throws IOException {
        ConfigLoader.loadOrDefault(configDir);

        assertFalse(Files.readString(configDir.resolve("config.json")).contains(configDir.toString()));
        assertEquals(configDir.resolve("requests.sqlite"), ConfigLoader.loadOrDefault(configDir).database().path());
    }

    @Test
    void databaseDirectoryIsRejected(@TempDir Path configDir) throws IOException {
        Path databaseDirectory = Files.createDirectory(configDir.resolve("database"));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ConfigLoader.parse(JsonParser.parseString("""
                        { "database": { "path": "%s" } }
                        """.formatted(databaseDirectory.toString().replace("\\", "\\\\"))).getAsJsonObject(), configDir));

        assertTrue(error.getMessage().contains("database.path"));
    }

    @Test
    void nonObjectConfigRootIsRejected(@TempDir Path configDir) throws IOException {
        Files.writeString(configDir.resolve("config.json"), "[]");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ConfigLoader.loadOrDefault(configDir));

        assertTrue(error.getMessage().contains("JSON object"));
    }

    @Test
    void requestDefaultsMatchM9AdmissionControls(@TempDir Path configDir) {
        ModConfig config = ConfigLoader.parse(JsonParser.parseString("{}").getAsJsonObject(), configDir);

        assertEquals(1440, config.requests().denialCooldownMinutes());
        assertEquals(2000, config.requests().queueCapacity());
        assertEquals(5, config.requests().attemptCoalesceSeconds());
        assertEquals(30, config.requests().providerRefreshSeconds());
        assertEquals(30, config.requests().newRequestRatePerMinute());
        assertEquals(10, config.requests().newRequestBurst());
        assertEquals(500, config.requests().maxPendingRequests());
        assertEquals(168, config.requests().pendingStaleAfterHours());
        assertEquals("", config.requests().supportMessage());
    }

    @Test
    void generatedConfigUsesCanonicalOnePointTwoFields(@TempDir Path configDir) throws Exception {
        ModConfig config = ConfigLoader.loadOrDefault(configDir);
        String json = Files.readString(configDir.resolve("config.json"));
        assertTrue(json.contains("\"minecraft\""));
        assertTrue(json.contains("\"principals\""));
        assertFalse(json.contains("commandPermissionLevel"));
        assertFalse(json.contains("allowedUserIds"));
        assertEquals(2, config.minecraft().viewPermissionLevel());
        assertEquals(3, config.minecraft().decisionPermissionLevel());
        assertEquals(4, config.minecraft().managePermissionLevel());
    }

    @Test
    void invalidAdmissionRangeIsRejected(@TempDir Path configDir) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ConfigLoader.parse(JsonParser.parseString("""
                        { "requests": { "attemptCoalesceSeconds": 61 } }
                        """).getAsJsonObject(), configDir));

        assertTrue(error.getMessage().contains("Invalid requests configuration"));
    }
}
