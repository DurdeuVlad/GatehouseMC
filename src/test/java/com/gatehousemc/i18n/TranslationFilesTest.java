package com.gatehousemc.i18n;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TranslationFilesTest {
    private static final Path LANG = Path.of("src/main/resources/assets/gatehousemc/lang");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\d}");

    @Test
    void everyTranslationUsesKnownKeysAndTheSamePlaceholders() throws IOException {
        JsonObject english = read(LANG.resolve("en_us.json"));
        for (Path file : files()) {
            JsonObject translated = read(file);
            for (String key : translated.keySet()) {
                assertTrue(english.has(key), file + " has the unknown key " + key);
                assertEquals(placeholders(english, key), placeholders(translated, key), file + " " + key);
            }
        }
    }

    @Test
    void everyLanguageCoversWhatPlayersAndStaffReadInGame() throws IOException {
        for (Path file : files()) {
            JsonObject translated = read(file);
            for (String key : read(LANG.resolve("en_us.json")).keySet()) {
                if (key.startsWith("reject.") || key.startsWith("staff.")) {
                    assertTrue(translated.has(key), file + " is missing " + key);
                }
            }
        }
    }

    @Test
    void untranslatedTextFallsBackToEnglish() {
        Messages.load("de_de");
        try {
            assertFalse(Messages.get("command.help").equals("command.help"));
        } finally {
            Messages.load("en_us");
        }
    }

    private static List<Path> files() throws IOException {
        try (Stream<Path> files = Files.list(LANG)) {
            return files.toList();
        }
    }

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static Set<String> placeholders(JsonObject messages, String key) {
        Set<String> found = new TreeSet<>();
        Matcher matcher = PLACEHOLDER.matcher(messages.get(key).getAsString());
        while (matcher.find()) found.add(matcher.group());
        return found;
    }
}
