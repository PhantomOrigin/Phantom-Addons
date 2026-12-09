package com.phantomaddons.features.mining.nucleus;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.phantomaddons.PhantomAddons;
import com.phantomaddons.features.mining.nucleus.NucleusRouteSolver.Pos;
import com.phantomaddons.features.mining.nucleus.NucleusRouteSolver.Stop;
import com.phantomaddons.utils.PhantomPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class NucleusRouteStore {

    public static final class Saved {
        public int id;
        public String name;
        public boolean enabled = true;
        public boolean lines;
        public String lobby;
        public long created;
        public int warps, turns;
        public int[][] stops;

        private transient List<Stop> cache;

        public List<Stop> stops() {
            List<Stop> out = cache;
            if (out == null) {
                out = new ArrayList<>();
                if (stops != null) for (int[] s : stops) out.add(new Stop(new Pos(s[0], s[1], s[2]), s[3] == 1));
                cache = out;
            }
            return out;
        }
    }

    private static final class Data {
        int nextId = 1;
        List<Saved> routes = new ArrayList<>();
    }

    private static final long LIFETIME_MS = 12L * 60 * 60 * 1000;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Data data;
    private static volatile List<Saved> snapshot = List.of();

    private NucleusRouteStore() {}

    private static Path file() { return PhantomPaths.resolve("nucleus_routes.json"); }

    private static synchronized Data data() {
        if (data == null) {
            data = new Data();
            Path f = file();
            if (Files.exists(f)) {
                try (Reader r = Files.newBufferedReader(f)) {
                    Data d = GSON.fromJson(r, Data.class);
                    if (d != null && d.routes != null) data = d;
                } catch (IOException | RuntimeException e) {
                    PhantomAddons.LOGGER.warn("[PhantomAddons] Could not read nucleus_routes.json", e);
                }
            }
            prune();
            snapshot = List.copyOf(data.routes);
        }
        return data;
    }

    private static void prune() {
        long now = System.currentTimeMillis();
        data.routes.removeIf(s -> s.lobby == null || now - s.created > LIFETIME_MS);
    }

    private static void save() {
        prune();
        snapshot = List.copyOf(data.routes);
        try (Writer w = Files.newBufferedWriter(file())) {
            GSON.toJson(data, w);
        } catch (IOException e) {
            PhantomAddons.LOGGER.warn("[PhantomAddons] Could not save nucleus_routes.json", e);
        }
    }

    public static synchronized Saved add(List<Stop> stops, int warps, int turns, String lobby) {
        Data d = data();
        Saved s = new Saved();
        s.lobby = lobby;
        s.created = System.currentTimeMillis();
        s.id = d.nextId++;
        s.name = "Route " + s.id;
        s.warps = warps;
        s.turns = turns;
        s.stops = new int[stops.size()][];
        for (int i = 0; i < stops.size(); i++) {
            Stop st = stops.get(i);
            s.stops[i] = new int[]{st.pos().x(), st.pos().y(), st.pos().z(), st.platform() ? 1 : 0};
        }
        d.routes.add(s);
        save();
        return s;
    }

    public static synchronized Saved toggle(int id) {
        for (Saved s : data().routes) if (s.id == id) { s.enabled = !s.enabled; save(); return s; }
        return null;
    }

    public static synchronized Saved toggleLines(int id) {
        for (Saved s : data().routes) if (s.id == id) { s.lines = !s.lines; save(); return s; }
        return null;
    }

    public static synchronized boolean delete(int id) {
        boolean removed = data().routes.removeIf(s -> s.id == id);
        if (removed) save();
        return removed;
    }

    public static synchronized void clear(String lobby) {
        data().routes.removeIf(s -> s.lobby.equals(lobby));
        save();
    }

    public static List<Saved> forLobby(String lobby) {
        if (data == null) data();
        List<Saved> out = new ArrayList<>();
        if (lobby == null) return out;
        long now = System.currentTimeMillis();
        for (Saved s : snapshot) if (lobby.equals(s.lobby) && now - s.created <= LIFETIME_MS) out.add(s);
        return out;
    }

    public static boolean anyEnabled(String lobby) {
        for (Saved s : forLobby(lobby)) if (s.enabled) return true;
        return false;
    }
}
