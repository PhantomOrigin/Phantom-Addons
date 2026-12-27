package com.phantomaddons.features.slayers;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

final class SlayerProfitEditScreen extends Screen {

    private static final int ROW_H = 20;
    private static final int PAD = 10;
    private static final int STEP_W = 16;
    private static final int BOX_W = 56;
    private static final int HEADER_H = 40;
    private static final int FOOTER_H = 44;
    private static final int TAB_W = 56;
    private static final int COIN_BOX_W = 80;
    private static final long COIN_STEP = 10_000;
    private static final String[] TIERS = { "", "I", "II", "III", "IV", "V" };

    private final SlayerType type;
    private final int tier;
    private final List<SlayerDrops.Drop> drops;
    private final EditBox[] boxes;
    private final String[] written;   // what each box was last given, to tell whether it has been typed in

    private final Screen parent;   // what Done goes back to, or null to close
    private EditBox coinBox;          // null where there are no mob kill coins
    private String coinsWritten;
    private boolean wholeTime;
    private int scroll;
    private int rows;
    private int panelX, panelY, panelW, panelH;

    SlayerProfitEditScreen(SlayerType type, int tier, boolean wholeTime) {
        this(type, tier, wholeTime, null);
    }

    SlayerProfitEditScreen(SlayerType type, int tier, boolean wholeTime, Screen parent) {
        super(Component.literal("Edit Slayer Drops"));
        this.type = type;
        this.tier = tier;
        this.wholeTime = wholeTime;
        this.parent = parent;
        this.drops = SlayerDrops.of(type);
        this.boxes = new EditBox[drops.size()];
        this.written = new String[drops.size()];
    }

    @Override
    protected void init() {
        panelW = Math.min(330, width - 20);
        rows = Math.max(1, Math.min(drops.size(), (height - 20 - HEADER_H - coinsHeight() - FOOTER_H) / ROW_H));
        panelH = HEADER_H + rows * ROW_H + coinsHeight() + FOOTER_H;
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;
        for (int i = 0; i < boxes.length; i++) {
            EditBox box = new EditBox(font, 0, 0, BOX_W, 16, Component.literal(drops.get(i).name()));
            box.setMaxLength(9);
            boxes[i] = box;
            addRenderableWidget(box);
        }
        coinBox = null;
        if (hasCoins()) {
            coinBox = new EditBox(font, 0, 0, COIN_BOX_W, 16, Component.literal("Mob Kill Coins"));
            coinBox.setMaxLength(13);
            addRenderableWidget(coinBox);
        }
        refresh();
        layout();
    }

    private long count(int i) {
        return SlayerProfitStore.get(type, tier, wholeTime).drops.getOrDefault(drops.get(i).key(), 0L);
    }

    private boolean hasCoins() { return type != SlayerType.VAMPIRE; }

    private int coinsHeight() { return hasCoins() ? ROW_H + 4 : 0; }

    private long coins() { return SlayerProfitStore.get(type, tier, wholeTime).coins; }

    private int coinsY() { return rowY(rows) + 4; }

    private int footerY() { return rowY(rows) + coinsHeight(); }

    private int coinMinusX() { return plusX() - 4 - COIN_BOX_W - 4 - STEP_W; }

    private void refresh() {
        for (int i = 0; i < boxes.length; i++) {
            written[i] = Long.toString(count(i));
            boxes[i].setValue(written[i]);
        }
        if (coinBox != null) {
            coinsWritten = Long.toString(coins());
            coinBox.setValue(coinsWritten);
        }
    }

    private void commit() {
        boolean changed = false;
        for (int i = 0; i < boxes.length; i++) {
            if (boxes[i] == null || boxes[i].getValue().equals(written[i])) continue;
            String typed = boxes[i].getValue().replaceAll("[,\\s]", "");
            if (typed.matches("\\d+")) {
                SlayerProfitStore.adjust(type, tier, drops.get(i).key(), Long.parseLong(typed) - count(i));
            }
            changed = true; // anything else is put back as it was
        }
        if (coinBox != null && !coinBox.getValue().equals(coinsWritten)) {
            long typed = parseCoins(coinBox.getValue());
            if (typed >= 0) SlayerProfitStore.adjustCoins(type, tier, typed - coins());
            changed = true;
        }
        if (changed) refresh();
    }

    private static long parseCoins(String text) {
        String s = text.replaceAll("[,\\s]", "").toLowerCase(Locale.ROOT);
        if (!s.matches("\\d+(\\.\\d+)?[kmb]?")) return -1;
        double times = switch (s.charAt(s.length() - 1)) {
            case 'k' -> 1_000;
            case 'm' -> 1_000_000;
            case 'b' -> 1_000_000_000;
            default -> 1;
        };
        if (times > 1) s = s.substring(0, s.length() - 1);
        return Math.round(Double.parseDouble(s) * times);
    }

    private void layout() {
        scroll = Math.max(0, Math.min(scroll, drops.size() - rows));
        for (int i = 0; i < boxes.length; i++) {
            int row = i - scroll;
            boxes[i].setVisible(row >= 0 && row < rows);
            boxes[i].setX(boxX());
            boxes[i].setY(rowY(row) + 2);
        }
        if (coinBox != null) {
            coinBox.setX(plusX() - 4 - COIN_BOX_W);
            coinBox.setY(coinsY() + 2);
        }
    }

    private int rowY(int row) { return panelY + HEADER_H + row * ROW_H; }

    private int plusX() { return panelX + panelW - PAD - STEP_W; }

    private int boxX() { return plusX() - 4 - BOX_W; }

    private int minusX() { return boxX() - 4 - STEP_W; }

    private int tabX(boolean allTime) { return panelX + panelW - PAD - (allTime ? TAB_W : TAB_W * 2 + 4); }

    private int doneX() { return panelX + panelW - PAD - 60; }

    private static boolean over(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void button(GuiGraphicsExtractor ctx, String label, int x, int y, int w, int mx, int my, boolean on) {
        ctx.fill(x, y, x + w, y + 16, on ? 0xFF2A4470 : over(mx, my, x, y, w, 16) ? 0xFF223366 : 0xFF151E33);
        ctx.text(font, label, x + (w - font.width(label)) / 2, y + 4, 0xFFFFFFFF, true);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        ctx.fill(0, 0, width, height, 0xA8000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        extractBackground(ctx, mx, my, delta);
        ctx.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0xF0101014);
        ctx.fill(panelX, panelY, panelX + panelW, panelY + 1, 0xFFFFAA00);

        ctx.text(font, "§e§l" + type.displayName + " " + TIERS[tier], panelX + PAD, panelY + 10, 0xFFFFFFFF, true);
        ctx.text(font, hasCoins() ? "§7Edit drops and coins" : "§7Edit drops", panelX + PAD, panelY + 22, 0xFFFFFFFF, true);
        button(ctx, "Session", tabX(false), panelY + 12, TAB_W, mx, my, !wholeTime);
        button(ctx, "All Time", tabX(true), panelY + 12, TAB_W, mx, my, wholeTime);

        for (int row = 0; row < rows && scroll + row < drops.size(); row++) {
            SlayerDrops.Drop drop = drops.get(scroll + row);
            int y = rowY(row);
            ctx.text(font, font.plainSubstrByWidth("§" + drop.color() + label(drop), minusX() - panelX - PAD - 6),
                    panelX + PAD, y + 6, 0xFFFFFFFF, true);
            button(ctx, "-", minusX(), y + 2, STEP_W, mx, my, false);
            button(ctx, "+", plusX(), y + 2, STEP_W, mx, my, false);
        }
        if (drops.size() > rows) {
            int top = rowY(0), span = rows * ROW_H;
            int barH = Math.max(12, span * rows / drops.size());
            int barY = top + (span - barH) * scroll / (drops.size() - rows);
            ctx.fill(panelX + panelW - 5, top, panelX + panelW - 3, top + span, 0x33FFFFFF);
            ctx.fill(panelX + panelW - 5, barY, panelX + panelW - 3, barY + barH, 0x88FFFFFF);
        }

        if (hasCoins()) {
            int y = coinsY();
            ctx.fill(panelX + PAD, y - 2, panelX + panelW - PAD, y - 1, 0x33FFFFFF);
            ctx.text(font, "§6Mob Kill Coins §8±10k", panelX + PAD, y + 6, 0xFFFFFFFF, true);
            button(ctx, "-", coinMinusX(), y + 2, STEP_W, mx, my, false);
            button(ctx, "+", plusX(), y + 2, STEP_W, mx, my, false);
        }

        int footer = footerY();
        ctx.text(font, "§8Shift-click for 10 at a time", panelX + PAD, footer + 8, 0xFFFFFFFF, true);
        ctx.text(font, "§8Changes Session and All Time", panelX + PAD, footer + 20, 0xFFFFFFFF, true);
        button(ctx, "Done", doneX(), footer + 14, 60, mx, my, false);

        super.extractRenderState(ctx, mx, my, delta);
    }

    /** Pets come in several rarities under one name. */
    private static String label(SlayerDrops.Drop drop) {
        if (!drop.key().startsWith("PET-")) return drop.name();
        String rarity = drop.key().substring(drop.key().lastIndexOf('-') + 1);
        return drop.name() + " (" + rarity.charAt(0) + rarity.substring(1).toLowerCase(Locale.ROOT) + ")";
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean isDoubleClick) {
        double mx = click.x(), my = click.y();
        commit();
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (over(mx, my, tabX(false), panelY + 12, TAB_W, 16)) return show(false);
            if (over(mx, my, tabX(true), panelY + 12, TAB_W, 16)) return show(true);
            if (hasCoins() && over(mx, my, coinMinusX(), coinsY() + 2, STEP_W, 16)) return stepCoins(-1, click);
            if (hasCoins() && over(mx, my, plusX(), coinsY() + 2, STEP_W, 16)) return stepCoins(1, click);
            if (over(mx, my, doneX(), footerY() + 14, 60, 16)) {
                onClose();
                return true;
            }
            for (int row = 0; row < rows && scroll + row < drops.size(); row++) {
                if (over(mx, my, minusX(), rowY(row) + 2, STEP_W, 16)) return step(scroll + row, -1, click);
                if (over(mx, my, plusX(), rowY(row) + 2, STEP_W, 16)) return step(scroll + row, 1, click);
            }
        }
        boolean handled = super.mouseClicked(click, isDoubleClick);
        if (!handled) setFocused(null);
        return handled;
    }

    private boolean show(boolean allTime) {
        wholeTime = allTime;
        setFocused(null);
        refresh();
        return true;
    }

    private boolean step(int i, int direction, MouseButtonEvent click) {
        setFocused(null);
        if (direction < 0 && count(i) == 0) return true;
        long by = click.hasShiftDown() ? 10 : 1;
        if (direction < 0) by = -Math.min(by, count(i));
        SlayerProfitStore.adjust(type, tier, drops.get(i).key(), by);
        refresh();
        return true;
    }

    private boolean stepCoins(int direction, MouseButtonEvent click) {
        setFocused(null);
        if (direction < 0 && coins() == 0) return true;
        long by = click.hasShiftDown() ? COIN_STEP * 10 : COIN_STEP;
        if (direction < 0) by = -Math.min(by, coins());
        SlayerProfitStore.adjustCoins(type, tier, by);
        refresh();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hScroll, double vScroll) {
        if (vScroll == 0) return false;
        commit();
        setFocused(null);
        scroll += vScroll < 0 ? 1 : -1;
        layout();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
            commit();
            setFocused(null);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        commit();
        SlayerProfitStore.save();
        Minecraft.getInstance().gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
