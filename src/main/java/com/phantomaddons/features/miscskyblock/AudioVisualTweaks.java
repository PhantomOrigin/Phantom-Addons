package com.phantomaddons.features.miscskyblock;

import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

import java.util.Map;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.WeakHashMap;

public final class AudioVisualTweaks {

    public enum Kind {
        SOUNDS("Sound Manager", "sound", "sounds", PhantomConfig.SOUND_TWEAK_MAX),
        PARTICLES("Particle Manager", "particle", "particles", PhantomConfig.PARTICLE_TWEAK_MAX);

        public final String title, noun, plural;
        public final float max;
        Kind(String title, String noun, String plural, float max) {
            this.title = title; this.noun = noun; this.plural = plural; this.max = max;
        }
    }

    public record Entry(String id, String display, String category, String search) {}

    public static final String ALL = "All", RECENT = "Recent";

    private static final List<String> SOUND_CATEGORIES = List.of(ALL, RECENT, "Blocks", "Hostile Mobs", "Neutral Mobs",
            "Music", "Ambient", "Items", "UI", "Resource Pack", "Misc");
    private static final List<String> PARTICLE_CATEGORIES = List.of(ALL, RECENT, "Combat", "Fire & Smoke", "Water",
            "Magic", "Blocks & Items", "Environment", "Misc");

    private AudioVisualTweaks() {}

    public static List<String> categories(Kind kind) {
        return kind == Kind.SOUNDS ? SOUND_CATEGORIES : PARTICLE_CATEGORIES;
    }

    // ── Skyblock only ─────────────────────────────────────────────────────────

    private static boolean inSkyblock;
    private static long    checkedAt;

    public static boolean inSkyblock() {
        long now = System.currentTimeMillis();
        if (now - checkedAt < 500) return inSkyblock;
        checkedAt = now;
        Minecraft mc = Minecraft.getInstance();
        boolean result = false;
        if (mc.level != null) {
            var sidebar = mc.level.getScoreboard().getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
            result = sidebar != null && sidebar.getDisplayName().getString()
                    .replaceAll("§.", "").toUpperCase(Locale.ROOT).contains("SKYBLOCK");
        }
        return inSkyblock = result;
    }

    // ── Sounds the mod plays itself ───────────────────────────────────────────

    private static final Map<SoundInstance, Float> OWN = Collections.synchronizedMap(new WeakHashMap<>());

    public static void markOwn(SoundInstance sound, float boost) { OWN.put(sound, boost); }

    public static boolean isOwn(SoundInstance sound) { return OWN.containsKey(sound); }

    public static float ownBoost(SoundInstance sound) { return OWN.getOrDefault(sound, 1f); }

    // ── Catalogue ─────────────────────────────────────────────────────────────

    public static List<Entry> entries(Kind kind) {
        Set<Identifier> ids = new TreeSet<>();
        if (kind == Kind.SOUNDS) {
            ids.addAll(BuiltInRegistries.SOUND_EVENT.keySet());
            ids.addAll(Minecraft.getInstance().getSoundManager().getAvailableSounds());
        } else {
            ids.addAll(BuiltInRegistries.PARTICLE_TYPE.keySet());
        }
        List<Entry> out = new ArrayList<>(ids.size());
        for (Identifier id : ids) out.add(describe(kind, id));
        out.sort((a, b) -> a.display().compareToIgnoreCase(b.display()));
        return out;
    }

    public static Entry describe(Kind kind, String id) {
        Identifier parsed = Identifier.tryParse(id);
        return describe(kind, parsed != null ? parsed : Identifier.withDefaultNamespace(id));
    }

    private static Entry describe(Kind kind, Identifier id) {
        String full = id.toString();
        String path = id.getPath();
        boolean vanilla = id.getNamespace().equals("minecraft");
        String cat;
        String shown;
        if (kind == Kind.SOUNDS) {
            cat = soundCategory(id, vanilla);
            shown = path;
            for (String prefix : new String[]{"block.", "entity.", "item.", "ui.", "ambient.", "music."}) {
                if (shown.startsWith(prefix) && shown.length() > prefix.length()) { shown = shown.substring(prefix.length()); break; }
            }
        } else {
            cat = particleCategory(path);
            shown = path;
        }
        shown = shown.replace('.', ' ').replace('_', ' ');
        if (!vanilla) shown = id.getNamespace() + ": " + shown;
        return new Entry(full, shown, cat, (shown + " " + full).toLowerCase(Locale.ROOT));
    }

    // ── Grouping ──────────────────────────────────────────────────────────────

    private static final Set<String> NEUTRAL_MONSTERS = Set.of("enderman", "zombified_piglin", "spider", "cave_spider",
            "piglin", "bee", "wolf", "dolphin", "iron_golem", "llama", "trader_llama", "panda", "polar_bear", "goat");
    private static final Set<String> MISC_ENTITIES = Set.of("player", "arrow", "spectral_arrow", "item", "item_frame",
            "glow_item_frame", "experience_orb", "experience_bottle", "generic", "lightning_bolt", "tnt", "firework_rocket",
            "fishing_bobber", "splash_potion", "lingering_potion", "egg", "snowball", "ender_pearl", "trident", "wind_charge",
            "leash_knot", "painting", "armor_stand", "boat", "minecart", "dragon_fireball", "fireball", "small_fireball",
            "wither_skull", "shulker_bullet", "evoker_fangs", "end_crystal");

    private static String soundCategory(Identifier id, boolean vanilla) {
        String p = id.getPath();
        if (!vanilla || !BuiltInRegistries.SOUND_EVENT.containsKey(id)) return "Resource Pack";
        if (p.startsWith("block.")) return "Blocks";
        if (p.startsWith("ui.")) return "UI";
        if (p.startsWith("music.") || p.startsWith("music_disc.") || p.startsWith("record.")) return "Music";
        if (p.startsWith("ambient.") || p.startsWith("weather.")) return "Ambient";
        if (p.startsWith("item.") || p.startsWith("entity.item.") || p.startsWith("entity.experience_orb")) return "Items";
        if (p.startsWith("entity.")) {
            String rest = p.substring("entity.".length());
            int dot = rest.indexOf('.');
            String who = dot < 0 ? rest : rest.substring(0, dot);
            if (MISC_ENTITIES.contains(who)) return "Misc";
            Identifier type = Identifier.withDefaultNamespace(who);
            if (!BuiltInRegistries.ENTITY_TYPE.containsKey(type)) return "Misc";
            if (NEUTRAL_MONSTERS.contains(who)) return "Neutral Mobs";
            EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.getValue(type);
            return t.getCategory() == MobCategory.MONSTER ? "Hostile Mobs" : "Neutral Mobs";
        }
        return "Misc";
    }

    private static boolean has(String p, String... words) {
        for (String w : words) if (p.contains(w)) return true;
        return false;
    }

    private static String particleCategory(String p) {
        if (has(p, "crit", "hit", "damage", "sweep", "explosion", "flash", "poof", "firework", "angry", "spit", "gust", "shriek", "vibration", "sonic"))
            return "Combat";
        if (has(p, "smoke", "flame", "fire", "lava", "ash", "ember", "spark"))
            return "Fire & Smoke";
        if (has(p, "splash", "bubble", "rain", "drip", "water", "fishing", "dolphin", "nautilus", "squid", "ink", "current"))
            return "Water";
        if (has(p, "dust", "block", "item", "falling", "scrape", "slime", "cloud"))
            return "Blocks & Items";
        if (has(p, "enchant", "portal", "witch", "effect", "spell", "totem", "glow", "end_rod", "soul", "sculk", "heart", "happy", "note", "trial", "omen", "wax", "electric", "infested", "raid", "ominous", "reverse"))
            return "Magic";
        if (has(p, "snow", "leaves", "spore", "petal", "pollen", "mycelium", "cherry", "firefly", "dolphin", "composter", "egg_crack", "white_ash"))
            return "Environment";
        return "Misc";
    }
}
