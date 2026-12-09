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
                || chiefLineTarget() != null;
    }

    private static Vec3 chiefLineTarget() {
        if (!PhantomConfig.isSlayerChiefSolverEnabled() || !PhantomConfig.isSlayerChiefLineEnabled()) return null;
        SlayerBosses.ChiefMob c = ChiefSolver.possessed();
        if (c == null || c.entity == null || c.entity.isRemoved()) return null;
        return c.entity.getBoundingBox().getCenter();
    }

    private static void addChiefLine(VertexConsumer vc, Matrix4f m, Camera camera, Vec3 target) {
        Vec3 cam = camera.position();
        Vec3 start = cam.add(Vec3.directionFromRotation(camera.xRot(), camera.yRot()));
        float x1 = (float) (start.x - cam.x), y1 = (float) (start.y - cam.y), z1 = (float) (start.z - cam.z);
        float x2 = (float) (target.x - cam.x), y2 = (float) (target.y - cam.y), z2 = (float) (target.z - cam.z);
        float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len == 0) return;
        int col = PhantomConfig.getSlayerChiefColor();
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
