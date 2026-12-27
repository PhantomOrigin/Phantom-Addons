package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.utils.TextUtil;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BlazeAttunements {

    public static final float BASE_SCALE = 1.5f;

    public enum Attunement {
        ASHEN, SPIRIT, AURIC, CRYSTAL;

        public int color() {
            return switch (this) {
                case ASHEN -> PhantomConfig.getSlayerAshenColor();
                case SPIRIT -> PhantomConfig.getSlayerSpiritColor();
                case AURIC -> PhantomConfig.getSlayerAuricColor();
                case CRYSTAL -> PhantomConfig.getSlayerCrystalColor();
            };
        }

        private boolean pyro() { return this == ASHEN || this == AURIC; }
    }

    private record Shield(Attunement attunement, int hits) {}

    private static final Pattern SHIELD = Pattern.compile("\\b(ASHEN|SPIRIT|AURIC|CRYSTAL)\\s*\u2668\\s*(\\d+)");
    private static final Pattern ATTUNED = Pattern.compile("Attuned:\\s*(ASHEN|SPIRIT|AURIC|CRYSTAL)", Pattern.CASE_INSENSITIVE);
    private static final Pattern WRONG_DAGGER = Pattern.compile("Strike using the \\w+ attunement on your dagger!");
    private static final String REDUCED = "Your hit was reduced by Hellion Shield!";
    private static final double TARGET_RANGE = 10.0;

    private static final Map<Integer, Shield> shields = new HashMap<>();   // by the mob's entity id
    private static final Map<Integer, Integer> wearer = new HashMap<>();   // shield tag id to its mob's id
    private static List<Attunement> daggers = List.of();                   // what each of your daggers is on

    private BlazeAttunements() {}

    public static void reset() {
        shields.clear();
        wearer.clear();
        daggers = List.of();
    }

    static void tick(Minecraft mc) {
        boolean colours = PhantomConfig.isSlayerAttunementColours();
        boolean hud = PhantomConfig.isSlayerDaggerHud();
        if (mc.level == null || mc.player == null || !(colours || hud) || !SlayerQuest.fighting(SlayerType.BLAZE)) {
            reset();
            return;
        }
        readShields(mc);
        daggers = hud ? readDaggers(mc) : List.of();
    }

    private static void readShields(Minecraft mc) {
        List<LivingEntity> mobs = new ArrayList<>(DemonSpawnTimer.bodies());
        SlayerBosses.Boss mine = SlayerBosses.mine();
        if (mine != null && mine.kind == SlayerType.BLAZE && mine.entity != null) mobs.add(mine.entity);

        shields.clear();
        Map<Integer, Integer> seen = new HashMap<>();
        for (LivingEntity mob : mobs) {
            for (ArmorStand tag : mc.level.getEntitiesOfClass(ArmorStand.class, mob.getBoundingBox().inflate(0.3, 2.0, 0.3))) {
                if (tag.getCustomName() == null || seen.containsKey(tag.getId())) continue;
                Matcher m = SHIELD.matcher(TextUtil.stripColor(tag.getCustomName().getString()));
                if (!m.find()) continue;
                Integer known = wearer.get(tag.getId());
                LivingEntity owner = null;
                for (LivingEntity other : mobs) if (known != null && other.getId() == known) owner = other;
                if (owner == null) owner = ownerOf(tag, mobs);
                if (owner == null) continue;
                seen.put(tag.getId(), owner.getId());
                shields.put(owner.getId(), new Shield(Attunement.valueOf(m.group(1)), Integer.parseInt(m.group(2))));
            }
        }
        wearer.clear();
        wearer.putAll(seen);
    }

    private static LivingEntity ownerOf(ArmorStand tag, List<LivingEntity> mobs) {
        LivingEntity best = null;
        double bestSq = Double.MAX_VALUE;
        int bestGap = Integer.MAX_VALUE;
        for (LivingEntity mob : mobs) {
            double dx = mob.getX() - tag.getX(), dz = mob.getZ() - tag.getZ(), sq = dx * dx + dz * dz;
            if (sq > 2.25) continue;
            int gap = tag.getId() > mob.getId() ? tag.getId() - mob.getId() : Integer.MAX_VALUE;
            boolean together = Math.abs(sq - bestSq) < 0.09;
            if (best == null || (together ? gap < bestGap : sq < bestSq)) {
                best = mob;
                bestSq = sq;
                bestGap = gap;
            }
        }
        return best;
    }

    private static List<Attunement> readDaggers(Minecraft mc) {
        Inventory inventory = mc.player.getInventory();
        Map<Boolean, Attunement> found = new LinkedHashMap<>();   // one of each kind of dagger
        Attunement held = attunedTo(mc.player.getMainHandItem());
        for (int slot = 0; slot < 36; slot++) {
            Attunement on = attunedTo(inventory.getItem(slot));
            if (on != null) found.putIfAbsent(on.pyro(), on);
        }
        if (held != null) found.put(held.pyro(), held);

        List<Attunement> out = new ArrayList<>();
        if (found.containsKey(true)) out.add(found.get(true));
        if (found.containsKey(false)) out.add(found.get(false));
        return out;
    }

    private static Attunement attunedTo(ItemStack stack) {
        ItemLore lore = stack.isEmpty() ? null : stack.get(DataComponents.LORE);
        if (lore == null) return null;
        for (Component line : lore.lines()) {
            Matcher m = ATTUNED.matcher(TextUtil.stripColor(line.getString()));
            if (m.find()) return Attunement.valueOf(m.group(1).toUpperCase(java.util.Locale.ROOT));
        }
        return null;
    }

    public static int color(Entity entity) {
        if (shields.isEmpty() || !PhantomConfig.isSlayerAttunementColours()) return 0;
        Shield shield = shields.get(entity.getId());
        return shield == null ? 0 : 0xFF000000 | shield.attunement().color();
    }

    public static int tint(Entity entity) {
        if (!PhantomConfig.isSlayerAttunementTint()) return 0;
        int color = color(entity);
        if (color == 0) return 0;
        int r = 255 - (255 - ((color >> 16) & 0xFF)) * 3 / 4;
        int g = 255 - (255 - ((color >> 8) & 0xFF)) * 3 / 4;
        int b = 255 - (255 - (color & 0xFF)) * 3 / 4;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static Shield target(Minecraft mc) {
        if (mc.crosshairPickEntity != null && shields.containsKey(mc.crosshairPickEntity.getId())) {
            return shields.get(mc.crosshairPickEntity.getId());
        }
        Shield best = null;
        double bestSq = TARGET_RANGE * TARGET_RANGE;
        for (Map.Entry<Integer, Shield> entry : shields.entrySet()) {
            Entity mob = mc.level.getEntity(entry.getKey());
            if (mob == null) continue;
            double sq = mob.distanceToSqr(mc.player);
            if (sq <= bestSq) {
                bestSq = sq;
                best = entry.getValue();
            }
        }
        return best;
    }

    public static void register() {
        ClientReceiveMessageEvents.ALLOW_GAME.register((text, overlay) -> {
            if (!PhantomConfig.isSlayerHideDaggerMessages()) return true;
            String clean = TextUtil.stripColor(text.getString()).trim();
            return !clean.equals(REDUCED) && !WRONG_DAGGER.matcher(clean).matches();
        });

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("phantomaddons", "blaze_daggers"),
                (ctx, tc) -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player == null || mc.level == null || mc.font == null || !PhantomConfig.isSlayerDaggerHud()) return;
                    Shield need = target(mc);
                    List<Attunement> held = daggers;
                    if (need == null && held.isEmpty()) return;

                    float cx = PhantomConfig.getSlayerDaggerHudX() * mc.getWindow().getGuiScaledWidth();
                    float cy = PhantomConfig.getSlayerDaggerHudY() * mc.getWindow().getGuiScaledHeight();
                    float s = BASE_SCALE * PhantomConfig.getSlayerDaggerHudScale();

                    var matrices = ctx.pose();
                    matrices.pushMatrix();
                    matrices.translate(cx, cy);
                    matrices.scale(s, s);

                    if (need != null) {
                        String text = need.attunement().name() + " \u2668" + need.hits();
                        ctx.text(mc.font, text, -mc.font.width(text) / 2, 0, 0xFF000000 | need.attunement().color(), true);
                    }

                    int gap = mc.font.width("  "), width = -gap;
                    List<String[]> parts = new ArrayList<>();
                    for (Attunement on : held) {
                        String open = "", close = "";
                        if (need != null && need.attunement().pyro() == on.pyro()) {
                            String code = need.attunement() == on ? "\u00a7a" : "\u00a7c";
                            open = code + "[";
                            close = code + "]";
                        }
                        parts.add(new String[] { open, on.name(), close });
                        width += gap + mc.font.width(open + on.name() + close);
                    }
                    int x = -width / 2, y = mc.font.lineHeight + 2;
                    for (int i = 0; i < parts.size(); i++) {
                        String[] part = parts.get(i);
                        ctx.text(mc.font, part[0], x, y, 0xFFFFFFFF, true);
                        x += mc.font.width(part[0]);
                        ctx.text(mc.font, part[1], x, y, 0xFF000000 | held.get(i).color(), true);
                        x += mc.font.width(part[1]);
                        ctx.text(mc.font, part[2], x, y, 0xFFFFFFFF, true);
                        x += mc.font.width(part[2]) + gap;
                    }
                    matrices.popMatrix();
                });
    }
}
