package com.oliver.botanikos;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

final class TopiaryBlockItem extends PlantingSurface.PlantedItem {
    TopiaryBlockItem(TopiaryBlock topiary, Properties properties) {
        super(topiary, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (context.getClickedFace() != Direction.UP || context.replacingClickedOnBlock()) {
            return super.place(context);
        }
        Level world = context.getLevel();
        BlockPos anchor = context.getClickedPos().below();
        BlockState lower = world.getBlockState(anchor);
        if (!(lower.getBlock() instanceof TopiaryBlock topiary) || !lower.hasProperty(TopiaryBlock.SIZE)) {
            return super.place(context);
        }
        TopiaryBlock held = heldPlant(context.getItemInHand().getItem());
        if (held != null && held.canonicalBlock() == topiary && !context.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }
        BlockPos destination = anchor.above(lower.getValue(TopiaryBlock.SIZE));
        Player player = context.getPlayer();
        if (world.isOutsideBuildHeight(destination) || !world.getBlockState(destination).isAir()
            || player != null && world instanceof net.minecraft.server.level.ServerLevel server && !player.mayInteract(server, destination)
            || !hitsCrownTop(world, anchor, lower, context.getClickLocation())) {
            return InteractionResult.FAIL;
        }
        return super.place(new StackPlacement(context, destination, lower.getValue(TopiaryBlock.LAYERS)));
    }

    private static boolean hitsCrownTop(Level world, BlockPos anchor, BlockState state, Vec3 hit) {
        int size = state.getValue(TopiaryBlock.SIZE);
        float bottom = TopiaryDimensions.anchorVerticalOffset(state.getValue(TopiaryBlock.LAYERS));
        if (hit.y < anchor.getY() + bottom + TopiaryDimensions.crownClearance(size)) {
            return false;
        }
        Vec3 margin = new Vec3(0.0, 1.0 / 32.0, 0.0);
        BlockHitResult top = state.getShape(world, anchor).clip(hit.add(margin), hit.subtract(margin), anchor);
        return top != null && top.getDirection() == Direction.UP && hit.distanceToSqr(top.getLocation()) < 1.0 / 65536.0;
    }

    @Override
    protected BlockState getPlacementState(BlockPlaceContext context) {
        TopiaryBlock plant = heldPlant(context.getItemInHand().getItem());
        BlockState state = (plant == null ? getBlock() : plant).getStateForPlacement(context);
        if (state == null || !canPlace(context, state)) {
            return null;
        }
        if (context instanceof StackPlacement stack) {
            state = state.setValue(TopiaryBlock.LAYERS, stack.layers);
        }
        var properties = context.getItemInHand().get(DataComponents.BLOCK_STATE);
        BlockState placed = properties == null ? state : properties.apply(state);
        if (context instanceof StackPlacement stack && placed.getValue(TopiaryBlock.LAYERS) != stack.layers) {
            return null;
        }
        int size = placed.getValue(TopiaryBlock.SIZE);
        return context.getClickedPos().getY() + size <= (context.getLevel().getMaxY() + 1) ? state : null;
    }

    static TopiaryBlock heldPlant(Item item) {
        if (item instanceof TopiaryBlockItem topiary) {
            return (TopiaryBlock) topiary.getBlock();
        }
        return item instanceof LegacyItem legacy ? legacy.block : null;
    }

    private static final class StackPlacement extends BlockPlaceContext {
        private final int layers;

        StackPlacement(BlockPlaceContext original, BlockPos destination, int layers) {
            super(original.getLevel(), original.getPlayer(), original.getHand(), original.getItemInHand(),
                new BlockHitResult(Vec3.atBottomCenterOf(destination), Direction.UP, destination, false));
            this.layers = layers;
        }
    }

    static final class LegacyItem extends Item {
        private final TopiaryBlock block;

        LegacyItem(TopiaryBlock block, Properties properties) {
            super(properties);
            this.block = block;
        }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            TopiaryBlockItem canonical = (TopiaryBlockItem) block.canonicalBlock().asItem();
            return canonical.place(new BlockPlaceContext(context));
        }


    }
}
