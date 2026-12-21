package com.phantomaddons.utils;

import java.util.ArrayDeque;

public final class ServerTicks {

    private static long count = 0;
    private static long lastAtMs = 0;
    private static final ArrayDeque<Long> recent = new ArrayDeque<>();
    private static final java.util.List<Runnable> listeners = new java.util.ArrayList<>();

    private ServerTicks() {}

    private static final long NORMAL_TICK_MS = 50;
    private static final long MAX_TICK_MS = 250;
    private static double tickMsAverage = NORMAL_TICK_MS;

    public static void onPing(int id) {
        if (id == 0) return;
        long now = System.currentTimeMillis();
        if (lastAtMs != 0) {
            long gap = now - lastAtMs;
            if (gap > 0 && gap < 1000) tickMsAverage += (gap - tickMsAverage) * 0.15;
        }
        count++;
        lastAtMs = now;
        recent.addLast(now);
        while (!recent.isEmpty() && now - recent.peekFirst() > 1000) recent.removeFirst();
        for (Runnable r : listeners) r.run();
    }

    public static void addListener(Runnable r) { listeners.add(r); }

    public static long count() { return count; }
    public static long lastAtMs() { return lastAtMs; }

    public static long tickMs() {
        return Math.max(NORMAL_TICK_MS, Math.min(MAX_TICK_MS, Math.round(tickMsAverage)));
    }

    public static boolean isLive() {
        return lastAtMs != 0 && System.currentTimeMillis() - lastAtMs < Math.max(200, 4 * tickMs());
    }

    public static int perSecond() {
        long now = System.currentTimeMillis();
        while (!recent.isEmpty() && now - recent.peekFirst() > 1000) recent.removeFirst();
        return recent.size();
    }
}
