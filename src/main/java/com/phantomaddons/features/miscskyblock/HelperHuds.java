package com.phantomaddons.features.miscskyblock;

import com.phantomaddons.PhantomConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class HelperHuds {

    private static final long LIFE_MS = 3000, FADE_MS = 600;
    private static final int MAX_LINES = 10, MARGIN = 6, BOTTOM = 8, GAP = 6;
    private static final double RADIUS_SQ = 30.0 * 30.0;

    private static final class SoundLine { int count; long last; }
    private static final class ParticleLine { int cur, prev; long windowStart, last; }

    private static final LinkedHashMap<String, SoundLine> SOUNDS = new LinkedHashMap<>();
    private static final Map<String, ParticleLine> PARTICLES = new HashMap<>();

    private HelperHuds() {}

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("phantomaddons", "sound_particle_helpers"),
                (ctx, tickDelta) -> render(ctx));
    }

    // ── Feeding ──────────────────────────────────────────────────────────────

    public static void onSound(SoundInstance sound) {
        if (!PhantomConfig.isSoundHelperEnabled() || AudioVisualTweaks.isOwn(sound)) return;
        Identifier id = sound.getIdentifier();
        String key = id.getNamespace().equals("minecraft") ? id.getPath() : id.toString();
        if (PhantomConfig.soundTweakFactor(id.toString()) <= 0f) return; // muted: you won't hear it
        long now = System.currentTimeMillis();
        SoundLine line = SOUNDS.remove(key);
        if (line == null || now - line.last > LIFE_MS) { line = new SoundLine(); }
        line.count++;
        line.last = now;
        SOUNDS.put(key, line); // newest last
    }

    public static void onParticle(String id, double x, double y, double z) {
        if (!PhantomConfig.isParticleHelperEnabled() || !AudioVisualTweaks.inSkyblock()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.distanceToSqr(x, y, z) > RADIUS_SQ) return;
        long now = System.currentTimeMillis();
        ParticleLine line = PARTICLES.computeIfAbsent(id, k -> { ParticleLine p = new ParticleLine(); p.windowStart = System.currentTimeMillis(); return p; });
        long since = now - line.windowStart;
        if (since >= 1000) {
            line.prev = since < 2000 ? line.cur : 0;
            line.cur = 0;
            line.windowStart = now;
        }
        line.cur++;
        line.last = now;
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    private record Row(String text, float alpha) {}

    private static float fade(long age) {
        return Math.max(0f, Math.min(1f, (LIFE_MS - age) / (float) FADE_MS));
    }

    private static void render(GuiGraphicsExtractor ctx) {
        boolean sounds = PhantomConfig.isSoundHelperEnabled(), particles = PhantomConfig.isParticleHelperEnabled();
        if (!sounds && !particles) { SOUNDS.clear(); PARTICLES.clear(); return; }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        long now = System.currentTimeMillis();
        int bottom = mc.getWindow().getGuiScaledHeight() - BOTTOM;
        int right = mc.getWindow().getGuiScaledWidth() - MARGIN;

        if (sounds) {
            List<Row> rows = new ArrayList<>();
            for (Iterator<Map.Entry<String, SoundLine>> it = SOUNDS.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                long age = now - e.getValue().last;
                if (age > LIFE_MS) { it.remove(); continue; }
                String text = e.getKey() + (e.getValue().count > 1 ? " §7x" + e.getValue().count : "");
                rows.add(new Row(text, fade(age)));
            }
            bottom = drawBlock(ctx, mc.font, "Sounds", rows, right, bottom) - GAP;
        } else {
            SOUNDS.clear();
        }

        if (particles) {
            List<Map.Entry<String, ParticleLine>> live = new ArrayList<>();
            for (Iterator<Map.Entry<String, ParticleLine>> it = PARTICLES.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (now - e.getValue().last > LIFE_MS) it.remove(); else live.add(e);
            }
            live.sort((a, b) -> Integer.compare(count(b.getValue(), now), count(a.getValue(), now)));
            List<Row> rows = new ArrayList<>();
            for (var e : live) {
                String id = e.getKey().startsWith("minecraft:") ? e.getKey().substring("minecraft:".length()) : e.getKey();
                rows.add(new Row(id + " §7x" + count(e.getValue(), now), fade(now - e.getValue().last)));
            }
            drawBlock(ctx, mc.font, "Particles within 30 blocks", rows, right, bottom);
        } else {
            PARTICLES.clear();
        }
    }

    private static int count(ParticleLine l, long now) {
        long since = now - l.windowStart;
        return since >= 2000 ? 0 : since >= 1000 ? l.cur : l.cur + l.prev;
    }

    private static int drawBlock(GuiGraphicsExtractor ctx, Font font, String title, List<Row> rows, int right, int bottom) {
        if (rows.isEmpty()) return bottom + GAP;
        int rowH = font.lineHeight + 3;
        int from = Math.max(0, rows.size() - MAX_LINES);
        int y = bottom;
        for (int i = rows.size() - 1; i >= from; i--) {
            Row r = rows.get(i);
            y -= rowH;
            drawRow(ctx, font, r.text(), r.alpha(), right, y, rowH);
        }
        y -= rowH;
        drawRow(ctx, font, "§e" + title, 1f, right, y, rowH);
        return y;
    }

    private static void drawRow(GuiGraphicsExtractor ctx, Font font, String text, float alpha, int right, int y, int rowH) {
        int a = Math.round(255 * alpha);
        if (a < 6) return;
        int w = font.width(text) + 8;
        ctx.fill(right - w, y, right, y + rowH - 1, ((Math.round(150 * alpha)) << 24));
        ctx.text(font, Component.literal(text), right - w + 4, y + 2, (a << 24) | 0xFFFFFF, true);
    }
}
