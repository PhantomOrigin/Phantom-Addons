package com.phantomaddons.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.phantomaddons.PhantomConfig;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.awt.Color;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static com.phantomaddons.gui.Theme.*;
import static com.phantomaddons.gui.GuiDraw.*;
import static com.phantomaddons.gui.TextEditing.*;

public class ColorPicker extends Popup {
    private static final int FIELD_W = 84, POPUP_W = 200;
    private static final int PAD = 6, TITLE_H = 12, SQUARE_MAX = 80, SQUARE_MIN = 40, BAR_W = 8, BAR_GAP = 5;
    private static final int HEX_H = 14, HEX_W = 64, CHROMA_W = 52, CHIP = 10, CHIP_GAP = 1, CHIPS = 16;

    private static final int[] PRESETS = {
            0xFFFFFF, 0xAAAAAA, 0x555555, 0x000000, 0xAA0000, 0xFF5555, 0xFFAA00, 0xFFFF55,
            0x55FF55, 0x00AA00, 0x55FFFF, 0x00AAAA, 0x5555FF, 0x0000AA, 0xFF55FF, 0xAA00AA
    };

    private enum Held { NOTHING, SQUARE, HUE, OPACITY }

    private final Supplier<Integer> get;
    private final Consumer<Integer> set;
    private Supplier<Float> opacityGet;
    private Consumer<Float> opacitySet;
    private Runnable commit = () -> {};

    private boolean open;
    private Held held = Held.NOTHING;
    private String chromaKey;           // null where this colour can't animate
    private float hue, sat, val;        // kept apart from the colour, so grey and black don't lose the hue
    private int synced = -1;            // the colour those three were last read from or made into
    private int opened;                 // the colour when the list was dropped down
    private String draft;               // the hex being typed, null when it isn't
    private boolean fresh;              // the next character typed replaces the draft
    private List<Integer> recent = List.of();

    private int fieldX, fieldY, fieldW, fieldH;
    private int popX, popY, popW, popH;
    private int squareX, squareY, squareW, squareH, hueX, opacityX;
    private int hexY, presetY, recentY, chromaX;
    private int areaX, areaY, areaW, areaH;

    public ColorPicker(String n, Supplier<Integer> get, Consumer<Integer> set) {
        super(n);
        this.get = get;
        this.set = set;
    }

    public ColorPicker withOpacity(Supplier<Float> get, Consumer<Float> set) {
        opacityGet = get;
        opacitySet = set;
        return this;
    }

    public ColorPicker onCommit(Runnable r) {
        commit = r;
        return this;
    }

    private int colour() { return get.get() & 0xFFFFFF; }

    private static String hex(int rgb) { return String.format(Locale.ROOT, "#%06X", rgb); }

    private boolean chroma() { return chromaKey != null && PhantomConfig.isChroma(chromaKey); }

    // ── Row ───────────────────────────────────────────────────────────────────

    @Override void render(GuiGraphicsExtractor ctx, PhantomScreen s, int x, int y, int w, int mx, int my) {
        drawLabel(ctx, s, x, y, C_TEXT);
        chromaKey = PhantomConfig.chromaKey(get);
        fieldW = FIELD_W;
        fieldX = x + w - fieldW - 8;
        fieldY = y + 3;
        fieldH = ROW_H - 6;
        boolean hov = fieldHovered(fieldX, fieldY, fieldW, fieldH, mx, my);
        insetFill(ctx, fieldX, fieldY, fieldX + fieldW, fieldY + fieldH,
                open ? C_FIELD_FOCUS : hov ? C_FIELD_HOVER : C_FIELD_BG, CONTROL_RADIUS);
        ctx.fill(fieldX + 4, fieldY + 4, fieldX + 16, fieldY + fieldH - 4, 0xFF000000 | colour());
        drawText(ctx, s.font(), Component.literal(chroma() ? "Chroma" : hex(colour())),
                fieldX + 20, fieldY + (fieldH - s.font().lineHeight) / 2 + 1, C_TEXT);
        chevron(ctx, fieldX + fieldW - 11, fieldY + fieldH / 2, open || hov ? C_ACCENT : C_TEXT_DIM);
    }

    private void chevron(GuiGraphicsExtractor ctx, int x, int cy, int color) {
        boolean prevSmooth = GuiSmooth.pause();
        try {
            for (int i = 0; i < 4; i++) {
                if (open) ctx.fill(x + i, cy + 1 - i, x + 7 - i, cy + 2 - i, color);
                else      ctx.fill(x + i, cy - 2 + i, x + 7 - i, cy - 1 + i, color);
            }
        } finally {
            GuiSmooth.end(prevSmooth);
        }
    }

    @Override boolean onDown(double mx, double my, int x, int y, int w) {
        if (!fieldHovered(fieldX, fieldY, fieldW, fieldH, mx, my)) return false;
        open = true;
        held = Held.NOTHING;
        draft = null;
        chromaKey = PhantomConfig.chromaKey(get);
        opened = colour();
        synced = -1;
        sync(opened);
        recent = List.copyOf(PhantomConfig.getRecentColours());
        return true;
    }

    // ── Popup ─────────────────────────────────────────────────────────────────

    @Override boolean hasPopup() { return open; }

    @Override void setArea(int x, int y, int w, int h) { areaX = x; areaY = y; areaW = w; areaH = h; }

    private void layout() {
        popW = Math.min(POPUP_W, areaW - 12);
        popX = Math.max(areaX + 6, Math.min(fieldX + fieldW - popW, areaX + areaW - popW - 6));

        int under = 6 + HEX_H + 6 + CHIP + (recent.isEmpty() ? 0 : CHIP_GAP + 2 + CHIP) + PAD;
        int chrome = PAD + TITLE_H + 4 + under;
        squareH = Math.max(SQUARE_MIN, Math.min(SQUARE_MAX, areaH - chrome - 4));
        popH = chrome + squareH;

        int below = areaY + areaH - (fieldY + fieldH + 2) - 4;
        int above = fieldY - 2 - areaY - 4;
        popY = below >= popH || below >= above ? fieldY + fieldH + 2 : fieldY - 2 - popH;
        popY = Math.max(areaY + 2, Math.min(popY, areaY + areaH - popH - 2));

        int left = popX + PAD;
        opacityX = left;
        hueX = opacitySet == null ? left : left + BAR_W + BAR_GAP;
        squareX = hueX + BAR_W + BAR_GAP;
        squareY = popY + PAD + TITLE_H + 4;
        squareW = popX + popW - PAD - squareX;
        hexY = squareY + squareH + 6;
        chromaX = popX + popW - PAD - CHROMA_W;
        presetY = hexY + HEX_H + 6;
        recentY = presetY + CHIP + CHIP_GAP + 2;
    }

    @Override void renderPopup(GuiGraphicsExtractor ctx, PhantomScreen s, int mx, int my) {
        if (!open) return;
        Font font = s.font();
        layout();
        int rgb = colour();
        if (rgb != synced && !chroma()) sync(rgb);

        roundedFill(ctx, popX - 1, popY - 1, popX + popW + 1, popY + popH + 1, C_BORDER, 5);
        roundedFill(ctx, popX, popY, popX + popW, popY + popH, darkMode ? 0xFF14161C : 0xFFFFFBEF, 5);
        drawText(ctx, font, nameLabel, popX + PAD, popY + PAD + 2, C_TEXT);
        ctx.fill(popX + popW - PAD - 12, popY + PAD, popX + popW - PAD, popY + PAD + 12, 0xFF000000 | rgb);

        boolean prevSmooth = GuiSmooth.pause();
        try {
            for (int i = 0; i < squareW; i++) {
                int top = Color.HSBtoRGB(hue, i / (float) (squareW - 1), 1f);
                ctx.fillGradient(squareX + i, squareY, squareX + i + 1, squareY + squareH, top, 0xFF000000);
            }
            for (int i = 0; i < 6; i++) {
                ctx.fillGradient(hueX, squareY + squareH * i / 6, hueX + BAR_W, squareY + squareH * (i + 1) / 6,
                        Color.HSBtoRGB(i / 6f, 1f, 1f), Color.HSBtoRGB((i + 1) / 6f, 1f, 1f));
            }
            marker(ctx, hueX, squareY + Math.round(hue * (squareH - 1)));

            if (opacitySet != null) {
                for (int cy = 0; cy < squareH; cy += 4) {
                    for (int cx = 0; cx < BAR_W; cx += 4) {
                        ctx.fill(opacityX + cx, squareY + cy, opacityX + cx + 4, squareY + Math.min(cy + 4, squareH),
                                ((cx + cy) / 4 & 1) == 0 ? 0xFF808080 : 0xFFC0C0C0);
                    }
                }
                ctx.fillGradient(opacityX, squareY, opacityX + BAR_W, squareY + squareH, 0xFF000000 | rgb, rgb);
                marker(ctx, opacityX, squareY + Math.round((1f - opacityGet.get()) * (squareH - 1)));
            }

            int cx = squareX + Math.round(sat * (squareW - 1)), cy = squareY + Math.round((1f - val) * (squareH - 1));
            ctx.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF000000);
            ctx.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFFFFFFFF);
            ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF000000 | rgb);
        } finally {
            GuiSmooth.end(prevSmooth);
        }

        int textY = hexY + (HEX_H - font.lineHeight) / 2 + 1;
        insetFill(ctx, popX + PAD, hexY, popX + PAD + HEX_W, hexY + HEX_H,
                draft != null ? C_FIELD_FOCUS : C_FIELD_BG, CONTROL_RADIUS);
        String shown = draft != null ? "#" + draft : hex(rgb);
        drawText(ctx, font, Component.literal(shown), popX + PAD + 5, textY, C_TEXT);
        if (draft != null) drawCaret(ctx, popX + PAD + 5 + font.width(shown), hexY + 2, HEX_H - 4, C_TEXT);
        if (chromaKey != null) {
            boolean on = chroma(), over = over(chromaX, hexY, CHROMA_W, HEX_H, mx, my);
            insetFill(ctx, chromaX, hexY, chromaX + CHROMA_W, hexY + HEX_H,
                    on ? C_CYCLE_BG : over ? C_FIELD_HOVER : C_FIELD_BG, CONTROL_RADIUS);
            drawCenteredText(ctx, font, Component.literal("Chroma"), chromaX + CHROMA_W / 2, textY,
                    on ? C_ACCENT : C_TEXT);
        }

        for (int i = 0; i < PRESETS.length; i++) chip(ctx, i, presetY, PRESETS[i], mx, my);
        for (int i = 0; i < recent.size(); i++) chip(ctx, i, recentY, recent.get(i), mx, my);
    }

    private static void marker(GuiGraphicsExtractor ctx, int x, int y) {
        ctx.fill(x - 2, y - 1, x + BAR_W + 2, y + 2, 0xFF000000);
        ctx.fill(x - 2, y, x + BAR_W + 2, y + 1, 0xFFFFFFFF);
    }

    private int chipStep() { return Math.min(CHIP + CHIP_GAP, (popW - PAD * 2 + CHIP_GAP) / CHIPS); }

    private void chip(GuiGraphicsExtractor ctx, int i, int y, int rgb, int mx, int my) {
        int x = popX + PAD + i * chipStep(), size = chipStep() - CHIP_GAP;
        if (over(x, y, size, CHIP, mx, my)) ctx.fill(x - 1, y - 1, x + size + 1, y + CHIP + 1, C_ACCENT);
        ctx.fill(x, y, x + size, y + CHIP, 0xFF000000 | rgb);
    }

    private static boolean over(int x, int y, int w, int h, double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ── Picking ───────────────────────────────────────────────────────────────

    private void sync(int rgb) {
        float[] hsb = Color.RGBtoHSB(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, null);
        if (hsb[1] > 0 && hsb[2] > 0) hue = hsb[0];
        if (hsb[2] > 0) sat = hsb[1];
        val = hsb[2];
        synced = rgb;
    }

    private void apply(int rgb) {
        if (chroma()) PhantomConfig.setChroma(chromaKey, false);
        synced = rgb;
        if (rgb != colour()) set.accept(rgb);
    }

    private void choose(int rgb) {
        draft = null;
        apply(rgb);
        sync(rgb);
        commit.run();
    }

    @Override boolean popupClick(double mx, double my) {
        if (!open) return false;
        if (!(mx >= popX && mx <= popX + popW && my >= popY && my <= popY + popH)) { close(); return true; }

        if (over(squareX, squareY, squareW, squareH, mx, my)) held = Held.SQUARE;
        else if (over(hueX - 2, squareY, BAR_W + 4, squareH, mx, my)) held = Held.HUE;
        else if (opacitySet != null && over(opacityX - 2, squareY, BAR_W + 4, squareH, mx, my)) held = Held.OPACITY;
        if (held != Held.NOTHING) {
            draft = null;
            popupDrag(mx, my);
            return true;
        }

        if (over(popX + PAD, hexY, HEX_W, HEX_H, mx, my)) {
            draft = hex(colour()).substring(1);
            fresh = true;
            return true;
        }
        if (chromaKey != null && over(chromaX, hexY, CHROMA_W, HEX_H, mx, my)) {
            draft = null;
            PhantomConfig.setChroma(chromaKey, !chroma());
            synced = -1;
            return true;
        }
        int i = (int) ((mx - popX - PAD) / chipStep());
        if (i >= 0 && my >= presetY && my < presetY + CHIP && i < PRESETS.length) choose(PRESETS[i]);
        else if (i >= 0 && my >= recentY && my < recentY + CHIP && i < recent.size()) choose(recent.get(i));
        return true;
    }

    @Override boolean popupDrag(double mx, double my) {
        if (!open || held == Held.NOTHING) return false;
        float down = Mth.clamp((float) (my - squareY) / (squareH - 1), 0f, 1f);
        if (held == Held.OPACITY) {
            opacitySet.accept(1f - down);
            return true;
        }
        if (held == Held.HUE) {
            hue = Math.min(down, 0.999f);
        } else {
            sat = Mth.clamp((float) (mx - squareX) / (squareW - 1), 0f, 1f);
            val = 1f - down;
        }
        apply(Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF);
        return true;
    }

    @Override void popupRelease() {
        if (held == Held.NOTHING) return;
        held = Held.NOTHING;
        commit.run();
    }

    @Override void scrollTo(int row) {}

    @Override boolean popupScroll(double mx, double my, double amount) {
        if (!open) return false;
        if (mx >= popX && mx <= popX + popW && my >= popY && my <= popY + popH) return true;
        close();
        return false;
    }

    private void close() {
        if (!open) return;
        open = false;
        held = Held.NOTHING;
        draft = null;
        if (!chroma() && colour() != opened) PhantomConfig.addRecentColour(colour());
    }

    // ── Keyboard ──────────────────────────────────────────────────────────────

    private boolean take(String text) {
        String digits = text.trim().replace("#", "");
        if (digits.length() == 3) {
            digits = "" + digits.charAt(0) + digits.charAt(0) + digits.charAt(1) + digits.charAt(1)
                    + digits.charAt(2) + digits.charAt(2);
        }
        if (!digits.matches("[0-9a-fA-F]{6}")) return false;
        choose(Integer.parseInt(digits, 16));
        return true;
    }

    @Override void onKey(int key) {
        if (!open) return;
        if (isCtrlDown() && key == InputConstants.KEY_C) { copyToClipboard(hex(colour())); return; }
        if (isCtrlDown() && key == InputConstants.KEY_V) { take(pasteFromClipboard()); return; }
        if (key == InputConstants.KEY_ESCAPE) {
            if (draft != null) take(draft);
            close();
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (draft == null) close();
            else if (take(draft)) draft = null;
        } else if (key == InputConstants.KEY_BACKSPACE && draft != null && !draft.isEmpty()) {
            draft = isCtrlDown() || fresh ? "" : draft.substring(0, draft.length() - 1);
            fresh = false;
        }
    }

    @Override void onChar(char c) {
        if (!open || Character.digit(c, 16) < 0) return;
        if (draft == null || fresh) draft = "";
        fresh = false;
        if (draft.length() >= 6) return;
        String typed = draft + Character.toUpperCase(c);
        if (typed.length() == 6) choose(Integer.parseInt(typed, 16));
        draft = typed;
    }

    @Override boolean isCapturing() { return open; }
    @Override void cancel() { close(); }
}
