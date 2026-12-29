package com.oliver.botanikos.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.botanikos.TopiaryRaycast;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockGetter.class)
public interface TopiaryBlockViewMixin {
    @WrapOperation(method = "clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/BlockGetter;traverseBlocks(Lnet/minecraft/world/phys/Vec3;"
            + "Lnet/minecraft/world/phys/Vec3;Ljava/lang/Object;Ljava/util/function/BiFunction;Ljava/util/function/Function;)Ljava/lang/Object;"))
    private Object botanikos$targetCrowns(Vec3 from, Vec3 end, Object context, BiFunction<?, ?, ?> step,
                                         Function<?, ?> miss, Operation<Object> original) {
        ClipContext ray = (ClipContext) context;
        if (!((Object) this instanceof Level world) || !TopiaryRaycast.isOutline(ray)) {
            return original.call(from, end, context, step, miss);
        }
        return TopiaryRaycast.cast(world, ray, () -> (BlockHitResult) original.call(from, end, context, step, miss));
    }
}
