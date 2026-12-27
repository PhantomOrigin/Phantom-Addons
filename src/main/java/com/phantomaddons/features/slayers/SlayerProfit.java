package com.phantomaddons.features.slayers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.misckuudra.profittracker.PriceFetcher;
import com.phantomaddons.features.pv.PvConstants;
import com.phantomaddons.utils.KuudraTierDetector;
import com.phantomaddons.utils.TextUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SlayerProfit {

    private static final int QUEST_GRACE_TICKS = 2;
    private static final int LOOT_TICKS = 100;            // boss loot, with the sidebar saying it is slain
    private static final int SHOWN_FOR_TICKS = 6000;
    private static final int IDLE_TICKS = 300;
    private static final int LEFT_AREA_TICKS = 40;        // loot still landing as the player walks out
    private static final int HOLD_TICKS = 20;             // long enough for a "Moved from your Sacks" message
    private static final long MAX_KILL_COINS = 500_000;
    private static final int KILL_TICKS = 200;            // how long after a kill its materials can turn up
    private static final int MENU_SETTLE_TICKS = 20;      // items bought or taken out can land after a menu closes
    private static final int REISSUED_TICKS = 200;        // a used item handed back, such as a rolled dice
    private static final long FRESH_MILLIS = 120_000;     // generous, in case the computer's clock is off
    private static final int ANNOUNCED_TICKS = 1200;      // how late a drop counted from chat can reach a sack
    private static final int SACK_SLACK_TICKS = 40;       // a sack message's seconds are rounded

    private static final Pattern PURSE = Pattern.compile("^(?:Purse|Piggy): ([\\d,]+(?:\\.\\d+)?)");
    // The location line leads with a symbol that varies: ⏣, ф in the Rift, or a glyph from Hypixel's own font.
    private static final Pattern PLACE = Pattern.compile("^[^A-Za-z0-9\\s]+\\s*(.+)$");
    private static final Pattern PROGRESS = Pattern.compile(
            "[\\d,.]+[kKmM]?\\)?\\s*/\\s*\\(?[\\d,.]+[kKmM]?\\)?\\s*(?:Combat XP|XP|Kills)");
    private static final Pattern FROM_SACKS = Pattern.compile("^Moved ([\\d,]+) (.+) from your Sacks to your inventory\\.$");
    private static final Pattern SACK_WINDOW = Pattern.compile("\\(Last (\\d+)s\\.\\)");
    private static final Pattern SACK_LINE = Pattern.compile("^\\s*\\+([\\d,]+) (.+) \\(.+\\)\\s*$");

    private static final class Pending {
        final String key;
        long count;
        final SlayerType type;
        final int tier;
        final long at;
        final boolean needsKill;

        Pending(String key, long count, SlayerType type, int tier, long at, boolean needsKill) {
            this.key = key; this.count = count; this.type = type; this.tier = tier; this.at = at;
            this.needsKill = needsKill;
        }
    }

    private record Unique(String key, String uuid, boolean dated, long made) {}

    private static long clock;
    private static SlayerType type;       // of the current or last quest
    private static int tier;
    private static long questSeen;
    private static long slainAt = -1;     // when the sidebar first said the boss is slain
    private static long lastActivity = -IDLE_TICKS;
    private static long otherMenuAt = -100;
    private static long sackMenuAt = -1000;
    private static String area = "";      // from the sidebar's location line
    private static String progress = "";  // the quest's kill count, which changes with every kill
    private static long lastInArea = -10_000;
    private static long lastKill = -10_000;
    private static long held;             // ticks since the last kill, not yet known to have been spent at it
    private static SlayerType heldType;
    private static int heldTier;

    private static Object level;
    private static long settleUntil;
    private static long menuClosed;
    private static double purse = -1;
    private static long purseDrop;
    private static long purseDropAt;
    private static long startedAt;

    private static Map<String, Long> inventory;
    private static final Set<String> seen = new HashSet<>();   // the identities of every item that has been carried
    private static final Map<String, long[]> removed = new HashMap<>();   // {count, tick}
    private static final Map<String, long[]> fromSacks = new HashMap<>(); // {count, tick}
    private static final Map<String, long[]> announced = new HashMap<>(); // counted from chat: {count, tick}
    private static final List<Pending> pending = new ArrayList<>();

    private SlayerProfit() {}

    private static boolean enabled(SlayerType t) { return t != null && PhantomConfig.isSlayerProfitTracker(); }

    private static boolean anyEnabled() {
        for (SlayerType t : SlayerType.values()) if (enabled(t)) return true;
        return false;
    }

    private static boolean questWithin(int ticks) {
        return enabled(type) && tier > 0 && clock - questSeen <= ticks;
    }

    static SlayerType shownType() { return questWithin(SHOWN_FOR_TICKS) && type.doneIn(area) ? type : null; }

    static int shownTier() { return tier; }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        clock++;
        flush();
        if (!anyEnabled()) {
            inventory = null;
            purse = -1;
            return;
        }
        PriceFetcher.fetchBazaarIfStale();
        if (clock % 200 == 1) PvConstants.slashedPricing();

        if (mc.level != level) {
            level = mc.level;
            inventory = null;
            purse = -1;
            area = "";
            progress = "";
            settleUntil = clock + 60;
        }
        SlayerType quest = SlayerQuest.type();
        if (!SlayerQuest.slain()) slainAt = -1;
        else if (slainAt < 0) slainAt = clock;
        if (quest != null && SlayerQuest.tier() > 0) {
            type = quest;
            tier = SlayerQuest.tier();
            if (slainAt < 0 || clock - slainAt <= LOOT_TICKS) questSeen = clock;
        }

        boolean here = type != null && type.doneIn(area);
        if (here) lastInArea = clock;

        Screen screen = mc.gui.screen();
        boolean menu = screen != null && !(screen instanceof ChatScreen);
        if (menu) menuClosed = clock;

        if (clock % 4 == 0) readSidebar(menu);
        chargeStart();

        boolean otherMenu = menu && !(screen instanceof InventoryScreen)
                || mc.player.containerMenu != mc.player.inventoryMenu;
        if (otherMenu) {
            otherMenuAt = clock;
            if (screen != null && screen.getTitle().getString().contains("Sack")) sackMenuAt = clock;
        }
        boolean counting = !otherMenu && clock - otherMenuAt >= MENU_SETTLE_TICKS && clock >= settleUntil
                && questWithin(QUEST_GRACE_TICKS) && clock - lastInArea <= LEFT_AREA_TICKS;
        if (!counting) inventory = null;
        if (clock % 2 == 0) scanInventory(mc, counting);

        runClock(here);
        if (clock % 200 == 0) SlayerProfitStore.save();
    }

    private static void runClock(boolean here) {
        if (here && SlayerQuest.bossAlive()) activity();
        if (clock - lastActivity > IDLE_TICKS) {
            held = 0;
        } else if (here && questWithin(QUEST_GRACE_TICKS)) {
            if (heldType != type || heldTier != tier) {
                held = 0;
                heldType = type;
                heldTier = tier;
            }
            held++;
        }
    }

    private static void activity() {
        lastActivity = clock;
        if (held == 0 || heldType == null) return;
        long ticks = held;
        held = 0;
        SlayerProfitStore.record(heldType, heldTier, t -> t.activeTicks += ticks);
    }

    private static void killed() {
        lastKill = clock;
        activity();
    }

    static long heldTicks(SlayerType t, int questTier) {
        return t == heldType && questTier == heldTier ? held : 0;
    }

    public static void onDisconnect() {
        flushAll();
        SlayerProfitStore.save();
        level = null;
        inventory = null;
        purse = -1;
        held = 0;
        lastActivity = clock - IDLE_TICKS - 1;
        startedAt = 0;
        questSeen = clock - SHOWN_FOR_TICKS - 1;
    }

    public static void save() {
        flushAll();
        SlayerProfitStore.save();
    }

    public static void leaveProfile() {
        onDisconnect();
        SlayerProfitStore.leaveProfile();
    }

    public static boolean hasEarlierStats() throws java.io.IOException { return SlayerProfitStore.hasEarlier(); }
    public static void addEarlierStats() throws java.io.IOException { SlayerProfitStore.addEarlier(1); }
    public static void removeEarlierStats() throws java.io.IOException { SlayerProfitStore.addEarlier(-1); }

    static void onBossKilled(SlayerType killed, int killedTier, long[] took) {
        if (!enabled(killed) || killedTier <= 0) return;
        killed();
        SlayerProfitStore.record(killed, killedTier, t -> {
            t.bosses++;
            if (took == null) return;
            t.timedKills++;
            t.killMillis += took[0];
            t.killTicks += took[1];
        });
    }

    // ── Sidebar ─────────────────────────────────────────────────────────────────

    private static void readSidebar(boolean menu) {
        List<String> lines = KuudraTierDetector.sidebarText();
        String found = "";
        for (String line : lines) {
            Matcher place = PLACE.matcher(line);
            if (place.matches()) {
                String name = plain(place.group(1));
                if (SlayerType.isSlayerArea(name)) found = name; // other lines lead with symbols too
            }
            Matcher m = PURSE.matcher(line);
            if (m.find()) {
                onPurse(Double.parseDouble(m.group(1).replace(",", "")), menu);
            } else if (PROGRESS.matcher(line).find() && !line.equals(progress)) {
                if (!progress.isEmpty() && clock - lastInArea <= LEFT_AREA_TICKS) killed();
                progress = line;
            }
        }
        if (!lines.isEmpty()) area = found;
    }

    private static String plain(String text) {
        return Normalizer.normalize(text.replace('\u2019', '\''), Normalizer.Form.NFD).replaceAll("[^A-Za-z' -]", "").trim();
    }

    private static void onPurse(double now, boolean menu) {
        double before = purse;
        purse = now;
        if (before < 0) return;
        long change = Math.round(now - before);
        if (change < 0) {
            purseDrop = -change;
            purseDropAt = clock;
        } else if (change > 0 && change <= MAX_KILL_COINS && !menu && clock - menuClosed > 40
                && clock - lastInArea <= LEFT_AREA_TICKS && questWithin(QUEST_GRACE_TICKS)) {
            killed();
            SlayerProfitStore.record(type, tier, t -> t.coins += change);
        }
    }

    private static void chargeStart() {
        if (startedAt == 0 || clock - startedAt < 30) return;
        long at = startedAt;
        startedAt = 0;
        SlayerType quest = SlayerQuest.type();
        int questTier = SlayerQuest.tier();
        if (!enabled(quest) || questTier <= 0) return;
        long full = startCost(quest, questTier);
        if (full <= 0) return;
        boolean paidFromPurse = purseDropAt >= at - 40 && purseDrop >= full * 0.4 && purseDrop <= full * 1.01;
        long cost = paidFromPurse ? purseDrop : PvConstants.slashedPricing() ? full / 2 : full;
        SlayerProfitStore.record(quest, questTier, t -> t.spawnCost += cost);
    }

    private static long startCost(SlayerType t, int questTier) {
        long[] costs = switch (t) {
            case ZOMBIE, SPIDER, WOLF -> new long[]{ 2_000, 7_500, 20_000, 50_000, 100_000 };
            case ENDERMAN -> new long[]{ 2_000, 7_500, 20_000, 50_000 };
            case BLAZE -> new long[]{ 10_000, 25_000, 60_000, 150_000 };
            case VAMPIRE -> new long[0];
        };
        return questTier >= 1 && questTier <= costs.length ? costs[questTier - 1] : 0;
    }

    // ── Items ─────────────────────────────────────────────────────────────────

    private static void scanInventory(Minecraft mc, boolean counting) {
        Map<String, Long> now = new HashMap<>();
        List<Unique> uniques = new ArrayList<>();
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) count(now, uniques, inv.getItem(i));
        count(now, uniques, mc.player.containerMenu.getCarried());
        for (int i = 1; i <= 4; i++) count(now, uniques, mc.player.inventoryMenu.getSlot(i).getItem()); // crafting grid

        Set<String> identified = new HashSet<>();
        List<Unique> unseen = new ArrayList<>();
        for (Unique item : uniques) {
            identified.add(item.key());
            if (!item.uuid().isEmpty() && seen.add(item.uuid())) unseen.add(item);
        }
        if (!counting) return;

        Map<String, Long> before = inventory;
        inventory = now;
        if (before == null) return;

        Set<String> keys = new LinkedHashSet<>(now.keySet());
        keys.addAll(before.keySet());
        for (String key : keys) {
            long change = now.getOrDefault(key, 0L) - before.getOrDefault(key, 0L);
            if (change < 0) {
                removed.put(key, new long[]{ -change, clock });
                continue;
            }
            if (identified.contains(key)) continue; // counted below, one item at a time
            change -= take(removed, key, change, 10);   // gone for a moment and back again
            change -= take(fromSacks, key, change, 60); // fetched, not dropped
            change -= take(announced, key, change, ANNOUNCED_TICKS);
            if (change > 0 && counted(type, key)) {
                pending.add(new Pending(key, change, type, tier, clock, true));
            }
        }

        long time = System.currentTimeMillis();
        for (Unique item : unseen) {
            if (item.dated() && time - item.made() > FRESH_MILLIS) continue; // an old item, not a drop
            if (take(removed, item.key(), 1, REISSUED_TICKS) > 0 || take(announced, item.key(), 1, ANNOUNCED_TICKS) > 0
                    || !counted(type, item.key())) continue;
            if (item.dated()) activity();
            pending.add(new Pending(item.key(), 1, type, tier, clock, !item.dated()));
        }
    }

    private static long take(Map<String, long[]> from, String key, long upTo, int withinTicks) {
        long[] held = from.get(key);
        if (held == null || upTo <= 0 || clock - held[1] > withinTicks) return 0;
        long taken = Math.min(held[0], upTo);
        held[0] -= taken;
        if (held[0] <= 0) from.remove(key);
        return taken;
    }

    private static boolean counted(SlayerType t, String key) {
        for (var drop : SlayerDrops.of(t)) if (drop.key().equals(key)) return !drop.name().endsWith(" Shard");
        return false;
    }

    private static void count(Map<String, Long> into, List<Unique> uniques, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = data == null ? null : data.copyTag();
        String key = tag == null ? null : priceKey(tag);
        if (key == null) key = keyByName(TextUtil.stripColor(stack.getHoverName().getString()));
        if (key == null) return;
        into.merge(key, (long) stack.getCount(), Long::sum);
        if (tag == null) return;
        String uuid = tag.getStringOr("uuid", "");
        if (!uuid.isEmpty()) {
            uniques.add(new Unique(key, uuid, tag.contains("timestamp"), tag.getLongOr("timestamp", 0L)));
        }
    }

    private static String keyByName(String name) {
        if (type == null) return null;
        for (var drop : SlayerDrops.of(type)) if (drop.name().equalsIgnoreCase(name)) return drop.key();
        return null;
    }

    private static String priceKey(CompoundTag tag) {
        String id = tag.getStringOr("id", "");
        if (id.isEmpty()) return null;
        if (id.equals("ENCHANTED_BOOK")) {
            CompoundTag enchants = tag.getCompoundOrEmpty("enchantments");
            for (String name : enchants.keySet()) {
                return "ENCHANTMENT_" + name.toUpperCase(Locale.ROOT) + "_" + enchants.getIntOr(name, 0);
            }
            return null;
        }
        if (id.equals("RUNE") || id.equals("UNIQUE_RUNE")) {
            CompoundTag runes = tag.getCompoundOrEmpty("runes");
            for (String name : runes.keySet()) return "RUNE-" + name + "-" + runes.getIntOr(name, 0);
            return null;
        }
        if (id.equals("PET")) {
            try {
                JsonObject pet = JsonParser.parseString(tag.getStringOr("petInfo", "")).getAsJsonObject();
                return "PET-" + pet.get("type").getAsString() + "-" + pet.get("tier").getAsString();
            } catch (RuntimeException e) {
                return null;
            }
        }
        return id;
    }

    private static void flush() {
        for (Iterator<Pending> it = pending.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            if (clock - p.at < HOLD_TICKS) continue;
            it.remove();
            commit(p);
        }
    }

    private static void flushAll() {
        pending.forEach(SlayerProfit::commit);
        pending.clear();
    }

    private static void commit(Pending p) {
        if (p.count <= 0 || p.needsKill && lastKill < p.at - KILL_TICKS) return;
        SlayerProfitStore.record(p.type, p.tier, t -> t.drops.merge(p.key, p.count, Long::sum));
    }

    // ── Chat ──────────────────────────────────────────────────────────────────

    public static void onChat(Component message) {
        if (!anyEnabled()) return;
        String clean = TextUtil.stripColor(message.getString()).trim();
        if (clean.equals("SLAYER QUEST STARTED!")) {
            startedAt = clock;
        } else if (clean.startsWith("[Sacks] ")) {
            Matcher window = SACK_WINDOW.matcher(clean);
            int covers = (window.find() ? Integer.parseInt(window.group(1)) : 30) * 20 + SACK_SLACK_TICKS;
            if (questWithin(covers) && clock - lastInArea <= covers && clock - lastKill <= covers
                    && clock - sackMenuAt > 700) onSacks(message);
        } else if (clean.startsWith("Moved ")) {
            Matcher m = FROM_SACKS.matcher(clean);
            if (m.find()) onFetched(m.group(2), Long.parseLong(m.group(1).replace(",", "")));
        } else if (clean.contains(" DROP! ") && TextUtil.hasNoColon(clean) && questWithin(QUEST_GRACE_TICKS)
                && clock - lastInArea <= LEFT_AREA_TICKS) {
            onRareDrop(clean);
        }
    }

    private static void onRareDrop(String clean) {
        for (var drop : SlayerDrops.of(type)) {
            boolean shard = drop.name().endsWith(" Shard");
            if (!shard && !drop.key().endsWith("_FRAGMENT") || !clean.contains(drop.name())) continue;
            Matcher several = Pattern.compile("([\\d,]+)x " + Pattern.quote(drop.name())).matcher(clean);
            long amount = several.find() ? Long.parseLong(several.group(1).replace(",", "")) : 1;
            commit(new Pending(drop.key(), amount, type, tier, clock, false));
            if (!shard) alreadyCounted(drop.key(), amount);
            return;
        }
    }

    private static void alreadyCounted(String key, long amount) {
        long left = amount - cancelPending(key, amount); // it may have been seen arriving first
        if (left <= 0) return;
        long[] held = announced.computeIfAbsent(key, k -> new long[2]);
        if (clock - held[1] > ANNOUNCED_TICKS) held[0] = 0;
        held[0] += left;
        held[1] = clock;
    }

    private static long cancelPending(String key, long upTo) {
        long left = upTo;
        for (Pending p : pending) {
            if (!p.key.equals(key) || left <= 0) continue;
            long cancel = Math.min(p.count, left);
            p.count -= cancel;
            left -= cancel;
        }
        return upTo - left;
    }

    private static void onFetched(String name, long amount) {
        for (SlayerType t : SlayerType.values()) {
            for (var drop : SlayerDrops.of(t)) {
                if (!drop.name().equalsIgnoreCase(name)) continue;
                String key = drop.key();
                long left = amount - cancelPending(key, amount); // already seen arriving
                if (left > 0) fromSacks.put(key, new long[]{ left, clock });
                return;
            }
        }
    }

    private static void onSacks(Component message) {
        Set<String> hovers = new LinkedHashSet<>();
        collectHovers(message, hovers);
        for (String hover : hovers) {
            if (!hover.startsWith("Added")) continue;
            for (String line : hover.split("\n")) {
                Matcher m = SACK_LINE.matcher(line);
                if (!m.find()) continue;
                String name = m.group(2).replaceAll("^[^A-Za-z0-9]+", "").trim();
                long amount = Long.parseLong(m.group(1).replace(",", ""));
                for (var drop : SlayerDrops.of(type)) {
                    if (!drop.name().equalsIgnoreCase(name)) continue;
                    long unannounced = amount - take(announced, drop.key(), amount, ANNOUNCED_TICKS);
                    commit(new Pending(drop.key(), unannounced, type, tier, clock, false));
                    break;
                }
            }
        }
    }

    private static void collectHovers(Component part, Set<String> into) {
        if (part.getStyle().getHoverEvent() instanceof HoverEvent.ShowText(Component text)) {
            into.add(TextUtil.stripColor(text.getString()));
        }
        for (Component child : part.getSiblings()) collectHovers(child, into);
    }
}
