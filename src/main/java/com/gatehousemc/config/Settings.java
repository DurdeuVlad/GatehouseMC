package com.gatehousemc.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Every setting in config.json, once: its default, its limits and what it does. The config file, the
 * help file next to it and {@code /gatehouse config} are all built from this list.
 */
public final class Settings {
    public enum Type { SWITCH, NUMBER, TEXT, CHOICE, LIST }

    /** Who may change it: anyone with the command, only the file, or only the file and never shown. */
    public enum Access { COMMAND, FILE, SECRET }

    public record Setting(String key, Type type, JsonElement fallback, long min, long max,
                          List<String> choices, String pattern, Access access, String help) {
        /** The part before the dot, or an empty text for a setting at the top of the file. */
        public String section() {
            int dot = key.indexOf('.');
            return dot < 0 ? "" : key.substring(0, dot);
        }

        /** The part after the dot. */
        public String name() {
            return key.substring(key.indexOf('.') + 1);
        }

        /** What may be filled in, as the end of the sentence "X must be ...". */
        public String allowed() {
            return switch (type) {
                case SWITCH -> "true or false";
                case NUMBER -> max == Long.MAX_VALUE ? "a whole number of at least " + min
                        : "a whole number from " + min + " to " + max;
                case CHOICE -> "one of " + String.join(", ", choices);
                case LIST -> choices.isEmpty() ? "a list of names" : "a list of " + String.join(", ", choices);
                case TEXT -> pattern.equals(DISCORD_ID) ? "a Discord ID of 17 to 20 digits, or empty"
                        : pattern.equals(NUMBER_ID) ? "a number, or empty"
                        : pattern.equals(LANGUAGE) ? "a language code such as en_us"
                        : "a text of at most " + max + " characters";
            };
        }

        /** Turns typed text into the value for the file, or says what is wrong with it. */
        public JsonElement read(String input) {
            String value = input.trim();
            return switch (type) {
                case SWITCH -> switch (value.toLowerCase(Locale.ROOT)) {
                    case "true", "on", "yes" -> new JsonPrimitive(true);
                    case "false", "off", "no" -> new JsonPrimitive(false);
                    default -> throw invalid();
                };
                case NUMBER -> {
                    long number;
                    try {
                        number = Long.parseLong(value);
                    } catch (NumberFormatException error) {
                        throw invalid();
                    }
                    yield new JsonPrimitive(check(number));
                }
                case CHOICE -> new JsonPrimitive(choice(value));
                case TEXT -> new JsonPrimitive(check(value));
                case LIST -> {
                    JsonArray entries = new JsonArray();
                    for (String entry : value.split("[,\\s]+")) {
                        if (entry.isEmpty()) continue;
                        JsonPrimitive next = new JsonPrimitive(entry(entry));
                        if (!entries.contains(next)) entries.add(next);
                    }
                    yield entries;
                }
            };
        }

        /** One entry of a list, spelled the way the file wants it. */
        public String entry(String input) {
            String value = input.trim();
            if (choices.isEmpty()) {
                if (value.isEmpty() || value.length() > max) throw invalid();
                return value;
            }
            return choice(value);
        }

        long check(long number) {
            if (number < min || number > max) throw invalid();
            return number;
        }

        String check(String text) {
            if (text.length() > max || !text.isEmpty() && !text.matches(pattern)) throw invalid();
            return text;
        }

        private String choice(String value) {
            return choices.stream().filter(value::equalsIgnoreCase).findFirst().orElseThrow(this::invalid);
        }

        IllegalArgumentException invalid() {
            return new IllegalArgumentException(key + " must be " + allowed());
        }
    }

    private static final String DISCORD_ID = "\\d{17,20}";
    private static final String NUMBER_ID = "-?\\d+";
    private static final String LANGUAGE = "[A-Za-z0-9_-]+";
    private static final Map<String, Setting> ALL = new LinkedHashMap<>();

    static {
        text("language", "en_us", 32, LANGUAGE,
                "Language of every text. Complete: en_us, ro_ro. Players' texts and buttons: de_de, es_es, fr_fr, pt_br, "
                        + "ru_ru, zh_cn. Any other code works with your own file in the lang folder.");

        toggle("requests.acceptNew", true,
                "Players who are not on the whitelist may ask to join. Off: they read the text reject.closed instead. "
                        + "Requests that already wait can still be answered.");
        list("requests.ignoredNames", List.of(), List.of(),
                "Names that never create a request, for example server scanners. * stands for any characters: Bot*.");
        number("requests.denialCooldownMinutes", 1440, 0, Long.MAX_VALUE,
                "How long a denied player waits before asking again, in minutes. 0: no waiting.");
        text("requests.supportMessage", "", 300, "(?s).*",
                "A last line for players who are turned away, for example your Discord invite. Not shown on new and waiting "
                        + "requests; for those, change the texts reject.unknown and reject.pending.");
        number("requests.maxPendingRequests", 500, 1, Integer.MAX_VALUE,
                "How many requests can wait at the same time. More players are asked to come back later.");
        number("requests.newRequestRatePerMinute", 30, 1, Integer.MAX_VALUE,
                "How many new requests are accepted per minute, against floods of bots.");
        number("requests.newRequestBurst", 10, 1, Integer.MAX_VALUE,
                "How many new requests are accepted at once before the limit per minute counts.");
        number("requests.attemptCoalesceSeconds", 5, 1, 60,
                "Repeated tries of one player within this time are saved together, in seconds.");
        number("requests.providerRefreshSeconds", 30, 1, 3600,
                "How often the number of tries in a Discord or Telegram message may change, in seconds.");
        number("requests.queueCapacity", 2000, 1, Integer.MAX_VALUE,
                "How many tries can wait to be saved. Leave it unless the server log asks for more.");

        number("minecraft.viewPermissionLevel", 2, 0, 4,
                "Operator level to see requests, when no permission mod decides about gatehousemc.view.");
        number("minecraft.decisionPermissionLevel", 3, 0, 4,
                "Operator level to approve, deny and block, when no permission mod decides about gatehousemc.decide.");
        number("minecraft.managePermissionLevel", 4, 0, 4,
                "Operator level to change settings, when no permission mod decides about gatehousemc.manage.");
        toggle("minecraft.notifyStaff", true,
                "Tell staff in the game about new requests.");
        toggle("minecraft.remindStaffOnJoin", true,
                "Tell staff how many requests wait when they join. Needs notifyStaff.");
        number("minecraft.requestsPerPage", 10, 1, 25,
                "How many requests /gatehouse requests shows on one page.");
        add(new Setting("minecraft.configCommand", Type.SWITCH, new JsonPrimitive(true), 0, 0, List.of(), "", Access.FILE,
                "Settings can be changed with /gatehouse config. Off: only by editing this file."));

        toggle("buttons.confirm", true,
                "Ask again before a button in Discord or Telegram does something. Off: one press is enough.");
        number("buttons.confirmSeconds", 60, 10, 3600,
                "How long that question can be answered, in seconds.");
        list("buttons.actions", List.of("approve", "deny", "block"), List.of("approve", "deny", "block"),
                "The buttons under a new request, in the game, Discord and Telegram. The commands always work.");

        number("setup.codeMinutes", 10, 1, 1440,
                "How long a code from /gatehouse setup works, in minutes.");

        add(new Setting("routing.mode", Type.CHOICE, new JsonPrimitive("PRIMARY_FALLBACK"), 0, 0,
                List.of("PRIMARY_FALLBACK", "FANOUT"), "", Access.COMMAND,
                "PRIMARY_FALLBACK: send to the first chat in providers that works. FANOUT: send to all of them."));
        list("routing.providers", List.of("discord", "telegram"), List.of("discord", "telegram"),
                "The chats to use, first choice first.");

        toggle("discord.enabled", false, "Use Discord. Needs a token.");
        secret("discord.token", "The bot token, or ${NAME} to read it from an environment variable.");
        text("discord.guildId", "", 20, DISCORD_ID, "The Discord server. /gatehouse setup discord fills it in.");
        text("discord.channelId", "", 20, DISCORD_ID, "The channel for requests. /gatehouse setup discord fills it in.");
        text("discord.dmUserId", "", 20, DISCORD_ID, "Send requests to this user instead of a channel.");
        text("discord.pingRoleId", "", 20, DISCORD_ID,
                "Mention this role under every new request. The role must allow being mentioned.");
        toggle("discord.coloredCards", false,
                "Show requests as a card with a colored edge: yellow waits, green approved, red denied or blocked. "
                        + "The bot needs the Embed Links permission.");
        toggle("discord.replyAfterDecision", true,
                "Reply to the request after a decision, with a button to take it back. Off: the button sits on the request itself.");

        toggle("telegram.enabled", false, "Use Telegram. Needs a token.");
        secret("telegram.token", "The bot token, or ${NAME} to read it from an environment variable.");
        text("telegram.chatId", "", 32, NUMBER_ID, "The chat for requests. /gatehouse setup telegram fills it in.");
        number("telegram.topicId", 0, 0, Integer.MAX_VALUE,
                "The topic for requests, in a group with topics. 0: the general one.");
        toggle("telegram.silent", false, "Send requests without a sound.");

        number("database.keepSentMessagesDays", 7, 1, 3650,
                "How long the record of messages sent to Discord and Telegram is kept, in days.");
        number("database.keepJoinAttemptsDays", 30, 1, 3650,
                "How long the log of single tries to join is kept, in days. Requests and decisions are always kept.");
        number("database.busyTimeoutMs", 5000, 0, Integer.MAX_VALUE,
                "How long to wait for the database when another program uses it, in milliseconds.");
        add(new Setting("database.path", Type.TEXT, new JsonPrimitive("requests.sqlite"), 0, 4096, List.of(), ".*",
                Access.FILE, "The database file, inside this folder unless it is a full path. A change needs a restart."));
    }

    private Settings() {}

    public static List<Setting> all() {
        return List.copyOf(ALL.values());
    }

    public static Optional<Setting> find(String key) {
        return ALL.values().stream().filter(setting -> setting.key().equalsIgnoreCase(key)).findFirst();
    }

    static Setting get(String key) {
        Setting setting = ALL.get(key);
        if (setting == null) throw new IllegalStateException("Unknown setting " + key);
        return setting;
    }

    /** The value in this file, or the default when the file does not have it. */
    public static JsonElement value(JsonObject root, Setting setting) {
        JsonElement value = section(root, setting).map(section -> section.get(setting.name())).orElse(null);
        if (value != null && !value.isJsonNull()) return value;
        if (setting.key().startsWith("minecraft.") && setting.key().endsWith("PermissionLevel")) {
            return new JsonPrimitive(ConfigLoader.level(root, setting));
        }
        return setting.fallback();
    }

    public static boolean changed(JsonObject root, Setting setting) {
        return !same(value(root, setting), setting.fallback());
    }

    /** Null takes the setting out of the file, so the default applies. */
    public static void put(JsonObject root, Setting setting, JsonElement value) {
        if (setting.key().endsWith("PermissionLevel")) keepOldLevels(root);
        JsonObject section = root;
        if (!setting.section().isEmpty()) {
            if (!root.has(setting.section())) root.add(setting.section(), new JsonObject());
            if (!root.get(setting.section()).isJsonObject()) {
                throw new IllegalArgumentException(setting.section() + " must be an object");
            }
            section = root.getAsJsonObject(setting.section());
        }
        section.add(setting.name(), value == null ? setting.fallback().deepCopy() : value);
    }

    /** Readable form of a value: no quotes, lists with commas. */
    public static String show(JsonElement value) {
        if (value.isJsonArray()) {
            List<String> entries = new ArrayList<>();
            value.getAsJsonArray().forEach(entry -> entries.add(show(entry)));
            return entries.isEmpty() ? "(empty)" : String.join(", ", entries);
        }
        if (!value.isJsonPrimitive()) return value.toString();
        return value.getAsString().isEmpty() ? "(empty)" : value.getAsString().replace("\n", "\\n");
    }

    static JsonObject defaultFile() {
        JsonObject root = new JsonObject();
        for (Setting setting : ALL.values()) put(root, setting, null);
        root.getAsJsonObject("discord").add("principals", new JsonArray());
        root.getAsJsonObject("telegram").add("principals", new JsonArray());
        return root;
    }

    static String helpFile() {
        StringBuilder help = new StringBuilder("""
                What the settings in config.json do. Gatehouse writes this file; changes here do nothing.

                Change a setting in the game or the console:  /gatehouse config set <setting> <value>
                Or edit config.json, then run:                /gatehouse reload
                A setting that is missing from config.json has its default.
                To change what players and staff read, see the lang folder.
                """);
        String section = null;
        for (Setting setting : ALL.values()) {
            if (!setting.section().equals(section)) {
                section = setting.section();
                help.append("\n== ").append(section.isEmpty() ? "general" : section).append(" ==\n");
            }
            help.append('\n').append(setting.key()).append('\n').append("  ").append(setting.help()).append('\n');
            if (setting.access() != Access.SECRET) {
                help.append("  Default: ").append(show(setting.fallback())).append(". Allowed: ")
                        .append(setting.allowed()).append(".\n");
            }
            if (setting.access() != Access.COMMAND) help.append("  Only in config.json, not with the command.\n");
        }
        return help.append("\n== who may decide in a chat ==\n\ndiscord.principals and telegram.principals\n")
                .append("  Change them with /gatehouse admin add and /gatehouse admin remove.\n").toString();
    }

    /** Before 1.2 one level stood for all three. Write them out, so changing one leaves the others alone. */
    private static void keepOldLevels(JsonObject root) {
        List<Setting> levels = ALL.values().stream().filter(setting -> setting.key().endsWith("PermissionLevel")).toList();
        List<JsonElement> current = levels.stream().map(level -> value(root, level)).toList();
        JsonObject minecraft = root.has("minecraft") && root.get("minecraft").isJsonObject()
                ? root.getAsJsonObject("minecraft") : new JsonObject();
        for (int i = 0; i < levels.size(); i++) minecraft.add(levels.get(i).name(), current.get(i));
        root.add("minecraft", minecraft);
    }

    private static Optional<JsonObject> section(JsonObject root, Setting setting) {
        if (setting.section().isEmpty()) return Optional.of(root);
        JsonElement section = root.get(setting.section());
        return section != null && section.isJsonObject() ? Optional.of(section.getAsJsonObject()) : Optional.empty();
    }

    private static boolean same(JsonElement left, JsonElement right) {
        return show(left).equals(show(right));
    }

    private static void toggle(String key, boolean fallback, String help) {
        add(new Setting(key, Type.SWITCH, new JsonPrimitive(fallback), 0, 0, List.of(), "", Access.COMMAND, help));
    }

    private static void number(String key, long fallback, long min, long max, String help) {
        add(new Setting(key, Type.NUMBER, new JsonPrimitive(fallback), min, max, List.of(), "", Access.COMMAND, help));
    }

    private static void text(String key, String fallback, int longest, String pattern, String help) {
        add(new Setting(key, Type.TEXT, new JsonPrimitive(fallback), 0, longest, List.of(), pattern, Access.COMMAND, help));
    }

    private static void secret(String key, String help) {
        add(new Setting(key, Type.TEXT, new JsonPrimitive(""), 0, 4096, List.of(), ".*", Access.SECRET, help));
    }

    private static void list(String key, List<String> fallback, List<String> choices, String help) {
        JsonArray entries = new JsonArray();
        fallback.forEach(entries::add);
        add(new Setting(key, Type.LIST, entries, 0, 64, choices, "", Access.COMMAND, help));
    }

    private static void add(Setting setting) {
        ALL.put(setting.key(), setting);
    }

    /** Names of the sections, for the command. */
    public static List<String> sections() {
        return ALL.values().stream().map(Setting::section).filter(section -> !section.isEmpty()).distinct().toList();
    }
}
