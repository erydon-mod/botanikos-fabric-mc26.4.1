package com.oliver.botanikos;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

final class PlantingSurface {
    private PlantingSurface() {
    }

    // Picking a plant along a chunk boundary must never load the next chunk.
    static BlockState outlineNeighbor(BlockGetter world, BlockPos pos) {
        if (world instanceof Level level) {
            var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
            return chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
        }
        return world.getBlockState(pos);
    }

    static int layersUnder(BlockGetter view, BlockPos pos) {
        BlockPos support = pos.below();
        return layersAt(view, support, view.getBlockState(support));
    }

    static int layersAt(BlockGetter view, BlockPos pos, BlockState support) {
        if (LawnSlope.isFullWidthLayer(view, pos, support)) {
            return support.getValue(BlockStateProperties.LAYERS);
        }
        return support.hasProperty(BlockStateProperties.SLAB_TYPE) && support.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.BOTTOM ? 4 : 8;
    }

    static float verticalOffset(int layers) {
        return (layers - 8) / 8.0f;
    }

    static class PlantedItem extends BlockItem {
        PlantedItem(Block block, Properties properties) {
            super(block, properties);
        }

        @Override
        public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
            BlockGetter view = context.getLevel();
            BlockPos pos = context.getClickedPos();
            if (!LawnSlope.isFullWidthLayer(view, pos, view.getBlockState(pos))) {
                return context;
            }
            // Thin vanilla snow is replaceable. Preserve it just like a Conquest or Botanikos layer.
            Direction direction = context.replacingClickedOnBlock() ? context.getClickedFace() : Direction.UP;
            BlockPos destination = pos.relative(direction);
            BlockPlaceContext moved = BlockPlaceContext.at(context, destination, direction);
            return moved.replacingClickedOnBlock()
                && !LawnSlope.isFullWidthLayer(view, destination, view.getBlockState(destination)) ? moved : null;
        }
    }
}
