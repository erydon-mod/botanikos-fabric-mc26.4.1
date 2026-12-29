package com.oliver.botanikos;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.function.Supplier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LevelChunk;

public final class TopiaryRaycast {
    private static final ThreadLocal<ClipContext> VANILLA_PASS = new ThreadLocal<>();
    private static final double CELL_EPSILON = 1.0e-7;

    private TopiaryRaycast() {
    }

    public interface ContextAccess {
        ClipContext.Block botanikos$shapeType();
    }

    public static boolean isOutline(ClipContext context) {
        return ((ContextAccess) context).botanikos$shapeType() == ClipContext.Block.OUTLINE;
    }

    public static boolean skipAnchorShape(ClipContext context, BlockState state) {
        return VANILLA_PASS.get() == context && isOverhangingPlant(state);
    }

    public static boolean isOverhangingPlant(BlockState state) {
        return state.getBlock() instanceof WisteriaBlock || hasWideOutline(state);
    }

    private static boolean hasWideOutline(BlockState state) {
        return Botanikos.isHedge(state.getBlock()) || state.getBlock() instanceof OrnamentalGrassBlock
            || TopiaryBlock.isCrownAnchor(state);
    }

    public static BlockHitResult cast(Level world, ClipContext context, Supplier<BlockHitResult> vanillaRay) {
        ClipContext previous = VANILLA_PASS.get();
        BlockHitResult vanilla;
        // An oversized shape can hit beyond the current voxel. Let vanilla find the closer resident first.
        VANILLA_PASS.set(context);
        try {
            vanilla = vanillaRay.get();
        } finally {
            if (previous == null) {
                VANILLA_PASS.remove();
            } else {
                VANILLA_PASS.set(previous);
            }
        }

        return findCloser(world, context.getFrom(), context.getTo(), vanilla, false);
    }

    /** For editors that provide a nearest ordinary hit from their own block traversal. */
    public static BlockHitResult findCloser(Level world, Vec3 from, Vec3 end, BlockHitResult original) {
        return findCloser(world, from, end, original, true);
    }

    private static BlockHitResult findCloser(Level world, Vec3 from, Vec3 end, BlockHitResult original,
                                             boolean stopAtUnloaded) {
        Vec3 stop = original == null ? end : original.getLocation();
        if (from.equals(stop)) {
            return original;
        }
        Search search = new Search(world, from, end, original, stopAtUnloaded);
        BlockHitResult result = BlockGetter.traverseBlocks(from, stop, search, Search::visit, cursor -> cursor.best);
        return result == null || result.getType() == HitResult.Type.MISS ? original : result;
    }

    private static final class Search {
        private final Level world;
        private final Vec3 from;
        private final Vec3 end;
        private final boolean stopAtUnloaded;
        // Null values remember loaded sections without overhanging plants as well as unavailable sections.
        private final Long2ObjectOpenHashMap<LevelChunkSection> sections = new Long2ObjectOpenHashMap<>(8);
        private LongOpenHashSet tested;
        private long windowMin = Long.MIN_VALUE;
        private long windowMax = Long.MIN_VALUE;
        private boolean windowHasWidePlants;
        private boolean windowHasVerticalPlants;
        private LongOpenHashSet verticalSections;
        private long traversedChunk = Long.MIN_VALUE;
        private boolean traversedChunkLoaded;
        private BlockHitResult best;
        private double bestDistance;

        Search(Level world, Vec3 from, Vec3 end, BlockHitResult original, boolean stopAtUnloaded) {
            this.world = world;
            this.from = from;
            this.end = end;
            this.stopAtUnloaded = stopAtUnloaded;
            best = original;
            bestDistance = original == null || original.getType() == HitResult.Type.MISS
                ? Double.POSITIVE_INFINITY : from.distanceToSqr(original.getLocation());
        }

        BlockHitResult visit(BlockPos cell) {
            if (stopAtUnloaded && (world.isOutsideBuildHeight(cell.getY()) || !isTraversable(cell))) {
                return BlockHitResult.miss(from, Direction.UP, cell.immutable());
            }
            // Grass plumes can reach three cells above the anchor. A low planting bed reaches one below.
            int minX = cell.getX() - 1;
            int minY = cell.getY() - 3;
            int minZ = cell.getZ() - 1;
            int maxX = cell.getX() + 1;
            int maxY = cell.getY() + 1;
            int maxZ = cell.getZ() + 1;
            scanSections(minX, minY, minZ, maxX, maxY, maxZ);
            if (windowHasWidePlants || windowHasVerticalPlants) {
                // A diagonal hedge reaches halfway to the next anchor, at most one cell sideways.
                if (windowHasWidePlants) {
                    for (int y = minY; y <= maxY; y++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            for (int x = minX; x <= maxX; x++) {
                                testAnchor(x, y, z);
                            }
                        }
                    }
                } else {
                    // Vines only reach into the cells immediately above or below.
                    testAnchor(cell.getX(), cell.getY(), cell.getZ());
                    testAnchor(cell.getX(), cell.getY() + 1, cell.getZ());
                    testAnchor(cell.getX(), cell.getY() - 1, cell.getZ());
                }
            }
            // A candidate discovered early in the adjacent-cell search can lie past later candidates.
            return best != null && inCell(best.getLocation(), cell) ? best : null;
        }

        private boolean isTraversable(BlockPos cell) {
            int x = SectionPos.blockToSectionCoord(cell.getX());
            int z = SectionPos.blockToSectionCoord(cell.getZ());
            long key = ChunkPos.pack(x, z);
            if (key != traversedChunk) {
                traversedChunk = key;
                traversedChunkLoaded = world.getChunkSource().getChunkNow(x, z) != null;
            }
            return traversedChunkLoaded;
        }

        private void scanSections(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            int lowSectionX = SectionPos.blockToSectionCoord(minX);
            int lowSectionY = SectionPos.blockToSectionCoord(minY);
            int lowSectionZ = SectionPos.blockToSectionCoord(minZ);
            int highSectionX = SectionPos.blockToSectionCoord(maxX);
            int highSectionY = SectionPos.blockToSectionCoord(maxY);
            int highSectionZ = SectionPos.blockToSectionCoord(maxZ);
            long low = SectionPos.asLong(lowSectionX, lowSectionY, lowSectionZ);
            long high = SectionPos.asLong(highSectionX, highSectionY, highSectionZ);
            if (low != windowMin || high != windowMax) {
                windowMin = low;
                windowMax = high;
                windowHasWidePlants = false;
                windowHasVerticalPlants = false;
                for (int y = lowSectionY; y <= highSectionY; y++) {
                    for (int z = lowSectionZ; z <= highSectionZ; z++) {
                        for (int x = lowSectionX; x <= highSectionX; x++) {
                            if (section(x, y, z) != null) {
                                if (verticalSections != null && verticalSections.contains(SectionPos.asLong(x, y, z))) {
                                    windowHasVerticalPlants = true;
                                } else {
                                    windowHasWidePlants = true;
                                }
                            }
                        }
                    }
                }
            }
        }

        private LevelChunkSection section(int x, int y, int z) {
            long key = SectionPos.asLong(x, y, z);
            LevelChunkSection section = sections.get(key);
            if (section != null || sections.containsKey(key)) {
                return section;
            }
            int index = world.getSectionIndexFromSectionY(y);
            if (index >= 0 && index < world.getSectionsCount()) {
                LevelChunk chunk = world.getChunkSource().getChunkNow(x, z);
                if (chunk != null) {
                    LevelChunkSection candidate = chunk.getSection(index);
                    if (!candidate.hasOnlyAir() && candidate.maybeHas(TopiaryRaycast::isOverhangingPlant)) {
                        section = candidate;
                        if (!candidate.maybeHas(TopiaryRaycast::hasWideOutline)) {
                            if (verticalSections == null) {
                                verticalSections = new LongOpenHashSet(4);
                            }
                            verticalSections.add(key);
                        }
                    }
                }
            }
            sections.put(key, section);
            return section;
        }

        private void testAnchor(int x, int y, int z) {
            LevelChunkSection section = section(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(y),
                SectionPos.blockToSectionCoord(z));
            if (section == null) {
                return;
            }
            BlockState state = section.getBlockState(SectionPos.sectionRelative(x), SectionPos.sectionRelative(y),
                SectionPos.sectionRelative(z));
            if (!isOverhangingPlant(state)) {
                return;
            }
            // A section containing a hedge can still be mostly air. Only track actual anchors.
            if (tested == null) tested = new LongOpenHashSet();
            if (!tested.add(BlockPos.asLong(x, y, z))) return;
            BlockPos anchor = new BlockPos(x, y, z);
            BlockHitResult hit = state.getShape(world, anchor).clip(from, end, anchor);
            if (hit != null) {
                double distance = from.distanceToSqr(hit.getLocation());
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = hit;
                }
            }
        }
    }

    private static boolean inCell(Vec3 point, BlockPos cell) {
        return point.x >= cell.getX() - CELL_EPSILON && point.x <= cell.getX() + 1.0 + CELL_EPSILON
            && point.y >= cell.getY() - CELL_EPSILON && point.y <= cell.getY() + 1.0 + CELL_EPSILON
            && point.z >= cell.getZ() - CELL_EPSILON && point.z <= cell.getZ() + 1.0 + CELL_EPSILON;
    }
}
