package com.phantomaddons.features.slayers;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

public final class SkyHanniImport {

    private static final String[] TIERS = {"I", "II", "III", "IV", "V"};
    private static final String[] RARITIES = {"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC"};

    private static final Map<String, String> SHARDS = Map.ofEntries(
            Map.entry("SPIDER_ESSENCE", "SHARD_ARACHNE"),
            Map.entry("ENDER", "SHARD_BRUISER"),
            Map.entry("ATTACK_SPEED", "SHARD_BURNINGSOUL"),
            Map.entry("ARACHNO", "SHARD_FLAMING_SPIDER"),
            Map.entry("MIDAS_TOUCH", "SHARD_GOLDEN_GHOUL"),
            Map.entry("ANIMAL_RESISTANCE", "SHARD_HOWLING_SPIRIT"),
            Map.entry("EXPERIENCE", "SHARD_LAPIS_ZOMBIE"),
            Map.entry("ROTTEN_PICKAXE", "SHARD_MINER_ZOMBIE"),
            Map.entry("FRAGMENT_EXTRACT", "SHARD_PACKMASTER"),
            Map.entry("SLAYER_DISCOUNT", "SHARD_PARAGON"),
            Map.entry("COCOON_CHANCE", "SHARD_PRIMORDIAL"),
            Map.entry("UNDEAD_ESSENCE", "SHARD_REVENANT"),
            Map.entry("COMBO", "SHARD_SOUL_OF_THE_ALPHA"),
            Map.entry("LIFE_RECOVERY", "SHARD_SYCOPHANT"),
            Map.entry("ARACHNO_RESISTANCE", "SHARD_VORACIOUS_SPIDER"),
            Map.entry("ENDER_RESISTANCE", "SHARD_ZEALOT"));

    public record Profile(String name, long bosses, boolean added) {}

    public record Result(int trackers, long bosses, Set<String> leftOut, Path backup) {}

    private SkyHanniImport() {}

    /** Whether the SkyBlock profile being played has had an import already. */
    public static boolean doneHere() {
        return SlayerProfitStore.hasAnyImport();
    }

    public static List<Profile> profiles(UUID player) throws IOException {
        List<Profile> out = new ArrayList<>();
        for (Map.Entry<String, JsonElement> profile : profilesOf(player).entrySet()) {
            long bosses = 0;
            boolean any = false, added = true;
            for (Tracker tracker : trackers(profile.getValue(), new TreeSet<>())) {
                any = true;
                bosses += tracker.tally().bosses;
                added &= SlayerProfitStore.hasImported(tracker.type(), tracker.tier(), profile.getKey());
            }
            if (any) out.add(new Profile(profile.getKey(), bosses, added));
        }
        out.sort((a, b) -> Long.compare(b.bosses(), a.bosses()));
        return out;
    }

    public static Result run(UUID player, String profile) throws IOException {
        JsonElement found = profilesOf(player).get(profile);
        if (found == null) return null;

        Set<String> leftOut = new TreeSet<>();
        Path backup = null;
        int count = 0;
        long bosses = 0;
        for (Tracker tracker : trackers(found, leftOut)) {
            if (SlayerProfitStore.hasImported(tracker.type(), tracker.tier(), profile)) continue;
            if (count == 0) backup = SlayerProfitStore.backup();
            SlayerProfitStore.addImported(tracker.type(), tracker.tier(), tracker.tally(), profile);
            count++;
            bosses += tracker.tally().bosses;
        }
        if (count == 0) return null;
        SlayerProfitStore.save();
        return new Result(count, bosses, leftOut, backup);
    }

    private record Tracker(SlayerType type, int tier, SlayerProfitStore.Tally tally) {}

    private static List<Tracker> trackers(JsonElement profile, Set<String> leftOut) {
        List<Tracker> out = new ArrayList<>();
        for (Map.Entry<String, JsonElement> entry : child(profile, "slayerProfitData").entrySet()) {
            SlayerType type = null;
            int tier = 0;
            for (SlayerType t : SlayerType.values()) {
                if (!entry.getKey().startsWith(t.displayName + " ")) continue;
                String numeral = entry.getKey().substring(t.displayName.length() + 1);
                for (int i = 0; i < TIERS.length; i++) if (TIERS[i].equals(numeral)) tier = i + 1;
                type = t;
            }
            if (type == null || tier == 0 || !entry.getValue().isJsonObject()) continue;

            SlayerProfitStore.Tally tally = read(type, entry.getValue().getAsJsonObject(), leftOut);
            if (tally.bosses != 0 || !tally.drops.isEmpty() || tally.coins != 0) out.add(new Tracker(type, tier, tally));
        }
        return out;
    }

    private static SlayerProfitStore.Tally read(SlayerType type, JsonObject from, Set<String> leftOut) {
        Set<String> ours = new HashSet<>();
        for (SlayerDrops.Drop drop : SlayerDrops.of(type)) ours.add(drop.key());

        SlayerProfitStore.Tally tally = new SlayerProfitStore.Tally();
        tally.bosses = (int) number(from, "slayerCompletedCount");
        tally.spawnCost = Math.abs(number(from, "slayerSpawnCost"));   // SkyHanni counts costs as negative
        if (!from.has("items") || !from.get("items").isJsonObject()) return tally;
        for (Map.Entry<String, JsonElement> item : from.getAsJsonObject("items").entrySet()) {
            long amount = number(item.getValue().getAsJsonObject(), "totalAmount");
            if (amount <= 0) continue;
            if (item.getKey().equals("SKYBLOCK_COIN")) {
                tally.coins += amount;
                continue;
            }
            String key = dropKey(item.getKey(), ours);
            if (key == null) leftOut.add(item.getKey());
            else tally.drops.merge(key, amount, Long::sum);
        }
        return tally;
    }

    private static String dropKey(String id, Set<String> ours) {
        if (ours.contains(id)) return id;
        int split = id.indexOf(';');
        if (split < 0) return null;
        String name = id.substring(0, split);
        int number;
        try {
            number = Integer.parseInt(id.substring(split + 1));
        } catch (NumberFormatException e) {
            return null;
        }
        String key;
        if (name.startsWith("ATTRIBUTE_SHARD_")) {
            key = SHARDS.get(name.substring("ATTRIBUTE_SHARD_".length()));
        } else if (name.endsWith("_RUNE")) {
            key = "RUNE-" + name.substring(0, name.length() - "_RUNE".length()) + "-" + number;
        } else if (number >= 0 && number < RARITIES.length && ours.contains("PET-" + name + "-" + RARITIES[number])) {
            key = "PET-" + name + "-" + RARITIES[number];
        } else {
            key = "ENCHANTMENT_" + name + "_" + number;
        }
        return key != null && ours.contains(key) ? key : null;
    }

    private static JsonObject profilesOf(UUID player) throws IOException {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("skyhanni").resolve("config.json");
        if (!Files.exists(file)) return new JsonObject();
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        JsonObject players = child(child(JsonParser.parseString(text), "storage"), "players");
        String wanted = player.toString().replace("-", "");
        for (Map.Entry<String, JsonElement> e : players.entrySet()) {
            if (e.getKey().replace("-", "").equalsIgnoreCase(wanted)) return child(e.getValue(), "profiles");
        }
        return new JsonObject();
    }

    private static JsonObject child(JsonElement of, String name) {
        if (of != null && of.isJsonObject()) {
            JsonElement c = of.getAsJsonObject().get(name);
            if (c != null && c.isJsonObject()) return c.getAsJsonObject();
        }
        return new JsonObject();
    }

    private static long number(JsonObject of, String name) {
        JsonElement e = of.get(name);
        return e != null && e.isJsonPrimitive() ? e.getAsLong() : 0;
    }
}
