package com.oliver.botanikos;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** The old medium and large IDs stored each part in a separate block, even across chunk borders. */
public final class TopiaryMigrationGameTest {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final BlockPos BASE = new BlockPos(2047, 140, 2049);

    private record Plant(TopiaryBlock old, BlockPos origin, int size, int layers) {
        static Plant at(String species, int size, int relative, int layers) {
            String id = "topiary_ball_" + species + (size == 2 ? "_medium" : "_large");
            var block = (TopiaryBlock) BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("botanikos", id));
            return new Plant(block, BASE.south(relative), size, layers);
        }

        BlockPos anchor() {
            return size == 2 ? origin : origin.offset(1, 0, 1);
        }

        void placeBlock(ServerLevel world) {
            world.setBlock(anchor().below(), Botanikos.MOWED_LAWN_LAYER.defaultBlockState()
                .setValue(BlockStateProperties.LAYERS, layers), FLAGS);
            for (int part = 0; part < old.partCount(); part++) {
                world.setBlock(old.partPosition(origin, part), old.stateForPart(part), FLAGS);
            }
            // Old saves have no placement ticks. The chunk-load handler must discover the plant.
            var bounds = BoundingBox.fromCorners(origin, origin.offset(size - 1, size - 1, size - 1));
            world.getBlockTicks().clearArea(bounds);
        }

        void check(GameTestHelper test, boolean migrated) {
            for (int part = 0; part < old.partCount(); part++) {
                BlockPos pos = old.partPosition(origin, part);
                var expected = old.stateForPart(part);
                if (migrated) {
                    expected = pos.equals(anchor()) ? old.canonicalBlock().defaultBlockState()
                        .setValue(TopiaryBlock.SIZE, size).setValue(TopiaryBlock.LAYERS, layers) : Blocks.AIR.defaultBlockState();
                }
                var actual = test.getLevel().getBlockState(pos);
                test.assertTrue(actual == expected, pos + " expected " + expected + " but found " + actual);
            }
        }
    }

    @GameTest
    public void plantLayers(GameTestHelper test) {
        com.oliver.botanikos.options.PlantLayerChecks.run(test, Botanikos.BOX_EDGING, Botanikos.YEW_HEDGE, Botanikos.MOWED_LAWN_LAYER);
        test.succeed();
    }

    @GameTest
    public void slopeHedge(GameTestHelper test) {
        var world = test.getLevel();
        BlockPos low = test.absolutePos(new BlockPos(1, 2, 2));
        BlockPos high = low.east().above();
        var layer = Botanikos.MOWED_LAWN_LAYER.defaultBlockState();
        world.setBlock(low.below(), Botanikos.MOWED_LAWN.defaultBlockState(), FLAGS);
        world.setBlock(high.below(), layer, FLAGS);
        Block hedge = Botanikos.BOX_EDGING;
        for (BlockPos pos : List.of(low, high, high.above(), low.above())) {
            var placeBlock = new DirectionalPlaceContext(world, pos, Direction.SOUTH, new ItemStack(hedge), Direction.UP);
            world.setBlock(pos, hedge.getStateForPlacement(placeBlock), Block.UPDATE_ALL);
        }
        for (int height : new int[] {1, 2, 3, 1}) {
            world.setBlock(high.below(), layer.setValue(BlockStateProperties.LAYERS, height), Block.UPDATE_ALL);
            for (int i = 0; i < 2; i++) {
                var right = world.getBlockState(high.above(i));
                test.assertTrue(right.getValue(BlockStateProperties.LAYERS) == height && right.getValue(BoxEdgingBlock.TALL),
                    "Stack did not follow its planting surface");
                var run = BoxEdgingBlock.survey(world.getBlockState(low.above(i)), world, low.above(i));
                test.assertTrue(run.key() == (height <= 2 ? BoxEdgingFootprint.EAST : 0), "Stale uphill connection");
            }
        }
        // The uphill lip is selectable even when the entire ray is in the cell above.
        Vec3 centre = Vec3.atBottomCenterOf(low.above(2)).add(.44, .03, 0);
        Vec3 start = centre.add(0, 0, -.46), end = centre.add(0, 0, .46);
        var hit = TopiaryRaycast.findCloser(world, start, end, null);
        test.assertTrue(hit != null && hit.getBlockPos().equals(low.above()), "Cannot select raised hedge edge");
        world.setBlock(high.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        var base = BoxEdgingBlock.survey(world.getBlockState(low), world, low);
        test.assertTrue(base.shorter() == BoxEdgingFootprint.EAST, "Removed upper piece left a stale join");

        world.removeBlock(high, false);
        world.removeBlock(high.below(), false);
        world.removeBlock(low.above(), false);
        BlockPos far = low.offset(2, 0, 1);
        world.setBlock(far.below(), Botanikos.MOWED_LAWN.defaultBlockState(), FLAGS);
        world.setBlock(far, hedge.defaultBlockState(), Block.UPDATE_ALL);
        // Both rays stay inside the two empty cells. Each half belongs to its nearest hedge.
        var player = test.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        for (BlockPos owner : List.of(low, far)) {
            int sign = owner.equals(low) ? 1 : -1;
            var point = Vec3.atBottomCenterOf(owner).add(.75 * sign, 0, .375 * sign);
            var from = point.add(0, .9, 0);
            var to = point.add(0, .1, 0);
            var picked = world.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player));
            test.assertTrue(picked.getType() == HitResult.Type.BLOCK && picked.getBlockPos().equals(owner),
                "Diagonal hedge selected the wrong anchor");
            var editor = TopiaryRaycast.findCloser(world, from, to, null);
            test.assertTrue(editor != null && editor.getBlockPos().equals(owner), "Editor missed diagonal hedge");
        }
        BlockPos gap = far.west();
        var overhang = Vec3.atBottomCenterOf(far).add(-.75, 0, -.375);
        for (Block fill : List.of(Blocks.STONE, Blocks.AIR)) {
            world.setBlock(gap, fill.defaultBlockState(), Block.UPDATE_ALL);
            test.assertTrue(BoxEdgingBlock.survey(world.getBlockState(low), world, low).key() == HedgeDirection.ESE.bit
                && BoxEdgingBlock.survey(world.getBlockState(far), world, far).key() == HedgeDirection.WNW.bit,
                "Changing masonry broke the diagonal");
            var picked = world.clip(new ClipContext(overhang.add(0, 1.5, 0), overhang.add(0, .1, 0),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            test.assertTrue(picked.getType() == HitResult.Type.BLOCK
                && picked.getBlockPos().equals(fill == Blocks.STONE ? gap : far), "Ray missed the nearest face");
        }
        world.removeBlock(far, false);
        var ray = Vec3.atBottomCenterOf(low).add(.75, 0, .375);
        test.assertTrue(TopiaryRaycast.findCloser(world, ray.add(0, .9, 0), ray.add(0, .1, 0), null) == null,
            "Removed diagonal left a selectable arm");
        test.succeed();
    }

    @GameTest
    public void selectWisteriaRoot(GameTestHelper test) {
        var world = test.getLevel();
        BlockPos anchor = test.absolutePos(new BlockPos(2, 3, 2));
        world.setBlock(anchor.below(), Botanikos.MOWED_LAWN_LAYER.defaultBlockState()
            .setValue(BlockStateProperties.LAYERS, 1), FLAGS);
        world.setBlock(anchor, Botanikos.WHITE_WISTERIA.defaultBlockState(), FLAGS);
        world.setBlock(anchor.above(), Botanikos.WISTERIA.defaultBlockState(), FLAGS);
        // The whole ray runs below the planting cell. The visible stem still belongs to the white block.
        Vec3 centre = Vec3.atCenterOf(anchor.below());
        Vec3 start = centre.add(-1, 0, 0), end = centre.add(1, 0, 0);
        var miss = BlockHitResult.miss(end, Direction.WEST, anchor.below().east());
        var hit = TopiaryRaycast.findCloser(world, start, end, miss);
        test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(anchor),
            "Wisteria root was not selectable below its planting cell");
        var closer = new BlockHitResult(start.add(.25, 0, 0), Direction.WEST, anchor.below().west(), false);
        test.assertTrue(TopiaryRaycast.findCloser(world, start, end, closer) == closer, "Ignored nearer block");
        test.succeed();
    }

    @GameTest
    public void ornamentalGrasses(GameTestHelper test) {
        var world = test.getLevel();
        var player = test.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        BlockPos anchor = test.absolutePos(new BlockPos(3, 2, 3));
        for (var species : OrnamentalGrass.values()) {
            var grass = Botanikos.grass(species);
            world.setBlock(anchor.below(), Botanikos.MOWED_LAWN_LAYER.defaultBlockState()
                .setValue(BlockStateProperties.LAYERS, 1), FLAGS);
            var placement = new DirectionalPlaceContext(world, anchor, Direction.SOUTH,
                new ItemStack(grass), Direction.UP);
            test.assertTrue(((BlockItem) grass.asItem()).place(placement).consumesAction(), "Could not plant " + species);
            var planted = world.getBlockState(anchor);
            test.assertTrue(planted.is(grass) && planted.getValue(OrnamentalGrassBlock.SIZE) == 2
                && OrnamentalGrassBlock.verticalOffset(planted) == -.875f, "Incorrect planting height for " + species);
            test.assertTrue(planted.getCollisionShape(world, anchor).isEmpty(), "Cannot walk through " + species);

            Vec3 root = Vec3.atCenterOf(anchor.below());
            var hit = TopiaryRaycast.findCloser(world, root.add(-1, 0, 0), root.add(1, 0, 0), null);
            test.assertTrue(hit != null && hit.getBlockPos().equals(anchor), "Unselectable root for " + species);
            var other = switch (species) {
                case WHITE_LAVENDER -> OrnamentalGrass.LILAC_LAVENDER;
                case LILAC_LAVENDER -> OrnamentalGrass.WHITE_LAVENDER;
                case REED -> OrnamentalGrass.PAMPAS;
                default -> OrnamentalGrass.REED;
            };
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Botanikos.grass(other)));
            player.setShiftKeyDown(true);
            test.assertFalse(planted.useItemOn(player.getMainHandItem(), world, player, InteractionHand.MAIN_HAND, hit).consumesAction(), "Blocked separate placement");
            test.assertTrue(world.getBlockState(anchor) == planted, "Sneaking changed the original planting");
            player.setShiftKeyDown(false);
            test.assertTrue(planted.useItemOn(player.getMainHandItem(), world, player, InteractionHand.MAIN_HAND, hit).consumesAction()
                && world.getBlockState(anchor) == planted.setValue(OrnamentalGrassBlock.SIZE, 3),
                "Non-matching primary action lost the planting level for " + species);

            world.setBlock(anchor.below(), Botanikos.MOWED_LAWN.defaultBlockState(), Block.UPDATE_ALL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(grass));
            for (int next : new int[] {1, 2, 3}) {
                var current = world.getBlockState(anchor);
                test.assertTrue(current.getValue(BlockStateProperties.LAYERS) == 8, species + " did not follow raised ground");
                var centre = Vec3.atCenterOf(anchor);
                var body = TopiaryRaycast.findCloser(world, centre.add(-2, 0, 0), centre.add(2, 0, 0), null);
                test.assertTrue(body != null && current.useItemOn(player.getMainHandItem(), world, player, InteractionHand.MAIN_HAND, body).consumesAction()
                    && world.getBlockState(anchor).getValue(OrnamentalGrassBlock.SIZE) == next, "Failed to resize " + species);
                Vec3 tip = Vec3.atBottomCenterOf(anchor).add(0, species.height(next) - .25, 0);
                var top = world.clip(new ClipContext(tip.add(-1, 0, 0), tip.add(1, 0, 0),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
                test.assertTrue(top.getType() == HitResult.Type.BLOCK && top.getBlockPos().equals(anchor),
                    "Cannot select the top of " + species + " at size " + next);
                test.assertTrue(world.isEmptyBlock(anchor.above()) && world.isEmptyBlock(anchor.above(2)) && world.isEmptyBlock(anchor.above(3)),
                    species + " occupied extra cells");
            }
            world.removeBlock(anchor, false);
        }
        test.succeed();
    }

    // The GameTest server advances ticks without waiting for asynchronous chunk IO.
    @GameTest(maxTicks = 6000)
    public void migrateAcrossChunks(GameTestHelper test) {
        var world = test.getLevel();
        var manager = world.getChunkSource();
        var west = ChunkPos.containing(BASE);
        var east = ChunkPos.containing(BASE.east());
        var chunks = List.of(west, east);
        var plants = List.of(Plant.at("buxus", 2, 0, 2), Plant.at("yew", 2, 4, 4),
            Plant.at("buxus", 3, 8, 6), Plant.at("yew", 3, 12, 8));
        Set<ChunkPos> unloaded = new HashSet<>();
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            if (level == world && chunks.contains(chunk.getPos())) unloaded.add(chunk.getPos());
        });
        chunks.forEach(p -> manager.getChunk(p.x(), p.z(), ChunkStatus.FULL, true));
        plants.forEach(p -> p.placeBlock(world));
        plants.forEach(p -> p.check(test, false));
        world.save(null, true, false);

        test.onEachTick(new Runnable() {
            int phase;
            int ticks;

            @Override
            public void run() {
                if (++ticks % 1000 == 0) {
                    System.out.println("Awaiting topiary phase " + phase + ", unloaded " + unloaded
                        + ", ticking " + world.shouldTickBlocksAt(west.pack()) + "/" + world.shouldTickBlocksAt(east.pack()));
                }
                if (phase == 1) {
                    if (plants.stream().anyMatch(p -> TopiaryBlock.isLegacyState(world.getBlockState(p.origin())))) return;
                    plants.forEach(p -> p.check(test, true));
                    chunks.forEach(p -> world.setChunkForced(p.x(), p.z(), false));
                    world.save(null, true, false);
                    System.out.println("Botanikos verified migration and saved both chunks.");
                    phase = 2;
                    return;
                }
                if (!unloaded.containsAll(chunks)) return;
                unloaded.clear();
                chunks.forEach(p -> manager.getChunk(p.x(), p.z(), ChunkStatus.FULL, true));
                if (phase == 0) {
                    plants.forEach(p -> p.check(test, false));
                    chunks.forEach(p -> world.setChunkForced(p.x(), p.z(), true));
                    System.out.println("Botanikos reloaded both legacy chunks and requested ticking.");
                    phase = 1;
                } else {
                    plants.forEach(p -> p.check(test, true));
                    System.out.println("Botanikos verified 70 legacy cells, four crowns and two save/reload cycles.");
                    test.succeed();
                }
            }
        });
    }
}
