package com.oliver.botanikos;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;

/** Convert older shrubs after chunk deserialization, including assemblies spanning chunk boundaries. */
final class LegacyTopiary {
    private LegacyTopiary() {
    }

    static void register() {
        Map<ServerLevel, Set<BlockPos>> pending = new HashMap<>();
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk, generated) -> {
            var sections = chunk.getSections();
            for (int index = 0; index < sections.length; index++) {
                var section = sections[index];
                if (section.hasOnlyAir() || !section.maybeHas(TopiaryBlock::isLegacyState)) {
                    continue;
                }
                int baseY = world.getMinY() + (index << 4);
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            BlockState state = section.getBlockState(x, y, z);
                            if (TopiaryBlock.isLegacyState(state)) {
                                BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + x, baseY + y,
                                    chunk.getPos().getMinBlockZ() + z);
                                BlockPos origin = TopiaryBlock.isLegacyPart(state)
                                    ? ((TopiaryBlock) state.getBlock()).origin(pos, state) : pos;
                                pending.computeIfAbsent(world, unused -> new HashSet<>()).add(origin);
                            }
                        }
                    }
                }
            }
        });
        // A chunk-load callback can precede the chunk becoming visible through the world's lookup.
        ServerTickEvents.END_LEVEL_TICK.register(world -> {
            Set<BlockPos> origins = pending.remove(world);
            if (origins == null) {
                return;
            }
            for (BlockPos origin : origins) {
                if (world.hasChunkAt(origin)) {
                    BlockState state = world.getBlockState(origin);
                    if (TopiaryBlock.isLegacyState(state)) {
                        world.scheduleTick(origin, state.getBlock(), 1);
                    }
                }
            }
        });
        ServerLevelEvents.UNLOAD.register((server, world) -> pending.remove(world));
    }
}
