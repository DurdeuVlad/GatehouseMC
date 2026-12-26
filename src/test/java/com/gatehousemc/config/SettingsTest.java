package com.gatehousemc.config;

import com.gatehousemc.config.Settings.Access;
import com.gatehousemc.config.Settings.Setting;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SettingsTest {
    @Test
    void anEmptyFileTheDefaultFileAndTheBuiltInDefaultsAreTheSame(@TempDir Path dir) {
        ModConfig defaults = ModConfig.defaults(dir);
        assertEquals(defaults, ConfigLoader.parse(new JsonObject(), dir));
        assertEquals(defaults, ConfigLoader.parse(Settings.defaultFile(), dir));
    }

    /** What 1.5.0 did before these settings existed. */
    @Test
    void newSettingsDoNotChangeAnUpdatedServer(@TempDir Path dir) {
        ModConfig config = ConfigLoader.parse(JsonParser.parseString("""
                { "requests": { "denialCooldownMinutes": 60, "pendingStaleAfterHours": 168 },
                  "discord": { "enabled": true, "token": "t" } }""").getAsJsonObject(), dir);
        assertEquals(60, config.requests().denialCooldownMinutes());
        assertTrue(config.requests().acceptNew());
        assertEquals(List.of(), config.requests().ignoredNames());
        assertEquals(new ModConfig.Buttons(true, 60, List.of("approve", "deny", "block")), config.buttons());
        assertEquals(10, config.setup().codeMinutes());
        assertEquals(10, config.minecraft().requestsPerPage());
        assertTrue(config.minecraft().remindStaffOnJoin());
        assertEquals(7, config.database().keepSentMessagesDays());
        assertEquals(30, config.database().keepJoinAttemptsDays());
        assertEquals("", config.discord().pingRoleId());
        assertFalse(config.discord().coloredCards());
        assertTrue(config.discord().replyAfterDecision());
    }

    @Test
    void everySettingIsInTheFileAndExplained() {
        String help = Settings.helpFile();
        JsonObject file = Settings.defaultFile();
        for (Setting setting : Settings.all()) {
            assertTrue(help.contains("\n" + setting.key() + "\n"), setting.key());
            assertFalse(setting.help().isBlank(), setting.key());
            JsonObject section = setting.section().isEmpty() ? file : file.getAsJsonObject(setting.section());
            assertTrue(section.has(setting.name()), setting.key());
            assertFalse(Settings.changed(file, setting), setting.key());
        }
    }

    @Test
    void theReadmeListsEverySetting() throws Exception {
        Path folder = Path.of("").toAbsolutePath();
        while (!Files.isRegularFile(folder.resolve("WHITELIST_REQUEST_SPEC.md"))) folder = folder.getParent();
        String readme = Files.readString(folder.resolve("README.md"));
        for (Setting setting : Settings.all()) {
            assertTrue(readme.contains("\n| `" + setting.key() + "` | "), setting.key());
        }
    }

    @Test
    void everySettingTheConfigUsesIsInTheList() {
        var known = Settings.all().stream().map(setting -> setting.key().toLowerCase()).toList();
        for (var section : ModConfig.class.getRecordComponents()) {
            if (!section.getType().isRecord()) continue;
            for (var part : section.getType().getRecordComponents()) {
                String key = (section.getName() + "." + part.getName()).toLowerCase();
                // People are managed with /gatehouse admin; the last one is from before 1.2.
                if (List.of("discord.alloweduserids", "discord.allowedroleids", "discord.principals", "telegram.alloweduserids",
                        "telegram.principals", "requests.commandpermissionlevel").contains(key)) continue;
                assertTrue(known.contains(key), key);
            }
        }
    }

    @Test
    void aChangeKeepsTheRestOfTheFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.json");
        Files.writeString(file, """
                { "discord": { "enabled": true, "token": "${DISCORD_TOKEN}" }, "mine": 1,
                  "requests": { "supportMessage": "a <b> & c" } }""");
        Setting cooldown = Settings.get("requests.denialCooldownMinutes");
        new ConfigWriter().change(file, cooldown, current -> cooldown.read("5"));

        String text = Files.readString(file);
        assertTrue(text.contains("${DISCORD_TOKEN}"));
        assertTrue(text.contains("\"mine\": 1"));
        assertTrue(text.contains("a <b> & c"));
        assertEquals(5, ConfigLoader.loadOrDefault(dir).requests().denialCooldownMinutes());
    }

    @Test
    void aChangeThatCannotWorkIsNotWritten(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.json");
        Files.writeString(file, "{ \"discord\": { \"enabled\": true, \"token\": \"t\" } }");
        String before = Files.readString(file);
        ConfigWriter writer = new ConfigWriter();
        assertThrows(IllegalArgumentException.class, () -> writer.change(file, Settings.get("discord.channelId"),
                current -> new JsonPrimitive("123456789012345678")));
        IllegalArgumentException order = assertThrows(IllegalArgumentException.class, () -> writer.change(file,
                Settings.get("minecraft.viewPermissionLevel"), current -> new JsonPrimitive(4)));
        assertTrue(order.getMessage().contains("ordered"));
        assertEquals(before, Files.readString(file));
    }

    @Test
    void changingOneLevelOfAnOldFileKeepsTheOthers(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.json");
        Files.writeString(file, "{ \"requests\": { \"commandPermissionLevel\": 2 } }");
        assertEquals(1, ConfigLoader.loadOrDefault(dir).minecraft().viewPermissionLevel());
        new ConfigWriter().change(file, Settings.get("minecraft.managePermissionLevel"), current -> {
            assertEquals(3, current.getAsInt());
            return new JsonPrimitive(4);
        });
        ModConfig.Minecraft levels = ConfigLoader.loadOrDefault(dir).minecraft();
        assertEquals(List.of(1, 2, 4), List.of(levels.viewPermissionLevel(), levels.decisionPermissionLevel(),
                levels.managePermissionLevel()));
    }

    @Test
    void valuesAreReadTheWayPeopleTypeThem() {
        assertTrue(Settings.get("buttons.confirm").read(" On ").getAsBoolean());
        assertEquals("[\"telegram\",\"discord\"]", Settings.get("routing.providers").read("Telegram, discord telegram").toString());
        assertEquals("FANOUT", Settings.get("routing.mode").read("fanout").getAsString());
        assertEquals("buttons.actions must be a list of approve, deny, block",
                assertThrows(IllegalArgumentException.class, () -> Settings.get("buttons.actions").read("kick")).getMessage());
        assertEquals("setup.codeMinutes must be a whole number from 1 to 1440",
                assertThrows(IllegalArgumentException.class, () -> Settings.get("setup.codeMinutes").read("ten")).getMessage());
        assertThrows(IllegalArgumentException.class, () -> Settings.get("discord.pingRoleId").read("@Staff"));
    }

    @Test
    void secretsAreSecret() {
        assertEquals(List.of("discord.token", "telegram.token"), Settings.all().stream()
                .filter(setting -> setting.access() == Access.SECRET).map(Setting::key).toList());
    }
}
