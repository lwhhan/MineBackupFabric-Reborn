package com.leafuke.minebackup.client.gui.layout;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.layouts.LayoutElement;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A minimal vertical/horizontal flow layout for Minecraft 1.20.1.
 *
 * <p>Upstream relies on 1.21's {@code net.minecraft.client.gui.layouts.LinearLayout}
 * together with {@code HeaderAndFooterLayout}. 1.20.1 ships a much smaller layout
 * package ({@code LinearLayout} exists but lacks {@code refreshPositions},
 * {@code forEachChild} and the positioner API this port's screens use), so the
 * port carries its own equivalent. It implements {@link LayoutElement} so the
 * vanilla layout code can still treat it as a child.
 */
public class LinearLayout implements LayoutElement {
    public enum Orientation {VERTICAL, HORIZONTAL}

    /** Positioner stand-in: records alignment wishes for child placement. */
    public static final class Settings {
        int horizontal = 0;   // -1 left, 0 centre, 1 right
        int vertical = 0;     // -1 top, 0 centre, 1 bottom

        public Settings alignLeft() {
            this.horizontal = -1;
            return this;
        }

        public Settings alignRight() {
            this.horizontal = 1;
            return this;
        }

        public Settings alignHorizontalCenter() {
            this.horizontal = 0;
            return this;
        }

        public Settings alignTop() {
            this.vertical = -1;
            return this;
        }

        public Settings alignBottom() {
            this.vertical = 1;
            return this;
        }

        public Settings alignVerticalCenter() {
            this.vertical = 0;
            return this;
        }
    }

    private final Orientation orientation;
    private final List<LayoutElement> elements = new ArrayList<>();
    private final List<Settings> childSettings = new ArrayList<>();
    private final Settings mainPositioner = new Settings();

    private int spacing;
    private int x;
    private int y;
    private int width;
    private int height;
    private int fixedWidth = -1;
    private int fixedHeight = -1;

    private LinearLayout(Orientation orientation) {
        this.orientation = orientation;
    }

    public static LinearLayout vertical() {
        return new LinearLayout(Orientation.VERTICAL);
    }

    public static LinearLayout horizontal() {
        return new LinearLayout(Orientation.HORIZONTAL);
    }

    /** Fixed-size container used where 1.21 code would use {@code SimplePositioningWidget}. */
    public static LinearLayout box(int width, int height) {
        LinearLayout layout = new LinearLayout(Orientation.VERTICAL);
        layout.fixedWidth = width;
        layout.fixedHeight = height;
        return layout;
    }

    public LinearLayout spacing(int spacing) {
        this.spacing = spacing;
        return this;
    }

    public Settings getMainPositioner() {
        return this.mainPositioner;
    }

    public <T extends LayoutElement> T add(T element) {
        this.elements.add(element);
        this.childSettings.add(null);
        return element;
    }

    public <T extends LayoutElement> T add(T element, Consumer<Settings> configure) {
        this.elements.add(element);
        Settings settings = new Settings();
        configure.accept(settings);
        this.childSettings.add(settings);
        return element;
    }

    public void forEachChild(Consumer<AbstractWidget> consumer) {
        for (LayoutElement element : this.elements) {
            if (element instanceof AbstractWidget widget) {
                consumer.accept(widget);
            } else if (element instanceof LinearLayout nested) {
                nested.forEachChild(consumer);
            } else {
                element.visitWidgets(consumer);
            }
        }
    }

    @Override
    public void visitWidgets(Consumer<AbstractWidget> consumer) {
        forEachChild(consumer);
    }

    /** Recomputes child positions and the overall bounds. Call after mutations. */
    public void refreshPositions() {
        int cursor = 0;
        int extent = 0;
        for (int i = 0; i < this.elements.size(); i++) {
            LayoutElement element = this.elements.get(i);
            if (element instanceof LinearLayout nested) {
                nested.refreshPositions();
            }
            if (this.orientation == Orientation.VERTICAL) {
                element.setX(0);
                element.setY(cursor);
                cursor += element.getHeight() + this.spacing;
                extent = Math.max(extent, element.getWidth());
            } else {
                element.setX(cursor);
                element.setY(0);
                cursor += element.getWidth() + this.spacing;
                extent = Math.max(extent, element.getHeight());
            }
        }
        int natural = Math.max(0, cursor - (this.elements.isEmpty() ? 0 : this.spacing));
        this.width = this.fixedWidth >= 0 ? this.fixedWidth : extent;
        this.height = this.fixedHeight >= 0 ? this.fixedHeight : natural;
        applyAlignment();
    }

    private void applyAlignment() {
        for (int i = 0; i < this.elements.size(); i++) {
            LayoutElement element = this.elements.get(i);
            Settings settings = this.childSettings.get(i);
            if (settings == null) {
                continue;
            }
            if (this.orientation == Orientation.VERTICAL) {
                int free = this.width - element.getWidth();
                element.setX(free <= 0 ? 0 : switch (settings.horizontal) {
                    case -1 -> 0;
                    case 1 -> free;
                    default -> free / 2;
                });
                // A fixed-height box centres its single child vertically.
                if (this.fixedHeight >= 0) {
                    int verticalFree = this.height - element.getHeight();
                    element.setY(verticalFree <= 0 ? 0 : switch (settings.vertical) {
                        case -1 -> 0;
                        case 1 -> verticalFree;
                        default -> verticalFree / 2;
                    });
                }
            } else {
                int free = this.height - element.getHeight();
                element.setY(free <= 0 ? 0 : switch (settings.vertical) {
                    case -1 -> 0;
                    case 1 -> free;
                    default -> free / 2;
                });
            }
        }
    }

    @Override
    public void setX(int x) {
        int delta = x - this.x;
        this.x = x;
        for (LayoutElement element : this.elements) {
            element.setX(element.getX() + delta);
        }
    }

    @Override
    public void setY(int y) {
        int delta = y - this.y;
        this.y = y;
        for (LayoutElement element : this.elements) {
            element.setY(element.getY() + delta);
        }
    }

    @Override
    public int getX() {
        return this.x;
    }

    @Override
    public int getY() {
        return this.y;
    }

    @Override
    public int getWidth() {
        return this.width;
    }

    @Override
    public int getHeight() {
        return this.height;
    }
}
