package com.phantomaddons.utils;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.phantomaddons.PhantomAddons;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MayorPerks {

    private static final String URL = "https://api.hypixel.net/v2/resources/skyblock/election";

    private static final long TERM_MS = 124L * 60 * 60 * 1000;
    private static final long FIRST_CLOSE_MS = 1_560_275_700_000L + 88L * 20 * 60 * 1000;
    private static final long RETRY_MS = 5L * 60 * 1000;

    private record Saved(long term, List<String> perks) {}

    private static final Gson GSON = new Gson();
    private static final AtomicBoolean fetching = new AtomicBoolean();

    private static volatile Saved saved;
    private static volatile long triedAt;
    private static boolean loaded;

    private MayorPerks() {}

    public static boolean ezpz() { return has("EZPZ"); }

    public static boolean has(String perk) {
        if (!loaded) load();
        long term = term(System.currentTimeMillis());
        Saved now = saved;
        if (now != null && now.term() == term) return now.perks().contains(perk);
        fetch(term);
        return false;
    }

    static long term(long millis) {
        return Math.floorDiv(millis - FIRST_CLOSE_MS, TERM_MS);
    }

    private static Path path() { return PhantomPaths.resolve("phantomaddons_mayor.json"); }

    private static synchronized void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (!Files.exists(path())) return;
            Saved read = GSON.fromJson(Files.readString(path(), StandardCharsets.UTF_8), Saved.class);
            if (read != null && read.perks() != null) saved = read;
        } catch (Exception e) {
            PhantomAddons.LOGGER.warn("[MayorPerks] Couldn't read the saved mayor: {}", e.getMessage());
        }
    }

    private static void fetch(long term) {
        if (System.currentTimeMillis() - triedAt < RETRY_MS || !fetching.compareAndSet(false, true)) return;
        triedAt = System.currentTimeMillis();
        HttpRequest request = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofSeconds(15))
                .header("User-Agent", "PhantomAddons").build();
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
        client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            try {
                if (error != null) throw error;
                if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
                read(response.body(), term);
            } catch (Throwable e) {
                PhantomAddons.LOGGER.warn("[MayorPerks] Couldn't check the mayor: {}", e.getMessage());
            } finally {
                fetching.set(false);
            }
        });
    }

    private static void read(String body, long term) throws Exception {
        JsonObject mayor = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("mayor");
        long about = mayor.getAsJsonObject("election").get("year").getAsLong();
        if (about != term) {
            PhantomAddons.LOGGER.info("[MayorPerks] Still the mayor of term {}, waiting for {}", about, term);
            return;
        }
        List<String> perks = new ArrayList<>();
        for (JsonElement perk : mayor.getAsJsonArray("perks")) perks.add(perk.getAsJsonObject().get("name").getAsString());
        JsonObject minister = mayor.getAsJsonObject("minister");
        if (minister != null) perks.add(minister.getAsJsonObject("perk").get("name").getAsString());
        saved = new Saved(term, perks);
        Files.writeString(path(), GSON.toJson(saved), StandardCharsets.UTF_8);
        PhantomAddons.LOGGER.info("[MayorPerks] Term {} perks: {}", term, perks);
    }
}
