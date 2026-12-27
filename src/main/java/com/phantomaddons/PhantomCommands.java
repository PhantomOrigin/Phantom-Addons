package com.phantomaddons;

import com.phantomaddons.features.TrackerImport;
import com.phantomaddons.features.misckuudra.ShitterList;
import com.phantomaddons.features.misckuudra.chesttracking.ChestTracker;
import com.phantomaddons.features.misckuudra.profile.KuudraProfileScreen;
import com.phantomaddons.features.misckuudra.profittracker.ProfitHud;
import com.phantomaddons.features.misckuudra.profittracker.ProfitStore;
import com.phantomaddons.features.pv.PvNameBook;
import com.phantomaddons.features.slayers.SlayerPbs;
import com.phantomaddons.features.slayers.SlayerTrackerListScreen;
import com.phantomaddons.phase.KuudraPhaseTracker;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PhantomCommands {

    private static final String PREFIX = "§f[PhantomAddons]§r ";
    private static final String[] TIER_NAMES  = {"", "Normal", "Hot", "Burning", "Fiery", "Infernal"};
    private static final String[] SPLIT_NAMES = {"Supplies", "Build", "Eaten", "Stun", "DPS", "Skip", "Boss"};

    private static final KuudraPhaseTracker.Phase[] PHASE_BY_NUMBER = {
            KuudraPhaseTracker.Phase.NONE,      // 0
            KuudraPhaseTracker.Phase.SUPPLIES,  // 1
            KuudraPhaseTracker.Phase.BUILD,     // 2
            KuudraPhaseTracker.Phase.EATEN,     // 3
            KuudraPhaseTracker.Phase.STUN,      // 4
            KuudraPhaseTracker.Phase.DPS,       // 5
            KuudraPhaseTracker.Phase.SKIP,      // 6
            KuudraPhaseTracker.Phase.BOSS,      // 7
            KuudraPhaseTracker.Phase.END,       // 8
            KuudraPhaseTracker.Phase.KILL,      // 9
            KuudraPhaseTracker.Phase.DEATH,     // 10
    };
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String[] PARTY_CMD_HELP = {
            "§b!w§7, §b!warp §7— party warp",
            "§b!allinv§7, §b!allinvite §7— toggle all invite",
            "§b!inv§7, §b!invite §7<player> — invite a player to the party",
            "§b!pt§7, §b!ptme §7[player] — transfer party leadership (to you if no player given)",
            "§b!t1§7 - §b!t5 §7— join that Kuudra tier's instance",
            "§b!k§7, §b!kick §7<player> — kick a player from the party",
            "§b!chests §7— announce this session's chest completion count",
            "§b!dt §7— temporarily disable Auto Requeue",
            "§b!undt §7— re-enable Auto Requeue",
            "§b!pb §7— announce your PB for the highest tier played",
            "§b!avg§7, §b!average §7[session|total|party] — announce average run time",
    };

    private static final String[] SLASH_CMD_HELP = {
            "§e/phantom pb §7— show all your Kuudra tier PBs",
            "§e/phantom chests §7— show current chest count",
            "§e/phantom resetchesttracker §7— reset the chest counter to 0 until it syncs from DungeonHub again",
            "§e/phantom tracker reset §7— reset the all-time profit tracker",
            "§e/phantom edittrackers §7— pick any slayer tracker and edit its drops and coins",
            "§e/phantom slayerpb §7[reset] — show or clear your slayer PBs",
            "§e/phantom profile §7— choose which SkyBlock profile gets your stats from before profiles, or undo it",
            "§e/phantom importtrackers §7— add all-time slayer totals from SkyHanni or Kuudra totals from IQ",
            "§e/phantom shitter add|remove|list §7<name> — manage the shitter list",
            "§e/phantom setpb §7[tier] [data] — open the PB editor / set a PB manually",
            "§e/phantom phase §7<0-10>|reset — §c[dev]§7 dev tool to view features for a specific phase",
            "§e/phantom pv resetprompt §7— §c[dev]§7 show the new profile viewer popup again",
            "§e/phantom getpingvals §7— §c[dev]§7 show what each Ping Mode estimates your lowest ping as",
            "§e/phantom debugglow §7— §c[dev]§7 toggle a 0xFE-alpha outline on size 30 slimes, to test other mods that use that marker",
            "§e/t1 §7- §e/t5 §7— join that Kuudra tier's instance directly",
            "§e/kuudra §7[name] — open the Kuudra profile viewer",
    };

    private PhantomCommands() {}

    private static String pingText(int ms) { return ms > 0 ? ms + "ms" : "§7none yet"; }

    private static void showPingValues(FabricClientCommandSource src) {
        var active = PhantomConfig.getPingMode();
        String mark = " §a< in use";
        src.sendFeedback(Component.literal(PREFIX + "§e[DEV] Lowest ping estimates"));
        src.sendFeedback(Component.literal("§7Set Lowest: §f" + pingText(com.phantomaddons.utils.PingSource.setValue())
                + (active == PhantomConfig.PingMode.SET ? mark : "")));
        src.sendFeedback(Component.literal("§7Predict Lowest: §f" + pingText(com.phantomaddons.utils.PingSource.predictedValue())
                + " §8(" + com.phantomaddons.utils.PingSource.sampleCount() + " readings, lowest " + pingText(com.phantomaddons.utils.PingSource.lowestSample()) + "§8)"
                + (active == PhantomConfig.PingMode.PREDICT ? mark : "")));
        src.sendFeedback(Component.literal("§7Current Ping: §f" + pingText(com.phantomaddons.utils.PingSource.currentValue())
                + (active == PhantomConfig.PingMode.CURRENT ? mark : "")));
        src.sendFeedback(Component.literal("§7Used right now: §f" + pingText(com.phantomaddons.utils.PingSource.get())));
    }

    private static boolean requireDeveloperFeatures(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx) {
        if (PhantomConfig.isDeveloperFeaturesEnabled()) return true;
        ctx.getSource().sendFeedback(Component.literal(PREFIX + "§cDeveloper Features is disabled (About tab)."));
        return false;
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
                dispatcher.register(
                        ClientCommands.literal("phantom")
                                .then(ClientCommands.literal("phase")
                                        .then(ClientCommands.argument("number",
                                                        IntegerArgumentType.integer(0, 10))
                                                .executes(ctx -> {
                                                    if (!requireDeveloperFeatures(ctx)) return 0;
                                                    int n = IntegerArgumentType.getInteger(ctx, "number");
                                                    forcePhase(PHASE_BY_NUMBER[n]);
                                                    return 1;
                                                })
                                        )
                                        .then(ClientCommands.literal("reset")
                                                .executes(ctx -> {
                                                    if (!requireDeveloperFeatures(ctx)) return 0;
                                                    forcePhase(KuudraPhaseTracker.Phase.NONE);
                                                    return 1;
                                                })
                                        )
                                )
                                .then(ClientCommands.literal("help")
                                        .executes(ctx -> { showHelp(); return 1; })
                                )
                                .then(ClientCommands.literal("sounds")
                                        .executes(ctx -> { PhantomAddons.openManagerNextTick(com.phantomaddons.features.miscskyblock.AudioVisualTweaks.Kind.SOUNDS); return 1; })
                                )
                                .then(ClientCommands.literal("particles")
                                        .executes(ctx -> { PhantomAddons.openManagerNextTick(com.phantomaddons.features.miscskyblock.AudioVisualTweaks.Kind.PARTICLES); return 1; })
                                )
                                .then(ClientCommands.literal("changelog")
                                        .executes(ctx -> { com.phantomaddons.gui.ChangelogManager.openNow(); return 1; })
                                )
                                .then(ClientCommands.literal("pv")
                                        .then(ClientCommands.literal("resetprompt")
                                                .executes(ctx -> {
                                                    if (!requireDeveloperFeatures(ctx)) return 0;
                                                    PhantomConfig.setPvPromptAnswered(false);
                                                    ctx.getSource().sendFeedback(Component.literal(
                                                            PREFIX + "§e[DEV] Profile viewer prompt reset — it shows on the next /pv"
                                                                    + " unless the viewer is enabled and has been opened before."));
                                                    return 1;
                                                })
                                        )
                                )
                                .then(ClientCommands.literal("debugglow")
                                        .executes(ctx -> {
                                            if (!requireDeveloperFeatures(ctx)) return 0;
                                            boolean on = com.phantomaddons.features.slayers.DebugGlow.toggle();
                                            ctx.getSource().sendFeedback(Component.literal(
                                                    PREFIX + "§e[DEV] Size 30 slime debug glow " + (on ? "§aon" : "§coff")));
                                            return 1;
                                        })
                                )
                                .then(ClientCommands.literal("getpingvals")
                                        .executes(ctx -> {
                                            if (!requireDeveloperFeatures(ctx)) return 0;
                                            showPingValues(ctx.getSource());
                                            return 1;
                                        })
                                )
                                .then(ClientCommands.literal("pb")
                                        .executes(ctx -> { showAllPbs(); return 1; })
                                )
                                .then(ClientCommands.literal("chests")
                                        .executes(ctx -> { printChests(); return 1; })
                                )
                                .then(ClientCommands.literal("resetchesttracker")
                                        .executes(ctx -> {
                                            ChestTracker.resetCounter();
                                            ctx.getSource().sendFeedback(Component.literal(
                                                    PREFIX + "§aChest tracker reset to 0. It will update again from the DungeonHub tab list."));
                                            return 1;
                                        })
                                )
                                .then(ClientCommands.literal("edittrackers")
                                        .executes(ctx -> { SlayerTrackerListScreen.open(); return 1; })
                                )
                                .then(ClientCommands.literal("slayerpb")
                                        .executes(ctx -> {
                                            var lines = SlayerPbs.lines();
                                            ctx.getSource().sendFeedback(Component.literal(PREFIX
                                                    + (lines.isEmpty() ? "§7No slayer PBs yet" : "§eSlayer PBs")));
                                            for (String line : lines) ctx.getSource().sendFeedback(Component.literal(line));
                                            return 1;
                                        })
                                        .then(ClientCommands.literal("reset")
                                                .executes(ctx -> {
                                                    SlayerPbs.reset();
                                                    ctx.getSource().sendFeedback(Component.literal(PREFIX + "§aSlayer PBs reset."));
                                                    return 1;
                                                })
                                        )
                                )
                                .then(ClientCommands.literal("profile")
                                        .executes(ctx -> { com.phantomaddons.utils.ProfilePrompt.ask(); return 1; })
                                        .then(ClientCommands.literal("yes")
                                                .executes(ctx -> { com.phantomaddons.utils.ProfilePrompt.yes(); return 1; }))
                                        .then(ClientCommands.literal("no")
                                                .executes(ctx -> { com.phantomaddons.utils.ProfilePrompt.no(); return 1; }))
                                        .then(ClientCommands.literal("undo")
                                                .executes(ctx -> { com.phantomaddons.utils.ProfilePrompt.undo(); return 1; }))
                                )
                                .then(ClientCommands.literal("importtrackers")
                                        .executes(ctx -> { TrackerImport.offer(); return 1; })
                                        .then(ClientCommands.literal("decline")
                                                .then(ClientCommands.literal("skyhanni")
                                                        .executes(ctx -> { TrackerImport.declineSkyHanni(); return 1; })
                                                )
                                                .then(ClientCommands.literal("iq")
                                                        .executes(ctx -> { TrackerImport.declineIq(); return 1; })
                                                )
                                        )
                                        .then(ClientCommands.literal("iq")
                                                .executes(ctx -> { TrackerImport.iq(); return 1; })
                                        )
                                        .then(ClientCommands.literal("skyhanni")
                                                .then(ClientCommands.argument("profile", StringArgumentType.word())
                                                        .executes(ctx -> {
                                                            TrackerImport.skyHanni(StringArgumentType.getString(ctx, "profile"));
                                                            return 1;
                                                        })
                                                )
                                        )
                                )
                                .then(ClientCommands.literal("tracker")
                                        .then(ClientCommands.literal("reset")
                                                .executes(ctx -> {
                                                    ProfitStore.resetAllTime();
                                                    Minecraft mc = Minecraft.getInstance();
                                                    if (mc.player != null) {
                                                        mc.player.sendSystemMessage(Component.literal(
                                                                PREFIX + "§aAll-time profit tracker reset."));
                                                    }
                                                    return 1;
                                                })
                                        )
                                )
                                .then(ClientCommands.literal("force")
                                        .then(ClientCommands.literal("tracker")
                                                .executes(ctx -> {
                                                    if (!requireDeveloperFeatures(ctx)) return 0;
                                                    boolean on = PhantomConfig.toggleProfitTrackerForced();
                                                    Minecraft mc = Minecraft.getInstance();
                                                    if (mc.player != null) {
                                                        mc.player.sendSystemMessage(Component.literal(
                                                                PREFIX + "§eProfit tracker force "
                                                                        + (on ? "§aenabled" : "§cdisabled") + "§r"
                                                                        + (on ? " §7(showing regardless of location)" : "")));
                                                    }
                                                    return 1;
                                                })
                                        )
                                )
                                .then(ClientCommands.literal("shitter")
                                        .then(ClientCommands.literal("add")
                                                .then(ClientCommands.argument("name",
                                                                StringArgumentType.word())
                                                        .executes(ctx -> {
                                                            shitterAdd(StringArgumentType.getString(ctx, "name"));
                                                            return 1;
                                                        })
                                                )
                                        )
                                        .then(ClientCommands.literal("remove")
                                                .then(ClientCommands.argument("name",
                                                                StringArgumentType.word())
                                                        .executes(ctx -> {
                                                            shitterRemove(StringArgumentType.getString(ctx, "name"));
                                                            return 1;
                                                        })
                                                )
                                        )
                                        .then(ClientCommands.literal("list")
                                                .executes(ctx -> { shitterList(); return 1; })
                                        )
                                )
                                .then(ClientCommands.literal("setpb")
                                        .executes(ctx -> { openPbEditor(5); return 1; })
                                        .then(ClientCommands.argument("tier",
                                                        IntegerArgumentType.integer(1, 5))
                                                .executes(ctx -> {
                                                    openPbEditor(IntegerArgumentType.getInteger(ctx, "tier"));
                                                    return 1;
                                                })
                                                .then(ClientCommands.argument("data",
                                                                StringArgumentType.greedyString())
                                                        .executes(ctx -> {
                                                            int tier = IntegerArgumentType.getInteger(ctx, "tier");
                                                            String data = StringArgumentType.getString(ctx, "data");
                                                            parsePbCommand(tier, data);
                                                            return 1;
                                                        })
                                                )
                                        )
                                )
                );

                for (int t = 1; t <= 5; t++) {
                    final String instance = TIER_INSTANCES[t - 1];
                    dispatcher.register(
                            ClientCommands.literal("t" + t)
                                    .executes(ctx -> { joinInstance(instance); return 1; })
                    );
                }

                forceRemoveRootChild(dispatcher, "kuudra");

                dispatcher.register(
                        ClientCommands.literal("kuudra")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    if (mc.player != null) openProfile(mc.player.getName().getString());
                                    return 1;
                                })
                                .then(ClientCommands.argument("name", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(PvNameBook.suggestions(), builder))
                                        .executes(ctx -> {
                                            openProfile(StringArgumentType.getString(ctx, "name"));
                                            return 1;
                                        })
                                )
                );
        });
    }

    private static Field childrenField;
    private static Field literalsField;
    private static Field argumentsField;

    @SuppressWarnings("unchecked")
    private static void forceRemoveRootChild(CommandDispatcher<FabricClientCommandSource> dispatcher, String name) {
        try {
            if (childrenField == null) {
                childrenField = CommandNode.class.getDeclaredField("children");
                childrenField.setAccessible(true);
                literalsField = CommandNode.class.getDeclaredField("literals");
                literalsField.setAccessible(true);
                argumentsField = CommandNode.class.getDeclaredField("arguments");
                argumentsField.setAccessible(true);
            }
            RootCommandNode<FabricClientCommandSource> root = dispatcher.getRoot();
            Map<String, CommandNode<FabricClientCommandSource>> children =
                    (Map<String, CommandNode<FabricClientCommandSource>>) childrenField.get(root);
            Map<String, Object> literals = (Map<String, Object>) literalsField.get(root);
            Map<String, Object> arguments = (Map<String, Object>) argumentsField.get(root);

            String match = null;
            for (String key : children.keySet()) {
                if (key.equalsIgnoreCase(name)) {
                    match = key;
                    break;
                }
            }
            if (match != null) {
                children.remove(match);
                literals.remove(match);
                arguments.remove(match);
            }
        } catch (ReflectiveOperationException e) {
            PhantomAddons.LOGGER.warn("[PhantomCommands] Failed to force-clear conflicting '{}' command node: {}", name, e.toString());
        }
    }

    private static final String[] TIER_INSTANCES = {
            "KUUDRA_NORMAL", "KUUDRA_HOT", "KUUDRA_BURNING", "KUUDRA_FIERY", "KUUDRA_INFERNAL"
    };

    private static void joinInstance(String instance) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        mc.execute(() -> mc.getConnection().sendCommand("joininstance " + instance));
    }

    private static void printChests() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        int total   = ChestTracker.getTotal();
        int success = ChestTracker.getSuccess();
        int fail    = ChestTracker.getFail();
        int left    = Math.max(0, 60 - total);

        mc.player.sendSystemMessage(Component.literal(PREFIX + String.format(
                "§eChests: §f%d/60 §7(%d:%d) §7| §f%d runs left", total, success, fail, left)));
    }

    private static void showHelp() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        mc.player.sendSystemMessage(Component.literal(PREFIX + "§eParty Chat Commands §7(typed by any party member; requires Party Commands enabled):"));
        for (String line : PARTY_CMD_HELP) {
            mc.player.sendSystemMessage(Component.literal(PREFIX + line));
        }
        mc.player.sendSystemMessage(Component.literal(PREFIX + "§eSlash Commands:"));
        for (String line : SLASH_CMD_HELP) {
            mc.player.sendSystemMessage(Component.literal(PREFIX + line));
        }
    }

    private static void showAllPbs() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        mc.player.sendSystemMessage(Component.literal(PREFIX + "§eKuudra PBs §7(hover for details)"));

        for (int tier = 5; tier >= 1; tier--) {
            PhantomConfig.PbRecord record = PhantomConfig.getPbRecord(tier);

            String tierLabel = "§b T" + tier + " §7(" + TIER_NAMES[tier] + ")§r: ";
            String timeLabel = (record != null && record.totalTime < 9999)
                    ? "§a" + PhantomConfig.formatTime(record.totalTime)
                    : "§8No PB";

            MutableComponent line = Component.literal(PREFIX + tierLabel + timeLabel);

            if (record != null && record.totalTime < 9999) {
                final PhantomConfig.PbRecord r = record;
                final int t = tier;
                line = line.withStyle(style ->
                        style.withHoverEvent(new HoverEvent.ShowText(buildTooltip(t, r))));
            }

            mc.player.sendSystemMessage(line);
        }
    }

    private static Component buildTooltip(int tier, PhantomConfig.PbRecord record) {
        MutableComponent t = Component.literal("§e" + TIER_NAMES[tier] + " Tier PB:\n");
        t.append(Component.literal("§fTime: §a" + PhantomConfig.formatTime(record.totalTime) + "\n"));

        if (record.dateMs > 0) {
            LocalDateTime date = LocalDateTime.ofEpochSecond(
                    record.dateMs / 1000, 0, ZoneOffset.UTC);
            t.append(Component.literal("§fDate: §7" + date.format(DATE_FMT) + "\n"));
        }

        if (record.splits != null && record.splits.length == 7) {
            t.append(Component.literal("\n§ePhases:\n"));
            for (int i = 0; i < 7; i++) {
                String val = record.splits[i] < 9999
                        ? PhantomConfig.formatTime(record.splits[i]) : "—";
                t.append(Component.literal("§7 - " + SPLIT_NAMES[i] + ": §f" + val + "\n"));
            }
        }

        if (record.supplies != null && !record.supplies.isEmpty()) {
            t.append(Component.literal("\n§eSupplies:\n"));
            List<PhantomConfig.PlayerTime> sorted = new ArrayList<>(record.supplies);
            sorted.sort((a, b) -> Double.compare(a.time, b.time));
            for (int i = 0; i < sorted.size(); i++) {
                PhantomConfig.PlayerTime pt = sorted.get(i);
                t.append(Component.literal("§7 #" + (i + 1) + " §f" + pt.player
                        + " §7" + PhantomConfig.formatTime(pt.time) + "\n"));
            }
        }

        if (record.freshes != null && !record.freshes.isEmpty()) {
            t.append(Component.literal("\n§eFresh:\n"));
            List<PhantomConfig.PlayerTime> sorted = new ArrayList<>(record.freshes);
            sorted.sort((a, b) -> Double.compare(a.time, b.time));
            for (PhantomConfig.PlayerTime pt : sorted) {
                t.append(Component.literal("§7 - §f" + pt.player
                        + " §7" + PhantomConfig.formatTime(pt.time) + "\n"));
            }
        }

        return t;
    }

    private static void shitterAdd(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean added = ShitterList.add(name);
        mc.player.sendSystemMessage(Component.literal(PREFIX +
                (added ? "§c" + name + " §7added to the shitter list."
                       : "§7" + name + " is already on the shitter list.")));
    }

    private static void shitterRemove(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean removed = ShitterList.remove(name);
        mc.player.sendSystemMessage(Component.literal(PREFIX +
                (removed ? "§a" + name + " §7removed from the shitter list."
                         : "§7" + name + " isn't on the shitter list.")));
    }

    private static void shitterList() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        List<String> names = ShitterList.getNames();
        if (names.isEmpty()) {
            mc.player.sendSystemMessage(Component.literal(PREFIX + "§7Shitter list is empty."));
            return;
        }
        mc.player.sendSystemMessage(Component.literal(
                PREFIX + "§cShitter List §7(" + names.size() + "): §f" + String.join("§7, §f", names)));
    }

    private static void openProfile(String name) {
        if (!PhantomConfig.isProfileViewerEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        PvNameBook.noteViewed(name);
        if (PhantomConfig.isPvEnabled()) {
            java.util.UUID uuid = mc.player != null && name.equalsIgnoreCase(mc.player.getGameProfile().name())
                    ? mc.player.getUUID() : null;
            mc.execute(() -> mc.gui.setScreen(new com.phantomaddons.features.pv.PvScreen(name, uuid,
                    com.phantomaddons.features.pv.PvScreen.PAGE_KUUDRA)));
            return;
        }
        mc.execute(() -> mc.gui.setScreen(new KuudraProfileScreen(List.of(name))));
    }

    private static void openPbEditor(int tier) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.gui.setScreen(new PbEditorScreen(mc.gui.screen(), tier)));
    }

    private static void forcePhase(KuudraPhaseTracker.Phase phase) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        KuudraPhaseTracker.forcePhase(phase);
        mc.player.sendSystemMessage(Component.literal(
                PREFIX + "§e[DEV] Phase forced to §b" + phase.name()));
    }

    private static void parsePbCommand(int tier, String raw) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        String[] quickParts = raw.trim().split("\\s+");
        if (quickParts.length == 1) {
            try {
                double time = Double.parseDouble(quickParts[0]);
                PhantomConfig.PbRecord record = new PhantomConfig.PbRecord();
                record.totalTime = time;
                record.dateMs    = System.currentTimeMillis();
                PhantomConfig.setPbRecord(tier, record);
                mc.player.sendSystemMessage(Component.literal(
                        PREFIX + "§aT" + tier + " PB set: " + PhantomConfig.formatTime(time) + " §7(no run data)"));
                return;
            } catch (NumberFormatException ignored) {
            }
        }

        try {
            String[] parts = raw.trim().split("\\s+");
            int i = 0;

            double total = Double.parseDouble(parts[i++]);

            double[] splits = new double[7];
            for (int s = 0; s < 7; s++) splits[s] = Double.parseDouble(parts[i++]);

            long dateMs = 0;
            int dateStart = parts.length - 6;
            if (dateStart >= i) {
                try {
                    int year  = Integer.parseInt(parts[dateStart]);
                    int month = Integer.parseInt(parts[dateStart + 1]);
                    int day   = Integer.parseInt(parts[dateStart + 2]);
                    int hour  = Integer.parseInt(parts[dateStart + 3]);
                    int min   = Integer.parseInt(parts[dateStart + 4]);
                    int sec   = Integer.parseInt(parts[dateStart + 5]);
                    dateMs = LocalDateTime.of(year, month, day, hour, min, sec)
                            .toEpochSecond(ZoneOffset.UTC) * 1000L;
                } catch (Exception ex) {
                    dateStart = parts.length;
                }
            } else {
                dateStart = parts.length;
            }

            List<PhantomConfig.PlayerTime> supplies = new ArrayList<>();
            List<PhantomConfig.PlayerTime> freshes  = new ArrayList<>();
            int supplyCount = 0;
            while (i < dateStart - 1) {
                String player = parts[i++];
                double time   = Double.parseDouble(parts[i++]);
                if (supplyCount < 6) { supplies.add(new PhantomConfig.PlayerTime(player, time)); supplyCount++; }
                else                 { freshes.add(new PhantomConfig.PlayerTime(player, time)); }
            }

            PhantomConfig.PbRecord record = new PhantomConfig.PbRecord();
            record.totalTime = total;
            record.splits    = splits;
            record.dateMs    = dateMs > 0 ? dateMs : System.currentTimeMillis();
            record.supplies  = supplies;
            record.freshes   = freshes;

            PhantomConfig.setPbRecord(tier, record);

            mc.player.sendSystemMessage(Component.literal(
                    PREFIX + "§aT" + tier + " PB set: "
                            + PhantomConfig.formatTime(total)));

        } catch (Exception e) {
            mc.player.sendSystemMessage(Component.literal(
                    PREFIX + "§cError: " + e.getMessage() + "\n"
                            + "§7Usage: /phantom setpb <tier> <total> <s1>..<s7> "
                            + "[player time]... <yyyy MM dd HH mm ss>"));
        }
    }
}