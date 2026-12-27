package com.phantomaddons.features.slayers;

import com.mojang.blaze3d.platform.InputConstants;
import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public final class SlayerTrackerListScreen extends Screen {

    private static final String[] TIERS = { "", "I", "II", "III", "IV", "V" };
    private static final int PAD = 10;
    private static final int ROW_H = 22;
    private static final int CELL_W = 52, CELL_H = 18, CELL_GAP = 4;
    private static final int HEADER_H = 34;
    private static final int FOOTER_H = 30;

    private int panelX, panelY, panelW, panelH, nameW;

    private SlayerTrackerListScreen() {
        super(Component.literal("Slayer Trackers"));
    }

    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        mc.schedule(() -> mc.gui.setScreen(new SlayerTrackerListScreen()));
    }

    private static int tiers(SlayerType type) {
        return type == SlayerType.ENDERMAN || type == SlayerType.BLAZE ? 4 : 5;
    }

    @Override
    protected void init() {
        nameW = 0;
        for (SlayerType type : SlayerType.values()) nameW = Math.max(nameW, font.width(type.displayName));
        panelW = PAD * 3 + nameW + 5 * CELL_W + 4 * CELL_GAP;
        panelH = HEADER_H + SlayerType.values().length * ROW_H + FOOTER_H;
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;
    }

    private int cellX(int tier) { return panelX + PAD * 2 + nameW + (tier - 1) * (CELL_W + CELL_GAP); }

    private int cellY(SlayerType type) { return panelY + HEADER_H + type.ordinal() * ROW_H; }

    private int doneX() { return panelX + panelW - PAD - 60; }

    private int doneY() { return panelY + panelH - FOOTER_H + 6; }

    private static boolean over(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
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
        ctx.text(font, "§e§lSlayer Trackers", panelX + PAD, panelY + 8, 0xFFFFFFFF, true);
        ctx.text(font, "§7Pick one to edit", panelX + PAD, panelY + 20, 0xFFFFFFFF, true);

        for (SlayerType type : SlayerType.values()) {
            int y = cellY(type);
            ctx.text(font, "§f" + type.displayName, panelX + PAD, y + 5, 0xFFFFFFFF, true);
            for (int tier = 1; tier <= tiers(type); tier++) {
                int x = cellX(tier);
                int bosses = SlayerProfitStore.get(type, tier, true).bosses;
                ctx.fill(x, y, x + CELL_W, y + CELL_H, over(mx, my, x, y, CELL_W, CELL_H) ? 0xFF223366 : 0xFF151E33);
                String label = bosses > 0 ? "§f" + TIERS[tier] + " §7" + shortCount(bosses) : "§8" + TIERS[tier];
                ctx.text(font, label, x + (CELL_W - font.width(label)) / 2, y + 5, 0xFFFFFFFF, true);
            }
        }

        boolean onDone = over(mx, my, doneX(), doneY(), 60, 16);
        ctx.fill(doneX(), doneY(), doneX() + 60, doneY() + 16, onDone ? 0xFF223366 : 0xFF151E33);
        ctx.text(font, "Done", doneX() + (60 - font.width("Done")) / 2, doneY() + 4, 0xFFFFFFFF, true);
        super.extractRenderState(ctx, mx, my, delta);
    }

    private static String shortCount(int count) {
        return count < 1000 ? Integer.toString(count) : String.format(Locale.US, "%.1fk", count / 1000.0);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean isDoubleClick) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            double mx = click.x(), my = click.y();
            if (over(mx, my, doneX(), doneY(), 60, 16)) {
                onClose();
                return true;
            }
            for (SlayerType type : SlayerType.values()) {
                for (int tier = 1; tier <= tiers(type); tier++) {
                    if (!over(mx, my, cellX(tier), cellY(type), CELL_W, CELL_H)) continue;
                    Minecraft.getInstance().gui.setScreen(
                            new SlayerProfitEditScreen(type, tier, PhantomConfig.isSlayerProfitAllTime(type), this));
                    return true;
                }
            }
        }
        return super.mouseClicked(click, isDoubleClick);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
