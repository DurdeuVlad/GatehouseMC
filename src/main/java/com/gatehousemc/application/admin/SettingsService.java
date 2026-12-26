package com.gatehousemc.application.admin;

import com.gatehousemc.config.ConfigWriter;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.config.Settings;
import com.gatehousemc.config.Settings.Access;
import com.gatehousemc.config.Settings.Setting;
import com.gatehousemc.config.Settings.Type;
import com.gatehousemc.i18n.Messages;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Reads and changes settings and texts for {@code /gatehouse config}. A change is in the file before
 * the answer is given, and a change that would not work is refused without touching the file.
 */
public final class SettingsService {
    /** Texts are settings too, named after their line in the language file. */
    public static final String TEXT_PREFIX = "text.";

    /** One line of the list. Only an editable one can be changed with the command. */
    public record Row(String key, String value, String help, boolean changed, boolean editable) {
        @Override
        public String toString() {
            return (changed ? "* " : "  ") + key + " = " + value;
        }
    }

    /** The answer, and whether Gatehouse has to reload before the change counts. */
    record Change(AdminCommandResult result, boolean reload) {}

    private final Path configFile;
    private final Path configDir;
    private final ConfigWriter writer;
    private final boolean changesAllowed;

    public SettingsService(Path configFile, ConfigWriter writer, boolean changesAllowed) {
        this.configFile = Objects.requireNonNull(configFile, "configFile");
        this.configDir = configFile.toAbsolutePath().normalize().getParent();
        this.writer = Objects.requireNonNull(writer, "writer");
        this.changesAllowed = changesAllowed;
    }

    Change execute(AdminCommand command) {
        String key = command.topic().orElse("");
        String value = command.reason().orElse("");
        try {
            if (command.kind() == AdminCommand.Kind.CONFIG_LIST) return answer(list(key));
            if (command.kind() == AdminCommand.Kind.CONFIG_GET) return answer(get(key));
            if (!changesAllowed) return refuse(Messages.get("config.locked", configFile));
            if (key.toLowerCase(Locale.ROOT).startsWith(TEXT_PREFIX)) {
                return changeText(command.kind(), key.substring(TEXT_PREFIX.length()), value);
            }
            return changeSetting(command.kind(), setting(key), value);
        } catch (IllegalArgumentException refused) {
            return refuse(refused.getMessage());
        } catch (IOException error) {
            return new Change(AdminCommandResult.error(AdminCommandResultCode.FAILED,
                    Messages.get("setup.not_saved", configFile)), false);
        }
    }

    private AdminCommandResult list(String section) throws IOException {
        JsonObject root = file();
        List<Row> rows = new ArrayList<>();
        for (Setting setting : Settings.all()) {
            if (section.isEmpty() || setting.section().equalsIgnoreCase(section)) rows.add(row(root, setting));
        }
        if (section.isEmpty() || section.equalsIgnoreCase("text")) {
            Messages.changes().forEach((key, text) -> rows.add(new Row(TEXT_PREFIX + key, oneLine(text),
                    Messages.get("config.original", oneLine(Messages.original(key))), true, true)));
        }
        if (rows.isEmpty() && !section.equalsIgnoreCase("text")) {
            throw new IllegalArgumentException(Messages.get("config.no_group", section, String.join(", ", Settings.sections())));
        }
        return AdminCommandResult.success(AdminCommand.Kind.CONFIG_LIST, rows, Messages.get("config.list"));
    }

    private AdminCommandResult get(String key) throws IOException {
        if (key.toLowerCase(Locale.ROOT).startsWith(TEXT_PREFIX)) {
            String name = textName(key.substring(TEXT_PREFIX.length()));
            return AdminCommandResult.success(TEXT_PREFIX + name + " = " + oneLine(Messages.get(name))
                    + "\n" + Messages.get("config.original", oneLine(Messages.original(name))));
        }
        Setting setting = setting(key);
        Row row = row(file(), setting);
        String text = setting.key() + " = " + row.value() + "\n" + setting.help();
        if (setting.access() == Access.SECRET) return AdminCommandResult.success(text);
        return AdminCommandResult.success(text + "\n" + Messages.get("config.default",
                Settings.show(setting.fallback()), setting.allowed()));
    }

    private Change changeSetting(AdminCommand.Kind kind, Setting setting, String value) throws IOException {
        if (setting.access() != Access.COMMAND) {
            throw new IllegalArgumentException(Messages.get("config.file_only", setting.key(), configFile));
        }
        boolean entry = kind == AdminCommand.Kind.CONFIG_ADD || kind == AdminCommand.Kind.CONFIG_REMOVE;
        if (entry && setting.type() != Type.LIST) {
            throw new IllegalArgumentException(Messages.get("config.not_a_list", setting.key()));
        }
        if (kind != AdminCommand.Kind.CONFIG_RESET && value.isEmpty()) throw new IllegalArgumentException(
                setting.key() + " must be " + setting.allowed());
        String[] shown = new String[2];
        UnaryOperator<JsonElement> change = current -> {
            JsonElement next = switch (kind) {
                case CONFIG_RESET -> setting.fallback().deepCopy();
                case CONFIG_ADD -> withEntry(current, setting.entry(value));
                case CONFIG_REMOVE -> withoutEntry(setting, current, value);
                default -> setting.read(value);
            };
            shown[0] = Settings.show(current);
            shown[1] = Settings.show(next);
            return next;
        };
        writer.change(configFile, setting, change);
        if (shown[0].equals(shown[1])) {
            return answer(AdminCommandResult.success(Messages.get("config.same", setting.key(), shown[1])));
        }
        return new Change(AdminCommandResult.success(
                Messages.get("config.changed", setting.key(), shown[1], shown[0])), true);
    }

    private Change changeText(AdminCommand.Kind kind, String key, String value) throws IOException {
        String name = textName(key);
        if (kind == AdminCommand.Kind.CONFIG_ADD || kind == AdminCommand.Kind.CONFIG_REMOVE) {
            throw new IllegalArgumentException(Messages.get("config.not_a_list", TEXT_PREFIX + name));
        }
        if (kind == AdminCommand.Kind.CONFIG_SET && value.isEmpty()) {
            throw new IllegalArgumentException(Messages.get("config.empty_text", TEXT_PREFIX + name));
        }
        Messages.change(configDir, name, kind == AdminCommand.Kind.CONFIG_RESET ? null : value.replace("\\n", "\n"));
        return answer(AdminCommandResult.success(Messages.get("config.text_changed", TEXT_PREFIX + name,
                oneLine(Messages.get(name)))));
    }

    /** What to offer while someone types a value. Reads no file, because it runs on the server thread. */
    public static List<String> suggestions(ModConfig config, AdminCommand.Kind kind, String key) {
        if (key.startsWith(TEXT_PREFIX)) {
            String name = key.substring(TEXT_PREFIX.length());
            return Messages.keys().contains(name) ? List.of(oneLine(Messages.get(name))) : List.of();
        }
        Setting setting = Settings.find(key).orElse(null);
        if (setting == null) return List.of();
        return switch (setting.type()) {
            case SWITCH -> List.of("true", "false");
            case CHOICE -> setting.choices();
            case LIST -> kind == AdminCommand.Kind.CONFIG_REMOVE && config != null && key.equals("requests.ignoredNames")
                    ? config.requests().ignoredNames() : setting.choices();
            case NUMBER -> List.of(Settings.show(setting.fallback()));
            case TEXT -> List.of();
        };
    }

    /** The names a command can use: settings, and texts with their prefix. */
    public static List<String> keys(AdminCommand.Kind kind) {
        List<String> keys = new ArrayList<>();
        for (Setting setting : Settings.all()) {
            boolean fits = switch (kind) {
                case CONFIG_GET -> true;
                case CONFIG_ADD, CONFIG_REMOVE -> setting.access() == Access.COMMAND && setting.type() == Type.LIST;
                default -> setting.access() == Access.COMMAND;
            };
            if (fits) keys.add(setting.key());
        }
        if (kind != AdminCommand.Kind.CONFIG_ADD && kind != AdminCommand.Kind.CONFIG_REMOVE) {
            Messages.keys().forEach(key -> keys.add(TEXT_PREFIX + key));
        }
        return keys;
    }

    private static JsonElement withEntry(JsonElement current, String entry) {
        JsonArray entries = current.deepCopy().getAsJsonArray();
        if (!entries.contains(new JsonPrimitive(entry))) entries.add(entry);
        return entries;
    }

    private static JsonElement withoutEntry(Setting setting, JsonElement current, String entry) {
        JsonArray entries = new JsonArray();
        current.getAsJsonArray().forEach(existing -> {
            if (!existing.getAsString().equalsIgnoreCase(entry.trim())) entries.add(existing);
        });
        if (entries.size() == current.getAsJsonArray().size()) {
            throw new IllegalArgumentException(Messages.get("config.no_entry", setting.key(), entry));
        }
        return entries;
    }

    private static Row row(JsonObject root, Setting setting) {
        boolean changed = Settings.changed(root, setting);
        String value = setting.access() == Access.SECRET
                ? Messages.get(changed ? "config.secret_set" : "config.secret_missing")
                : Settings.show(Settings.value(root, setting));
        return new Row(setting.key(), value, setting.help(), changed, setting.access() == Access.COMMAND);
    }

    private static Setting setting(String key) {
        return Settings.find(key).orElseThrow(() -> new IllegalArgumentException(Messages.get("config.unknown", key)));
    }

    private static String textName(String key) {
        return Messages.keys().stream().filter(key::equalsIgnoreCase).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(Messages.get("config.unknown", TEXT_PREFIX + key)));
    }

    private JsonObject file() throws IOException {
        try {
            return JsonParser.parseString(Files.readString(configFile, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException error) {
            throw new IllegalArgumentException("Invalid JSON in config.json");
        }
    }

    private static String oneLine(String text) {
        return text.isEmpty() ? "(empty)" : text.replace("\n", "\\n");
    }

    private static Change answer(AdminCommandResult result) {
        return new Change(result, false);
    }

    private static Change refuse(String message) {
        return answer(AdminCommandResult.error(AdminCommandResultCode.INVALID_ARGUMENT, message));
    }
}
