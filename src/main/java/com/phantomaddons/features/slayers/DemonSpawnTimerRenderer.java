package com.phantomaddons.features.slayers;

import com.mojang.blaze3d.vertex.PoseStack;
//? if <26.2 {
/*import net.minecraft.client.renderer.MultiBufferSource;
*///?} else {
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.phantomaddons.utils.WorldRenderCollector;
//?}
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.List;

public final class DemonSpawnTimerRenderer {

    private static final float SCALE = 0.035f;
    private static final int LIGHT = 15728880;
    private static final float NAME_Y = -10f;   // a line above the countdown

    private DemonSpawnTimerRenderer() {}

    public static void render(PoseStack matrices, Camera camera, float tickDelta) {
        List<DemonSpawnTimer.Label> labels = DemonSpawnTimer.labels(tickDelta);
        List<VampireFight.Label> mania = VampireFight.maniaLabels(tickDelta);
        if (labels.isEmpty() && mania.isEmpty()) return;
        Font font = Minecraft.getInstance().font;
        Vec3 cam = camera.position();
        //? if <26.2 {
        /*MultiBufferSource.BufferSource provider = Minecraft.getInstance().renderBuffers().bufferSource();
        *///?} else {
        SubmitNodeCollector collector = WorldRenderCollector.get();
        if (collector == null) return;
        //?}

        for (DemonSpawnTimer.Label label : labels) {
            face(matrices, camera, label.position().subtract(cam));
            //? if <26.2 {
            /*draw(font, label.text(), 0f, DemonSpawnTimer.textColor(), matrices, provider);
            if (label.name() != null) draw(font, label.name(), NAME_Y, DemonSpawnTimer.textColor(), matrices, provider);
            *///?} else {
            draw(font, label.text(), 0f, DemonSpawnTimer.textColor(), matrices, collector);
            if (label.name() != null) draw(font, label.name(), NAME_Y, DemonSpawnTimer.textColor(), matrices, collector);
            //?}
            matrices.popPose();
        }
        for (VampireFight.Label label : mania) {
            face(matrices, camera, label.position().subtract(cam));
            //? if <26.2 {
            /*draw(font, label.text(), 0f, label.color(), matrices, provider);
            *///?} else {
            draw(font, label.text(), 0f, label.color(), matrices, collector);
            //?}
            matrices.popPose();
        }
        //? if <26.2 {
        /*provider.endBatch();
        *///?}
    }

    private static void face(PoseStack matrices, Camera camera, Vec3 p) {
        matrices.pushPose();
        matrices.translate(p.x, p.y, p.z);
        matrices.mulPose(new Quaternionf().rotationY((float) Math.toRadians(-camera.yRot())));
        matrices.mulPose(new Quaternionf().rotationX((float) Math.toRadians(camera.xRot())));
        matrices.scale(-SCALE, -SCALE, SCALE);
    }

    //? if <26.2 {
    /*private static void draw(Font font, String text, float y, int color, PoseStack matrices, MultiBufferSource provider) {
        font.drawInBatch(Component.literal(text), -font.width(text) / 2f, y, color, false,
                matrices.last().pose(), provider, Font.DisplayMode.SEE_THROUGH, 0, LIGHT);
    }
    *///?} else {
    private static void draw(Font font, String text, float y, int color, PoseStack matrices, SubmitNodeCollector collector) {
        collector.submitText(matrices, -font.width(text) / 2f, y, Component.literal(text).getVisualOrderText(), false,
                Font.DisplayMode.SEE_THROUGH, LIGHT, color, 0, 0);
    }
    //?}
}
