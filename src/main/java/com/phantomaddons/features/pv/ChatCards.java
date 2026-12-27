package com.phantomaddons.features.pv;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.mixin.ChatComponentAccessor;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class ChatCards {

    public static final boolean ENABLED = false;

    private static final int MARK = 0xA5;
    private static final char BLANK = '‌';   // zero width
    private static final int MAX_CARDS = 8;

    private static final int VIRTUAL_W = 460, VIRTUAL_H = 280 - 24;
    private static final int PAD = 2;
    private static final long ANIM_MS = 200L;

    private static final class Card {
        private PvScreen host;
        final String name;
        final java.util.UUID uuid;
        final int id, key, width, lineHeight, lines;
        final float scale;
        final Component full, small;
        final boolean automatic;
        java.util.concurrent.CompletableFuture<com.google.gson.JsonObject> kickStats;
        boolean collapsed;            // what it is, or is turning into
        int shown;                    // how many chat lines it takes up right now
        long animStart;               // 0 when still
        int animFrom;
        GuiMessage message;           // the chat message while animating
        List<FormattedCharSequence> fullLines;

        Card(int id, String name, java.util.UUID uuid, int key, float scale, int width, int lines, int lineHeight,
             Component full, Component small, boolean automatic) {
            this.id = id; this.name = name; this.uuid = uuid; this.key = key; this.scale = scale; this.width = width;
            this.lines = lines; this.lineHeight = lineHeight;
            this.full = full; this.small = small; this.automatic = automatic;
        }

        PvScreen host() {
            if (host == null) host = PvScreen.forCard(name, uuid, automatic, kickStats);
            return host;
        }

        String pageName() { return key == 300 ? "Dungeons" : "Kuudra"; }
    }

    private static ChatComponent chat;

    private static int openHeight;
    private static final Map<Integer, Card> CARDS = new LinkedHashMap<>();
    private static int serial = ThreadLocalRandom.current().nextInt(256);

    private ChatCards() {}

    public static void register() {
        java.util.concurrent.CompletableFuture.runAsync(PvFetcher::purgeCards);   // cards saved last session
        if (!ENABLED) return;
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("pvcard")
                        .then(ClientCommands.argument("page", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(List.of("kuudra", "dungeons"), builder))
                                .executes(ctx -> { post(StringArgumentType.getString(ctx, "page"), null); return 1; })
                                .then(ClientCommands.argument("player", StringArgumentType.word())
                                        .executes(ctx -> {
                                            post(StringArgumentType.getString(ctx, "page"), StringArgumentType.getString(ctx, "player"));
                                            return 1;
                                        })))));
    }

    private static final Map<String, Long> RECENT_JOINS = new java.util.HashMap<>();
    private static final long REJOIN_QUIET_MS = 60_000L;

    public static boolean onPartyFinderJoin(String player, String page,
                                            java.util.concurrent.CompletableFuture<com.google.gson.JsonObject> kickStats) {
        PhantomConfig.PvCardJoin mode = PhantomConfig.getPvCardOnJoin();
        Minecraft mc = Minecraft.getInstance();
        if (!ENABLED || mode == PhantomConfig.PvCardJoin.OFF || !PhantomConfig.isPvEnabled() || mc.player == null) return false;
        if (player.equalsIgnoreCase(mc.player.getGameProfile().name())) return false;
        long now = System.currentTimeMillis();
        RECENT_JOINS.values().removeIf(at -> now - at > REJOIN_QUIET_MS);
        if (RECENT_JOINS.putIfAbsent(page + ":" + player.toLowerCase(Locale.ROOT), now) != null) return false;
        post(page, player, mode == PhantomConfig.PvCardJoin.CLOSED, true, kickStats);
        return true;
    }

    private static void post(String page, String name) { post(page, name, false, false, null); }

    private static void post(String page, String name, boolean minimised, boolean automatic,
                             java.util.concurrent.CompletableFuture<com.google.gson.JsonObject> kickStats) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        int key = page.equalsIgnoreCase("dungeons") ? 300 : page.equalsIgnoreCase("kuudra") ? 400 : -1;
        if (key < 0 || !PhantomConfig.isPvEnabled()) {
            mc.player.sendSystemMessage(Component.literal("§6[Phantom] §cUse /pvcard kuudra|dungeons [player] (the Profile Viewer must be on)."));
            return;
        }
        String own = mc.player.getGameProfile().name();
        boolean self = name == null || name.equalsIgnoreCase(own);

        var options = mc.options;
        double chatScale = Math.max(0.1, options.chatScale().get());
        int chatPixels = ChatComponent.getWidth(options.chatWidth().get());
        int focusedHeight = openHeight > 0 ? openHeight : ChatComponent.getHeight(options.chatHeightFocused().get());
        if (chat != null) chatPixels = ((ChatComponentAccessor) (Object) chat).phantomaddons$width();
        int lineHeight = Math.max(1, (int) (9.0 * (options.chatLineSpacing().get() + 1.0)));
        int width = Math.max(120, Math.min((int) (chatPixels / chatScale) - 2 * PAD - 8, 420));
        // Small enough to fit the open chat from top to bottom, but never so small it can't be read.
        float fitHeight = (focusedHeight / lineHeight) * lineHeight / (float) VIRTUAL_H;
        float scale = Math.min(width / (float) VIRTUAL_W, Math.max(0.4f, fitHeight));
        width = Math.round(VIRTUAL_W * scale);
        int lines = Math.max(1, (int) Math.ceil(VIRTUAL_H * scale / lineHeight - 0.001f));

        int number = serial++;
        int id = number & 0xFF;
        int repeat = 1 + Math.floorMod(number, 250);
        Component full = blankLines(id, lines, repeat), small = blankLines(id, 1, repeat);
        CARDS.remove(id);
        Card card = new Card(id, self ? own : name, self ? mc.player.getUUID() : null, key, scale, width, lines, lineHeight,
                full, small, automatic);
        card.kickStats = kickStats;
        card.collapsed = minimised;
        card.shown = minimised ? 1 : lines;
        CARDS.put(id, card);
        while (CARDS.size() > MAX_CARDS) CARDS.remove(CARDS.keySet().iterator().next());
        card.host();

        PENDING.add(new Pending(card, System.currentTimeMillis() + (minimised ? 0 : PENDING_TIMEOUT_MS)));
        if (!automatic && !minimised)
            mc.player.sendSystemMessage(Component.literal("§7Loading " + card.name + "'s " + card.pageName() + " card..."));
    }

    private record Pending(Card card, long deadline) {}
    private static final List<Pending> PENDING = new ArrayList<>();
    private static final long PENDING_TIMEOUT_MS = 20_000L;

    public static void tick() {
        if (PENDING.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) { PENDING.clear(); return; }
        long now = System.currentTimeMillis();
        PENDING.removeIf(p -> {
            Card card = p.card;
            if (!card.host().cardReady(card.key) && now < p.deadline) return false;
            if (CARDS.get(card.id) != card) return true;
            String error = card.host().cardError();
            if (error != null) {
                CARDS.remove(card.id);
                mc.player.sendSystemMessage(Component.literal("§6[Phantom] §cCouldn't load " + card.name + "'s card: " + error));
            } else {
                mc.player.sendSystemMessage(card.collapsed ? card.small : card.full);
            }
            return true;
        });
    }

    private static Component blankLines(int id, int lines, int repeat) {
        MutableComponent message = Component.empty();
        for (int i = 0; i < lines; i++) {
            int rgb = (MARK << 16) | (id << 8) | Math.min(i, 255);
            String text = String.valueOf(BLANK).repeat(i == 0 ? repeat : 1);
            message.append(Component.literal(text).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb))));
            if (i < lines - 1) message.append(Component.literal("\n"));
        }
        return message;
    }

    private static int cardIdOf(Component content) {
        int[] found = { -1 };
        content.visit((style, text) -> {
            TextColor c = style.getColor();
            if (c != null && text.indexOf(BLANK) >= 0 && (c.getValue() >>> 16) == MARK) {
                found[0] = (c.getValue() >> 8) & 0xFF;
                return java.util.Optional.of(Boolean.TRUE);
            }
            return java.util.Optional.empty();
        }, Style.EMPTY);
        return found[0];
    }

    public static boolean isCard(Component message) { return cardIdOf(message) >= 0; }

    private static int markerOf(FormattedCharSequence line) {
        int[] marker = { -1 };
        line.accept((pos, style, cp) -> {
            TextColor c = style.getColor();
            if (cp == BLANK && c != null && (c.getValue() >>> 16) == MARK) { marker[0] = c.getValue() & 0xFFFF; return false; }
            return true;
        });
        return marker[0];
    }

    // ── Opening and closing ───────────────────────────────────────────────────

    private static Component swap(Component content, Component from, Component to) {
        if (content.equals(from)) return to;
        MutableComponent copy = MutableComponent.create(content.getContents()).setStyle(content.getStyle());
        boolean changed = false;
        for (Component sibling : content.getSiblings()) {
            Component result = swap(sibling, from, to);
            changed |= result != sibling;
            copy.append(result);
        }
        return changed ? copy : content;
    }

    private static List<FormattedCharSequence> split(GuiMessage message) {
        var access = (ChatComponentAccessor) (Object) chat;
        int width = (int) Math.floor(access.phantomaddons$width() / access.phantomaddons$scale());
        return message.splitLines(Minecraft.getInstance().font, width);
    }

    private static void toggle(Card card) {
        if (chat == null) return;
        var access = (ChatComponentAccessor) (Object) chat;
        List<GuiMessage> all = access.phantomaddons$allMessages();
        for (int i = 0; i < all.size(); i++) {
            GuiMessage old = all.get(i);
            if (cardIdOf(old.content()) != card.id) continue;
            Component from = card.collapsed ? card.small : card.full, to = card.collapsed ? card.full : card.small;
            Component content = swap(old.content(), from, to);
            if (content == old.content()) content = to;
            GuiMessage next = new GuiMessage(old.addedTime(), content, old.signature(), old.source(), old.tag());
            all.set(i, next);
            card.fullLines = split(card.collapsed ? next : old);
            card.message = next;
            card.collapsed = !card.collapsed;
            card.animFrom = card.shown;
            card.animStart = System.currentTimeMillis();
            return;
        }
        PhantomAddons.LOGGER.info("[ChatCards] card {}: its chat message wasn't found in the history", card.id);
    }

    private static void showLines(Card card, List<FormattedCharSequence> lines) {
        var trimmed = ((ChatComponentAccessor) (Object) chat).phantomaddons$trimmedMessages();
        int first = -1, count = 0;
        for (int i = 0; i < trimmed.size(); i++) {
            int marker = markerOf(trimmed.get(i).content());
            if (marker >= 0 && marker >> 8 == card.id) {
                if (first < 0) first = i;
                count++;
            } else if (first >= 0) {
                break;
            }
        }
        if (first < 0) return;
        List<GuiMessage.Line> replacement = new ArrayList<>(lines.size());
        for (int i = lines.size() - 1; i >= 0; i--)
            replacement.add(new GuiMessage.Line(card.message, lines.get(i), i == lines.size() - 1));
        for (int i = 0; i < count; i++) trimmed.remove(first);
        trimmed.addAll(first, replacement);
        chat.scrollChat(0);
    }

    public static void animate(ChatComponent component) {
        chat = component;
        if (Minecraft.getInstance().gui.screen() instanceof ChatScreen)
            openHeight = ((ChatComponentAccessor) (Object) component).phantomaddons$height();
        if (CARDS.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Card card : CARDS.values()) {
            if (card.animStart == 0) continue;
            float t = Math.min(1f, (now - card.animStart) / (float) ANIM_MS);
            float eased = 1f - (1f - t) * (1f - t) * (1f - t);
            int target = card.collapsed ? 1 : card.fullLines.size();
            int lines = Math.max(1, Math.round(card.animFrom + (target - card.animFrom) * eased));
            if (t >= 1f) {
                card.animStart = 0;
                card.shown = card.collapsed ? 1 : card.lines;
                showLines(card, split(card.message));
                card.message = null;
                card.fullLines = null;
            } else if (lines != card.shown) {
                card.shown = lines;
                showLines(card, card.fullLines.subList(0, Math.min(lines, card.fullLines.size())));
            }
        }
    }

    // ── Drawing ───────────────────────────────────────────────────────────────

    private static final class Visible {
        int top = Integer.MAX_VALUE, bottom = Integer.MIN_VALUE;   // the drawn lines' span
        int cardTop;                                               // where the card's first line would be
        float opacity;
        final Matrix3x2f pose = new Matrix3x2f();                  // as those lines were drawn
    }

    private static final Map<Integer, Visible> VISIBLE = new LinkedHashMap<>();

    private record Placed(Card card, int cardTop, int top, int bottom, Matrix3x2f pose) {}
    private static final List<Placed> PLACED = new ArrayList<>();
    private static long placedAt;   // a chat mod can stop drawing the chat, leaving nothing there to click

    public static void noteLine(GuiGraphicsExtractor g, int y, float opacity, FormattedCharSequence line) {
        if (CARDS.isEmpty() || opacity < 0.05f) return;
        int marker = markerOf(line);
        if (marker < 0) return;
        int id = marker >> 8, index = marker & 0xFF;
        Card card = CARDS.get(id);
        if (card == null) return;
        Visible v = VISIBLE.computeIfAbsent(id, k -> new Visible());
        v.top = Math.min(v.top, y);
        v.bottom = Math.max(v.bottom, y + card.lineHeight);
        v.cardTop = y - index * card.lineHeight;
        v.opacity = Math.max(v.opacity, opacity);
        v.pose.set(g.pose());
    }

    public static void discard() { VISIBLE.clear(); }

    public static void flush(ChatCardView view) {
        PLACED.clear();
        if (VISIBLE.isEmpty()) return;
        GuiGraphicsExtractor g = view.phantomaddons$graphics();
        boolean focused = view.phantomaddons$focused();
        boolean chatOpen = focused && Minecraft.getInstance().gui.screen() instanceof ChatScreen;
        placedAt = System.currentTimeMillis();
        float textOpacity = (float) (Minecraft.getInstance().options.chatOpacity().get() * 0.9 + 0.1);
        for (var e : VISIBLE.entrySet()) {
            Card card = CARDS.get(e.getKey());
            if (card == null) continue;
            Visible v = e.getValue();
            boolean animating = card.animStart != 0;
            int top = v.top, bottom = v.bottom;
            if (!focused) {
                top = v.cardTop;
                bottom = v.cardTop + card.shown * card.lineHeight;
                float left = (float) Math.sqrt(Math.min(1f, v.opacity / textOpacity));
                top = bottom - Math.round((bottom - top) * left);
            }
            if (bottom <= top) continue;

            int mx = -10000, my = -10000;
            if (chatOpen && !card.collapsed && !animating) {
                var local = new Matrix3x2f(v.pose).invert().transformPosition(
                        (float) view.phantomaddons$globalX(), (float) view.phantomaddons$globalY(), new org.joml.Vector2f());
                if (local.x >= PAD && local.x < PAD + card.width && local.y >= top && local.y < bottom) {
                    mx = Math.round((local.x - PAD) / card.scale);
                    my = Math.round((local.y - v.cardTop) / card.scale);
                }
            }
            var pose = g.pose();
            pose.pushMatrix();
            pose.set(v.pose);
            g.enableScissor(0, top, PAD + card.width + PAD, bottom);
            try {
                pose.translate(PAD, v.cardTop);
                if (card.collapsed && !animating) {
                    PvScreen.renderCardBar(g, card.name, card.width, card.lineHeight, card.pageName());
                } else {
                    pose.scale(card.scale, card.scale);
                    card.host().renderCard(g, card.key, VIRTUAL_W, Math.round(card.lines * card.lineHeight / card.scale), mx, my,
                            view.phantomaddons$globalX(), view.phantomaddons$globalY());
                }
            } catch (RuntimeException ex) {
                PhantomAddons.LOGGER.error("[ChatCards] drawing card {} failed", e.getKey(), ex);
            } finally {
                g.disableScissor();
                pose.popMatrix();
            }
            PLACED.add(new Placed(card, v.cardTop, top, bottom, new Matrix3x2f(v.pose)));
        }
        VISIBLE.clear();
    }

    public static boolean click(double x, double y, boolean doubleClick) {
        if (System.currentTimeMillis() - placedAt > 500) return false;
        for (Placed p : PLACED) {
            var local = new Matrix3x2f(p.pose).invert().transformPosition((float) x, (float) y, new org.joml.Vector2f());
            if (local.x >= PAD && local.x < PAD + p.card.width && local.y >= p.top && local.y < p.bottom) {
                if (!p.card.collapsed && p.card.animStart == 0
                        && p.card.host().cardClick(Math.round((local.x - PAD) / p.card.scale), Math.round((local.y - p.cardTop) / p.card.scale)))
                    return true;
                if (doubleClick) toggle(p.card);
                return true;
            }
        }
        return false;
    }
}
