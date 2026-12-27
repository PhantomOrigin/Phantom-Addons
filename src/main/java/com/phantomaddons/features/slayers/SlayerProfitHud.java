package com.phantomaddons.features.slayers;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.misckuudra.profittracker.PriceCache;
import com.phantomaddons.features.pv.PvConstants;
import com.phantomaddons.utils.CrossedLines;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SlayerProfitHud {

    private static final int LINE_H = 10;
    private static final int BUTTON_GAP = 8;
    private static final long CONFIRM_MS = 3000;
    private static final String[] TIERS = { "", "I", "II", "III", "IV", "V" };

    private record Row(String key, String text) {}

    private record Entry(Row row, double value) {}

    private static long resetAskedAt;
    private static int scroll;
    private static final List<Row> drawn = new ArrayList<>(); // the lines last drawn, for clicks

    private static float left, top, scale = 1;
    private static int width, height, buttonsY = -1;
    private static int sessionW, allTimeW, editW, resetW;

    private SlayerProfitHud() {}

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("phantomaddons", "slayer_profit_hud"),
                SlayerProfitHud::render);
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!usable(screen)) return;
            ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, sideways, amount) -> !onScroll(mx, my, amount));
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) ->
                    click.button() != InputConstants.MOUSE_BUTTON_LEFT || !onClick(click.x(), click.y()));
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> SlayerProfit.save());
    }

    private static boolean usable(Screen screen) {
        return screen instanceof InventoryScreen || screen instanceof ChatScreen;
    }

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker dt) {
        if (Minecraft.getInstance().gui.screen() == null) draw(ctx, false);
    }

    public static void renderInScreen(GuiGraphicsExtractor ctx) {
        if (!usable(Minecraft.getInstance().gui.screen()) || SlayerProfit.shownType() == null) return;
        ctx.nextStratum();
        draw(ctx, true);
    }

    private static void draw(GuiGraphicsExtractor ctx, boolean menu) {
        SlayerType type = SlayerProfit.shownType();
        Minecraft mc = Minecraft.getInstance();
        if (type == null || mc.player == null) return;
        int tier = SlayerProfit.shownTier();
        boolean wholeTime = PhantomConfig.isSlayerProfitAllTime(type);
        var tally = SlayerProfitStore.get(type, tier, wholeTime);

        List<Entry> entries = new ArrayList<>();
        double total = 0;
        for (var drop : SlayerDrops.of(type)) {
            long count = tally.drops.getOrDefault(drop.key(), 0L);
            if (count <= 0) continue;
            double value = price(drop) * count;
            entries.add(new Entry(new Row(id(type, "drop:" + drop.key()), dropLine(drop, count, value)), value));
            total += value;
        }
        if (type != SlayerType.VAMPIRE && tally.coins > 0) {
            entries.add(new Entry(new Row(id(type, "coins"), coinsLine(tally.coins)), tally.coins));
        }
        entries.sort((a, b) -> Double.compare(b.value(), a.value())); // equal ones stay rarest first

        double untimed = 0;
        int untimedBosses = 0;
        var before = tally.beforeTimer;
        if (before != null) {
            for (var drop : SlayerDrops.of(type)) untimed += price(drop) * before.drops.getOrDefault(drop.key(), 0L);
            untimed += before.coins - before.spawnCost;
            untimedBosses = before.bosses;
        }

        drawn.clear();
        drawn.addAll(rows(type, tier, entries, total, tally, menu, untimed, untimedBosses));

        left = PhantomConfig.getSlayerProfitHudX() * mc.getWindow().getGuiScaledWidth();
        top = PhantomConfig.getSlayerProfitHudY() * mc.getWindow().getGuiScaledHeight();
        scale = PhantomConfig.getSlayerProfitHudScale();

        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate((int) left, (int) top);
        pose.scale(scale, scale);
        width = 0;
        int y = 0;
        for (Row row : drawn) {
            boolean crossed = row.key() != null && PhantomConfig.isTrackerLineCrossed(row.key());
            String line = crossed ? CrossedLines.strike(row.text()) : row.text();
            ctx.text(mc.font, line, 0, y, 0xFFFFFFFF, true);
            width = Math.max(width, mc.font.width(line));
            y += LINE_H;
        }
        buttonsY = -1;
        if (menu) {
            buttonsY = y + 2;
            String session = wholeTime ? "§7Session" : "§n§fSession";
            String all = wholeTime ? "§n§fAll Time" : "§7All Time";
            String reset = System.currentTimeMillis() - resetAskedAt < CONFIRM_MS ? "§4§lClick again to reset" : "§cReset";
            sessionW = mc.font.width(session);
            allTimeW = mc.font.width(all);
            editW = mc.font.width("§eEdit");
            resetW = mc.font.width(reset);
            ctx.text(mc.font, session, 0, buttonsY, 0xFFFFFFFF, true);
            ctx.text(mc.font, all, sessionW + BUTTON_GAP, buttonsY, 0xFFFFFFFF, true);
            ctx.text(mc.font, "§eEdit", sessionW + allTimeW + 2 * BUTTON_GAP, buttonsY, 0xFFFFFFFF, true);
            ctx.text(mc.font, reset, sessionW + allTimeW + editW + 3 * BUTTON_GAP, buttonsY, 0xFFFFFFFF, true);
            width = Math.max(width, sessionW + allTimeW + editW + resetW + 3 * BUTTON_GAP);
            y = buttonsY + LINE_H;
        }
        height = y;
        pose.popMatrix();
    }

    private static List<Row> rows(SlayerType type, int tier, List<Entry> entries, double total,
                                  SlayerProfitStore.Tally tally, boolean menu, double untimed, int untimedBosses) {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(null, "§e§l" + type.displayName + " " + TIERS[tier] + " §7("
                + (PhantomConfig.isSlayerProfitAllTime(type) ? "All Time" : "Session") + ")"));

        List<Row> drops = new ArrayList<>();
        for (Entry entry : entries) {
            if (menu || !PhantomConfig.isTrackerLineCrossed(entry.row().key())) drops.add(entry.row());
        }
        int shown = Math.max(1, PhantomConfig.getSlayerProfitRows());
        int from = 0; // outside a menu it can't be scrolled, so it shows the top of the list
        if (menu) from = scroll = Math.max(0, Math.min(scroll, drops.size() - shown));
        if (entries.isEmpty()) rows.add(new Row(null, " §8No drops yet"));
        rows.addAll(drops.subList(from, Math.min(drops.size(), from + shown)));
        if (menu && drops.size() > shown) {
            rows.add(new Row(null, " §8" + (from + 1) + "-" + Math.min(drops.size(), from + shown) + " of "
                    + drops.size() + ", scroll for more"));
        }

        double profit = total + tally.coins - tally.spawnCost;
        long ticks = tally.activeTicks + SlayerProfit.heldTicks(type, tier);
        double hours = ticks / 72_000.0;
        int timedBosses = tally.bosses - untimedBosses;
        long best = SlayerPbs.best(type, TIERS[tier]);
        List<Row> stats = new ArrayList<>();
        if (type != SlayerType.VAMPIRE) stats.add(new Row(id(type, "costs"), " §7Quest Costs: §c-" + coins(tally.spawnCost)));
        stats.add(new Row(id(type, "bosses"), "§7Bosses Killed: §f" + tally.bosses));
        stats.add(new Row(id(type, "perBoss"), "  §7Profit per Boss: "
                + (tally.bosses > 0 ? signed(profit / tally.bosses) : "§8-")));
        stats.add(new Row(id(type, "perHour"), "  §7Profit per Hour: "
                + (ticks >= 1200 ? signed((profit - untimed) / hours) : "§8-")));
        stats.add(new Row(id(type, "killTime"), "  §7Avg Kill Time: " + (tally.timedKills > 0
                ? String.format(Locale.US, "§e%.2fs §7(%.2fs)", tally.killMillis / 1000.0 / tally.timedKills,
                        Math.min(tally.killTicks * 0.05, tally.killMillis / 1000.0) / tally.timedKills)
                : "§8-")));
        stats.add(new Row(id(type, "total"), "§eTotal Profit: " + signed(profit)));
        stats.add(new Row(id(type, "bossRate"), "§7Bosses per Hour: " + (ticks >= 1200 && timedBosses > 0
                ? "§f" + String.format(Locale.US, "%.1f", timedBosses / hours) : "§8-")));
        stats.add(new Row(id(type, "pb"), "§7PB: " + (best > 0 ? "§e" + SlayerPbs.time(best) : "§8-")));
        for (Row row : stats) {
            if (menu || !PhantomConfig.isTrackerLineCrossed(row.key())) rows.add(row);
        }
        return rows;
    }

    private static String id(SlayerType type, String line) {
        return "slayer:" + type.key() + ":" + line;
    }

    private static String coinsLine(double value) {
        return " §7" + String.format(Locale.US, "%,d", Math.round(value)) + "× §6Mob Kill Coins§7: §6" + coins(value);
    }

    private static String dropLine(SlayerDrops.Drop drop, long count, double value) {
        return " §7" + String.format(Locale.US, "%,d", count) + "× §" + drop.color() + drop.name()
                + "§7: §6" + (value > 0 ? coins(value) : "-");
    }

    private static String signed(double value) {
        return (value < 0 ? "§c-" : "§a") + coins(Math.abs(value));
    }

    private static String coins(double value) {
        if (value >= 1_000_000_000) return String.format(Locale.US, "%.2fB", value / 1_000_000_000);
        if (value >= 1_000_000) return String.format(Locale.US, "%.2fM", value / 1_000_000);
        if (value >= 1_000) return String.format(Locale.US, "%.1fk", value / 1_000);
        return String.valueOf(Math.round(value));
    }

    private static double price(SlayerDrops.Drop drop) {
        var mode = PhantomConfig.getSlayerPriceMode();
        if (mode == PhantomConfig.PriceMode.NPC) return Math.max(0, PriceCache.getNpc(drop.priceKey()));
        double bazaar = mode == PhantomConfig.PriceMode.INSTA_SELL
                ? PriceCache.getBazaarSell(drop.priceKey()) : PriceCache.getBazaarBuy(drop.priceKey());
        if (bazaar > 0) return bazaar;
        JsonObject bins = PvConstants.lowestBins();
        JsonElement bin = bins == null ? null : bins.get(drop.priceKey());
        return bin != null && bin.isJsonPrimitive() ? bin.getAsDouble() : drop.fallback();
    }

    // ── Mouse ─────────────────────────────────────────────────────────────────

    private static boolean over(double mx, double my) {
        return SlayerProfit.shownType() != null && mx >= left && my >= top
                && mx <= left + width * scale && my <= top + height * scale;
    }

    private static boolean onScroll(double mx, double my, double amount) {
        if (!over(mx, my) || amount == 0) return false;
        scroll = Math.max(0, scroll + (amount < 0 ? 1 : -1));
        return true;
    }

    private static boolean onClick(double mx, double my) {
        if (buttonsY < 0 || !over(mx, my)) return false;
        SlayerType type = SlayerProfit.shownType();
        if (type == null) return false;
        double x = (mx - left) / scale, y = (my - top) / scale;
        int at = (int) (y / LINE_H);
        if (at < drawn.size()) {
            Row row = drawn.get(at);
            if (row.key() == null || x >= Minecraft.getInstance().font.width(row.text())) return false;
            PhantomConfig.toggleTrackerLine(row.key());
            return true;
        }
        if (y < buttonsY || y >= buttonsY + LINE_H) return false;
        int allAt = sessionW + BUTTON_GAP, editAt = allAt + allTimeW + BUTTON_GAP, resetAt = editAt + editW + BUTTON_GAP;
        if (x < sessionW) {
            PhantomConfig.setSlayerProfitAllTime(type, false);
        } else if (x >= allAt && x < allAt + allTimeW) {
            PhantomConfig.setSlayerProfitAllTime(type, true);
        } else if (x >= editAt && x < editAt + editW) {
            openEditor();
            return true;
        } else if (x >= resetAt && x < resetAt + resetW) {
            if (System.currentTimeMillis() - resetAskedAt < CONFIRM_MS) {
                SlayerProfitStore.reset(type, SlayerProfit.shownTier(), PhantomConfig.isSlayerProfitAllTime(type));
                resetAskedAt = 0;
            } else {
                resetAskedAt = System.currentTimeMillis();
            }
            return true;
        } else {
            return false;
        }
        scroll = 0;
        resetAskedAt = 0;
        return true;
    }

    private static void openEditor() {
        Minecraft mc = Minecraft.getInstance();
        SlayerType type = SlayerProfit.shownType();
        int tier = SlayerProfit.shownTier();
        if (type == null || mc.player == null) return;
        resetAskedAt = 0;
        if (mc.gui.screen() instanceof InventoryScreen) mc.player.closeContainer();
        mc.gui.setScreen(new SlayerProfitEditScreen(type, tier, PhantomConfig.isSlayerProfitAllTime(type)));
    }

    // ── HUD editor preview ────────────────────────────────────────────────────

    private static List<String> previewLines(SlayerType type) {
        int rows = Math.max(1, PhantomConfig.getSlayerProfitRows());
        var drops = SlayerDrops.of(type);
        List<String> lines = new ArrayList<>();
        lines.add("§e§l" + type.displayName + " IV §7(Session)");
        for (int i = 0; i < Math.min(rows, drops.size()); i++) lines.add(dropLine(drops.get(i), 12, 1_250_000));
        if (type != SlayerType.VAMPIRE) {
            lines.add(coinsLine(123_400));
            lines.add(" §7Quest Costs: §c-500.0k");
        }
        lines.add("§7Bosses Killed: §f10");
        lines.add("  §7Profit per Boss: §a1.25M");
        lines.add("  §7Profit per Hour: §a25.00M");
        lines.add("  §7Avg Kill Time: §e14.03s §7(13.85s)");
        lines.add("§eTotal Profit: §a12.50M");
        lines.add("§7Bosses per Hour: §f20.0");
        lines.add("§7PB: §e11.250s");
        return lines;
    }

    public static int previewWidth(Font font, SlayerType type) {
        return previewLines(type).stream().mapToInt(font::width).max().orElse(1);
    }

    public static int previewHeight(SlayerType type) {
        return previewLines(type).size() * LINE_H;
    }

    public static void drawPreview(GuiGraphicsExtractor ctx, Font font, SlayerType type) {
        int y = 0;
        for (String line : previewLines(type)) {
            ctx.text(font, line, 0, y, 0xFFFFFFFF, true);
            y += LINE_H;
        }
    }
}
