package com.phantomaddons.features.slayers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.phantomaddons.PhantomAddons;
import com.phantomaddons.utils.PhantomPaths;
import com.phantomaddons.utils.SkyBlockProfile;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

final class SlayerProfitStore {

    static final class Tally {
        Map<String, Long> drops = new LinkedHashMap<>();
        long coins;
        long spawnCost;
        int bosses;
        long activeTicks;
        int timedKills;
        long killMillis;
        long killTicks;    // the same fights by the server's ticks, which leaves lag out
        Tally beforeTimer;   // what was imported with no time to go with it, which per hour rates leave out
        Set<String> importedProfiles;   // SkyHanni profiles already added, so none is added twice
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Tally EMPTY = new Tally();

    private static final Map<String, Map<String, Tally>> sessions = new HashMap<>(); // by SkyBlock profile
    private static Map<String, Tally> allTime;
    private static boolean dirty;

    private SlayerProfitStore() {}

    private static Path path() { return SkyBlockProfile.dataFile("phantomaddons_slayer_profit.json", "slayer_profit.json"); }

    private static Map<String, Tally> session() {
        return sessions.computeIfAbsent(SkyBlockProfile.key(), k -> new HashMap<>());
    }

    static void leaveProfile() {
        save();
        allTime = null;
    }

    private static String key(SlayerType type, int tier) { return type.key() + ":" + tier; }

    private static Map<String, Tally> allTime() {
        if (allTime != null) return allTime;
        Path file = path();
        try {
            allTime = read(file);
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("[SlayerProfit] Failed to load {}", file, e);
            allTime = new HashMap<>();
        }
        return allTime;
    }

    private static Map<String, Tally> read(Path file) throws IOException {
        Map<String, Tally> out = new HashMap<>();
        if (!Files.exists(file)) return out;
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Map<String, Tally> read = GSON.fromJson(r, new TypeToken<Map<String, Tally>>() {}.getType());
            if (read != null) out.putAll(read);
        } catch (RuntimeException e) {
            throw new IOException("Unreadable tracker file " + file, e);
        }
        out.values().removeIf(t -> t == null);
        for (Tally t : out.values()) if (t.drops == null) t.drops = new LinkedHashMap<>();
        return out;
    }

    // ── Stats from before they were kept per profile ──────────────────────────

    private static Path earlierPath() { return PhantomPaths.resolve("phantomaddons_slayer_profit.json"); }

    static boolean hasEarlier() throws IOException { return !read(earlierPath()).isEmpty(); }

    static void addEarlier(int sign) throws IOException {
        read(earlierPath()).forEach((key, earlier) -> {
            Tally total = allTime().computeIfAbsent(key, k -> new Tally());
            // SkyHanni totals imported here already aren't added a second time.
            if (sign > 0 && earlier.beforeTimer != null && earlier.importedProfiles != null
                    && total.importedProfiles != null
                    && !java.util.Collections.disjoint(total.importedProfiles, earlier.importedProfiles)) {
                Tally imported = earlier.beforeTimer;
                earlier.beforeTimer = null;
                combine(earlier, imported, -1);
            }
            combine(total, earlier, sign);
        });
        dirty = true;
        save();
    }

    private static void combine(Tally to, Tally from, int sign) {
        if (from.drops != null) from.drops.forEach((drop, count) -> {
            long now = to.drops.getOrDefault(drop, 0L) + sign * count;
            if (now > 0) to.drops.put(drop, now);
            else to.drops.remove(drop);
        });
        to.coins = Math.max(0, to.coins + sign * from.coins);
        to.spawnCost = Math.max(0, to.spawnCost + sign * from.spawnCost);
        to.bosses = Math.max(0, to.bosses + sign * from.bosses);
        to.activeTicks = Math.max(0, to.activeTicks + sign * from.activeTicks);
        to.timedKills = Math.max(0, to.timedKills + sign * from.timedKills);
        to.killMillis = Math.max(0, to.killMillis + sign * from.killMillis);
        to.killTicks = Math.max(0, to.killTicks + sign * from.killTicks);
        if (from.beforeTimer != null) {
            if (to.beforeTimer == null) to.beforeTimer = new Tally();
            combine(to.beforeTimer, from.beforeTimer, sign);
        }
        if (from.importedProfiles != null) {
            if (to.importedProfiles == null) to.importedProfiles = new HashSet<>();
            if (sign > 0) to.importedProfiles.addAll(from.importedProfiles);
            else to.importedProfiles.removeAll(from.importedProfiles);
        }
    }

    static Tally get(SlayerType type, int tier, boolean wholeTime) {
        return (wholeTime ? allTime() : session()).getOrDefault(key(type, tier), EMPTY);
    }

    static void record(SlayerType type, int tier, Consumer<Tally> change) {
        String key = key(type, tier);
        change.accept(session().computeIfAbsent(key, k -> new Tally()));
        change.accept(allTime().computeIfAbsent(key, k -> new Tally()));
        dirty = true;
    }

    static void adjust(SlayerType type, int tier, String drop, long by) {
        record(type, tier, t -> {
            long now = Math.max(0, t.drops.getOrDefault(drop, 0L) + by);
            if (now == 0) t.drops.remove(drop);
            else t.drops.put(drop, now);
        });
    }

    static void adjustCoins(SlayerType type, int tier, long by) {
        record(type, tier, t -> t.coins = Math.max(0, t.coins + by));
    }

    static boolean hasAnyImport() {
        return allTime().values().stream()
                .anyMatch(total -> total.importedProfiles != null && !total.importedProfiles.isEmpty());
    }

    static boolean hasImported(SlayerType type, int tier, String profile) {
        Tally total = allTime().get(key(type, tier));
        return total != null && total.importedProfiles != null && total.importedProfiles.contains(profile);
    }

    static void addImported(SlayerType type, int tier, Tally imported, String profile) {
        Tally total = allTime().computeIfAbsent(key(type, tier), k -> new Tally());
        if (total.importedProfiles == null) total.importedProfiles = new HashSet<>();
        total.importedProfiles.add(profile);
        if (total.beforeTimer == null) total.beforeTimer = new Tally();
        for (Tally to : new Tally[] { total, total.beforeTimer }) {
            imported.drops.forEach((drop, count) -> to.drops.merge(drop, count, Long::sum));
            to.coins += imported.coins;
            to.spawnCost += imported.spawnCost;
            to.bosses += imported.bosses;
        }
        dirty = true;
    }

    static Path backup() throws IOException {
        save();
        Path file = path();
        if (!Files.exists(file)) return null;
        Path copy = file.resolveSibling("phantomaddons_slayer_profit.before-import-" + System.currentTimeMillis() + ".json");
        return Files.copy(file, copy);
    }

    static void reset(SlayerType type, int tier, boolean wholeTime) {
        (wholeTime ? allTime() : session()).remove(key(type, tier));
        if (wholeTime) {
            dirty = true;
            save();
        }
    }

    static void save() {
        if (!dirty || allTime == null) return;
        try (Writer w = Files.newBufferedWriter(path(), StandardCharsets.UTF_8)) {
            GSON.toJson(allTime, w);
            dirty = false;
        } catch (Exception e) {
            PhantomAddons.LOGGER.error("[SlayerProfit] Failed to save", e);
        }
    }
}
