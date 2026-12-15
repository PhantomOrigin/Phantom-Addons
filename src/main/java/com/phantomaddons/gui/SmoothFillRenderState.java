package com.phantomaddons.gui;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.ColoredRectangleRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fc;

public record SmoothFillRenderState(Matrix3x2fc pose, int x0, int y0, int x1, int y1, int col1, int col2,
                                    ScreenRectangle scissorArea, ScreenRectangle bounds)
        implements GuiElementRenderState {

    private static final Identifier WHITE = Identifier.fromNamespaceAndPath("phantomaddons", "textures/gui/white.png");

    public static GuiElementRenderState from(ColoredRectangleRenderState r) {
        if (r.pipeline() != RenderPipelines.GUI || r.x1() <= r.x0() || r.y1() <= r.y0()) return r;
        return new SmoothFillRenderState(r.pose(), r.x0(), r.y0(), r.x1(), r.y1(), r.col1(), r.col2(),
                r.scissorArea(), r.bounds());
    }

    @Override
    public void buildVertices(VertexConsumer vc) {
        // one GUI unit in this element's own units; GUI units are whole screen pixels
        float ex = 1f / Math.max(1e-4f, Math.abs(pose.m00()));
        float ey = 1f / Math.max(1e-4f, Math.abs(pose.m11()));
        float w = x1 - x0, h = y1 - y0;
        float u0 = -ex / w, u1 = 1f + ex / w, v0 = -ey / h, v1 = 1f + ey / h;
        vc.addVertexWith2DPose(pose, x0 - ex, y0 - ey).setUv(u0, v0).setColor(col1);
        vc.addVertexWith2DPose(pose, x0 - ex, y1 + ey).setUv(u0, v1).setColor(col2);
        vc.addVertexWith2DPose(pose, x1 + ex, y1 + ey).setUv(u1, v1).setColor(col2);
        vc.addVertexWith2DPose(pose, x1 + ex, y0 - ey).setUv(u1, v0).setColor(col1);
    }

    @Override
    public RenderPipeline pipeline() {
        return SmoothPipelines.FILL;
    }

    @Override
    public TextureSetup textureSetup() {
        var white = Minecraft.getInstance().getTextureManager().getTexture(WHITE);
        return TextureSetup.singleTexture(white.getTextureView(), white.getSampler());
    }
}
