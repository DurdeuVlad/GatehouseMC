package com.gatehousemc.application.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Loader-neutral chat text. Each platform converts it to its own component type. */
public record ChatText(List<Part> parts) {
    public enum Color { PLAIN, GRAY, GREEN, RED, GOLD, AQUA }

    /** What a click does: nothing, run a command, or put it in the chat box for editing. */
    public enum Click { NONE, RUN, SUGGEST }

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

        public Builder hover(String text, Color color, String hover) {
            parts.add(new Part(text, color, Click.NONE, "", hover));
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
