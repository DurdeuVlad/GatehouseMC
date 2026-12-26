package com.gatehousemc.application.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Loader-neutral chat text. Each platform converts it to its own component type. */
public record ChatText(List<Part> parts) {
    private static final Pattern LINK = Pattern.compile("https://\\S+");

    public enum Color { PLAIN, GRAY, GREEN, RED, GOLD, AQUA }

    /** What a click does: nothing, run a command, put it in the chat box for editing, or open a link. */
    public enum Click { NONE, RUN, SUGGEST, OPEN }

    public record Part(String text, Color color, Click click, String command, String hover) {
        public Part {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(color, "color");
            Objects.requireNonNull(click, "click");
            Objects.requireNonNull(command, "command");
            Objects.requireNonNull(hover, "hover");
        }
    }

    public ChatText {
        parts = List.copyOf(parts);
    }

    /** The text without colors or buttons, for the console and tests. */
    public String plain() {
        StringBuilder result = new StringBuilder();
        for (Part part : parts) result.append(part.text());
        return result.toString();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final List<Part> parts = new ArrayList<>();

        public Builder text(String text, Color color) {
            parts.add(new Part(text, color, Click.NONE, "", ""));
            return this;
        }

        /** Plain text in which web addresses can be clicked. */
        public Builder linked(String text) {
            Matcher link = LINK.matcher(text);
            int end = 0;
            while (link.find()) {
                if (link.start() > end) text(text.substring(end, link.start()), Color.PLAIN);
                parts.add(new Part(link.group(), Color.AQUA, Click.OPEN, link.group(), ""));
                end = link.end();
            }
            return end < text.length() ? text(text.substring(end), Color.PLAIN) : this;
        }

        public Builder hover(String text, Color color, String hover) {
            parts.add(new Part(text, color, Click.NONE, "", hover));
            return this;
        }

        /** Text that fills in a command to finish when clicked, and explains itself when pointed at. */
        public Builder suggestion(String text, Color color, String command, String hover) {
            parts.add(new Part(text, color, Click.SUGGEST, command, hover));
            return this;
        }

        public Builder button(String label, Color color, Click click, String command) {
            parts.add(new Part(" [" + label + "]", color, click, command, command));
            return this;
        }

        public ChatText build() {
            return new ChatText(parts);
        }
    }
}
