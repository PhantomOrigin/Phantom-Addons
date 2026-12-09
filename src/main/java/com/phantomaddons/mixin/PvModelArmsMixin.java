package com.phantomaddons.mixin;

import com.phantomaddons.features.pv.PvDimmable;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public class PvModelArmsMixin {

    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void phantomaddons$liftArms(HumanoidRenderState state, CallbackInfo ci) {
        float lift = ((PvDimmable) state).phantomaddons$getArmLift();
        if (lift == 0f) return;
        rightArm.zRot += lift;
        leftArm.zRot -= lift;
    }
}
