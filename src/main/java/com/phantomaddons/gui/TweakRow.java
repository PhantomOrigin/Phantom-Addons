package com.phantomaddons.gui;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.miscskyblock.AudioVisualTweaks;
import com.phantomaddons.features.miscskyblock.AudioVisualTweaks.Kind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;

import static com.phantomaddons.gui.GuiDraw.*;
import static com.phantomaddons.gui.Theme.*;

final class TweakRow extends Slider {

    static final int H = 38;
    static final int LINE_C = 18;

    static int heightFor(Kind kind) { return kind == Kind.PARTICLES ? 20 + 2 + 3 * LINE_C + 2 : H; }
    private static final int LINE_ONE_H = 20, BOX_W = 40, PLAY_W = 30, SLIDER_GAP = 6;

    private static final java.util.List<SimpleSoundInstance> PREVIEWS = new java.util.ArrayList<>();

    static void stopPreviews() {
        var sounds = Minecraft.getInstance().getSoundManager();
        for (SimpleSoundInstance s : PREVIEWS) sounds.stop(s);
        PREVIEWS.clear();
    }

    private final Kind kind;
    private final String id;
    private float knobAnim = -1f;
    private int playX0, playX1, playY0, playY1;
    private int offX0, offX1, offY0, offY1;
    private final Slider opacity;
    private final DualSlider range;

    TweakRow(Kind kind, AudioVisualTweaks.Entry e) {
        super(e.display(),
                () -> value(kind, e.id()) / kind.max,
                v -> {}, "%");
        this.kind = kind;
        this.id = e.id();
        final String pid = e.id();
        this.range = kind != Kind.PARTICLES ? null : new DualSlider("Range", PhantomConfig.PARTICLE_RANGE_LIMIT,
                () -> PhantomConfig.getParticleRangeMin(pid), () -> PhantomConfig.getParticleRangeMax(pid),
                (lo, hi) -> {
                    PhantomConfig.setParticleRange(pid, lo, hi);
                    if (!PhantomConfig.isParticleTweakEnabled(pid)) PhantomConfig.setParticleTweakEnabled(pid, true);
                },
                () -> PhantomConfig.isParticleTweakEnabled(pid));
        this.opacity = kind != Kind.PARTICLES ? null : new Slider("Opacity",
                () -> PhantomConfig.getParticleOpacityValue(pid) / 100f,
                v -> {
                    PhantomConfig.setParticleOpacityValue(pid, Math.round(v * 100f));
                    if (!PhantomConfig.isParticleTweakEnabled(pid)) PhantomConfig.setParticleTweakEnabled(pid, true);
                }, "%") {
            @Override int trackColor() { return PhantomConfig.isParticleTweakEnabled(pid) ? C_ON : C_TEXT_DIM; }
            @Override void render(GuiGraphicsExtractor ctx, PhantomScreen s, int x, int y, int w, int mx, int my) {
                compactLine(this, ctx, s, x, y, w, "Opacity", trackColor());
            }
        };
    }

    static int labelW(Font font) { return font.width("Opacity") + 12; }

    static void compactLine(Slider sl, GuiGraphicsExtractor ctx, PhantomScreen s, int x, int ly, int w, String label, int color) {
        Font font = s.font();
        int cy = ly + LINE_C / 2;
        drawText(ctx, font, Component.literal(label), x + 8, cy - font.lineHeight / 2 + 1, C_TEXT);
        sl.boxW = BOX_W; sl.boxH = 12;
        sl.boxX = x + w - 8 - BOX_W; sl.boxY = cy - 6;
        String shown = sl.editing ? (sl.draft == null ? "" : sl.draft) : sl.displayValue();
        if (sl.editing) insetFill(ctx, sl.boxX, sl.boxY, sl.boxX + sl.boxW, sl.boxY + sl.boxH, C_FIELD_FOCUS, CONTROL_RADIUS);
        drawText(ctx, font, Component.literal(shown), sl.boxX + sl.boxW - font.width(shown) - 3,
                cy - font.lineHeight / 2 + 1, sl.editing ? C_TEXT : C_TEXT_DIM);
        sl.trackX = x + 8 + labelW(font);
        sl.trackW = Math.max(2 * KNOB_R + 8, sl.boxX - SLIDER_GAP - sl.trackX);
        sl.drawTrack(ctx, x, ly + (LINE_C - ROW_H) / 2, w, sl.get.get(), color);
    }

    private static float value(Kind kind, String id) {
        return kind == Kind.SOUNDS ? PhantomConfig.getSoundTweakValue(id) : PhantomConfig.getParticleTweakValue(id);
    }

    private boolean enabled() {
        return kind == Kind.SOUNDS ? PhantomConfig.isSoundTweakEnabled(id) : PhantomConfig.isParticleTweakEnabled(id);
    }

    private boolean off() {
        return kind == Kind.SOUNDS ? PhantomConfig.isSoundDisabled(id) : PhantomConfig.isParticleDisabled(id);
    }

    private void setOff(boolean v) {
        if (kind == Kind.SOUNDS) PhantomConfig.setSoundDisabled(id, v);
        else PhantomConfig.setParticleDisabled(id, v);
    }

    private void setEnabled(boolean on) {
        if (kind == Kind.SOUNDS) PhantomConfig.setSoundTweakEnabled(id, on);
        else PhantomConfig.setParticleTweakEnabled(id, on);
    }

    private void setPercent(float pct) {
        pct = Math.round(Mth.clamp(pct, 0f, kind.max));
        if (kind == Kind.SOUNDS) PhantomConfig.setSoundTweakValue(id, pct);
        else PhantomConfig.setParticleTweakValue(id, pct);
        if (!enabled()) setEnabled(true); // moving a slider means you want it applied
    }

    @Override void apply(double mx, int sx, int sw) {
        setPercent((float) Mth.clamp((mx - sx - KNOB_R) / (double) (sw - 2 * KNOB_R), 0.0, 1.0) * kind.max);
    }

    @Override String displayValue() { return Math.round(value(kind, id)) + "%"; }
    @Override String editableText() { return String.valueOf(Math.round(value(kind, id))); }
    @Override void applyEdited(String text) {
        try { setPercent(Float.parseFloat(text)); } catch (NumberFormatException ignored) {}
    }
    @Override int trackColor() { return enabled() ? C_ON : C_TEXT_DIM; }

    private String fitted(Font font, int maxW) {
        if (font.width(name) <= maxW) return name;
        String s = name;
        while (s.length() > 1 && font.width(s + "...") > maxW) s = s.substring(0, s.length() - 1);
        return s + "...";
    }

    @Override void render(GuiGraphicsExtractor ctx, PhantomScreen s, int x, int y, int w, int mx, int my) {
        Font font = s.font();
        boolean on = enabled();
        float target = on ? 1f : 0f;
        if (knobAnim < 0f) knobAnim = target;
        else knobAnim += (target - knobAnim) * Math.min(1f, s.frameDelta * TOGGLE_ANIM_SPEED);

        boolean muted = off();
        String offLabel = kind == Kind.SOUNDS ? (muted ? "Muted" : "Mute") : (muted ? "Hidden" : "Hide");
        int offW = font.width("Muted".length() > "Hidden".length() ? "Muted" : "Hidden") + 12;
        offX1 = x + w - 8 - SWITCH_W - 8; offX0 = offX1 - offW;
        offY0 = y + 3; offY1 = y + LINE_ONE_H - 3;
        boolean offHov = mx >= offX0 && mx <= offX1 && my >= offY0 && my <= offY1;
        raisedFill(ctx, offX0, offY0, offX1, offY1, muted ? 0xFF8A2A2A : offHov ? C_CYCLE_HOVER : C_CYCLE_BG, CONTROL_RADIUS);
        drawCenteredText(ctx, font, Component.literal(offLabel), (offX0 + offX1) / 2,
                offY0 + (offY1 - offY0 - font.lineHeight) / 2 + 1, muted ? 0xFFFFFFFF : C_TEXT_DIM);

        drawText(ctx, font, Component.literal(fitted(font, offX0 - x - 16)), x + 8,
                y + (LINE_ONE_H - font.lineHeight) / 2 + 1, muted ? C_TEXT_DIM : on ? C_TEXT : C_TEXT_DIM);
        drawSwitch(ctx, x, y + (LINE_ONE_H - ROW_H) / 2, w, knobAnim);

        playX0 = playX1 = 0;
        if (kind == Kind.PARTICLES) {
            int l0 = y + LINE_ONE_H + 2;
            compactLine(this, ctx, s, x, l0, w, "Scale", trackColor());
            opacity.render(ctx, s, x, l0 + LINE_C, w, mx, my);
            range.render(ctx, s, x, l0 + 2 * LINE_C, w, mx, my);
            return;
        }

        int right = x + w - 8;
        if (kind == Kind.SOUNDS) {
            playX1 = right; playX0 = right - PLAY_W;
            playY0 = y + LINE_ONE_H + 2; playY1 = y + H - 3;
            boolean hov = mx >= playX0 && mx <= playX1 && my >= playY0 && my <= playY1;
            raisedFill(ctx, playX0, playY0, playX1, playY1, hov ? C_CYCLE_HOVER : C_CYCLE_BG, CONTROL_RADIUS);
            drawCenteredText(ctx, font, Component.literal("Play"), (playX0 + playX1) / 2,
                    playY0 + (playY1 - playY0 - font.lineHeight) / 2 + 1, C_ACCENT);
            right = playX0 - SLIDER_GAP;
        }

        int lineTwoY = y + LINE_ONE_H + 2;
        boxW = BOX_W; boxH = 12;
        boxX = right - BOX_W; boxY = lineTwoY + (H - LINE_ONE_H - 4 - boxH) / 2;
        String shown = editing ? (draft == null ? "" : draft) : displayValue();
        if (editing) insetFill(ctx, boxX, boxY, boxX + boxW, boxY + boxH, C_FIELD_FOCUS, CONTROL_RADIUS);
        drawText(ctx, font, Component.literal(shown), boxX + boxW - font.width(shown) - 3,
                boxY + (boxH - font.lineHeight) / 2 + 1, editing ? C_TEXT : C_TEXT_DIM);

        trackX = x + 8;
        trackW = Math.max(2 * KNOB_R + 8, boxX - SLIDER_GAP - trackX);
        drawTrack(ctx, x, lineTwoY + (H - LINE_ONE_H - 4 - ROW_H) / 2, w, value(kind, id) / kind.max, trackColor());
    }

    private int lineOf(double my, int y) {
        if (kind != Kind.PARTICLES) return -1;
        double rel = my - (y + LINE_ONE_H + 2);
        return rel < 0 ? -1 : Math.min(2, (int) (rel / LINE_C));
    }
    private int lineY(int y, int line) { return y + LINE_ONE_H + 2 + line * LINE_C; }
    private int sliderY(int y, int line) { return lineY(y, line) + (LINE_C - ROW_H) / 2; }

    @Override boolean onDrag(double mx, double my, int x, int y, int w) {
        if (range != null && range.drag) return range.onDrag(mx, my, x, lineY(y, 2), w);
        if (opacity != null && opacity.drag) return opacity.onDrag(mx, my, x, sliderY(y, 1), w);
        return super.onDrag(mx, my, x, y, w);
    }
    @Override void onUp() { super.onUp(); if (opacity != null) opacity.onUp(); if (range != null) range.onUp(); }
    @Override void onKey(int k) { if (opacity != null && opacity.editing) opacity.onKey(k); else super.onKey(k); }
    @Override void onChar(char c) { if (opacity != null && opacity.editing) opacity.onChar(c); else super.onChar(c); }
    @Override boolean isCapturing() { return super.isCapturing() || (opacity != null && opacity.isCapturing()); }
    @Override void cancel() { super.cancel(); if (opacity != null) opacity.cancel(); }

    @Override boolean onDown(double mx, double my, int x, int y, int w) {
        int line = lineOf(my, y);
        if (line == 2) {
            if (editing) { commit(); editing = false; }
            if (opacity.editing) { opacity.commit(); opacity.editing = false; }
            return range.onDown(mx, my, x, lineY(y, 2), w);
        }
        if (line == 1) {
            if (editing) { commit(); editing = false; }
            return opacity.onDown(mx, my, x, sliderY(y, 1), w);
        }
        if (opacity != null && opacity.editing) { opacity.commit(); opacity.editing = false; }
        if (mx >= offX0 && mx <= offX1 && my >= offY0 && my <= offY1) { setOff(!off()); return true; }
        if (switchHit(mx, my, x, y + (LINE_ONE_H - ROW_H) / 2, w)) { setEnabled(!enabled()); return true; }
        if (playX1 > 0 && mx >= playX0 && mx <= playX1 && my >= playY0 && my <= playY1) { play(); return true; }
        if (mx >= boxX && mx <= boxX + boxW && my >= boxY && my <= boxY + boxH) {
            if (!editing) { editing = true; draft = editableText(); }
            return true;
        }
        int trackCy = boxY + boxH / 2;
        if (mx >= trackX - 4 && mx <= trackX + trackW + 4 && my >= trackCy - 8 && my <= trackCy + 8) {
            if (editing) { commit(); editing = false; }
            drag = true; apply(mx, trackX, trackW); return true;
        }
        if (editing) { commit(); editing = false; }
        return false;
    }

    private void play() {
        Identifier ident = Identifier.tryParse(id);
        if (ident == null) return;
        SoundEvent ev = SoundEvent.createVariableRangeEvent(ident);
        float pitch = 1.0f, volume = 1.0f;
        SimpleSoundInstance preview = SimpleSoundInstance.forUI(ev, pitch, volume);
        PREVIEWS.add(preview);
        Minecraft.getInstance().getSoundManager().play(preview);
    }
}
