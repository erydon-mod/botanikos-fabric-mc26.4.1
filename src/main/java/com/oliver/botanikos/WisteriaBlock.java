package com.oliver.botanikos;

import com.oliver.botanikos.options.OptionPolicy;

import com.google.common.cache.CacheBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

public final class WisteriaBlock extends Block implements GardenTips {
    public enum Growth implements StringRepresentable {
        AUTO("auto"), STEM("stem"), CANOPY("canopy");

        private final String name;

        Growth(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    // Keep distinct model IDs in the blockstate JSON so a training change invalidates the chunk mesh.
    public static final EnumProperty<Growth> GROWTH = EnumProperty.create("growth", Growth.class);
    private static final Direction[] UPDATE_SHAPE_ORDER = {
        Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP, Direction.DOWN
    };
    private static final Map<Layout, VoxelShape> OUTLINES =
        CacheBuilder.newBuilder().maximumSize(192).<Layout, VoxelShape>build().asMap();

    WisteriaBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(GROWTH, Growth.AUTO));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(GROWTH);
    }

    // Only inspect the immediate neighbourhood, even after a large paste with updates disabled.
    static Layout survey(BlockState state, BlockGetter world, BlockPos pos) {
        return survey(state, world, pos, true);
    }

    private static Layout survey(BlockState state, BlockGetter world, BlockPos pos, boolean includeTiers) {
        int links = 0, solid = 0, layers = 8;
        Growth above = null, below = null;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < UPDATE_SHAPE_ORDER.length; i++) {
            Direction direction = UPDATE_SHAPE_ORDER[i];
            BlockState neighbor = PlantingSurface.outlineNeighbor(world, cursor.setWithOffset(pos, direction));
            if (neighbor.getBlock() instanceof WisteriaBlock) {
                links |= 1 << i;
                if (direction == Direction.UP) {
                    above = neighbor.getValue(GROWTH);
                } else if (direction == Direction.DOWN) {
                    below = neighbor.getValue(GROWTH);
                }
            } else if (!neighbor.isAir()) {
                boolean ground = direction == Direction.DOWN;
                if (ground) {
                    layers = PlantingSurface.layersAt(world, cursor, neighbor);
                }
                if ((ground && (layers != 8 || LawnSlope.isFullWidthLayer(world, cursor, neighbor)))
                    || neighbor.isFaceSturdy(world, cursor, direction.getOpposite())) {
                    solid |= 1 << i;
                }
            }
        }
        Growth growth = state.getValue(GROWTH);
        boolean canopy = switch (growth) {
            case AUTO -> (links & WisteriaMesh.UP) == 0 || (links & WisteriaMesh.SIDES) != 0;
            case STEM -> false;
            case CANOPY -> true;
        };
        int walls = solid & WisteriaMesh.SIDES;
        int bottom = (links & WisteriaMesh.DOWN) == 0 ? walls : sharedWalls(world, pos, cursor, walls, -1);
        int top = (links & WisteriaMesh.UP) == 0 ? walls : sharedWalls(world, pos, cursor, walls, 1);
        int tiers = 0;
        if (includeTiers && canopy) {
            if (continuesRow(world, pos, cursor, links, growth, above, 1)) {
                tiers |= WisteriaMesh.UP;
            }
            if (continuesRow(world, pos, cursor, links, growth, below, -1)) {
                tiers |= WisteriaMesh.DOWN;
            }
        }
        return new Layout(links, solid, canopy, bottom, top, layers, tiers);
    }

    // A pair of parallel branches forms one canopy. A support post underneath a single
    // span doesn't. Both pieces inspect the same shared edge, irrespective of flower colour.
    private static boolean continuesRow(BlockGetter world, BlockPos pos, BlockPos.MutableBlockPos cursor, int links,
                                        Growth growth, Growth other, int dy) {
        if (other == null || other == Growth.STEM) {
            return false;
        }
        if (growth == Growth.CANOPY && other == Growth.CANOPY) {
            return true;
        }
        for (int bits = links & WisteriaMesh.SIDES; bits != 0; bits &= bits - 1) {
            cursor.setWithOffset(pos, UPDATE_SHAPE_ORDER[Integer.numberOfTrailingZeros(bits)]).move(0, dy, 0);
            if (PlantingSurface.outlineNeighbor(world, cursor).getBlock() instanceof WisteriaBlock) {
                return true;
            }
        }
        return false;
    }

    // The two halves of a stem bend towards a wall only if it continues across their joint.
    private static int sharedWalls(BlockGetter world, BlockPos pos, BlockPos.MutableBlockPos cursor, int walls, int dy) {
        int shared = 0;
        for (int bits = walls; bits != 0; bits &= bits - 1) {
            int i = Integer.numberOfTrailingZeros(bits);
            Direction side = UPDATE_SHAPE_ORDER[i];
            cursor.setWithOffset(pos, side).move(0, dy, 0);
            if (PlantingSurface.outlineNeighbor(world, cursor).isFaceSturdy(world, cursor, side.getOpposite())) {
                shared |= 1 << i;
            }
        }
        return shared;
    }

    record Layout(int links, int solid, boolean canopy, int bottomWall, int topWall, int layers, int tiers) {
        Layout(int links, int solid, boolean canopy, int bottomWall, int topWall, int layers) {
            this(links, solid, canopy, bottomWall, topWall, layers, 0);
        }

        Layout(int links, int solid, boolean canopy) {
            this(links, solid, canopy, solid & WisteriaMesh.SIDES, solid & WisteriaMesh.SIDES, 8);
        }
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        // Neighbouring rows only affect the foliage, so picking can skip those checks.
        Layout key = survey(state, world, pos, false);
        return OUTLINES.computeIfAbsent(key, WisteriaBlock::outline);
    }

    private static VoxelShape outline(Layout layout) {
        int key = layout.links | layout.solid;
        boolean canopy = layout.canopy;
        var move = WisteriaMesh.wallOffset(layout.solid);
        double x = Math.round(8 + 16 * move.x()), z = Math.round(8 + 16 * move.z());
        VoxelShape shape = canopy ? box(1, 5, 1, 15, 15.5, 15)
            : box(x - 3, 10, z - 3, x + 3, 14, z + 3);
        if (WisteriaMesh.rooted(layout.links, layout.solid)) {
            var foot = WisteriaMesh.wallOffset(layout.bottomWall);
            shape = Shapes.or(shape, box(x - 3, 4, z - 3, x + 3, 12, z + 3),
                joint(x, z, foot, (layout.layers - 8) * 2, 5));
        }
        if ((key & WisteriaMesh.UP) != 0) {
            shape = Shapes.or(shape, joint(x, z, WisteriaMesh.wallOffset(layout.topWall), 12, 16));
        }
        double min = canopy ? 2 : 6, max = 16 - min;
        for (int i = 0; i < 4; i++) {
            if ((layout.solid & 1 << i) != 0) {
                shape = Shapes.or(shape, switch (UPDATE_SHAPE_ORDER[i]) {
                    case NORTH -> box(x - 2, 10, 0, x + 2, 14, z);
                    case EAST -> box(x, 10, z - 2, 16, 14, z + 2);
                    case SOUTH -> box(x - 2, 10, z, x + 2, 14, 16);
                    default -> box(0, 10, z - 2, x, 14, z + 2);
                });
            } else if ((layout.links & 1 << i) != 0) {
                shape = Shapes.or(shape, switch (UPDATE_SHAPE_ORDER[i]) {
                    case NORTH -> box(min, 10, 0, max, 14, 8);
                    case EAST -> box(8, 10, min, 16, 14, max);
                    case SOUTH -> box(min, 10, 8, max, 14, 16);
                    default -> box(0, 10, min, 8, 14, max);
                });
            }
        }
        return shape;
    }

    private static VoxelShape joint(double x, double z, TopiaryMesh.Vec move, double base, double top) {
        double endX = Math.round(8 + move.x() * 16), endZ = Math.round(8 + move.z() * 16);
        return box(Math.min(x, endX) - 3, base, Math.min(z, endZ) - 3,
            Math.max(x, endX) + 3, top, Math.max(z, endZ) + 3);
    }

    @Override
    public InteractionResult useItemOn(ItemStack heldStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand,
                              BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()
                || !OptionPolicy.primary(state, heldStack, player.getOffhandItem(), player.isSecondaryUseActive())) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (world instanceof net.minecraft.server.level.ServerLevel server && player.mayInteract(server, pos)) {
            BlockState next = player.isSecondaryUseActive() ? state.cycle(GROWTH).cycle(GROWTH) : state.cycle(GROWTH);
            world.setBlock(pos, next, Block.UPDATE_ALL);
            player.sendOverlayMessage(Component.translatable("message.botanikos.wisteria." + next.getValue(GROWTH).getSerializedName()));
        }
        return InteractionResult.SUCCESS;
    }

    public void addGardenTips(List<Component> tooltip) {
        tooltip.add(Component.translatable("tooltip.botanikos.wisteria").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.botanikos.wisteria.train").withStyle(ChatFormatting.GRAY));
    }
}
