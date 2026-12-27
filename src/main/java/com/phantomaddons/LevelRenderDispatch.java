package com.phantomaddons;

import com.phantomaddons.features.build.AnnounceFresh;
import com.phantomaddons.features.build.BuildBeaconRenderer;
import com.phantomaddons.features.build.ElleHighlightRenderer;
import com.phantomaddons.features.boss.KuudraHighlightRenderer;
import com.phantomaddons.features.boss.RightPeakBlockHighlight;
import com.phantomaddons.features.slayers.SlayerRenderer;
import com.phantomaddons.features.boss.bonetiming.BoneTimingHitboxOutline;
import com.phantomaddons.features.mining.nucleus.NucleusRouteRenderer;
import com.phantomaddons.features.supplies.etherwarp.EtherwarpWaypointRenderer;
import com.phantomaddons.features.supplies.SupplyBeaconRenderer;
import com.phantomaddons.features.supplies.giant.GiantHitboxOutline;
import com.phantomaddons.features.supplies.giant.SupplyGiantHitbox;
import com.phantomaddons.features.supplies.SupplyRenderHelper;
import com.phantomaddons.features.supplies.tentaclewarn.TentacleGrabWarningRenderer;
import com.phantomaddons.features.supplies.cancelarrows.CancelArrowOverlay;
import com.phantomaddons.features.supplies.tentaclereach.TentacleReachRenderer;
import com.phantomaddons.features.supplies.pearlwaypoints.PearlWaypointRenderer;
import com.phantomaddons.features.supplies.waypointlines.WaypointLinesRenderer;
import com.phantomaddons.features.stundps.StunPreviewRenderer;
import com.phantomaddons.features.miscskyblock.PredictedBobber;
import com.phantomaddons.features.boss.IchorRadiusRenderer;
import com.phantomaddons.features.render.CannonHitboxRenderer;
import com.phantomaddons.features.stundps.DpsWaypoint;
import com.phantomaddons.utils.ImmediateDraw;
import com.phantomaddons.utils.WorldRenderCollector;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;

public final class LevelRenderDispatch {

    private LevelRenderDispatch() {}

    public static void register() {
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;

            Camera camera = mc.gameRenderer.mainCamera();
            if (camera == null) return;

            WorldRenderCollector.set(ctx.submitNodeCollector());

            float tickDelta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);

            PoseStack matrices = ctx.poseStack() != null ? ctx.poseStack() : new PoseStack();

            PearlWaypointRenderer.renderWorld(matrices, camera, tickDelta);
            KuudraHighlightRenderer.render(matrices, camera, tickDelta);
            StunPreviewRenderer.render(matrices, camera, tickDelta);
            BuildBeaconRenderer.render(matrices, camera, tickDelta);
            ElleHighlightRenderer.render(matrices, camera, tickDelta);
            SupplyBeaconRenderer.render(matrices, camera, tickDelta);
            SupplyRenderHelper.render(matrices, camera, tickDelta);
            EtherwarpWaypointRenderer.render(matrices, camera, tickDelta);
            AnnounceFresh.renderTimers(matrices, camera, tickDelta);
            SupplyGiantHitbox.render(matrices, camera, tickDelta);
            GiantHitboxOutline.render(matrices, camera, tickDelta);
            TentacleGrabWarningRenderer.render(matrices, camera, tickDelta);
            TentacleReachRenderer.render(matrices, camera, tickDelta);
            CancelArrowOverlay.render(matrices, camera);
            WaypointLinesRenderer.render(matrices, camera, tickDelta);
            BoneTimingHitboxOutline.render(matrices, camera, tickDelta);
            RightPeakBlockHighlight.render(matrices, camera, tickDelta);
            SlayerRenderer.render(matrices, camera, tickDelta);
            NucleusRouteRenderer.render(matrices, camera, tickDelta);
            IchorRadiusRenderer.render(matrices, camera, tickDelta);
            com.phantomaddons.features.misckuudra.FireVeilOverlay.render(matrices, camera, tickDelta);
            com.phantomaddons.features.slayers.BloodIchorLine.render(matrices, camera, tickDelta);
            com.phantomaddons.features.slayers.DemonSpawnTimerRenderer.render(matrices, camera, tickDelta);
            CannonHitboxRenderer.render(matrices, camera, tickDelta);
            DataFeatures.renderTentacleHighlights(matrices, camera, tickDelta);
            DpsWaypoint.render(matrices, camera, tickDelta);
            PredictedBobber.tick();

            //? if >=26.3 {
            /*// From 26.3 the always-on-top drawing is handed to the collector too, so it has to happen here.
            PearlWaypointRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            KuudraHighlightRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            StunPreviewRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            BoneTimingHitboxOutline.renderAlwaysOnTop(matrices, camera, tickDelta);
            RightPeakBlockHighlight.renderAlwaysOnTop(matrices, camera, tickDelta);
            SlayerRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            NucleusRouteRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            EtherwarpWaypointRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            WaypointLinesRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            DpsWaypoint.renderAlwaysOnTop(matrices, camera, tickDelta);
            BuildBeaconRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            ElleHighlightRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            SupplyGiantHitbox.renderAlwaysOnTop(matrices, camera, tickDelta);
            GiantHitboxOutline.renderAlwaysOnTop(matrices, camera, tickDelta);
            TentacleGrabWarningRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            ImmediateDraw.flush();
            *///?}

            WorldRenderCollector.set(null);
        });

        //? if <26.3 {

        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(ctx -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;

            Camera camera = mc.gameRenderer.mainCamera();
            if (camera == null) return;

            float tickDelta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);

            PoseStack matrices = ctx.poseStack() != null ? ctx.poseStack() : new PoseStack();

            PearlWaypointRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            KuudraHighlightRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            StunPreviewRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            BoneTimingHitboxOutline.renderAlwaysOnTop(matrices, camera, tickDelta);
            RightPeakBlockHighlight.renderAlwaysOnTop(matrices, camera, tickDelta);
            SlayerRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            NucleusRouteRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            EtherwarpWaypointRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            WaypointLinesRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            DpsWaypoint.renderAlwaysOnTop(matrices, camera, tickDelta);
            BuildBeaconRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            ElleHighlightRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);
            SupplyGiantHitbox.renderAlwaysOnTop(matrices, camera, tickDelta);
            GiantHitboxOutline.renderAlwaysOnTop(matrices, camera, tickDelta);
            TentacleGrabWarningRenderer.renderAlwaysOnTop(matrices, camera, tickDelta);

            ImmediateDraw.flush();
        });
        //?}
    }
}
