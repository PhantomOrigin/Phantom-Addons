package com.phantomaddons.features.slayers;

import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class SlayerDrops {

    private static final double COMMON_DROP = 100; // guaranteed from the boss, or from the mobs on the way
    private static final double UNLISTED = 50;     // no chance published, so just above the common drops
    private static final double PET = 0.01;        // none published either; placed just under the dyes

    record Drop(String key, String name, char color, double chance, long fallback) {
        
        String priceKey() {
            return switch (key) {
                case "ENCHANTED_BOOK_BUNDLE_QUANTUM" -> "ENCHANTMENT_QUANTUM_3";
                case "ENCHANTED_BOOK_BUNDLE_THE_ONE" -> "ENCHANTMENT_ULTIMATE_THE_ONE_4";
                default -> key;
            };
        }
    }

    private static final Map<SlayerType, List<Drop>> DROPS = new EnumMap<>(SlayerType.class);

    private SlayerDrops() {}

    static List<Drop> of(SlayerType type) { return DROPS.get(type); }

    private static Drop d(String key, String name, char color, double chance) {
        return new Drop(key, name, color, chance, 0);
    }

    private static void put(SlayerType type, Drop... drops) {
        DROPS.put(type, Arrays.stream(drops).sorted(Comparator.comparingDouble(Drop::chance)).toList());
    }

    static {
        put(SlayerType.ZOMBIE,
                d("REVENANT_FLESH", "Revenant Flesh", 'a', COMMON_DROP),
                d("FOUL_FLESH", "Foul Flesh", '9', 10),
                d("REVENANT_VISCERA", "Revenant Viscera", '9', 10),
                d("REVENANT_FRAGMENT", "Revenant Fragment", '5', 5),
                d("UNDEAD_CATALYST", "Undead Catalyst", '9', 1),
                d("REVENANT_CATALYST", "Revenant Catalyst", '5', 0.5),
                d("BEHEADED_HORROR", "Beheaded Horror", '5', 0.1),
                d("SCYTHE_BLADE", "Scythe Blade", '6', 0.2),
                d("SHARD_OF_THE_SHREDDED", "Shredded Sinew", '6', 0.1),
                d("WARDEN_HEART", "Warden Heart", '6', 0.02),
                d("ENCHANTMENT_SMITE_6", "Smite VI", '9', 0.25),
                d("ENCHANTMENT_SMITE_7", "Smite VII", '9', UNLISTED),
                d("RUNE-SNAKE-1", "Snake Rune I", '9', 0.15),
                d("RUNE-ZOMBIE_SLAYER-1", "Zombie Slayer Rune I", '9', 0.25),
                d("SEVERED_HAND", "Severed Hand", '6', 0.075),
                d("FESTERING_MAGGOT", "Festering Maggot", '5', 0.1),
                d("GOLDEN_POWDER", "Golden Powder", '5', UNLISTED),
                d("ROTTEN_FLESH", "Rotten Flesh", 'f', COMMON_DROP),
                d("GOLD_INGOT", "Gold Ingot", 'f', COMMON_DROP),
                d("PET-GHOUL-LEGENDARY", "Ghoul Pet", '6', PET),
                d("PET-GHOUL-EPIC", "Ghoul Pet", '5', PET),
                d("PET-GHOUL-COMMON", "Ghoul Pet", 'f', PET),
                d("DYE_MATCHA", "Matcha Dye", 'd', 0.001),
                d("SHARD_LAPIS_ZOMBIE", "Lapis Zombie Shard", 'f', UNLISTED),
                d("SHARD_SYCOPHANT", "Sycophant Shard", 'a', UNLISTED),
                d("SHARD_GOLDEN_GHOUL", "Golden Ghoul Shard", 'f', UNLISTED),
                d("SHARD_MINER_ZOMBIE", "Miner Zombie Shard", 'f', UNLISTED),
                d("SHARD_PARAGON", "Paragon Shard", '6', 0.2),
                d("SHARD_REVENANT", "Revenant Shard", '9', 1));
        put(SlayerType.SPIDER,
                d("TARANTULA_WEB", "Tarantula Web", 'a', COMMON_DROP),
                d("TARANTULA_SILK", "Tarantula Silk", '9', 5),
                d("TARANTULA_FRAGMENT", "Tarantula Fragment", '5', 5),
                d("TOXIC_ARROW_POISON", "Toxic Arrow Poison", 'a', 5),
                d("SPIDER_CATALYST", "Spider Catalyst", '9', 1),
                d("TARANTULA_CATALYST", "Tarantula Catalyst", '5', 0.5),
                d("RUNE-BITE-1", "Bite Rune I", '9', 0.25),
                d("FLY_SWATTER", "Fly Swatter", '5', 0.25),
                d("TARANTULA_TALISMAN", "Tarantula Talisman", '5', 0.25),
                d("DIGESTED_MOSQUITO", "Digested Mosquito", '6', 0.1),
                d("VIAL_OF_VENOM", "Vial of Venom", '5', 0.1),
                d("ENSNARED_SNAIL", "Ensnared Snail", '6', 0.075),
                d("SHRIVELED_WASP", "Shriveled Wasp", '6', 0.2),
                d("PRIMORDIAL_EYE", "Primordial Eye", '6', 0.02),
                d("ARACHNE_KEEPER_FRAGMENT", "Arachne's Calling", '9', UNLISTED),
                d("ENCHANTMENT_BANE_OF_ARTHROPODS_6", "Bane of Arthropods VI", '9', 0.25),
                d("RUNE-DARKNESS_WITHIN-1", "Darkness Within Rune I", '9', 0.25),
                d("SPIDERS_DEN_TOP_TRAVEL_SCROLL", "Travel Scroll to Spider's Den Top of Nest", '5', UNLISTED),
                d("BURNING_EYE", "Burning Eye", 'a', UNLISTED),
                d("STRING", "String", 'f', COMMON_DROP),
                d("SPIDER_EYE", "Spider Eye", 'f', COMMON_DROP),
                d("BONE", "Bone", 'f', COMMON_DROP),
                d("PET-TARANTULA-LEGENDARY", "Tarantula Pet", '6', PET),
                d("PET-TARANTULA-EPIC", "Tarantula Pet", '5', PET),
                d("PET-TARANTULA-COMMON", "Tarantula Pet", 'f', PET),
                d("DYE_BRICK_RED", "Brick Red Dye", 'd', 0.001),
                d("SHARD_FLAMING_SPIDER", "Flaming Spider Shard", 'a', UNLISTED),
                d("SHARD_VORACIOUS_SPIDER", "Voracious Spider Shard", 'f', UNLISTED),
                d("SHARD_PRIMORDIAL", "Primordial Shard", '6', 1),
                d("SHARD_PARAGON", "Paragon Shard", '6', 0.2),
                d("SHARD_ARACHNE", "Arachne Shard", '9', UNLISTED));
        put(SlayerType.WOLF,
                d("WOLF_TOOTH", "Wolf Tooth", 'a', COMMON_DROP),
                d("SVEN_FRAGMENT", "Sven Fragment", '5', 5),
                d("GOLDEN_TOOTH", "Golden Tooth", '9', 10),
                d("FURBALL", "Furball", '9', 1),
                d("POINTY_EYE", "Pointy Eye", '6', 0.075),
                d("HAMSTER_WHEEL", "Hamster Wheel", '9', 5),
                d("WEAK_WOLF_CATALYST", "Weak Wolf Catalyst", '9', UNLISTED),
                d("RUNE-SPIRIT-1", "Spirit Rune I", '9', 0.25),
                d("RUNE-COUTURE-1", "Couture Rune I", '9', 0.15),
                d("ENCHANTMENT_CRITICAL_6", "Critical VI", '9', 0.25),
                d("ENCHANTMENT_BUTCHER_6", "Butcher VI", '9', 0.25),
                d("RED_CLAW_EGG", "Red Claw Egg", '5', 0.2),
                d("GRIZZLY_BAIT", "Grizzly Salmon", '9', 0.1),
                d("OVERFLUX_CAPACITOR", "Overflux Capacitor", '5', 0.1),
                d("PLASMA_NUCLEUS", "Plasma Nucleus", '6', 0.02),
                d("SOUL_OF_THE_OMEGA", "Soul of the Omega", '6', 0.03),
                d("EVER_REGENERATING_HEART", "Ever Regenerating Heart", '6', 0.15),
                d("NATURE_SPIRIT", "Nature Spirit", '6', 0.075),
                d("BOWL_OF_FRESH_AIR", "Bowl of Fresh Air", '5', 0.1),
                d("SLAYENT_RING", "Slayen't Ring", '5', 0.15),
                d("WOLF_TALISMAN", "Wolf Talisman", 'a', UNLISTED),
                d("PARK_CAVE_TRAVEL_SCROLL", "Travel Scroll to Howling Cave", '9', UNLISTED),
                d("PET_ITEM_FORAGING_SKILL_BOOST_EPIC", "Epic Foraging Growth Boost", '5', UNLISTED),
                d("BONE", "Bone", 'f', COMMON_DROP),
                d("PET-HOUND-LEGENDARY", "Hound Pet", '6', PET),
                d("PET-HOUND-EPIC", "Hound Pet", '5', PET),
                d("PET-HOUND-COMMON", "Hound Pet", 'f', PET),
                d("DYE_CELESTE", "Celeste Dye", 'd', 0.001),
                d("SHARD_HOWLING_SPIRIT", "Howling Spirit Shard", 'f', UNLISTED),
                d("SHARD_SOUL_OF_THE_ALPHA", "Soul of the Alpha Shard", 'a', UNLISTED),
                d("SHARD_PACKMASTER", "Packmaster Shard", '6', 1),
                d("SHARD_PARAGON", "Paragon Shard", '6', 0.2));
        put(SlayerType.ENDERMAN,
                d("NULL_SPHERE", "Null Sphere", 'a', COMMON_DROP),
                d("NULL_ATOM", "Null Atom", '9', 5),
                d("VOIDGLOOM_FRAGMENT", "Voidgloom Fragment", '5', 5),
                d("TWILIGHT_ARROW_POISON", "Twilight Arrow Poison", 'a', 5),
                d("SUMMONING_EYE", "Summoning Eye", '5', 1),
                d("TRANSMISSION_TUNER", "Transmission Tuner", '5', 2.5),
                d("ENDSTONE_IDOL", "End Stone Idol", '6', 0.075),
                d("HAZMAT_ENDERMAN", "Hazmat Enderman", '6', 1),
                d("POCKET_ESPRESSO_MACHINE", "Pocket Espresso Machine", 'f', 0.5),
                d("SINFUL_DICE", "Sinful Dice", '5', 0.25),
                d("EXCEEDINGLY_RARE_ENDER_ARTIFACT_UPGRADER", "Exceedingly Rare Ender Artifact Upgrade", '6', 0.05),
                d("HANDY_BLOOD_CHALICE", "Handy Blood Chalice", 'f', 0.25),
                d("ETHERWARP_MERGER", "Etherwarp Merger", '5', 0.5),
                d("JUDGEMENT_CORE", "Judgement Core", '6', 0.075),
                d("ENDERMAN_CORTEX_REWRITER", "Enderman Cortex Rewriter", 'd', UNLISTED),
                d("PET_SKIN_ENDERMAN_SLAYER", "Void Conqueror Enderman Skin", '5', 0.25),
                d("ENCHANTMENT_ENDER_SLAYER_7", "Ender Slayer VII", '9', UNLISTED),
                d("ENCHANTMENT_MANA_STEAL_1", "Mana Steal I", '9', 2.5),
                d("ENCHANTMENT_SMARTY_PANTS_1", "Smarty Pants I", '9', 2),
                d("ENCHANTMENT_BIG_BRAIN_3", "Big Brain III", '9', 0.25),
                d("RUNE-DRAGON-1", "Dragon Rune I", '9', 0.5),
                d("RUNE-ENCHANT-1", "Enchant Rune I", '9', 0.075),
                d("RUNE-ENDERSNAKE-1", "Endersnake Rune I", '9', 0.25),
                d("ENDER_PEARL", "Ender Pearl", 'f', COMMON_DROP),
                d("ENCHANTED_ENDER_PEARL", "Enchanted Ender Pearl", 'a', COMMON_DROP),
                d("PET-ENDERMAN-LEGENDARY", "Enderman Pet", '6', PET),
                d("PET-ENDERMAN-EPIC", "Enderman Pet", '5', PET),
                d("PET-ENDERMAN-RARE", "Enderman Pet", '9', PET),
                d("PET-ENDERMAN-UNCOMMON", "Enderman Pet", 'a', PET),
                d("PET-ENDERMAN-COMMON", "Enderman Pet", 'f', PET),
                d("DYE_BYZANTIUM", "Byzantium Dye", 'd', 0.0004),
                d("SHARD_BRUISER", "Zealot Bruiser Shard", 'a', UNLISTED),
                d("SHARD_ZEALOT", "Zealot Shard", 'f', UNLISTED),
                d("SHARD_PARAGON", "Paragon Shard", '6', 0.1));
        put(SlayerType.BLAZE,
                d("DERELICT_ASHE", "Derelict Ashe", 'a', COMMON_DROP),
                d("BLAZE_ROD_DISTILLATE", "Blaze Rod Distillate", '9', 5),
                d("CRUDE_GABAGOOL_DISTILLATE", "Gabagool Distillate", '9', 5),
                d("MAGMA_CREAM_DISTILLATE", "Magma Cream Distillate", '9', 5),
                d("NETHER_STALK_DISTILLATE", "Nether Wart Distillate", '9', 5),
                d("ENCHANTED_BLAZE_POWDER", "Enchanted Blaze Powder", 'a', 5),
                d("BLAZE_ROD", "Blaze Rod", 'f', COMMON_DROP),
                d("INFERNO_FRAGMENT", "Inferno Fragment", '5', 5),
                d("BLAZE_ASHES", "Blaze Ashes", 'a', UNLISTED),
                d("MILLENIA_OLD_BLAZE_ASHES", "Millennia-Old Blaze Ashes", '9', UNLISTED),
                d("MANA_DISINTEGRATOR", "Mana Disintegrator", '9', 2.5),
                d("KELVIN_INVERTER", "Kelvin Inverter", '9', 2.5),
                d("ARCHFIEND_DICE", "Archfiend Dice", '5', 1),
                d("HIGH_CLASS_ARCHFIEND_DICE", "High Class Archfiend Dice", '6', 0.25),
                d("SCORCHED_BOOKS", "Scorched Books", 'd', 1),
                d("SCORCHED_POWER_CRYSTAL", "Scorched Power Crystal", '6', 2.5),
                d("CORRUPTED_NETHER_STAR", "Nether Star", '6', UNLISTED),
                d("ARROW_BUNDLE_MAGMA", "Bundle of Magma Arrows", '5', 5),
                d("FLAWED_OPAL_GEM", "Flawed Opal Gemstone", 'a', UNLISTED),
                d("FINE_OPAL_GEM", "Fine Opal Gemstone", '9', 2.5),
                new Drop("WISP_POTION", "Wisp's Ice-Flavored Water", 'f', 2.5, 20000),
                d("SWORD_OF_BAD_HEALTH", "Sword of Bad Health", 'a', UNLISTED),
                d("NETHERRACK_LOOKING_SUNSHADE", "Netherrack-Looking Sunshade", 'f', UNLISTED),
                d("WILSON_ENGINEERING_PLANS", "Wilson's Engineering Plans", '6', 0.1),
                d("ENCHANTMENT_FIRE_ASPECT_3", "Fire Aspect III", '9', UNLISTED),
                d("ENCHANTMENT_SHARPNESS_7", "Sharpness VII", '9', 0.05),
                d("ENCHANTMENT_SMOLDERING_1", "Smoldering I", '9', UNLISTED),
                d("ENCHANTMENT_SMOLDERING_6", "Smoldering VI", '9', 0.25),
                d("ENCHANTMENT_ULTIMATE_REITERATE_1", "Reiterate I", '9', 2),
                d("RUNE-FIERY_BURST-1", "Fiery Burst Rune I", '9', 0.25),
                d("RUNE-LAVATEARS-1", "Lavatears Rune I", '9', 2.5),
                d("DYE_CYCLAMEN", "Cyclamen Dye", 'd', 0.0004),
                d("DYE_FLAME", "Flame Dye", 'd', 0.0004),
                d("SHARD_BURNINGSOUL", "Inferno Demonlord Shard", '5', 2),
                d("SHARD_PARAGON", "Paragon Shard", '6', 0.1));
        put(SlayerType.VAMPIRE,
                d("COVEN_SEAL", "Coven Seal", 'a', COMMON_DROP),
                d("HEMOVIBE", "Hemovibe", 'a', COMMON_DROP),
                d("CHOCOLATE_CHIP", "Fang-tastic Chocolate Chip", '6', 7.5),
                d("BUBBA_BLISTER", "Bubba Blister", '6', 7.5),
                d("GUARDIAN_LUCKY_BLOCK", "Guardian Lucky Block", 'd', 5),
                d("MCGRUBBER_BURGER", "McGrubber's Burger", '5', 2.5),
                d("UNFANGED_VAMPIRE_PART", "Unfanged Vampire Part", '6', 1),
                d("VAMPIRIC_MELON", "Vampiric Melon", 'a', UNLISTED),
                new Drop("ENCHANTED_BOOK_BUNDLE_QUANTUM", "Quantum Book Bundle", 'a', 10, 15000),
                new Drop("ENCHANTED_BOOK_BUNDLE_THE_ONE", "The One Book Bundle", '6', 1.75, 90000),
                d("RUNE-SOULTWIST-1", "Soultwist Rune I", '9', 10),
                d("DYE_SANGRIA", "Sangria Dye", 'd', 0.02));
    }
}
