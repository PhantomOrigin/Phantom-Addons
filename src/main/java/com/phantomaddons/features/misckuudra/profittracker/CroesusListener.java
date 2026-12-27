package com.phantomaddons.features.misckuudra.profittracker;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.PhantomAddons;
import com.phantomaddons.utils.KuudraTierDetector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CroesusListener {

    public static boolean isCroesusMain(AbstractContainerScreen<?> screen) {
        String title = stripColor(screen.getTitle().getString()).toLowerCase();
        return title.contains("croesus") || title.contains("vesuvius");
    }

    public static boolean isKuudraChest(AbstractContainerScreen<?> screen) {
        String title = stripColor(screen.getTitle().getString()).toLowerCase();
        return title.contains("kuudra -") || title.contains("paid chest") || title.contains("free chest");
    }

    public static boolean isFreeChest(AbstractContainerScreen<?> screen) {
        String title = stripColor(screen.getTitle().getString()).toLowerCase();
        return title.contains("free chest");
    }

    private static final int AQUA_HIGHLIGHT  = 0x6600FFFF;
    private static final int GREEN_HIGHLIGHT = 0x6600FF44;

    private static final String[] EXPENSIVE_REROLL_ITEM_NAMES = {
        "tentacle dye", "hellstorm wand", "tormentor", "ananke feather", "burning kuudra core"
    };

    public static boolean hasExpensiveRerollBlockItem(AbstractContainerScreen<?> screen) {
        var slots = screen.getMenu().slots;
        for (int i = REWARD_SLOT_START; i <= REWARD_SLOT_END && i < slots.size(); i++) {
            ItemStack stack = slots.get(i).getItem();
            if (stack.isEmpty()) continue;
            String name = stripColor(stack.getDisplayName().getString()).toLowerCase();

            for (String key : EXPENSIVE_REROLL_ITEM_NAMES) {
                if (name.contains(key)) return true;
            }
            if (name.contains("crimson essence") && (name.contains("10,000") || name.contains("10000"))) {
                return true;
            }
            if (name.contains("enchanted book")) {
                for (String l : getLore(stack)) {
                    if (stripColor(l).toLowerCase().contains("fatal tempo")) return true;
                }
            }
        }
        return false;
    }

    public static boolean isUnopenedChest(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;

        String name = stripColor(stack.getDisplayName().getString()).toLowerCase();
        if (!name.contains("kuudra's hollow")) return false;

        List<String> lore = getLore(stack);
        for (String line : lore) {
            String l = stripColor(line).toLowerCase();
            if (l.contains("no more chests to open!"))
                return false;
            if (l.contains("chests expire in"))
                return true;
        }
        PhantomAddons.LOGGER.warn("[PhantomAddons] Reached end of `isUnopenedChest` without knowing if the chest can still be open. Please report this as a bug.");
        PhantomAddons.LOGGER.warn("[PhantomAddons] name = {name}, lore: {lore}");
        return false;
    }

    public record ChestAnalysis(
        long itemsValue,
        long attributeValue,
        long essenceValue,
        long totalValue,
        boolean canReroll,
        boolean rerollProfit,      // true if rerolling is estimated to be profitable
        boolean wheelOfFate,       // true if Wheel of Fate on an item is recommended
        int rerollSlotIndex,       // GUI slot index of the kismet feather (or -1)
        int wheelSlotIndex,        // GUI slot index of the wheel-of-fate item (or -1)
        boolean kismetAlreadyUsed, // chest lore says "already rerolled this chest"
        boolean wheelAlreadyUsed,  // chest lore says "already rerolled this shard"
        int detectedTier,          // tier read from "Cost: X Kuudra Key" lore (0 if not found)
        java.util.Map<PhantomConfig.PriceMode, long[]> byMode // {items, attribute, essence} under each way of pricing
    ) {}

    public static final int REWARD_SLOT_START = 11;
    public static final int REWARD_SLOT_END   = 15; // inclusive

    private static PhantomConfig.PriceMode pricingAs; // null for the one the player has picked

    private static PhantomConfig.PriceMode priceMode() {
        return pricingAs != null ? pricingAs : PhantomConfig.getKuudraPriceMode();
    }

    static <T> T pricedAs(PhantomConfig.PriceMode mode, java.util.function.Supplier<T> work) {
        PhantomConfig.PriceMode before = pricingAs;
        pricingAs = mode;
        try {
            return work.get();
        } finally {
            pricingAs = before;
        }
    }

    public static ChestAnalysis analyseChest(AbstractContainerScreen<?> screen) {
        var byMode = new java.util.EnumMap<PhantomConfig.PriceMode, long[]>(PhantomConfig.PriceMode.class);
        for (PhantomConfig.PriceMode mode : PhantomConfig.PriceMode.values()) {
            ChestAnalysis a = pricedAs(mode, () -> analyse(screen, java.util.Map.of()));
            byMode.put(mode, new long[]{ a.itemsValue(), a.attributeValue(), a.essenceValue() });
        }
        return analyse(screen, byMode);
    }

    private static ChestAnalysis analyse(AbstractContainerScreen<?> screen,
                                         java.util.Map<PhantomConfig.PriceMode, long[]> byMode) {
        var slots = screen.getMenu().slots;
        long itemsValue     = 0;
        long attributeValue = 0;
        long essenceValue   = 0;
        long rerollableAttributeValue = 0;
        boolean canReroll          = false;
        boolean kismetAlreadyUsed  = false;
        boolean wheelAlreadyUsed  = false;
        int rerollSlot             = -1;
        int wheelSlot              = -1;
        int detectedTier           = 0;

        int chestSlots = Math.max(0, slots.size() - 36);

        int bottomRowStart = Math.max(0, chestSlots - 9);
        for (int i = 0; i < chestSlots; i++) {
            ItemStack stack = slots.get(i).getItem();
            if (stack.isEmpty()) continue;
            String name = stripColor(stack.getDisplayName().getString()).toLowerCase();
            List<String> lore = getLore(stack);

            if (i >= bottomRowStart) {
                if (name.contains("kismet") || name.contains("reroll")) {
                    rerollSlot = i;
                    canReroll = true;
                    for (String l : lore) {
                        String sl = stripColor(l).toLowerCase();
                        if (sl.contains("already rerolled this shard") || sl.contains("already had its shards rerolled")) {
                            canReroll = false;
                            wheelAlreadyUsed = true;
                        }
                        if (sl.contains("cannot be rerolled") || sl.contains("already rerolled this chest")) {
                            canReroll = false;
                            kismetAlreadyUsed = true;
                        }
                    }
                } else if (name.contains("wheel of fate") || (name.contains("wheel") && name.contains("fate"))) {
                    wheelSlot = i;
                }
            }

            if (detectedTier == 0) {
                for (String l : lore) {
                    int t = tierFromKeyLore(stripColor(l).toLowerCase());
                    if (t > 0) { detectedTier = t; break; }
                }
            }
        }

        for (int i = REWARD_SLOT_START; i <= REWARD_SLOT_END && i < slots.size(); i++) {
            ItemStack stack = slots.get(i).getItem();
            if (stack.isEmpty()) continue;
            if (i == rerollSlot || i == wheelSlot) continue;

            String rawName = stack.getDisplayName().getString();
            String name    = stripColor(rawName).toLowerCase().trim();
            List<String> lore = getLore(stack);

            String armorId = KuudraDrops.armorIdForName(name);
            if (armorId != null) {
                if (PhantomConfig.isProfitArmorSalvage()) {
                    int stars   = KuudraDrops.countStars(rawName);
                    int essence = KuudraDrops.salvageEssence(armorId, stars);
                    double essencePrice = bazaarSellPrice(KuudraDrops.CRIMSON_ESSENCE);
                    double salvageMult = PhantomConfig.getSalvageEssenceMultiplier();
                    long val = (long)(essence * essencePrice * salvageMult);
                    itemsValue += val;
                } else {
                    double price = binPrice(armorId);
                    if (price > 0) itemsValue += (long)price;
                }
                continue;
            }

            String weaponId = KuudraDrops.weaponIdForName(name);
            if (weaponId != null) {
                double price;
                if (PhantomConfig.isProfitArmorSalvage() && KuudraDrops.SALVAGEABLE_WEAPON_IDS.contains(weaponId)) {
                    int stars   = KuudraDrops.countStars(rawName);
                    int essence = KuudraDrops.salvageEssence(weaponId, stars);
                    double essencePrice = bazaarSellPrice(KuudraDrops.CRIMSON_ESSENCE);
                    double salvageMult = PhantomConfig.getSalvageEssenceMultiplier();
                    price = essence * essencePrice * salvageMult;
                } else if (KuudraDrops.AH_WEAPON_IDS.contains(weaponId)) {
                    price = binPrice(weaponId);
                } else {
                    price = bazaarSellPrice(weaponId);
                }
                if (price > 0) itemsValue += (long)price;
                continue;
            }

            if (name.contains("shard")) {
                String shardId = KuudraDrops.attributeShardId(rawName, lore);
                if (shardId != null) {
                    double price = bazaarSellPrice(shardId);
                    if (price > 0) {
                        attributeValue += (long) price;
                        if (i == REWARD_SLOT_START || i == REWARD_SLOT_START + 1) {
                            rerollableAttributeValue += (long) price;
                        }
                    }
                }
                continue;
            }

            if (name.contains("enchanted book")) {
                long val = enchantedBookValue(lore);
                if (val > 0) itemsValue += val;
                continue;
            }

            if (name.contains("kuudra teeth") || name.contains("kuudra tooth")) {
                int count = stack.getCount();
                if (count <= 0) count = parseQuantity(name);
                double price = bazaarSellPrice(KuudraDrops.KUUDRA_TEETH);
                long val = price > 0 ? (long)(count * price) : 0;
                if (price > 0) itemsValue += val;
                continue;
            }

            if (name.contains("kuudra tentacle")) {
                int count = stack.getCount();
                if (count <= 0) count = parseQuantity(name);
                double price = bazaarSellPrice(KuudraDrops.KUUDRA_TENTACLE);
                long val = price > 0 ? (long)(count * price) : 0;
                if (price > 0) itemsValue += val;
                continue;
            }

            if (name.contains("heavy pearl")) {
                int count = stack.getCount();
                if (count <= 0) count = parseQuantity(name);
                double price = bazaarSellPrice(KuudraDrops.HEAVY_PEARL);
                long val = price > 0 ? (long)(count * price) : 0;
                if (price > 0) itemsValue += val;
                continue;
            }

            if (name.contains("crimson essence") || (name.contains("essence") && !name.contains("shard"))) {
                int count = parseQuantity(name);
                if (count <= 1) count = stack.getCount();
                double price = bazaarSellPrice(KuudraDrops.CRIMSON_ESSENCE);
                double petMult = PhantomConfig.getKuudraPetEssenceMultiplier();
                long val = price > 0 ? (long)(count * price * petMult) : 0;
                if (price > 0) essenceValue += val;
                continue;
            }

            if (name.contains("wheel of fate") || (name.contains("wheel") && name.contains("fate"))) {
                int count = stack.getCount();
                double price = binPrice(KuudraDrops.WHEEL_OF_FATE);
                long val = price > 0 ? (long)(count * price) : 0;
                if (price > 0) itemsValue += val;
                continue;
            }

            if (name.contains("tentacle dye")) {
                double price = binPrice(KuudraDrops.TENTACLE_DYE);
                if (price > 0) itemsValue += (long) price;
                continue;
            }

            if (name.contains("travel scroll")) {
                double price = binPrice(KuudraDrops.DUSTY_TRAVEL_SCROLL);
                if (price > 0) itemsValue += (long) price;
                continue;
            }
        }

        long totalValue = itemsValue + attributeValue + essenceValue;

        boolean rerollProfit = false;
        if (canReroll && detectedTier >= 1 && detectedTier <= 5) {
            double kismetCost = bazaarBuyPrice(KuudraDrops.KISMET_FEATHER);
            double expectedChestValue = KuudraLootTables.expectedChestValue(detectedTier);
            rerollProfit = kismetCost > 0 && expectedChestValue > 0
                    && expectedChestValue > totalValue + kismetCost;
            logRerollDebug(expectedChestValue, kismetCost, totalValue, rerollProfit);
        }

        boolean useWheel = false;
        if (!rerollProfit && wheelSlot >= 0 && rerollableAttributeValue > 0 && detectedTier >= 1 && detectedTier <= 5) {
            double wheelCost = binPrice(KuudraDrops.WHEEL_OF_FATE);
            double expectedShardValue = 2.0 * KuudraLootTables.expectedAttributeSlotValue(detectedTier);
            useWheel = wheelCost > 0 && expectedShardValue > 0
                    && expectedShardValue > rerollableAttributeValue + wheelCost;
        }

        return new ChestAnalysis(
            itemsValue, attributeValue, essenceValue, totalValue,
            canReroll, rerollProfit, useWheel, rerollSlot, wheelSlot,
            kismetAlreadyUsed, wheelAlreadyUsed, detectedTier, byMode
        );
    }

    private static long lastRerollDebugLogMs = 0L;
    private static final long REROLL_DEBUG_LOG_INTERVAL_MS = 2000L;

    private static void logRerollDebug(double expectedChestValue, double kismetCost, long totalValue, boolean rerollProfit) {
        if (pricingAs != null || !PhantomConfig.isDeveloperFeaturesEnabled()) return;
        long now = System.currentTimeMillis();
        if (now - lastRerollDebugLogMs < REROLL_DEBUG_LOG_INTERVAL_MS) return;
        lastRerollDebugLogMs = now;
        PhantomAddons.LOGGER.info(
                "[RerollCalc] expectedChestValue={} kismetCost={} currentChestValue={} reroll={}",
                expectedChestValue, kismetCost, totalValue, rerollProfit);
    }

    public static long calculateKeyCost(int tier) {
        if (tier < 1 || tier > 5) return 0;
        KuudraDrops.KeyRecipe recipe = KuudraDrops.KEY_RECIPES[tier];
        if (recipe == null) return 0;

        boolean mage = PhantomConfig.isProfitFactionMage();
        String mainItem = mage ? recipe.mageItem() : recipe.barbItem();
        int    mainAmt  = mage ? recipe.mageAmt()  : recipe.barbAmt();

        double mainPrice  = bazaarBuyPrice(mainItem);
        double extraPrice = recipe.extraItem() != null ? bazaarBuyPrice(recipe.extraItem()) : 0;

        return (long)(mainAmt * mainPrice + recipe.extraAmt() * extraPrice) + recipe.fixedCoinCost();
    }

    public static double bazaarSellPrice(String id) {
        PhantomConfig.PriceMode mode = priceMode();
        double p = mode == PhantomConfig.PriceMode.NPC ? PriceCache.getNpc(id)
                : mode == PhantomConfig.PriceMode.INSTA_SELL ? PriceCache.getBazaarSell(id) : PriceCache.getBazaarBuy(id);
        return p > 0 ? p : 0;
    }

    static double binPrice(String id) {
        return priceMode() == PhantomConfig.PriceMode.NPC ? PriceCache.getNpc(id) : PriceCache.getBin(id);
    }

    public static double bazaarBuyPrice(String id) {
        double p = priceMode() == PhantomConfig.PriceMode.NPC ? PriceCache.getNpc(id)
                : PhantomConfig.isProfitBazaarInstaBuy()
                ? PriceCache.getBazaarBuy(id) : PriceCache.getBazaarSell(id);
        return p > 0 ? p : 0;
    }

    private static final Pattern QUANTITY_PATTERN = Pattern.compile("x(\\d+)", Pattern.CASE_INSENSITIVE);

    static int parseQuantity(String strippedName) {
        Matcher m = QUANTITY_PATTERN.matcher(strippedName);
        int qty = 0;
        while (m.find()) qty = Integer.parseInt(m.group(1));
        return qty > 0 ? qty : 1;
    }

    private static final java.util.Map<String, String> BOOK_NAME_ALIASES = java.util.Map.of(
            "strong vitality", "STRONG_MANA",
            "hardened vitality", "HARDENED_MANA",
            "vivacious vitality", "FEROCIOUS_MANA",
            "vampiric vitality", "MANA_VAMPIRE");

    private static long enchantedBookValue(List<String> lore) {
        boolean isUltimate = false;
        for (String line : lore) {
            if (stripColor(line).toLowerCase().contains("only have 1 ultimate enchantment")) {
                isUltimate = true;
                break;
            }
        }

        for (String line : lore) {
            String stripped = stripColor(line).trim();
            if (stripped.isEmpty()) continue;
            int lastSpace = stripped.lastIndexOf(' ');
            if (lastSpace < 1) continue;
            String levelStr = stripped.substring(lastSpace + 1);
            String enchName = stripped.substring(0, lastSpace).trim();
            if (enchName.isEmpty()) continue;
            int level = romanToArabic(levelStr);
            if (level <= 0) {
                try { level = Integer.parseInt(levelStr); } catch (NumberFormatException ignored) {}
            }
            if (level <= 0) continue;
            String namePart = BOOK_NAME_ALIASES.getOrDefault(enchName.toLowerCase(), enchName.toUpperCase().replace(' ', '_'));
            String ultimateId = "ENCHANTMENT_ULTIMATE_" + namePart + "_" + level;
            String normalId = "ENCHANTMENT_" + namePart + "_" + level;
            double price = bazaarSellPrice(isUltimate ? ultimateId : normalId);
            if (price <= 0) price = bazaarSellPrice(isUltimate ? normalId : ultimateId);
            if (price > 0) return (long) price;
        }
        return 0;
    }

    private static int romanToArabic(String s) {
        return switch (s.toUpperCase()) {
            case "I"    -> 1; case "II"   -> 2; case "III"  -> 3;
            case "IV"   -> 4; case "V"    -> 5; case "VI"   -> 6;
            case "VII"  -> 7; case "VIII" -> 8; case "IX"   -> 9; case "X" -> 10;
            default -> 0;
        };
    }

    static int tierFromKeyLore(String lowerStripped) {
        if (lowerStripped.contains("infernal kuudra key")) return 5;
        if (lowerStripped.contains("fiery kuudra key"))    return 4;
        if (lowerStripped.contains("burning kuudra key"))  return 3;
        if (lowerStripped.contains("hot kuudra key"))      return 2;
        if (lowerStripped.contains("basic kuudra key"))    return 1;
        return 0;
    }

    private static String stripColor(String s) { return KuudraDrops.stripColor(s); }
    public  static String stripColorStatic(String s) { return KuudraDrops.stripColor(s); }

    private static List<String> getLore(ItemStack stack) {
        List<String> lines = new ArrayList<>();
        if (stack.isEmpty()) return lines;
        var tag = stack.getComponents().get(net.minecraft.core.component.DataComponents.LORE);
        if (tag != null) {
            tag.lines().forEach(c -> lines.add(c.getString()));
        }
        return lines;
    }

    private CroesusListener() {}
}
