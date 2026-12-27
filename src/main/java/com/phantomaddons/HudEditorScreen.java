package com.phantomaddons;

import com.mojang.blaze3d.platform.InputConstants;
import com.phantomaddons.features.abilities.AbilitySettings;
import com.phantomaddons.features.abilities.Island;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public class HudEditorScreen extends Screen {

    private static final int PROFIT = 18;   // the slayer profit tracker, shared by every slayer
    private static final int BASE_N = PROFIT + 1;

    private static final String[] LABELS = {
        "Mount Timer", "Kuudra Direction", "Split Timer", "Crate Pickup Progress",
        "Build Progress", "Notifications", "Crate Priority", "Kuudra HP",
        "Profit Tracker", "Chest Value", "Backbone Progress Bar", "Chest Tracker",
        "Stun Reminder", "Tentacle Warning", "Tentacle Reach Warning",
        "Slayer Warnings", "Demon Spawn Timer", "Blaze Daggers"
    };
    private List<String> abilityIds = List.of();
    private int n = BASE_N;
    private float[] px = new float[BASE_N];
    private float[] py = new float[BASE_N];
    private float[] ps = new float[BASE_N];

    private int    draggingIdx = -1;
    private double dragStartMX, dragStartMY;
    private float  dragStartPx, dragStartPy;

    private static final int TAB_W = 52, TAB_H = 14;
    private static boolean kuudraPage = true;   // kept while the game runs, so the editor reopens where it was

    private final Screen parent;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("HUD Layout Editor"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        var ab = PhantomConfig.abilities();
        if (!ab.enabled) abilityIds = List.of();
        else {
            var ids = new ArrayList<String>();
            for (int g : ab.activeGroups()) ids.add(LIST_PREFIX + g);
            ids.addAll(ab.individualAbilities());
            if (ids.isEmpty()) ids.add(LIST_PREFIX + 1);
            abilityIds = ids;
        }
        n = BASE_N + abilityIds.size();
        px = new float[n];
        py = new float[n];
        ps = new float[n];
        for (int k = 0; k < abilityIds.size(); k++) {
            int i = BASE_N + k;
            String id = abilityIds.get(k);
            float[] p = isList(id) ? ab.listPos(listGroup(id)) : ab.iconPos(id, k);
            px[i] = p[0]; py[i] = p[1]; ps[i] = p[2];
        }

        px[0] = PhantomConfig.getMountTimerHudX();
        py[0] = PhantomConfig.getMountTimerHudY();
        ps[0] = PhantomConfig.getMountTimerHudScale();

        px[1] = PhantomConfig.getDirectionHudX();
        py[1] = PhantomConfig.getDirectionHudY();
        ps[1] = PhantomConfig.getDirectionHudScale();

        px[2] = PhantomConfig.getSplitHudX();
        py[2] = PhantomConfig.getSplitHudY();
        ps[2] = PhantomConfig.getSplitHudScale();

        px[3] = PhantomConfig.getPearlTitleHudX();
        py[3] = PhantomConfig.getPearlTitleHudY();
        ps[3] = PhantomConfig.getPearlTitleHudScale();

        px[4] = PhantomConfig.getBuildProgressHudX();
        py[4] = PhantomConfig.getBuildProgressHudY();
        ps[4] = PhantomConfig.getBuildProgressHudScale();

        px[5] = PhantomConfig.getNotificationHudX();
        py[5] = PhantomConfig.getNotificationHudY();
        ps[5] = PhantomConfig.getNotificationHudScale();

        px[6] = PhantomConfig.getCratePriorityHudX();
        py[6] = PhantomConfig.getCratePriorityHudY();
        ps[6] = PhantomConfig.getCratePriorityHudScale();

        px[7] = PhantomConfig.getKuudraHpHudX();
        py[7] = PhantomConfig.getKuudraHpHudY();
        ps[7] = PhantomConfig.getKuudraHpHudScale();

        px[8] = PhantomConfig.getProfitHudX();
        py[8] = PhantomConfig.getProfitHudY();
        ps[8] = PhantomConfig.getProfitHudScale();

        px[9] = PhantomConfig.getChestValueHudX();
        py[9] = PhantomConfig.getChestValueHudY();
        ps[9] = PhantomConfig.getChestValueHudScale();

        px[10] = PhantomConfig.getBackboneProgressBarHudX();
        py[10] = PhantomConfig.getBackboneProgressBarHudY();
        ps[10] = PhantomConfig.getBackboneProgressBarHudScale();

        px[11] = PhantomConfig.getChestTrackerHudX();
        py[11] = PhantomConfig.getChestTrackerHudY();
        ps[11] = PhantomConfig.getChestTrackerHudScale();

        px[12] = PhantomConfig.getStunReminderHudX();
        py[12] = PhantomConfig.getStunReminderHudY();
        ps[12] = PhantomConfig.getStunReminderHudScale();

        px[13] = PhantomConfig.getTentacleWarnHudX();
        py[13] = PhantomConfig.getTentacleWarnHudY();
        ps[13] = PhantomConfig.getTentacleWarnHudScale();

        px[14] = PhantomConfig.getTentacleReachWarnHudX();
        py[14] = PhantomConfig.getTentacleReachWarnHudY();
        ps[14] = PhantomConfig.getTentacleReachWarnHudScale();

        px[15] = PhantomConfig.getSlayerAlertHudX();
        py[15] = PhantomConfig.getSlayerAlertHudY();
        ps[15] = PhantomConfig.getSlayerAlertHudScale();

        px[16] = PhantomConfig.getSlayerDemonHudX();
        py[16] = PhantomConfig.getSlayerDemonHudY();
        ps[16] = PhantomConfig.getSlayerDemonHudScale();

        px[17] = PhantomConfig.getSlayerDaggerHudX();
        py[17] = PhantomConfig.getSlayerDaggerHudY();
        ps[17] = PhantomConfig.getSlayerDaggerHudScale();

        px[PROFIT] = PhantomConfig.getSlayerProfitHudX();
        py[PROFIT] = PhantomConfig.getSlayerProfitHudY();
        ps[PROFIT] = PhantomConfig.getSlayerProfitHudScale();

        shown = new boolean[n];
        for (int i = 0; i < n; i++) shown[i] = i >= BASE_N || isFeatureEnabled(i);
    }

    private boolean[] shown = new boolean[BASE_N];

    private static boolean isFeatureEnabled(int i) {
        if (i == PROFIT) return PhantomConfig.isSlayerProfitTracker();
        return switch (i) {
            case 0  -> PhantomConfig.isEatenTimerEnabled();
            case 1  -> PhantomConfig.isKuudraDirectionEnabled();
            case 2  -> PhantomConfig.isSplitTimerEnabled();
            case 3  -> true; // crate pickup progress: smooth crate pickup, or the restyled pickup title when that is off
            case 4  -> PhantomConfig.isBuildProgressHudEnabled();
            case 5  -> true; // notifications come from several features
            case 6  -> PhantomConfig.isCratePriorityEnabled();
            case 7  -> PhantomConfig.isKuudraHpHudEnabled();
            case 8  -> PhantomConfig.isProfitTrackerEnabled();
            case 9  -> PhantomConfig.isProfitTrackerEnabled() && PhantomConfig.isChestValueGuiEnabled();
            case 10 -> PhantomConfig.isBackboneProgressBarEnabled();
            case 11 -> PhantomConfig.isChestTrackerVisible();
            case 12 -> PhantomConfig.isStunReminderEnabled();
            case 13 -> PhantomConfig.isTentacleGrabWarningEnabled() && PhantomConfig.isTentacleGrabHudEnabled();
            case 14 -> PhantomConfig.isTentacleReachEnabled() && PhantomConfig.isTentacleReachWarning();
            case 15 -> anySlayerWarning();
            case 16 -> PhantomConfig.isSlayerDemonTimerEnabled() && PhantomConfig.isSlayerDemonTimerHud();
            case 17 -> PhantomConfig.isSlayerDaggerHud();
            default -> true;
        };
    }

    private boolean visible(int i) { return shown[i] && onPage(i, kuudraPage); }

    private boolean onPage(int i, boolean kuudra) {
        if (i >= BASE_N) return abilityOnPage(abilityIds.get(i - BASE_N), kuudra);
        if (i >= 15) return !kuudra;   // the slayer elements
        return kuudra;
    }

    private static boolean abilityOnPage(String id, boolean kuudra) {
        var ab = PhantomConfig.abilities();
        String rule = isList(id) ? AbilitySettings.ruleKey(listGroup(id), "") : id;
        if (kuudra) return ab.worksOn(rule, Island.KUUDRA.name());
        for (Island island : Island.selectable()) {
            if (island != Island.KUUDRA && ab.worksOn(rule, island.name())) return true;
        }
        return false;
    }

    private static boolean anySlayerWarning() {
        return PhantomConfig.isSlayerSpawnAlert() || PhantomConfig.isSlayerMinibossAlert()
                || PhantomConfig.isSlayerCocoonAlert() || PhantomConfig.isSlayerPbAlert()
                || PhantomConfig.isSlayerGlyphNotifyEnabled() || PhantomConfig.isSlayerStakeHudEnabled()
                || PhantomConfig.isSlayerPoisonWarningEnabled() || PhantomConfig.isSlayerFirePillar();
    }

    @Override
    public void onClose() {
        PhantomConfig.setMountTimerHudX(px[0]);
        PhantomConfig.setMountTimerHudY(py[0]);
        PhantomConfig.setMountTimerHudScale(ps[0]);

        PhantomConfig.setDirectionHudX(px[1]);
        PhantomConfig.setDirectionHudY(py[1]);
        PhantomConfig.setDirectionHudScale(ps[1]);

        PhantomConfig.setSplitHudX(px[2]);
        PhantomConfig.setSplitHudY(py[2]);
        PhantomConfig.setSplitHudScale(ps[2]);

        PhantomConfig.setPearlTitleHudX(px[3]);
        PhantomConfig.setPearlTitleHudY(py[3]);
        PhantomConfig.setPearlTitleHudScale(ps[3]);

        PhantomConfig.setBuildProgressHudX(px[4]);
        PhantomConfig.setBuildProgressHudY(py[4]);
        PhantomConfig.setBuildProgressHudScale(ps[4]);

        PhantomConfig.setNotificationHudX(px[5]);
        PhantomConfig.setNotificationHudY(py[5]);
        PhantomConfig.setNotificationHudScale(ps[5]);

        PhantomConfig.setCratePriorityHudX(px[6]);
        PhantomConfig.setCratePriorityHudY(py[6]);
        PhantomConfig.setCratePriorityHudScale(ps[6]);

        PhantomConfig.setKuudraHpHudX(px[7]);
        PhantomConfig.setKuudraHpHudY(py[7]);
        PhantomConfig.setKuudraHpHudScale(ps[7]);

        PhantomConfig.setProfitHudX(px[8]);
        PhantomConfig.setProfitHudY(py[8]);
        PhantomConfig.setProfitHudScale(ps[8]);

        PhantomConfig.setChestValueHudX(px[9]);
        PhantomConfig.setChestValueHudY(py[9]);
        PhantomConfig.setChestValueHudScale(ps[9]);

        PhantomConfig.setBackboneProgressBarHudX(px[10]);
        PhantomConfig.setBackboneProgressBarHudY(py[10]);
        PhantomConfig.setBackboneProgressBarHudScale(ps[10]);

        PhantomConfig.setChestTrackerHudX(px[11]);
        PhantomConfig.setChestTrackerHudY(py[11]);
        PhantomConfig.setChestTrackerHudScale(ps[11]);

        PhantomConfig.setStunReminderHudX(px[12]);
        PhantomConfig.setStunReminderHudY(py[12]);
        PhantomConfig.setStunReminderHudScale(ps[12]);

        PhantomConfig.setTentacleWarnHudX(px[13]);
        PhantomConfig.setTentacleWarnHudY(py[13]);
        PhantomConfig.setTentacleWarnHudScale(ps[13]);

        PhantomConfig.setTentacleReachWarnHudX(px[14]);
        PhantomConfig.setTentacleReachWarnHudY(py[14]);
        PhantomConfig.setTentacleReachWarnHudScale(ps[14]);

        PhantomConfig.setSlayerAlertHudX(px[15]);
        PhantomConfig.setSlayerAlertHudY(py[15]);
        PhantomConfig.setSlayerAlertHudScale(ps[15]);
        PhantomConfig.setSlayerDemonHudX(px[16]);
        PhantomConfig.setSlayerDemonHudY(py[16]);
        PhantomConfig.setSlayerDemonHudScale(ps[16]);
        PhantomConfig.setSlayerDaggerHudX(px[17]);
        PhantomConfig.setSlayerDaggerHudY(py[17]);
        PhantomConfig.setSlayerDaggerHudScale(ps[17]);

        PhantomConfig.setSlayerProfitHud(px[PROFIT], py[PROFIT], ps[PROFIT]);

        var ab = PhantomConfig.abilities();
        for (int k = 0; k < abilityIds.size(); k++) {
            int i = BASE_N + k;
            String id = abilityIds.get(k);
            if (isList(id)) ab.setListPos(listGroup(id), px[i], py[i], ps[i]);
            else ab.setIconPos(id, px[i], py[i], ps[i]);
        }
        ab.sanitize();

        PhantomConfig.save();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        ctx.fill(0, 0, width, height, 0xA8000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        extractBackground(ctx, mx, my, delta);

        ctx.text(font, Component.literal("§bHUD Layout Editor"), 8, 8, 0xFFFFFFFF);
        ctx.text(font, Component.literal("§7Drag to reposition  •  Scroll to resize  •  ESC to save & exit"), 8, 18, 0xFFAAAAAA);

        int hoveredIdx = draggingIdx >= 0 ? -1 : elementAt(mx, my);
        for (int i = 0; i < n; i++) {
            if (!visible(i)) continue;
            int[] b = box(i);
            int bx = b[0], by = b[1], bw = b[2], bh = b[3];
            boolean active = i == draggingIdx || i == hoveredIdx;

            int bg     = i == draggingIdx ? 0x900055FF : (i == hoveredIdx ? 0x600055FF : 0x40003388);
            int border = active ? 0xFF00BBFF : 0xFF003E99;

            ctx.fill(bx, by, bx + bw, by + bh, bg);
            ctx.fill(bx - 1,  by - 1,  bx + bw + 1, by,          border);
            ctx.fill(bx - 1,  by + bh, bx + bw + 1, by + bh + 1, border);
            ctx.fill(bx - 1,  by,      bx,          by + bh,     border);
            ctx.fill(bx + bw, by,      bx + bw + 1, by + bh,     border);

            renderPreview(ctx, i);
        }

        int labelIdx = draggingIdx >= 0 ? draggingIdx : hoveredIdx;
        if (labelIdx >= 0) {
            int i  = labelIdx;
            int[] b = box(i);
            String label = labelOf(i) + String.format("  §7%.1f×", ps[i]);
            int tw = font.width(label);
            int tx = b[0] + (b[2] - tw) / 2;
            int ty = b[1] - font.lineHeight - 6;
            if (ty < 4) ty = b[1] + b[3] + 6;

            ctx.fill(tx - 3, ty - 2, tx + tw + 3, ty + font.lineHeight + 2, 0xFF111111);
            ctx.fill(tx - 3, ty + font.lineHeight + 2, tx + tw + 3, ty + font.lineHeight + 3, 0xFF00AAFF);
            ctx.text(font, Component.literal(label), tx, ty, 0xFFFFFFFF);
        }

        if (labelIdx >= 0) {
            float cx = (px[labelIdx] - 0.5f) * width;
            float cy = (py[labelIdx] - 0.5f) * height;
            String coordStr = String.format("x: %+.0f  y: %+.0f", cx, cy);
            int cw = font.width(coordStr);
            int cx2 = (width - cw) / 2;
            int cy2 = height - 36;
            ctx.fill(cx2 - 4, cy2 - 2, cx2 + cw + 4, cy2 + font.lineHeight + 2, 0xCC111111);
            ctx.text(font, Component.literal("§e" + coordStr), cx2, cy2, 0xFFFFFFFF);
        }

        int rx = width - 82, ry = height - 22;
        boolean rHov = mx >= rx && mx <= rx + 72 && my >= ry && my <= ry + 14;
        ctx.fill(rx, ry, rx + 72, ry + 14, rHov ? 0xC0444444 : 0x80333333);
        ctx.fill(rx, ry, rx + 72, ry + 1, 0xFF666666);
        ctx.text(font, Component.literal("Reset Page"), rx + (72 - font.width("Reset Page")) / 2, ry + 3, 0xFFDDDDDD);

        drawTab(ctx, mx, my, 0, "Kuudra", kuudraPage);
        drawTab(ctx, mx, my, 1, "Other", !kuudraPage);

        super.extractRenderState(ctx, mx, my, delta);
    }

    private int tabX(int tab) { return 8 + tab * (TAB_W + 2); }

    private boolean overTab(int tab, double mx, double my) {
        return mx >= tabX(tab) && mx <= tabX(tab) + TAB_W && my >= height - 22 && my <= height - 22 + TAB_H;
    }

    private void drawTab(GuiGraphicsExtractor ctx, int mx, int my, int tab, String name, boolean open) {
        int x = tabX(tab), y = height - 22;
        ctx.fill(x, y, x + TAB_W, y + TAB_H, open ? 0xE0003E99 : overTab(tab, mx, my) ? 0xC0444444 : 0x80333333);
        ctx.fill(x, y, x + TAB_W, y + 1, open ? 0xFF00BBFF : 0xFF666666);
        ctx.text(font, Component.literal(name), x + (TAB_W - font.width(name)) / 2, y + 3, open ? 0xFFFFFFFF : 0xFFAAAAAA);
    }

    // ── Previews ──────────────────────────────────────────────────────────────

    private record Line(int x, int y, String text, int color) {
        Line(int x, int y, String text) { this(x, y, text, 0xFFFFFFFF); }
    }

    private record Element(boolean centered, boolean intAnchor, float baseScale, List<Line> lines, boolean hpBar,
                           java.util.function.Consumer<GuiGraphicsExtractor> painter, int paintW, int paintH) {
        Element(boolean centered, boolean intAnchor, float baseScale, List<Line> lines, boolean hpBar) {
            this(centered, intAnchor, baseScale, lines, hpBar, null, 0, 0);
        }
    }

    private static final String LIST_PREFIX = "#list:";
    private static final int LIST_PREVIEW_LINES = 3;

    private static boolean isList(String id) { return id.startsWith(LIST_PREFIX); }
    private static int listGroup(String id) { return Integer.parseInt(id.substring(LIST_PREFIX.length())); }

    private String labelOf(int i) {
        if (i == PROFIT) return "Slayer Profit";
        if (i < BASE_N) return LABELS[i];
        String id = abilityIds.get(i - BASE_N);
        if (isList(id)) return abilityIds.size() > 1 ? "Ability Cooldowns: Group " + listGroup(id) : "Ability Cooldowns";
        var a = com.phantomaddons.features.abilities.AbilityData.byId(id);
        return "Ability: " + (a != null ? a.name : id);
    }

    private Element abilityElement(int i) {
        var s = PhantomConfig.abilities();
        String id = abilityIds.get(i - BASE_N);
        var rows = com.phantomaddons.features.abilities.AbilityHud.previewRows(s);
        if (isList(id)) {
            rows = com.phantomaddons.features.abilities.AbilityHud.previewRows(s, listGroup(id));
            if (rows.isEmpty()) rows = List.of(com.phantomaddons.features.abilities.AbilityHud.sampleRow());
            final var shown = rows.size() > LIST_PREVIEW_LINES ? rows.subList(0, LIST_PREVIEW_LINES) : rows;
            int[] size = com.phantomaddons.features.abilities.AbilityHud.listSize(font, s.style(listGroup(id)), shown);
            return new Element(false, true, 1.0f, List.of(), false,
                    ctx -> com.phantomaddons.features.abilities.AbilityHud.drawList(ctx, font, s.style(listGroup(id)), shown), size[0], size[1]);
        }
        var row = rows.stream().filter(r -> r.id().equals(id)).findFirst()
                .orElse(com.phantomaddons.features.abilities.AbilityHud.sampleRow());
        int w = com.phantomaddons.features.abilities.AbilityHud.rowWidth(font, s.style(0), row);
        int h = com.phantomaddons.features.abilities.AbilityHud.rowHeight(font, s.style(0), row);
        return new Element(false, true, 1.0f, List.of(), false,
                ctx -> com.phantomaddons.features.abilities.AbilityHud.draw(ctx, font, s.style(0), row, 0, 0), w, h);
    }

    private static final int HP_BAR_W = 160, HP_BAR_H = 8;

    private Element element(int i) {
        if (i >= BASE_N) return abilityElement(i);
        if (i == PROFIT) {
            var type = com.phantomaddons.features.slayers.SlayerType.ENDERMAN;   // the preview shows one of them
            return new Element(false, true, 1.0f, List.of(), false,
                    ctx -> com.phantomaddons.features.slayers.SlayerProfitHud.drawPreview(ctx, font, type),
                    com.phantomaddons.features.slayers.SlayerProfitHud.previewWidth(font, type),
                    com.phantomaddons.features.slayers.SlayerProfitHud.previewHeight(type));
        }
        int lh = font.lineHeight;
        return switch (i) {
            case 0  -> centered(3.0f, new Line(0, 0, "182"));
            case 1  -> centered(3.5f, new Line(0, 0, "RIGHT!"));
            case 2  -> leftAligned(stacked(0,
                    "§b§lKuudra Splits:",
                    "§bSupplies:§r 23.45s   §a[-1.2]§r",
                    "§bBuild:§r 45.67s   §c[+2.1]§r",
                    "§bEaten:§r 12.34s",
                    "§bStun:§r 5.67s",
                    "§bDPS:§r 8.90s",
                    "§bBoss:§r 34.56s",
                    "§bOverall:§r 2:10s",
                    "§bPredicted:§r 2:08s"));
            case 3  -> centered(4.0f, new Line(0, 0, "§6[||||||||||||||||||||] §e75%"));
            case 4  -> centered(1.0f, new Line(0, 0, "§e§lBuild Progress:"), new Line(0, lh + 2, "Progress: 67%"));
            case 5  -> centered(1.0f, new Line(0, -(lh + 2) / 2, "§eNOTIFICATION"));
            case 6  -> centered(1.0f, new Line(0, -lh / 2, "§eGo Square!"));
            case 7  -> kuudraHp();
            case 8  -> profitTracker();
            case 9  -> leftAligned(List.of(
                    new Line(0,          0, "§6§lChest Value §7(T5)"),
                    new Line(0,         10, "§bChest Value:§r §f50.0M§r"),
                    new Line(INDENT,    20, "§7Items: §f35.0M§r"),
                    new Line(INDENT,    30, "§7Essence: §f15.0M§r"),
                    new Line(0,         40, "§bExpenses:§r §c-12.0M§r"),
                    new Line(INDENT,    50, "§7Key: §c-10.0M§r"),
                    new Line(0,         60, "§bChest Profit:§r §a§f38.0M§r")));
            case 10 -> centered(3.0f, new Line(0, 0, "§8[§6||||||||||||§f||||||||§8] §b60%"));
            case 11 -> leftAligned(List.of(new Line(0, 0, "§f12§7 (§a5§7 / §c2§7)")));
            case 12 -> centered(3.0f, new Line(0, 0, "§cLEAVE BUILD!"));
            case 13 -> centered(1.0f, new Line(0, -lh / 2, "§c§l!!!"));
            case 14 -> centered(1.0f, new Line(0, -lh / 2, "§c§lINSIDE TENTACLE RANGE!"));
            case 15 -> centered(com.phantomaddons.features.slayers.SlayerAlerts.BASE_SCALE, new Line(0, 0, "§cBOSS SPAWNED!"));
            case 16 -> centered(com.phantomaddons.features.slayers.DemonSpawnTimer.BASE_SCALE, new Line(0, 0, "1:55",
                    0xFF000000 | PhantomConfig.getSlayerDemonTimerColor()));
            case 17 -> centered(com.phantomaddons.features.slayers.BlazeAttunements.BASE_SCALE,
                    new Line(0, 0, "SPIRIT \u26688", 0xFF000000 | PhantomConfig.getSlayerSpiritColor()),
                    new Line(0, lh + 2, "\u00a77ASHEN  \u00a7a[\u00a7fSPIRIT\u00a7a]"));
            default -> throw new IllegalArgumentException("No HUD element " + i);
        };
    }

    private static final int INDENT = 8;

    private static Element centered(float baseScale, Line... lines) {
        return new Element(true, false, baseScale, List.of(lines), false);
    }

    private static Element leftAligned(List<Line> lines) {
        return new Element(false, true, 1.0f, lines, false);
    }

    private static List<Line> stacked(int x, String... texts) {
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < texts.length; i++) out.add(new Line(x, i * 10, texts[i]));
        return out;
    }

    private Element kuudraHp() {
        boolean hideBar = PhantomConfig.isKuudraHpHideBar();
        String label = PhantomConfig.isKuudraHpShowRaw() ? "§f75,000 §7/ §f100,000" : "§f75.0%";
        int labelY = hideBar ? -font.lineHeight / 2 : -font.lineHeight - 2;
        return new Element(true, false, 1.0f, List.of(new Line(0, labelY, label)), !hideBar);
    }

    private Element profitTracker() {
        List<Line> lines = new ArrayList<>(List.of(
                new Line(0,       0, "§6§lProfit Tracker §7(Session)"),
                new Line(0,      10, "§bTotal Gains:§r §f332.0M§r"),
                new Line(INDENT, 20, "§7Items: §f125.0M§r"),
                new Line(INDENT, 30, "§7Essence: §f172.0M§r"),
                new Line(0,      40, "§bTotal Expenses:§r §c-225.0M§r"),
                new Line(INDENT, 50, "§7Keys: §c-180.0M§r"),
                new Line(INDENT, 60, "§7Kismets: §c-45.0M§r"),
                new Line(INDENT, 70, "§7Wheel of Fate: §c-20.0M§r"),
                new Line(0,      80, "§bTotal Profit:§r §a§f107.0M§r"),
                new Line(0,      90, "§bTotal Runs:§r 60"),
                new Line(0,     100, "§bProfit/Run:§r §f1.8M§r"),
                new Line(0,     110, "§bRuns/Hour:§r §f6.3§r"),
                new Line(0,     120, "§bProfit/Hour:§r §f11.3M§r")));
        int rowY = 132, gap = 8;
        int sesW = font.width("Session"), atW = font.width("All Time");
        lines.add(new Line(0,                          rowY, "§n§fSession§r"));
        lines.add(new Line(sesW + gap,                 rowY, "§7All Time"));
        lines.add(new Line(sesW + gap + atW + gap,     rowY, "§cReset§r"));
        lines.add(new Line(0,                  rowY + 10, "§7Prices: §eBazaar and AH"));
        lines.add(new Line(0,                  rowY + 20, "§7Bazaar Setting: §eInstant Sell"));
        return new Element(false, true, 1.0f, lines, false);
    }

    private int lineX(Element e, Line l) {
        return e.centered() ? -font.width(l.text()) / 2 : l.x();
    }

    private int[] localBounds(Element e) {
        if (e.painter() != null) return new int[]{ 0, 0, Math.max(1, e.paintW()), Math.max(1, e.paintH()) };
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        for (Line l : e.lines()) {
            int x = lineX(e, l);
            minX = Math.min(minX, x);
            minY = Math.min(minY, l.y());
            maxX = Math.max(maxX, x + font.width(l.text()));
            maxY = Math.max(maxY, l.y() + font.lineHeight);
        }
        if (e.hpBar()) {
            int half = HP_BAR_W / 2;
            minX = Math.min(minX, -half - 1);
            minY = Math.min(minY, -1);
            maxX = Math.max(maxX, half + 1);
            maxY = Math.max(maxY, HP_BAR_H + 1);
        }
        return new int[]{ minX, minY, maxX, maxY };
    }

    private float anchorX(int i, Element e) { float v = px[i] * width;  return e.intAnchor() ? (int) v : v; }
    private float anchorY(int i, Element e) { float v = py[i] * height; return e.intAnchor() ? (int) v : v; }

    private int[] box(int i) {
        Element e = element(i);
        int[] b = localBounds(e);
        float s = e.baseScale() * ps[i];
        float ax = anchorX(i, e), ay = anchorY(i, e);
        int x0 = (int) Math.floor(ax + b[0] * s), y0 = (int) Math.floor(ay + b[1] * s);
        int x1 = (int) Math.ceil(ax + b[2] * s),  y1 = (int) Math.ceil(ay + b[3] * s);
        return new int[]{ x0, y0, x1 - x0, y1 - y0 };
    }

    private static final int MIN_HIT = 8;

    private boolean hit(int[] b, double mx, double my) {
        int padX = Math.max(0, (MIN_HIT - b[2]) / 2), padY = Math.max(0, (MIN_HIT - b[3]) / 2);
        return mx >= b[0] - padX && mx <= b[0] + b[2] + padX && my >= b[1] - padY && my <= b[1] + b[3] + padY;
    }

    private int elementAt(double mx, double my) {
        if (overTab(0, mx, my) || overTab(1, mx, my)) return -1;
        for (int i = n - 1; i >= 0; i--) if (visible(i) && hit(box(i), mx, my)) return i;   // the one drawn on top
        return -1;
    }

    private void renderPreview(GuiGraphicsExtractor ctx, int i) {
        Element e = element(i);
        float s = e.baseScale() * ps[i];
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(anchorX(i, e), anchorY(i, e));
        m.scale(s, s);
        if (e.hpBar()) {
            int half = HP_BAR_W / 2;
            ctx.fill(-half, 0, half, HP_BAR_H, 0xAA000000);
            ctx.fill(-half, 0, -half + Math.round(HP_BAR_W * 0.75f), HP_BAR_H, 0xFF44AA44);
            ctx.fill(-half - 1, -1,       half + 1, 0,            0xFF000000);
            ctx.fill(-half - 1, HP_BAR_H, half + 1, HP_BAR_H + 1, 0xFF000000);
            ctx.fill(-half - 1, -1,       -half,    HP_BAR_H + 1, 0xFF000000);
            ctx.fill( half,     -1,       half + 1, HP_BAR_H + 1, 0xFF000000);
        }
        if (e.painter() != null) e.painter().accept(ctx);
        for (Line l : e.lines()) ctx.text(font, l.text(), lineX(e, l), l.y(), l.color(), true);
        m.popMatrix();
    }

    // ── Input ─────────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean isDoubleClick) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(click, isDoubleClick);

        double mx = click.x(), my = click.y();

        int rx = width - 82, ry = height - 22;
        if (mx >= rx && mx <= rx + 72 && my >= ry && my <= ry + 14) {
            resetDefaults();
            return true;
        }

        for (int tab = 0; tab < 2; tab++) {
            if (!overTab(tab, mx, my)) continue;
            kuudraPage = tab == 0;
            draggingIdx = -1;
            return true;
        }

        int i = elementAt(mx, my);
        if (i >= 0) {
            draggingIdx = i;
            dragStartMX = mx;
            dragStartMY = my;
            dragStartPx = px[i];
            dragStartPy = py[i];
            return true;
        }
        draggingIdx = -1;
        return super.mouseClicked(click, isDoubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        if (draggingIdx >= 0 && click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            px[draggingIdx] = clamp01(dragStartPx + (float)(click.x() - dragStartMX) / width);
            py[draggingIdx] = clamp01(dragStartPy + (float)(click.y() - dragStartMY) / height);
            return true;
        }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) draggingIdx = -1;
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hScroll, double vScroll) {
        int i = elementAt(mx, my);
        if (i >= 0) {
            ps[i] = clampScale(ps[i] + (float)vScroll * 0.1f);
            return true;
        }
        return super.mouseScrolled(mx, my, hScroll, vScroll);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private void resetDefaults() {
        float[] oldX = px.clone(), oldY = py.clone(), oldS = ps.clone();
        px[0] = 0.5f;   py[0] = 0.56f; ps[0] = 1.0f;
        px[1] = 0.5f;   py[1] = 0.25f; ps[1] = 1.0f;
        px[2] = 0.005f; py[2] = 0.01f; ps[2] = 1.0f;
        px[3] = 0.5f;   py[3] = 0.5f;  ps[3] = 1.0f;
        px[4] = 0.5f;   py[4] = 0.45f; ps[4] = 1.0f;
        px[5] = 0.5f;   py[5] = 0.15f; ps[5] = 1.5f;
        px[6] = 0.5f;   py[6] = 0.6f;  ps[6] = 2.0f;
        px[7] = 0.5f;   py[7] = 0.07f; ps[7] = 1.0f;
        px[8] = 0.01f;  py[8] = 0.5f;  ps[8] = 1.0f;
        px[9] = 0.3f;   py[9] = 0.3f;  ps[9] = 1.0f;
        px[10] = 0.5f;  py[10] = 0.6f; ps[10] = 1.0f;
        px[11] = 0.556f; py[11] = 0.958f; ps[11] = 1.0f;
        px[12] = 0.5f;  py[12] = 0.25f; ps[12] = 1.0f;
        px[13] = 0.5f;  py[13] = 0.35f; ps[13] = 3.0f;
        px[14] = 0.5f;  py[14] = 0.42f; ps[14] = 2.0f;
        px[15] = 0.5f;  py[15] = 0.3f;  ps[15] = 1.0f;
        px[16] = 0.5f;  py[16] = 0.36f; ps[16] = 1.0f;
        px[17] = 0.5f;  py[17] = 0.6f;  ps[17] = 1.0f;
        px[PROFIT] = 0.01f; py[PROFIT] = 0.3f; ps[PROFIT] = 1.0f;
        for (int k = 0; k < abilityIds.size(); k++) {
            int i = BASE_N + k;
            if (isList(abilityIds.get(k))) {
                float[] d = PhantomConfig.abilities().defaultListPos(listGroup(abilityIds.get(k)));
                px[i] = d[0]; py[i] = d[1]; ps[i] = d[2];
            }
            else { px[i] = 0.4f; py[i] = Math.min(0.9f, 0.5f + 0.05f * k); ps[i] = 1.0f; }
        }
        for (int i = 0; i < n; i++) {
            if (!onPage(i, kuudraPage)) { px[i] = oldX[i]; py[i] = oldY[i]; ps[i] = oldS[i]; }
        }
    }

    private static float clamp01(float v)    { return Math.max(0f, Math.min(1f, v)); }
    private static float clampScale(float v) { return Math.max(0.2f, Math.min(3f, v)); }
}
