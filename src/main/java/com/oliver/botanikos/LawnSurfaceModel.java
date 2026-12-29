package com.oliver.botanikos;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadTransform;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;

final class LawnSurfaceModel extends GardenModel {
    static final int TILE_COUNT = 6;
    private static final int UP_FACE = 1 << 4;
    private static final int DOWN_FACE = 1 << 5;

    private final QuadTransform[] tileTransforms = new QuadTransform[TILE_COUNT * TILE_COUNT];
    private final LawnSlopeSurface.TopUv[] tileUvs = new LawnSlopeSurface.TopUv[TILE_COUNT * TILE_COUNT];
    private final Mesh[] frondMeshes;
    private final int[] frondTiles = new int[TILE_COUNT * TILE_COUNT];
    private final float surfaceY;
    private final float dropScale;
    private final int layers;
    // The authored lawn variants have no random weights. Flatten their parts once per reload.
    private final java.util.List<java.util.List<BakedQuad>> faces;

    private java.util.List<BakedQuad> quads(Direction side) {
        return faces.get(side == null ? 6 : side.ordinal());
    }

    LawnSurfaceModel(BlockStateModel model, Direction facing, TextureAtlasSprite sprite,
                     Mesh[] frondMeshes, float surfaceY) {
        wrapped = model;
        this.frondMeshes = frondMeshes;
        this.surfaceY = surfaceY;
        dropScale = LawnSlopeSurface.dropScale(surfaceY);
        layers = Math.round(surfaceY / LawnSlope.STEP_HEIGHT);
        var parts = new java.util.ArrayList<net.minecraft.client.renderer.block.dispatch.BlockStateModelPart>();
        model.collectParts(RandomSource.create(0), parts);
        faces = new java.util.ArrayList<>(7);
        Direction[] directions = Direction.values();
        for (int i = 0; i <= 6; i++) {
            Direction side = i == 6 ? null : directions[i];
            var quads = new java.util.ArrayList<BakedQuad>();
            for (var part : parts) quads.addAll(part.getQuads(side));
            faces.add(java.util.List.copyOf(quads));
        }
        boolean swapAxes = facing == Direction.EAST || facing == Direction.WEST;
        boolean reverseU = facing == Direction.SOUTH || facing == Direction.WEST;
        boolean reverseV = facing == Direction.SOUTH || facing == Direction.EAST;
        float[] uEdges = tileEdges(sprite.getU0(), sprite.getU1());
        float[] vEdges = tileEdges(sprite.getV0(), sprite.getV1());

        // Select tiles and corners in the same coordinate system as the rotated artwork.
        for (int z = 0; z < TILE_COUNT; z++) {
            for (int x = 0; x < TILE_COUNT; x++) {
                int tileU = swapAxes ? z : x;
                int tileV = swapAxes ? x : z;
                if (reverseU) {
                    tileU = TILE_COUNT - 1 - tileU;
                }
                if (reverseV) {
                    tileV = TILE_COUNT - 1 - tileV;
                }
                float uNear = uEdges[tileU + (reverseU ? 1 : 0)];
                float uFar = uEdges[tileU + (reverseU ? 0 : 1)];
                float vNear = vEdges[tileV + (reverseV ? 1 : 0)];
                float vFar = vEdges[tileV + (reverseV ? 0 : 1)];

                int worldTile = z * TILE_COUNT + x;
                frondTiles[worldTile] = tileV * TILE_COUNT + tileU;
                tileUvs[worldTile] = new LawnSlopeSurface.TopUv(swapAxes, uNear, uFar, vNear, vFar);
                tileTransforms[worldTile] = quad -> {
                    if (quad.tintIndex() == 2) {
                        if (frondMeshes != null) {
                            return false;
                        }
                        quad.chunkLayer(ChunkSectionLayer.CUTOUT);
                    } else if (quad.tintIndex() == 1 && quad.lightFace() == Direction.UP) {
                        for (int vertex = 0; vertex < 4; vertex++) {
                            boolean east = quad.x(vertex) > 0.5f;
                            boolean south = quad.z(vertex) > 0.5f;
                            boolean farU = swapAxes ? south : east;
                            boolean farV = swapAxes ? east : south;
                            quad.uv(vertex, farU ? uFar : uNear, farV ? vFar : vNear);
                        }
                    }
                    return true;
                };
            }
        }
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter world, BlockPos pos, BlockState state,
                          RandomSource random, java.util.function.Predicate<Direction> culled) {
        int x = Math.floorMod(pos.getX(), TILE_COUNT);
        int z = Math.floorMod(pos.getZ(), TILE_COUNT);
        int worldTile = z * TILE_COUNT + x;
        boolean fullHeight = surfaceY == 1.0f;
        BlockPos abovePos = fullHeight ? pos.above() : null;
        BlockState above = abovePos == null ? null : world.getBlockState(abovePos);
        LawnSlope.Survey survey = LawnSlope.survey(world, pos, layers, above);
        int mask = survey.mask();
        BlockState below = culled.test(Direction.DOWN) ? null : world.getBlockState(pos.below());
        int hiddenFaces = verticalCullFaces(below, above, fullHeight) | survey.hiddenWalls();
        boolean restoreRoof = false;
        boolean buriedFronds = (hiddenFaces & UP_FACE) != 0;
        if (above != null && mask == 0 && !buriedFronds) {
            boolean culledRoof = culled.test(Direction.UP);
            if (culledRoof || above.hasProperty(BlockStateProperties.LAYERS)) {
                // The conservative culling plateau is narrower than the visible flat roof.
                boolean fullCover = culledRoof ? LawnSlope.hasFullLowerFace(world, abovePos, above)
                    : LawnSlope.isFullWidthLayer(world, abovePos, above);
                restoreRoof = culledRoof && !fullCover;
                buriedFronds = fullCover;
            }
        }
        // Bevels and partial layers have no UP cull face. Give their dry blades the same
        // minimum light from above the turf as flat full lawn, even if the soil cell is dark.
        boolean sampleRoofLight = restoreRoof
            || ((!fullHeight || mask != 0) && state.getFluidState().isEmpty());
        int roofLight = sampleRoofLight ? net.minecraft.util.LightCoordsUtil.getLightCoords(world, pos.above()) : 0;
        QuadTransform tileTransform = tileTransforms[worldTile];
        boolean hideBakedFronds = buriedFronds && frondMeshes == null;
        boolean lightBakedFronds = sampleRoofLight && frondMeshes == null;
        int transformFaces = hiddenFaces;
        boolean flatBody = mask == 0 && transformFaces == 0 && !hideBakedFronds && !lightBakedFronds;
        QuadTransform bodyTransform = flatBody ? tileTransform : quad -> {
            Direction side = quad.cullFace();
            if (side != null && (transformFaces & faceBit(side)) != 0) {
                return false;
            }
            if (quad.tintIndex() == 2) {
                if (hideBakedFronds) {
                    return false;
                }
                if (mask != 0 && frondMeshes == null) {
                    for (int vertex = 0; vertex < 4; vertex++) {
                        float vx = quad.x(vertex);
                        float vz = quad.z(vertex);
                        quad.pos(vertex, vx, quad.y(vertex) + LawnSlope.offsetAt(mask, vx, vz, dropScale), vz);
                    }
                    quad.cullFace(null);
                }
                if (lightBakedFronds) {
                    for (int vertex = 0; vertex < 4; vertex++) {
                        quad.lightmap(vertex, roofLight);
                    }
                }
            } else {
                if ((mask != 0 && quad.tintIndex() == 1 && quad.lightFace() == Direction.UP)
                    || (side != null && side.getAxis().isHorizontal() && LawnSlopeSurface.variesFromFlat(mask, side))) {
                    return false;
                }
            }
            return tileTransform.transform(quad);
        };
        emitter.pushTransform(bodyTransform);
        try {
            super.emitQuads(emitter, world, pos, state, random, culled);
        } finally {
            emitter.popTransform();
        }
        if (mask != 0) {
            emitGrade(world, state, pos, emitter, culled, survey, tileUvs[worldTile]);
        } else {
            if (restoreRoof) {
                emitRoof(state, emitter, culled, 0, tileUvs[worldTile], roofLight);
            }
            if (state.is(Botanikos.MOWED_LAWN)) {
                restoreExposedFlatSides(world, state, pos, emitter, culled, hiddenFaces);
            }
        }
        if (frondMeshes != null && !buriedFronds) {
            Mesh mesh = frondMeshes[frondTiles[worldTile]];
            if (fullHeight && mask == 0 && !restoreRoof) {
                mesh.outputTo(emitter);
                return;
            }
            emitter.pushTransform(quad -> {
                float shift = surfaceY - 1.0f;
                if (mask != 0) {
                    // Both faces share root endpoints. Seat the whole blade at
                    // the lower endpoint, including when both are above flat turf.
                    shift += Math.min(LawnSlope.offsetAt(mask, quad.x(0), quad.z(0), dropScale),
                        LawnSlope.offsetAt(mask, quad.x(1), quad.z(1), dropScale));
                }
                quad.cullFace(null);
                for (int vertex = 0; vertex < 4; vertex++) {
                    quad.pos(vertex, quad.x(vertex), quad.y(vertex) + shift, quad.z(vertex));
                    if (sampleRoofLight) {
                        quad.lightmap(vertex, roofLight);
                    }
                }
                return true;
            });
            try {
                mesh.outputTo(emitter);
            } finally {
                emitter.popTransform();
            }
        }
    }

    static int verticalCullFaces(BlockState below, BlockState above, boolean fullHeight) {
        // A Botanikos layer has a continuous underside, and any full lawn below it stays flat through that contact.
        int faces = isFullLawn(below) ? DOWN_FACE : 0;
        if (fullHeight && above != null && (above.is(Botanikos.MOWED_LAWN) || above.is(Botanikos.MOWED_LAWN_LAYER))) {
            faces |= UP_FACE;
        }
        return faces;
    }

    private static boolean isFullLawn(BlockState state) {
        return state != null && (state.is(Botanikos.MOWED_LAWN)
            || (state.is(Botanikos.MOWED_LAWN_LAYER) && state.getValue(MowedLawnLayerBlock.LAYERS) == 8));
    }

    static int faceBit(Direction side) {
        return switch (side) {
            case UP -> UP_FACE;
            case DOWN -> DOWN_FACE;
            default -> LawnSlopeSurface.sideBit(side);
        };
    }

    private void emitRoof(BlockState state, QuadEmitter emitter, java.util.function.Predicate<Direction> culled,
                          int mask, LawnSlopeSurface.TopUv uv, int light) {
        Direction topCull = surfaceY == 1.0f ? Direction.UP : null;
        for (BakedQuad quad : quads(topCull)) {
            if (quad.materialInfo().isTinted() && quad.materialInfo().tintIndex() == 1 && quad.direction() == Direction.UP) {
                LawnSlopeSurface.emitTop(emitter, quad, mask, surfaceY, uv);
            } else if (mask == 0 && quad.materialInfo().tintIndex() == 2 && frondMeshes == null) {
                emitter.fromBakedQuad(quad);
                emitter.chunkLayer(ChunkSectionLayer.CUTOUT);
                for (int vertex = 0; vertex < 4; vertex++) {
                    emitter.lightmap(vertex, light);
                }
                emitter.emit();
            }
        }
    }

    private void emitGrade(BlockAndTintGetter world, BlockState state, BlockPos pos, QuadEmitter emitter,
                           java.util.function.Predicate<Direction> culled, LawnSlope.Survey survey, LawnSlopeSurface.TopUv uv) {
        int mask = survey.mask();
        emitRoof(state, emitter, culled, mask, uv, 0);
        BlockPos.MutableBlockPos neighborPos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < LawnSlopeSurface.SIDES.length; i++) {
            Direction side = LawnSlopeSurface.SIDES[i];
            if (!LawnSlopeSurface.variesFromFlat(mask, side)) {
                continue;
            }
            Direction opposite = side.getOpposite();
            if ((survey.hiddenWalls() & (LawnSlope.NORTH << i)) != 0) {
                // A stacked column has a flat base. Where the exposed tile dips
                // at either tip, restore only the missing wedge below the cap.
                if (layers == 8 && survey.covered(i) && LawnSlopeSurface.variesFromFlat(mask & 255, side)) {
                    BlockState base = world.getBlockState(neighborPos.setWithOffset(pos, side));
                    BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(base);
                    if (!(model instanceof LawnSurfaceModel lawn)) continue;
                    for (BakedQuad quad : lawn.quads(opposite)) {
                        if (quad.direction() == opposite && quad.materialInfo().tintIndex() != 2) {
                            LawnSlopeSurface.emitSide(emitter, quad, opposite, 1, 0, surfaceY, mask, -1);
                        }
                    }
                }
                continue;
            }
            neighborPos.setWithOffset(pos, side);
            BlockState neighbor = world.getBlockState(neighborPos);
            boolean botanikosNeighbor = neighbor.getBlock() instanceof MowedLawnBlock;
            if (!botanikosNeighbor && !LawnSlopeSurface.variesFromFlat(mask >>> 8, side) && neighbor.canOcclude()
                && Block.isShapeFullBlock(neighbor.getFaceOcclusionShape(opposite))) {
                continue;
            }
            int adjacentLayers = LawnSlope.surfaceLayers(world, neighborPos, neighbor);
            int neighborMask = botanikosNeighbor ? survey.lowerSeam(i, layers, adjacentLayers) : 0;
            // A glass cube supports the turf, but the lawn's wall is visible through it.
            boolean hidesWall = botanikosNeighbor || neighbor.canOcclude() || neighbor.hasProperty(BlockStateProperties.LAYERS);
            float neighborY = hidesWall ? adjacentLayers * LawnSlope.STEP_HEIGHT : 0.0f;
            for (BakedQuad quad : quads(side)) {
                if (quad.direction() == side && quad.materialInfo().tintIndex() != 2) {
                    LawnSlopeSurface.emitSide(emitter, quad, side, surfaceY, mask, neighborY, neighborMask, 0.0f);
                }
            }
        }
    }

    private void restoreExposedFlatSides(BlockAndTintGetter world, BlockState state, BlockPos pos,
                                         QuadEmitter emitter, java.util.function.Predicate<Direction> culled, int hiddenFaces) {
        BlockPos.MutableBlockPos adjacentPos = new BlockPos.MutableBlockPos();
        for (Direction side : LawnSlopeSurface.SIDES) {
            if ((hiddenFaces & faceBit(side)) != 0 || !culled.test(side)) {
                continue;
            }
            adjacentPos.setWithOffset(pos, side);
            BlockState neighbor = world.getBlockState(adjacentPos);
            if (neighbor.getBlock() instanceof MowedLawnBlock
                || Block.isShapeFullBlock(neighbor.getFaceOcclusionShape(side.getOpposite()))) {
                continue;
            }
            // A non-lawn neighbour can hide the conservative seven-eighths culling shape but leave the top rim exposed.
            for (BakedQuad quad : quads(side)) {
                if (quad.direction() == side && quad.materialInfo().tintIndex() != 2) {
                    emitter.fromBakedQuad(quad).emit();
                }
            }
        }
    }

    private static float[] tileEdges(float min, float max) {
        float[] edges = new float[TILE_COUNT + 1];
        // Internal tile edges are shared exactly. The atlas edges stay just inside the sprite.
        edges[0] = Math.nextUp(min);
        for (int tile = 1; tile < TILE_COUNT; tile++) {
            edges[tile] = Mth.lerp((float) tile / TILE_COUNT, min, max);
        }
        edges[TILE_COUNT] = Math.nextDown(max);
        return edges;
    }
}
