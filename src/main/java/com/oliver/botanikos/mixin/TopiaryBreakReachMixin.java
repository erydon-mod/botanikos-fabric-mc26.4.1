package com.oliver.botanikos.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.oliver.botanikos.TopiaryInteraction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlayerGameMode.class)
abstract class TopiaryBreakReachMixin {
    @Shadow @Final protected ServerPlayer player;

    @ModifyExpressionValue(method = "handleBlockBreakAction", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;isWithinBlockInteractionRange(Lnet/minecraft/core/BlockPos;D)Z"))
    private boolean botanikos$canReach(boolean vanilla, BlockPos pos) {
        if (vanilla) return true;
        Vec3 center = Vec3.atCenterOf(pos);
        return TopiaryInteraction.reachPoint(player, center, null) != center;
    }
}
