package com.phantomaddons.utils;

import java.util.ArrayDeque;

public final class ServerTicks {

    private static long count = 0;
    private static long lastAtMs = 0;
    private static final ArrayDeque<Long> recent = new ArrayDeque<>();
    private static final java.util.List<Runnable> listeners = new java.util.ArrayList<>();

    private ServerTicks() {}

    public static void onPing(int id) {
        if (id == 0) return;
        long now = System.currentTimeMillis();
        count++;
        lastAtMs = now;
        recent.addLast(now);
        while (!recent.isEmpty() && now - recent.peekFirst() > 1000) recent.removeFirst();
        for (Runnable r : listeners) r.run();
    }

    public static void addListener(Runnable r) { listeners.add(r); }

    public static long count() { return count; }
    public static long lastAtMs() { return lastAtMs; }

    public static int perSecond() {
        long now = System.currentTimeMillis();
        while (!recent.isEmpty() && now - recent.peekFirst() > 1000) recent.removeFirst();
        return recent.size();
    }
}
