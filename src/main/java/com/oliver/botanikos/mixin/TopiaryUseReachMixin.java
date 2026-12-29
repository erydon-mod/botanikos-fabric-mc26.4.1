package com.oliver.botanikos.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.oliver.botanikos.TopiaryInteraction;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class TopiaryUseReachMixin {
    @Shadow public ServerPlayer player;

    @ModifyExpressionValue(method = "handleUseItemOn", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;isWithinBlockInteractionRange(Lnet/minecraft/core/BlockPos;D)Z"))
    private boolean botanikos$canReach(boolean vanilla, ServerboundUseItemOnPacket packet) {
        if (vanilla) return true;
        var hit = packet.hitResult();
        Vec3 center = Vec3.atCenterOf(hit.getBlockPos());
        return TopiaryInteraction.reachPoint(player, center, hit.getLocation()) != center;
    }

    @ModifyExpressionValue(method = "handleUseItemOn", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/phys/Vec3;atCenterOf(Lnet/minecraft/core/Vec3i;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 botanikos$crownReach(Vec3 center, ServerboundUseItemOnPacket packet) {
        return TopiaryInteraction.reachPoint(player, center, packet.hitResult().getLocation());
    }
}
