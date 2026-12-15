package com.phantomaddons.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class ScaleSlider extends RangeSlider {
    private PhantomScreen screen;
    private double startScreenX, spanPx;
    private float startValue;

    public ScaleSlider(String n, float min, float max, String fmt, Supplier<Float> getRaw, Consumer<Float> setRaw) {
        super(n, min, max, fmt, getRaw, setRaw);
    }

    @Override void render(GuiGraphicsExtractor ctx, PhantomScreen s, int x, int y, int w, int mx, int my) {
        screen = s;
        super.render(ctx, s, x, y, w, mx, my);
    }

    @Override boolean onDown(double mx, double my, int x, int y, int w) {
        if (screen != null) screen.sizeChangeStarted();
        boolean hit = super.onDown(mx, my, x, y, w);
        if (drag && screen != null) {
            screen.sizeChangeStarted();
            float zoom = screen.menuZoom();
            startScreenX = mx * zoom;
            spanPx = Math.max(1.0, (trackW - 2 * KNOB_R) * zoom);
            startValue = get.get();
        }
        if (!drag && !editing && screen != null) screen.sizeChangeFinished(); // missed, or a typed value went in
        return hit;
    }

    @Override boolean onDrag(double mx, double my, int x, int y, int w) {
        if (!drag) return false;
        if (screen == null) return super.onDrag(mx, my, x, y, w);
        double screenX = mx * screen.menuZoom(); // mx is in the menu's current units
        set.accept((float) Mth.clamp(startValue + (screenX - startScreenX) / spanPx, 0.0, 1.0));
        return true;
    }

    @Override void onUp() {
        super.onUp();
        if (screen != null) screen.sizeChangeFinished();
    }

    @Override void commit() { // a typed value
        super.commit();
        if (screen != null && !drag) screen.sizeChangeFinished();
    }
}
