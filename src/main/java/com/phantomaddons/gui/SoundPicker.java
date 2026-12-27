package com.phantomaddons.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.miscskyblock.AudioVisualTweaks;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static com.phantomaddons.gui.Theme.*;
import static com.phantomaddons.gui.GuiDraw.*;
import static com.phantomaddons.gui.TextEditing.*;

public class SoundPicker extends Popup {
    private static final int FIELD_MAX_W = 150, POPUP_W = 300;
    private static final int SEARCH_H = 16, ITEM_H = 11, MAX_ROWS = 9, MIN_ROWS = 3, PAD = 3;

    private static final int TAB_H = 11, TAB_GAP = 2, TAB_PAD = 4;
    private static final List<String> CATEGORIES = AudioVisualTweaks.categories(AudioVisualTweaks.Kind.SOUNDS);

    private final Supplier<String> get;
    private final Consumer<String> set;

    private boolean open;
    private String query = "";
    private List<String> shown = List.of();
    private int listScroll, highlight;
    private String category = AudioVisualTweaks.ALL;
    private List<AudioVisualTweaks.Entry> sounds = List.of(); // read afresh each time, as texture packs change them
    private final int[][] tabs = new int[CATEGORIES.size()][3]; // x, y, width

    private int fieldX, fieldY, fieldW, fieldH;
    private int popX, popY, popW, popH, rows, listTop;
    private int areaX, areaY, areaW, areaH;

    public SoundPicker(String n, Supplier<String> get, Consumer<String> set) {
        super(n);
        this.get = get;
        this.set = set;
    }

    private static List<AudioVisualTweaks.Entry> readSounds() {
        List<AudioVisualTweaks.Entry> out = new ArrayList<>(AudioVisualTweaks.entries(AudioVisualTweaks.Kind.SOUNDS));
        out.sort((a, b) -> toDisplay(a.id()).compareToIgnoreCase(toDisplay(b.id())));
        return out;
    }

    private static String toDisplay(String stored) {
        if (stored == null) return "";
        return stored.startsWith("minecraft:") ? stored.substring("minecraft:".length()) : stored;
    }

    private static String toStored(String shown) {
        return shown.contains(":") ? shown : "minecraft:" + shown;
    }

    private static String fit(Font font, String text, int maxW) {
        if (font.width(text) <= maxW) return text;
        int end = text.length();
        while (end > 0 && font.width(text.substring(0, end) + "...") > maxW) end--;
        return text.substring(0, end) + "...";
    }

    // ── Row ───────────────────────────────────────────────────────────────────

    @Override void render(GuiGraphicsExtractor ctx, PhantomScreen s, int x, int y, int w, int mx, int my) {
        drawLabel(ctx, s, x, y, C_TEXT);
        int labelW = s.font().width(nameLabel);
        fieldW = Math.max(60, Math.min(FIELD_MAX_W, w - labelW - 32));
        fieldX = x + w - fieldW - 8;
        fieldY = y + 3;
        fieldH = ROW_H - 6;
        boolean hov = fieldHovered(fieldX, fieldY, fieldW, fieldH, mx, my);
        insetFill(ctx, fieldX, fieldY, fieldX + fieldW, fieldY + fieldH,
                open ? C_FIELD_FOCUS : hov ? C_FIELD_HOVER : C_FIELD_BG, CONTROL_RADIUS);
        drawText(ctx, s.font(), Component.literal(fit(s.font(), toDisplay(get.get()), fieldW - 20)),
                fieldX + 4, fieldY + (fieldH - s.font().lineHeight) / 2 + 1, C_TEXT);
        chevron(ctx, fieldX + fieldW - 11, fieldY + fieldH / 2, open, open || hov ? C_ACCENT : C_TEXT_DIM);
    }

    private static void chevron(GuiGraphicsExtractor ctx, int x, int cy, boolean up, int color) {
        boolean prevSmooth = GuiSmooth.pause();
        try {
            for (int i = 0; i < 4; i++) {
                if (up) ctx.fill(x + i, cy + 1 - i, x + 7 - i, cy + 2 - i, color);
                else    ctx.fill(x + i, cy - 2 + i, x + 7 - i, cy - 1 + i, color);
            }
        } finally {
            GuiSmooth.end(prevSmooth);
        }
    }

    @Override boolean onDown(double mx, double my, int x, int y, int w) {
        if (!fieldHovered(fieldX, fieldY, fieldW, fieldH, mx, my)) return false;
        open = true;
        query = "";
        category = AudioVisualTweaks.ALL;
        sounds = readSounds();
        refilter();
        showCurrent();
        return true;
    }

    private void showCurrent() {
        highlight = Math.max(shown.indexOf(toDisplay(get.get())), 0);
        listScroll = Math.max(0, highlight - MAX_ROWS / 2);
    }

    // ── Popup ─────────────────────────────────────────────────────────────────

    @Override boolean hasPopup() { return open; }

    @Override void setArea(int x, int y, int w, int h) { areaX = x; areaY = y; areaW = w; areaH = h; }

    private void layoutPopup(Font font) {
        popW = Math.min(POPUP_W, areaW - 12);
        popX = Math.max(areaX + 6, Math.min(fieldX + fieldW - popW, areaX + areaW - popW - 6));

        int tx = 0, ty = 0;
        for (int i = 0; i < CATEGORIES.size(); i++) {
            int w = font.width(CATEGORIES.get(i)) + TAB_PAD * 2;
            if (tx > 0 && tx + w > popW - PAD * 2) { tx = 0; ty += TAB_H + TAB_GAP; }
            tabs[i][0] = popX + PAD + tx;
            tabs[i][1] = ty;
            tabs[i][2] = w;
            tx += w + TAB_GAP;
        }
        int tabsH = ty + TAB_H;
        int chrome = SEARCH_H + tabsH + PAD * 4;

        int below = areaY + areaH - (fieldY + fieldH + 2) - 4;
        int above = fieldY - 2 - areaY - 4;
        int wanted = chrome + MAX_ROWS * ITEM_H;
        boolean useBelow = below >= wanted || below >= above;
        int avail = Math.max(useBelow ? below : above, chrome + MIN_ROWS * ITEM_H);
        rows = Math.max(MIN_ROWS, Math.min(MAX_ROWS, (avail - chrome) / ITEM_H));
        popH = chrome + rows * ITEM_H;
        popY = useBelow ? fieldY + fieldH + 2 : fieldY - 2 - popH;
        popY = Math.max(areaY + 2, Math.min(popY, areaY + areaH - popH - 2));

        int tabsTop = popY + PAD * 2 + SEARCH_H;
        for (int[] tab : tabs) tab[1] += tabsTop;
        listTop = tabsTop + tabsH + PAD;
    }

    private boolean overTab(int i, double mx, double my) {
        return mx >= tabs[i][0] && mx < tabs[i][0] + tabs[i][2] && my >= tabs[i][1] && my < tabs[i][1] + TAB_H;
    }

    @Override void renderPopup(GuiGraphicsExtractor ctx, PhantomScreen s, int mx, int my) {
        if (!open) return;
        Font font = s.font();
        layoutPopup(font);
        int maxScroll = Math.max(0, shown.size() - rows);
        listScroll = Math.max(0, Math.min(listScroll, maxScroll));

        roundedFill(ctx, popX - 1, popY - 1, popX + popW + 1, popY + popH + 1, C_BORDER, 5);
        roundedFill(ctx, popX, popY, popX + popW, popY + popH, darkMode ? 0xFF14161C : 0xFFFFFBEF, 5);

        int sx = popX + PAD, sy = popY + PAD, sw = popW - PAD * 2;
        insetFill(ctx, sx, sy, sx + sw, sy + SEARCH_H, C_FIELD_FOCUS, CONTROL_RADIUS);
        int ty = sy + (SEARCH_H - font.lineHeight) / 2 + 1;
        if (query.isEmpty()) {
            drawText(ctx, font, Component.literal("Search sounds..."), sx + 4, ty, C_TEXT_DIM, false);
        } else {
            String q = fit(font, query, sw - 12);
            drawText(ctx, font, Component.literal(q), sx + 4, ty, C_TEXT);
        }
        int caretX = sx + 4 + font.width(query.isEmpty() ? "" : fit(font, query, sw - 12));
        drawCaret(ctx, Math.min(caretX, sx + sw - 4), sy + 2, SEARCH_H - 4, C_TEXT);

        for (int i = 0; i < CATEGORIES.size(); i++) {
            boolean on = CATEGORIES.get(i).equals(category), over = overTab(i, mx, my);
            insetFill(ctx, tabs[i][0], tabs[i][1], tabs[i][0] + tabs[i][2], tabs[i][1] + TAB_H,
                    on ? C_CYCLE_BG : over ? C_FIELD_HOVER : C_FIELD_BG, CONTROL_RADIUS);
            drawText(ctx, font, Component.literal(CATEGORIES.get(i)), tabs[i][0] + TAB_PAD,
                    tabs[i][1] + (TAB_H - font.lineHeight) / 2 + 1, on ? C_ACCENT : C_TEXT, false);
        }

        int ly = listTop;
        int listBottom = ly + rows * ITEM_H;
        String current = toDisplay(get.get());
        if (shown.isEmpty()) {
            drawCenteredText(ctx, font, Component.literal(AudioVisualTweaks.RECENT.equals(category) && query.isEmpty()
                    ? "No sounds changed yet" : "No sounds found"), popX + popW / 2,
                    ly + (rows * ITEM_H - font.lineHeight) / 2, C_TEXT_DIM);
        }
        ctx.enableScissor(popX, ly, popX + popW - 5, listBottom);
        for (int i = 0; i < rows; i++) {
            int idx = listScroll + i;
            if (idx >= shown.size()) break;
            int iy = ly + i * ITEM_H;
            String entry = shown.get(idx);
            boolean hov = mx >= popX && mx < popX + popW - 5 && my >= iy && my < iy + ITEM_H;
            if (hov || idx == highlight) ctx.fill(popX + 2, iy, popX + popW - 6, iy + ITEM_H, hov ? C_CYCLE_HOVER : C_CYCLE_BG);
            boolean selected = entry.equals(current);
            drawText(ctx, font, Component.literal(fit(font, entry, popW - 16)),
                    popX + PAD + 2, iy + (ITEM_H - font.lineHeight) / 2 + 1, selected ? C_ACCENT : C_TEXT, false);
        }
        ctx.disableScissor();

        scrollBar(ctx, popX + popW - 5, ly, rows * ITEM_H, rows, shown.size(), listScroll);
    }

    @Override boolean popupClick(double mx, double my) {
        if (!open) return false;
        boolean inside = mx >= popX && mx <= popX + popW && my >= popY && my <= popY + popH;
        if (!inside) { open = false; return true; }
        if (pressScrollBar(mx, my, listScroll)) return true;
        for (int i = 0; i < CATEGORIES.size(); i++) {
            if (!overTab(i, mx, my)) continue;
            category = CATEGORIES.get(i);
            refilter();
            showCurrent();
            return true;
        }
        int ly = listTop;
        if (my >= ly && my < ly + rows * ITEM_H && mx < popX + popW - 5) {
            int idx = listScroll + (int) ((my - ly) / ITEM_H);
            if (idx >= 0 && idx < shown.size()) choose(shown.get(idx));
        }
        return true;
    }

    @Override void scrollTo(int row) { listScroll = row; }

    @Override boolean popupScroll(double mx, double my, double amount) {
        if (!open) return false;
        if (!(mx >= popX && mx <= popX + popW && my >= popY && my <= popY + popH)) { open = false; return false; }
        listScroll -= (int) Math.signum(amount) * 3;
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, shown.size() - rows)));
        return true;
    }

    private void choose(String display) {
        set.accept(toStored(display));
        open = false;
    }

    private void refilter() {
        String[] terms = query.toLowerCase().trim().split("\\s+");
        List<AudioVisualTweaks.Entry> from = sounds;
        boolean everything = AudioVisualTweaks.ALL.equals(category);
        if (AudioVisualTweaks.RECENT.equals(category)) { // as in the Sound Manager: the sounds changed there
            from = new ArrayList<>();
            for (String id : PhantomConfig.modifiedTweaks(true))
                from.add(AudioVisualTweaks.describe(AudioVisualTweaks.Kind.SOUNDS, id));
            from.sort((a, b) -> toDisplay(a.id()).compareToIgnoreCase(toDisplay(b.id())));
            everything = true;
        }
        List<String> out = new ArrayList<>();
        for (AudioVisualTweaks.Entry sound : from) {
            if (!everything && !sound.category().equals(category)) continue;
            boolean ok = true;
            for (String t : terms) {
                if (!t.isEmpty() && !sound.search().contains(t)) { ok = false; break; }
            }
            if (ok) out.add(toDisplay(sound.id()));
        }
        shown = out;
        highlight = 0;
        listScroll = 0;
    }

    private void moveHighlight(int delta) {
        if (shown.isEmpty()) return;
        highlight = Math.max(0, Math.min(shown.size() - 1, highlight + delta));
        if (highlight < listScroll) listScroll = highlight;
        else if (highlight >= listScroll + rows) listScroll = highlight - rows + 1;
    }

    // ── Keyboard (the screen routes these here while the popup is open) ───────

    @Override void onKey(int key) {
        if (!open) return;
        if (key == InputConstants.KEY_ESCAPE) { open = false; return; }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (highlight < shown.size()) choose(shown.get(highlight));
            else open = false;
            return;
        }
        if (key == InputConstants.KEY_DOWN)     { moveHighlight(1); return; }
        if (key == InputConstants.KEY_UP)       { moveHighlight(-1); return; }
        if (key == InputConstants.KEY_PAGEDOWN) { moveHighlight(rows); return; }
        if (key == InputConstants.KEY_PAGEUP)   { moveHighlight(-rows); return; }
        if (isCtrlDown() && key == InputConstants.KEY_V) { query += pasteFromClipboard(); refilter(); return; }
        if (isCtrlDown() && key == InputConstants.KEY_A) { return; }
        if (key == InputConstants.KEY_BACKSPACE && !query.isEmpty()) {
            query = isCtrlDown() ? "" : query.substring(0, query.length() - 1);
            refilter();
        }
    }

    @Override void onChar(char c) {
        if (!open || c < ' ' || c == 127) return;
        query += c;
        refilter();
    }

    @Override boolean isCapturing() { return open; }
    @Override void cancel() { open = false; }
}
