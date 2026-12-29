package com.oliver.botanikos.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.oliver.botanikos.TopiaryRaycast;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.ClipContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClipContext.class)
abstract class TopiaryRaycastContextMixin implements TopiaryRaycast.ContextAccess {
    @Shadow @Final private ClipContext.Block block;

    @Override
    public ClipContext.Block botanikos$shapeType() {
        return block;
    }

    @ModifyReturnValue(method = "getBlockShape", at = @At("RETURN"))
    private VoxelShape botanikos$deferCrown(VoxelShape shape, BlockState state) {
        return TopiaryRaycast.skipAnchorShape((ClipContext) (Object) this, state) ? Shapes.empty() : shape;
    }
}
