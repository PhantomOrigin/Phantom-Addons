package com.phantomaddons.gui;

import com.phantomaddons.PhantomConfig;

public final class GuiSmooth {

    private static boolean active;

    private GuiSmooth() {}

    public static boolean active() { return active; }

    public static boolean begin() {
        boolean prev = active;
        active = PhantomConfig.isUiSmoothScaling();
        return prev;
    }

    public static void end(boolean prev) { active = prev; }
}
