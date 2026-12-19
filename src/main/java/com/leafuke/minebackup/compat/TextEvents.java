package com.leafuke.minebackup.compat;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.net.URI;

/**
 * Creates text events for Minecraft 1.20.1.
 *
 * <p>Upstream carries a reflective implementation because it spans the 1.21 text
 * API transition, where {@code ClickEvent}/{@code HoverEvent} became interfaces
 * backed by event-specific records. Minecraft 1.20.1 still exposes both as plain
 * classes with direct constructors, so the reflection layer is not needed here.
 */
public final class TextEvents {
    private TextEvents() {
    }

    public static ClickEvent runCommand(String command) {
        return new ClickEvent(ClickEvent.Action.RUN_COMMAND, command);
    }

    public static ClickEvent suggestCommand(String command) {
        return new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command);
    }

    public static ClickEvent openUrl(URI uri) {
        return new ClickEvent(ClickEvent.Action.OPEN_URL, uri.toString());
    }

    public static HoverEvent showText(Component text) {
        return new HoverEvent(HoverEvent.Action.SHOW_TEXT, text);
    }
}
