package com.phantomaddons.gui;

public final class GuiFade {

    private static float alpha = 1f;

    private GuiFade() {}

    public static float alpha() { return alpha; }

    public static float push(float a) {
        float prev = alpha;
        alpha = prev * Math.max(0f, Math.min(1f, a));
        return prev;
    }

    public static void pop(float prev) { alpha = prev; }

    public static void reset() { alpha = 1f; }

    public static int apply(int argb) {
        if (alpha >= 1f) return argb;
        int a = Math.round((argb >>> 24) * alpha);
        return (a << 24) | (argb & 0xFFFFFF);
    }
}
