package com.phantomaddons.features.slayers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.phantomaddons.PhantomAddons;
import com.phantomaddons.utils.PhantomPaths;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SlayerPbs {

    private static final String[] TIERS = {"I", "II", "III", "IV", "V"};
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    record Kill(long millis, long previous) {
        boolean beaten() { return previous > 0 && millis < previous; }
    }

    private static Map<String, Long> bests;

    private SlayerPbs() {}

    private static Path path() { return PhantomPaths.resolve("phantomaddons_slayer_pbs.json"); }

    private static String key(SlayerType type, String tier) { return type.key() + ":" + tier; }

    private static Map<String, Long> bests() {
        if (bests != null) return bests;
        bests = new HashMap<>();
        Path file = path();
        if (!Files.exists(file)) return bests;
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Map<String, Long> read = GSON.fromJson(r, new TypeToken<Map<String, Long>>() {}.getType());
            if (read != null) bests.putAll(read);
            bests.values().removeIf(v -> v == null || v <= 0);
        } catch (Exception e) {
            PhantomAddons.LOGGER.error("[SlayerPbs] Failed to load {}", file, e);
        }
        return bests;
    }

    private static void save() {
        try (Writer w = Files.newBufferedWriter(path(), StandardCharsets.UTF_8)) {
            GSON.toJson(bests(), w);
        } catch (Exception e) {
            PhantomAddons.LOGGER.error("[SlayerPbs] Failed to save", e);
        }
    }

    static Kill submit(SlayerType type, String tier, long millis) {
        long previous = best(type, tier);
        if (millis > 0 && (previous <= 0 || millis < previous)) {
            bests().put(key(type, tier), millis);
            save();
        }
        return new Kill(millis, previous);
    }

    static long best(SlayerType type, String tier) {
        return bests().getOrDefault(key(type, tier), 0L);
    }

    static String time(long millis) {
        return String.format(Locale.ROOT, "%.3fs", millis / 1000.0);
    }

    public static List<String> lines() {
        List<String> out = new ArrayList<>();
        for (SlayerType type : SlayerType.values()) {
            for (String tier : TIERS) {
                long best = best(type, tier);
                if (best > 0) out.add("§a" + type.displayName + " " + tier + "§7: §e" + time(best));
            }
        }
        return out;
    }

    public static void reset() {
        bests().clear();
        save();
    }
}
