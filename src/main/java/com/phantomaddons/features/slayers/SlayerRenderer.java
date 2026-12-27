package com.phantomaddons.features.slayers;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
//? if <26.2 {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.lwjgl.opengl.GL11;
*///?} else {
import com.phantomaddons.utils.AlwaysOnTopRenderTypes;
import com.phantomaddons.utils.ImmediateDraw;
//?}
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

public final class SlayerRenderer {

    private static final int LINE_A = 230;
    private static final int FILL_A = 60;

    private SlayerRenderer() {}

    private static boolean anything() {
        return (PhantomConfig.isSlayerLaserPredictionEnabled() && !EndermanLasers.active().isEmpty())
                || chiefLineTarget() != null
                || !YangGlyphs.glyphs().isEmpty()
                || !KillerSprings.boxes().isEmpty()
                || !KillerSprings.ichorBoxes().isEmpty()
                || ClotgoyleHelper.circle() != null
                || NukekubiSkulls.any();
    }

    private static Vec3 chiefLineTarget() {
        if (!PhantomConfig.isSlayerChiefSolverEnabled() || !PhantomConfig.isSlayerChiefLineEnabled()) return null;
        SlayerBosses.ChiefMob c = ChiefSolver.possessed();
        if (c == null || c.entity == null || c.entity.isRemoved()) return null;
        return c.entity.getBoundingBox().getCenter();
    }

    private static void addChiefLine(VertexConsumer vc, Matrix4f m, Camera camera, Vec3 target) {
        addTracer(vc, m, camera, target, PhantomConfig.getSlayerChiefColor());
    }

    private static void addGlyphTracers(VertexConsumer vc, Matrix4f m, Camera camera) {
        for (net.minecraft.core.BlockPos pos : YangGlyphs.glyphs()) {
            addTracer(vc, m, camera, Vec3.atCenterOf(pos), PhantomConfig.getSlayerGlyphTracerColor());
        }
    }

    private static void addSpringBoxes(VertexConsumer vc, Matrix4f m, Vec3 cam) {
        for (AABB box : KillerSprings.boxes()) addBoxEdges(vc, m, cam, box, PhantomConfig.getSlayerSpringColor());
    }

    private static void addSpringTracers(VertexConsumer vc, Matrix4f m, Camera camera) {
        for (AABB box : KillerSprings.boxes()) {
            addTracer(vc, m, camera, box.getCenter(), PhantomConfig.getSlayerSpringTracerColor());
        }
    }

    private static void addIchorEdges(VertexConsumer vc, Matrix4f m, Vec3 cam) {
        for (AABB box : KillerSprings.ichorBoxes()) {
            addBoxEdges(vc, m, cam, box, PhantomConfig.getSlayerIchorHighlightColor());
        }
    }

    private static void addIchorFaces(VertexConsumer vc, Matrix4f m, Vec3 cam) {
        for (AABB box : KillerSprings.ichorBoxes()) {
            addBoxFaces(vc, m, cam, box, PhantomConfig.getSlayerIchorHighlightColor());
        }
    }

    private static void addClotgoyleCircle(VertexConsumer vc, Matrix4f m, Vec3 cam) {
        ClotgoyleHelper.Circle circle = ClotgoyleHelper.circle();
        if (circle == null) return;
        addRing(vc, m, cam, circle.centre(), circle.radius(), circle.inside() ? 0x55FF55 : 0xFF3030);
    }

    private static void addRing(VertexConsumer vc, Matrix4f m, Vec3 cam, Vec3 centre, double radius, int col) {
        int r = (col >> 16) & 0xFF, g = (col >> 8) & 0xFF, b = col & 0xFF;
        int steps = 48;
        float y = (float) (centre.y + 0.05 - cam.y);
        for (int i = 0; i < steps; i++) {
            double from = i * 2 * Math.PI / steps, to = (i + 1) * 2 * Math.PI / steps;
            float x1 = (float) (centre.x + radius * Math.cos(from) - cam.x), z1 = (float) (centre.z + radius * Math.sin(from) - cam.z);
            float x2 = (float) (centre.x + radius * Math.cos(to) - cam.x), z2 = (float) (centre.z + radius * Math.sin(to) - cam.z);
            float dx = x2 - x1, dz = z2 - z1, len = (float) Math.sqrt(dx * dx + dz * dz);
            if (len == 0) continue;
            line(vc, m, x1, y, z1, x2, y, z2, dx / len, 0, dz / len, r, g, b, 3.0f);
        }
    }

    private static void addBoxEdges(VertexConsumer vc, Matrix4f m, Vec3 cam, AABB box, int col) {
        int r = (col >> 16) & 0xFF, g = (col >> 8) & 0xFF, b = col & 0xFF;
        float x0 = (float) (box.minX - cam.x), y0 = (float) (box.minY - cam.y), z0 = (float) (box.minZ - cam.z);
        float x1 = (float) (box.maxX - cam.x), y1 = (float) (box.maxY - cam.y), z1 = (float) (box.maxZ - cam.z);
        for (float y : new float[] { y0, y1 }) {
            line(vc, m, x0, y, z0, x1, y, z0, 1, 0, 0, r, g, b, 3.0f);
            line(vc, m, x0, y, z1, x1, y, z1, 1, 0, 0, r, g, b, 3.0f);
            line(vc, m, x0, y, z0, x0, y, z1, 0, 0, 1, r, g, b, 3.0f);
            line(vc, m, x1, y, z0, x1, y, z1, 0, 0, 1, r, g, b, 3.0f);
        }
        for (float x : new float[] { x0, x1 }) {
            for (float z : new float[] { z0, z1 }) line(vc, m, x, y0, z, x, y1, z, 0, 1, 0, r, g, b, 3.0f);
        }
    }

    private static void addGlyphBoxEdges(VertexConsumer vc, Matrix4f m, Vec3 cam) {
        for (net.minecraft.core.BlockPos pos : YangGlyphs.glyphs()) {
            addBoxEdges(vc, m, cam, new AABB(pos), PhantomConfig.getSlayerGlyphHighlightColor());
        }
    }

    private static void addGlyphBoxFaces(VertexConsumer vc, Matrix4f m, Vec3 cam) {
        for (net.minecraft.core.BlockPos pos : YangGlyphs.glyphs()) {
            addBoxFaces(vc, m, cam, new AABB(pos), PhantomConfig.getSlayerGlyphHighlightColor());
        }
    }

    private static void addSkullFaces(VertexConsumer vc, Matrix4f m, Vec3 cam, float tickDelta) {
        for (AABB box : NukekubiSkulls.boxes(tickDelta)) {
            addBoxFaces(vc, m, cam, box, PhantomConfig.getSlayerSkullHighlightColor());
        }
    }

    private static void addSkullEdges(VertexConsumer vc, Matrix4f m, Vec3 cam, float tickDelta) {
        for (AABB box : NukekubiSkulls.boxes(tickDelta)) {
            addBoxEdges(vc, m, cam, box, PhantomConfig.getSlayerSkullHighlightColor());
        }
    }

    private static void addSkullTracers(VertexConsumer vc, Matrix4f m, Camera camera, float tickDelta) {
        for (AABB box : NukekubiSkulls.boxes(tickDelta)) {
            addTracer(vc, m, camera, box.getCenter(), PhantomConfig.getSlayerSkullTracerColor());
        }
    }

    private static void addBoxFaces(VertexConsumer vc, Matrix4f m, Vec3 cam, AABB box, int col) {
        int r = (col >> 16) & 0xFF, g = (col >> 8) & 0xFF, b = col & 0xFF;
        int[][] sides = { { 0, 1, 3, 2 }, { 4, 6, 7, 5 }, { 0, 4, 5, 1 }, { 2, 3, 7, 6 }, { 0, 2, 6, 4 }, { 1, 5, 7, 3 } };
        float x0 = (float) (box.minX - cam.x), y0 = (float) (box.minY - cam.y), z0 = (float) (box.minZ - cam.z);
        float x1 = (float) (box.maxX - cam.x), y1 = (float) (box.maxY - cam.y), z1 = (float) (box.maxZ - cam.z);
        for (int[] side : sides) {
            for (int i : new int[] { 0, 1, 2, 3, 3, 2, 1, 0 }) {
                int c = side[i];
                vc.addVertex(m, (c >> 2 & 1) == 0 ? x0 : x1, (c >> 1 & 1) == 0 ? y0 : y1, (c & 1) == 0 ? z0 : z1)
                        .setColor(r, g, b, FILL_A);
            }
        }
    }

    private static void addTracer(VertexConsumer vc, Matrix4f m, Camera camera, Vec3 target, int col) {
        Vec3 cam = camera.position();
        Vec3 start = cam.add(Vec3.directionFromRotation(camera.xRot(), camera.yRot()));
        float x1 = (float) (start.x - cam.x), y1 = (float) (start.y - cam.y), z1 = (float) (start.z - cam.z);
        float x2 = (float) (target.x - cam.x), y2 = (float) (target.y - cam.y), z2 = (float) (target.z - cam.z);
        float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len == 0) return;
        line(vc, m, x1, y1, z1, x2, y2, z2, dx / len, dy / len, dz / len,
                (col >> 16) & 0xFF, (col >> 8) & 0xFF, col & 0xFF, PhantomConfig.getWaypointLinesWidth());
    }

    public static void render(PoseStack matrices, Camera camera, float tickDelta) {
        //? if <26.2 {
        /*if (!anything()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = camera.position();
        Matrix4f m = matrices.last().pose();
        MultiBufferSource.BufferSource imm = mc.renderBuffers().bufferSource();

        Vec3 lineTarget = chiefLineTarget();
        if (lineTarget != null) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            addChiefLine(imm.getBuffer(RenderTypes.lines()), m, camera, lineTarget);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }

        if (!YangGlyphs.glyphs().isEmpty() && PhantomConfig.isSlayerGlyphHighlightEnabled()) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            addGlyphBoxFaces(imm.getBuffer(RenderTypes.debugQuads()), m, cam);
            imm.endBatch();
            addGlyphBoxEdges(imm.getBuffer(RenderTypes.lines()), m, cam);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }

        if (!YangGlyphs.glyphs().isEmpty() && PhantomConfig.isSlayerGlyphTracerEnabled()) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            addGlyphTracers(imm.getBuffer(RenderTypes.lines()), m, camera);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }

        if (!KillerSprings.boxes().isEmpty() && PhantomConfig.isSlayerSpringHighlightEnabled()) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            addSpringBoxes(imm.getBuffer(RenderTypes.lines()), m, cam);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }

        if (!KillerSprings.boxes().isEmpty() && PhantomConfig.isSlayerSpringTracerEnabled()) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            addSpringTracers(imm.getBuffer(RenderTypes.lines()), m, camera);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }

        if (!KillerSprings.ichorBoxes().isEmpty()) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            addIchorFaces(imm.getBuffer(RenderTypes.debugQuads()), m, cam);
            imm.endBatch();
            addIchorEdges(imm.getBuffer(RenderTypes.lines()), m, cam);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }

        if (ClotgoyleHelper.circle() != null) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            addClotgoyleCircle(imm.getBuffer(RenderTypes.lines()), m, cam);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }

        if (NukekubiSkulls.any() && PhantomConfig.isSlayerSkullHighlight()) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            addSkullFaces(imm.getBuffer(RenderTypes.debugQuads()), m, cam, tickDelta);
            imm.endBatch();
            addSkullEdges(imm.getBuffer(RenderTypes.lines()), m, cam, tickDelta);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }

        if (NukekubiSkulls.any() && PhantomConfig.isSlayerSkullTracer()) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            addSkullTracers(imm.getBuffer(RenderTypes.lines()), m, camera, tickDelta);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }

        if (PhantomConfig.isSlayerLaserPredictionEnabled()) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            VertexConsumer vl = imm.getBuffer(RenderTypes.lines());
            addLasers(vl, m, cam);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }
        *///?}
    }

    //? if <26.2 {
    /*public static void renderAlwaysOnTop(PoseStack matrices, Camera camera, float tickDelta) {}
    *///?} else {
    public static void renderAlwaysOnTop(PoseStack matrices, Camera camera, float tickDelta) {
        if (!anything()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = camera.position();
        Matrix4f m = matrices.last().pose();

        Vec3 lineTarget = chiefLineTarget();
        if (lineTarget != null) {
            addChiefLine(ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines()), m, camera, lineTarget);
        }

        if (!YangGlyphs.glyphs().isEmpty() && PhantomConfig.isSlayerGlyphHighlightEnabled()) {
            addGlyphBoxFaces(ImmediateDraw.begin(AlwaysOnTopRenderTypes.debugQuads()), m, cam);
            addGlyphBoxEdges(ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines()), m, cam);
        }

        if (!YangGlyphs.glyphs().isEmpty() && PhantomConfig.isSlayerGlyphTracerEnabled()) {
            addGlyphTracers(ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines()), m, camera);
        }

        if (!KillerSprings.boxes().isEmpty() && PhantomConfig.isSlayerSpringHighlightEnabled()) {
            addSpringBoxes(ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines()), m, cam);
        }

        if (!KillerSprings.boxes().isEmpty() && PhantomConfig.isSlayerSpringTracerEnabled()) {
            addSpringTracers(ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines()), m, camera);
        }

        if (!KillerSprings.ichorBoxes().isEmpty()) {
            addIchorFaces(ImmediateDraw.begin(AlwaysOnTopRenderTypes.debugQuads()), m, cam);
            addIchorEdges(ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines()), m, cam);
        }

        if (ClotgoyleHelper.circle() != null) {
            addClotgoyleCircle(ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines()), m, cam);
        }

        if (NukekubiSkulls.any() && PhantomConfig.isSlayerSkullHighlight()) {
            addSkullFaces(ImmediateDraw.begin(AlwaysOnTopRenderTypes.debugQuads()), m, cam, tickDelta);
            addSkullEdges(ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines()), m, cam, tickDelta);
        }

        if (NukekubiSkulls.any() && PhantomConfig.isSlayerSkullTracer()) {
            addSkullTracers(ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines()), m, camera, tickDelta);
        }

        if (PhantomConfig.isSlayerLaserPredictionEnabled() && !EndermanLasers.active().isEmpty()) {
            addLasers(ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines()), m, cam);
        }
    }
    //?}

    private static void addLasers(VertexConsumer vc, Matrix4f m, Vec3 cam) {
        int col = PhantomConfig.getSlayerLaserColor();
        int r = (col >> 16) & 0xFF, g = (col >> 8) & 0xFF, b = col & 0xFF;
        double len = EndermanLasers.LENGTH;
        List<EndermanLasers.Laser> lasers = EndermanLasers.active();
        for (EndermanLasers.Laser l : lasers) {
            for (int i = 0; i < EndermanLasers.LAYERS; i++) {
                float y = (float) (l.minY() + 0.5 + i - cam.y);
                float cx = (float) (l.x() - cam.x), cz = (float) (l.z() - cam.z);
                line(vc, m, cx - (float) len, y, cz, cx + (float) len, y, cz, 1, 0, 0, r, g, b, 3.0f);
                line(vc, m, cx, y, cz - (float) len, cx, y, cz + (float) len, 0, 0, 1, r, g, b, 3.0f);
            }
        }
    }

    private static void line(VertexConsumer vc, Matrix4f m,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float nx, float ny, float nz, int r, int g, int b, float width) {
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, LINE_A).setNormal(nx, ny, nz).setLineWidth(width);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, LINE_A).setNormal(nx, ny, nz).setLineWidth(width);
    }
}
