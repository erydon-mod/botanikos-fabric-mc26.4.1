package com.oliver.botanikos;

import com.oliver.botanikos.options.OptionPolicy;

import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/** One planting block owns the entire clump, including the overhanging leaves and plumes. */
public final class OrnamentalGrassBlock extends Block implements GardenTips {
    public static final IntegerProperty SIZE = IntegerProperty.create("size", 1, 3);
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    private final OrnamentalGrass grass;
    private final VoxelShape[][] outlines = new VoxelShape[3][8];

    OrnamentalGrassBlock(Properties properties, OrnamentalGrass grass) {
        super(properties);
        this.grass = grass;
        registerDefaultState(defaultBlockState().setValue(SIZE, 2).setValue(LAYERS, 8));
        for (int size = 1; size <= 3; size++) {
            VoxelShape shape = outline(size);
            for (int layers = 1; layers <= 8; layers++) {
                outlines[size - 1][layers - 1] = shape.move(0, PlantingSurface.verticalOffset(layers), 0);
            }
        }
    }

    public OrnamentalGrass grass() {
        return grass;
    }

    public static float verticalOffset(BlockState state) {
        return PlantingSurface.verticalOffset(state.getValue(LAYERS));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIZE, LAYERS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level world = context.getLevel();
        BlockState state = defaultBlockState().setValue(LAYERS, PlantingSurface.layersUnder(world, pos));
        return pos.getY() + verticalOffset(state) + grass.height(state.getValue(SIZE)) <= (world.getMaxY() + 1) ? state : null;
    }

    @Override
    public BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader world, net.minecraft.world.level.ScheduledTickAccess ticks,
                                  BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, net.minecraft.util.RandomSource random) {
        return direction == Direction.DOWN
            ? state.setValue(LAYERS, PlantingSurface.layersAt(world, neighborPos, neighbor)) : state;
    }

    @Override
    public InteractionResult useItemOn(ItemStack heldStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand,
                              BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()
                || !(heldStack.is(asItem()) ? !player.isSecondaryUseActive()
                        : OptionPolicy.primary(state, heldStack, player.getOffhandItem(), player.isSecondaryUseActive()))) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (world instanceof net.minecraft.server.level.ServerLevel server && player.mayInteract(server, pos)) {
            var choices = OptionPolicy.choices(world, pos, state, SIZE);
            if (!choices.isEmpty()) {
                int step = player.isSecondaryUseActive() ? -1 : 1;
                int next = Math.floorMod(choices.indexOf(state) + step, choices.size());
                world.setBlock(pos, choices.get(next), Block.UPDATE_ALL);
            }
        }
        return InteractionResult.SUCCESS;
    }

    public void addGardenTips(List<Component> tooltip) {
        String key = grass.isLavender() ? "tooltip.botanikos.lavender.resize" : "tooltip.botanikos.grass.resize";
        tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return outlines[state.getValue(SIZE) - 1][state.getValue(LAYERS) - 1];
    }

    @Override
    public float getShadeBrightness(BlockState state, BlockGetter world, BlockPos pos) {
        return 1.0f;
    }

    private VoxelShape outline(int size) {
        // Keep the wispy outer ends clear for builders targeting the planting bed next door.
        double radius = Math.min(1.375, grass.width(size) * .38);
        double h = grass.height(size);
        double plume = radius * (grass == OrnamentalGrass.REED || grass.isLavender() ? .84 : .68);
        return Shapes.or(
            tier(0, .13 * h, radius * .55),
            tier(.13 * h, .45 * h, radius),
            tier(.45 * h, .64 * h, radius * .86),
            tier(.64 * h, .88 * h, plume),
            tier(.88 * h, h, plume * .5));
    }

    private static VoxelShape tier(double y0, double y1, double r) {
        double inner = r * .66;
        return Shapes.or(
            Shapes.box(.5 - inner, y0, .5 - r, .5 + inner, y1, .5 + r),
            Shapes.box(.5 - r, y0, .5 - inner, .5 + r, y1, .5 + inner));
    }
}
