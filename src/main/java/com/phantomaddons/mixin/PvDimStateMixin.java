package com.phantomaddons.mixin;

import com.phantomaddons.features.pv.PvDimmable;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public class PvDimStateMixin implements PvDimmable {

    @Unique private int phantomaddons$dim;
    @Unique private int phantomaddons$hidden;
    @Unique private float phantomaddons$armLift;

    @Override
    public void phantomaddons$setDim(int dim) { phantomaddons$dim = dim; }

    @Override
    public int phantomaddons$getDim() { return phantomaddons$dim; }

    @Override
    public void phantomaddons$setHidden(int hidden) { phantomaddons$hidden = hidden; }

    @Override
    public int phantomaddons$getHidden() { return phantomaddons$hidden; }

    @Override
    public void phantomaddons$setArmLift(float radians) { phantomaddons$armLift = radians; }

    @Override
    public float phantomaddons$getArmLift() { return phantomaddons$armLift; }
}
