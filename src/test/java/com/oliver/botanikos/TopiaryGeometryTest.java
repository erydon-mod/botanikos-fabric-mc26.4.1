package com.oliver.botanikos;

import com.oliver.botanikos.options.OptionPolicy;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import java.util.Locale;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.EmptyBlockGetter;

public final class TopiaryGeometryTest {
    private static final BlockPos PLANT = new BlockPos(0, 64, 0);

    public static void main(String[] args) {
        checkPlantOptions();
        int mediumAndLargeQuads = 0;
        for (TopiaryForm form : TopiaryForm.values()) {
            for (TopiaryMesh.Species species : TopiaryMesh.Species.values()) {
                Identifier id = Identifier.fromNamespaceAndPath("botanikos", form.blockPath(species.name().toLowerCase(Locale.ROOT)));
                TopiaryBlock plant = (TopiaryBlock) BuiltInRegistries.BLOCK.getValue(id);
                check(plant.asItem() == BuiltInRegistries.ITEM.getValue(id) && plant.getStateDefinition().getPossibleStates().size() == 24, id.toString());
                check(plant.canonicalBlock() == plant, "Unexpected legacy block " + id);
                checkOptions(plant);
                if (form == TopiaryForm.BALL) {
                    for (String suffix : List.of("_medium", "_large")) {
                        var legacy = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("botanikos", id.getPath() + suffix));
                        check(Botanikos.isLegacyTopiary(legacy), "Missing legacy topiary " + id + suffix);
                        checkMenu(plantingView(4, Blocks.AIR.defaultBlockState()), legacy.defaultBlockState(), s -> true);
                    }
                }
                for (int size = 1; size <= 3; size++) {
                    int quads = checkMesh(form, species, size);
                    if (size > 1) {
                        mediumAndLargeQuads += quads;
                    }
                    for (int layers = 1; layers <= 8; layers++) {
                        checkOutline(plant, form, size, layers);
                    }
                }
            }
        }
        // The 12 medium and large meshes together baked 87,950 quads before the extra leaf layer.
        check(mediumAndLargeQuads <= 87_950, "Topiary quad budget exceeded at " + mediumAndLargeQuads);
        System.out.println("Topiary geometry passed for 18 meshes and 144 planted states. Medium and large crowns use "
            + mediumAndLargeQuads + " baked quads in total.");
    }

    private static BlockGetter plantingView(int clearance, BlockState above) {
        return (BlockGetter) Proxy.newProxyInstance(BlockGetter.class.getClassLoader(),
            new Class<?>[]{BlockGetter.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getBlockState" -> PLANT.above().equals(args[0]) ? above : Blocks.AIR.defaultBlockState();
                case "getMaxY" -> PLANT.getY() + clearance - 1;
                default -> throw new AssertionError(method);
            });
    }

    private static <T extends Comparable<T>> List<BlockState> candidates(BlockState state, Property<T> property,
                                                                        Predicate<BlockState> fits) {
        return property.getPossibleValues().stream().map(value -> state.setValue(property, value)).filter(fits).toList();
    }

    private static void checkMenu(BlockGetter view, BlockState state, Predicate<BlockState> fits, Property<?>... fields) {
        var expected = List.of(fields);
        check(OptionPolicy.controls(view, PLANT, state).equals(expected), "Wrong options on " + state);
        for (var property : state.getProperties()) {
            // Compare complete states. A layer step must preserve the plant
            // size, hedge axis and height, mowing direction and waterlogging.
            var choices = OptionPolicy.choices(view, PLANT, state, property);
            check(expected.contains(property) ? choices.equals(candidates(state, property, fits)) : choices.isEmpty(),
                "Unexpected choices for " + property.getName() + " on " + state);
        }
    }

    private static void checkPlantOptions() {
        var view = plantingView(4, Blocks.AIR.defaultBlockState());
        for (var hedge : List.of(Botanikos.BOX_EDGING, Botanikos.YEW_HEDGE)) {
            for (var state : hedge.getStateDefinition().getPossibleStates()) {
                // The fixture has no horizontal neighbours. Connections are
                // recalculated for a new layer, never offered as menu options.
                if (state.getValue(BlockStateProperties.NORTH) || state.getValue(BlockStateProperties.EAST)
                        || state.getValue(BlockStateProperties.SOUTH) || state.getValue(BlockStateProperties.WEST)) continue;
                checkMenu(view, state, s -> true, BlockStateProperties.LAYERS);
            }
        }
        for (var wisteria : List.of(Botanikos.WISTERIA, Botanikos.WHITE_WISTERIA)) {
            for (var state : wisteria.getStateDefinition().getPossibleStates()) {
                checkMenu(view, state, s -> true, WisteriaBlock.GROWTH);
            }
        }
        for (var state : Botanikos.MOWED_LAWN.getStateDefinition().getPossibleStates()) {
            checkMenu(view, state, s -> true, MowedLawnBlock.FACING);
        }
        for (var state : Botanikos.MOWED_LAWN_LAYER.getStateDefinition().getPossibleStates()) {
            checkMenu(view, state, s -> true, BlockStateProperties.LAYERS, MowedLawnBlock.FACING);
        }
        for (var species : OrnamentalGrass.values()) {
            for (int room : new int[]{1, 2, 3, 4}) {
                var ceiling = plantingView(room, Blocks.AIR.defaultBlockState());
                // An extra eighth can take a medium lavender or grass over the
                // build limit. Evaluate each proposed height at its own layer.
                for (var state : Botanikos.grass(species).getStateDefinition().getPossibleStates()) {
                    checkMenu(ceiling, state, next -> species.height(next.getValue(OrnamentalGrassBlock.SIZE))
                            + (next.getValue(BlockStateProperties.LAYERS) - 8) / 8.0f <= room,
                        OrnamentalGrassBlock.SIZE, BlockStateProperties.LAYERS);
                }
            }
        }
    }

    private static void checkOptions(TopiaryBlock plant) {
        var view = plantingView(4, Blocks.AIR.defaultBlockState());
        for (var crown : plant.getStateDefinition().getPossibleStates()) {
            checkMenu(view, crown, s -> true, TopiaryBlock.SIZE, BlockStateProperties.LAYERS);
        }
        BlockState state = plant.defaultBlockState().setValue(TopiaryBlock.LAYERS, 4);
        var ceiling = plantingView(2, Blocks.AIR.defaultBlockState());
        check(OptionPolicy.choices(ceiling, PLANT, state, TopiaryBlock.SIZE).equals(
            List.of(state, state.setValue(TopiaryBlock.SIZE, 2))), "Respect build height and preserve planting layers");
        checkMenu(plantingView(2, state), state, s -> true, BlockStateProperties.LAYERS);
        check(!OptionPolicy.primary(state, ItemStack.EMPTY, Items.WATER_BUCKET.getDefaultInstance(), false), "Offhand bucket");
        check(!OptionPolicy.primary(state, ItemStack.EMPTY, Items.DEBUG_STICK.getDefaultInstance(), false), "Offhand debug stick");
        check(!OptionPolicy.primary(state, ItemStack.EMPTY, Items.STONE.getDefaultInstance(), true), "Place offhand block");
        check(OptionPolicy.primary(state, Items.STONE.getDefaultInstance(), Items.WATER_BUCKET.getDefaultInstance(), false),
            "Main hand has priority");
        check(OptionPolicy.primary(state, ItemStack.EMPTY, false), "Empty hand");
        check(OptionPolicy.primary(state, Items.STONE.getDefaultInstance(), false), "Other block");
        check(!OptionPolicy.primary(state, Items.STONE.getDefaultInstance(), true), "Forced placement");
        check(!OptionPolicy.primary(state, Items.WATER_BUCKET.getDefaultInstance(), false), "Bucket");
        check(!OptionPolicy.primary(state, Items.DEBUG_STICK.getDefaultInstance(), false), "Debug stick");
    }

    private static int checkMesh(TopiaryForm form, TopiaryMesh.Species species, int size) {
        var cells = TopiaryMesh.build(size, species, form);
        check(cells.size() == size * size * size, "Missing mesh cells");
        boolean smallYewSpire = species == TopiaryMesh.Species.YEW && form != TopiaryForm.BALL;
        int shells = size > 1 ? 5 : smallYewSpire ? 4 : 3;
        float[] tops = new float[shells];
        float widest = 0, bottom = 0;
        int quads = 0;
        boolean sprigs = false;
        for (int i = 0; i < cells.size(); i++) {
            for (var face : cells.get(i)) {
                var n = face.normal();
                check(Float.isFinite(n.dot(n)), "Invalid face normal in " + form + " " + size);
                if (face.shell() == 0 && Math.abs(n.y()) < 0.5f) {
                    // Side panels must wind the same way, including clipped triangles at cell edges.
                    float uvArea = (face.c().u() - face.a().u()) * (face.d().v() - face.b().v())
                        - (face.c().v() - face.a().v()) * (face.d().u() - face.b().u());
                    check(uvArea >= -1e-7f, "Mirrored side texture on " + form + " " + size);
                }
                quads += face.doubleSided() ? 2 : 1;
                check(face.shell() < shells, "Unexpected leaf layer");
                sprigs |= face.sprig();
                for (var vertex : new TopiaryMesh.Vertex[]{face.a(), face.b(), face.c(), face.d()}) {
                    var p = vertex.position();
                    check(vertex.u() >= 0 && vertex.u() <= 1 && vertex.v() >= 0 && vertex.v() <= 1, "UV outside sprite");
                    float y = p.y() + i / (size * size);
                    if (face.shell() >= 0) {
                        tops[face.shell()] = Math.max(tops[face.shell()], y);
                    }
                    if (face.shell() == 0) {
                        widest = Math.max(widest, p.x() + i % size - size * 0.5f);
                    } else if (face.stem()) {
                        bottom = Math.min(bottom, y);
                    }
                }
            }
        }
        check(sprigs && bottom == -0.125f, "Missing shoots or stacking stem");
        check(Math.abs(tops[0] - (size - TopiaryDimensions.CROWN_TOP_INSET)) < 0.0001, "Crown height");
        for (int layer = 1; layer < shells; layer++) {
            check(tops[layer] > 0 && tops[layer] < tops[layer - 1], "Missing or coincident leaf layer " + layer);
        }
        check(Math.abs(widest - form.radius(size)) < 0.01, "Crown width");
        return quads;
    }

    private static void checkOutline(TopiaryBlock plant, TopiaryForm form, int size, int layers) {
        var state = plant.defaultBlockState().setValue(TopiaryBlock.SIZE, size).setValue(TopiaryBlock.LAYERS, layers);
        var world = EmptyBlockGetter.INSTANCE;
        var pos = BlockPos.ZERO;
        var shape = state.getShape(world, pos);
        check(state.getCollisionShape(world, pos, CollisionContext.empty()).isEmpty(), "Blocked passage");
        double relative = (layers - 8) / 8.0;
        double tip = relative + size - TopiaryDimensions.CROWN_TOP_INSET;
        var hit = shape.clip(new Vec3(0.5, tip + 1, 0.5), new Vec3(0.5, relative, 0.5), pos);
        check(hit != null && hit.getDirection() == Direction.UP && Math.abs(hit.getLocation().y - tip) < 0.0001, "Stacking hit");
        check(Math.abs(shape.min(Direction.Axis.Y) - (relative - 0.125)) < 0.0001, "Layer seating");
        for (double h : new double[]{0.18, 0.50, 0.85}) {
            double base = relative + TopiaryDimensions.crownClearance(size);
            double y = base + (tip - base) * h;
            var side = shape.clip(new Vec3(3, y, 0.5), new Vec3(0.5, y, 0.5), pos);
            double radius = form.radius(size) * form.profile((float) h);
            check(side != null && Math.abs(side.getLocation().x - 0.5 - radius) <= 0.125, "Selection misses " + form);
        }
    }

    private static void check(boolean passed, String reason) {
        if (!passed) throw new AssertionError(reason);
    }
}
