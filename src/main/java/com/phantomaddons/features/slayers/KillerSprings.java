package com.phantomaddons.features.slayers;

import com.mojang.authlib.properties.Property;
import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.AABB;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class KillerSprings {

    static final String SPRING_SKIN = "77f7a7bc8ac86f23ca7bf98afeb76960227e1832fe209a3026f6ceb8bde74f54";
    static final String ICHOR_SKIN  = "c0340923a6de4825a176813d133503eff186db0896e32b6704928c2a2bf68422";
    static final String CLOTGOYLE_SKIN = "5ee935b15a187c233e4d173ee621c162a2891c5758250b171cd36cb72cab632";
    private static final Pattern SKIN_URL = Pattern.compile("/texture/([0-9a-f]+)");
    private static final double RANGE = 20.0;

    private static List<AABB> springs = List.of();
    private static List<AABB> ichor = List.of();

    private KillerSprings() {}

    public static List<AABB> boxes() { return springs; }

    public static List<AABB> ichorBoxes() { return ichor; }

    public static void reset() {
        springs = List.of();
        ichor = List.of();
    }

    public static void tick(Minecraft mc) {
        boolean wantSprings = PhantomConfig.isSlayerSpringHighlightEnabled() || PhantomConfig.isSlayerSpringTracerEnabled();
        boolean wantIchor = PhantomConfig.isSlayerIchorHighlightEnabled();
        List<VampireFight.Boss> bosses = VampireFight.bosses();
        if (mc.level == null || mc.player == null || !(wantSprings || wantIchor) || bosses.isEmpty()) {
            reset();
            return;
        }

        List<AABB> found = new ArrayList<>();
        List<AABB> blood = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || !nearAny(stand, bosses)) continue;
            for (EquipmentSlot slot : new EquipmentSlot[] { EquipmentSlot.HEAD, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND }) {
                String skin = skin(stand.getItemBySlot(slot));
                if (wantSprings && SPRING_SKIN.equals(skin)) found.add(skullBox(stand, slot));
                else if (wantIchor && ICHOR_SKIN.equals(skin)) blood.add(skullBox(stand, slot));
                else continue;
                break;
            }
        }

        double eye = mc.player.getEyeY();
        found.sort(Comparator.comparingDouble(b -> Math.abs(b.getCenter().y - eye)));
        List<AABB> kept = new ArrayList<>();
        for (AABB box : found) {
            boolean sameColumn = false;
            for (AABB other : kept) {
                if (Math.abs(box.getCenter().x - other.getCenter().x) <= 1.0
                        && Math.abs(box.getCenter().z - other.getCenter().z) <= 1.0) {
                    sameColumn = true;
                    break;
                }
            }
            if (!sameColumn) kept.add(box);
        }
        springs = kept;
        ichor = blood;
    }

    private static boolean nearAny(ArmorStand stand, List<VampireFight.Boss> bosses) {
        for (VampireFight.Boss boss : bosses) {
            if (stand.position().distanceToSqr(boss.position()) <= RANGE * RANGE) return true;
        }
        return false;
    }

    private static AABB skullBox(ArmorStand stand, EquipmentSlot slot) {
        double y = stand.getY() + skullHeight(stand, slot);
        return new AABB(stand.getX() - 0.35, y - 0.35, stand.getZ() - 0.35,
                stand.getX() + 0.35, y + 0.35, stand.getZ() + 0.35);
    }

    static double skullHeight(ArmorStand stand, EquipmentSlot slot) {
        double height = slot == EquipmentSlot.HEAD ? 1.75 : 1.1;
        return stand.isSmall() ? height * 0.5 : height;
    }

    static String skin(ItemStack stack) {
        ResolvableProfile profile = stack.isEmpty() ? null : stack.get(DataComponents.PROFILE);
        if (profile == null) return null;
        for (Property texture : profile.partialProfile().properties().get("textures")) {
            try {
                Matcher m = SKIN_URL.matcher(new String(Base64.getDecoder().decode(texture.value()), StandardCharsets.UTF_8));
                if (m.find()) return m.group(1);
            } catch (IllegalArgumentException ignored) {}
        }
        return null;
    }
}
