package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.utils.TextUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class FirePillar {

    private static final Pattern TAG = Pattern.compile("^(\\d+)s (\\d+) hits?$");
    private static final double RANGE = 30.0;

    private static String text;

    private FirePillar() {}

    public static String text() { return text; }

    public static void reset() {
        text = null;
    }

    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || !PhantomConfig.isSlayerFirePillar()
                || !SlayerQuest.fighting(SlayerType.BLAZE)) {
            reset();
            return;
        }
        Vec3 boss = SlayerTimer.bossPosition();
        if (boss == null) boss = mc.player.position();

        String found = null;
        double bestSq = RANGE * RANGE;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || stand.getCustomName() == null) continue;
            double sq = stand.position().distanceToSqr(boss);
            if (sq > bestSq) continue;
            Matcher m = TAG.matcher(TextUtil.stripColor(stand.getCustomName().getString()).trim());
            if (!m.matches()) continue;
            bestSq = sq;
            found = "Fire Pillar: \u00a7b" + m.group(1) + "s \u00a77(" + m.group(2) + " hits)";
        }
        text = found;
    }
}
