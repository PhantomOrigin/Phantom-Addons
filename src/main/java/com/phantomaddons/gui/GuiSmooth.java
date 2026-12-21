package com.phantomaddons.gui;

public final class GuiSmooth {

    private static boolean active;

    private GuiSmooth() {}

    public static boolean active() { return active; }

    public static boolean begin() {
        boolean prev = active;
        active = true;
        return prev;
    }

    public static boolean pause() {
        boolean prev = active;
        active = false;
        return prev;
    }

    public static void end(boolean prev) { active = prev; }
}
