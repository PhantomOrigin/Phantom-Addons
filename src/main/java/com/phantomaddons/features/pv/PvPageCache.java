package com.phantomaddons.features.pv;

import com.google.gson.JsonElement;
import net.minecraft.util.Util;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.Supplier;

final class PvPageCache {

    private PvPageCache() {}

    private static final long ICON_RETRY_MS = 400;

    private record Entry(Object[] deps, Object value, long expires) {}

    private static final Map<PvProfileView, Map<String, Entry>> CACHE = Collections.synchronizedMap(new WeakHashMap<>());

    @SuppressWarnings("unchecked")
    static <T> T get(PvProfileView view, String key, Supplier<T> build, Object... deps) {
        Map<String, Entry> perView = CACHE.computeIfAbsent(view, k -> new HashMap<>());
        long now = Util.getMillis();
        synchronized (perView) {
            Entry e = perView.get(key);
            if (e != null && same(e.deps, deps) && (e.expires == 0 || now < e.expires)) return (T) e.value;
        }
        int missesBefore = PvScreen.iconMisses();
        T value = build.get();
        boolean iconsPending = PvScreen.iconMisses() != missesBefore;
        synchronized (perView) {
            perView.put(key, new Entry(deps, value, iconsPending ? now + ICON_RETRY_MS : 0));
        }
        return value;
    }

    private static boolean same(Object[] a, Object[] b) {
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i] == b[i]) continue;
            if (a[i] instanceof JsonElement || b[i] instanceof JsonElement || !Objects.equals(a[i], b[i])) return false;
        }
        return true;
    }
}
