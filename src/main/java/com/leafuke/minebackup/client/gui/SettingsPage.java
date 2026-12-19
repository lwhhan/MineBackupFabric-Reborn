package com.leafuke.minebackup.client.gui;

import com.leafuke.minebackup.util.Maths;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractWidget;
import com.leafuke.minebackup.client.gui.layout.LinearLayout;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Common margins and scroll viewport for settings, automation and link diagnostics. */
public abstract class SettingsPage extends Screen {
    /** 1.20.1 {@code Screen} has no client field; 1.20.2+ adds {@code minecraft}. */
    protected final Minecraft client = Minecraft.getInstance();
    protected int contentWidth;
    protected LinearLayout body;
    private final List<AbstractWidget> bodyWidgets = new ArrayList<>();
    private int scrollOffset;
    private boolean draggingScrollbar;
    private int contentTop;
    private int footerTop;

    protected SettingsPage(Component title) { super(title); }

    protected void addHeader(LinearLayout header) {}
    protected abstract void addBody();
    protected abstract void addFooter(LinearLayout footer);

    @Override protected final void init() {
        draggingScrollbar = false;
        contentWidth = Math.min(324, width - 36);
        LinearLayout header = LinearLayout.vertical().spacing(5);
        header.getMainPositioner().alignHorizontalCenter();
        header.add(new StringWidget(title, font));
        addHeader(header);
        header.refreshPositions();
        header.setX((width - header.getWidth()) / 2);
        header.setY(9);
        header.forEachChild(this::addRenderableWidget);

        contentTop = header.getY() + header.getHeight() + 6;
        footerTop = height - 34;
        body = LinearLayout.vertical().spacing(6);
        addBody();
        bodyWidgets.clear();
        body.forEachChild(widget -> {
            bodyWidgets.add(widget);
            addWidget(widget);
        });
        arrangeBody();

        LinearLayout footer = LinearLayout.horizontal().spacing(4);
        addFooter(footer);
        footer.refreshPositions();
        footer.setX((width - footer.getWidth()) / 2);
        footer.setY(footerTop + 7);
        footer.forEachChild(this::addRenderableWidget);
    }

    protected final void arrangeBody() {
        body.refreshPositions();
        body.setX((width - contentWidth) / 2);
        scrollTo(scrollOffset);
    }

    protected final void scrollToTop() {
        scrollTo(0);
    }

    protected final void label(Component message) {
        body.add(new MultiLineTextWidget(message, font).setMaxWidth(contentWidth));
    }

    protected final Button button(LinearLayout row, int width, Component text, Runnable press) {
        return row.add(Button.builder(text, b -> press.run()).width(width).build());
    }

    @Override public void renderBackground(GuiGraphics graphics) {
        super.renderBackground(graphics);
        graphics.fill(0, contentTop, width, footerTop, 0x760c0c0c);
        graphics.fill(0, contentTop - 1, width, contentTop, 0x607f7f7f);
        graphics.fill(0, footerTop, width, footerTop + 1, 0x607f7f7f);
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.enableScissor(0, viewportTop(), width, viewportTop() + viewportHeight());
        try {
            int bodyMouseY = inViewport(mouseY) ? mouseY : -1;
            for (AbstractWidget widget : bodyWidgets) widget.render(graphics, mouseX, bodyMouseY, partialTick);
        } finally {
            graphics.disableScissor();
        }
        int max = maxScroll();
        if (max > 0) {
            int x = scrollbarX();
            int top = viewportTop();
            int thumbSize = thumbHeight();
            int y = top + scrollOffset * (viewportHeight() - thumbSize) / max;
            graphics.fill(x, top, x + 4, top + viewportHeight(), 0x88000000);
            graphics.fill(x, y, x + 4, y + thumbSize, 0xffa0a0a0);
        }
    }

    @Override public boolean mouseScrolled(double x, double y, double delta) {
        if (inViewport(y) && maxScroll() > 0 && delta != 0) {
            scrollTo(scrollOffset - (int) Math.round(delta * 22));
            return true;
        }
        return super.mouseScrolled(x, y, delta);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && maxScroll() > 0 && inViewport(y)
                && x >= scrollbarX() - 2 && x < scrollbarX() + 6) {
            draggingScrollbar = true;
            dragScrollbar(y);
            return true;
        }
        if (!inViewport(y)) {
            for (AbstractWidget widget : bodyWidgets) widget.visible = false;
            try {
                return super.mouseClicked(x, y, button);
            } finally {
                updateBodyVisibility();
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (draggingScrollbar && button == 0) {
            dragScrollbar(y);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (draggingScrollbar && button == 0) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (maxScroll() > 0 && (keyCode == GLFW.GLFW_KEY_PAGE_DOWN || keyCode == GLFW.GLFW_KEY_PAGE_UP)) {
            scrollTo(scrollOffset + (keyCode == GLFW.GLFW_KEY_PAGE_DOWN ? viewportHeight() : -viewportHeight()));
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private int viewportTop() { return contentTop + 6; }
    private int viewportHeight() { return Math.max(1, footerTop - contentTop - 12); }
    private int maxScroll() { return Math.max(0, body.getHeight() - viewportHeight()); }
    private int scrollbarX() { return (width + contentWidth) / 2 + 4; }
    private int thumbHeight() {
        return Maths.clamp(viewportHeight() * viewportHeight() / Math.max(1, body.getHeight()), 1, viewportHeight());
    }

    private boolean inViewport(double y) {
        return y >= viewportTop() && y < viewportTop() + viewportHeight();
    }

    private void dragScrollbar(double y) {
        int travel = viewportHeight() - thumbHeight();
        if (travel > 0) scrollTo((int) Math.round((y - viewportTop() - thumbHeight() / 2.0) * maxScroll() / travel));
    }

    private void scrollTo(int offset) {
        scrollOffset = Maths.clamp(offset, 0, maxScroll());
        body.setY(viewportTop() - scrollOffset);
        updateBodyVisibility();
    }

    private void updateBodyVisibility() {
        for (AbstractWidget widget : bodyWidgets) {
            widget.visible = widget.getY() < viewportTop() + viewportHeight()
                    && widget.getY() + widget.getHeight() > viewportTop();
            if (!widget.visible && getFocused() == widget) setFocused(null);
        }
    }
}
