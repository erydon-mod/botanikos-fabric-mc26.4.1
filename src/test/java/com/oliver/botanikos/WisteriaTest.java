package com.oliver.botanikos;

import com.oliver.botanikos.TopiaryMesh.Vec;
import com.oliver.botanikos.TopiaryMesh.Vertex;
import com.oliver.botanikos.WisteriaBlock.Growth;
import com.oliver.botanikos.WisteriaBlock.Layout;
import com.oliver.botanikos.WisteriaMesh.Face;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;

import static com.oliver.botanikos.WisteriaMesh.BARK;
import static com.oliver.botanikos.WisteriaMesh.DOWN;
import static com.oliver.botanikos.WisteriaMesh.FLOWERS;
import static com.oliver.botanikos.WisteriaMesh.LEAVES;
import static com.oliver.botanikos.WisteriaMesh.SIDES;
import static com.oliver.botanikos.WisteriaMesh.SPRAY;
import static com.oliver.botanikos.WisteriaMesh.UP;

public final class WisteriaTest {
    private static final BlockPos ZERO = BlockPos.ZERO;
    private static final int NORTH = 1, EAST = 2, SOUTH = 4, WEST = 8;

    public static void main(String[] args) {
        checkGrowth();
        checkTiers();
        checkWallEnds();
        checkLayers();
        Set<Integer> variants = new HashSet<>();
        for (int x = -128; x < 128; x++) {
            int variant = WisteriaMesh.variant(x, 75, -17);
            check(variant >= 0 && variant < 32 && variant == WisteriaMesh.variant(x, 75, -17), "Unstable variant");
            variants.add(variant);
        }
        check(variants.size() == 32, "Missing vine variants");
        checkRun("east-west canopy", 0, new Layout(EAST | WEST, 0, true));
        checkRun("north-south canopy", 2, new Layout(NORTH | SOUTH, 0, true));
        checkRun("wide canopy", 0, new Layout(SIDES, 0, true));
        checkRun("vertical stalk", 1, new Layout(UP | DOWN, 0, false));
        checkRun("wall climber", 1, new Layout(UP | DOWN, NORTH, false));
        checkRun("supported canopy", 0, new Layout(EAST | WEST | DOWN, NORTH, true));
        checkRun("bottom tier", 0, tier(EAST | WEST, UP));
        checkRun("middle tier", 0, tier(EAST | WEST, UP | DOWN));
        checkRun("top tier", 2, tier(NORTH | SOUTH, DOWN));
        checkRun("covered wall", 2, new Layout(NORTH | SOUTH, UP | DOWN | WEST, true));
        checkMixedJoins();
        checkSpread();
        checkCache();
        System.out.println("Wisteria growth, mesh and cache checks passed.");
    }

    private static Layout tier(int sides, int tiers) {
        return new Layout(sides | tiers, 0, true, 0, 0, 8, tiers);
    }

    private static List<Face> build(Layout layout, int variant) {
        return WisteriaMesh.build(layout.links(), layout.solid(), layout.canopy(), variant,
            layout.bottomWall(), layout.topWall(), layout.layers(), layout.tiers());
    }

    private static void checkMixedJoins() {
        var turn = WisteriaMesh.build(NORTH | EAST | DOWN, WEST, true, 1);
        var span = WisteriaMesh.build(WEST | EAST, 0, true, 14);
        var end = WisteriaMesh.build(WEST, 0, false, 3);
        var stem = WisteriaMesh.build(UP, DOWN | WEST, false, 19);
        checkJoin(turn, span, 0, BARK, 4);
        checkJoin(turn, span, 0, LEAVES, 2);
        checkJoin(stem, turn, 1, BARK, 10);
        checkJoin(span, end, 0, BARK, 4);
        check(end.stream().allMatch(face -> face.texture().equals(BARK)), "Flowers on trained arm");
        var lower = build(tier(EAST | WEST, UP), 4);
        var upper = build(tier(EAST | WEST, DOWN), 6);
        checkJoin(lower, upper, 1, BARK, 10);
        checkJoin(lower, span, 0, LEAVES, 2);
        checkJoin(span, upper, 0, LEAVES, 2);
        // A fork leaving a wall must not lean back through it, even where two walls meet.
        for (int i = 0; i < 32; i++) {
            checkGeometry(WisteriaMesh.build(SOUTH | DOWN, NORTH, true, i), NORTH, 8);
            checkGeometry(WisteriaMesh.build(EAST | SOUTH | DOWN, NORTH | WEST, true, i), NORTH | WEST, 8);
        }
    }

    private static void checkSpread() {
        boolean high = false, overhang = false, trailing = false, low = false;
        for (int i = 0; i < 32; i++) {
            for (var face : WisteriaMesh.build(EAST | WEST, 0, true, i)) {
                for (var v : List.of(face.a(), face.b(), face.c(), face.d())) {
                    var p = v.position();
                    if (face.texture().equals(SPRAY)) {
                        high |= p.y() > 1.1;
                        overhang |= p.z() < -.08 || p.z() > 1.08;
                    }
                    trailing |= face.texture().equals(FLOWERS) && p.y() < 0;
                }
            }
            low |= build(tier(EAST | WEST, UP | DOWN), i).stream()
                .anyMatch(face -> face.texture().equals(SPRAY) && face.c().position().y() < .14);
        }
        check(high && overhang && trailing && low, "Missing high shoots, overhanging foliage or trailing skirts");
    }

    private static void checkCache() {
        var id = Identifier.fromNamespaceAndPath("botanikos", "wisteria_test");
        try (var contents = new SpriteContents(id, new FrameSize(64, 64),
                new NativeImage(64, 64, false))) {
            TextureAtlasSprite sprite = new TextureAtlasSprite(id, contents, 1024, 1024, 256, 256, 0) {};
            TextureAtlasSprite purple = new TextureAtlasSprite(id, contents, 1024, 1024, 384, 256, 0) {};
            TextureAtlasSprite white = new TextureAtlasSprite(id, contents, 1024, 1024, 512, 256, 0) {};
            var atlas = new WisteriaModels.Atlas(Map.of(BARK, sprite, LEAVES, sprite, SPRAY, sprite,
                FLOWERS, purple, WisteriaMesh.WHITE_FLOWERS, white));
            int span = EAST | WEST;
            var layout = new Layout(span, 0, true);
            var interior = tier(SIDES, UP | DOWN);
            int spans = 0, inside = 0;
            for (int i = 0; i < 32; i++) {
                var mesh = atlas.mesh(layout, i, false);
                check(mesh == atlas.mesh(new Layout(span, 0, true), i, false), "Failed to reuse canopy");
                check(mesh != atlas.mesh(new Layout(span, 0, false), i, false), "Stale training override");
                spans += countQuads(mesh, layout, i);
                inside += countQuads(atlas.mesh(interior, i, false), interior, i);
            }
            var lilacVine = atlas.mesh(layout, 7, false);
            var whiteVine = atlas.mesh(layout, 7, true);
            var tiered = tier(span, DOWN);
            var stalkBelow = new Layout(span | DOWN, 0, true);
            check(atlas.mesh(tiered, 7, false) != atlas.mesh(stalkBelow, 7, false)
                && !build(tiered, 7).equals(build(stalkBelow, 7)), "Stale canopy tier");
            int petals = countSprite(lilacVine, purple);
            check(petals > 0 && countSprite(whiteVine, white) == petals
                && countSprite(lilacVine, white) == 0 && countSprite(whiteVine, purple) == 0, "Flower atlas UVs");
            var climber = new Layout(UP | DOWN, NORTH, false);
            var straight = atlas.mesh(climber, 7, false);
            check(straight == atlas.mesh(climber, 7, true), "Stems should share the same mesh across colours");
            check(straight != atlas.mesh(new Layout(UP | DOWN, NORTH, false, 0, NORTH, 8), 7, false), "Stale lower wall");
            check(straight != atlas.mesh(new Layout(UP | DOWN, NORTH, false, NORTH, 0, 8), 7, false), "Stale upper wall");
            check(atlas.mesh(new Layout(UP, DOWN, false), 7, false)
                != atlas.mesh(new Layout(UP, DOWN, false, 0, 0, 3), 7, false), "Stale layer height");
            check(spans <= 32 * 192 && inside < spans, "Wisteria quad budget " + spans + " / " + inside);
            System.out.println("Wisteria Indigo totals for 32 variants. Spans " + spans + ", interiors " + inside + ".");
        }
    }

    private static int countSprite(Mesh mesh, TextureAtlasSprite sprite) {
        int[] count = {0};
        mesh.forEach(quad -> {
            if (quad.u(0) >= sprite.getU0() && quad.u(0) <= sprite.getU1()) count[0]++;
        });
        return count[0];
    }

    private static int countQuads(Mesh mesh, Layout layout, int variant) {
        int[] count = {0};
        mesh.forEach(quad -> count[0]++);
        int expected = build(layout, variant).stream().mapToInt(face -> face.doubleSided() ? 2 : 1).sum();
        check(count[0] > 0 && count[0] == expected, "Unexpected Indigo emission for " + layout);
        return count[0];
    }

    private static void checkGrowth() {
        BlockState auto = Botanikos.WISTERIA.defaultBlockState();
        BlockState white = Botanikos.WHITE_WISTERIA.defaultBlockState();
        for (BlockState state : List.of(auto, white)) {
            var id = Identifier.fromNamespaceAndPath("botanikos", state == auto ? "wisteria_lilac" : "wisteria_white");
            check(BuiltInRegistries.BLOCK.getValue(id) == state.getBlock() && BuiltInRegistries.ITEM.getValue(id) == state.getBlock().asItem(),
                "Block and item registration for " + id);
            check(state.getValue(WisteriaBlock.GROWTH) == Growth.AUTO, "Wisteria must start in automatic mode");
            check(state.getBlock().getStateDefinition().getPossibleStates().size() == 3, "Unexpected saved connection states");
            Plot mixed = new Plot();
            for (Direction d : Direction.values()) mixed.cells.put(ZERO.relative(d), state == auto ? white : auto);
            mixed.verify(state, SIDES | UP | DOWN, 0, true);
        }
        BlockState stem = auto.cycle(WisteriaBlock.GROWTH);
        BlockState canopy = stem.cycle(WisteriaBlock.GROWTH);
        check(stem.getValue(WisteriaBlock.GROWTH) == Growth.STEM && canopy.getValue(WisteriaBlock.GROWTH) == Growth.CANOPY
            && canopy.cycle(WisteriaBlock.GROWTH) == auto, "Training cycle");

        Plot plot = new Plot();
        plot.cells.put(ZERO.below(), Blocks.STONE.defaultBlockState());
        plot.verify(auto, 0, DOWN, true);
        plot.cells.put(ZERO.above(), auto);
        plot.verify(auto, UP, DOWN, false);
        plot.verify(canopy, UP, DOWN, true);
        plot.cells.put(ZERO.east(), stem);
        plot.verify(auto, UP | EAST, DOWN, true);
        plot.verify(stem, UP | EAST, DOWN, false);
        plot.cells.put(ZERO.east(), Blocks.STONE.defaultBlockState());
        plot.verify(auto, ZERO, new Layout(UP, DOWN | EAST, false, EAST, 0, 8));
        plot.cells.remove(ZERO.above());
        plot.cells.put(ZERO.below(), canopy);
        plot.verify(auto, ZERO, new Layout(DOWN, EAST, true, 0, EAST, 8));
        plot.verify(stem, ZERO, new Layout(DOWN, EAST, false, 0, EAST, 8));
    }

    private static void checkTiers() {
        var lilac = Botanikos.WISTERIA.defaultBlockState();
        var white = Botanikos.WHITE_WISTERIA.defaultBlockState();
        var stem = white.setValue(WisteriaBlock.GROWTH, Growth.STEM);
        var trained = lilac.setValue(WisteriaBlock.GROWTH, Growth.CANOPY);
        Plot rows = new Plot();
        rows.cells.put(ZERO.east(), white);
        rows.cells.put(ZERO.west(), lilac);
        rows.cells.put(ZERO.above(), white);
        rows.cells.put(ZERO.below(), lilac);
        int links = EAST | WEST | UP | DOWN;
        // A perpendicular run crossing overhead or a stem below does not make a parallel row.
        rows.cells.put(ZERO.above().north(), white);
        rows.verify(lilac, links, 0, true);
        rows.cells.put(ZERO.above().west(), lilac);
        rows.verify(lilac, ZERO, new Layout(links, 0, true, 0, 0, 8, UP));
        rows.cells.put(ZERO.below().east(), white);
        rows.verify(lilac, ZERO, tier(EAST | WEST, UP | DOWN));
        rows.cells.put(ZERO.above().east(), white);
        rows.cells.put(ZERO.below().west(), lilac);
        check(rows.verify(lilac, ZERO, tier(EAST | WEST, UP | DOWN)) == 8, "Continue only to the first matching arm");
        rows.cells.put(ZERO.above(), stem);
        rows.verify(lilac, ZERO, new Layout(links, 0, true, 0, 0, 8, DOWN));
        rows.verify(stem, links, 0, false);

        Plot column = new Plot();
        column.cells.put(ZERO.below(), white.setValue(WisteriaBlock.GROWTH, Growth.CANOPY));
        column.verify(lilac, DOWN, 0, true);
        column.verify(trained, ZERO, tier(0, DOWN));
    }

    private static void checkWallEnds() {
        BlockState lower = Botanikos.WHITE_WISTERIA.defaultBlockState();
        BlockState upper = Botanikos.WISTERIA.defaultBlockState();
        Direction[] directions = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        for (int i = 0; i < directions.length; i++) {
            int wall = 1 << i;
            BlockPos support = ZERO.relative(directions[i]);
            Plot plot = new Plot();
            plot.cells.put(ZERO, lower);
            plot.cells.put(ZERO.above(), upper);
            plot.cells.put(ZERO.below(), Blocks.STONE.defaultBlockState());
            // Each side of a change in support must choose the very same stem anchor.
            for (int ends = 1; ends <= 3; ends++) {
                int low = (ends & 1) == 0 ? 0 : wall;
                int high = (ends & 2) == 0 ? 0 : wall;
                plot.cells.put(support, (low == 0 ? Blocks.AIR : Blocks.STONE).defaultBlockState());
                plot.cells.put(support.above(), (high == 0 ? Blocks.AIR : Blocks.STONE).defaultBlockState());
                var bottom = new Layout(UP, DOWN | low, false, low, low & high, 8);
                var top = new Layout(DOWN, high, true, low & high, high, 8);
                plot.verify(lower, ZERO, bottom);
                plot.verify(upper, ZERO.above(), top);
                var stalk = build(bottom, 3);
                checkJoin(stalk, build(top, 9), 1, BARK, 10);
                Vec anchor = new Vec(.5f, 1, .5f).plus(WisteriaMesh.wallOffset(low & high));
                for (var v : seam(stalk, 1, 1, BARK)) {
                    check(Math.hypot(v.position().x() - anchor.x(), v.position().z() - anchor.z()) < .13,
                        "Stem joint misses wall anchor");
                }
            }
        }
    }

    private static void checkLayers() {
        BlockState stem = Botanikos.WISTERIA.defaultBlockState().setValue(WisteriaBlock.GROWTH, Growth.STEM);
        Plot plot = new Plot();
        plot.cells.put(ZERO.above(), Botanikos.WHITE_WISTERIA.defaultBlockState());
        plot.cells.put(ZERO.north(), Blocks.STONE.defaultBlockState());
        for (int layers = 1; layers <= 8; layers++) {
            plot.cells.put(ZERO.below(), Botanikos.MOWED_LAWN_LAYER.defaultBlockState().setValue(BlockStateProperties.LAYERS, layers));
            var layout = new Layout(UP, NORTH | DOWN, false, NORTH, 0, layers);
            plot.verify(stem, ZERO, layout);
            var root = build(layout, 16);
            checkGeometry(root, NORTH | DOWN, layers);
            double foot = root.stream().filter(f -> f.texture().equals(BARK))
                .flatMap(face -> List.of(face.a(), face.b(), face.c(), face.d()).stream())
                .mapToDouble(v -> v.position().y()).min().orElseThrow();
            check(foot == (layers - 8) / 8.0, "Stem fails to meet layer " + layers);
            checkJoin(root, WisteriaMesh.build(DOWN, 0, true, 2), 1, BARK, 10);
        }
        plot.cells.put(ZERO.below(), Blocks.STONE_SLAB.defaultBlockState());
        plot.verify(stem, ZERO, new Layout(UP, NORTH | DOWN, false, NORTH, 0, 4));
    }

    private static void checkRun(String name, int axis, Layout layout) {
        IntSummaryStatistics counts = new IntSummaryStatistics();
        Set<Integer> lengths = new HashSet<>();
        IntSummaryStatistics heads = new IntSummaryStatistics();
        boolean open = layout.canopy() && layout.solid() == 0 && (layout.links() & (UP | DOWN)) == 0;
        List<Face> previous = build(layout, 31);
        for (int variant = 0; variant < 32; variant++) {
            List<Face> mesh = build(layout, variant);
            check(!previous.equals(mesh), "Repeated geometry in " + name);
            counts.accept(checkGeometry(mesh, layout.solid(), layout.layers()));
            if (layout.canopy()) checkFlowers(mesh, lengths, heads);
            checkJoin(previous, mesh, axis, BARK, axis == 1 ? 10 : 4);
            if (layout.canopy()) checkJoin(previous, mesh, axis, LEAVES, 2);
            previous = mesh;
        }
        if (open) check(lengths.equals(Set.of(40, 73, 108)), "Unexpected flower lengths in " + name + " " + lengths);
        if (layout.tiers() != 0) check(heads.getMax() - heads.getMin() > 30, "Level flower heads in " + name);
        System.out.printf("Wisteria %s: %d-%d quads including reverse faces.%n", name, counts.getMin(), counts.getMax());
    }

    private static int checkGeometry(List<Face> mesh, int solid, int layers) {
        int emitted = 0;
        for (Face face : mesh) {
            var n = face.normal();
            check(Math.abs(n.dot(n) - 1) < .0001, "Degenerate " + face.texture());
            for (Vertex v : List.of(face.a(), face.b(), face.c(), face.d())) {
                check(v.u() >= 0 && v.u() <= 1 && v.v() >= 0 && v.v() <= 1, "UV outside " + face.texture());
                var p = v.position();
                double bottom = face.texture().equals(BARK) ? (layers - 8) / 8.0 : (solid & DOWN) == 0 ? -.321 : 0;
                check(p.x() >= ((solid & WEST) == 0 ? -.381 : 0) && p.x() <= ((solid & EAST) == 0 ? 1.381 : 1)
                    && p.z() >= ((solid & NORTH) == 0 ? -.381 : 0) && p.z() <= ((solid & SOUTH) == 0 ? 1.381 : 1)
                    && p.y() >= bottom && p.y() <= ((solid & UP) == 0 ? 1.401 : 1), "Overgrown " + face.texture() + " " + p);
            }
            emitted += face.doubleSided() ? 2 : 1;
        }
        return emitted;
    }

    private static void checkFlowers(List<Face> mesh, Set<Integer> lengths, IntSummaryStatistics heads) {
        int groups = 0;
        for (int i = 0; i < mesh.size(); i++) {
            if (!mesh.get(i).texture().equals(FLOWERS)) continue;
            check(i + 3 < mesh.size(), "Incomplete flower cluster");
            Vec centre = null, previous = null, tip = null, first = null;
            for (int plane = 0; plane < 4; plane++) {
                Face card = mesh.get(i + plane);
                check(card.texture().equals(FLOWERS) && card.doubleSided(), "Missing flower plane");
                Vec top = card.a().position().plus(card.b().position()).scale(.5f);
                Vec bottom = card.c().position().plus(card.d().position()).scale(.5f);
                Vec across = card.b().position().minus(card.a().position()).normalized();
                if (plane > 0) {
                    Vec delta = top.minus(centre);
                    Vec end = bottom.minus(tip);
                    check(delta.dot(delta) < .000001 && end.dot(end) < .000001, "Detached flower planes");
                    check(Math.abs(previous.dot(across) - Math.sqrt(.5)) < .001, "Flower planes must turn by 45 degrees");
                    check(Math.abs(first.dot(across) - Math.cos(plane * Math.PI / 4)) < .001, "Duplicate flower plane");
                } else {
                    first = across;
                    lengths.add(Math.round(100 * (top.y() - bottom.y())));
                    heads.accept(Math.round(100 * top.y()));
                }
                centre = top;
                tip = bottom;
                previous = across;
            }
            groups++;
            i += 3;
        }
        check(groups > 0, "No flowers on open span");
    }

    private static void checkJoin(List<Face> first, List<Face> second, int axis, String texture, int expected) {
        Set<Vertex> edge = seam(first, axis, 1, texture);
        check(edge.size() == expected && edge.equals(seam(second, axis, 0, texture)),
            "Mismatched " + texture + " joint on axis " + axis);
    }

    // Translate the shared plane to zero and identify the opposite edges of the repeating sprite.
    private static Set<Vertex> seam(List<Face> mesh, int axis, int plane, String texture) {
        Set<Vertex> edge = new HashSet<>();
        for (Face face : mesh) {
            if (!face.texture().equals(texture)) continue;
            for (Vertex v : List.of(face.a(), face.b(), face.c(), face.d())) {
                if (v.position().component(axis) == plane) {
                    edge.add(new Vertex(v.position().withComponent(axis, 0), v.u() % 1, v.v() % 1, v.tone()));
                }
            }
        }
        return edge;
    }

    private static void check(boolean passed, String reason) {
        if (!passed) throw new AssertionError(reason);
    }

    private static final class Plot implements BlockGetter {
        final Map<BlockPos, BlockState> cells = new HashMap<>();
        int reads;

        void verify(BlockState state, int links, int solid, boolean canopy) {
            verify(state, ZERO, new Layout(links, solid, canopy));
        }

        int verify(BlockState state, BlockPos pos, Layout expected) {
            reads = 0;
            var result = WisteriaBlock.survey(state, this, pos);
            check(result.equals(expected), "Expected " + expected + ", got " + result);
            int surveyReads = reads;
            int walls = Integer.bitCount(result.solid() & SIDES);
            int vertical = Integer.bitCount(result.links() & (UP | DOWN));
            int armsToCheck = Integer.bitCount(result.links() & SIDES);
            int rows = 0;
            if (result.canopy() && armsToCheck != 0) {
                for (BlockPos candidate : List.of(pos.above(), pos.below())) {
                    var neighbour = cells.get(candidate);
                    if (neighbour == null || !(neighbour.getBlock() instanceof WisteriaBlock)) continue;
                    var other = neighbour.getValue(WisteriaBlock.GROWTH);
                    if (other == Growth.STEM || (other == Growth.CANOPY && state.getValue(WisteriaBlock.GROWTH) == Growth.CANOPY)) continue;
                    rows++;
                }
            }
            int probes = surveyReads - (6 + walls * vertical);
            check(probes >= rows && probes <= rows * armsToCheck, "Survey reads " + surveyReads + " for " + result);
            check(state.getCollisionShape(this, pos, CollisionContext.empty()).isEmpty(), "Blocked passage");
            reads = 0;
            var shape = state.getShape(this, pos);
            check(reads == 6 + walls * vertical, "Selection scanned adjoining rows");
            Vec relative = WisteriaMesh.wallOffset(result.solid());
            double x = .5 + relative.x(), z = .5 + relative.z();
            Vec3 fork = new Vec3(x, .735, z);
            var top = shape.clip(new Vec3(x, 2, z), fork, ZERO);
            var east = shape.clip(new Vec3(2, .735, z), fork, ZERO);
            int arms = result.links() | result.solid();
            double height = (arms & UP) != 0 ? 1 : result.canopy() ? 15.5 / 16 : 14.0 / 16;
            check(top != null && top.getDirection() == Direction.UP && Math.abs(top.getLocation().y - height) < .0001, "Top hit");
            check(east != null && east.getDirection() == Direction.EAST && east.getLocation().x > x, "Fork hit");
            if ((arms & EAST) != 0) check(shape.max(Direction.Axis.X) == 1, "East arm stops short");
            if (result.layers() != 8) {
                check(shape.min(Direction.Axis.Y) == (result.layers() - 8) / 8.0, "Unselectable roots");
            }
            if (!result.canopy() && walls == 1 && (arms & DOWN) != 0) {
                check(Math.abs(Math.hypot(relative.x(), relative.z()) - .33) < .01, "Wall offset");
                var centre = new Vec3(.5, .45, .5);
                check(shape.clip(centre, new Vec3(.5, .55, .5), ZERO) == null, "Phantom central stem");
            }
            return surveyReads;
        }

        public BlockState getBlockState(BlockPos pos) {
            reads++;
            return cells.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        public int getHeight() { return 384; }
        public int getMinY() { return -64; }
        public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    }
}
