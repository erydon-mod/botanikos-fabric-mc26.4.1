package com.oliver.botanikos;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.impl.client.indigo.renderer.IndigoRenderer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.lighting.LevelLightEngine;

/** Opt-in CPU comparison. Bake the actual block models, then count their output without drawing it. */
public final class LawnBenchmark implements BlockAndTintGetter {
    private static final int WIDTH = 12; // two repeats of the artwork in each direction
    private static final int AREA = WIDTH * WIDTH;
    private static final int FULL = 9; // distinguish Lawn from an eight-layer Lawn Layer
    private static final int PASSES = 55;
    private static final Direction[] FACING = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private final LawnSurfaceModel[] models = new LawnSurfaceModel[AREA];
    private final BlockState[] terrain = new BlockState[AREA];
    private final BlockPos[] positions = new BlockPos[AREA];
    private final int[] culling = new int[AREA];
    private final Counter counter = new Counter();
    private final RandomSource getRandom = RandomSource.create(42);
    private final Supplier<RandomSource> randoms = () -> getRandom;
    private final String name;
    private int reads;

    public static void main(String[] args) throws IOException {
        var id = Identifier.fromNamespaceAndPath("botanikos", "benchmark");
        try (var contents = new SpriteContents(id, new FrameSize(64, 64),
                new NativeImage(64, 64, false))) {
            TextureAtlasSprite sprite = new TextureAtlasSprite(id, contents, 1024, 1024, 512, 512, 0) {};
            var models = new LawnSurfaceModel[FACING.length][FULL + 1];
            for (int turn = 0; turn < FACING.length; turn++) {
                Mesh[] meshes = LawnFronds.bake(IndigoRenderer.INSTANCE, sprite, FACING[turn]);
                for (int h = 1; h <= FULL; h++) {
                    float height = Math.min(8, h) / 8f;
                    var baked = block(sprite, height);
                    models[turn][h] = new LawnSurfaceModel(baked, FACING[turn], sprite, meshes, height);
                }
            }
            var scenes = new LawnBenchmark[] {
                new LawnBenchmark("Flat full", models, FULL, FULL, 1, false),
                new LawnBenchmark("Flat layer", models, 4, 4, 1, false),
                new LawnBenchmark("Full to 8", models, FULL, 8, 1, false),
                new LawnBenchmark("Full to 7", models, FULL, 7, 1, false),
                new LawnBenchmark("Full to 6", models, FULL, 6, 1, false),
                new LawnBenchmark("7 to 3", models, 7, 3, 1, false),
                new LawnBenchmark("3x3 corners", models, 6, 4, 3, true),
                new LawnBenchmark("6-wide strips", models, FULL, 6, 6, false)
            };
            double[][] times = new double[scenes.length][9];
            for (int pass = -5; pass < times[0].length; pass++) {
                for (int i = 0; i < scenes.length; i++) {
                    double elapsed = scenes[i].run();
                    if (pass >= 0) times[i][pass] = elapsed;
                }
            }
            System.out.println("Median model emission per block. Fixed light and precalculated culling. Excludes GPU and shaders.");
            System.out.println("Scene           ns/block   reads    quads   fronds   checksum");
            for (int i = 0; i < scenes.length; i++) {
                Arrays.sort(times[i]);
                var scene = scenes[i];
                double blocks = AREA * PASSES;
                System.out.printf(Locale.ROOT, "%-15s %8.0f  %6.2f  %7.2f  %7.2f   %08x%n", scene.name,
                    times[i][times[i].length / 2], scene.reads / blocks, scene.counter.quads / blocks,
                    scene.counter.fronds / blocks, scene.counter.checksum);
            }
        }
    }

    private LawnBenchmark(String name, LawnSurfaceModel[][] library, int high, int low, int width, boolean corners) {
        this.name = name;
        for (int i = 0; i < AREA; i++) {
            int x = i % WIDTH, z = i / WIDTH;
            int turn = z / 3;
            int h = ((x / width + (corners ? z / width : 0)) & 1) == 0 ? high : low;
            BlockState state = h == FULL ? Botanikos.MOWED_LAWN.defaultBlockState()
                : Botanikos.MOWED_LAWN_LAYER.defaultBlockState().setValue(BlockStateProperties.LAYERS, h);
            terrain[i] = state.setValue(BlockStateProperties.HORIZONTAL_FACING, FACING[turn]);
            positions[i] = new BlockPos(x, 0, z);
            models[i] = library[turn][h];
        }
        for (int i = 0; i < AREA; i++) {
            for (Direction side : Direction.values()) {
                if (!Block.shouldRenderFace(terrain[i], getBlockState(positions[i].relative(side)), side)) {
                    culling[i] |= 1 << side.ordinal();
                }
            }
        }
    }

    private double run() {
        reads = counter.quads = counter.fronds = counter.checksum = 0;
        long start = System.nanoTime();
        for (int pass = 0; pass < PASSES; pass++) {
            for (int i = 0; i < AREA; i++) {
                counter.hidden = culling[i];
                models[i].emitQuads(counter.emitter, this, positions[i], terrain[i], getRandom, counter::isFaceCulled);
            }
        }
        return (System.nanoTime() - start) / (double) (AREA * PASSES);
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        reads++;
        if (pos.getY() < 0) return Blocks.DIRT.defaultBlockState();
        if (pos.getY() > 0) return Blocks.AIR.defaultBlockState();
        return terrain[Math.floorMod(pos.getZ(), WIDTH) * WIDTH + Math.floorMod(pos.getX(), WIDTH)];
    }

    public int getHeight() { return 384; }
    public int getMinY() { return -64; }
    public net.minecraft.world.level.CardinalLighting cardinalLighting() { return net.minecraft.world.level.CardinalLighting.DEFAULT; }
    public int getBrightness(LightLayer type, BlockPos pos) { return type == LightLayer.SKY ? 15 : 0; }
    public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    public int getBlockTint(BlockPos pos, ColorResolver resolver) { throw new UnsupportedOperationException(); }
    public LevelLightEngine getLightEngine() { throw new UnsupportedOperationException(); }

    // Use a fixed synthetic turf box. Authored fallback blades are replaced by the same frond meshes as in game.
    private static net.minecraft.client.renderer.block.dispatch.BlockStateModel block(TextureAtlasSprite sprite, float height) {
        var parts = new net.minecraft.client.resources.model.geometry.QuadCollection.Builder();
        var material = new net.minecraft.client.resources.model.sprite.Material.Baked(sprite, false);
        var emitter = Renderer.get().quadEmitter(quad -> {
            var baked = quad.toBakedQuad(sprite);
            if (quad.cullFace() == null) parts.addUnculledFace(baked);
            else parts.addCulledFace(quad.cullFace(), baked);
        });
        for (Direction side : Direction.values()) {
            float top = side.getAxis().isHorizontal() ? height : 1;
            emitter.square(side, 0, 0, 1, top, side == Direction.UP ? 1 - height : 0)
                .tintIndex(side == Direction.UP ? 1 : -1)
                .materialBake(material, QuadEmitter.BAKE_LOCK_UV).emit();
        }
        return new net.minecraft.client.renderer.block.dispatch.SingleVariant(
            new net.minecraft.client.resources.model.SimpleModelWrapper(parts.build(), true, material));
    }

    private static final class Counter {
        private int hidden, quads, fronds, checksum;
        final QuadEmitter emitter = Renderer.get().quadEmitter(quad -> {
            if (isFaceCulled(quad.cullFace())) return;
            quads++;
            if (quad.tintIndex() == 2) fronds++;
            checksum = checksum * 31 + Float.floatToIntBits(quad.y(0)) + Float.floatToIntBits(quad.x(2))
                + Float.floatToIntBits(quad.z(3)) + quad.lightmap(0) + Float.floatToIntBits(quad.u(1));
        });

        boolean isFaceCulled(Direction side) { return side != null && (hidden & (1 << side.ordinal())) != 0; }
    }
}
