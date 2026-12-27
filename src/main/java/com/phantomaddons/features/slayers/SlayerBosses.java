package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.utils.TextUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SlayerBosses {

    public enum Chief { HOWLING, EXPLODING, WARRIOR, RANGER }

    public static final class Boss {
        public final SlayerType kind;
        public final ArmorStand stand;
        public final LivingEntity entity;   // null when no mob was found under the nametag
        public final String text;
        public final double hpFraction;     // -1 when the nametag has no health in it

        Boss(SlayerType kind, ArmorStand stand, LivingEntity entity, String text, double hpFraction) {
            this.kind = kind; this.stand = stand; this.entity = entity; this.text = text; this.hpFraction = hpFraction;
        }

        public Vec3 position() {
            return entity != null ? entity.position() : stand.position();
        }
    }

    public static final class ChiefMob {
        public final Chief type;
        public final ArmorStand stand;
        public final LivingEntity entity;
        public final String text;

        ChiefMob(Chief type, ArmorStand stand, LivingEntity entity, String text) {
            this.type = type; this.stand = stand; this.entity = entity; this.text = text;
        }

        public int id() { return stand.getId(); }
    }

    private static final Pattern HP = Pattern.compile("([\\d.,]+)\\s*([kKmMbB]?)\\s*/\\s*([\\d.,]+)\\s*([kKmMbB]?)");

    private static final Pattern OWNER = Pattern.compile(
            "^(?:Spawned by: ([A-Za-z0-9_]{1,16})|([A-Za-z0-9_]{1,16})['\u2019]s? SLAYER BOSS)$");

    private static volatile Boss wolfBoss;
    private static volatile Boss endermanBoss;
    private static volatile List<ChiefMob> chiefs = Collections.emptyList();
    private static volatile Boss myBoss;

    private SlayerBosses() {}

    public static Boss wolfBoss()     { return wolfBoss; }
    public static Boss endermanBoss() { return endermanBoss; }
    public static List<ChiefMob> chiefs() { return chiefs; }
    public static Boss mine()         { return myBoss; }

    public static boolean anyFeatureActive() {
        return PhantomConfig.isSlayerLaserPredictionEnabled()
                || PhantomConfig.isSlayerChiefSolverEnabled()
                || PhantomConfig.isSlayerHighlight()
                || SlayerQuest.bossAlive();
    }

    public static void clear() {
        wolfBoss = null;
        endermanBoss = null;
        chiefs = Collections.emptyList();
        myBoss = null;
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || !anyFeatureActive()) { clear(); return; }

        String self = mc.player.getName().getString();
        List<ArmorStand> named = new ArrayList<>();
        List<String> namedText = new ArrayList<>();
        List<ArmorStand> mine = new ArrayList<>();
        List<LivingEntity> mobs = new ArrayList<>();
        List<LivingEntity> npcs = new ArrayList<>();   // the Vampire boss is a player model
        boolean anyOwner = false;

        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ArmorStand as) {
                Component c = as.getCustomName();
                if (c == null) continue;
                String text = TextUtil.stripColor(c.getString());
                if (text.isBlank()) continue;
                named.add(as);
                namedText.add(text);
                if (isOwnerText(text)) {
                    anyOwner = true;
                    if (text.contains(self)) mine.add(as);
                }
            } else if (e instanceof LivingEntity le && !(e instanceof Player) && !le.isRemoved()) {
                mobs.add(le);
            } else if (e instanceof Player p && p != mc.player && p.getUUID().version() != 4) {
                npcs.add(p);
            }
        }

        Boss wolf = null, ender = null;
        List<ChiefMob> found = new ArrayList<>();
        Set<Entity> claimed = new HashSet<>();

        for (int i = 0; i < named.size(); i++) {
            ArmorStand as = named.get(i);
            String text = namedText.get(i);
            SlayerType kind = bossKind(text);
            if (kind == null || !owned(as, mine, anyOwner)) continue;
            LivingEntity mob = nearestMob(as, mobs, claimed, kind);
            if (mob != null) claimed.add(mob);
            Boss b = new Boss(kind, as, mob, text, hpFraction(text));
            if (kind == SlayerType.WOLF) { if (wolf == null) wolf = b; }
            else if (ender == null) ender = b;
        }

        for (int i = 0; i < named.size(); i++) {
            ArmorStand as = named.get(i);
            String text = namedText.get(i);
            Chief type = chiefType(text);
            if (type == null || !owned(as, mine, anyOwner)) continue;
            LivingEntity mob = nearestMob(as, mobs, claimed, null);
            if (mob != null) claimed.add(mob);
            found.add(new ChiefMob(type, as, mob, text));
        }

        wolfBoss = wolf;
        endermanBoss = ender;
        chiefs = found;
        myBoss = findMine(mc, self, named, namedText, mobs, npcs);
    }

    private static Boss findMine(Minecraft mc, String self, List<ArmorStand> named, List<String> namedText,
                                 List<LivingEntity> mobs, List<LivingEntity> npcs) {
        SlayerType type = SlayerQuest.type();
        if (type == null || !SlayerQuest.bossAlive()) return null;

        List<ArmorStand> owners = new ArrayList<>();
        List<String> ownerNames = new ArrayList<>();
        for (int i = 0; i < named.size(); i++) {
            String by = owner(namedText.get(i));
            if (by == null) continue;
            owners.add(named.get(i));
            ownerNames.add(by);
        }

        int pick = -1;
        boolean pickOwned = false;
        double pickSq = Double.MAX_VALUE;
        for (int i = 0; i < named.size(); i++) {
            if (!type.matches(namedText.get(i)) || hpFraction(namedText.get(i)) == 0) continue;
            ArmorStand as = named.get(i);
            String by = ownerAt(as, owners, ownerNames);
            if (by != null && !by.equalsIgnoreCase(self)) continue;
            boolean owned = by != null;
            double d = as.distanceToSqr(mc.player);
            if (pick < 0 || (owned && !pickOwned) || (owned == pickOwned && d < pickSq)) {
                pickSq = d;
                pickOwned = owned;
                pick = i;
            }
        }
        if (pick < 0) return null;

        ArmorStand stand = named.get(pick);
        String text = namedText.get(pick);
        LivingEntity mob = nearestMob(stand, type == SlayerType.VAMPIRE ? npcs : mobs, new HashSet<>(), type);
        return new Boss(type, stand, mob, text, hpFraction(text));
    }

    static boolean belongsToMe(Minecraft mc, ArmorStand tag) {
        List<ArmorStand> owners = new ArrayList<>();
        List<String> ownerNames = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand as) || as.getCustomName() == null) continue;
            String by = owner(TextUtil.stripColor(as.getCustomName().getString()));
            if (by == null) continue;
            owners.add(as);
            ownerNames.add(by);
        }
        String by = ownerAt(tag, owners, ownerNames);
        return by == null || by.equalsIgnoreCase(mc.player.getName().getString());
    }

    private static String owner(String text) {
        Matcher m = OWNER.matcher(text.trim());
        if (!m.matches()) return null;
        return m.group(1) != null ? m.group(1) : m.group(2);
    }

    private static String ownerAt(ArmorStand tag, List<ArmorStand> owners, List<String> ownerNames) {
        String by = null;
        double nearest = 2.25;
        for (int i = 0; i < owners.size(); i++) {
            ArmorStand o = owners.get(i);
            double dx = o.getX() - tag.getX(), dz = o.getZ() - tag.getZ(), sq = dx * dx + dz * dz;
            if (sq <= nearest && Math.abs(o.getY() - tag.getY()) <= 3.5) {
                nearest = sq;
                by = ownerNames.get(i);
            }
        }
        return by;
    }

    private static boolean isOwnerText(String text) {
        return text.contains("SLAYER BOSS") || text.contains("Spawned by");
    }

    private static SlayerType bossKind(String text) {
        if (SlayerType.WOLF.matches(text)) return SlayerType.WOLF;
        if (SlayerType.ENDERMAN.matches(text)) return SlayerType.ENDERMAN;
        return null;
    }

    private static Chief chiefType(String text) {
        if (!text.contains("Wolf") && !text.contains("Chief")) return null;
        if (text.contains("Packmaster")) return null;
        if (text.contains("Ranger"))  return Chief.RANGER;
        if (text.contains("Warrior")) return Chief.WARRIOR;
        if (text.contains("Howl"))    return Chief.HOWLING;
        if (text.contains("Explo"))   return Chief.EXPLODING;
        return null;
    }

    private static boolean owned(ArmorStand as, List<ArmorStand> mine, boolean anyOwner) {
        if (!anyOwner) return true;
        for (ArmorStand o : mine) {
            double dx = o.getX() - as.getX(), dz = o.getZ() - as.getZ();
            if (dx * dx + dz * dz <= 9.0 && Math.abs(o.getY() - as.getY()) <= 3.5) return true;
        }
        return false;
    }

    private static LivingEntity nearestMob(ArmorStand stand, List<LivingEntity> mobs, Set<Entity> claimed, SlayerType boss) {
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity m : mobs) {
            if (claimed.contains(m)) continue;
            double dx = m.getX() - stand.getX(), dz = m.getZ() - stand.getZ();
            double dy = stand.getY() - m.getY();
            if (dx * dx + dz * dz > 4.0 || dy < -1.5 || dy > 4.5) continue;
            double d = dx * dx + dz * dz + dy * dy * 0.25;
            if (boss != null) {
                boolean fits = switch (boss) {
                    case ZOMBIE   -> m.getType().toShortString().equals("zombie");
                    case SPIDER   -> m.getType().toShortString().endsWith("spider");
                    case WOLF     -> m instanceof net.minecraft.world.entity.animal.wolf.Wolf;
                    case ENDERMAN -> m.getType().toShortString().equals("enderman");
                    case BLAZE    -> m.getType().toShortString().equals("blaze");
                    case VAMPIRE  -> m instanceof Player;
                };
                if (!fits) d += 100;
            }
            if (d < bestD) { bestD = d; best = m; }
        }
        return best;
    }

    private static double hpFraction(String text) {
        Matcher m = HP.matcher(text);
        if (!m.find()) return -1;
        double cur = number(m.group(1), m.group(2)), max = number(m.group(3), m.group(4));
        return max <= 0 ? -1 : Math.min(1.0, cur / max);
    }

    private static double number(String digits, String suffix) {
        try {
            double v = Double.parseDouble(digits.replace(",", ""));
            return switch (suffix.toLowerCase()) {
                case "k" -> v * 1_000;
                case "m" -> v * 1_000_000;
                case "b" -> v * 1_000_000_000;
                default -> v;
            };
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
