package com.gatehousemc.i18n;

import com.gatehousemc.config.ConfigWriter;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The lang folder next to config.json. {@code lang/<language>.json} holds only the texts a server
 * changed, so an update can still improve the others. {@code lang/defaults/<language>.json} is a
 * copy of all texts to pick lines from.
 */
final class TextFiles {
    private static final Logger LOGGER = LoggerFactory.getLogger(TextFiles.class);
    private static final String NOTE = "_note";

    private TextFiles() {}

    /** The changed texts. A mistake is added to {@code problems} and leaves the original text in place. */
    static Map<String, String> read(Path configDir, TranslationBundle original, List<String> problems) {
        Path file = changes(configDir, original.language());
        if (!Files.isRegularFile(file)) return Map.of();
        JsonObject json;
        try {
            json = parse(file);
        } catch (IOException | RuntimeException error) {
            problems.add("lang/" + file.getFileName() + " has a mistake, so its texts are not used: " + firstLine(error));
            return Map.of();
        }
        Map<String, String> changes = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> line : json.entrySet()) {
            if (line.getKey().equals(NOTE)) continue;
            JsonElement value = line.getValue();
            if (!original.entries().containsKey(line.getKey())) {
                problems.add("lang/" + file.getFileName() + ": there is no text called " + line.getKey());
            } else if (!value.isJsonPrimitive()) {
                problems.add("lang/" + file.getFileName() + ": " + line.getKey() + " must be a text in quotes");
            } else {
                changes.put(line.getKey(), value.getAsString());
            }
        }
        return changes;
    }

    /** Creates the folder on the first start and keeps the copy of all texts up to date. */
    static void prepare(Path configDir, TranslationBundle original) {
        Path file = changes(configDir, original.language());
        try {
            Path defaults = file.resolveSibling("defaults").resolve(file.getFileName());
            JsonObject all = new JsonObject();
            all.addProperty(NOTE, "A copy of every text. Gatehouse writes this file; changes here do nothing. Copy the "
                    + "lines you want to change to " + file.getFileName() + " in the folder above.");
            original.entries().forEach(all::addProperty);
            String text = ConfigWriter.text(all);
            Files.createDirectories(defaults.getParent());
            if (!Files.isRegularFile(defaults) || !Files.readString(defaults, StandardCharsets.UTF_8).equals(text)) {
                Files.writeString(defaults, text, StandardCharsets.UTF_8);
            }
            if (!Files.exists(file)) {
                JsonObject empty = new JsonObject();
                empty.addProperty(NOTE, "Your own texts. Put only the lines here that you want to change; "
                        + "defaults/" + file.getFileName() + " has all of them. Then run /gatehouse reload.");
                Files.writeString(file, ConfigWriter.text(empty), StandardCharsets.UTF_8);
            }
        } catch (IOException error) {
            LOGGER.warn("Could not write the language files in {}: {}", file.getParent(), error.toString());
        }
    }

    /** Changes one text. Null brings the original back. */
    static void write(Path configDir, String language, String key, String text) throws IOException {
        Path file = changes(configDir, language);
        JsonObject json = Files.isRegularFile(file) ? parse(file) : new JsonObject();
        if (text == null) json.remove(key);
        else json.addProperty(key, text);
        Files.createDirectories(file.getParent());
        ConfigWriter.replace(file, ConfigWriter.text(json));
    }

    private static JsonObject parse(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        // Some Windows editors put an invisible mark in front of the text.
        JsonElement json = JsonParser.parseString(text.startsWith("\uFEFF") ? text.substring(1) : text);
        if (!json.isJsonObject()) throw new IllegalArgumentException("it must start with { and end with }");
        return json.getAsJsonObject();
    }

    private static Path changes(Path configDir, String language) {
        // The language comes from a file, so it must not lead out of the folder.
        return configDir.resolve("lang").resolve(language.replaceAll("[^a-z0-9_-]", "_") + ".json");
    }

    private static String firstLine(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return String.valueOf(cause.getMessage()).lines().findFirst().orElse(cause.getClass().getSimpleName());
    }
}
