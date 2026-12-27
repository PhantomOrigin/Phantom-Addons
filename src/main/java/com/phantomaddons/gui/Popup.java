package com.phantomaddons.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

abstract class Popup extends Feature {
    Popup(String name) { super(name); }

    abstract boolean hasPopup();

    abstract void setArea(int x, int y, int w, int h);

    abstract void renderPopup(GuiGraphicsExtractor ctx, PhantomScreen s, int mx, int my);

    abstract boolean popupClick(double mx, double my);

    abstract boolean popupScroll(double mx, double my, double amount);

    abstract void scrollTo(int row);

    // ── The list's scroll bar ─────────────────────────────────────────────────

    private int barX, barTop, barHeight, barThumb, barMax;
    private double held = -1;

    void scrollBar(GuiGraphicsExtractor ctx, int x, int top, int height, int rows, int total, int scroll) {
        barX = x;
        barTop = top;
        barHeight = height;
        barMax = Math.max(0, total - rows);
        if (barMax == 0) return;
        barThumb = Math.max(10, height * rows / total);
        int at = thumbTop(scroll);
        ctx.fill(x, top, x + 3, top + height, Theme.overlay(0x1A));
        ctx.fill(x, at, x + 3, at + barThumb, 0x77AABBDD);
    }

    private int thumbTop(int scroll) { return barTop + (int) ((long) (barHeight - barThumb) * scroll / barMax); }

    boolean pressScrollBar(double mx, double my, int scroll) {
        held = -1;
        if (barMax == 0 || mx < barX - 2 || mx > barX + 5 || my < barTop || my >= barTop + barHeight) return false;
        int at = thumbTop(scroll);
        held = my >= at && my < at + barThumb ? my - at : barThumb / 2.0;
        popupDrag(mx, my);
        return true;
    }

    boolean popupDrag(double mx, double my) {
        if (held < 0 || !hasPopup()) return false;
        int span = barHeight - barThumb;
        long row = span <= 0 ? 0 : Math.round((my - held - barTop) * barMax / span);
        scrollTo((int) Math.max(0, Math.min(barMax, row)));
        return true;
    }

    void popupRelease() { held = -1; }
}
