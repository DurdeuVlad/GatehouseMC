package com.gatehousemc.i18n;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable set of translations for a single language.
 * Falls back to the key itself if no translation is found.
 */
public final class TranslationBundle {
    private static final String RESOURCE_PREFIX = "/assets/gatehousemc/lang/";
    private static final String RESOURCE_SUFFIX = ".json";

    private final String language;
    private final Map<String, String> entries;

    private TranslationBundle(String language, Map<String, String> entries) {
        this.language = language;
        this.entries = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(entries));
    }

    String language() { return language; }

    /** Every text in the order of the English file. */
    Map<String, String> entries() { return entries; }

    String get(String key) {
        return entries.getOrDefault(key, key);
    }

    TranslationBundle with(Map<String, String> changes) {
        Map<String, String> changed = new LinkedHashMap<>(entries);
        changed.putAll(changes);
        return new TranslationBundle(language, changed);
    }

    /** The texts that ship with Gatehouse. A partly translated language shows English for the rest. */
    static TranslationBundle load(String language) {
        Objects.requireNonNull(language, "language");
        String normalized = language.trim().toLowerCase(java.util.Locale.ROOT);
        if (normalized.isEmpty()) normalized = "en_us";
        Map<String, String> entries = new LinkedHashMap<>(read("en_us"));
        if (!normalized.equals("en_us")) entries.putAll(read(normalized));
        return new TranslationBundle(normalized, entries);
    }

    private static Map<String, String> read(String language) {
        try (InputStream stream = TranslationBundle.class.getResourceAsStream(RESOURCE_PREFIX + language + RESOURCE_SUFFIX)) {
            if (stream == null) return Map.of();
            Map<String, String> entries = new LinkedHashMap<>();
            JsonObject json = JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            json.entrySet().forEach(entry -> entries.put(entry.getKey(), entry.getValue().getAsString()));
            return entries;
        } catch (IOException error) {
            throw new IllegalStateException("Failed to load language file: " + language, error);
        }
    }
}
