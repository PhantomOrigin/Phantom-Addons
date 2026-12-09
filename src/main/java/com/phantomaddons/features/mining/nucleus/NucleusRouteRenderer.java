package com.phantomaddons.features.mining.nucleus;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.phantomaddons.features.mining.nucleus.NucleusRouteSolver.Pos;
import com.phantomaddons.features.mining.nucleus.NucleusRouteSolver.Stop;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
//? if <26.2 {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.lwjgl.opengl.GL11;
*///?} else {
import com.phantomaddons.utils.AlwaysOnTopRenderTypes;
import com.phantomaddons.utils.ImmediateDraw;
import com.phantomaddons.utils.WorldRenderCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
//?}
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

public final class NucleusRouteRenderer {

    private static final int OUTLINE_A = 255;
    private static final int FILL_A    = 70;
    private static final double GROW   = 0.002;

    private NucleusRouteRenderer() {}

    private record Box(int x, int y, int z, int w, int r, int g, int b) {}

    private record Line(double x1, double y1, double z1, double x2, double y2, double z2, int r, int g, int b) {}

    private static List<Line> routeLines() {
        List<Line> out = new java.util.ArrayList<>();
        for (NucleusRouteStore.Saved saved : NucleusRouteStore.forLobby(NucleusRouteHelper.lobby())) {
            if (!saved.enabled || !saved.lines) continue;
            List<Stop> route = saved.stops();
            int n = route.size();
            for (int i = 0; i + 1 < n; i++) {
                Pos a = route.get(i).pos(), b = route.get(i + 1).pos();
                int g = (int) Math.round(255 * (i + 0.5) / (n - 1));
                out.add(new Line(a.x() + 0.5, a.y() + 1.0, a.z() + 0.5, b.x() + 0.5, b.y() + 1.0, b.z() + 0.5, 255, g, 0));
            }
        }
        return out;
    }

    private static void addLines(VertexConsumer vc, Matrix4f m, List<Line> lines, Vec3 cam) {
        for (Line l : lines) {
            float x1 = (float) (l.x1 - cam.x), y1 = (float) (l.y1 - cam.y), z1 = (float) (l.z1 - cam.z);
            float x2 = (float) (l.x2 - cam.x), y2 = (float) (l.y2 - cam.y), z2 = (float) (l.z2 - cam.z);
            float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-4f) continue;
            line(vc, m, x1, y1, z1, x2, y2, z2, dx / len, dy / len, dz / len, l.r, l.g, l.b);
        }
    }

    private static boolean needsBlocks(net.minecraft.client.multiplayer.ClientLevel level, Stop s) {
        if (level == null || !s.platform()) return false;
        Pos p = s.pos();
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                if (!VoxelGrid.filled(level, p.x() + dx, p.y(), p.z() + dz)) return true;
        return false;
    }

    private static List<Box> routeBoxes(boolean open) {
        net.minecraft.client.multiplayer.ClientLevel level = Minecraft.getInstance().level;
        List<Box> out = new java.util.ArrayList<>();
        for (NucleusRouteStore.Saved saved : NucleusRouteStore.forLobby(NucleusRouteHelper.lobby())) {
            if (!saved.enabled) continue;
            List<Stop> route = saved.stops();
            int n = route.size();
            for (int i = 0; i < n; i++) {
                Stop s = route.get(i);
                double t = n <= 1 ? 0 : i / (double) (n - 1);
                int g = (int) Math.round(255 * t);
                Pos p = s.pos();
                if (needsBlocks(level, s) != open) continue;
                if (s.platform()) out.add(new Box(p.x() - 1, p.y(), p.z() - 1, 3, 255, g, 0));
                else              out.add(new Box(p.x(), p.y(), p.z(), 1, 255, g, 0));
            }
        }
        return out;
    }

    private static List<Box> selectionBoxes() {
        List<Box> out = new java.util.ArrayList<>();
        List<NucleusRouteHelper.Selection> sel = NucleusRouteHelper.selections();
        for (int i = 0; i < sel.size(); i++) {
            Pos p = sel.get(i).pos();
            if (i == 0)                     out.add(new Box(p.x(), p.y(), p.z(), 1, 255, 255, 255));
            else if (sel.get(i).build())    out.add(new Box(p.x(), p.y(), p.z(), 1, 0, 255, 110));
            else                            out.add(new Box(p.x(), p.y(), p.z(), 1, 80, 160, 255));
        }
        return out;
    }

    public static void render(PoseStack matrices, Camera camera, float tickDelta) {
        if (!NucleusRouteHelper.active()) return;
        Vec3     cam = camera.position();
        Matrix4f m   = matrices.last().pose();
        List<Box> routes = routeBoxes(false);
        List<Line> routeLines = routeLines();
        //? if <26.2 {
        /*List<Box> picks = selectionBoxes();
        picks.addAll(routeBoxes(true));
        MultiBufferSource.BufferSource imm = Minecraft.getInstance().renderBuffers().bufferSource();

        if (!routes.isEmpty()) {
            VertexConsumer vf = imm.getBuffer(RenderTypes.debugQuads());
            for (Box b : routes) addFill(vf, m, b, cam);
            imm.endBatch();
            VertexConsumer vl = imm.getBuffer(RenderTypes.lines());
            for (Box b : routes) addOutline(vl, m, b, cam);
            addLines(vl, m, routeLines, cam);
            imm.endBatch();
        }
        if (!picks.isEmpty()) {
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            VertexConsumer vf = imm.getBuffer(RenderTypes.debugQuads());
            for (Box b : picks) addFill(vf, m, b, cam);
            imm.endBatch();
            VertexConsumer vl = imm.getBuffer(RenderTypes.lines());
            for (Box b : picks) addOutline(vl, m, b, cam);
            imm.endBatch();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }
        *///?} else {
        SubmitNodeCollector collector = WorldRenderCollector.get();
        if (collector == null || (routes.isEmpty() && routeLines.isEmpty())) return;
        collector.submitCustomGeometry(matrices, RenderTypes.debugQuads(), (pose, vf) -> {
            for (Box b : routes) addFill(vf, m, b, cam);
        });
        collector.submitCustomGeometry(matrices, RenderTypes.lines(), (pose, vl) -> {
            for (Box b : routes) addOutline(vl, m, b, cam);
            addLines(vl, m, routeLines, cam);
        });
        //?}
    }

    //? if <26.2 {
    /*public static void renderAlwaysOnTop(PoseStack matrices, Camera camera, float tickDelta) {}
    *///?} else {
    public static void renderAlwaysOnTop(PoseStack matrices, Camera camera, float tickDelta) {
        if (!NucleusRouteHelper.active()) return;
        List<Box> boxes = selectionBoxes();
        boxes.addAll(routeBoxes(true));
        if (boxes.isEmpty()) return;

        Vec3     cam = camera.position();
        Matrix4f m   = matrices.last().pose();
        VertexConsumer vf = ImmediateDraw.begin(AlwaysOnTopRenderTypes.debugQuads());
        for (Box b : boxes) addFill(vf, m, b, cam);
        VertexConsumer vl = ImmediateDraw.begin(AlwaysOnTopRenderTypes.lines());
        for (Box b : boxes) addOutline(vl, m, b, cam);
    }
    //?}

    private static void addOutline(VertexConsumer vc, Matrix4f m, Box b, Vec3 cam) {
        float ax = (float) (b.x - GROW - cam.x), ay = (float) (b.y - GROW - cam.y), az = (float) (b.z - GROW - cam.z);
        float bx = (float) (b.x + b.w + GROW - cam.x), by = (float) (b.y + 1 + GROW - cam.y), bz = (float) (b.z + b.w + GROW - cam.z);
        int r = b.r, g = b.g, bl = b.b;
        line(vc, m, ax, ay, az, bx, ay, az,  1, 0, 0, r, g, bl);
        line(vc, m, bx, ay, az, bx, ay, bz,  0, 0, 1, r, g, bl);
        line(vc, m, bx, ay, bz, ax, ay, bz, -1, 0, 0, r, g, bl);
        line(vc, m, ax, ay, bz, ax, ay, az,  0, 0,-1, r, g, bl);
        line(vc, m, ax, by, az, bx, by, az,  1, 0, 0, r, g, bl);
        line(vc, m, bx, by, az, bx, by, bz,  0, 0, 1, r, g, bl);
        line(vc, m, bx, by, bz, ax, by, bz, -1, 0, 0, r, g, bl);
        line(vc, m, ax, by, bz, ax, by, az,  0, 0,-1, r, g, bl);
        line(vc, m, ax, ay, az, ax, by, az,  0, 1, 0, r, g, bl);
        line(vc, m, bx, ay, az, bx, by, az,  0, 1, 0, r, g, bl);
        line(vc, m, bx, ay, bz, bx, by, bz,  0, 1, 0, r, g, bl);
        line(vc, m, ax, ay, bz, ax, by, bz,  0, 1, 0, r, g, bl);
    }

    private static void line(VertexConsumer vc, Matrix4f m,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float nx, float ny, float nz, int r, int g, int b) {
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, OUTLINE_A).setNormal(nx, ny, nz).setLineWidth(3.0f);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, OUTLINE_A).setNormal(nx, ny, nz).setLineWidth(3.0f);
    }

    private static void addFill(VertexConsumer vc, Matrix4f m, Box b, Vec3 cam) {
        float ax = (float) (b.x - GROW - cam.x), ay = (float) (b.y - GROW - cam.y), az = (float) (b.z - GROW - cam.z);
        float bx = (float) (b.x + b.w + GROW - cam.x), by = (float) (b.y + 1 + GROW - cam.y), bz = (float) (b.z + b.w + GROW - cam.z);
        int r = b.r, g = b.g, bl = b.b;
        // Bottom
        quad(vc, m, ax,ay,az, bx,ay,az, bx,ay,bz, ax,ay,bz,  0,-1, 0, r, g, bl);
        quad(vc, m, ax,ay,bz, bx,ay,bz, bx,ay,az, ax,ay,az,  0, 1, 0, r, g, bl);
        // Top
        quad(vc, m, ax,by,az, ax,by,bz, bx,by,bz, bx,by,az,  0, 1, 0, r, g, bl);
        quad(vc, m, bx,by,az, bx,by,bz, ax,by,bz, ax,by,az,  0,-1, 0, r, g, bl);
        // North (-Z)
        quad(vc, m, ax,ay,az, ax,by,az, bx,by,az, bx,ay,az,  0, 0,-1, r, g, bl);
        quad(vc, m, bx,ay,az, bx,by,az, ax,by,az, ax,ay,az,  0, 0, 1, r, g, bl);
        // South (+Z)
        quad(vc, m, ax,ay,bz, bx,ay,bz, bx,by,bz, ax,by,bz,  0, 0, 1, r, g, bl);
        quad(vc, m, ax,by,bz, bx,by,bz, bx,ay,bz, ax,ay,bz,  0, 0,-1, r, g, bl);
        // West (-X)
        quad(vc, m, ax,ay,az, ax,ay,bz, ax,by,bz, ax,by,az, -1, 0, 0, r, g, bl);
        quad(vc, m, ax,by,az, ax,by,bz, ax,ay,bz, ax,ay,az,  1, 0, 0, r, g, bl);
        // East (+X)
        quad(vc, m, bx,ay,az, bx,by,az, bx,by,bz, bx,ay,bz,  1, 0, 0, r, g, bl);
        quad(vc, m, bx,ay,bz, bx,by,bz, bx,by,az, bx,ay,az, -1, 0, 0, r, g, bl);
    }

    private static void quad(VertexConsumer vc, Matrix4f m,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float nx, float ny, float nz, int r, int g, int b) {
        vc.addVertex(m, x0, y0, z0).setColor(r, g, b, FILL_A).setNormal(nx, ny, nz);
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, FILL_A).setNormal(nx, ny, nz);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, FILL_A).setNormal(nx, ny, nz);
        vc.addVertex(m, x3, y3, z3).setColor(r, g, b, FILL_A).setNormal(nx, ny, nz);
    }
}
