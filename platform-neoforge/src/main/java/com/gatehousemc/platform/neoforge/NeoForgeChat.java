package com.gatehousemc.platform.neoforge;

import com.gatehousemc.application.chat.ChatText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/** Turns loader-neutral chat text into Minecraft components. */
final class NeoForgeChat {
    private NeoForgeChat() {}

    static Component component(ChatText chat) {
        MutableComponent result = Component.empty();
        for (ChatText.Part part : chat.parts()) {
            Style style = Style.EMPTY.withColor(color(part.color()));
            if (part.click() != ChatText.Click.NONE) {
                style = style.withClickEvent(new ClickEvent(action(part.click()), part.command()));
            }
            if (!part.hover().isEmpty()) {
                style = style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(part.hover())));
            }
            result.append(Component.literal(part.text()).setStyle(style));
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

    private static ChatFormatting color(ChatText.Color color) {
        return switch (color) {
            case PLAIN -> ChatFormatting.WHITE;
            case GRAY -> ChatFormatting.GRAY;
            case GREEN -> ChatFormatting.GREEN;
            case RED -> ChatFormatting.RED;
            case GOLD -> ChatFormatting.GOLD;
            case AQUA -> ChatFormatting.AQUA;
        };
    }
}
