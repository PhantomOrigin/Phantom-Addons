package com.phantomaddons.features.misckuudra.profittracker;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;

import java.io.*;
import java.lang.reflect.Type;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class ProfitStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Path dataPath() {
        return com.phantomaddons.utils.SkyBlockProfile.dataFile("phantomaddons_profit.json", "profit.json");
    }

    public record Stats(
        long itemsValue, long attributeValue, long essenceValue,
        long keyCost, long kismetCost, long wheelCost,
        int  runs,
        int    timedRuns,
        double totalTimeSeconds
    ) {
        public long totalGains()    { return itemsValue + attributeValue + essenceValue; }
        public long totalExpenses() { return keyCost + kismetCost + wheelCost; }
        public long profit()        { return totalGains() - totalExpenses(); }
        public long profitPerRun()  { return runs > 0 ? profit() / runs : 0; }

        public double avgRunTimeSeconds() {
            return timedRuns > 0 ? totalTimeSeconds / timedRuns : -1;
        }

        public double runsPerHour() {
            double avg = avgRunTimeSeconds();
            return avg > 0 ? 3_600.0 / (avg + 6.0) : 0;
        }

        public long profitPerHour() {
            return (long) (profitPerRun() * runsPerHour());
        }
    }

    private static final List<ProfitRun> session = new ArrayList<>();
    private static final List<ProfitRun> allTime = new ArrayList<>();

    private static final java.util.Map<Integer, List<Double>> sessionRunTimes = new java.util.HashMap<>();

    /** Totals taken from another mod, which has no list of runs to give. They only count towards all time. */
    public static final class Imported {
        public int runs;
        public long itemsValue, essenceValue, keyCost, kismetCost;
        public int timedRuns;
        public double timeSeconds;

        public long profit() { return itemsValue + essenceValue - keyCost - kismetCost; }
    }

    private static Imported imported;

    /** Whether another mod's totals are in the all-time total already. */
    public static boolean hasImported() { return imported != null; }

    /** Adds these to the all-time total, after copying the saved file aside. */
    public static java.nio.file.Path addImported(Imported totals) throws IOException {
        save();
        Path file = dataPath();
        java.nio.file.Path copy = file.resolveSibling(
                "phantomaddons_profit.before-import-" + System.currentTimeMillis() + ".json");
        java.nio.file.Files.copy(file, copy);
        imported = totals;
        save();
        return copy;
    }

    // ── View toggle ──────────────────────────────────────────────────────────────
    public static boolean isShowingSession()        { return !PhantomConfig.isProfitShowingAllTime(); }
    public static void    toggleView()              { setShowSession(!isShowingSession()); }
    public static void    setShowSession(boolean v) { PhantomConfig.setProfitShowingAllTime(!v); }

    // ── Last-committed run metadata ───────────────────────────────────────────────
    private static int lastCommittedTier = 0;

    public static void setLastCommittedTier(int tier) { lastCommittedTier = tier; }
    public static int  getLastCommittedTier()         { return lastCommittedTier; }

    public static void updateLastRunKismetCost(long additionalCost) {
        if (allTime.isEmpty()) return;
        ProfitRun last = allTime.get(allTime.size() - 1);
        last.kismetCost += additionalCost;
        if (last.prices != null) last.prices.values().forEach(v -> v.kismetCost += additionalCost);
        save();
    }

    public static void addRun(ProfitRun run) {
        session.add(run);
        allTime.add(run);
        save();
    }

    public static void resetSession() {
        session.clear();
        sessionRunTimes.clear();
        save();
    }

    public static void resetAllTime() {
        allTime.clear();
        imported = null;
        session.clear();
        sessionRunTimes.clear();
        save();
    }

    // ── Run-time averages (for !avg session) ──────────────────────────────────────

    public static void recordSessionRunTime(int tier, double seconds) {
        if (tier < 1 || tier > 5) return;
        sessionRunTimes.computeIfAbsent(tier, k -> new ArrayList<>()).add(seconds);
        save();
    }

    public static int getSessionHighestTier() {
        int best = -1;
        for (var entry : sessionRunTimes.entrySet()) {
            if (!entry.getValue().isEmpty() && entry.getKey() > best) best = entry.getKey();
        }
        return best;
    }

    public static double getSessionRunTimeAverage(int tier) {
        List<Double> times = sessionRunTimes.get(tier);
        if (times == null || times.isEmpty()) return -1;
        return times.stream().mapToDouble(Double::doubleValue).average().orElse(-1);
    }

    public static int getSessionRunTimeCount(int tier) {
        List<Double> times = sessionRunTimes.get(tier);
        return times == null ? 0 : times.size();
    }

    public static Stats getActiveStats() { return isShowingSession() ? getSessionStats() : getAllTimeStats(); }

    public static Stats getSessionStats() {
        int count = 0;
        double sum = 0;
        for (List<Double> times : sessionRunTimes.values()) {
            for (double t : times) { sum += t; count++; }
        }
        return compute(session, count, sum);
    }

    public static Stats getAllTimeStats() {
        int count = PhantomConfig.getTotalTimedRuns();
        Stats own = compute(allTime, count, PhantomConfig.getTotalTimedSeconds());
        if (imported == null) return own;
        return new Stats(own.itemsValue() + imported.itemsValue, own.attributeValue(),
                own.essenceValue() + imported.essenceValue, own.keyCost() + imported.keyCost,
                own.kismetCost() + imported.kismetCost, own.wheelCost(), own.runs() + imported.runs,
                own.timedRuns() + imported.timedRuns, own.totalTimeSeconds() + imported.timeSeconds);
    }

    private static Stats compute(List<ProfitRun> runs, int timedRuns, double timeSeconds) {
        long items = 0, attr = 0, ess = 0, keys = 0, kismets = 0, wheels = 0;
        PhantomConfig.PriceMode mode = PhantomConfig.getKuudraPriceMode();
        for (ProfitRun run : runs) {
            ProfitRun.Values r = run.at(mode);
            items   += r.itemsValue;
            attr    += r.attributeValue;
            ess     += r.essenceValue;
            keys    += r.keyCost;
            kismets += r.kismetCost;
            wheels  += r.wheelCost;
        }
        return new Stats(items, attr, ess, keys, kismets, wheels, runs.size(), timedRuns, timeSeconds);
    }

    // ── Persistence ───────────────────────────────────────────────────────────────

    private static final Type RUN_LIST_TYPE = new TypeToken<List<ProfitRun>>(){}.getType();

    /** Reads the current SkyBlock profile's totals, in place of any held. */
    public static void load() {
        session.clear();
        allTime.clear();
        sessionRunTimes.clear();
        imported = null;
        lastCommittedTier = 0;
        try {
            Saved saved = read(dataPath());
            session.addAll(saved.session);
            allTime.addAll(saved.allTime);
            sessionRunTimes.putAll(saved.runTimes);
            imported = saved.imported;
            lastCommittedTier = saved.lastTier;
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("[ProfitTracker] Failed to load profit data", e);
        }
    }

    /** What a tracker file holds. */
    private static final class Saved {
        final List<ProfitRun> session = new ArrayList<>(), allTime = new ArrayList<>();
        final java.util.Map<Integer, List<Double>> runTimes = new java.util.HashMap<>();
        Imported imported;
        int lastTier;
    }

    private static Saved read(Path file) throws IOException {
        Saved saved = new Saved();
        if (!java.nio.file.Files.exists(file)) return saved;
        try (Reader r = new FileReader(file.toFile())) {
            JsonElement root = JsonParser.parseReader(r);
            if (root.isJsonObject()) {
                JsonObject obj = root.getAsJsonObject();
                if (obj.has("allTime")) {
                    List<ProfitRun> at = GSON.fromJson(obj.get("allTime"), RUN_LIST_TYPE);
                    if (at != null) saved.allTime.addAll(at);
                }
                if (obj.has("session")) {
                    List<ProfitRun> s = GSON.fromJson(obj.get("session"), RUN_LIST_TYPE);
                    if (s != null) saved.session.addAll(s);
                }
                if (obj.has("imported")) saved.imported = GSON.fromJson(obj.get("imported"), Imported.class);
                if (obj.has("lastTier")) saved.lastTier = obj.get("lastTier").getAsInt();
                if (obj.has("sessionRunTimes")) {
                    Type mapType = new TypeToken<java.util.Map<Integer, List<Double>>>(){}.getType();
                    java.util.Map<Integer, List<Double>> m = GSON.fromJson(obj.get("sessionRunTimes"), mapType);
                    if (m != null) saved.runTimes.putAll(m);
                }
            } else if (root.isJsonArray()) {
                List<ProfitRun> at = GSON.fromJson(root, RUN_LIST_TYPE);
                if (at != null) saved.allTime.addAll(at);
            }
        } catch (RuntimeException e) {
            throw new IOException("Unreadable tracker file " + file, e);
        }
        return saved;
    }

    // ── Stats from before they were kept per profile ──────────────────────────────

    private static Path earlierPath() {
        return com.phantomaddons.utils.PhantomPaths.resolve("phantomaddons_profit.json");
    }

    public static boolean hasEarlier() throws IOException {
        Saved e = read(earlierPath());
        return !e.allTime.isEmpty() || !e.session.isEmpty() || !e.runTimes.isEmpty() || e.imported != null;
    }

    /** Adds the earlier stats to what the current profile has tracked. Their file is left as it is. */
    public static void addEarlier() throws IOException {
        Saved e = read(earlierPath());
        // Whatever is here already isn't added again, however this profile came by it.
        boolean held = e.allTime.removeIf(run -> hasRun(allTime, run));
        held |= e.session.removeIf(run -> hasRun(session, run));
        allTime.addAll(0, e.allTime);
        session.addAll(0, e.session);
        if (!held) e.runTimes.forEach((tier, times) ->
                sessionRunTimes.computeIfAbsent(tier, k -> new ArrayList<>()).addAll(times));
        if (e.imported != null && imported == null) imported = e.imported;
        if (lastCommittedTier == 0) lastCommittedTier = e.lastTier;
        save();
    }

    /** Takes the earlier stats back off, keeping what was tracked besides them. */
    public static void removeEarlier() throws IOException {
        Saved e = read(earlierPath());
        e.allTime.forEach(run -> removeRun(allTime, run));
        e.session.forEach(run -> removeRun(session, run));
        e.runTimes.forEach((tier, times) -> {
            List<Double> mine = sessionRunTimes.get(tier);
            if (mine == null) return;
            times.forEach(mine::remove);
            if (mine.isEmpty()) sessionRunTimes.remove(tier);
        });
        if (e.imported != null && imported != null) {
            imported = combine(imported, e.imported, -1);
            if (imported.runs <= 0 && imported.itemsValue <= 0 && imported.essenceValue <= 0) imported = null;
        }
        save();
    }

    private static boolean hasRun(List<ProfitRun> in, ProfitRun run) {
        return in.stream().anyMatch(other -> other.timestamp == run.timestamp && other.tier == run.tier);
    }

    private static void removeRun(List<ProfitRun> from, ProfitRun run) {
        for (int i = 0; i < from.size(); i++) {
            if (from.get(i).timestamp == run.timestamp && from.get(i).tier == run.tier) {
                from.remove(i);
                return;
            }
        }
    }

    private static Imported combine(Imported a, Imported b, int sign) {
        Imported out = new Imported();
        if (a != null) {
            out.runs = a.runs;
            out.itemsValue = a.itemsValue;
            out.essenceValue = a.essenceValue;
            out.keyCost = a.keyCost;
            out.kismetCost = a.kismetCost;
            out.timedRuns = a.timedRuns;
            out.timeSeconds = a.timeSeconds;
        }
        out.runs += sign * b.runs;
        out.itemsValue += sign * b.itemsValue;
        out.essenceValue += sign * b.essenceValue;
        out.keyCost += sign * b.keyCost;
        out.kismetCost += sign * b.kismetCost;
        out.timedRuns += sign * b.timedRuns;
        out.timeSeconds += sign * b.timeSeconds;
        return out;
    }

    public static void save() {
        try (Writer w = new FileWriter(dataPath().toFile())) {
            JsonObject obj = new JsonObject();
            obj.add("session", GSON.toJsonTree(session, RUN_LIST_TYPE));
            obj.add("allTime", GSON.toJsonTree(allTime, RUN_LIST_TYPE));
            if (imported != null) obj.add("imported", GSON.toJsonTree(imported));
            obj.addProperty("lastTier", lastCommittedTier);
            obj.add("sessionRunTimes", GSON.toJsonTree(sessionRunTimes));
            GSON.toJson(obj, w);
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("[ProfitTracker] Failed to save profit data", e);
        }
    }

    private ProfitStore() {}
}
