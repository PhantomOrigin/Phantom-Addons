package com.phantomaddons.utils;

import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.util.Util;

import java.util.Arrays;

public final class PingSource {

    private static final long SAMPLE_EVERY_MS = 500L;
    private static final int  MAX_SAMPLES     = 1200;   // about ten minutes
    private static final int  MIN_SAMPLES     = 8;      // fewer than this and a prediction would be a guess
    private static final double LOW_PERCENTILE = 0.10;
    private static final long SETTLE_MS       = 5000L;   // readings right after joining a server are not trusted
    private static final int  MIN_VALID_PING  = 2;       // 0 and 1 mean "not measured yet", not a real ping
    private static final long MAX_VALID_PING  = 5000L;   // a stalled reply isn't a ping
    private static final long PING_EVERY_MS   = 500L;

    private static final int[] samples = new int[MAX_SAMPLES];
    private static int  sampleCount = 0;
    private static int  sampleHead  = 0;
    private static long lastSampleMs = 0L;

    private static volatile int current   = -1;
    private static volatile int lastKnown = -1;
    private static volatile int predicted = -1;

    private static Object lastConnection = null;
    private static long   joinedAtMs     = 0L;
    private static long   lastPingSentMs = 0L;

    private PingSource() {}

    public static int get() {
        return switch (PhantomConfig.getPingMode()) {
            case SET     -> PhantomConfig.getLowPing();
            case CURRENT -> firstPositive(current, lastKnown, PhantomConfig.getLowPing());
            case PREDICT -> firstPositive(predicted, current, lastKnown, PhantomConfig.getLowPing());
        };
    }

    public static int setValue()     { int v = PhantomConfig.getLowPing(); return v > 0 ? v : -1; }
    public static int predictedValue() { return predicted; }
    public static int currentValue() { return current; }
    public static int sampleCount()  { return sampleCount; }

    public static int lowestSample() {
        int n = sampleCount;
        if (n == 0) return -1;
        int min = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) min = Math.min(min, samples[i]);
        return min;
    }

    public static boolean unavailable() {
        return get() <= 0;
    }

    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.getConnection() == null) { current = -1; return; }
        Object connection = mc.getConnection();
        if (connection != lastConnection) {
            lastConnection = connection;
            joinedAtMs = System.currentTimeMillis();
            reset();
            lastKnown = -1;
            current   = -1;
        }
        if (mc.getSingleplayerServer() != null) { current = -1; return; }

        long now = System.currentTimeMillis();
        if (now - lastPingSentMs >= PING_EVERY_MS) {
            lastPingSentMs = now;
            mc.getConnection().send(new ServerboundPingRequestPacket(Util.getMillis()));
        }
    }

    public static void onPong(long sentAt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getSingleplayerServer() != null) return;
        long now = System.currentTimeMillis();
        if (now - joinedAtMs < SETTLE_MS) return;
        long rtt = Util.getMillis() - sentAt;
        if (rtt < MIN_VALID_PING || rtt > MAX_VALID_PING) return;
        int latency = (int) rtt;
        current   = latency;
        lastKnown = latency;

        if (now - lastSampleMs < SAMPLE_EVERY_MS) return;
        lastSampleMs = now;
        samples[sampleHead] = latency;
        sampleHead = (sampleHead + 1) % MAX_SAMPLES;
        if (sampleCount < MAX_SAMPLES) sampleCount++;
        predicted = predict();
    }

    public static void reset() {
        lastSampleMs = 0L;
        sampleCount = 0;
        sampleHead  = 0;
        predicted   = -1;
    }

    private static int predict() {
        if (sampleCount < MIN_SAMPLES) return -1;
        int[] copy = Arrays.copyOf(samples, sampleCount);
        Arrays.sort(copy);
        int idx = (int) Math.floor((sampleCount - 1) * LOW_PERCENTILE);
        return copy[Math.max(0, Math.min(sampleCount - 1, idx))];
    }

    private static int firstPositive(int... values) {
        for (int v : values) if (v > 0) return v;
        return 0;
    }
}
