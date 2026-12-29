package com.oliver.botanikos.mixin;

import java.util.List;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class BotanikosBreakParticlesMixin {
    @Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
    private void botanikos$limitBreakParticles(BlockPos pos, BlockState state, CallbackInfo callback) {
        if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("botanikos")) {
            return;
        }
        callback.cancel();
        if (!state.shouldSpawnTerrainParticles()) {
            return;
        }
        ClientLevel world = (ClientLevel) (Object) this;
        var shape = state.getShape(world, pos);
        if (shape.isEmpty()) {
            return;
        }

        // Sample the entire outline by volume so large crowns get an even burst.
        List<AABB> boxes = shape.toAabbs();
        double total = 0.0;
        for (var part : boxes) total += botanikos$volume(part);
        if (total <= 0.0) {
            return;
        }
        Vec3 center = shape.bounds().getCenter();
        RandomSource random = world.getRandom();
        var particles = net.minecraft.client.Minecraft.getInstance().particleEngine;
        int index = 0;
        AABB box = boxes.get(index);
        double boundary = botanikos$volume(box);
        for (int sample = 0; sample < 16; sample++) {
            double target = (sample + random.nextDouble()) * total / 16;
            while (boundary <= target && index + 1 < boxes.size()) {
                box = boxes.get(++index);
                boundary += botanikos$volume(box);
            }
            double x = Mth.lerp(random.nextDouble(), box.minX, box.maxX);
            double y = Mth.lerp(random.nextDouble(), box.minY, box.maxY);
            double z = Mth.lerp(random.nextDouble(), box.minZ, box.maxZ);
            Vec3 speed = new Vec3(x - center.x, y - center.y, z - center.z).normalize().scale(0.48);
            particles.add(new TerrainParticle(world, pos.getX() + x, pos.getY() + y, pos.getZ() + z,
                speed.x, speed.y, speed.z, state, pos));
        }
    }

    private static double botanikos$volume(AABB box) {
        return (box.maxX - box.minX) * (box.maxY - box.minY) * (box.maxZ - box.minZ);
    }
}
