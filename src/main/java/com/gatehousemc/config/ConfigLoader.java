package com.gatehousemc.config;

import com.gatehousemc.port.RoutingMode;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ConfigLoader {
    private static final Logger LOGGER = LoggerFactory.getLogger(ConfigLoader.class);

    private static final List<String> LEVELS = List.of("minecraft.viewPermissionLevel",
            "minecraft.decisionPermissionLevel", "minecraft.managePermissionLevel");

    private ConfigLoader() {}

    public static ModConfig loadOrDefault(Path configDir) throws IOException {
        Path path = configDir.resolve("config.json");
        if (!Files.exists(path)) {
            Files.createDirectories(configDir);
            Files.writeString(path, ConfigWriter.text(Settings.defaultFile()), StandardCharsets.UTF_8);
            writeHelp(configDir);
            return ModConfig.defaults(configDir);
        }
        writeHelp(configDir);
        JsonObject root = read(path);
        expandProviderToken(root, "discord", System.getenv());
        expandProviderToken(root, "telegram", System.getenv());
        return parse(root, configDir);
    }

    /** The file as it is written, with ${NAME} tokens left alone. */
    static JsonObject read(Path path) throws IOException {
        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
        } catch (RuntimeException error) {
            throw new IllegalArgumentException("Invalid JSON in config.json", error);
        }
        if (!parsed.isJsonObject()) throw new IllegalArgumentException("config.json root must be a JSON object");
        return parsed.getAsJsonObject();
    }

    /** What every setting does, next to the file. JSON has no room for comments. */
    private static void writeHelp(Path configDir) {
        Path help = configDir.resolve("SETTINGS.txt");
        try {
            String text = Settings.helpFile();
            if (!Files.isRegularFile(help) || !Files.readString(help, StandardCharsets.UTF_8).equals(text)) {
                Files.writeString(help, text, StandardCharsets.UTF_8);
            }
        } catch (IOException error) {
            LOGGER.warn("Could not write {}: {}", help, error.toString());
        }
    }

    /**
     * Refuses a changed file that Gatehouse could not start with. A mistake in a chat section only switches
     * that chat off at startup, so here it is reported when {@code section} is the part that was changed.
     */
    static void check(JsonObject root, Path configDir, String section) {
        ModConfig config = parse(root.deepCopy(), configDir);
        if (section.equals("discord") && bool(object(root, "discord"), "discord.enabled") && !config.discord().enabled()) {
            throw new IllegalArgumentException(String.join("; ", discordErrors(readDiscord(object(root, "discord")))));
        }
        if (section.equals("telegram") && bool(object(root, "telegram"), "telegram.enabled") && !config.telegram().enabled()) {
            throw new IllegalArgumentException(String.join("; ", telegramErrors(readTelegram(object(root, "telegram")))));
        }
    }

    /** An operator level that is not in the file. Before 1.2 one level stood for all three. */
    static int level(JsonObject root, Settings.Setting setting) {
        JsonObject minecraft = object(root, "minecraft");
        if (LEVELS.stream().anyMatch(key -> minecraft.has(key.substring("minecraft.".length())))) {
            return setting.fallback().getAsInt();
        }
        ModConfig.Minecraft legacy = ModConfig.Minecraft.fromLegacy(
                intValue(object(root, "requests"), "commandPermissionLevel", 3));
        return switch (setting.name()) {
            case "viewPermissionLevel" -> legacy.viewPermissionLevel();
            case "decisionPermissionLevel" -> legacy.decisionPermissionLevel();
            default -> legacy.managePermissionLevel();
        };
    }

    static ModConfig parse(JsonObject root, Path configDir) {
        ModConfig defaults = ModConfig.defaults(configDir);
        JsonObject requests = object(root, "requests");
        JsonObject database = object(root, "database");
        JsonObject routing = object(root, "routing");
        JsonObject minecraft = object(root, "minecraft");
        JsonObject discord = providerObject(root, "discord");
        JsonObject telegram = providerObject(root, "telegram");

        int permission = intValue(requests, "commandPermissionLevel", defaults.requests().commandPermissionLevel());
        if (permission < 0 || permission > 4) {
            throw new IllegalArgumentException("Invalid requests configuration: commandPermissionLevel must be from 0 to 4");
        }
        ModConfig.Requests requestsConfig = new ModConfig.Requests(
                number(requests, "requests.denialCooldownMinutes"),
                (int) number(requests, "requests.queueCapacity"), permission,
                (int) number(requests, "requests.attemptCoalesceSeconds"),
                (int) number(requests, "requests.providerRefreshSeconds"),
                (int) number(requests, "requests.newRequestRatePerMinute"),
                (int) number(requests, "requests.newRequestBurst"),
                (int) number(requests, "requests.maxPendingRequests"),
                text(requests, "requests.supportMessage"),
                bool(requests, "requests.acceptNew"),
                list(requests, "requests.ignoredNames"));

        String configuredDbPath = stringValue(database, "path", defaults.database().path().toString()).trim();
        if (configuredDbPath.isEmpty()) throw new IllegalArgumentException("database.path must not be blank");
        Path dbPath;
        try {
            dbPath = databasePath(configuredDbPath, configDir, Path.of(""));
        } catch (InvalidPathException error) {
            throw new IllegalArgumentException("database.path is not a valid path", error);
        }
        if (Files.isDirectory(dbPath)) {
            throw new IllegalArgumentException("database.path must refer to a file, not a directory");
        }
        ModConfig.Database databaseConfig = new ModConfig.Database(dbPath,
                (int) number(database, "database.busyTimeoutMs"),
                (int) number(database, "database.keepSentMessagesDays"),
                (int) number(database, "database.keepJoinAttemptsDays"));

        RoutingMode mode;
        try {
            mode = RoutingMode.valueOf(stringValue(routing, "mode", defaults.routing().mode().name())
                    .trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("routing.mode must be PRIMARY_FALLBACK or FANOUT", exception);
        }
        List<String> providers = strings(routing, "providers", defaults.routing().providers()).stream()
                .map(provider -> provider.trim().toLowerCase(Locale.ROOT))
                .toList();
        Set<String> seenProviders = new HashSet<>();
        for (String provider : providers) {
            if (!provider.equals("discord") && !provider.equals("telegram")) {
                throw new IllegalArgumentException("routing.providers contains unsupported provider: " + provider);
            }
            if (!seenProviders.add(provider)) {
                throw new IllegalArgumentException("routing.providers contains duplicate provider: " + provider);
            }
        }

        ModConfig.Minecraft minecraftConfig = new ModConfig.Minecraft(
                level(root, minecraft, "minecraft.viewPermissionLevel"),
                level(root, minecraft, "minecraft.decisionPermissionLevel"),
                level(root, minecraft, "minecraft.managePermissionLevel"),
                bool(minecraft, "minecraft.notifyStaff"),
                bool(minecraft, "minecraft.remindStaffOnJoin"),
                (int) number(minecraft, "minecraft.requestsPerPage"),
                bool(minecraft, "minecraft.configCommand"));
        JsonObject buttons = object(root, "buttons");
        ModConfig.Buttons buttonsConfig = new ModConfig.Buttons(
                bool(buttons, "buttons.confirm"),
                (int) number(buttons, "buttons.confirmSeconds"),
                list(buttons, "buttons.actions"));
        ModConfig.Setup setupConfig = new ModConfig.Setup((int) number(object(root, "setup"), "setup.codeMinutes"));

        String language = stringValue(root, "language", defaults.language()).trim().toLowerCase(Locale.ROOT);
        if (language.isEmpty()) language = "en_us";

        return new ModConfig(requestsConfig, databaseConfig, new ModConfig.Routing(mode, providers),
                parseDiscord(discord), parseTelegram(telegram), minecraftConfig, buttonsConfig, setupConfig, language);
    }

    /**
     * Relative paths start at the config folder. Gatehouse 1.2 and older read them from the server
     * folder and wrote the whole path into the config: absolute on Forge and NeoForge, and
     * "./config/gatehousemc/requests.sqlite" on Fabric. Those databases must still be found.
     */
    static Path databasePath(String configured, Path configDir, Path serverDir) {
        Path standard = configDir.resolve("requests.sqlite");
        String portable = configured.replace('\\', '/');
        if (portable.startsWith("/") || portable.matches("[A-Za-z]:/.*")) {
            // Written on another machine, before the server moved or the pack shipped its config.
            Path parent = Path.of(configured).getParent();
            if (portable.endsWith("/gatehousemc/requests.sqlite") && (parent == null || !Files.isDirectory(parent))) {
                LOGGER.warn("database.path {} does not exist on this machine; using {}", configured, standard);
                return standard;
            }
            return Path.of(configured);
        }
        Path inConfigDir = configDir.resolve(portable).normalize();
        if (portable.equals("requests.sqlite")) return inConfigDir;
        Path inServerDir = serverDir.resolve(portable).normalize();
        if (Files.isRegularFile(inConfigDir)) {
            // 1.3.0 and 1.3.1 opened a new database here after an update. It holds the latest decisions.
            if (Files.isRegularFile(inServerDir)) {
                LOGGER.warn("Two request databases found. Using {}. To go back to the older {}, stop the server and "
                        + "set database.path to its full path", inConfigDir, inServerDir.toAbsolutePath());
            }
            return inConfigDir;
        }
        if (Files.isRegularFile(inServerDir)) return inServerDir;
        return portable.matches("(\\./)?config/gatehousemc/requests\\.sqlite") ? standard : inConfigDir;
    }

    private static int level(JsonObject root, JsonObject minecraft, String key) {
        Settings.Setting setting = Settings.get(key);
        return minecraft.has(setting.name()) && !minecraft.get(setting.name()).isJsonNull()
                ? (int) number(minecraft, key) : level(root, setting);
    }

    private static JsonObject providerObject(JsonObject root, String provider) {
        try {
            return object(root, provider);
        } catch (IllegalArgumentException error) {
            LOGGER.warn("{} provider disabled: invalid configuration ({})", provider, error.getMessage());
            return new JsonObject();
        }
    }

    private static ModConfig.Discord parseDiscord(JsonObject discord) {
        try {
            ModConfig.Discord config = readDiscord(discord);
            List<String> errors = config.enabled() ? discordErrors(config) : List.of();
            if (errors.isEmpty()) return config;
            LOGGER.warn("discord provider disabled: invalid configuration ({})", String.join("; ", errors));
        } catch (IllegalArgumentException error) {
            LOGGER.warn("discord provider disabled: invalid configuration ({})", error.getMessage());
        }
        return new ModConfig.Discord(false, "", "", "", "", List.of(), List.of());
    }

    private static ModConfig.Discord readDiscord(JsonObject discord) {
        return new ModConfig.Discord(
                bool(discord, "discord.enabled"),
                stringValue(discord, "token", ""),
                stringValue(discord, "guildId", ""),
                stringValue(discord, "channelId", ""),
                stringValue(discord, "dmUserId", ""),
                strings(discord, "allowedUserIds", List.of()).stream().map(String::trim).toList(),
                strings(discord, "allowedRoleIds", List.of()).stream().map(String::trim).toList(),
                principals(discord, "discord"),
                stringValue(discord, "pingRoleId", "").trim(),
                bool(discord, "discord.coloredCards"),
                bool(discord, "discord.replyAfterDecision"));
    }

    private static ModConfig.Telegram parseTelegram(JsonObject telegram) {
        try {
            ModConfig.Telegram config = readTelegram(telegram);
            List<String> errors = config.enabled() ? telegramErrors(config) : List.of();
            if (errors.isEmpty()) return config;
            LOGGER.warn("telegram provider disabled: invalid configuration ({})", String.join("; ", errors));
        } catch (IllegalArgumentException error) {
            LOGGER.warn("telegram provider disabled: invalid configuration ({})", error.getMessage());
        }
        return new ModConfig.Telegram(false, "", "", List.of());
    }

    private static ModConfig.Telegram readTelegram(JsonObject telegram) {
        return new ModConfig.Telegram(
                bool(telegram, "telegram.enabled"),
                stringValue(telegram, "token", ""),
                stringValue(telegram, "chatId", "").trim(),
                strings(telegram, "allowedUserIds", List.of()).stream().map(String::trim).toList(),
                principals(telegram, "telegram"),
                (int) number(telegram, "telegram.topicId"),
                bool(telegram, "telegram.silent"));
    }

    private static List<String> discordErrors(ModConfig.Discord config) {
        List<String> errors = new ArrayList<>();
        boolean hasChannel = isDiscordId(config.channelId());
        boolean hasDmUser = isDiscordId(config.dmUserId());
        boolean hasConfiguredDestination = !config.channelId().isBlank() || !config.dmUserId().isBlank();
        if (hasConfiguredDestination && hasChannel == hasDmUser) errors.add("configure exactly one of channelId or dmUserId");
        if (!hasDmUser && !isDiscordId(config.guildId())) {
            if (hasChannel) errors.add("guildId must be a Discord snowflake for guild-channel delivery");
        } else if (hasDmUser && !config.guildId().isBlank() && !isDiscordId(config.guildId())) {
            errors.add("guildId must be blank or a Discord snowflake for DM delivery");
        }
        if (config.allowedUserIds().stream().anyMatch(userId -> !isDiscordId(userId))) {
            errors.add("allowedUserIds must contain Discord snowflakes");
        }
        if (config.allowedRoleIds().stream().anyMatch(roleId -> !isDiscordId(roleId))) {
            errors.add("allowedRoleIds must contain Discord snowflakes");
        }
        if (hasDmUser && config.principals().isEmpty() && !config.allowedUserIds().contains(config.dmUserId())) {
            errors.add("dmUserId must be included in allowedUserIds");
        }
        if (!config.pingRoleId().isEmpty() && !isDiscordId(config.pingRoleId())) {
            errors.add(Settings.get("discord.pingRoleId").invalid().getMessage());
        }
        return errors;
    }

    private static List<String> telegramErrors(ModConfig.Telegram config) {
        List<String> errors = new ArrayList<>();
        if (!config.chatId().isBlank() && !config.chatId().matches("-?\\d+")) errors.add("chatId must be numeric");
        if (config.allowedUserIds().stream().anyMatch(userId -> !userId.matches("\\d+"))) {
            errors.add("allowedUserIds must be numeric");
        }
        return errors;
    }

    private static boolean isDiscordId(String value) {
        return value != null && value.matches("\\d{17,20}");
    }

    private static List<ModConfig.Principal> principals(JsonObject provider, String providerName) {
        JsonElement value = provider.get("principals");
        if (value == null || value.isJsonNull()) return List.of();
        if (!value.isJsonArray()) throw new IllegalArgumentException(providerName + ".principals must be an array");
        List<ModConfig.Principal> result = new ArrayList<>();
        for (JsonElement element : value.getAsJsonArray()) {
            if (!element.isJsonObject()) throw new IllegalArgumentException(providerName + ".principals entries must be objects");
            JsonObject principal = element.getAsJsonObject();
            String kind = stringValue(principal, "kind", "USER").trim().toUpperCase(Locale.ROOT);
            String id = stringValue(principal, providerName.equals("telegram") ? "userId" : "id", "").trim();
            String access = stringValue(principal, "access", "").trim().toUpperCase(Locale.ROOT);
            if (!access.equals("VIEW") && !access.equals("DECIDE") && !access.equals("MANAGE")) {
                throw new IllegalArgumentException(providerName + ".principals access must be VIEW, DECIDE, or MANAGE");
            }
            if (providerName.equals("discord")) {
                if (!kind.equals("USER") && !kind.equals("ROLE")) {
                    throw new IllegalArgumentException("discord.principals kind must be USER or ROLE");
                }
                if (!isDiscordId(id)) throw new IllegalArgumentException("discord.principals ids must be Discord snowflakes");
            } else {
                if (!kind.equals("USER") || !id.matches("\\d+")) {
                    throw new IllegalArgumentException("telegram.principals userId must be numeric");
                }
            }
            result.add(new ModConfig.Principal(kind, id, access));
        }
        return List.copyOf(result);
    }

    private static JsonObject object(JsonObject root, String key) {
        JsonElement value = root.get(key);
        if (value == null || value.isJsonNull()) return new JsonObject();
        if (!value.isJsonObject()) throw new IllegalArgumentException(key + " must be an object");
        return value.getAsJsonObject();
    }

    private static void expandProviderToken(JsonObject root, String provider, Map<String, String> environment) {
        JsonObject config = providerObject(root, provider);
        try {
            boolean enabled = boolValue(config, "enabled", false);
            String token = stringValue(config, "token", "");
            if (!token.contains("${") || !enabled) return;
            config.addProperty("token", EnvExpander.expand(token, environment));
        } catch (IllegalArgumentException error) {
            // A provider secret must not take the Minecraft request path down.
            // Disable only the affected adapter; the durable core workflow
            // remains available through commands and other providers.
            config.addProperty("enabled", false);
            config.addProperty("token", "");
            LOGGER.warn("{} provider disabled: {}", provider, error.getMessage());
        }
    }

    private static String stringValue(JsonObject object, String key, String fallback) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return fallback;
        JsonPrimitive primitive = primitive(value, key);
        if (!primitive.isString()) throw new IllegalArgumentException(key + " must be a string");
        return primitive.getAsString();
    }

    private static boolean boolValue(JsonObject object, String key, boolean fallback) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return fallback;
        JsonPrimitive primitive = primitive(value, key);
        if (!primitive.isBoolean()) throw new IllegalArgumentException(key + " must be a boolean");
        return primitive.getAsBoolean();
    }

    private static boolean bool(JsonObject section, String key) {
        Settings.Setting setting = Settings.get(key);
        try {
            return boolValue(section, setting.name(), setting.fallback().getAsBoolean());
        } catch (IllegalArgumentException error) {
            throw setting.invalid();
        }
    }

    private static long number(JsonObject section, String key) {
        Settings.Setting setting = Settings.get(key);
        JsonElement value = section.get(setting.name());
        if (value == null || value.isJsonNull()) return setting.fallback().getAsLong();
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw setting.invalid();
        try {
            return setting.check(value.getAsLong());
        } catch (NumberFormatException error) {
            throw setting.invalid();
        }
    }

    private static String text(JsonObject section, String key) {
        Settings.Setting setting = Settings.get(key);
        return setting.check(stringValue(section, setting.name(), setting.fallback().getAsString()));
    }

    private static List<String> list(JsonObject section, String key) {
        Settings.Setting setting = Settings.get(key);
        List<String> fallback = new ArrayList<>();
        setting.fallback().getAsJsonArray().forEach(entry -> fallback.add(entry.getAsString()));
        return strings(section, setting.name(), fallback).stream().map(setting::entry).distinct().toList();
    }

    private static int intValue(JsonObject object, String key, int fallback) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return fallback;
        JsonPrimitive primitive = primitive(value, key);
        if (!primitive.isNumber()) throw new IllegalArgumentException(key + " must be an integer");
        try {
            return primitive.getAsInt();
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(key + " must be an integer", error);
        }
    }

    private static JsonPrimitive primitive(JsonElement value, String key) {
        if (!value.isJsonPrimitive()) throw new IllegalArgumentException(key + " must be a primitive value");
        return value.getAsJsonPrimitive();
    }

    private static List<String> strings(JsonObject object, String key, List<String> fallback) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return fallback;
        if (!value.isJsonArray()) throw new IllegalArgumentException(key + " must be an array");
        JsonArray array = value.getAsJsonArray();
        List<String> result = new ArrayList<>();
        for (JsonElement element : array) {
            JsonPrimitive primitive = primitive(element, key);
            if (!primitive.isString()) throw new IllegalArgumentException(key + " must contain strings");
            result.add(primitive.getAsString());
        }
        return result;
    }
}
