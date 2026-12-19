package com.leafuke.minebackup.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Minimal blocking status screen for Minecraft 1.20.1.
 *
 * <p>Upstream uses 1.20.2's {@code MessageScreen} while a restored world is being
 * reopened. 1.20.1 has no such screen, so this port draws the status line itself.
 */
public class StatusScreen extends Screen {
    private final Component status;

    public StatusScreen(Component status) {
        super(status);
        this.status = status;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        graphics.drawCenteredString(this.font, this.status, this.width / 2, this.height / 2 - 4, 0xFFFFFF);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
