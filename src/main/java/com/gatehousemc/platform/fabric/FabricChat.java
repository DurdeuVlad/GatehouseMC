package com.gatehousemc.platform.fabric;

import com.gatehousemc.application.chat.ChatText;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** Turns loader-neutral chat text into Minecraft text. */
public final class FabricChat {
    private FabricChat() {}

    public static Text text(ChatText chat) {
        MutableText result = Text.empty();
        for (ChatText.Part part : chat.parts()) {
            Style style = Style.EMPTY.withColor(color(part.color()));
            if (part.click() != ChatText.Click.NONE) {
                style = style.withClickEvent(new ClickEvent(action(part.click()), part.command()));
            }
            if (!part.hover().isEmpty()) {
                style = style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal(part.hover())));
            }
            result.append(Text.literal(part.text()).setStyle(style));
        }
        return result;
    }

    private static ClickEvent.Action action(ChatText.Click click) {
        return switch (click) {
            case RUN -> ClickEvent.Action.RUN_COMMAND;
            case OPEN -> ClickEvent.Action.OPEN_URL;
            case SUGGEST, NONE -> ClickEvent.Action.SUGGEST_COMMAND;
        };
    }

    private static Formatting color(ChatText.Color color) {
        return switch (color) {
            case PLAIN -> Formatting.WHITE;
            case GRAY -> Formatting.GRAY;
            case GREEN -> Formatting.GREEN;
            case RED -> Formatting.RED;
            case GOLD -> Formatting.GOLD;
            case AQUA -> Formatting.AQUA;
        };
    }
}
