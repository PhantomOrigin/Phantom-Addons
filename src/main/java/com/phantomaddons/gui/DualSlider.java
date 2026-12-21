package com.phantomaddons.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static com.phantomaddons.gui.GuiDraw.*;
import static com.phantomaddons.gui.Theme.*;

final class DualSlider extends Feature {

    private static final int BOX_W = 40, KNOB_R = 5, INNER_R = 3;

    private final float limit;
    private final Supplier<Float> lo, hi;
    private final BiConsumer<Float, Float> set;
    private final BooleanSupplier active;
    boolean drag = false;
    private int handle = 0; // 1 = lower knob, 2 = upper knob
    private int trackX, trackW = 60;

    DualSlider(String n, float limit, Supplier<Float> lo, Supplier<Float> hi,
               BiConsumer<Float, Float> set, BooleanSupplier active) {
        super(n);
        this.limit = limit; this.lo = lo; this.hi = hi; this.set = set; this.active = active;
    }

    private int knobX(float v) {
        return trackX + KNOB_R + Math.round(Mth.clamp(v / limit, 0f, 1f) * (trackW - 2 * KNOB_R));
    }

    @Override void render(GuiGraphicsExtractor ctx, PhantomScreen s, int x, int y, int w, int mx, int my) {
        int cy = y + TweakRow.LINE_C / 2;
        var font = s.font();
        drawText(ctx, font, nameLabel, x + 8, cy - font.lineHeight / 2 + 1, C_TEXT);
        float a = lo.get(), b = hi.get();
        String shown = Math.round(a) + "-" + (b >= limit ? "inf" : String.valueOf(Math.round(b)));
        int boxX = x + w - 8 - BOX_W;
        drawText(ctx, font, Component.literal(shown), boxX + BOX_W - font.width(shown) - 3, cy - font.lineHeight / 2 + 1, C_TEXT_DIM);
        trackX = x + 8 + TweakRow.labelW(font);
        trackW = Math.max(2 * KNOB_R + 8, boxX - 6 - trackX);

        int fill = active.getAsBoolean() ? C_ON : C_TEXT_DIM;
        roundedFill(ctx, trackX, cy - 2, trackX + trackW, cy + 2, darkMode ? 0xFF4A4E57 : 0xFFB9B3A2, 2);
        int k1 = knobX(a), k2 = knobX(b);
        roundedFill(ctx, k1, cy - 2, k2, cy + 2, fill, 2);
        for (int k : new int[]{k1, k2}) {
            roundedFill(ctx, k - KNOB_R, cy - KNOB_R, k + KNOB_R, cy + KNOB_R, fill, KNOB_R);
            roundedFill(ctx, k - INNER_R, cy - INNER_R, k + INNER_R, cy + INNER_R, 0xFFFFFFFF, INNER_R);
        }
    }

    @Override boolean onDown(double mx, double my, int x, int y, int w) {
        int cy = y + TweakRow.LINE_C / 2;
        if (mx < trackX - 6 || mx > trackX + trackW + 6 || my < cy - 8 || my > cy + 8) return false;
        int k1 = knobX(lo.get()), k2 = knobX(hi.get());
        double d1 = Math.abs(mx - k1), d2 = Math.abs(mx - k2);
        handle = d1 < d2 ? 1 : d2 < d1 ? 2 : (mx < k1 ? 1 : 2); // knobs on top of each other: go by which side you clicked
        drag = true;
        applyAt(mx);
        return true;
    }

    @Override boolean onDrag(double mx, double my, int x, int y, int w) {
        if (!drag) return false;
        applyAt(mx);
        return true;
    }

    @Override void onUp() { drag = false; handle = 0; }

    private void applyAt(double mx) {
        float v = Math.round(Mth.clamp((mx - trackX - KNOB_R) / (double) (trackW - 2 * KNOB_R), 0.0, 1.0) * limit);
        float a = lo.get(), b = hi.get();
        if (handle == 1) a = Math.min(v, b); else b = Math.max(v, a);
        set.accept(a, b);
    }
}
