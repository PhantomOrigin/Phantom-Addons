package com.phantomaddons.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.phantomaddons.HudEditorScreen;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.miscskyblock.AudioVisualTweaks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.phantomaddons.gui.GuiDraw.*;
import static com.phantomaddons.gui.Theme.*;

public class PhantomScreen extends Screen {

    // ── Layout ────────────────────────────────────────────────────────────────

    private static final int SIDEBAR_W = 108;
    private static final int HEADER_H  = 34;
    private static final int BASE_PANEL_W = 400;
    private static final int BASE_PANEL_H = 280;
    private static int PANEL_W = BASE_PANEL_W;
    private static int PANEL_H = BASE_PANEL_H;
    private static final int SCREEN_MARGIN = 8;

    private float zoom = 1f;
    private int viewW, viewH;
    private static final int ROW_GAP   = 1;
    private static final int PAD       = 12;
    private static final int INDENT    = 12;
    private static final int PANEL_RADIUS = 6;
    private static final int GROUP_PAD_B = 2;
    private static final int HEADING_H = 22;
    private static final int SEARCH_W = 144, SEARCH_H = 17, SEARCH_PAD = 5, SEARCH_RIGHT = 7;
    private static final int BAR_H = 28;
    private static final String[] BAR_LABELS = { "HUD Layout Editor", "Discord", "GitHub" };

    private static final Identifier LOGO =
            Identifier.fromNamespaceAndPath("phantomaddons", "textures/gui/logo.png");
    private static final Identifier LOGO_LIGHT =
            Identifier.fromNamespaceAndPath("phantomaddons", "textures/gui/logo_light.png");

    private static final int C_DIM_OVERLAY_ALPHA       = 0xBB; // ~73% opaque — transparency off
    private static final int C_DIM_OVERLAY_ALPHA_TRANS = 0x7A; // ~48% opaque — transparency on
    private static final int C_DIM_OVERLAY_RGB         = 0x06080C;

    public static final int MOUSE_OFFSET = 2000;

    private Tab   currentTab = Tab.ABOUT;

    private static final float GROUP_STEP = 0.3f; // dropdown open/close: ~3.3 ticks ≈ 170 ms

    // ── Tab switch animation ─────────────────────────────────────────────────
    private List<RenderRow> outgoingRows = null;
    private float tabOutT       = 1f;
    private float tabInT        = 1f;
    private float tabInElapsed  = 0f;
    private static final float TAB_OUT_SPEED          = 0.5f;  // 2 ticks = 100 ms
    private static final float TAB_IN_SPEED           = 0.23f; // ~4.3 ticks ≈ 220 ms per row
    private static final float TAB_IN_STAGGER         = 0.5f;  // 25 ms between rows
    private static final int   TAB_IN_MAX_STAGGER_ROWS = 10;   // cap stagger growth for long tabs
    private static final int   TAB_OUT_DIST = 24;
    private static final int   TAB_IN_DIST  = 40;

    // ── Sound / Particle Manager ─────────────────────────────────────────────
    private enum Swap { NONE, OUT, IN }
    private TweakManager mgr = null;          // null = the normal menu
    private Swap     swap        = Swap.NONE;
    private float    swapElapsed = 0f;
    private Runnable swapAction  = null;
    private int      mainScroll = 0, mainTabScroll = 0;
    private static final float SWAP_SPEED       = 0.4f;  // per tick, for one row: 2.5 ticks ≈ 125 ms
    private static final float SWAP_STAGGER     = 0.3f;  // ticks between one row and the next
    private static final int   SWAP_MAX_STAGGER = 9;
    private static final float SWAP_PHASE       = SWAP_MAX_STAGGER * SWAP_STAGGER + 1f / SWAP_SPEED;
    private static final int   SWAP_SIDE_DIST   = 110;
    private static final int   SWAP_CONTENT_DIST = 140;

    float swapP(int index) {
        if (swap == Swap.NONE) return 1f;
        float t = Mth.clamp((swapElapsed - Math.min(Math.max(index, 0), SWAP_MAX_STAGGER) * SWAP_STAGGER) * SWAP_SPEED, 0f, 1f);
        return swap == Swap.OUT ? 1f - t : t;
    }

    float swapDx(float p, boolean sidebar) {
        if (swap == Swap.NONE || p >= 1f) return 0f;
        float off = swap == Swap.OUT ? (1f - p) * (1f - p) : 1f - easeOut(p);
        return (sidebar ? -SWAP_SIDE_DIST : SWAP_CONTENT_DIST) * off;
    }

    private void startSwap(Runnable atMidpoint) {
        swap = Swap.OUT;
        swapElapsed = 0f;
        swapAction = atMidpoint;
    }

    private void clearSearch() {
        query = "";
        if (searchField != null) searchField.setValue("");
        scroll = 0;
    }

    public void openManager(AudioVisualTweaks.Kind kind) {
        if (swap != Swap.NONE || mgr != null) return;
        startSwap(() -> {
            cancelAllInputs();
            mainScroll = scroll;
            mainTabScroll = tabScroll;
            mgr = new TweakManager(kind);
            clearSearch();
            tabScroll = 0;
            sbMaxScroll = 0;
        });
    }

    public void openManagerNow(AudioVisualTweaks.Kind kind) {
        mgr = new TweakManager(kind);
        swap = Swap.IN;
        swapElapsed = 0f;
        tabInT = 1f;
    }

    private void closeManager() {
        if (swap != Swap.NONE || mgr == null) return;
        startSwap(() -> {
            cancelAllInputs();
            mgr = null;
            clearSearch();
            scroll = mainScroll;
            tabScroll = mainTabScroll;
            sbMaxScroll = 0;
            outgoingRows = null;
            tabOutT = 1f;
            tabInT = 1f;
        });
    }

    private void stepSwap(float delta) {
        if (swap == Swap.NONE) return;
        swapElapsed += delta;
        if (swapElapsed < SWAP_PHASE) return;
        if (swap == Swap.OUT) {
            if (swapAction != null) swapAction.run();
            swapAction = null;
            swap = Swap.IN;
            swapElapsed = 0f;
        } else {
            swap = Swap.NONE;
        }
    }

    // ── Menu tree ─────────────────────────────────────────────────────────────

    private static class RenderRow {
        Node node; int x, y, w, h, contentH, depth;
    }

    private static final Map<String, Boolean> EXPANDED = new HashMap<>();
    private static final Map<String, Float>   ANIM     = new HashMap<>();
    private static final Map<String, Float>   GROUP_TOGGLE_ANIM = new HashMap<>();

    // ── Feature lists ─────────────────────────────────────────────────────────

    private final List<Node>    roots     = new ArrayList<>();
    private final List<Feature> allLeaves = new ArrayList<>();
    private final List<Group>   allGroups = new ArrayList<>();

    private Feature capturingFeature(boolean includeKeyCaptures) {
        for (Feature f : allLeaves)
            if (f.isCapturing() && (includeKeyCaptures || !(f instanceof KeyCapture))) return f;
        return mgr != null ? mgr.capturing() : null;
    }

    private void cancelAllInputs() {
        for (Feature f : allLeaves) f.cancel();
        if (mgr != null) mgr.cancelInputs();
    }

    private Popup openPicker() {
        for (Feature f : allLeaves) if (f instanceof Popup sp && sp.hasPopup()) return sp;
        return null;
    }

    private void refreshDynamic() {
        boolean changed = false;
        for (Group g : new ArrayList<>(allGroups)) {
            if (g.populate == null) continue;
            Object now = g.stamp.get();
            if (java.util.Objects.equals(now, g.lastStamp)) continue;
            g.lastStamp = now;
            g.children.clear();
            g.populate.accept(g);
            changed = true;
        }
        if (changed) {
            allLeaves.clear();
            allGroups.clear();
            collect(roots);
            filteredQuery = null;
        }
    }

    private void buildFeatures() {
        roots.clear();
        allLeaves.clear();
        allGroups.clear();
        filteredQuery = null;

        MenuBuilder m = new MenuBuilder(this, roots);
        for (Tab t : Tab.values()) {
            m.setTab(t);
            t.build(m);
        }
        collect(roots);
    }

    private void collect(List<Node> nodes) {
        for (Node n : nodes) {
            if (n instanceof Leaf l) allLeaves.add(l.f);
            else if (n instanceof Group g) { allGroups.add(g); collect(g.children); }
        }
    }

    // ── Hooks for the tab files ───────────────────────────────────────────────

    public void rebuild() { buildFeatures(); }

    public void openHudEditor() {
        Minecraft.getInstance().gui.setScreen(new HudEditorScreen(this));
    }

    public void onThemeChanged() {
        Theme.apply(PhantomConfig.getUiTheme());
        if (searchField != null) {
            searchField.setTextColor(C_TEXT);
            searchField.setTextShadow(darkMode);
        }
    }

    public void onGuiScaleChanged() {
        resize(width, height);
    }

    // ── Size change confirmation ─────────────────────────────────────────────

    private static final long SIZE_CONFIRM_MS = 10_000;
    private float sizeBackGui = Float.NaN, sizeBackContent;
    private long  sizeDeadline;
    private float sizeBarAnim;
    private String sizeBarCount = "";
    private int[] sizeBarRect, sizeKeepRect, sizeRevertRect;

    public float menuZoom() { return zoom; }

    public void sizeChangeStarted() {
        if (Float.isNaN(sizeBackGui)) {
            sizeBackGui = PhantomConfig.getUiGuiScale();
            sizeBackContent = PhantomConfig.getUiContentScale();
        }
        sizeDeadline = 0;
    }

    public void sizeChangeFinished() {
        if (Float.isNaN(sizeBackGui)) return;
        if (sizeBackGui == PhantomConfig.getUiGuiScale() && sizeBackContent == PhantomConfig.getUiContentScale()) {
            sizeBackGui = Float.NaN;
            sizeDeadline = 0;
            return;
        }
        sizeDeadline = Util.getMillis() + SIZE_CONFIRM_MS;
    }

    private boolean sizeConfirmPending() { return !Float.isNaN(sizeBackGui); }

    private void keepSizes() {
        sizeBackGui = Float.NaN;
        sizeDeadline = 0;
    }

    private void revertSizes() {
        if (!sizeConfirmPending()) return;
        float gui = sizeBackGui, content = sizeBackContent;
        sizeBackGui = Float.NaN;
        sizeDeadline = 0;
        PhantomConfig.setUiGuiScale(gui);
        PhantomConfig.setUiContentScale(content);
        resize(width, height);
    }

    private void renderSizeConfirm(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        boolean up = sizeDeadline > 0 && !closing;
        sizeBarAnim = Mth.clamp(sizeBarAnim + (up ? delta : -delta) * 0.3f, 0f, 1f);
        sizeBarRect = sizeKeepRect = sizeRevertRect = null;
        if (sizeBarAnim <= 0f) return;
        long left = up ? Math.max(0L, sizeDeadline - Util.getMillis()) : 0L;
        if (up) sizeBarCount = "Reverting in " + (left + 999) / 1000 + "s"; // keeps the last count while sliding away

        String msg = "Keep the new menu size?";
        int keepW = font.width("Keep") + 16, revertW = font.width("Revert") + 16, btnH = 16;
        int textW = Math.max(font.width(msg), font.width(sizeBarCount));
        int bw = 10 + textW + 14 + keepW + 6 + revertW + 8, bh = 32;
        float ease = easeOut(sizeBarAnim);
        int bx = (width - bw) / 2;
        int by = height - 12 - bh + Math.round((1f - ease) * (bh + 16));

        float prevFade = GuiFade.push(smooth(sizeBarAnim));
        try {
            roundedFill(ctx, bx - 1, by - 1, bx + bw + 1, by + bh + 1, C_BORDER, 7);
            roundedFill(ctx, bx, by, bx + bw, by + bh, C_HEADER, 6);
            drawText(ctx, font, Component.literal(msg), bx + 10, by + 6, C_TEXT, darkMode);
            drawText(ctx, font, Component.literal(sizeBarCount), bx + 10, by + 18, C_TEXT_DIM, false);
            // time left, running down along the bottom edge
            int barW = Math.round((bw - 12) * (left / (float) SIZE_CONFIRM_MS));
            if (barW > 0) roundedFill(ctx, bx + 6, by + bh - 3, bx + 6 + barW, by + bh - 1, C_ACCENT, 1);

            int ky = by + (bh - btnH) / 2;
            int kx = bx + bw - 8 - revertW - 6 - keepW, rx = bx + bw - 8 - revertW;
            boolean keepHov = up && mx >= kx && mx < kx + keepW && my >= ky && my < ky + btnH;
            boolean revHov  = up && mx >= rx && mx < rx + revertW && my >= ky && my < ky + btnH;
            roundedFill(ctx, kx, ky, kx + keepW, ky + btnH, keepHov ? shade(C_ON, 18) : C_ON, CONTROL_RADIUS);
            drawText(ctx, font, Component.literal("Keep"), kx + 8, ky + 4, 0xFFFFFFFF, darkMode);
            roundedFill(ctx, rx, ky, rx + revertW, ky + btnH, overlay(revHov ? 0x30 : 0x18), CONTROL_RADIUS);
            drawText(ctx, font, Component.literal("Revert"), rx + 8, ky + 4, C_TEXT, darkMode);

            if (up) {
                sizeBarRect    = new int[]{ bx, by, bx + bw, by + bh };
                sizeKeepRect   = new int[]{ kx, ky, kx + keepW, ky + btnH };
                sizeRevertRect = new int[]{ rx, ky, rx + revertW, ky + btnH };
            }
        } finally {
            GuiFade.pop(prevFade);
        }
    }

    private static boolean inRect(MouseButtonEvent click, int[] r) {
        return r != null && click.x() >= r[0] && click.x() < r[2] && click.y() >= r[1] && click.y() < r[3];
    }

    public void disableAllFeatures() {
        for (Node n : roots) {
            if (n.tab == Tab.ABOUT) continue;
            if (n instanceof Leaf l && l.f instanceof Toggle t) {
                if (t.get.get()) t.set.accept(false);
            } else if (n instanceof Group g && g.get != null && g.set != null) {
                if (g.get.get()) g.set.accept(false);
            }
        }
        PhantomConfig.save();
    }

    Font font() { return font; }


    // ── State ─────────────────────────────────────────────────────────────────

    private EditBox searchField;
    private String          query       = "";
    private String          filteredQuery = null;
    private final List<Node> filtered   = new ArrayList<>();
    private int             scroll      = 0;
    private Feature         dragFeature = null;
    private int             dragX, dragY, dragW;

    private boolean draggingScroll = false;
    private int     sbThumbY, sbThumbH, sbTrackTop, sbTrackH, sbMaxScroll;

    private int tabScroll = 0;
    private final List<TabRow> tabRows = new ArrayList<>();

    private record TabRow(Tab tab, boolean isHeader, String label, int y, int h) {}

    // ── Open/close animation ─────────────────────────────────────────────────

    private static final float OPEN_ANIM_SPEED  = 0.2f;  // per tick: 5 ticks = 250 ms to open
    private static final float CLOSE_ANIM_SPEED = 0.28f; // ~180 ms, a little snappier to close

    private float   openAnim = 0f;
    private boolean closing  = false;
    float frameDelta = 0f;

    private float openProgress() {
        return smooth(openAnim);
    }

    static float smooth(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float easeOut(float t) {
        float u = 1f - Mth.clamp(t, 0f, 1f);
        return 1f - u * u * u;
    }

    // ── Constructor ───────────────────────────────────────────────────────────

    public PhantomScreen() {
        super(Component.literal("PhantomAddons"));
        Theme.apply(PhantomConfig.getUiTheme());
        buildFeatures();
        startTabIn(currentTab);
    }

    private void layout() {
        float content = PhantomConfig.getUiContentScale();
        PANEL_W = Math.round(BASE_PANEL_W / content);
        PANEL_H = Math.round(BASE_PANEL_H / content);
        float fits = Math.min((width - SCREEN_MARGIN * 2) / (float) BASE_PANEL_W,
                (height - SCREEN_MARGIN * 2) / (float) BASE_PANEL_H);
        zoom = Math.max(0.1f, Math.min(PhantomConfig.getUiGuiScale(), fits)) * content;
        viewW = Math.round(width / zoom);
        viewH = Math.round(height / zoom);
    }

    private MouseButtonEvent inMenu(MouseButtonEvent click) {
        return new MouseButtonEvent(click.x() / zoom, click.y() / zoom, click.buttonInfo());
    }

    @Override
    public void onClose() {
        if (!closing) {
            revertSizes();
            closing = true;
            return;
        }
        PhantomConfig.saveNow();
        super.onClose();
    }

    // ── Geometry ──────────────────────────────────────────────────────────────

    private int px() { return viewW / 2 - PANEL_W / 2; }
    private int py() { return viewH / 2 - PANEL_H / 2; }
    private int cx() { return px() + SIDEBAR_W; }
    private int cy() { return py() + HEADER_H; }
    private int cw() { return PANEL_W - SIDEBAR_W; }
    private int ch() { return PANEL_H - HEADER_H; }

    // ── Init ──────────────────────────────────────────────────────────────────

    @Override
    protected void init() {
        layout();
        int sbx = px() + PANEL_W - SEARCH_RIGHT - SEARCH_W;
        int sby = py() + (HEADER_H - SEARCH_H) / 2;
        final int hitX0 = sbx, hitY0 = sby, hitX1 = sbx + SEARCH_W, hitY1 = sby + SEARCH_H;
        searchField = new EditBox(font, sbx + SEARCH_PAD, sby + SEARCH_PAD,
                SEARCH_W - 2 * SEARCH_PAD, 9, Component.empty()) {
            @Override
            public boolean isMouseOver(double mouseX, double mouseY) {
                return mouseX >= hitX0 && mouseX < hitX1 && mouseY >= hitY0 && mouseY < hitY1;
            }
        };
        searchField.setMaxLength(64);
        searchField.setBordered(false);
        searchField.setTextColor(C_TEXT);
        searchField.setTextShadow(darkMode);
        searchField.setValue(query);
        searchField.setResponder(s -> { query = s.toLowerCase(); scroll = 0; });
        addRenderableWidget(searchField);
    }

    // ── Anim state ──────────────────────────────────────────────────────────────

    private boolean isExpanded(Group g) { return EXPANDED.getOrDefault(g.key, false); }
    // ANIM holds linear progress; layout uses it eased so dropdowns start and settle gently
    private float   animOf(Group g)      { return smooth(ANIM.getOrDefault(g.key, 0f)); }
    private float   catAnimOf(String category) { return smooth(ANIM.getOrDefault("cat:" + category, 0f)); }

    private static final List<String> CATEGORY_KEYS = new ArrayList<>();
    static {
        for (Tab t : Tab.values())
            if (t.category != null && !CATEGORY_KEYS.contains("cat:" + t.category)) CATEGORY_KEYS.add("cat:" + t.category);
    }

    private static void stepExpandAnim(String key, float step) {
        float cur = ANIM.getOrDefault(key, 0f);
        float tgt = EXPANDED.getOrDefault(key, false) ? 1f : 0f;
        if (cur == tgt) return;
        ANIM.put(key, cur < tgt ? Math.min(tgt, cur + step) : Math.max(tgt, cur - step));
    }

    private void stepAnims(float delta) {
        float step = delta * GROUP_STEP;
        for (Group g : allGroups) {
            stepExpandAnim(g.key, step);

            if (g.get != null) {
                float tTgt = g.get.get() ? 1f : 0f;
                float tCur = GROUP_TOGGLE_ANIM.getOrDefault(g.key, tTgt);
                if (tCur != tTgt) {
                    tCur += (tTgt - tCur) * Math.min(1f, delta * TOGGLE_ANIM_SPEED);
                    GROUP_TOGGLE_ANIM.put(g.key, tCur);
                }
            }
        }

        for (String key : CATEGORY_KEYS) stepExpandAnim(key, step);
    }

    private void startTabIn(Tab t) {
        tabInT = 0f;
        tabInElapsed = 0f;
    }

    // ── Layout ────────────────────────────────────────────────────────────────

    private List<Node> filteredRoots() {
        if (!query.equals(filteredQuery)) {
            filtered.clear();
            for (Node n : roots) {
                Node f = filterNode(n, query);
                if (f != null) filtered.add(f);
            }
            filteredQuery = query;
        }
        return filtered;
    }

    private List<RenderRow> layoutRows() {
        if (!query.isEmpty()) {
            List<RenderRow> out = new ArrayList<>();
            int baseX = cx() + PAD;
            int baseW = cw() - PAD * 2;
            int[] y = { cy() + topPad(null) - scroll };
            for (Node f : filteredRoots()) layoutNode(f, 0, baseX, baseW, 1f, y, out);
            return out;
        }
        return layoutRowsForTab(currentTab);
    }

    private int topPad(Tab tab) {
        if (tab == null || !query.isEmpty()) return 5;
        for (Node n : roots) {
            if (n.tab != tab) continue;
            return n instanceof Heading ? 4 : 5;
        }
        return 5;
    }

    private List<RenderRow> layoutRowsForTab(Tab tab) {
        List<RenderRow> out = new ArrayList<>();
        int baseX = cx() + PAD;
        int baseW = cw() - PAD * 2;
        int[] y = { cy() + topPad(tab) - scroll };
        for (Node n : roots) {
            if (n.tab != tab) continue;
            layoutNode(n, 0, baseX, baseW, 1f, y, out);
        }
        return out;
    }

    private Node filterNode(Node n, String q) {
        if (n instanceof Heading) return null;
        if (n instanceof Leaf lf) {
            return lf.f.searchName.contains(q) ? lf : null;
        }
        Group g = (Group) n;
        if (g.searchName.contains(q)) return g; // title match → whole dropdown
        Group copy = null;
        for (Node c : g.children) {
            Node fc = filterNode(c, q);
            if (fc != null) {
                if (copy == null) {
                    copy = new Group(g.name, g.tab, g.key, g.get, g.set).withTooltip(g.tooltip);
                    copy.warnWhen = g.warnWhen;
                    copy.warnText = g.warnText;
                }
                copy.children.add(fc);
            }
        }
        return copy;
    }

    private void layoutNode(Node n, int depth, int baseX, int baseW,
                            float ancestorAnim, int[] y, List<RenderRow> out) {
        if (n instanceof Leaf lf && !lf.f.visible.get()) {
            RenderRow r = new RenderRow();
            r.node = n; r.depth = depth; r.contentH = 0; r.h = 0;
            r.x = baseX + depth * INDENT;
            r.w = baseW - depth * INDENT;
            r.y = y[0];
            out.add(r);
            return;
        }

        int naturalH = n instanceof Heading ? HEADING_H : ROW_H;
        int slotH = Math.round(naturalH * ancestorAnim);
        int gap   = Math.round(ROW_GAP * ancestorAnim);

        RenderRow r = new RenderRow();
        r.node = n; r.depth = depth; r.contentH = naturalH; r.h = slotH;
        r.x = baseX + depth * INDENT;
        r.w = baseW - depth * INDENT;
        r.y = y[0];
        out.add(r);
        y[0] += slotH + gap;

        if (n instanceof Group g) {
            float childAnim = ancestorAnim * animOf(g);
            if (childAnim > 0.002f && !g.children.isEmpty()) {
                y[0] += Math.round(GROUP_PAD_B * childAnim);
                for (Node c : g.children)
                    layoutNode(c, depth + 1, baseX, baseW, childAnim, y, out);
                y[0] += Math.round((GROUP_PAD_B + ROW_GAP) * childAnim);
            }
        }
    }

    // ── Input ─────────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(MouseButtonEvent screenClick, boolean isDoubleClick) {
        if (inRect(screenClick, sizeKeepRect))   { keepSizes();   return true; }
        if (inRect(screenClick, sizeRevertRect)) { revertSizes(); return true; }
        if (inRect(screenClick, sizeBarRect))    return true;
        MouseButtonEvent click = inMenu(screenClick);
        for (Feature f : allLeaves) {
            if (f instanceof KeyCapture kc && kc.capturing) { kc.onMouseButton(click.button()); return true; }
        }

        Popup picker = openPicker();
        if (picker != null && click.button() == InputConstants.MOUSE_BUTTON_LEFT) return picker.popupClick(click.x(), click.y());

        if (super.mouseClicked(click, isDoubleClick)) return true;
        if (searchField != null) searchField.setFocused(false);
        this.setFocused(null);
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;

        double mx = click.x(), my = click.y();

        if (mx >= px() && mx < px() + SIDEBAR_W && my >= barTop() && my < py() + PANEL_H) {
            int[][] rects = barButtonRects();
            for (int i = 0; i < rects.length; i++) {
                int[] r = rects[i];
                if (mx >= r[0] && mx < r[2] && my >= r[1] && my < r[3]) { barAction(i); break; }
            }
            return true;
        }

        if (swap != Swap.NONE) return true; // tabs and rows are mid-flight

        if (sbMaxScroll > 0) {
            int sbX = cx() + cw() - 5;
            if (mx >= sbX - 1 && mx <= sbX + 4 && my >= sbTrackTop && my <= sbTrackTop + sbTrackH) {
                if (my >= sbThumbY && my <= sbThumbY + sbThumbH) {
                    draggingScroll = true;
                } else {
                    setScrollFromThumb(my - sbThumbH / 2.0);
                    draggingScroll = true;
                }
                return true;
            }
        }

        if (mgr != null) return managerClick(mx, my);

        int startY = py() + HEADER_H + 6;
        for (TabRow r : tabRows) {
            int ty = startY + r.y() - tabScroll;
            if (ty < startY || ty + r.h() > barTop()) continue;
            if (!(mx >= px() && mx <= px() + SIDEBAR_W - 1 && my >= ty && my <= ty + r.h())) continue;

            if (r.isHeader()) {
                toggleCategory(r.label());
                return true;
            }
            if (r.h() < TAB_ROW_H - 1) continue; // skip rows still animating in/out

            if (r.tab() != currentTab) {
                cancelAllInputs();
                outgoingRows = layoutRowsForTab(currentTab);
                tabOutT = 0f;
                currentTab = r.tab();
                startTabIn(currentTab);
                scroll = 0;
            }
            return true;
        }

        cancelAllInputs();

        if (tabOutT >= 1f && mx >= cx() && mx <= cx() + cw() && my >= cy() && my <= cy() + ch()) {
            for (RenderRow r : layoutRows()) {
                if (r.h < r.contentH - 1) continue; // skip rows mid-animation
                if (my < r.y || my > r.y + r.contentH) continue;
                if (mx < r.x || mx > r.x + r.w) continue;

                if (r.node instanceof Group g) {
                    if (groupHeaderDown(g, mx, my, r.x, r.y, r.w)) return true;
                    return true;
                } else if (r.node instanceof Leaf lf) {
                    if (lf.f.onDown(mx, my, r.x, r.y, r.w)) {
                        dragFeature = lf.f;
                        dragX = r.x; dragY = r.y; dragW = r.w;
                        return true;
                    }
                    return false;
                }
            }
        }
        return false;
    }

    private boolean managerClick(double mx, double my) {
        cancelAllInputs();
        String hit = mgr.sidebarHit(mx, my, px(), SIDEBAR_W, py() + HEADER_H + 6, barTop(), tabScroll);
        if (hit != null) {
            if (TweakManager.BACK.equals(hit)) closeManager();
            else if (!hit.equals(mgr.category)) { mgr.select(hit); scroll = 0; }
            return true;
        }
        if (mgr.headingClick(mx, my, query)) return true;
        TweakManager.Hit row = mgr.rowAt(mx, my, cx(), cy(), cw(), ch(), scroll, query);
        if (row != null && row.row().onDown(mx, my, row.x(), row.y(), row.w())) {
            dragFeature = row.row();
            dragX = row.x(); dragY = row.y(); dragW = row.w();
            return true;
        }
        return false;
    }

    private boolean groupHeaderDown(Group g, double mx, double my, int x, int y, int w) {
        if (g.get != null && g.set != null) {
            if (switchHit(mx, my, x, y, w)) {
                GROUP_TOGGLE_ANIM.putIfAbsent(g.key, g.get.get() ? 1f : 0f);
                g.set.accept(!g.get.get());
                return true;
            }
        }
        if (g.expandable()) EXPANDED.put(g.key, !isExpanded(g));
        return true;
    }

    private void setScrollFromThumb(double thumbTop) {
        if (sbTrackH - sbThumbH <= 0) { scroll = 0; return; }
        double frac = (thumbTop - sbTrackTop) / (sbTrackH - sbThumbH);
        scroll = Mth.clamp((int) Math.round(frac * sbMaxScroll), 0, sbMaxScroll);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent screenClick, double screenDx, double screenDy) {
        MouseButtonEvent click = inMenu(screenClick);
        double dx = screenDx / zoom, dy = screenDy / zoom;
        Popup picker = openPicker();
        if (picker != null && picker.popupDrag(click.x(), click.y())) return true;
        if (draggingScroll) {
            setScrollFromThumb(click.y() - sbThumbH / 2.0);
            return true;
        }
        if (dragFeature != null) { dragFeature.onDrag(click.x(), click.y(), dragX, dragY, dragW); return true; }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent screenClick) {
        MouseButtonEvent click = inMenu(screenClick);
        draggingScroll = false;
        for (Feature f : allLeaves) if (f instanceof Popup p) p.popupRelease();
        if (dragFeature != null) { dragFeature.onUp(); dragFeature = null; }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double screenX, double screenY, double hScroll, double vScroll) {
        double mx = screenX / zoom, my = screenY / zoom;
        Popup picker = openPicker();
        if (picker != null && picker.popupScroll(mx, my, vScroll)) return true;
        if (mx >= px() && mx <= px() + SIDEBAR_W && my >= py() + HEADER_H && my <= py() + PANEL_H) {
            tabScroll -= (int)(vScroll * 12); return true;
        }
        if (mx >= cx() && mx <= cx() + cw() && my >= cy() && my <= cy() + ch()) {
            scroll -= (int)(vScroll * 12); return true;
        }
        return super.mouseScrolled(mx, my, hScroll, vScroll);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();

        Feature capturing = capturingFeature(true);
        if (capturing != null) { capturing.onKey(key); return true; }
        if (sizeDeadline > 0 && (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER)) { keepSizes(); return true; }
        if (key == InputConstants.KEY_ESCAPE && searchField != null && searchField.isFocused()) {
            searchField.setFocused(false);
            this.setFocused(null);
            return true;
        }

        if (key == InputConstants.KEY_ESCAPE && mgr != null) { closeManager(); return true; }
        if (key == InputConstants.KEY_ESCAPE) { this.onClose(); return true; }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent input) {
        Feature capturing = capturingFeature(false);
        if (capturing != null) { capturing.onChar((char) input.codepoint()); return true; }
        if (searchField != null && searchField.isFocused()) return super.charTyped(input);
        return false;
    }

    // ── Render ────────────────────────────────────────────────────────────────

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        int baseAlpha = PhantomConfig.isUiTransparencyEnabled() ? C_DIM_OVERLAY_ALPHA_TRANS : C_DIM_OVERLAY_ALPHA;
        int overlayA = (int) (baseAlpha * openProgress()) << 24;
        ctx.fill(0, 0, width, height, C_DIM_OVERLAY_RGB | overlayA);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int screenMx, int screenMy, float delta) {
        int mx = Math.round(screenMx / zoom), my = Math.round(screenMy / zoom);
        GuiFade.reset();
        delta = Math.min(delta, 1f);
        this.frameDelta = delta;
        if (sizeDeadline > 0 && Util.getMillis() >= sizeDeadline) revertSizes(); // nobody said keep
        refreshDynamic();
        updateTextInput();
        extractBackground(ctx, screenMx, screenMy, delta);

        if (closing) {
            openAnim = Math.max(0f, openAnim - delta * CLOSE_ANIM_SPEED);
            if (openAnim <= 0f) { super.onClose(); return; }
        } else if (openAnim < 1f) {
            openAnim = Math.min(1f, openAnim + delta * OPEN_ANIM_SPEED);
        }

        if (tabOutT < 1f) {
            tabOutT = Math.min(1f, tabOutT + delta * TAB_OUT_SPEED);
            if (tabOutT >= 1f) outgoingRows = null;
        } else if (tabInT < 1f) {
            tabInElapsed += delta;
            float maxNeeded = TAB_IN_MAX_STAGGER_ROWS * TAB_IN_STAGGER + 1f / TAB_IN_SPEED;
            tabInT = Math.min(1f, tabInElapsed / maxNeeded);
        }
        stepAnims(delta);
        stepSwap(delta);

        int px = px(), py = py();
        float prog  = openProgress();
        float scale = 0.92f + 0.08f * prog;
        float pcx = px + PANEL_W / 2f, pcy = py + PANEL_H / 2f;

        var m = ctx.pose();
        m.pushMatrix();
        m.scale(zoom, zoom);
        m.pushMatrix();
        m.translate(pcx, pcy);
        m.scale(scale, scale);
        m.translate(-pcx, -pcy);
        float prevFade = GuiFade.push(prog);
        boolean prevSmooth = GuiSmooth.begin();
        try {

        int outlineColor = PhantomConfig.isUiTransparencyEnabled() ? withAlpha(C_BORDER, CONTENT_ALPHA_TRANS) : C_BORDER;
        roundedFill(ctx, px - 1, py - 1, px + PANEL_W + 1, py + PANEL_H + 1, outlineColor, PANEL_RADIUS + 1);
        boolean transparentBg = PhantomConfig.isUiTransparencyEnabled();
        int bgShade = transparentBg ? 26 : 10;
        double gradCenterX = px + SIDEBAR_W + 24;
        double gradCenterY = py + HEADER_H + 20;
        double gradRadius  = Math.hypot(PANEL_W, PANEL_H) * 0.85;
        roundedFillRadial(ctx, px, py, px + PANEL_W, py + PANEL_H,
                gradCenterX, gradCenterY, gradRadius,
                shade(C_BG, bgShade), shade(C_BG, -bgShade), PANEL_RADIUS, true, true, true, true);

        int clipPad = (int) Math.ceil(2f / Math.max(0.5f, zoom * scale)) + 1;
        ctx.enableScissor(px, py, px + PANEL_W + clipPad, py + PANEL_H + clipPad);
        roundedFill(ctx, px, py, px + PANEL_W, py + HEADER_H, C_HEADER, PANEL_RADIUS, true, true, false, false);
        int logoS = HEADER_H - 8, logoX = px + 6, logoY = py + 4;
        ctx.blit(darkMode ? LOGO : LOGO_LIGHT, logoX, logoY, logoX + logoS, logoY + logoS, 0f, 1f, 0f, 1f);
        drawText(ctx, font, Component.literal("PhantomAddons"),
                logoX + logoS + 6, py + (HEADER_H - font.lineHeight) / 2 + 1, C_ACCENT);

        int sbx = px + PANEL_W - SEARCH_RIGHT - SEARCH_W, sby = py + (HEADER_H - SEARCH_H) / 2;
        insetFill(ctx, sbx, sby, sbx + SEARCH_W, sby + SEARCH_H, darkMode ? 0xFF0F1218 : 0xFFFFFBEF, CONTROL_RADIUS);
        if (searchField != null && query.isEmpty() && !searchField.isFocused()) {
            drawText(ctx, font, Component.literal("Search..."), sbx + SEARCH_PAD, sby + SEARCH_PAD, C_TEXT_DIM, false);
        }

        roundedFill(ctx, px, py + HEADER_H, px + SIDEBAR_W, py + PANEL_H, C_SIDEBAR, PANEL_RADIUS, false, false, true, false);
        Popup picker = openPicker();
        int underX = picker == null ? mx : -10_000, underY = picker == null ? my : -10_000;
        renderTabs(ctx, px, py, underX, underY);
        renderSidebarBar(ctx, px, py, underX, underY);
        renderContent(ctx, underX, underY);
        hairline(ctx, px, py + HEADER_H - 1, px + PANEL_W, py + HEADER_H, C_ACCENT);
        hairline(ctx, px + SIDEBAR_W - 1, py + HEADER_H, px + SIDEBAR_W, py + PANEL_H, C_BORDER);
        if (picker != null) {
            picker.setArea(cx(), cy(), cw(), ch());
            picker.renderPopup(ctx, this, mx, my);
        }
        if (barHoverLabel != null) drawTooltip(ctx, barHoverLabel, mx, my);
        if (pendingTip != null || pendingWarn != null) {
            ctx.nextStratum();
            drawTooltip(ctx, pendingTip, pendingWarn, pendingTipX, pendingTipY, cx(), cy(), cx() + cw(), cy() + ch());
            pendingTip = pendingWarn = null;
        }
        ctx.disableScissor();

        if (prog >= 1f) {
            super.extractRenderState(ctx, mx, my, delta);
        } else if (!query.isEmpty() && searchField != null) {
            drawText(ctx, font, Component.literal(searchField.getValue()), sbx + SEARCH_PAD, sby + SEARCH_PAD, C_TEXT, darkMode);
        }
        } finally {
            GuiFade.pop(prevFade);
            GuiSmooth.end(prevSmooth);
        }

        m.popMatrix();
        m.popMatrix();

        renderSizeConfirm(ctx, screenMx, screenMy, delta);
    }

    private static final int TAB_ROW_H    = 22;
    private static final int TAB_HEADER_H = 16;
    private static final int TAB_GAP      = 2;

    private static boolean isCategoryExpanded(String category) {
        return EXPANDED.getOrDefault("cat:" + category, false);
    }

    private static void toggleCategory(String category) {
        boolean open = !isCategoryExpanded(category);
        for (String key : CATEGORY_KEYS) EXPANDED.put(key, false);
        EXPANDED.put("cat:" + category, open);
    }

    private static boolean hasVisibleContent(Node n) {
        if (n instanceof Leaf lf) return lf.f.visible.get();
        if (n instanceof Group g) {
            if (g.get != null) return true;
            for (Node c : g.children) if (hasVisibleContent(c)) return true;
        }
        return false;
    }

    private boolean tabHasContent(Tab t) {
        if (t == Tab.ABOUT) return true;
        for (Node n : roots) if (n.tab == t && hasVisibleContent(n)) return true;
        return false;
    }

    private void layoutTabRows() {
        tabRows.clear();
        if (!tabHasContent(currentTab)) {
            currentTab = Tab.ABOUT;
            scroll = 0;
        }
        int y = 0;
        String lastCategory = null;
        for (Tab t : Tab.values()) {
            if (!tabHasContent(t)) continue;
            if (t.category != null && !t.category.equals(lastCategory)) {
                tabRows.add(new TabRow(null, true, t.category, y, TAB_HEADER_H));
                y += TAB_HEADER_H + TAB_GAP;
            }
            lastCategory = t.category;
            if (t.category != null) {
                float catAnim = catAnimOf(t.category);
                if (catAnim <= 0.002f) continue;
                int h   = Math.round(TAB_ROW_H * catAnim);
                int gap = Math.round(TAB_GAP * catAnim);
                tabRows.add(new TabRow(t, false, t.label, y, h));
                y += h + gap;
                continue;
            }
            tabRows.add(new TabRow(t, false, t.label, y, TAB_ROW_H));
            y += TAB_ROW_H + TAB_GAP;
        }
    }

    private int tabListVisibleH() { return PANEL_H - HEADER_H - 6 - 4 - BAR_H; }

    private int barTop() { return py() + PANEL_H - BAR_H; }

    private int[][] barButtonRects() {
        int x0 = px() + 6, x1 = px() + SIDEBAR_W - 7;
        int gap = 4, h = 18, y0 = barTop() + 5;
        int w = (x1 - x0 - gap * 2) / 3;
        return new int[][] {
            { x0, y0, x0 + w, y0 + h },
            { x0 + w + gap, y0, x0 + 2 * w + gap, y0 + h },
            { x1 - w, y0, x1, y0 + h }
        };
    }

    private void barAction(int index) {
        switch (index) {
            case 0 -> openHudEditor();
            case 1 -> Links.open(Links.DISCORD);
            case 2 -> Links.open(Links.GITHUB);
            default -> {}
        }
    }

    private static final Identifier[] BAR_ICONS = {
        Identifier.fromNamespaceAndPath("phantomaddons", "textures/gui/icon_hud.png"),
        Identifier.fromNamespaceAndPath("phantomaddons", "textures/gui/icon_discord.png"),
        Identifier.fromNamespaceAndPath("phantomaddons", "textures/gui/icon_github.png")
    };
    private static final int BAR_ICON_SIZE = 12;
    private String barHoverLabel;

    private void renderSidebarBar(GuiGraphicsExtractor ctx, int px, int py, int mx, int my) {
        int top = barTop();
        roundedFill(ctx, px, top, px + SIDEBAR_W, py + PANEL_H, C_HEADER, PANEL_RADIUS, false, false, true, false);
        hairline(ctx, px, top, px + SIDEBAR_W - 1, top + 1, C_BORDER);
        hairline(ctx, px + SIDEBAR_W - 1, top, px + SIDEBAR_W, py + PANEL_H, C_BORDER);
        barHoverLabel = null;
        int[][] rects = barButtonRects();
        for (int i = 0; i < rects.length; i++) {
            int[] r = rects[i];
            boolean hov = mx >= r[0] && mx < r[2] && my >= r[1] && my < r[3];
            raisedFill(ctx, r[0], r[1], r[2], r[3], hov ? C_FIELD_HOVER : C_FIELD_BG, CONTROL_RADIUS);
            int ix = (r[0] + r[2] - BAR_ICON_SIZE) / 2, iy = (r[1] + r[3] - BAR_ICON_SIZE) / 2;
            ctx.blit(BAR_ICONS[i], ix, iy, ix + BAR_ICON_SIZE, iy + BAR_ICON_SIZE, 0f, 1f, 0f, 1f);
            if (hov) barHoverLabel = BAR_LABELS[i];
        }
    }

    private void renderTabs(GuiGraphicsExtractor ctx, int px, int py, int mx, int my) {
        if (mgr != null) { renderManagerTabs(ctx, px, py, mx, my); return; }
        layoutTabRows();
        int startY = py + HEADER_H + 6;

        int totalH = tabRows.isEmpty() ? 0 : tabRows.get(tabRows.size() - 1).y() + tabRows.get(tabRows.size() - 1).h();
        int maxScroll = Math.max(0, totalH - tabListVisibleH());
        tabScroll = Mth.clamp(tabScroll, 0, maxScroll);

        ctx.enableScissor(px, startY, px + SIDEBAR_W, barTop());
        for (int i = 0; i < tabRows.size(); i++) {
            TabRow r = tabRows.get(i);
            int ty = startY + r.y() - tabScroll;
            if (ty + r.h() < startY || ty > barTop()) continue;

            float p = swapP(i);
            var pose = ctx.pose();
            pose.pushMatrix();
            pose.translate(swapDx(p, true), 0f);
            float prevFade = GuiFade.push(smooth(p));
            try {
                renderTabRow(ctx, r, px, ty, startY, p >= 1f, mx, my);
            } finally {
                GuiFade.pop(prevFade);
                pose.popMatrix();
            }
        }
        ctx.disableScissor();

        drawSidebarScrollbar(ctx, px, startY, totalH, maxScroll);
    }

    private void drawSidebarScrollbar(GuiGraphicsExtractor ctx, int px, int startY, int totalH, int maxScroll) {
        if (maxScroll <= 0) return;
        int barX = px + SIDEBAR_W - 3;
        int barH = Math.max(16, (int) ((float) tabListVisibleH() / totalH * (barTop() - startY)));
        int barY = startY + (int) ((float) tabScroll / maxScroll * (barTop() - startY - barH));
        ctx.fill(barX, startY, barX + 2, barTop(), overlay(0x22));
        ctx.fill(barX, barY, barX + 2, barY + barH, overlay(0x88));
    }

    private void renderManagerTabs(GuiGraphicsExtractor ctx, int px, int py, int mx, int my) {
        int startY = py + HEADER_H + 6;
        int totalH = mgr.sideTotalH();
        int maxScroll = Math.max(0, totalH - tabListVisibleH());
        tabScroll = Mth.clamp(tabScroll, 0, maxScroll);
        mgr.renderSidebar(ctx, this, px, SIDEBAR_W, startY, barTop(), tabScroll, mx, my);
        drawSidebarScrollbar(ctx, px, startY, totalH, maxScroll);
    }

    private void renderTabRow(GuiGraphicsExtractor ctx, TabRow r, int px, int ty, int startY, boolean landed, int mx, int my) {
        int tx = px;
        if (r.isHeader()) {
            boolean expanded = isCategoryExpanded(r.label());
            boolean headerHover = landed && mx >= tx && mx <= tx + SIDEBAR_W - 1 && my >= ty && my <= ty + r.h()
                    && my >= startY && my <= barTop();
            String arrow = expanded ? "▼" : "▶";
            drawText(ctx, font, Component.literal(arrow),
                    tx + 10, ty + (r.h() - font.lineHeight) / 2 + 1, headerHover ? C_TEXT : C_TEXT_DIM);
            drawText(ctx, font, Component.literal(r.label()),
                    tx + 20, ty + (r.h() - font.lineHeight) / 2 + 1, headerHover ? C_TEXT : C_TEXT_DIM);
            return;
        }

        boolean active = r.tab() == currentTab && query.isEmpty();
        boolean hover  = landed && !active && mx >= tx && mx <= tx + SIDEBAR_W - 1 && my >= ty && my <= ty + r.h()
                && my >= startY && my <= barTop();
        if (active) {
            ctx.fill(tx, ty, tx + SIDEBAR_W - 1, ty + r.h(), C_TAB_ACTIVE);
            ctx.fill(tx, ty, tx + 2, ty + r.h(), C_ACCENT);
        } else if (hover) {
            ctx.fill(tx, ty, tx + SIDEBAR_W - 1, ty + r.h(), C_TAB_HOVER);
        }
        drawText(ctx, font, Component.literal(r.label()),
                tx + 14, ty + (r.h() - font.lineHeight) / 2 + 1,
                active ? C_ACCENT : hover ? C_TEXT : C_TEXT_DIM);
        if (r.tab() == Tab.ABOUT && PingWarning.active())
            drawWarningMark(ctx, font, tx + 14 + font.width(r.label()) + 4, ty + (r.h() - ROW_H) / 2);
    }

    private void renderContent(GuiGraphicsExtractor ctx, int mx, int my) {
        int cx = cx(), cy = cy(), cw = cw(), ch = ch();

        if (mgr != null) { renderManagerContent(ctx, cx, cy, cw, ch, mx, my); return; }

        if (outgoingRows != null && tabOutT < 1f) {
            renderOutgoingRows(ctx, cx, cy, cw, ch);
            sbMaxScroll = 0;
            return;
        }

        List<RenderRow> rows = layoutRows();

        if (rows.isEmpty()) {
            drawCenteredText(ctx, font,
                    Component.literal(query.isEmpty() ? "No features" : "No results"),
                    cx + cw / 2, cy + ch / 2, C_TEXT_DIM);
            sbMaxScroll = 0;
            return;
        }

        int totalH = 0;
        for (RenderRow r : rows) totalH = Math.max(totalH, (r.y + scroll) + r.h);
        int tp = topPad(currentTab);
        totalH -= (cy + tp);
        int maxScroll = Math.max(0, totalH - ch + tp + PAD);
        int clamped = Mth.clamp(scroll, 0, maxScroll);
        if (clamped != scroll) {
            int shift = scroll - clamped;
            for (RenderRow r : rows) r.y += shift;
            scroll = clamped;
        }

        boolean flyingIn = tabInT < 1f;

        ctx.enableScissor(cx, cy, cx + cw, cy + ch);

        for (int i = 0; i < rows.size(); i++) {
            RenderRow r = rows.get(i);
            if (swap != Swap.NONE) break; // the dropdown guides would stay put while their rows fly
            if (!(r.node instanceof Group g)) continue;
            if (animOf(g) <= 0.002f) continue;
            int blockBot = r.y + r.h;
            for (int j = i + 1; j < rows.size(); j++) {
                if (rows.get(j).depth <= r.depth) break;
                blockBot = rows.get(j).y + rows.get(j).h;
            }
            int guideTop = r.y + r.h;
            if (blockBot > guideTop) hairline(ctx, r.x + 5, guideTop, r.x + 6, blockBot, C_GROUP_BAR);
        }

        String hoverTooltip = null;
        String hoverWarning = null;

        int topRows = -1;
        for (int i = 0; i < rows.size(); i++) {
            RenderRow r = rows.get(i);
            if (r.depth == 0 && r.contentH > 0) topRows++;
            if (r.h <= 0) continue;
            int top = Math.max(cy, r.y);
            int bot = Math.min(cy + ch, r.y + r.h);
            if (bot <= top) continue;

            ctx.enableScissor(cx, top, cx + cw, bot);

            float rowOffsetX = 0f, rowAlpha = 1f;
            boolean landed = true;
            if (flyingIn) {
                int   stagger = Math.min(Math.max(topRows, 0), TAB_IN_MAX_STAGGER_ROWS);
                float rowT    = Mth.clamp((tabInElapsed - stagger * TAB_IN_STAGGER) * TAB_IN_SPEED, 0f, 1f);
                float rowEase = easeOut(rowT);
                rowOffsetX = (1f - rowEase) * -TAB_IN_DIST;
                rowAlpha   = smooth(rowT);
                landed     = rowT >= 1f;
            }
            if (swap != Swap.NONE) {
                float swapPresence = swapP(Math.max(topRows, 0));
                rowOffsetX += swapDx(swapPresence, false);
                rowAlpha   *= smooth(swapPresence);
                landed     &= swapPresence >= 1f;
            }

            int rx = r.x;
            int rw = r.w;

            boolean rowHovered = landed && mx >= rx && mx < cx + cw - PAD && my >= top && my < bot;

            var pose = ctx.pose();
            pose.pushMatrix();
            pose.translate(rowOffsetX, 0f);
            float prevFade = GuiFade.push(rowAlpha);
            boolean rowClipped = true;
            try {
            if (r.node instanceof Group g) {
                renderGroupHeader(ctx, g, rx, r.y, rw, mx, my);
                if (rowHovered && g.tooltip != null) hoverTooltip = g.tooltip;
                if (rowHovered && g.warning()) hoverWarning = g.warnText;
            } else if (r.node instanceof Heading hd) {
                renderHeading(ctx, hd, rx, r.y, rw);
            } else if (r.node instanceof Leaf lf) {
                if (rowHovered) ctx.fill(rx, r.y, rx + rw, r.y + r.contentH, overlay(0x08));
                lf.f.render(ctx, this, rx, r.y, rw, mx, my);
                if (rowHovered && lf.f.tooltip != null) hoverTooltip = lf.f.tooltip;
                if (rowHovered && lf.f.warning()) hoverWarning = lf.f.warnText;
            }
            ctx.disableScissor();
            rowClipped = false;
            drawRowLine(ctx, r, rx, rw);
            } finally {
                GuiFade.pop(prevFade);
                pose.popMatrix();
                if (rowClipped) ctx.disableScissor();
            }
        }
        ctx.disableScissor();

        if ((hoverTooltip != null || hoverWarning != null) && openPicker() == null) {
            pendingTip = hoverTooltip; pendingWarn = hoverWarning; pendingTipX = mx; pendingTipY = my;
        }

        drawContentScrollbar(ctx, cx, cy, cw, ch, maxScroll, totalH, mx, my);
    }

    private void drawContentScrollbar(GuiGraphicsExtractor ctx, int cx, int cy, int cw, int ch,
                                      int maxScroll, int totalH, int mx, int my) {
        sbMaxScroll = maxScroll;
        if (maxScroll > 0) {
            int sbX = cx + cw - 5;
            sbTrackTop = cy + PAD;
            sbTrackH   = ch - PAD * 2;
            sbThumbH   = Math.max(18, (int)((long) sbTrackH * sbTrackH / (totalH + PAD * 2)));
            sbThumbY   = sbTrackTop + (int)((float) scroll / maxScroll * (sbTrackH - sbThumbH));
            boolean hov = mx >= sbX - 1 && mx <= sbX + 4 && my >= sbTrackTop && my <= sbTrackTop + sbTrackH;
            ctx.fill(sbX, sbTrackTop, sbX + 3, sbTrackTop + sbTrackH, overlay(0x1A));
            ctx.fill(sbX, sbThumbY, sbX + 3, sbThumbY + sbThumbH,
                    (draggingScroll || hov) ? 0xCCFFAA00 : 0x77AABBDD);
        }
    }

    private void renderManagerContent(GuiGraphicsExtractor ctx, int cx, int cy, int cw, int ch, int mx, int my) {
        int totalH = mgr.contentHeight(query);
        int maxScroll = Math.max(0, totalH - ch + PAD);
        scroll = Mth.clamp(scroll, 0, maxScroll);
        mgr.renderContent(ctx, this, cx, cy, cw, ch, scroll, query, mx, my);
        drawContentScrollbar(ctx, cx, cy, cw, ch, maxScroll, totalH, mx, my);
    }

    private void renderOutgoingRows(GuiGraphicsExtractor ctx, int cx, int cy, int cw, int ch) {
        // the old tab drifts right as it fades out, speeding up as it goes
        float offsetX = tabOutT * tabOutT * TAB_OUT_DIST;
        var pose = ctx.pose();
        float prevFade = GuiFade.push(1f - smooth(tabOutT));
        try {
            ctx.enableScissor(cx, cy, cx + cw, cy + ch);
            for (RenderRow r : outgoingRows) {
                if (r.h <= 0) continue;
                int top = Math.max(cy, r.y);
                int bot = Math.min(cy + ch, r.y + r.h);
                if (bot <= top) continue;

                ctx.enableScissor(cx, top, cx + cw, bot);
                pose.pushMatrix();
                pose.translate(offsetX, 0f);
                if (r.node instanceof Group g) {
                    renderGroupHeader(ctx, g, r.x, r.y, r.w, -1, -1);
                } else if (r.node instanceof Heading hd) {
                    renderHeading(ctx, hd, r.x, r.y, r.w);
                } else if (r.node instanceof Leaf lf) {
                    lf.f.render(ctx, this, r.x, r.y, r.w, -1, -1);
                }
                ctx.disableScissor();
                drawRowLine(ctx, r, r.x, r.w);
                pose.popMatrix();
            }
            ctx.disableScissor();
        } finally {
            GuiFade.pop(prevFade);
        }
    }

    private static final int TOOLTIP_MAX_W = 200;

    private String pendingTip, pendingWarn;
    private int    pendingTipX, pendingTipY;

    private void drawTooltip(GuiGraphicsExtractor ctx, String text, int mx, int my) {
        drawTooltip(ctx, text, null, mx, my, px(), py(), px() + PANEL_W, py() + PANEL_H);
    }

    private void drawTooltip(GuiGraphicsExtractor ctx, String text, String warning, int mx, int my,
                             int areaX0, int areaY0, int areaX1, int areaY1) {
        List<String> lines = text != null ? wrapTooltip(text, TOOLTIP_MAX_W) : List.of();
        List<String> warn = warning != null ? wrapWords(warning, TOOLTIP_MAX_W) : List.of();
        int lineH = font.lineHeight + 2;
        int gap = !lines.isEmpty() && !warn.isEmpty() ? 3 : 0;
        int tw = 0;
        for (String l : lines) tw = Math.max(tw, font.width(l));
        for (String l : warn) tw = Math.max(tw, font.width(l));

        int padX = 5, padY = 4;
        int textH = (lines.size() + warn.size() - 1) * lineH + gap + 7;
        int boxW = tw + 2 * padX;
        int boxH = textH + 2 * padY;
        int bx = mx < (areaX0 + areaX1) / 2 ? mx + 12 : mx - boxW - 12;
        bx = Math.max(areaX0 + 4, Math.min(bx, areaX1 - boxW - 4));
        int minY = areaY0 + 3, maxY = areaY1 - boxH - 3;
        int by = my - boxH - 3;
        if (by < minY) by = my + 16; // no room above the mouse: go below it
        by = Math.max(minY, Math.min(by, maxY));

        roundedFill(ctx, bx, by, bx + boxW, by + boxH, darkMode ? 0xEC0A0A0E : 0xF0FFFBEF, 4);

        int ly = by + padY - 1;
        for (String l : lines) {
            drawText(ctx, font, Component.literal(l), bx + padX, ly, C_TEXT, false);
            ly += lineH;
        }
        ly += gap;
        for (String l : warn) {
            drawText(ctx, font, Component.literal(l), bx + padX, ly, WARNING_RED, false);
            ly += lineH;
        }
    }

    private String       wrappedTooltipText;
    private List<String> wrappedTooltipLines;

    private List<String> wrapTooltip(String text, int maxWidth) {
        if (!text.equals(wrappedTooltipText)) {
            wrappedTooltipLines = wrapWords(text, maxWidth);
            wrappedTooltipText  = text;
        }
        return wrappedTooltipLines;
    }

    private List<String> wrapWords(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : text.split(" ")) {
            String test = cur.isEmpty() ? word : cur + " " + word;
            if (font.width(test) > maxWidth && !cur.isEmpty()) {
                lines.add(cur.toString());
                cur = new StringBuilder(word);
            } else {
                cur = new StringBuilder(test);
            }
        }
        if (!cur.isEmpty()) lines.add(cur.toString());
        return lines;
    }

    private void renderGroupHeader(GuiGraphicsExtractor ctx, Group g,
                                   int x, int y, int w, int mx, int my) {
        boolean hov = mx >= x && mx <= x + w && my >= y && my <= y + ROW_H;
        boolean toggled = g.get != null && g.set != null;
        boolean open = g.expandable() && isExpanded(g);

        if (hov) ctx.fill(x, y, x + w, y + ROW_H, overlay(0x08));

        drawText(ctx, font, g.nameLabel,
                x + 8, y + (ROW_H - font.lineHeight) / 2 + 1,
                open ? C_ACCENT : C_TEXT);
        if (g.warning()) drawWarningMark(ctx, font, x + 8 + font.width(g.nameLabel) + 4, y);

        int arrowX = toggled ? x + w - 34 - 8 - 16 : x + w - 18;
        if (g.expandable()) drawChevron(ctx, arrowX, y + ROW_H / 2, animOf(g), open || hov ? C_ACCENT : C_TEXT_DIM);

        if (toggled) {
            Float knobAnim = GROUP_TOGGLE_ANIM.get(g.key);
            drawSwitch(ctx, x, y, w, knobAnim != null ? knobAnim : g.get.get() ? 1f : 0f);
        }
    }

    private void renderHeading(GuiGraphicsExtractor ctx, Heading h, int x, int y, int w) {
        drawText(ctx, font, h.label, x + 8, y + HEADING_H - font.lineHeight - 4, C_ACCENT);
    }

    private void drawRowLine(GuiGraphicsExtractor ctx, RenderRow r, int x, int w) {
        int bottom = r.y + Math.min(r.h, r.contentH);
        hairline(ctx, x, bottom - 1, x + w, bottom, overlay(r.node instanceof Heading ? 0x2A : 0x12));
    }

    private static void drawChevron(GuiGraphicsExtractor ctx, int x, int cy, float open, int color) {
        // The arrow is a stack of 1-unit rows; smoothing would soften each row's edges and leave bars between them.
        boolean prevSmooth = GuiSmooth.pause();
        try {
            if (open > 0.5f) {
                for (int i = 0; i < 4; i++) ctx.fill(x + i, cy - 2 + i, x + 7 - i, cy - 1 + i, color);
            } else {
                for (int i = 0; i < 4; i++) ctx.fill(x + 2 + i, cy - 3 + i, x + 3 + i, cy + 4 - i, color);
            }
        } finally {
            GuiSmooth.end(prevSmooth);
        }
    }

    private boolean textInputOn;

    private void updateTextInput() {
        boolean want = capturingFeature(false) != null;
        if (want == textInputOn) return;
        textInputOn = want;
        com.phantomaddons.utils.TextInputCompat.set(this, want);
    }

    @Override public void removed() {
        TweakRow.stopPreviews();
        if (textInputOn) com.phantomaddons.utils.TextInputCompat.set(this, false);
        textInputOn = false;
        PhantomConfig.save();
    }
    @Override public boolean isPauseScreen() { return false; }
}
