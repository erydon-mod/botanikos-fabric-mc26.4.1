package com.oliver.botanikos;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;

public final class TopiaryInteraction {
    private TopiaryInteraction() {
    }

    /** Only grant extra reach to a visible overhang hit within the player’s interaction range. */
    public static Vec3 reachPoint(ServerPlayer player, Vec3 center, Vec3 clicked) {
        Vec3 eye = player.getEyePosition();
        double reach = player.blockInteractionRange() + 1.0;
        double reachSquared = reach * reach;
        double distanceSquared = eye.distanceToSqr(center);
        boolean insideCellTolerance = clicked == null || (Math.abs(clicked.x - center.x) < 1.0
            && Math.abs(clicked.y - center.y) < 1.0 && Math.abs(clicked.z - center.z) < 1.0);
        if (clicked != null && insideCellTolerance) {
            return center;
        }
        // A large grass plume can be three blocks above the anchor centre and slightly off-axis.
        if (distanceSquared > (reach + 3.5) * (reach + 3.5)) {
            return center;
        }
        if (clicked != null && !(clicked.distanceToSqr(eye) <= reachSquared + 0.0001)) {
            return center;
        }
        ServerLevel world = player.level();
        BlockPos anchor = BlockPos.containing(center);
        if (!world.hasChunkAt(anchor) || !TopiaryRaycast.isOverhangingPlant(world.getBlockState(anchor))) {
            return center;
        }
        Vec3 direction = clicked == null ? player.getViewVector(1.0f) : clicked.subtract(eye).normalize();
        var hit = world.clip(new ClipContext(eye, eye.add(direction.scale(reach)),
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(anchor)
            && (clicked == null || clicked.distanceToSqr(hit.getLocation()) < 0.0025)) {
            return hit.getLocation();
        }
        return center;
    }
}
