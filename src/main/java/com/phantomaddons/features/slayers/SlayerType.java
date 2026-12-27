package com.phantomaddons.features.slayers;

import java.util.Locale;
import java.util.Set;

public enum SlayerType {

    ZOMBIE("Revenant Horror", 0x55FF55, "Revenant Horror", "Atoned Horror"),
    SPIDER("Tarantula Broodfather", 0xFF5555, "Tarantula Broodfather", "Conjoined Brood"),
    WOLF("Sven Packmaster", 0xFF8A2B, "Sven Packmaster", "Packmaster"),
    ENDERMAN("Voidgloom Seraph", 0xB040FF, "Voidgloom Seraph"),
    BLAZE("Inferno Demonlord", 0xFFAA00, "Inferno Demonlord"),
    VAMPIRE("Riftstalker Bloodfiend", 0xFF3030, "Riftstalker Bloodfiend", "Bloodfiend");

    public final String displayName;
    public final int defaultColor;
    private final String[] names;

    SlayerType(String displayName, int defaultColor, String... names) {
        this.displayName = displayName;
        this.defaultColor = defaultColor;
        this.names = names;
    }

    public boolean matches(String text) {
        for (String name : names) if (text.contains(name)) return true;
        return false;
    }

    boolean doneIn(String area) {
        return switch (this) {
            case ZOMBIE -> Set.of("Graveyard", "Revenant Cave", "Crypts").contains(area);
            case SPIDER -> Set.of("Spider Mound", "Arachne's Burrow", "Arachne's Sanctuary", "Burning Desert").contains(area);
            case WOLF -> Set.of("Ruins", "Howling Cave", "Soul Cave", "Spirit Cave", "Restless Cave").contains(area);
            case ENDERMAN -> Set.of("Void Sepulture", "Zealot Bruiser Hideout", "Dragon's Nest").contains(area);
            case BLAZE -> Set.of("Stronghold", "The Wasteland", "Smoldering Tomb").contains(area);
            case VAMPIRE -> Set.of("Stillgore Chateau", "Oubliette").contains(area);
        };
    }

    static boolean isSlayerArea(String area) {
        for (SlayerType type : values()) if (type.doneIn(area)) return true;
        return false;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
