package com.phantomaddons.features.pv;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.utils.PhantomApi;
import com.phantomaddons.utils.PhantomPaths;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

public final class PvFetcher {


    static final long CACHE_TTL_MS = 10 * 60 * 1000L;
    private static final long CACHE_PURGE_MS = 24 * 60 * 60 * 1000L;
    private static final long CARD_TTL_MS = 60 * 60 * 1000L;

    private record Cached(long savedAt, JsonObject body) {
        boolean fresh() { return System.currentTimeMillis() - savedAt < CACHE_TTL_MS; }
    }

    private static final Map<String, Cached> PROFILES = new ConcurrentHashMap<>(); // uuid (no dashes) → response
    private static final Map<String, Cached> GARDENS = new ConcurrentHashMap<>();  // profile id → garden
    private static final Map<String, Cached> MUSEUMS = new ConcurrentHashMap<>();  // profile id:uuid → museum
    private static final Map<String, String> NAMES = new ConcurrentHashMap<>();    // lowercase name → uuid

    private static final int MEMORY_PLAYERS = 5;
    private static final Map<String, PvData> LOADED = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<>(8, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, PvData> e) { return size() > MEMORY_PLAYERS; }
            });

    public record Recent(String name, UUID uuid, long viewedAt) {}
    private static final List<Recent> RECENT = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static volatile boolean recentLoaded;
    private static volatile boolean diskLoaded;

    private PvFetcher() {}

    public static Path testFile() {
        return PhantomPaths.resolve("pv_test.json");
    }

    private static Path cacheDir() {
        return PhantomPaths.resolve("pv_cache").resolve("profiles");
    }

    private static Path cardDir() {
        return PhantomPaths.resolve("pv_cache").resolve("cards");
    }

    public static CompletableFuture<PvData> fetch(String name, UUID uuid) {
        String known = uuid != null ? uuid.toString().replace("-", "")
                : name != null ? NAMES.get(name.toLowerCase(Locale.ROOT)) : null;
        if (known != null && !Files.exists(testFile())) {
            PvData mem = LOADED.get(known);
            Cached c = PROFILES.get(known);
            if (mem != null && c != null && c.fresh() && mem.fetchedAt == c.savedAt()) return CompletableFuture.completedFuture(mem);
        }
        Path test = testFile();
        if (Files.exists(test)) {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    JsonObject root = JsonParser.parseString(Files.readString(test)).getAsJsonObject();
                    return PvData.fromHypixel(root, name, uuid);
                } catch (IOException | RuntimeException e) {
                    throw new RuntimeException("pv_test.json: " + e.getMessage(), e);
                }
            }, PvItems.LOADER);
        }
        return CompletableFuture.supplyAsync(() -> {
            loadDiskIndex();
            String key = uuid != null ? uuid.toString().replace("-", "")
                    : name != null ? NAMES.get(name.toLowerCase(Locale.ROOT)) : null;
            if (key != null) {
                Cached c = cachedProfile(key);
                if (c != null && c.fresh()) {
                    PvData mem = LOADED.get(key);
                    if (mem != null && mem.fetchedAt == c.savedAt()) return mem;
                    return remember(key, withTime(PvData.parse(c.body()), c.savedAt()));
                }
            }
            String query = uuid != null
                    ? "uuid=" + uuid.toString().replace("-", "")
                    : "name=" + URLEncoder.encode(name, StandardCharsets.UTF_8);
            String nameParam = uuid != null && name != null
                    ? "&name=" + URLEncoder.encode(name, StandardCharsets.UTF_8) : "";
            try {
                JsonObject body = PhantomApi.authed(base -> get(base + "/pv?" + query + nameParam));
                body.remove("cached");
                boolean needsName = PvJson.str(body, "", "name").replace("-", "")
                        .equalsIgnoreCase(PvJson.str(body, "", "uuid").replace("-", ""));
                if (needsName) useCurrentName(body);
                long now = System.currentTimeMillis();
                PvData data = withTime(PvData.parse(body), now);
                String id = data.uuid.toString().replace("-", "");
                remember(id, data);
                PROFILES.put(id, new Cached(now, body));
                NAMES.put(data.name.toLowerCase(Locale.ROOT), id);
                save(id, now, body);
                if (!needsName) refreshName(data, id, now, body);
                return data;
            } catch (IOException e) {
                Cached stale = key != null ? cachedProfile(key) : null;
                if (stale != null) {
                    PvData mem = LOADED.get(key);
                    if (mem != null && mem.fetchedAt == stale.savedAt()) return mem;
                    return remember(key, withTime(PvData.parse(stale.body()), stale.savedAt()));
                }
                throw new RuntimeException(e.getMessage(), e);
            }
        }, PvItems.LOADER);
    }

    private static void useCurrentName(JsonObject body) {
        try {
            if (!body.has("uuid")) return;
            String current = PvNames.currentName(body.get("uuid").getAsString().replace("-", ""));
            if (current != null && !current.isBlank()) body.addProperty("name", current);
        } catch (RuntimeException ignored) {
        }
    }

    private static void refreshName(PvData data, String id, long savedAt, JsonObject body) {
        CompletableFuture.supplyAsync(() -> PvNames.currentName(id), PvItems.LOADER).thenAccept(current -> {
            if (current == null || current.isBlank() || current.equals(data.name)) return;
            JsonObject renamed = new JsonObject();
            for (var e : body.entrySet()) renamed.add(e.getKey(), e.getValue());
            renamed.addProperty("name", current);
            data.name = current;
            NAMES.put(current.toLowerCase(Locale.ROOT), id);
            Cached cached = PROFILES.get(id);
            if (cached != null && cached.savedAt() == savedAt) {
                PROFILES.put(id, new Cached(savedAt, renamed));
                save(id, savedAt, renamed);
            }
            renameRecent(data.uuid, current);
        });
    }

    private static final Map<String, Cached> CARD_PROFILES = new ConcurrentHashMap<>();

    public static CompletableFuture<PvData> fetchCard(String name, UUID uuid, CompletableFuture<JsonObject> kick) {
        if (Files.exists(testFile())) {
            if (kick != null) kick.complete(null);
            return fetch(name, uuid);
        }
        CompletableFuture<PvData> card = CompletableFuture.supplyAsync(() -> {
            loadDiskIndex();
            String key = uuid != null ? uuid.toString().replace("-", "")
                    : name != null ? NAMES.get(name.toLowerCase(Locale.ROOT)) : null;
            if (key != null) {
                Cached full = cachedProfile(key);
                if (full != null && full.fresh()) {
                    PvData mem = LOADED.get(key);
                    if (mem != null && mem.fetchedAt == full.savedAt()) return mem;
                    return remember(key, withTime(PvData.parse(full.body()), full.savedAt()));
                }
                Cached held = cachedCard(key);
                // A profile viewed since the card was saved is newer, so the card uses that instead.
                if (held != null && full != null && full.savedAt() > held.savedAt()) held = full;
                if (held != null) {
                    // Older stats than this are fetched again rather than used to kick someone.
                    if (held.fresh()) offerKick(kick, held.body());
                    return withTime(PvData.parse(held.body()), held.savedAt());
                }
            }
            String query = uuid != null
                    ? "uuid=" + uuid.toString().replace("-", "")
                    : "name=" + URLEncoder.encode(name, StandardCharsets.UTF_8);
            String nameParam = uuid != null && name != null
                    ? "&name=" + URLEncoder.encode(name, StandardCharsets.UTF_8) : "";
            try {
                String kickParam = kick != null ? "&kick=1" : "";
                JsonObject body = PhantomApi.authed(base -> get(base + "/pv/card?" + query + nameParam + kickParam));
                body.remove("cached");
                if (PvJson.str(body, "", "name").replace("-", "")
                        .equalsIgnoreCase(PvJson.str(body, "", "uuid").replace("-", ""))) useCurrentName(body);
                long now = System.currentTimeMillis();
                PvData data = withTime(PvData.parse(body), now);
                String id = data.uuid.toString().replace("-", "");
                CARD_PROFILES.put(id, new Cached(now, body));
                NAMES.put(data.name.toLowerCase(Locale.ROOT), id);
                purgeCards();
                write(cardDir(), id, now, body);
                offerKick(kick, body);
                return data;
            } catch (IOException e) {
                if (e.getMessage() != null && e.getMessage().startsWith("HTTP 404")) return null;
                throw new RuntimeException(e.getMessage(), e);
            }
        }, PvItems.LOADER);
        if (kick != null) card.whenComplete((data, err) -> kick.complete(null));
        return card.thenCompose(data -> data != null ? CompletableFuture.completedFuture(data) : fetch(name, uuid));
    }

    private static void offerKick(CompletableFuture<JsonObject> kick, JsonObject body) {
        if (kick != null && body.has("kick") && body.get("kick").isJsonObject()) kick.complete(body.getAsJsonObject("kick"));
    }

    public static CompletableFuture<PvData> peek(String name, UUID uuid) {
        if (Files.exists(testFile())) return CompletableFuture.completedFuture(null);
        String known = uuid != null ? uuid.toString().replace("-", "")
                : name != null ? NAMES.get(name.toLowerCase(Locale.ROOT)) : null;
        if (known != null) {
            PvData mem = LOADED.get(known);
            if (mem != null) return CompletableFuture.completedFuture(mem);
        }
        return CompletableFuture.supplyAsync(() -> {
            loadDiskIndex();
            String key = uuid != null ? uuid.toString().replace("-", "")
                    : name != null ? NAMES.get(name.toLowerCase(Locale.ROOT)) : null;
            if (key == null) return null;
            PvData mem = LOADED.get(key);
            if (mem != null) return mem;
            Cached c = cachedProfile(key);
            return c != null ? remember(key, withTime(PvData.parse(c.body()), c.savedAt())) : null;
        }, PvItems.LOADER);
    }

    private static PvData remember(String uuid, PvData d) {
        return LOADED.merge(uuid, d, (old, nw) -> nw.fetchedAt >= old.fetchedAt ? nw : old);
    }

    // ── Recently viewed ───────────────────────────────────────────────────────

    private static Path recentFile() {
        return PhantomPaths.resolve("pv_cache").resolve("recent.json");
    }

    public static List<Recent> recent() {
        loadRecent();
        return List.copyOf(RECENT);
    }

    public static void noteViewed(PvData d) {
        if (d == null || d.testData) return;
        loadRecent();
        RECENT.removeIf(r -> r.uuid().equals(d.uuid));
        RECENT.add(0, new Recent(d.name, d.uuid, System.currentTimeMillis()));
        while (RECENT.size() > MEMORY_PLAYERS) RECENT.remove(RECENT.size() - 1);
        saveRecent();
    }

    private static void renameRecent(UUID uuid, String name) {
        loadRecent();
        for (int i = 0; i < RECENT.size(); i++) {
            Recent r = RECENT.get(i);
            if (!r.uuid().equals(uuid)) continue;
            RECENT.set(i, new Recent(name, uuid, r.viewedAt()));
            saveRecent();
            return;
        }
    }

    private static void saveRecent() {
        com.google.gson.JsonArray arr = new com.google.gson.JsonArray();
        for (Recent r : RECENT) {
            JsonObject o = new JsonObject();
            o.addProperty("name", r.name());
            o.addProperty("uuid", r.uuid().toString());
            o.addProperty("viewedAt", r.viewedAt());
            arr.add(o);
        }
        CompletableFuture.runAsync(() -> {
            try {
                Files.createDirectories(recentFile().getParent());
                Files.writeString(recentFile(), arr.toString());
            } catch (IOException ignored) {}
        }, PvItems.LOADER);
    }

    private static synchronized void loadRecent() {
        if (recentLoaded) return;
        recentLoaded = true;
        try {
            if (!Files.exists(recentFile())) return;
            for (var e : JsonParser.parseString(Files.readString(recentFile())).getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                RECENT.add(new Recent(o.get("name").getAsString(), UUID.fromString(o.get("uuid").getAsString()),
                        o.get("viewedAt").getAsLong()));
            }
        } catch (IOException | RuntimeException ignored) {}
    }

    private static PvData withTime(PvData d, long savedAt) {
        d.fetchedAt = savedAt;
        return d;
    }

    public static CompletableFuture<JsonObject> fetchGarden(String profileId) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                if (Files.exists(testFile())) {
                    Path test = PhantomPaths.resolve("pv_test_garden.json");
                    if (!Files.exists(test)) throw new IOException("save a garden response as pv_test_garden.json to test this");
                    JsonObject root = JsonParser.parseString(Files.readString(test)).getAsJsonObject();
                    return root.has("garden") ? root.getAsJsonObject("garden") : root;
                }
                Cached c = GARDENS.get(profileId);
                if (c != null && c.fresh()) return c.body();
                JsonObject root = PhantomApi.authed(base ->
                        get(base + "/pv/garden?profile=" + URLEncoder.encode(profileId, StandardCharsets.UTF_8)));
                JsonObject garden = root.has("garden") ? root.getAsJsonObject("garden") : root;
                GARDENS.put(profileId, new Cached(System.currentTimeMillis(), garden));
                return garden;
            } catch (IOException e) {
                Cached stale = GARDENS.get(profileId);
                if (stale != null) return stale.body();
                throw new RuntimeException(e.getMessage(), e);
            }
        }, PvItems.LOADER);
    }

    private static final long STATUS_TTL_MS = 60_000L;
    private static final Map<String, Cached> STATUSES = new ConcurrentHashMap<>();

    public static CompletableFuture<JsonObject> fetchStatus(UUID uuid) {
        String member = uuid.toString().replace("-", "");
        return CompletableFuture.supplyAsync(() -> {
            try {
                if (Files.exists(testFile())) {
                    JsonObject o = new JsonObject();
                    o.addProperty("online", true);
                    o.addProperty("gameType", "SKYBLOCK");
                    o.addProperty("mode", "garden");
                    return o;
                }
                Cached c = STATUSES.get(member);
                if (c != null && System.currentTimeMillis() - c.savedAt() < STATUS_TTL_MS) return c.body();
                JsonObject status = PhantomApi.authed(base -> get(base + "/pv/status?uuid=" + member));
                STATUSES.put(member, new Cached(System.currentTimeMillis(), status));
                return status;
            } catch (IOException e) {
                Cached stale = STATUSES.get(member);
                if (stale != null) return stale.body();
                throw new RuntimeException(e.getMessage(), e);
            }
        }, PvItems.LOADER);
    }

    public static CompletableFuture<JsonObject> fetchMuseum(String profileId, UUID uuid) {
        String member = uuid.toString().replace("-", "");
        String key = profileId + ":" + member;
        return CompletableFuture.supplyAsync(() -> {
            try {
                if (Files.exists(testFile())) {
                    Path test = PhantomPaths.resolve("pv_test_museum.json");
                    if (!Files.exists(test)) throw new IOException("save a museum response as pv_test_museum.json to test this");
                    JsonObject root = JsonParser.parseString(Files.readString(test)).getAsJsonObject();
                    JsonObject members = PvJson.obj(root, "members");
                    if (members == null) return root.has("museum") ? root.getAsJsonObject("museum") : root;
                    if (members.has(member)) return members.getAsJsonObject(member);
                    return members.entrySet().iterator().next().getValue().getAsJsonObject();
                }
                Cached c = MUSEUMS.get(key);
                if (c != null && c.fresh()) return c.body();
                JsonObject root = PhantomApi.authed(base ->
                        get(base + "/pv/museum?profile=" + URLEncoder.encode(profileId, StandardCharsets.UTF_8) + "&uuid=" + member));
                JsonObject museum = root.has("museum") ? root.getAsJsonObject("museum") : root;
                MUSEUMS.put(key, new Cached(System.currentTimeMillis(), museum));
                return museum;
            } catch (IOException e) {
                Cached stale = MUSEUMS.get(key);
                if (stale != null) return stale.body();
                throw new RuntimeException(e.getMessage(), e);
            }
        }, PvItems.LOADER);
    }

    // ── Disk cache ────────────────────────────────────────────────────────────

    private static Cached cachedProfile(String uuid) {
        Cached c = PROFILES.get(uuid);
        if (c != null) return c;
        c = read(cacheDir().resolve(uuid + ".json"));
        if (c != null) PROFILES.put(uuid, c);
        return c;
    }

    private static Cached cachedCard(String uuid) {
        Cached c = CARD_PROFILES.get(uuid);
        if (c == null) c = read(cardDir().resolve(uuid + ".json"));
        if (c == null || System.currentTimeMillis() - c.savedAt() >= CARD_TTL_MS) return null;
        CARD_PROFILES.put(uuid, c);
        return c;
    }

    private static Cached read(Path file) {
        try {
            if (!Files.exists(file)) return null;
            JsonObject wrapper = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            return new Cached(wrapper.get("savedAt").getAsLong(), wrapper.getAsJsonObject("data"));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void save(String uuid, long savedAt, JsonObject body) {
        write(cacheDir(), uuid, savedAt, body);
    }

    private static void write(Path dir, String uuid, long savedAt, JsonObject body) {
        try {
            Files.createDirectories(dir);
            JsonObject wrapper = new JsonObject();
            wrapper.addProperty("savedAt", savedAt);
            wrapper.add("data", body);
            Files.writeString(dir.resolve(uuid + ".json"), wrapper.toString());
        } catch (IOException ignored) {}
    }

    private static synchronized void loadDiskIndex() {
        if (diskLoaded) return;
        diskLoaded = true;
        purge(cacheDir(), CACHE_PURGE_MS);
        purgeCards();
        indexNames(cacheDir());
        indexNames(cardDir());
    }

    static void purgeCards() {
        CARD_PROFILES.values().removeIf(c -> System.currentTimeMillis() - c.savedAt() >= CARD_TTL_MS);
        purge(cardDir(), CARD_TTL_MS);
    }

    private static void purge(Path dir, long maxAge) {
        if (!Files.isDirectory(dir)) return;
        long now = System.currentTimeMillis();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : (Iterable<Path>) files::iterator) {
                try {
                    if (now - Files.getLastModifiedTime(f).toMillis() >= maxAge) Files.deleteIfExists(f);
                } catch (IOException ignored) {}
            }
        } catch (IOException ignored) {}
    }

    private static void indexNames(Path dir) {
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : (Iterable<Path>) files::iterator) {
                try {
                    JsonObject wrapper = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                    JsonObject data = wrapper.getAsJsonObject("data");
                    String id = data.get("uuid").getAsString().replace("-", "");
                    NAMES.put(data.get("name").getAsString().toLowerCase(Locale.ROOT), id);
                } catch (IOException | RuntimeException ignored) {}
            }
        } catch (IOException ignored) {}
    }

    // ── HTTP ──────────────────────────────────────────────────────────────────

    private static JsonObject get(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "PhantomAddons-ProfileViewer");
        conn.setRequestProperty("Accept-Encoding", "gzip");
        PhantomApi.authorize(conn);
        conn.setConnectTimeout(8_000);
        conn.setReadTimeout(30_000);
        int code = conn.getResponseCode();
        InputStream raw = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (raw == null) throw new IOException("HTTP " + code);
        String body;
        try (InputStream is = "gzip".equalsIgnoreCase(conn.getContentEncoding()) ? new GZIPInputStream(raw) : raw) {
            body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
        JsonObject json;
        try {
            json = JsonParser.parseString(body).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException("HTTP " + code + ": unreadable response");
        }
        if (json.has("error") || code >= 400) {
            throw new PhantomApi.HttpException(code,
                    json.has("error") ? json.get("error").getAsString() : "HTTP " + code,
                    json.has("code") ? json.get("code").getAsString() : null);
        }
        return json;
    }
}
