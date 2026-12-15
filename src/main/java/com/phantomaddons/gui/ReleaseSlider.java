package com.phantomaddons.gui;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class ReleaseSlider extends RangeSlider {
    private final float[] pending;
    private final Consumer<Float> apply;

    public ReleaseSlider(String n, float min, float max, String fmt, Supplier<Float> getRaw, Consumer<Float> setRaw) {
        this(n, min, max, fmt, getRaw, setRaw, new float[]{ Float.NaN });
    }

    private ReleaseSlider(String n, float min, float max, String fmt, Supplier<Float> getRaw, Consumer<Float> setRaw,
                          float[] pending) {
        super(n, min, max, fmt, () -> Float.isNaN(pending[0]) ? getRaw.get() : pending[0], v -> pending[0] = v);
        this.pending = pending;
        this.apply = setRaw;
    }

    @Override void onUp()   { super.onUp(); applyPending(); }
    @Override void commit() { super.commit(); applyPending(); } // a typed value

    private void applyPending() {
        float v = pending[0];
        if (Float.isNaN(v)) return;
        pending[0] = Float.NaN;
        apply.accept(v);
    }
}
