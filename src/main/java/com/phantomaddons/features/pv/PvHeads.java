package com.phantomaddons.features.pv;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

final class PvHeads {
    private PvHeads() {}

    private static final float STARTS_PER_MS = 6f / 16f, STARTS_MAX = 6f;
    private static final float SHOWS_PER_MS = 12f / 16f, SHOWS_MAX = 12f;
    private static final int PREFETCH_PER_PUMP = 24;
    static final long FLIP_MS = 320;

    private static final Set<ResolvableProfile> started = new HashSet<>();
    private static final Map<ResolvableProfile, Long> shownAt = new HashMap<>();
    private static final Set<ResolvableProfile> waited = new HashSet<>();
    private static final ArrayDeque<Supplier<ItemStack>> prefetch = new ArrayDeque<>();
    private static final ArrayDeque<ResolvableProfile> prefetchProfiles = new ArrayDeque<>();

    private static float starts = STARTS_MAX, shows = SHOWS_MAX;
    private static long refilledAt;

    private static void refill() {
        long now = Util.getMillis();
        long dt = refilledAt == 0 ? 0 : Math.max(0, now - refilledAt);
        refilledAt = now;
        starts = Math.min(STARTS_MAX, starts + dt * STARTS_PER_MS);
        shows  = Math.min(SHOWS_MAX,  shows  + dt * SHOWS_PER_MS);
    }

    private static boolean skinReady(ResolvableProfile p, boolean mayStart) {
        boolean known = started.contains(p);
        if (!known && (!mayStart || starts < 1f)) return false;
        var f = Minecraft.getInstance().playerSkinRenderCache().lookup(p);
        if (!known) {
            started.add(p);
            if (!f.isDone()) starts -= 1f; // already loaded earlier: free
        }
        return f.isDone();
    }

    static float shown(ItemStack stack, long now, boolean drawn) {
        ResolvableProfile p = stack.get(DataComponents.PROFILE);
        if (p == null) return 1f;
        Long at = shownAt.get(p);
        if (at != null) return Math.min(1f, Math.max(0f, (now - at) / (float) FLIP_MS));
        if (!drawn) return -1f;
        refill();
        if (!skinReady(p, true) || shows < 1f) {
            waited.add(p);
            return -1f;
        }
        shows -= 1f;
        boolean pop = waited.remove(p);
        shownAt.put(p, pop ? now : now - FLIP_MS);
        return pop ? 0f : 1f;
    }

    static void prefetch(Collection<Supplier<ItemStack>> stacks) {
        prefetch.addAll(stacks);
    }

    static void pump() {
        refill();
        for (int i = 0; i < PREFETCH_PER_PUMP && !prefetch.isEmpty(); i++) {
            ItemStack s = prefetch.poll().get();
            ResolvableProfile p = s == null ? null : s.get(DataComponents.PROFILE);
            if (p != null && !started.contains(p)) prefetchProfiles.add(p);
        }
        // on-screen heads asked first this frame, so they had first call on the budget
        while (starts >= 1f && !prefetchProfiles.isEmpty()) {
            ResolvableProfile p = prefetchProfiles.poll();
            if (!started.contains(p)) skinReady(p, true);
        }
    }
}
