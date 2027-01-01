package com.oliver.botanikos.options;

import com.oliver.botanikos.Botanikos;
import com.oliver.botanikos.OrnamentalGrass;
import com.oliver.botanikos.TopiaryBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Use the same draft, available values and write path as the shared Creative screen. */
public final class PlantLayerChecks {
    private static Draft draft(ServerLevel world, BlockPos pos, Predicate<BlockPos> permission) {
        var start = world.getBlockState(pos);
        return new Draft(Map.of("pos", pos, "state", start,
            "controls", (Function<BlockState, List<Property<?>>>) s -> OptionPolicy.controls(world, pos, s),
            "choices", (BiFunction<BlockState, Property<?>, List<BlockState>>) (s, p) -> OptionPolicy.choices(world, pos, s, p),
            "submit", (Predicate<List<BlockState>>) path ->
                OptionPolicy.apply(world, pos, start, path.get(path.size() - 1), permission)));
    }

    public static void run(GameTestHelper test, Block box, Block yew, Block lawn) {
        var world = test.getLevel();
        var pos = test.absolutePos(new BlockPos(1, 2, 1));
        var support = lawn.defaultBlockState().setValue(LAYERS, 4);
        world.setBlock(pos.below(), support, Block.UPDATE_ALL);
        for (Block hedge : List.of(box, yew)) {
            var bush = hedge.defaultBlockState().setValue(LAYERS, 4);
            world.setBlock(pos, bush, Block.UPDATE_ALL);
            world.setBlock(pos.east(), bush, Block.UPDATE_ALL);
            world.setBlock(pos.above(), bush, Block.UPDATE_ALL);
            var original = world.getBlockState(pos);
            test.assertTrue(original.getValue(EAST), "Hedge fixture needs a level join");
            var refused = draft(world, pos.above(), at -> !at.equals(pos));
            refused.cycle(LAYERS, 1);
            test.assertFalse(refused.apply(), "Protected base was ignored");
            test.assertTrue(world.getBlockState(pos) == original && world.getBlockState(pos.above()).getValue(LAYERS) == 4,
                "A denied edit moved part of a hedge");
            var edit = draft(world, pos, at -> true);
            edit.cycle(LAYERS, -1);
            test.assertFalse(edit.state().getValue(EAST), "Stale join in the draft");
            test.assertTrue(world.getBlockState(pos) == original, "Preview changed the world");
            edit.reset();
            test.assertTrue(edit.state().getValue(LAYERS) == 8, "Reset lost its default");
            edit.cycle(LAYERS, 1);
            test.assertTrue(edit.apply(), "Could not wrap from layer eight to one");
            test.assertTrue(world.getBlockState(pos.above()).getValue(LAYERS) == 1 && !world.getBlockState(pos).getValue(EAST)
                && !world.getBlockState(pos.east()).getValue(WEST), "Hedge stack or neighbour failed to update");
            var restore = draft(world, pos.above(), at -> true);
            restore.cycle(LAYERS, 3);
            test.assertTrue(restore.apply() && world.getBlockState(pos).getValue(EAST)
                && world.getBlockState(pos.east()).getValue(WEST), "Editing the top did not restore the level join");
            test.assertFalse(OptionPolicy.valid(world, pos, original, original.cycle(EAST)), "Forged hedge join");
            for (var at : List.of(pos.above(), pos.east(), pos)) world.removeBlock(at, false);
        }

        var ball = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("botanikos", "topiary_ball_yew"));
        var base = ball.defaultBlockState().setValue(TopiaryBlock.SIZE, 2).setValue(LAYERS, 4);
        world.setBlock(pos, base, Block.UPDATE_ALL);
        world.setBlock(pos.above(2), base.setValue(TopiaryBlock.SIZE, 1), Block.UPDATE_ALL);
        var linked = draft(world, pos, at -> true);
        linked.cycle(LAYERS, 1);
        test.assertFalse(linked.controls().contains(TopiaryBlock.SIZE), "Level change unlocked a supporting crown");
        test.assertTrue(linked.apply() && world.getBlockState(pos.above(2)).getValue(LAYERS) == 5, "Upper crown left behind");
        var upper = draft(world, pos.above(2), at -> true);
        upper.cycle(TopiaryBlock.SIZE, 1);
        upper.cycle(LAYERS, -1);
        test.assertTrue(upper.apply() && world.getBlockState(pos) == base
            && world.getBlockState(pos.above(2)) == base, "Combined level and crown size edit failed");
        world.removeBlock(pos.above(2), false);

        for (var species : OrnamentalGrass.values()) {
            var planted = Botanikos.grass(species).defaultBlockState().setValue(LAYERS, 4);
            world.setBlock(pos, planted, Block.UPDATE_ALL);
            var edit = draft(world, pos, at -> true);
            edit.cycle(LAYERS, 3);
            test.assertTrue(edit.apply() && world.getBlockState(pos) == planted.setValue(LAYERS, 7), "Failed to move " + species);
            test.assertFalse(edit.apply(), "Accepted a stale edit");
        }
        test.assertTrue(world.getBlockState(pos.below()) == support, "Plant options modified the terrain");
        world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        world.removeBlock(pos.below(), false);
    }
}
