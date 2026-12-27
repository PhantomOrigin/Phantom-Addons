package com.phantomaddons.features.slayers;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.utils.TextUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
//? if <26.2 {
/*import net.minecraft.client.renderer.MultiBufferSource;
*///?} else {
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.phantomaddons.utils.WorldRenderCollector;
//?}
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class BloodIchorLine {

    private static final Pattern COUNTDOWN = Pattern.compile("[0-9]*\\.[0-9]*s");
    private static final double RANGE = 30.0;
    private static final double STEP = 0.5;
    private static final float LINE_WIDTH = 3.0f;
    private static final double LIFT = 0.02;
    private static final int MAX_DROP = 10;

    private static ArmorStand chalice;

    private BloodIchorLine() {}

    public static void reset() {
        chalice = null;
    }

    public static void tick(Minecraft mc) {
        SlayerBosses.Boss mine = SlayerBosses.mine();
        if (mc.level == null || !PhantomConfig.isSlayerIchorLineEnabled()
                || !SlayerQuest.fighting(SlayerType.VAMPIRE) || mine == null) {
            chalice = null;
            return;
        }
        Vec3 from = mine.position();
        ArmorStand best = null;
        double bestSq = RANGE * RANGE;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand)) continue;
            Component name = stand.getCustomName();
            if (name == null || !COUNTDOWN.matcher(TextUtil.stripColor(name.getString()).trim()).matches()) continue;
            double d = stand.position().distanceToSqr(from);
            if (d < bestSq) {
                bestSq = d;
                best = stand;
            }
        }
        chalice = best;
    }

    public static void render(PoseStack matrices, Camera camera, float tickDelta) {
        ArmorStand target = chalice;
        SlayerBosses.Boss mine = SlayerBosses.mine();
        if (target == null || target.isRemoved() || mine == null || mine.entity == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        List<Vec3> path = path(mc.level, mine.entity, target, tickDelta);
        int rgb = PhantomConfig.getSlayerIchorLineColor();
        int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
        Vec3 cam = camera.position();
        Matrix4f m = new Matrix4f(matrices.last().pose());

        //? if <26.2 {
        /*MultiBufferSource.BufferSource imm = mc.renderBuffers().bufferSource();
        draw(imm.getBuffer(RenderTypes.lines()), m, path, cam, r, g, b);
        imm.endBatch(RenderTypes.lines());
        *///?} else {
        SubmitNodeCollector collector = WorldRenderCollector.get();
        if (collector == null) return;

        Vec3 anchor = path.get(0).subtract(cam);
        matrices.pushPose();
        matrices.translate(anchor.x, anchor.y, anchor.z);
        collector.submitCustomGeometry(matrices, RenderTypes.lines(), (pose, vc) -> draw(vc, m, path, cam, r, g, b));
        matrices.popPose();
        //?}
    }

    private static List<Vec3> path(Level level, LivingEntity boss, ArmorStand target, float tickDelta) {
        double x1 = Mth.lerp(tickDelta, boss.xo, boss.getX());
        double y1 = Mth.lerp(tickDelta, boss.yo, boss.getY());
        double z1 = Mth.lerp(tickDelta, boss.zo, boss.getZ());
        double x2 = target.getX(), z2 = target.getZ();
        double y2 = ground(level, x2, target.getY(), z2, MAX_DROP);

        double dx = x2 - x1, dz = z2 - z1;
        int steps = Math.max(1, (int) Math.ceil(Math.sqrt(dx * dx + dz * dz) / STEP));
        List<Vec3> out = new ArrayList<>(steps + 1);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double x = x1 + dx * t, z = z1 + dz * t;
            out.add(new Vec3(x, ground(level, x, Mth.lerp(t, y1, y2) + 1.0, z, MAX_DROP) + LIFT, z));
        }
        return out;
    }

    static double ground(Level level, double x, double y, double z, int maxDrop) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z), top = Mth.floor(y);
        for (int by = top; by >= top - maxDrop && by >= level.getMinY(); by--) {
            pos.set(bx, by, bz);
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty()) return by + shape.max(Direction.Axis.Y);
        }
        return y;
    }

    private static void draw(VertexConsumer vc, Matrix4f m, List<Vec3> path, Vec3 cam, int r, int g, int b) {
        for (int i = 0; i + 1 < path.size(); i++) {
            Vec3 a = path.get(i).subtract(cam), c = path.get(i + 1).subtract(cam);
            Vec3 n = c.subtract(a);
            if (n.lengthSqr() == 0) continue;
            n = n.normalize();
            vc.addVertex(m, (float) a.x, (float) a.y, (float) a.z).setColor(r, g, b, 255)
                    .setNormal((float) n.x, (float) n.y, (float) n.z).setLineWidth(LINE_WIDTH);
            vc.addVertex(m, (float) c.x, (float) c.y, (float) c.z).setColor(r, g, b, 255)
                    .setNormal((float) n.x, (float) n.y, (float) n.z).setLineWidth(LINE_WIDTH);
        }
    }
}
