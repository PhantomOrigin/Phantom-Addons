package com.phantomaddons;

import com.phantomaddons.utils.TextUtil;
import com.phantomaddons.gui.PhantomScreen;
import com.phantomaddons.features.build.AnnounceFresh;
import com.phantomaddons.features.stundps.AutoGFS;
import com.phantomaddons.features.misckuudra.AutoRequeue;
import com.phantomaddons.features.build.buildprogress.BuildProgressHud;
import com.phantomaddons.features.build.buildprogress.BuildProgressTracker;
import com.phantomaddons.features.stundps.FastDpsWarning;
import com.phantomaddons.features.misckuudra.HollowWandAnnouncer;
import com.phantomaddons.features.stundps.MountTimerHud;
import com.phantomaddons.features.misckuudra.PartyCommands;
import com.phantomaddons.features.miscskyblock.PearlRefill;
import com.phantomaddons.features.misckuudra.PickoblockManager;
import com.phantomaddons.features.misckuudra.ShopKeybinds;
import com.phantomaddons.features.supplies.SlotBlocker;
import com.phantomaddons.features.misckuudra.NotificationHud;
import com.phantomaddons.features.misckuudra.splits.KuudraSplitTimer;
import com.phantomaddons.features.supplies.CratePriority;
import com.phantomaddons.features.supplies.nopre.NoPreAnnounce;
import com.phantomaddons.features.supplies.SupplyProgressHud;
import com.phantomaddons.features.supplies.SupplyWaypointTracker;
import com.phantomaddons.features.supplies.SupplyTracker;
import com.phantomaddons.features.supplies.pearlwaypoints.PearlTitleHud;
import com.phantomaddons.features.supplies.pearlwaypoints.PearlTitleListener;
import com.phantomaddons.logging.GiantYLogger;
import com.phantomaddons.logging.KuudraStationaryLogger;
import com.phantomaddons.logging.PhaseLogAppender;
import com.phantomaddons.logging.PhaseLogger;
import com.phantomaddons.phase.KuudraPhaseTracker;
import com.phantomaddons.utils.Phase2BuildTracker;
import com.phantomaddons.utils.RoleManager;
import com.phantomaddons.features.customisation.lava.LavaRenderInit;
import com.phantomaddons.features.supplies.doublepearl.DoublePearlCoords;
import com.phantomaddons.features.supplies.nopre.NoPre;
import com.phantomaddons.features.supplies.pearlwaypoints.PearlWaypointManager;
import com.phantomaddons.features.boss.SoloDetector;
import com.phantomaddons.features.boss.KuudraDirectionHud;
import com.phantomaddons.features.boss.rend.RendDamage;
import com.phantomaddons.features.stundps.CannonAutoClose;
import com.phantomaddons.features.loadouts.WardrobeKeybinds;
import com.phantomaddons.utils.KuudraTierDetector;
import com.phantomaddons.features.misckuudra.chesttracking.ChestTracker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import com.phantomaddons.features.misckuudra.chesttracking.TabListChestSync;
import com.phantomaddons.features.dungeons.DungeonsGfs;
import com.phantomaddons.features.misckuudra.splits.SplitHud;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PhantomAddons implements ClientModInitializer {

    public static final Logger LOGGER = LoggerFactory.getLogger("phantomaddons");

    private static boolean openGuiNextTick = false;
    private static com.phantomaddons.features.miscskyblock.AudioVisualTweaks.Kind openManagerKind = null;

    public static void openManagerNextTick(com.phantomaddons.features.miscskyblock.AudioVisualTweaks.Kind kind) {
        openManagerKind = kind;
        openGuiNextTick = true;
    }
    private static boolean openGuiKeyPrevDown = false;

    @Override
    public void onInitializeClient() {
        DataFeatures.registerDevTools();
        LOGGER.info("PhantomAddons initialised");

        org.apache.logging.log4j.core.Logger rootLogger =
                (org.apache.logging.log4j.core.Logger) LogManager.getRootLogger();
        PhaseLogAppender appender = new PhaseLogAppender();
        appender.start();
        rootLogger.addAppender(appender);

        UpdateChecker.cleanupLeftoverJars();
        PhantomConfig.load();
        com.phantomaddons.features.customisation.VisualWords.load();
        com.phantomaddons.features.misckuudra.ShitterList.load();
        com.phantomaddons.features.customisation.DonatorNames.init();
        PickoblockManager.init();
        com.phantomaddons.gui.ChangelogManager.register();
        MountTimerHud.register();

        KuudraPhaseTracker.init();
        //? if >=26.2
        LevelRenderDispatch.register();

        registerElleFilter();
        registerChatEvents();
        registerCommands();
        registerConnectionEvents();
        registerTickEvents();
        {
            var nativeLava  = net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.get(net.minecraft.world.level.material.Fluids.LAVA);
            var nativeWater = net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.get(net.minecraft.world.level.material.Fluids.WATER);
            LavaRenderInit.init(nativeLava, nativeWater);
            net.fabricmc.fabric.api.client.rendering.v1.SpriteSourceRegistry.register(
                    com.phantomaddons.features.customisation.lava.LavaGreySource.ID,
                    com.phantomaddons.features.customisation.lava.LavaGreySource.CODEC);
        }
        ChestTracker.init();
        TabListChestSync.init();
        PearlRefill.register();
        CannonAutoClose.register();
        KuudraTierDetector.init();
        ShopKeybinds.register();
        WardrobeKeybinds.register();
        com.phantomaddons.utils.SoundRepeater.register();
        com.phantomaddons.features.miscskyblock.SlotBinds.register();
        FastDpsWarning.register();
        com.phantomaddons.features.stundps.DpsWaypoint.register();
        PartyCommands.register();
        com.phantomaddons.features.misckuudra.profile.PartyFinderProfileHook.register();
        AutoRequeue.register();
        KuudraSplitTimer.register();
        SplitHud.register();
        PhantomCommands.register();
        com.phantomaddons.utils.CommandCase.register();
        com.phantomaddons.features.pv.PvCommand.register();
        com.phantomaddons.features.pv.PvNameBook.register();
        com.phantomaddons.features.pv.ChatCards.register();
        com.phantomaddons.features.pv.ChatNameLinks.register();
        AutoGFS.register();
        UpdateChecker.register();
        UpdateChecker.checkOnStartup();
        SlotBlocker.register();
        com.phantomaddons.features.boss.AtomsplitBlocker.register();
        com.phantomaddons.features.boss.IchorRadiusTracker.register();
        KuudraDirectionHud.register();
        com.phantomaddons.features.boss.bonetiming.BoneTimingAssist.register();
        PearlTitleHud.register();
        com.phantomaddons.features.supplies.smoothcrate.SmoothCratePickupHud.register();
        com.phantomaddons.features.boss.backbone.BackboneProgressBarHud.register();
        com.phantomaddons.features.supplies.doublepearl.DoublePearlWarningHud.register();
        BuildProgressTracker.register();
        RendDamage.register();
        com.phantomaddons.features.boss.rend.RendPullAttribution.register();
        bossJumpBlockerRegister();
        SupplyProgressHud.register();
        BuildProgressHud.register();
        com.phantomaddons.features.build.StunReminder.register();
        com.phantomaddons.features.slayers.SlayerAlerts.register();
        com.phantomaddons.features.slayers.VampireFight.register();
        com.phantomaddons.features.slayers.SlayerTimer.register();
        com.phantomaddons.features.slayers.SlayerProfitHud.register();
        com.phantomaddons.features.slayers.DemonSpawnTimer.register();
        com.phantomaddons.features.slayers.BlazeAttunements.register();
        NotificationHud.register();
        com.phantomaddons.features.misckuudra.TuxedoWarning.register();
        com.phantomaddons.features.misckuudra.KickedTimerHud.register();
        com.phantomaddons.features.miscskyblock.HelperHuds.register();
        CratePriority.register();
        com.phantomaddons.features.supplies.tentaclewarn.TentacleGrabWarningHud.register();
        com.phantomaddons.features.supplies.tentaclereach.TentacleReachWarningHud.register();
        com.phantomaddons.features.boss.KuudraHpHud.register();
        com.phantomaddons.features.abilities.AbilityCooldowns.register();
        com.phantomaddons.features.abilities.AbilityHud.register();
        com.phantomaddons.features.mining.nucleus.NucleusRouteHelper.register();

        com.phantomaddons.features.misckuudra.profittracker.ProfitStore.load();
        com.phantomaddons.utils.SkyBlockProfile.register();
        com.phantomaddons.features.misckuudra.profittracker.ProfitHud.register();
        registerProfitTrackerPhaseListener();
    }

    private void registerProfitTrackerPhaseListener() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!PhantomConfig.isProfitTrackerEnabled()) return;
            com.phantomaddons.features.misckuudra.profittracker.PriceFetcher.fetchBazaarIfStale();
            com.phantomaddons.features.misckuudra.profittracker.PriceFetcher.fetchBinsIfStale();
        });
    }

    private static void registerChatEvents() {
        ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) -> {
            String raw = message.getString();
            String clean = TextUtil.stripColor(raw);
            if (isInSuppliesPhase()) NoPre.onChat(raw);
            NoPreAnnounce.onChat(raw);
            SupplyWaypointTracker.onChat(raw);
            DoublePearlCoords.onChat(raw);
            DungeonsGfs.onChat(raw);
            SoloDetector.onChat(raw);
            AnnounceFresh.onChat(raw);
            CratePriority.onChat(clean);
            handleSupplyNotifications(clean);
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            String raw = message.getString();
            String clean = TextUtil.stripColor(raw);
            if (!overlay && isInSuppliesPhase()) NoPre.onChat(raw);
            if (!overlay) NoPreAnnounce.onChat(raw);
            if (!overlay) DoublePearlCoords.onChat(raw);
            if (!overlay) com.phantomaddons.logging.SupplyInteractionLogger.onChat(raw);
            if (!overlay) com.phantomaddons.features.supplies.SupplyPullPredictor.onChat(raw);
            if (!overlay) com.phantomaddons.features.slayers.SlayerQuest.onChat(raw);
            if (!overlay) com.phantomaddons.features.slayers.SlayerProfit.onChat(message);
            DungeonsGfs.onChat(raw);
            SoloDetector.onChat(raw);
            if (!overlay) AnnounceFresh.onChat(raw);
            if (!overlay) CratePriority.onChat(clean);
            if (!overlay) handleSupplyNotifications(clean);
            if (overlay) com.phantomaddons.features.boss.mana.ManaTracker.onChat(clean);
            com.phantomaddons.features.misckuudra.HollowWandAnnouncer.onChat(clean, overlay);
            if (!overlay && TextUtil.hasNoColon(clean)
                    && clean.contains("A kick occurred in your connection, so you were put in the SkyBlock lobby!")
                    && PhantomConfig.isKickedNotificationEnabled()) {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                com.phantomaddons.features.misckuudra.KickedTimerHud.onKicked();
                PhantomConfig.playNotificationSound(PhantomConfig.SOUND_KICKED);
                if (mc.getConnection() != null)
                    mc.execute(() -> mc.getConnection().sendCommand("pc [Phantom] Kicked from Skyblock!"));
            }
        });
    }

    private static boolean isInSuppliesPhase() {
        return KuudraPhaseTracker.getPhase() == KuudraPhaseTracker.Phase.SUPPLIES;
    }

    private static boolean isNpreElleLine(String msg) {
        if (!TextUtil.isElleLine(msg)) return false;
        String lc = msg.toLowerCase();
        return lc.contains("head over to the main platform")
                || lc.contains("not again!");
    }

    private static String toLegacyString(net.minecraft.network.chat.Component comp) {
        StringBuilder sb = new StringBuilder();
        comp.visit((style, str) -> {
            net.minecraft.network.chat.TextColor tc = style.getColor();
            if (tc == null) {
                sb.append("§r");
            } else {
                int rgb = tc.getValue();
                for (net.minecraft.ChatFormatting cf : net.minecraft.ChatFormatting.values()) {
                    //? if <26.2 {
                    /*if (cf.isColor() && cf.getColor() != null && cf.getColor() == rgb) {
                        sb.append('§').append(cf.getChar());
                        break;
                    }
                    *///?} else {
                    net.minecraft.network.chat.TextColor legacy = net.minecraft.network.chat.TextColor.fromLegacyFormat(cf);
                    if (legacy != null && legacy.getValue() == rgb) {
                        sb.append(cf.toString());
                        break;
                    }
                    //?}
                }
            }
            if (Boolean.TRUE.equals(style.isBold())) sb.append("§l");
            sb.append(str);
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return sb.toString();
    }

    private static final java.util.regex.Pattern RANK_NAME_PATTERN =
            java.util.regex.Pattern.compile("^(.*?)\\s+recovered one of Elle's supplies!");

    private static void registerElleFilter() {
        ClientReceiveMessageEvents.ALLOW_GAME.register((text, overlay) -> {

            if (overlay) return true;

            String clean = TextUtil.stripColor(text.getString());

            if (isNpreElleLine(clean)) return true;

            if (PhantomConfig.isHideElleDialogueEnabled() && TextUtil.isElleLine(clean)) return false;

            if (PhantomConfig.isSupplyRecoveryMsgEnabled()) {
                com.phantomaddons.utils.ChatLine.Recovery recovery = com.phantomaddons.utils.ChatLine.recovered(clean);
                if (recovery != null && recovery.count() != null && clean.contains("one of Elle's supplies")) {
                    String playerName = recovery.name();
                    String countStr   = recovery.count();

                    String raw = toLegacyString(text);
                    java.util.regex.Matcher rm = RANK_NAME_PATTERN.matcher(raw);
                    String rawPrefix = rm.find() ? rm.group(1) : playerName;
                    rawPrefix = rawPrefix.replaceAll("§r$", "").stripTrailing();

                    SupplyTracker.onChat(raw);
                    double elapsed = KuudraSplitTimer.recordSupplyRecovery(playerName);

                    String timeStr;
                    String timeColor;
                    if (elapsed >= 0) {
                        timeStr   = String.format("%.2fs", elapsed);
                        timeColor = elapsed < 19 ? "§f"
                                  : elapsed < 24 ? "§b"
                                  : elapsed < 28 ? "§a"
                                  : "§c";
                    } else {
                        timeStr   = "?.??s";
                        timeColor = "§7";
                    }
                    String replacement = "§7[Phantom] " + rawPrefix + " §7recovered a supply in "
                            + timeColor + timeStr + "§7! (" + countStr + ")";

                    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                    mc.execute(() -> {
                        if (mc.player != null)
                            mc.player.sendSystemMessage(Component.literal(replacement));
                    });
                    return false;
                }
            }

            return true;
        });
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, ts) -> {
            String msg = TextUtil.stripColor(message.getString());
            if (isNpreElleLine(msg)) return true;
            return !(PhantomConfig.isHideElleDialogueEnabled() && TextUtil.isElleLine(msg));
        });
    }

    private void registerCommands() {
        var paPhase = net.minecraft.resources.Identifier.fromNamespaceAndPath("phantomaddons", "pa_override");
        ClientSendMessageEvents.MODIFY_COMMAND.addPhaseOrdering(paPhase, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
        ClientSendMessageEvents.MODIFY_COMMAND.register(paPhase, command -> {
            String[] parts = command.trim().split("\\s+", 2);
            if (!parts[0].equalsIgnoreCase("pa")) return command;
            return parts.length == 1 ? "phantom" : "phantom " + parts[1];
        });
        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> {
            if (command.trim().equalsIgnoreCase("pa")) {
                openGuiNextTick = true;
                return false; // cancel — don't send to server
            }
            return true;
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {

            dispatcher.register(ClientCommands.literal("phantom")
                    .executes(ctx -> { openGuiNextTick = true; return 1; }));
            var phantomRoot = dispatcher.getRoot().getChild("phantom");
            dispatcher.register(ClientCommands.literal("pa")
                    .executes(ctx -> { openGuiNextTick = true; return 1; })
                    .redirect(phantomRoot));

            dispatcher.register(ClientCommands.literal("sounds")
                    .executes(ctx -> { openManagerNextTick(com.phantomaddons.features.miscskyblock.AudioVisualTweaks.Kind.SOUNDS); return 1; }));
            dispatcher.register(ClientCommands.literal("particles")
                    .executes(ctx -> { openManagerNextTick(com.phantomaddons.features.miscskyblock.AudioVisualTweaks.Kind.PARTICLES); return 1; }));

            dispatcher.register(ClientCommands.literal("phaselog")
                    .executes(ctx -> {
                        if (!PhantomConfig.isDeveloperFeaturesEnabled()) {
                            ctx.getSource().sendFeedback(Component.literal("Developer Features is disabled (About tab)."));
                            return 0;
                        }
                        boolean next = !PhaseLogger.isEnabled();
                        PhaseLogger.setEnabled(next);
                        ctx.getSource().sendFeedback(Component.literal("Phase logging: " + next));
                        LOGGER.info("[PhantomAddons] Phase logging = {}", next);
                        return 1;
                    }));

            dispatcher.register(ClientCommands.literal("giantlog")
                    .executes(ctx -> {
                        if (!PhantomConfig.isDeveloperFeaturesEnabled()) {
                            ctx.getSource().sendFeedback(Component.literal("Developer Features is disabled (About tab)."));
                            return 0;
                        }
                        boolean next = !GiantYLogger.isEnabled();
                        GiantYLogger.setEnabled(next);
                        ctx.getSource().sendFeedback(Component.literal("Giant Y logging: " + next));
                        LOGGER.info("[PhantomAddons] Giant Y logging = {}", next);
                        return 1;
                    }));

            dispatcher.register(ClientCommands.literal("supplylog")
                    .executes(ctx -> {
                        if (!PhantomConfig.isDeveloperFeaturesEnabled()) {
                            ctx.getSource().sendFeedback(Component.literal("Developer Features is disabled (About tab)."));
                            return 0;
                        }
                        boolean next = !com.phantomaddons.logging.SupplyInteractionLogger.isEnabled();
                        com.phantomaddons.logging.SupplyInteractionLogger.setEnabled(next);
                        ctx.getSource().sendFeedback(Component.literal("Supply interaction logging (supply phase): " + next));
                        LOGGER.info("[PhantomAddons] Supply interaction logging = {}", next);
                        return 1;
                    }));

            dispatcher.register(ClientCommands.literal("kuudrastationarylog")
                    .executes(ctx -> {
                        if (!PhantomConfig.isDeveloperFeaturesEnabled()) {
                            ctx.getSource().sendFeedback(Component.literal("Developer Features is disabled (About tab)."));
                            return 0;
                        }
                        boolean next = !KuudraStationaryLogger.isEnabled();
                        KuudraStationaryLogger.setEnabled(next);
                        ctx.getSource().sendFeedback(Component.literal("Kuudra stationary logging: " + next));
                        LOGGER.info("[PhantomAddons] Kuudra stationary logging = {}", next);
                        return 1;
                    }));

            dispatcher.register(ClientCommands.literal("helditemlog")
                    .executes(ctx -> {
                        if (!PhantomConfig.isDeveloperFeaturesEnabled()) {
                            ctx.getSource().sendFeedback(Component.literal("Developer Features is disabled (About tab)."));
                            return 0;
                        }
                        boolean next = !com.phantomaddons.logging.HeldItemLogger.isEnabled();
                        com.phantomaddons.logging.HeldItemLogger.setEnabled(next);
                        ctx.getSource().sendFeedback(Component.literal("Held item logging (skip + boss phases): " + next));
                        LOGGER.info("[PhantomAddons] Held item logging = {}", next);
                        return 1;
                    }));

            dispatcher.register(ClientCommands.literal("phantomdebug")
                    .executes(ctx -> {
                        if (!PhantomConfig.isDeveloperFeaturesEnabled()) {
                            ctx.getSource().sendFeedback(Component.literal("Developer Features is disabled (About tab)."));
                            return 0;
                        }
                        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                        if (mc.level == null || mc.player == null) return 0;
                        var clusters = com.phantomaddons.features.supplies.SupplyWaypointTracker.detectedClusters;
                        if (clusters.isEmpty()) {
                            ctx.getSource().sendFeedback(Component.literal("[Debug] No supply clusters detected."));
                            return 1;
                        }
                        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
                        for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
                            for (com.phantomaddons.features.supplies.SupplyCluster c : clusters) {
                                if (e.position().distanceTo(c.center) <= 15.0) {
                                    String type = e.getClass().getSimpleName();
                                    counts.merge(type, 1, Integer::sum);
                                    break;
                                }
                            }
                        }
                        ctx.getSource().sendFeedback(Component.literal("[Debug] Clusters: " + clusters.size()));
                        counts.forEach((type, count) ->
                            ctx.getSource().sendFeedback(Component.literal("  " + type + " x" + count)));
                        if (counts.isEmpty())
                            ctx.getSource().sendFeedback(Component.literal("  (no entities within 15 blocks of any cluster)"));
                        return 1;
                    })
                    .then(ClientCommands.literal("peak")
                            .executes(ctx -> {
                                if (!PhantomConfig.isDeveloperFeaturesEnabled()) {
                                    ctx.getSource().sendFeedback(Component.literal("Developer Features is disabled (About tab)."));
                                    return 0;
                                }
                                ctx.getSource().sendFeedback(Component.literal("[Peak] " + com.phantomaddons.features.boss.RightPeakBlockHighlight.debugStatus()));
                                return 1;
                            }))
                    .then(ClientCommands.literal("tier")
                            .then(ClientCommands.argument("tier", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 5))
                                    .executes(ctx -> {
                                        if (!PhantomConfig.isDeveloperFeaturesEnabled()) {
                                            ctx.getSource().sendFeedback(Component.literal("Developer Features is disabled (About tab)."));
                                            return 0;
                                        }
                                        int tier = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "tier");
                                        KuudraTierDetector.forceTier(tier);
                                        ctx.getSource().sendFeedback(Component.literal("Forced Kuudra tier T" + tier + " until you change world."));
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("off")
                                    .executes(ctx -> {
                                        KuudraTierDetector.clearForcedTier();
                                        ctx.getSource().sendFeedback(Component.literal("Forced Kuudra tier cleared."));
                                        return 1;
                                    }))));
        });
    }

    private void registerConnectionEvents() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            resetAll();
            PartyCommands.reset();
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            resetAll();
            if (ChestTracker.isPendingPc()) {
                ChestTracker.clearPendingPc();
                client.execute(() -> {
                    if (client.player != null && client.getConnection() != null)
                        client.getConnection().sendCommand("pc !dt Last Run! Chests 59/60");
                });
            }
        });
    }

    private static void resetAll() {
        KuudraPhaseTracker.reset();
        com.phantomaddons.features.render.HideArmorStands.deactivate();
        AutoGFS.stop();
        Phase2BuildTracker.stop();
        PhaseLogger.end();
        RoleManager.reset();
        PearlWaypointManager.reset();
        com.phantomaddons.features.supplies.tentaclewarn.TentacleGrabWarning.reset();
        com.phantomaddons.features.supplies.tentaclereach.TentacleReach.reset();
        com.phantomaddons.features.supplies.tentaclereach.TentacleMemory.reset();
        PearlTitleListener.reset();
        SoloDetector.onPhaseEnd();
        KuudraTierDetector.reset();
        KuudraSplitTimer.reset();
        CannonAutoClose.reset();
        PartyCommands.onWorldChange();
        com.phantomaddons.features.misckuudra.profile.AutoKickManager.reset();
        com.phantomaddons.features.misckuudra.ShitterList.reset();
        com.phantomaddons.features.misckuudra.AutoKickCoordinator.reset();
        com.phantomaddons.features.boss.rend.BonemerangHitTracker.reset();
        com.phantomaddons.features.boss.IchorRadiusTracker.reset();
        com.phantomaddons.features.misckuudra.FireVeilOverlay.reset();
        com.phantomaddons.features.miscskyblock.PredictedBobber.reset();
        com.phantomaddons.features.supplies.SupplyPullPredictor.clear();
        AutoRequeue.resetSession();
        ShopKeybinds.reset();
        WardrobeKeybinds.reset();
        KuudraDirectionHud.reset();
        BuildProgressTracker.stop();
        BuildProgressHud.reset();
        com.phantomaddons.features.build.StunReminder.reset();
        SupplyProgressHud.reset();
        AnnounceFresh.reset();
        PearlRefill.reset();
        com.phantomaddons.features.dungeons.DungeonsSupplyRefill.reset();
        RendDamage.reset();
        com.phantomaddons.features.boss.rend.RendTracker.reset();
        com.phantomaddons.features.boss.rend.RendPullAttribution.reset();
        com.phantomaddons.logging.HeldItemLogger.reset();
        com.phantomaddons.features.boss.backbone.BackboneProgressBar.reset();
        bossJumpBlockerReset();
        com.phantomaddons.features.boss.bonetiming.BoneTimingAssist.reset();
        com.phantomaddons.features.boss.KuudraHpHud.reset();
        SupplyWaypointTracker.reset();
        NoPreAnnounce.reset();
        com.phantomaddons.features.supplies.PartyChatQueue.reset();
        com.phantomaddons.features.supplies.etherwarp.EtherwarpWaypointManager.reset();
        NotificationHud.reset();
        CratePriority.reset();
        com.phantomaddons.features.stundps.DpsWaypoint.reset();
        DataFeatures.onDisconnect();
        com.phantomaddons.features.slayers.SlayerHooks.onDisconnect();
    }

    private void registerTickEvents() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;

            if (openGuiNextTick) {
                openGuiNextTick = false;
                var managerKind = openManagerKind;
                openManagerKind = null;
                if (client.player != null && client.level != null && client.gui.screen() == null) {
                    PhantomScreen opened = new PhantomScreen();
                    if (managerKind != null) opened.openManagerNow(managerKind);
                    client.gui.setScreen(opened);
                }
            }

            int openGuiKey = PhantomConfig.getOpenGuiKey();
            if (openGuiKey > 0) {
                boolean down = com.phantomaddons.utils.InputCompat.isBoundDown(openGuiKey);
                if (down && !openGuiKeyPrevDown && client.player != null && client.level != null
                        && client.gui.screen() == null) {
                    client.gui.setScreen(new PhantomScreen());
                }
                openGuiKeyPrevDown = down;
            } else {
                openGuiKeyPrevDown = false;
            }

            com.phantomaddons.utils.PingSource.tick(client);

            if (KuudraPhaseTracker.isSupplyCollectionPhase()) {
                PearlTitleListener.tick();
            }

            AutoGFS.flushCommands(client);
            AutoGFS.tick(client);
            PearlRefill.tick(client);
            com.phantomaddons.features.dungeons.DungeonsSupplyRefill.tick(client);
            if (PhantomConfig.isHideSelfieEnabled()
                    && client.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_FRONT) {
                client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            }
            Phase2BuildTracker.tick(client);
            PickoblockManager.tick(client);
            PhaseLogger.tick(client);
            SupplyWaypointTracker.tick(client);
            com.phantomaddons.features.supplies.SupplyPullPredictor.tick(client);
            com.phantomaddons.features.supplies.nopre.NoPreAnnounce.tick(client);
            com.phantomaddons.features.supplies.PartyChatQueue.tick(client);
            com.phantomaddons.features.misckuudra.profile.AutoKickManager.tick(client);
            com.phantomaddons.features.misckuudra.ShitterList.tick(client);
            com.phantomaddons.features.pv.ChatCards.tick();
            com.phantomaddons.features.supplies.giant.SupplyGiantHitbox.tick(client);
            com.phantomaddons.features.supplies.giant.GiantHitboxOutline.tick(client);
            com.phantomaddons.features.supplies.tentaclereach.TentacleMemory.tick(client);   // before the warning, which reads it
            com.phantomaddons.features.supplies.tentaclewarn.TentacleGrabWarning.tick(client);
            com.phantomaddons.features.supplies.tentaclereach.TentacleReach.tick(client);
            GiantYLogger.tick(client);
            com.phantomaddons.logging.SupplyInteractionLogger.tick(client);
            KuudraStationaryLogger.tick(client);
            com.phantomaddons.logging.HeldItemLogger.tick(client);
            DataFeatures.tick(client);
            com.phantomaddons.features.slayers.SlayerHooks.tick(client);
            com.phantomaddons.features.TrackerImport.tick();   // after the slayer quest is read
            com.phantomaddons.features.boss.rend.RendTracker.tick();
            com.phantomaddons.features.boss.rend.BonemerangHitTracker.tick(client);
            com.phantomaddons.features.boss.backbone.BackboneProgressBar.tick();

            if (PhantomConfig.isAutoSprintEnabled() && client.player != null
                    && client.options.keyUp.isDown()) {
                client.player.setSprinting(true);
            }
        });
    }

    private static void handleSupplyNotifications(String clean) {
        if (!TextUtil.hasNoColon(clean)) return;
        if (PhantomConfig.isSupplyGrabbedNotifyEnabled()
                && clean.contains("Someone else is currently trying to pick up these supplies")) {
            com.phantomaddons.features.misckuudra.NotificationHud.show("§cSupply already taken!", 3000);
            PhantomConfig.playNotificationSound(PhantomConfig.SOUND_SUPPLY_GRABBED);
        }

        if (clean.contains("the Chest slipped out of your hands")) {
            DataFeatures.onSupplyDropped();
            if (PhantomConfig.isSupplyDroppedNotifyEnabled()) {
                com.phantomaddons.features.misckuudra.NotificationHud.show("§cYou dropped a supply!", 3000);
                PhantomConfig.playNotificationSound(PhantomConfig.SOUND_SUPPLY_DROPPED);
            }
        }
    }

    private static java.lang.reflect.Method bossJumpBlockerRegister;
    private static java.lang.reflect.Method bossJumpBlockerReset;
    private static java.lang.reflect.Method bossJumpBlockerOnPhaseStart;
    private static boolean bossJumpBlockerPresent;

    static {
        try {
            Class<?> cls = Class.forName("com.phantomaddons.features.boss.BossJumpBlocker");
            bossJumpBlockerRegister = cls.getMethod("register");
            bossJumpBlockerReset = cls.getMethod("reset");
            bossJumpBlockerOnPhaseStart = cls.getMethod("onBossPhaseStart");
            bossJumpBlockerPresent = true;
        } catch (ReflectiveOperationException e) {
            bossJumpBlockerPresent = false;
        }
    }

    public static boolean isBossJumpBlockerPresent() {
        return bossJumpBlockerPresent;
    }

    public static void bossJumpBlockerRegister() {
        invokeBossJumpBlocker(bossJumpBlockerRegister);
    }

    public static void bossJumpBlockerReset() {
        invokeBossJumpBlocker(bossJumpBlockerReset);
    }

    public static void bossJumpBlockerOnPhaseStart() {
        invokeBossJumpBlocker(bossJumpBlockerOnPhaseStart);
    }

    private static void invokeBossJumpBlocker(java.lang.reflect.Method m) {
        if (!bossJumpBlockerPresent || m == null) return;
        try {
            m.invoke(null);
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("[PhantomAddons] Boss Jump Blocker call failed", e);
        }
    }
}