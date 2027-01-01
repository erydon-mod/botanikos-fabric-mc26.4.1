package com.oliver.botanikos;

import com.oliver.botanikos.options.OptionPolicy;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

public class MowedLawnBlock extends HorizontalDirectionalBlock implements GardenTips {
    // Every slope contains this base and central plateau. The upper face still culls under solid cover.
    private static final VoxelShape FULL_LAWN_OCCLUSION = Shapes.or(
        box(0, 0, 0, 16, 14, 16), box(5, 14, 5, 11, 16, 11));

    public MowedLawnBlock(Properties properties) {
        super(properties);
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    public InteractionResult useItemOn(ItemStack heldStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand,
                              BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()
                || !OptionPolicy.primary(state, heldStack, player.getOffhandItem(), player.isSecondaryUseActive())) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (world instanceof net.minecraft.server.level.ServerLevel server && player.mayInteract(server, pos)) {
            var facing = state.getValue(FACING);
            world.setBlock(pos, state.setValue(FACING, player.isSecondaryUseActive()
                ? facing.getCounterClockWise() : facing.getClockWise()), Block.UPDATE_ALL);
        }
        return InteractionResult.SUCCESS;
    }

    public void addGardenTips(List<Component> tooltip) {
        tooltip.add(Component.translatable("tooltip.botanikos.lawn.direction").withStyle(ChatFormatting.GRAY));
        if (this instanceof MowedLawnLayerBlock) {
            tooltip.add(Component.translatable("tooltip.botanikos.lawn.layers").withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state) {
        return FULL_LAWN_OCCLUSION;
    }

    @Override
    public int getLightDampening(BlockState state) {
        // A bevel exposes a neighbour's rim, but light still cannot pass through the soil.
        return state.canOcclude() ? 15 : super.getLightDampening(state);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
