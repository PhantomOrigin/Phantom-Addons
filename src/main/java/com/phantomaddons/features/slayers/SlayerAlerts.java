package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SlayerAlerts {

    public static final float BASE_SCALE = 2.5f;
    private static final long SHOW_MS = 2000;

    private record Alert(String text, int color, long until) {}

    private static final Map<String, Alert> alerts = new LinkedHashMap<>();

    private SlayerAlerts() {}

    public static final String SPAWN_SOUND    = "slayer_spawn";
    public static final String MINIBOSS_SOUND = "slayer_miniboss";
    public static final String COCOON_SOUND   = "slayer_cocoon";
    public static final String PB_SOUND       = "slayer_pb";

    public static void show(String id, String text, int color) {
        alerts.put(id, new Alert(text, 0xFF000000 | color, System.currentTimeMillis() + SHOW_MS));
    }

    public static void reset() {
        alerts.clear();
    }

    static void onBossSpawn(SlayerType t) {
        if (PhantomConfig.isSlayerSpawnAlert()) {
            show("spawn", "BOSS SPAWNED!", 0xFF5555);
            PhantomConfig.playNotificationSound(SPAWN_SOUND);
        }
    }

    static void onBossKilled(SlayerType t, String tier) {
        SlayerTimer.report(t, tier);
    }

    static void onPersonalBest(long millis) {
        if (!PhantomConfig.isSlayerPbAlert()) return;
        show("pb", "NEW PB! " + SlayerPbs.time(millis), 0xFF55FF);
        PhantomConfig.playNotificationSound(PB_SOUND);
    }

    static void onMiniboss(SlayerType t) {
        if (!PhantomConfig.isSlayerMinibossAlert()) return;
        show("miniboss", "MINIBOSS SPAWNED!", 0xFFAA00);
        PhantomConfig.playNotificationSound(MINIBOSS_SOUND);
    }

    static void onCocoon(SlayerType t) {
        if (t == SlayerType.VAMPIRE || !PhantomConfig.isSlayerCocoonAlert()) return;
        show("cocoon", "COCOON!", 0xFF55FF);
        PhantomConfig.playNotificationSound(COCOON_SOUND);
    }

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("phantomaddons", "slayer_alerts"),
                (ctx, tc) -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player == null || mc.font == null) return;

                    long now = System.currentTimeMillis();
                    alerts.values().removeIf(a -> a.until() <= now);

                    List<Alert> lines = new ArrayList<>(alerts.values());
                    if (SlayerStake.hudActive()) lines.add(new Alert("STAKE NOW!", 0xFFFF3333, 0));
                    if (VampireFight.iceActive()) lines.add(new Alert("ICE", 0xFF55D5FF, 0));
                    if (VampireFight.maniaActive()) {
                        lines.add(new Alert("MANIA", VampireFight.onGreen() ? 0xFF55FF55 : 0xFFFF3333, 0));
                    }
                    if (VampireFight.melonActive()) lines.add(new Alert("Melon!", 0xFFFF5577, 0));
                    if (FirePillar.text() != null) lines.add(new Alert(FirePillar.text(), 0xFFFF5555, 0));
                    if (SlayerArrows.warningActive()) lines.add(new Alert("TOXIC BEFORE TWILIGHT!", 0xFF55FF55, 0));
                    if (lines.isEmpty()) return;

                    float cx = PhantomConfig.getSlayerAlertHudX() * mc.getWindow().getGuiScaledWidth();
                    float cy = PhantomConfig.getSlayerAlertHudY() * mc.getWindow().getGuiScaledHeight();
                    float s = BASE_SCALE * PhantomConfig.getSlayerAlertHudScale();

                    var matrices = ctx.pose();
                    matrices.pushMatrix();
                    matrices.translate(cx, cy);
                    matrices.scale(s, s);
                    int y = 0;
                    for (Alert a : lines) {
                        ctx.text(mc.font, a.text(), -mc.font.width(a.text()) / 2, y, a.color(), true);
                        y += mc.font.lineHeight + 2;
                    }
                    matrices.popMatrix();
                });
    }
}
