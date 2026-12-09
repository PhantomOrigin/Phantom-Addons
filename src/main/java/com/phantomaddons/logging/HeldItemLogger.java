package com.phantomaddons.logging;

import com.phantomaddons.PhantomAddons;
import com.phantomaddons.features.pv.PvGear;
import com.phantomaddons.phase.KuudraPhaseTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class HeldItemLogger {

    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };
    private static final String[] ARMOR_NAMES = { "head", "chest", "legs", "feet" };
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final DateTimeFormatter FILE = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private static boolean enabled = false;
    private static boolean active = false;
    private static BufferedWriter writer = null;
    private static final Map<UUID, String> lastHeld = new HashMap<>();

    private HeldItemLogger() {}

    public static void setEnabled(boolean value) {
        enabled = value;
        if (!value) end();
    }

    public static boolean isEnabled() { return enabled; }

    public static void tick(Minecraft client) {
        if (!enabled || client.level == null || client.player == null || !inScope()) {
            end();
            return;
        }
        if (!active) begin();
        if (!active) return;

        for (Player p : client.level.players()) {
            if (!isRealPlayer(p)) continue;
            ItemStack held = p.getMainHandItem();
            String now = describe(held);
            if (now.equals(lastHeld.put(p.getUUID(), now))) continue;
            write("HELD ", p, held);
        }
    }

    public static void onSwing(Player player) {
        if (!active || !isRealPlayer(player)) return;
        write("SWING", player, player.getMainHandItem());
    }

    public static void reset() { end(); }

    private static boolean inScope() {
        KuudraPhaseTracker.Phase phase = KuudraPhaseTracker.getPhase();
        return phase == KuudraPhaseTracker.Phase.SKIP || phase == KuudraPhaseTracker.Phase.BOSS;
    }

    private static boolean isRealPlayer(Player p) {
        return p.getUUID().version() == 4;
    }

    private static void write(String kind, Player p, ItemStack held) {
        StringBuilder armor = new StringBuilder();
        for (int i = 0; i < ARMOR.length; i++) {
            if (i > 0) armor.append("; ");
            armor.append(ARMOR_NAMES[i]).append(": ").append(describe(p.getItemBySlot(ARMOR[i])));
        }
        String line = String.format("%s %s | %s | %s | %s | armor -> %s",
                kind, LocalTime.now().format(TIME), KuudraPhaseTracker.getPhase(),
                p.getName().getString(), describe(held), armor);

        PhantomAddons.LOGGER.info("[HeldItem] {}", line);
        try {
            if (writer != null) {
                writer.write(line);
                writer.newLine();
                writer.flush();
            }
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("Failed writing held item log", e);
        }
    }

    private static String describe(ItemStack stack) {
        if (stack.isEmpty()) return "<empty>";
        String name = stack.getHoverName().getString();
        if (stack.get(DataComponents.CUSTOM_DATA) == null) {
            List<String> parts = new ArrayList<>();
            for (var type : stack.getComponents().keySet()) parts.add(String.valueOf(type));
            return name + " [NO custom_data; components: " + String.join(",", parts) + "]";
        }
        String id = PvGear.id(stack);
        CompoundTag enchants = PvGear.data(stack).getCompoundOrEmpty("enchantments");
        List<String> ultimates = new ArrayList<>();
        for (String key : enchants.keySet()) {
            if (key.startsWith("ultimate_")) ultimates.add(key + " " + enchants.getIntOr(key, 0));
        }
        return name + " [" + (id.isEmpty() ? "no id" : id) + "] ult=" + (ultimates.isEmpty() ? "none" : String.join(",", ultimates));
    }

    private static void begin() {
        try {
            Files.createDirectories(Paths.get("logs/held-items"));
            String path = "logs/held-items/" + LocalDateTime.now().format(FILE) + ".log";
            writer = Files.newBufferedWriter(Paths.get(path));
            active = true;
            lastHeld.clear();
            PhantomAddons.LOGGER.info("[PhantomAddons] Held item log started: {}", path);
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.sendSystemMessage(Component.literal("§f[PhantomAddons]§r §7Held item log: " + path));
            }
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("Failed to start held item log", e);
        }
    }

    private static void end() {
        if (!active) return;
        try {
            if (writer != null) writer.close();
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("Failed to close held item log", e);
        } finally {
            writer = null;
            active = false;
            lastHeld.clear();
        }
    }
}
