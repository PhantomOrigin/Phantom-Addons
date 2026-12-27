package com.phantomaddons.gui;

import com.phantomaddons.features.miscskyblock.AudioVisualTweaks;
import com.phantomaddons.features.miscskyblock.AudioVisualTweaks.Entry;
import com.phantomaddons.features.miscskyblock.AudioVisualTweaks.Kind;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.phantomaddons.gui.GuiDraw.*;
import static com.phantomaddons.gui.Theme.*;

final class TweakManager {

    static final String BACK = "\u0000back";

    private static final int SIDE_ROW_H = 22, SIDE_GAP = 2, BACK_GAP = 6;
    private static final int PAD = 12, TOP_PAD = 4, HEADING_H = 22, ROW_GAP = 1;

    final Kind kind;
    private final int rowH, rowStride;
    String category = AudioVisualTweaks.ALL;

    private final List<Entry> all;
    private List<Entry> recentSnapshot = List.of();
    private final Map<String, TweakRow> rows = new HashMap<>();
    private List<Entry> shown = List.of();
    private String shownKey;
    private final List<String> sideEntries = new ArrayList<>();

    TweakManager(Kind kind) {
        this.kind = kind;
        this.rowH = TweakRow.heightFor(kind);
        this.rowStride = rowH + ROW_GAP;
        this.all = AudioVisualTweaks.entries(kind);
        sideEntries.add(BACK);
        sideEntries.addAll(AudioVisualTweaks.categories(kind));
    }

    // ── Data ─────────────────────────────────────────────────────────────────

    List<Entry> shown(String query) {
        String key = category + "|" + query;
        if (key.equals(shownKey)) return shown;
        List<Entry> out = new ArrayList<>();
        boolean recent = AudioVisualTweaks.RECENT.equals(category);
        boolean everything = AudioVisualTweaks.ALL.equals(category);
        for (Entry e : recent ? recentSnapshot : all) {
            if (!recent && !everything && !e.category().equals(category)) continue;
            if (query.isEmpty() || e.search().contains(query)) out.add(e);
        }
        shown = out;
        shownKey = key;
        return out;
    }

    void select(String newCategory) {
        category = newCategory;
        shownKey = null;
        if (AudioVisualTweaks.RECENT.equals(newCategory)) {
            List<Entry> snap = new ArrayList<>();
            for (String id : com.phantomaddons.PhantomConfig.modifiedTweaks(kind == Kind.SOUNDS))
                snap.add(AudioVisualTweaks.describe(kind, id));
            boolean sounds = kind == Kind.SOUNDS;
            snap.sort(java.util.Comparator
                    .comparingLong((Entry e) -> com.phantomaddons.PhantomConfig.tweakLastUsed(sounds, e.id()))
                    .reversed()
                    .thenComparing(Entry::display, String.CASE_INSENSITIVE_ORDER));
            recentSnapshot = snap;
        }
    }

    private TweakRow row(Entry e) {
        return rows.computeIfAbsent(e.id(), k -> new TweakRow(kind, e));
    }

    void cancelInputs() { for (TweakRow r : rows.values()) r.cancel(); }

    TweakRow capturing() {
        for (TweakRow r : rows.values()) if (r.isCapturing()) return r;
        return null;
    }

    // ── Sidebar ──────────────────────────────────────────────────────────────

    private int sideY(int index) {
        int y = 0;
        for (int i = 0; i < index; i++) y += SIDE_ROW_H + SIDE_GAP + (i == 0 ? BACK_GAP : 0);
        return y;
    }

    int sideTotalH() { return sideY(sideEntries.size()) - SIDE_GAP; }

    private String label(String entry) {
        return BACK.equals(entry) ? "\u25C0  Back" : entry;
    }

    void renderSidebar(GuiGraphicsExtractor ctx, PhantomScreen s, int px, int sideW, int startY, int bottom,
                       int scroll, int mx, int my) {
        ctx.enableScissor(px, startY, px + sideW, bottom);
        var font = s.font();
        for (int i = 0; i < sideEntries.size(); i++) {
            String entry = sideEntries.get(i);
            int ty = startY + sideY(i) - scroll;
            if (ty + SIDE_ROW_H < startY || ty > bottom) continue;

            float p = s.swapP(i);
            var pose = ctx.pose();
            pose.pushMatrix();
            pose.translate(s.swapDx(p, true), 0f);
            float prevFade = GuiFade.push(PhantomScreen.smooth(p));
            try {
                boolean back = BACK.equals(entry);
                boolean active = !back && entry.equals(category);
                boolean hover = p >= 1f && !active && mx >= px && mx <= px + sideW - 1
                        && my >= Math.max(ty, startY) && my <= Math.min(ty + SIDE_ROW_H, bottom);
                if (active) {
                    ctx.fill(px, ty, px + sideW - 1, ty + SIDE_ROW_H, C_TAB_ACTIVE);
                    ctx.fill(px, ty, px + 2, ty + SIDE_ROW_H, C_ACCENT);
                } else if (hover) {
                    ctx.fill(px, ty, px + sideW - 1, ty + SIDE_ROW_H, C_TAB_HOVER);
                }
                drawText(ctx, font, Component.literal(label(entry)), px + 14,
                        ty + (SIDE_ROW_H - font.lineHeight) / 2 + 1,
                        active || back ? C_ACCENT : hover ? C_TEXT : C_TEXT_DIM);
                if (back) hairline(ctx, px + 8, ty + SIDE_ROW_H + BACK_GAP / 2, px + sideW - 9,
                        ty + SIDE_ROW_H + BACK_GAP / 2 + 1, overlay(0x2A));
            } finally {
                GuiFade.pop(prevFade);
                pose.popMatrix();
            }
        }
        ctx.disableScissor();
    }

    String sidebarHit(double mx, double my, int px, int sideW, int startY, int bottom, int scroll) {
        if (mx < px || mx > px + sideW - 1 || my < startY || my >= bottom) return null;
        for (int i = 0; i < sideEntries.size(); i++) {
            int ty = startY + sideY(i) - scroll;
            if (my >= ty && my < ty + SIDE_ROW_H) return sideEntries.get(i);
        }
        return null;
    }

    // ── Content ──────────────────────────────────────────────────────────────

    int contentHeight(String query) {
        int n = shown(query).size();
        return TOP_PAD + HEADING_H + n * rowStride;
    }

    private int rowY(int index, int cy, int scroll) { return cy + TOP_PAD + HEADING_H + index * rowStride - scroll; }

    void renderContent(GuiGraphicsExtractor ctx, PhantomScreen s, int cx, int cy, int cw, int ch,
                       int scroll, String query, int mx, int my) {
        var font = s.font();
        List<Entry> list = shown(query);
        int x = cx + PAD, w = cw - PAD * 2;

        ctx.enableScissor(cx, cy, cx + cw, cy + ch);

        int hy = cy + TOP_PAD - scroll;
        headingButtons = false;
        if (hy + HEADING_H > cy) {
            float p = s.swapP(0);
            var pose = ctx.pose();
            pose.pushMatrix();
            pose.translate(s.swapDx(p, false), 0f);
            float prevFade = GuiFade.push(PhantomScreen.smooth(p));
            try {
                drawText(ctx, font, Component.literal(category), x + 8, hy + HEADING_H - font.lineHeight - 4, C_ACCENT);
                String count = list.size() + " " + (list.size() == 1 ? kind.noun : kind.plural);
                int countX = x + w - 8 - font.width(count);
                drawText(ctx, font, Component.literal(count), countX, hy + HEADING_H - font.lineHeight - 4, C_TEXT_DIM);

                int offW = font.width("All Off") + 12, onW = font.width("All On") + 12;
                btnY0 = hy + 4; btnY1 = hy + HEADING_H - 2;
                allOffX1 = countX - 8; allOffX0 = allOffX1 - offW;
                allOnX1 = allOffX0 - 4; allOnX0 = allOnX1 - onW;
                headingButtons = p >= 1f && !list.isEmpty();
                for (int b = 0; b < 2; b++) {
                    int x0 = b == 0 ? allOnX0 : allOffX0, x1 = b == 0 ? allOnX1 : allOffX1;
                    boolean hov = p >= 1f && mx >= x0 && mx <= x1 && my >= btnY0 && my <= btnY1;
                    raisedFill(ctx, x0, btnY0, x1, btnY1, hov ? C_CYCLE_HOVER : C_CYCLE_BG, CONTROL_RADIUS);
                    drawCenteredText(ctx, font, Component.literal(b == 0 ? "All On" : "All Off"), (x0 + x1) / 2,
                            btnY0 + (btnY1 - btnY0 - font.lineHeight) / 2 + 1, C_ACCENT);
                }
                hairline(ctx, x, hy + HEADING_H - 1, x + w, hy + HEADING_H, overlay(0x2A));
            } finally {
                GuiFade.pop(prevFade);
                pose.popMatrix();
            }
        }

        if (list.isEmpty()) {
            String msg = AudioVisualTweaks.RECENT.equals(category) && query.isEmpty()
                    ? "Nothing modified yet."
                    : "No results";
            drawCenteredText(ctx, font, Component.literal(msg), cx + cw / 2, cy + ch / 2, C_TEXT_DIM);
        }

        int first = Math.max(0, (scroll - TOP_PAD - HEADING_H) / rowStride);
        for (int i = first; i < list.size(); i++) {
            int y = rowY(i, cy, scroll);
            if (y >= cy + ch) break;
            if (y + rowH <= cy) continue;

            float p = s.swapP(i - first + 1);
            boolean landed = p >= 1f;
            var pose = ctx.pose();
            pose.pushMatrix();
            pose.translate(s.swapDx(p, false), 0f);
            float prevFade = GuiFade.push(PhantomScreen.smooth(p));
            try {
                if (landed && mx >= x && mx < x + w && my >= Math.max(cy, y) && my < Math.min(cy + ch, y + rowH))
                    ctx.fill(x, y, x + w, y + rowH, overlay(0x08));
                row(list.get(i)).render(ctx, s, x, y, w, landed ? mx : -1, landed ? my : -1);
                hairline(ctx, x, y + rowH - 1, x + w, y + rowH, overlay(0x12));
            } finally {
                GuiFade.pop(prevFade);
                pose.popMatrix();
            }
        }
        ctx.disableScissor();
    }

    private int allOnX0, allOnX1, allOffX0, allOffX1, btnY0, btnY1;
    private boolean headingButtons;

    boolean headingClick(double mx, double my, String query) {
        if (!headingButtons || my < btnY0 || my > btnY1) return false;
        boolean on;
        if (mx >= allOnX0 && mx <= allOnX1) on = true;
        else if (mx >= allOffX0 && mx <= allOffX1) on = false;
        else return false;
        List<String> ids = new ArrayList<>();
        for (Entry e : shown(query)) ids.add(e.id());
        com.phantomaddons.PhantomConfig.setTweaksEnabled(kind == Kind.SOUNDS, ids, on);
        return true;
    }

    record Hit(TweakRow row, int x, int y, int w) {}

    Hit rowAt(double mx, double my, int cx, int cy, int cw, int ch, int scroll, String query) {
        if (mx < cx || mx > cx + cw || my < cy || my > cy + ch) return null;
        List<Entry> list = shown(query);
        int x = cx + PAD, w = cw - PAD * 2;
        if (mx < x || mx > x + w) return null;
        for (int i = Math.max(0, (scroll - TOP_PAD - HEADING_H) / rowStride); i < list.size(); i++) {
            int y = rowY(i, cy, scroll);
            if (y > my) break;
            if (my < y + rowH) return new Hit(row(list.get(i)), x, y, w);
        }
        return null;
    }

    static String normalise(String q) { return q.toLowerCase(Locale.ROOT); }
}
