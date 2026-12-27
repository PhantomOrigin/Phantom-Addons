package com.phantomaddons.utils;

import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;

import java.util.ArrayDeque;

public final class TickAudit {

    private record Ping(long nanos, int id, boolean bundled) {}

    private static final int KEPT = 8000;
    private static final ArrayDeque<Ping> pings = new ArrayDeque<>();

    private TickAudit() {}

    public static void onPacket(Packet<?> packet) {
        if (packet instanceof ClientboundPingPacket ping) {
            add(ping.getId(), false);
        } else if (packet instanceof BundlePacket<?> bundle) {
            for (Packet<?> inside : bundle.subPackets()) {
                if (inside instanceof ClientboundPingPacket ping) add(ping.getId(), true);
            }
        }
    }

    private static synchronized void add(int id, boolean bundled) {
        if (id == 0) return;
        pings.addLast(new Ping(System.nanoTime(), id, bundled));
        if (pings.size() > KEPT) pings.removeFirst();
    }

    public static synchronized String report(long from, long to) {
        int alone = 0, bundled = 0;
        long last = from;
        StringBuilder each = new StringBuilder();
        for (Ping ping : pings) {
            if (ping.nanos() < from || ping.nanos() > to) continue;
            if (ping.bundled()) bundled++; else alone++;
            each.append(' ').append(ping.id()).append('+').append((ping.nanos() - last) / 1_000_000);
            if (ping.bundled()) each.append('b');
            last = ping.nanos();
        }
        return alone + " alone, " + bundled + " in bundles:" + each;
    }
}
