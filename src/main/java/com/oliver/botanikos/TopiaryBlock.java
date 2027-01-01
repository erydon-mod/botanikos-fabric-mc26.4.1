package com.oliver.botanikos;

import com.oliver.botanikos.options.OptionPolicy;

import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

public class TopiaryBlock extends Block implements GardenTips {
    public static final IntegerProperty SIZE = IntegerProperty.create("size", 1, 3);
    static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    // Earlier saves store a block for every cell. New values describe the single planting block.
    private static final IntegerProperty MEDIUM_PART = IntegerProperty.create("part", 0, 11);
    private static final IntegerProperty LARGE_PART = IntegerProperty.create("part", 0, 27);

    private final int legacySize;
    private final TopiaryBlock canonical;
    private final TopiaryForm form;

    TopiaryBlock(Properties properties, TopiaryForm form) {
        this(properties, 1, null, form);
    }

    private TopiaryBlock(Properties properties, int legacySize, TopiaryBlock canonical, TopiaryForm form) {
        super(properties);
        this.form = form;
        this.legacySize = legacySize;
        this.canonical = canonical == null ? this : canonical;
        registerDefaultState(legacySize == 1 ? getStateDefinition().any().setValue(SIZE, 1).setValue(LAYERS, 8)
            : stateForPart(partCount()));
    }

    IntegerProperty partProperty() {
        return null;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        IntegerProperty property = partProperty();
        if (property != null) {
            builder.add(property);
        } else {
            builder.add(SIZE, LAYERS);
        }
    }

    int partCount() {
        return legacySize * legacySize * legacySize;
    }

    BlockState stateForPart(int part) {
        IntegerProperty property = partProperty();
        BlockState state = getStateDefinition().any();
        return property == null ? state : state.setValue(property, part);
    }

    BlockPos partPosition(BlockPos origin, int part) {
        return origin.offset(localX(part), localY(part), localZ(part));
    }

    BlockPos origin(BlockPos pos, BlockState state) {
        int part = part(state);
        return pos.offset(-localX(part), -localY(part), -localZ(part));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level world = context.getLevel();
        BlockPos pos = context.getClickedPos();
        return pos.getY() + legacySize <= (world.getMaxY() + 1) ? plantedState(world, pos, legacySize) : null;
    }

    private BlockState plantedState(BlockGetter world, BlockPos pos, int size) {
        return canonical.defaultBlockState().setValue(SIZE, size).setValue(LAYERS, PlantingSurface.layersUnder(world, pos));
    }

    TopiaryBlock canonicalBlock() {
        return canonical;
    }

    public static boolean supportsCrown(BlockGetter world, BlockPos pos, BlockState state) {
        BlockState above = world.getBlockState(pos.above(state.getValue(SIZE)));
        return above.getBlock() instanceof TopiaryBlock && above.hasProperty(LAYERS)
            && above.getValue(LAYERS).equals(state.getValue(LAYERS));
    }

    @Override
    public InteractionResult useItemOn(ItemStack heldStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand,
                              BlockHitResult hit) {
        TopiaryBlock held = TopiaryBlockItem.heldPlant(heldStack.getItem());
        if (this != canonical || hand != InteractionHand.MAIN_HAND || player.isSpectator()
                || heldStack.isEmpty() && TopiaryBlockItem.heldPlant(player.getOffhandItem().getItem()) != null
                || held != null && (held.canonical != this || player.isSecondaryUseActive())
                || held == null && !OptionPolicy.primary(state, heldStack, player.getOffhandItem(), player.isSecondaryUseActive())) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        int availableSizes = Math.min(3, (world.getMaxY() + 1) - pos.getY());
        int currentSize = state.getValue(SIZE);
        if (supportsCrown(world, pos, state)) {
            return InteractionResult.SUCCESS;
        }
        int nextSize = Math.floorMod(currentSize - 1 + (player.isSecondaryUseActive() ? -1 : 1), availableSizes) + 1;
        if (world instanceof net.minecraft.server.level.ServerLevel server && player.mayInteract(server, pos)) {
            world.setBlock(pos, state.setValue(SIZE, nextSize), Block.UPDATE_ALL);
        }
        return InteractionResult.SUCCESS;
    }

    public void addGardenTips(List<Component> tooltip) {
        if (this == canonical) {
            tooltip.add(Component.translatable("tooltip.botanikos.topiary.resize").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.botanikos.topiary.stack").withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader world, BlockPos pos, BlockState state, boolean includeData) {
        return new ItemStack(canonical);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (this == canonical) {
            return TopiaryShapes.planted(form, state.getValue(SIZE), state.getValue(LAYERS));
        }
        int part = part(state);
        return part >= partCount() ? TopiaryShapes.whole(legacySize, part - partCount())
            : TopiaryShapes.forPart(legacySize, part);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    static boolean isCrownAnchor(BlockState state) {
        return state.getBlock() instanceof TopiaryBlock plant
            && (plant == plant.canonical || plant.part(state) >= plant.partCount());
    }

    static boolean isLegacyState(BlockState state) {
        return state.getBlock() instanceof TopiaryBlock plant && plant != plant.canonical;
    }

    static boolean isLegacyPart(BlockState state) {
        return state.getBlock() instanceof TopiaryBlock plant && plant != plant.canonical
            && plant.part(state) < plant.partCount();
    }

    @Override
    public float getShadeBrightness(BlockState state, BlockGetter world, BlockPos pos) {
        return 1.0f;
    }

    @Override
    public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
        BlockState replacement = world.getBlockState(pos);
        if (isLegacyPart(state) && !replacement.is(this) && !replacement.is(canonical)) {
            int part = part(state);
            BlockPos origin = origin(pos, state);
            if (part == 0) {
                // Only the removed origin dismantles its peers. Their callbacks see that the origin is gone.
                for (int peer = 1; peer < partCount(); peer++) {
                    BlockPos peerPos = partPosition(origin, peer);
                    if (world.hasChunkAt(peerPos) && world.getBlockState(peerPos) == stateForPart(peer)) {
                        world.removeBlock(peerPos, false);
                    }
                }
            } else if (world.hasChunkAt(origin) && world.getBlockState(origin) == stateForPart(0)) {
                world.removeBlock(origin, false);
            }
        }
        super.affectNeighborsAfterRemoval(state, world, pos, moved);
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (world instanceof ServerLevel server && isLegacyState(state)) {
            BlockPos origin = isLegacyPart(state) ? origin(pos, state) : pos;
            if (server.hasChunkAt(origin)) {
                server.scheduleTick(origin, this, 1);
            }
        }
    }

    @Override
    public void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        if (!isLegacyState(state)) {
            return;
        }
        if (!isLegacyPart(state)) {
            world.setBlock(pos, plantedState(world, pos, legacySize), Block.UPDATE_ALL);
            return;
        }
        if (part(state) != 0) {
            return;
        }
        for (int part = 0; part < partCount(); part++) {
            BlockPos peer = partPosition(pos, part);
            if (!world.hasChunkAt(peer) || world.getBlockState(peer) != stateForPart(part)) {
                return;
            }
        }
        // Change ownership before releasing cells so legacy removal callbacks cannot uproot the new anchor.
        BlockPos anchor = legacySize == 2 ? pos : pos.offset(1, 0, 1);
        if (world.setBlock(anchor, plantedState(world, anchor, legacySize), Block.UPDATE_ALL)) {
            for (int part = 0; part < partCount(); part++) {
                BlockPos peer = partPosition(pos, part);
                if (!peer.equals(anchor) && world.getBlockState(peer) == stateForPart(part)) {
                    world.removeBlock(peer, false);
                }
            }
        }
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return transformPart(state, rotation, Mirror.NONE);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return transformPart(state, Rotation.NONE, mirror);
    }

    private BlockState transformPart(BlockState state, Rotation rotation, Mirror mirror) {
        boolean anchor = isCrownAnchor(state);
        if (this == canonical || (anchor && legacySize == 3)) {
            return state;
        }
        int first = anchor ? partCount() : 0;
        int cell = part(state) - first;
        int x = localX(cell);
        int z = localZ(cell);
        int y = localY(cell);
        if (mirror == Mirror.FRONT_BACK) x = legacySize - 1 - x;
        if (mirror == Mirror.LEFT_RIGHT) z = legacySize - 1 - z;
        int target = switch (rotation) {
            case CLOCKWISE_90 -> partIndex(legacySize - 1 - z, y, x);
            case CLOCKWISE_180 -> partIndex(legacySize - 1 - x, y, legacySize - 1 - z);
            case COUNTERCLOCKWISE_90 -> partIndex(z, y, legacySize - 1 - x);
            case NONE -> partIndex(x, y, z);
        };
        return stateForPart(first + target);
    }

    int part(BlockState state) {
        IntegerProperty property = partProperty();
        return property == null ? 0 : state.getValue(property);
    }

    private int partIndex(int x, int y, int z) {
        return x + legacySize * z + legacySize * legacySize * y;
    }

    private int localX(int part) {
        return part % legacySize;
    }

    private int localY(int part) {
        return part / (legacySize * legacySize);
    }

    private int localZ(int part) {
        return part / legacySize % legacySize;
    }

    static final class Medium extends TopiaryBlock {
        Medium(Properties properties, TopiaryBlock canonical) {
            super(properties, 2, canonical, TopiaryForm.BALL);
        }

        @Override
        IntegerProperty partProperty() {
            return MEDIUM_PART;
        }
    }

    static final class Large extends TopiaryBlock {
        Large(Properties properties, TopiaryBlock canonical) {
            super(properties, 3, canonical, TopiaryForm.BALL);
        }

        @Override
        IntegerProperty partProperty() {
            return LARGE_PART;
        }
    }
}
