package com.oliver.botanikos.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.oliver.botanikos.TopiaryRaycast;
import com.oliver.botanikos.axiom.AxiomPlantRaycast;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.moulberry.axiom.RayCaster", remap = false)
abstract class AxiomPlantRaycastMixin {
    @Unique private static final String BOTANIKOS_RAYCAST_NAMED = "raycast(Lnet/minecraft/world/level/Level;Lorg/joml/Vector3d;"
        + "Lorg/joml/Vector3d;ZZZ)Lcom/moulberry/axiom/RayCaster$RaycastResult;";

    @WrapOperation(method = BOTANIKOS_RAYCAST_NAMED, at = @At(value = "INVOKE", remap = true,
        target = "Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"),
        require = 0)
    private static VoxelShape botanikos$deferOverhang(BlockState state, BlockGetter world, BlockPos pos,
                                                     CollisionContext context, Operation<VoxelShape> original,
                                                     @Local(argsOnly = true, ordinal = 0) boolean selections,
                                                     @Local(argsOnly = true, ordinal = 2) boolean includePassable) {
        if (TopiaryRaycast.isOverhangingPlant(state) && AxiomPlantRaycast.shouldDefer(selections, includePassable)) {
            return Shapes.empty();
        }
        return original.call(state, world, pos, context);
    }

    @Inject(method = BOTANIKOS_RAYCAST_NAMED, at = @At("RETURN"),
        cancellable = true, require = 0)
    private static void botanikos$targetOverhang(Level world, Vector3d origin, Vector3d direction, boolean selections,
                                                 boolean fluids, boolean includePassable, CallbackInfoReturnable<Object> callback) {
        AxiomPlantRaycast.sawReturnHook();
        if (!AxiomPlantRaycast.enabled(selections, includePassable)) {
            return;
        }
        Object original = callback.getReturnValue();
        Object selected = AxiomPlantRaycast.closest(world, origin, direction, original);
        if (selected != original) {
            callback.setReturnValue(selected);
        }
    }
}
