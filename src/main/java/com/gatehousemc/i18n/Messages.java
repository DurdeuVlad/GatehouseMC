package com.gatehousemc.i18n;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Static accessor for internationalized messages.
 * Loaded at startup and on every reload with the configured language; all user-facing strings
 * go through {@link #get(String, Object...)}.
 */
public final class Messages {
    private static final Logger LOGGER = LoggerFactory.getLogger(Messages.class);
    /** {@code &c} at the start of a word. "Q&A" and the & in a web address stay as they are. */
    private static final Pattern COLOR_CODES = Pattern.compile("(?<![\\p{L}\\p{N}/?=&])(?:&[0-9a-fk-or])+");

    /** The original texts and the changes this server made to them. */
    private record State(TranslationBundle original, Map<String, String> changes, TranslationBundle texts,
                         List<String> problems) {}

    private static volatile State current;

    private Messages() {}

    /** The texts that ship with Gatehouse, without changes. */
    public static void load(String language) {
        TranslationBundle original = TranslationBundle.load(language);
        current = new State(original, Map.of(), original, List.of());
    }

    /** The texts of this server: the language that ships with Gatehouse and the changes in the lang folder. */
    public static void load(Path configDir, String language) {
        TranslationBundle original = TranslationBundle.load(language);
        TextFiles.prepare(configDir, original);
        List<String> problems = new ArrayList<>();
        Map<String, String> changes = TextFiles.read(configDir, original, problems);
        problems.forEach(LOGGER::warn);
        current = new State(original, changes, original.with(changes), List.copyOf(problems));
    }

    /** Changes one text and uses it at once. Null brings the original back. */
    public static void change(Path configDir, String key, String text) throws IOException {
        State state = state();
        if (!state.original().entries().containsKey(key)) throw new IllegalArgumentException("There is no text called " + key);
        String language = state.original().language();
        TextFiles.write(configDir, language, key, text);
        load(configDir, language);
    }

    private static State state() {
        if (current == null) {
            synchronized (Messages.class) {
                if (current == null) load("en_us");
            }
        }
        return current;
    }

    /** The names of all texts. */
    public static List<String> keys() { return List.copyOf(state().original().entries().keySet()); }

    /** The texts this server changed. */
    public static Map<String, String> changes() { return state().changes(); }

    public static String original(String key) { return state().original().get(key); }

    /** Mistakes in the file with the server's own texts, in words. */
    public static List<String> problems() { return state().problems(); }

    public static String get(String key) {
        return state().texts().get(key);
    }

    public static String get(String key, Object... args) {
        String template = get(key);
        if (args == null || args.length == 0) return template;
        return format(template, args);
    }

    /** A text for the game, where & followed by a color code such as c or l colors the words after it. */
    public static String colored(String key, Object... args) {
        // Before the names are filled in, so nobody can color a message with their name.
        return format(withColors(get(key)), Objects.requireNonNull(args, "args"));
    }

    public static String withColors(String text) {
        return COLOR_CODES.matcher(text).replaceAll(codes -> codes.group().replace('&', '\u00a7'));
    }

    private static String format(String template, Object... args) {
        StringBuilder result = new StringBuilder();
        int i = 0;
        while (i < template.length()) {
            if (template.charAt(i) == '{') {
                int close = template.indexOf('}', i + 1);
                if (close > i) {
                    String indexStr = template.substring(i + 1, close);
                    try {
                        int index = Integer.parseInt(indexStr.trim());
                        if (index >= 0 && index < args.length) {
                            result.append(args[index]);
                        } else {
                            result.append(template, i, close + 1);
                        }
                        i = close + 1;
                        continue;
                    } catch (NumberFormatException ignored) { }
                }
            }
            result.append(template.charAt(i));
            i++;
        }
        return result.toString();
    }
}
