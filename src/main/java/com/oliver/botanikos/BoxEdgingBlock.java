package com.oliver.botanikos;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.ChatFormatting;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

final class BoxEdgingBlock extends Block implements GardenTips {
    static final BooleanProperty TALL = BooleanProperty.create("tall");
    static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    private static final Map<Direction, BooleanProperty> CONNECTIONS = Map.of(
        Direction.NORTH, BlockStateProperties.NORTH, Direction.EAST, BlockStateProperties.EAST,
        Direction.SOUTH, BlockStateProperties.SOUTH, Direction.WEST, BlockStateProperties.WEST);
    private static final int PROFILE_COUNT = 16;
    private static final int SHAPE_RESOLUTION = 16;
    private static final VoxelShape[][] SHORT_SHAPES = buildShapes(false);
    private static final VoxelShape[][] TALL_SHAPES = buildShapes(true);
    private static final Map<StepShape, VoxelShape> STEP_SHAPES = new ConcurrentHashMap<>();
    private static final Cache<Incline, VoxelShape> SLOPE_SHAPES = CacheBuilder.newBuilder().maximumSize(192).build();
    private final String tooltipKey;

    BoxEdgingBlock(Properties properties, String tooltipKey) {
        super(properties);
        this.tooltipKey = tooltipKey;
        registerDefaultState(getStateDefinition().any().setValue(AXIS, Direction.Axis.Z).setValue(TALL, false)
            .setValue(LAYERS, 8)
            .setValue(BlockStateProperties.NORTH, false).setValue(BlockStateProperties.EAST, false)
            .setValue(BlockStateProperties.SOUTH, false).setValue(BlockStateProperties.WEST, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, TALL, LAYERS, BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockGetter world = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockPos support = pos.below();
        BlockState below = world.getBlockState(support);
        BlockState state = defaultBlockState().setValue(AXIS, context.getHorizontalDirection().getAxis())
            .setValue(TALL, below.is(this) || world.getBlockState(pos.above()).is(this))
            .setValue(LAYERS, below.is(this) ? below.getValue(LAYERS) : PlantingSurface.layersAt(world, support, below));
        return updateConnections(state, world, pos);
    }

    @Override
    public BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader world, net.minecraft.world.level.ScheduledTickAccess ticks,
                                  BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighborState, net.minecraft.util.RandomSource random) {
        boolean connects = neighborState.is(this);
        if (direction.getAxis().isVertical()) {
            state = state.setValue(TALL, connects || world.getBlockState(pos.relative(direction.getOpposite())).is(this));
            if (direction == Direction.DOWN) {
                int layers = connects ? neighborState.getValue(LAYERS) : PlantingSurface.layersAt(world, neighborPos, neighborState);
                if (state.getValue(LAYERS) != layers) {
                    state = updateConnections(state.setValue(LAYERS, layers), world, pos);
                }
            }
            return state;
        }
        return state.setValue(CONNECTIONS.get(direction), connects && state.getValue(LAYERS).equals(neighborState.getValue(LAYERS)));
    }

    BlockState updateConnections(BlockState state, BlockGetter world, BlockPos pos) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState neighbor = PlantingSurface.outlineNeighbor(world, pos.relative(side));
            state = state.setValue(CONNECTIONS.get(side), neighbor.is(this) && state.getValue(LAYERS).equals(neighbor.getValue(LAYERS)));
        }
        return state;
    }

    record Layout(int key, int shorter, int above, int below, int belowShorter, HedgeSlope bend) {
        long slope() { return bend.rise(); }
    }

    private record Row(int mask, int shorter, long rise) {
        static final Row NONE = new Row(-1, 0, 0);
    }

    // Saved connections stay level for renderers without a world view. Resolve inclines
    // locally so old edging, pasted rows and neighbours across a cell boundary all join.
    static Layout survey(BlockState state, BlockGetter world, BlockPos pos) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        boolean tall = state.getValue(TALL);
        Row here = row(state, world, pos, 0, cursor, tall);
        Row below = Row.NONE, above = Row.NONE;
        boolean expandTowards = false;
        long lowerRise = 0;
        if (tall) {
            BlockState lower = PlantingSurface.outlineNeighbor(world, cursor.setWithOffset(pos, Direction.DOWN));
            BlockState upper = PlantingSurface.outlineNeighbor(world, cursor.setWithOffset(pos, Direction.UP));
            if (lower.is(state.getBlock())) {
                below = row(lower, world, pos, -1, cursor, true);
                // A legacy lower piece stretched to y=1 ends on a level plane.
                if (lower.getValue(LAYERS).equals(state.getValue(LAYERS))) lowerRise = below.rise;
            }
            if (upper.is(state.getBlock())) {
                above = row(upper, world, pos, 1, cursor, false);
                expandTowards = upper.getValue(LAYERS) == 8 && state.getValue(LAYERS) != 8;
            }
        }
        return new Layout(here.mask, here.shorter, above.mask, below.mask, below.shorter,
            HedgeSlope.of(here.mask, here.rise, below.mask, lowerRise, expandTowards));
    }

    private static Row row(BlockState state, BlockGetter world, BlockPos pos, int dy, BlockPos.MutableBlockPos cursor,
                           boolean checkHeight) {
        Block species = state.getBlock();
        int layers = state.getValue(LAYERS);
        int crossing = layers >= 7 ? 1 : layers <= 2 ? -1 : 0;
        int mask = connectionMask(state), shorter = 0;
        long rise = 0;
        int x = pos.getX(), y = pos.getY() + dy, z = pos.getZ();
        // Cardinal, then 45°, then 2:1. A nearer arm occupies the whole quadrant.
        for (HedgeDirection arm : HedgeDirection.ALL) {
            if ((mask & arm.closer) != 0 || !checkHeight && (mask & arm.bit) != 0) continue;
            cursor.set(x + arm.dx, y, z + arm.dz);
            BlockState neighbour = PlantingSurface.outlineNeighbor(world, cursor);
            int delta = neighbour.is(species) ? neighbour.getValue(LAYERS) - layers : 8;
            if (Math.abs(delta) > 2 && crossing != 0) {
                // A planted uphill neighbour needs a layer under it. The exposed sides
                // of an ordinary level run usually end here after one read.
                if (crossing > 0 && neighbour.isAir()) continue;
                neighbour = PlantingSurface.outlineNeighbor(world, cursor.move(0, crossing, 0));
                if (neighbour.is(species)) delta = crossing * 8 + neighbour.getValue(LAYERS) - layers;
            }
            if (Math.abs(delta) > 2) continue;
            if (arm.closer != 0 && !canJoinDiagonal(world, cursor, x, z, 8 * y + layers, delta, arm)) continue;
            mask |= arm.bit;
            rise |= (delta & 15L) << (4 * arm.ordinal());
            if (checkHeight && !neighbour.getValue(TALL)) shorter |= arm.bit;
        }
        return new Row(mask, shorter, rise);
    }

    // Both ends inspect the same columns, regardless of placement order or a
    // step across a block boundary. Heights are in eighths, with 8 at y = 0.
    private static boolean canJoinDiagonal(BlockGetter world, BlockPos.MutableBlockPos cursor, int x, int z,
                                           int height, int delta, HedgeDirection arm) {
        int low = height + Math.min(0, delta), high = height + Math.max(0, delta);
        // Mirror the uphill air check when looking down from a pasted, unsupported row.
        if (delta < 0 && ((low - 1) >> 3) != ((high - 1) >> 3)
            && PlantingSurface.outlineNeighbor(world, cursor.set(x, (low - 1) >> 3, z)).isAir()) return false;
        int tx = x + arm.dx, tz = z + arm.dz;
        // Keep the hedge on a nearer bend instead of drawing across it.
        // The foliage can overlap masonry, including the tips of angled walls.
        if (!noNearerHedge(world, cursor, tx, z, low, high)
            || !noNearerHedge(world, cursor, x, tz, low, high)) return false;
        if (arm.length < 1) return true;
        // A two-by-one span has two more possible hedge positions in the middle.
        int mx = arm.dx / 2, mz = arm.dz / 2;
        return noNearerHedge(world, cursor, x + mx, z + mz, low, high)
            && noNearerHedge(world, cursor, tx - mx, tz - mz, low, high);
    }

    private static boolean noNearerHedge(BlockGetter world, BlockPos.MutableBlockPos cursor, int x, int z,
                                         int low, int high) {
        // Never load a missing chunk while picking or assume it contains no hedges.
        if (world instanceof Level level) {
            world = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (world == null) return false;
        }
        int first = (low - 1) >> 3, last = (high - 1) >> 3;
        // Include any shorter connection reachable by either end on a nearby tier.
        for (int row = (low - 3) >> 3; row <= ((high + 1) >> 3); row++) {
            BlockState cell = world.getBlockState(cursor.set(x, row, z));
            if (cell.getBlock() instanceof BoxEdgingBlock) {
                int base = row * 8 + cell.getValue(LAYERS);
                if (base >= low - 2 && base <= high + 2) return false;
            }
            if (row < first || row > last) continue;
            if (cell.is(Blocks.VOID_AIR)) return false;
            if (row == last && cell.isAir()) break; // Nothing can be planted on air.
        }
        return true;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        Layout run = survey(state, world, pos);
        int layers = state.getValue(LAYERS);
        boolean tall = state.getValue(TALL);
        int profile = BoxEdgingFootprint.stepProfile(run.key, run.below, run.belowShorter);
        int lowerCaps = profile & run.belowShorter & ~run.key;
        int upperCaps = lowerCaps | run.shorter;
        if (profile > 15 || run.bend != HedgeSlope.FLAT) {
            var incline = new Incline(profile, layers, tall, lowerCaps, upperCaps, run.bend);
            return SLOPE_SHAPES.asMap().computeIfAbsent(incline, BoxEdgingBlock::buildIncline);
        }
        if (upperCaps == 0) return (tall ? TALL_SHAPES : SHORT_SHAPES)[layers - 1][profile];
        return STEP_SHAPES.computeIfAbsent(new StepShape(profile, layers, lowerCaps, upperCaps), BoxEdgingBlock::buildStep);
    }

    public void addGardenTips(List<Component> tooltip) {
        tooltip.add(Component.translatable(tooltipKey).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.botanikos.hedge.diagonal").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.botanikos.hedge.stack").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState adjacent, Direction side) {
        if (!adjacent.is(this) || !state.getValue(TALL) || !adjacent.getValue(TALL)) {
            return false;
        }
        if (side.getAxis().isHorizontal()) {
            return state.getValue(LAYERS).equals(adjacent.getValue(LAYERS)) && state.getValue(CONNECTIONS.get(side))
                && adjacent.getValue(CONNECTIONS.get(side.getOpposite()));
        }
        int mask = connectionMask(state);
        return state.getValue(LAYERS).equals(adjacent.getValue(LAYERS)) && mask == connectionMask(adjacent);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        Direction along = state.getValue(AXIS) == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        return transformConnections(state, rotation::rotate).setValue(AXIS, rotation.rotate(along).getAxis());
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return transformConnections(state, mirror::mirror);
    }

    static int connectionMask(BlockState state) {
        return (state.getValue(BlockStateProperties.NORTH) ? BoxEdgingFootprint.NORTH : 0)
            | (state.getValue(BlockStateProperties.EAST) ? BoxEdgingFootprint.EAST : 0)
            | (state.getValue(BlockStateProperties.SOUTH) ? BoxEdgingFootprint.SOUTH : 0)
            | (state.getValue(BlockStateProperties.WEST) ? BoxEdgingFootprint.WEST : 0);
    }

    private static BlockState transformConnections(BlockState state, UnaryOperator<Direction> transform) {
        BlockState result = state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            result = result.setValue(CONNECTIONS.get(transform.apply(side)), state.getValue(CONNECTIONS.get(side)));
        }
        return result;
    }

    private static VoxelShape[][] buildShapes(boolean tall) {
        VoxelShape[][] shapes = new VoxelShape[8][];
        for (int layers = 1; layers <= shapes.length; layers++) {
            float bottom = PlantingSurface.verticalOffset(layers);
            shapes[layers - 1] = buildShapes(bottom, bottom + (tall ? 1 : 0.5f));
        }
        return shapes;
    }

    private static VoxelShape[] buildShapes(float bottom, float top) {
        VoxelShape[] shapes = new VoxelShape[PROFILE_COUNT];
        for (int i = 0; i < shapes.length; i++) {
            shapes[i] = buildShape(i, bottom, top, 0);
        }
        return shapes;
    }

    private static VoxelShape buildStep(StepShape step) {
        float bottom = PlantingSurface.verticalOffset(step.layers);
        if (step.lowerCaps == step.upperCaps) {
            return buildShape(step.profile, bottom, bottom + 1, step.upperCaps);
        }
        float shortRoof = bottom + 0.5f;
        VoxelShape lower = step.lowerCaps == 0 ? SHORT_SHAPES[step.layers - 1][step.profile]
            : buildShape(step.profile, bottom, shortRoof, step.lowerCaps);
        return Shapes.or(lower, buildShape(step.profile, shortRoof, bottom + 1, step.upperCaps));
    }

    private static VoxelShape buildShape(int profile, float bottom, float top, int roundedPorts) {
        float step = 1.0f / SHAPE_RESOLUTION;
        VoxelShape shape = Shapes.empty();
        for (int z = 0; z < SHAPE_RESOLUTION; z++) {
            int start = -1;
            for (int x = 0; x <= SHAPE_RESOLUTION; x++) {
                boolean inside = BoxEdgingFootprint.contains(profile, false, (x + 0.5f) * step,
                    (z + 0.5f) * step, BoxEdgingFootprint.HALF_WIDTH, roundedPorts);
                if (inside && start == -1) {
                    start = x;
                } else if (!inside && start != -1) {
                    shape = Shapes.or(shape, Shapes.box(start * step, bottom, z * step,
                        x * step, top, (z + 1) * step));
                    start = -1;
                }
            }
        }
        return shape;
    }

    private record StepShape(int profile, int layers, int lowerCaps, int upperCaps) {
    }

    private record Incline(int profile, int layers, boolean tall, int lowerCaps, int upperCaps, HedgeSlope slope) {
    }

    // Quantise only the picking outline. Merge equal spans before combining the rows.
    private static VoxelShape buildIncline(Incline run) {
        float move = PlantingSurface.verticalOffset(run.layers);
        VoxelShape shape = Shapes.empty();
        // A two-by-one half ends a block from the centre, plus the
        // projection of its half width. Only these wider runs need extra rows.
        int padding = run.profile > 255 ? 10 : run.profile > 15 ? 3 : 0;
        int end = SHAPE_RESOLUTION + padding;
        for (int z = -padding; z < end; z++) {
            float pz = (z + .5f) / SHAPE_RESOLUTION;
            int start = 0, bottom = 0, top = 0;
            for (int x = -padding; x <= end; x++) {
                float px = (x + .5f) / SHAPE_RESOLUTION;
                int low = 0, high = 0;
                if (x < end && BoxEdgingFootprint.contains(run.profile, false, px, pz,
                        BoxEdgingFootprint.HALF_WIDTH, run.lowerCaps)) {
                    boolean full = run.tall && (run.lowerCaps == run.upperCaps
                        || BoxEdgingFootprint.contains(run.profile, false, px, pz, BoxEdgingFootprint.HALF_WIDTH, run.upperCaps));
                    low = Math.round(run.slope.height(px, 0, pz, move) * 16);
                    high = Math.round(run.slope.height(px, full ? 1 : .5f, pz, move) * 16);
                }
                if (low != bottom || high != top) {
                    if (top > bottom) {
                        shape = Shapes.joinUnoptimized(shape, box(start, bottom, z, x, top, z + 1),
                            BooleanOp.OR);
                    }
                    start = x;
                    bottom = low;
                    top = high;
                }
            }
        }
        return shape.optimize();
    }
}
