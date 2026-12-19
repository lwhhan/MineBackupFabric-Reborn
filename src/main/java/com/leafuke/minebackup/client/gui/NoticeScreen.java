package com.leafuke.minebackup.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Minimal notice screen for Minecraft 1.20.1.
 *
 * <p>Upstream uses 1.20.2's {@code NoticeScreen}; that class does not exist on
 * 1.20.1, so this port carries its own equivalent: a title, a body line and a
 * single dismiss button that runs a callback.
 */
public class NoticeScreen extends Screen {
    private final Runnable onClose;
    private final Component message;
    private final Component buttonText;
    private final boolean closeOnEsc;

    public NoticeScreen(Runnable onClose, Component title, Component message) {
        this(onClose, title, message, Component.translatable("gui.ok"), true);
    }

    public NoticeScreen(Runnable onClose, Component title, Component message,
                        Component buttonText, boolean closeOnEsc) {
        super(title);
        this.onClose = onClose;
        this.message = message;
        this.buttonText = buttonText;
        this.closeOnEsc = closeOnEsc;
    }

    @Override
    protected void init() {
        this.addRenderableWidget(Button.builder(this.buttonText, button -> this.onClose.run())
                .bounds(this.width / 2 - 100, this.height / 6 + 96, 200, 20)
                .build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 70, 0xFFFFFF);
        graphics.drawCenteredString(this.font, this.message, this.width / 2, 90, 0xA0A0A0);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        this.onClose.run();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return this.closeOnEsc;
    }
}
