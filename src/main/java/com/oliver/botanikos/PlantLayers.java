package com.oliver.botanikos;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;

import java.util.LinkedHashMap;
import java.util.Map;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS;

/** Layers set the planting level. They never edit the support block or adjacent rows. */
public final class PlantLayers {
    private PlantLayers() {}

    public static BlockState connections(BlockGetter world, BlockPos pos, BlockState state) {
        return state.getBlock() instanceof BoxEdgingBlock hedge
            ? hedge.updateConnections(state, world, pos) : state;
    }

    private static boolean crown(BlockState state, int layers) {
        return state.getBlock() instanceof TopiaryBlock && state.hasProperty(LAYERS) && state.getValue(LAYERS) == layers;
    }

    /** Collect before writing so a protected piece cannot leave a half-moved column. */
    public static Map<BlockPos, BlockState> edits(BlockGetter world, BlockPos pos, BlockState start, BlockState desired) {
        if (!start.hasProperty(LAYERS) || start.getValue(LAYERS).equals(desired.getValue(LAYERS))) return Map.of(pos, desired);
        int before = start.getValue(LAYERS), after = desired.getValue(LAYERS);
        var changes = new LinkedHashMap<BlockPos, BlockState>();
        if (start.getBlock() instanceof BoxEdgingBlock) {
            // Every stacked piece inherits its level from the hedge immediately below.
            BlockPos base = pos;
            while (base.getY() > world.getMinY() && world.getBlockState(base.below()).is(start.getBlock())) {
                base = base.below();
            }
            for (BlockPos at = base; at.getY() < (world.getMaxY() + 1); at = at.above()) {
                var state = world.getBlockState(at);
                if (!state.is(start.getBlock())) break;
                changes.put(at, connections(world, at, state.setValue(LAYERS, after)));
            }
        } else if (crown(start, before)) {
            // Crowns occupy one anchor each. A size-three support is three cells below its crown.
            BlockPos base = pos;
            while (true) {
                BlockPos lower = null;
                for (int gap = 1; gap <= 3 && base.getY() - gap >= world.getMinY(); gap++) {
                    var candidate = world.getBlockState(base.below(gap));
                    if (crown(candidate, before) && candidate.getValue(TopiaryBlock.SIZE) == gap) {
                        lower = base.below(gap);
                        break;
                    }
                }
                if (lower == null) break;
                base = lower;
            }
            for (BlockPos at = base; at.getY() < (world.getMaxY() + 1);) {
                var state = world.getBlockState(at);
                if (!crown(state, before)) break;
                changes.put(at, at.equals(pos) ? desired : state.setValue(LAYERS, after));
                at = at.above(state.getValue(TopiaryBlock.SIZE));
            }
        } else {
            return Map.of(pos, desired);
        }
        return changes;
    }
}
