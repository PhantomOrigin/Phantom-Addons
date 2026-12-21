package com.phantomaddons.features.misckuudra;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.pv.PvGear;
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
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

import java.util.Locale;

public final class FireVeilOverlay {

    private static final String WAND_ID = "FIRE_VEIL_WAND";
    private static final double RADIUS = 3.5;
    private static final long DURATION_MS = 5000L;
    private static final int SEGMENTS = 96;
    private static final float LINE_WIDTH = 3.0f;
    private static final int LINE_ALPHA = 255;
    private static final double LIFT = 0.02;
    private static final int MAX_DROP = 16;

    private static long castAt;

    private FireVeilOverlay() {}

    public static void reset() {
        castAt = 0L;
    }

    public static void onUse(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !PhantomConfig.isFireVeilOverlayEnabled()) return;
        if (player != Minecraft.getInstance().player) return;
        if (isFireVeil(player.getMainHandItem())) castAt = System.currentTimeMillis();
    }

    private static boolean isFireVeil(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (WAND_ID.equals(PvGear.id(stack))) return true;
        return stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains("fire veil");
    }

    private static boolean active() {
        return castAt > 0L && System.currentTimeMillis() - castAt <= DURATION_MS;
    }

    public static void render(PoseStack matrices, Camera camera, float tickDelta) {
        if (!PhantomConfig.isFireVeilOverlayEnabled() || !active()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        Player p = mc.player;
        double x = Mth.lerp(tickDelta, p.xo, p.getX());
        double y = Mth.lerp(tickDelta, p.yo, p.getY());
        double z = Mth.lerp(tickDelta, p.zo, p.getZ());
        double ground = (p.onGround() ? y : groundBelow(mc.level, x, y, z)) + LIFT;

        int rgb = PhantomConfig.getFireVeilOverlayColor();
        int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;

        Vec3 cam = camera.position();
        double cx = x - cam.x, cy = ground - cam.y, cz = z - cam.z;
        Matrix4f m = new Matrix4f(matrices.last().pose());

        //? if <26.2 {
        /*MultiBufferSource.BufferSource imm = mc.renderBuffers().bufferSource();
        circle(imm.getBuffer(RenderTypes.lines()), m, cx, cy, cz, r, g, b);
        imm.endBatch(RenderTypes.lines());
        *///?} else {
        SubmitNodeCollector collector = WorldRenderCollector.get();
        if (collector == null) return;

        matrices.pushPose();
        matrices.translate(cx, cy, cz);
        collector.submitCustomGeometry(matrices, RenderTypes.lines(), (pose, vl) -> circle(vl, m, cx, cy, cz, r, g, b));
        matrices.popPose();
        //?}
    }

    private static double groundBelow(Level level, double x, double y, double z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z), top = Mth.floor(y);
        for (int by = top; by >= top - MAX_DROP && by >= level.getMinY(); by--) {
            pos.set(bx, by, bz);
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty()) return by + shape.max(Direction.Axis.Y);
        }
        return y;
    }

    private static void circle(VertexConsumer vc, Matrix4f m, double cx, double cy, double cz, int r, int g, int b) {
        for (int i = 0; i < SEGMENTS; i++) {
            double a1 = Math.PI * 2.0 * i / SEGMENTS, a2 = Math.PI * 2.0 * (i + 1) / SEGMENTS;
            float x1 = (float) (cx + Math.cos(a1) * RADIUS), z1 = (float) (cz + Math.sin(a1) * RADIUS);
            float x2 = (float) (cx + Math.cos(a2) * RADIUS), z2 = (float) (cz + Math.sin(a2) * RADIUS);
            float y = (float) cy;
            float dx = x2 - x1, dz = z2 - z1;
            float len = (float) Math.sqrt(dx * dx + dz * dz);
            if (len == 0f) continue;
            float nx = dx / len, nz = dz / len;
            vc.addVertex(m, x1, y, z1).setColor(r, g, b, LINE_ALPHA).setNormal(nx, 0f, nz).setLineWidth(LINE_WIDTH);
            vc.addVertex(m, x2, y, z2).setColor(r, g, b, LINE_ALPHA).setNormal(nx, 0f, nz).setLineWidth(LINE_WIDTH);
        }
    }
}
