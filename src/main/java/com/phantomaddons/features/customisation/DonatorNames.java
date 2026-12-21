package com.phantomaddons.features.customisation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import com.phantomaddons.utils.PhantomPaths;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DonatorNames {

    private static final String URL = "https://raw.githubusercontent.com/PhantomOrigin/Phantom-Addons/main/donators.json";
    private static final Path CACHE = PhantomPaths.resolve("phantomaddons_donators.json");
    private static final long MAX_AGE_MS = 12L * 60 * 60 * 1000;

    private static final long REFRESH_COOLDOWN_MS = 10L * 60 * 1000;

    private static final Path NAME_CACHE = PhantomPaths.resolve("phantomaddons_donator_uuids.json");
    private static final long NAME_MAX_AGE_MS = 24L * 60 * 60 * 1000;

    private record Entry(String uuid, String name, StyledText style) {}
    private record Resolved(String name, long at) {}

    private static volatile List<Entry> entries = List.of();
    private static final Map<String, Resolved> resolved = new ConcurrentHashMap<>();
    private static final AtomicBoolean resolving = new AtomicBoolean();

    private static volatile Map<String, StyledText> styles = Map.of();
    private static volatile long lastRefreshAt;

    private DonatorNames() {}

    public static void init() {
        loadNameCache();
        boolean fresh = false;
        try {
            if (Files.exists(CACHE)) {
                setEntries(parse(Files.readString(CACHE, StandardCharsets.UTF_8)));
                fresh = System.currentTimeMillis() - Files.getLastModifiedTime(CACHE).toMillis() < MAX_AGE_MS;
            }
        } catch (Exception ignored) {}
        if (!fresh) CompletableFuture.runAsync(DonatorNames::refresh);
    }

    public static long cooldownLeftMs() {
        return Math.max(0L, lastRefreshAt + REFRESH_COOLDOWN_MS - System.currentTimeMillis());
    }

    public static void refreshNow() {
        Minecraft mc = Minecraft.getInstance();
        if (cooldownLeftMs() > 0) return;
        resolved.replaceAll((uuid, r) -> new Resolved(r.name(), 0L));
        CompletableFuture.runAsync(() -> {
            boolean ok = refresh();
            mc.execute(() -> {
                if (mc.player == null) return;
                mc.player.sendSystemMessage(Component.literal(ok
                        ? "§aDonator names refreshed."
                        : "§eCouldn't refresh the donator names. Using the saved list."));
            });
        });
    }

    private static boolean refresh() {
        lastRefreshAt = System.currentTimeMillis();
        try {
            HttpURLConnection conn = (HttpURLConnection) URI.create(URL).toURL().openConnection();
            conn.setRequestProperty("User-Agent", "PhantomAddons-Donators");
            conn.setConnectTimeout(8_000);
            conn.setReadTimeout(10_000);
            if (conn.getResponseCode() != 200) throw new java.io.IOException("HTTP " + conn.getResponseCode());
            String body;
            try (var in = conn.getInputStream()) { body = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
            setEntries(parse(body));
            Files.writeString(CACHE, body, StandardCharsets.UTF_8);
            return true;
        } catch (Exception e) {
            PhantomAddons.LOGGER.warn("[PhantomAddons] Couldn't refresh donator names ({}), using the saved list", e.getMessage());
            return false;
        }
    }

    private static List<Entry> parse(String json) {
        List<Entry> out = new ArrayList<>();
        JsonElement root = JsonParser.parseString(json);
        JsonElement list = root.isJsonObject() ? root.getAsJsonObject().get("donators") : root;
        if (list == null || !list.isJsonArray()) return out;
        for (JsonElement e : list.getAsJsonArray()) {
            if (!e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            String name = o.has("name") && o.get("name").isJsonPrimitive() ? o.get("name").getAsString().trim() : "";
            String uuid = o.has("uuid") && o.get("uuid").isJsonPrimitive() ? normaliseUuid(o.get("uuid").getAsString()) : null;
            if (!isUsername(name)) name = null;
            if (name == null && uuid == null) continue;
            StyledText t = StyledText.fromJson(o);
            if (t != null) out.add(new Entry(uuid, name, t));
        }
        return out;
    }

    private static void setEntries(List<Entry> list) {
        entries = List.copyOf(list);
        rebuild();
        resolveNames();
    }

    private static void rebuild() {
        Map<String, StyledText> out = new HashMap<>();
        for (Entry e : entries) {
            Resolved r = e.uuid() == null ? null : resolved.get(e.uuid());
            String name = r != null ? r.name() : e.name();
            if (name != null) out.put(name.toLowerCase(), e.style());
        }
        styles = out;
    }

    private static void resolveNames() {
        if (!resolving.compareAndSet(false, true)) return;
        CompletableFuture.runAsync(() -> {
            try {
                boolean changed = false;
                long now = System.currentTimeMillis();
                for (Entry e : entries) {
                    if (e.uuid() == null) continue;
                    Resolved r = resolved.get(e.uuid());
                    if (r != null && now - r.at() < NAME_MAX_AGE_MS) continue;
                    String name = lookupName(e.uuid());
                    if (name == null) continue;
                    resolved.put(e.uuid(), new Resolved(name, now));
                    changed = true;
                }
                if (changed) {
                    rebuild();
                    saveNameCache();
                }
            } finally {
                resolving.set(false);
            }
        });
    }

    private static String lookupName(String uuid) {
        try {
            HttpURLConnection conn = (HttpURLConnection) URI.create(
                    "https://sessionserver.mojang.com/session/minecraft/profile/" + uuid).toURL().openConnection();
            conn.setRequestProperty("User-Agent", "PhantomAddons-Donators");
            conn.setConnectTimeout(6_000);
            conn.setReadTimeout(8_000);
            if (conn.getResponseCode() != 200) throw new java.io.IOException("HTTP " + conn.getResponseCode());
            try (var in = conn.getInputStream()) {
                JsonObject o = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                String name = o.get("name").getAsString();
                return isUsername(name) ? name : null;
            }
        } catch (Exception e) {
            PhantomAddons.LOGGER.warn("[PhantomAddons] Couldn't look up donator {} ({})", uuid, e.getMessage());
            return null;
        }
    }

    private static void loadNameCache() {
        try {
            if (!Files.exists(NAME_CACHE)) return;
            JsonObject root = JsonParser.parseString(Files.readString(NAME_CACHE, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                String uuid = normaliseUuid(e.getKey());
                if (uuid == null || !e.getValue().isJsonObject()) continue;
                JsonObject o = e.getValue().getAsJsonObject();
                String name = o.has("name") ? o.get("name").getAsString() : "";
                if (isUsername(name)) resolved.put(uuid, new Resolved(name, o.has("at") ? o.get("at").getAsLong() : 0L));
            }
        } catch (Exception ignored) {}
    }

    private static void saveNameCache() {
        try {
            JsonObject root = new JsonObject();
            resolved.forEach((uuid, r) -> {
                JsonObject o = new JsonObject();
                o.addProperty("name", r.name());
                o.addProperty("at", r.at());
                root.add(uuid, o);
            });
            Files.writeString(NAME_CACHE, root.toString(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    private static String normaliseUuid(String s) {
        if (s == null) return null;
        String t = s.trim().replace("-", "").toLowerCase();
        if (t.length() != 32) return null;
        for (int i = 0; i < t.length(); i++) if (Character.digit(t.charAt(i), 16) < 0) return null;
        return t;
    }

    private static boolean isUsername(String s) {
        if (s.isEmpty() || s.length() > 16) return false;
        for (int i = 0; i < s.length(); i++) if (!isNameChar(s.charAt(i))) return false;
        return true;
    }

    private static boolean isNameChar(int c) {
        return c == '_' || (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    public static float centerShift(net.minecraft.client.gui.Font font, FormattedCharSequence original) {
        if (original == null || styles.isEmpty() || !PhantomConfig.isDonatorNamesEnabled()) return 0f;
        FormattedCharSequence applied = apply(original, 0f);
        if (applied == original) return 0f;
        return (font.width(original) - font.width(steady(applied))) / 2f;
    }

    static FormattedCharSequence steady(FormattedCharSequence text) {
        return sink -> text.accept((pos, style, cp) -> sink.accept(pos, style.withObfuscated(false), cp));
    }

    private static final ThreadLocal<StringBuilder> TOKEN = ThreadLocal.withInitial(StringBuilder::new);

    public static FormattedCharSequence apply(FormattedCharSequence in, float y) {
        Map<String, StyledText> map = styles;
        if (in == null || map.isEmpty() || !PhantomConfig.isDonatorNamesEnabled()) return in;
        try {
            StringBuilder token = TOKEN.get();
            token.setLength(0);
            boolean[] found = { false };
            in.accept((pos, style, cp) -> {
                if (isNameChar(cp)) { if (token.length() <= 16) token.appendCodePoint(cp); }
                else { if (map.containsKey(token.toString().toLowerCase())) found[0] = true; token.setLength(0); }
                return !found[0];
            });
            if (!found[0] && !map.containsKey(token.toString().toLowerCase())) return in;

            List<Style> styleOf = new ArrayList<>();
            StringBuilder text = new StringBuilder();
            in.accept((pos, style, cp) -> { styleOf.add(style); text.appendCodePoint(cp); return true; });

            int[] cps = text.codePoints().toArray();
            StringBuilder outText = new StringBuilder();
            List<Style> outStyle = new ArrayList<>();
            double seconds = System.nanoTime() / 1e9;
            for (int i = 0; i < cps.length; ) {
                if (!isNameChar(cps[i])) { outText.appendCodePoint(cps[i]); outStyle.add(styleOf.get(i)); i++; continue; }
                int j = i;
                while (j < cps.length && isNameChar(cps[j])) j++;
                String word = new String(cps, i, j - i);
                StyledText t = j - i <= 16 ? map.get(word.toLowerCase()) : null;
                if (t == null) {
                    for (int k = i; k < j; k++) { outText.appendCodePoint(cps[k]); outStyle.add(styleOf.get(k)); }
                } else {
                    t.emit(word, styleOf.get(i), y, seconds, (cp, s) -> { outText.appendCodePoint(cp); outStyle.add(s); });
                }
                i = j;
            }
            int[] outCps = outText.codePoints().toArray();
            return sink -> {
                for (int i = 0; i < outCps.length; i++) if (!sink.accept(i, outStyle.get(i), outCps[i])) return false;
                return true;
            };
        } catch (Throwable t) {
            return in;
        }
    }
}
