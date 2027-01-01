package com.oliver.botanikos;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadTransform;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;

final class BoxEdgingModels {

    private BoxEdgingModels() {
    }

    static void register() {
        Map<String, Style> styles = Map.of(
            Botanikos.BOX_EDGING_ID.getPath(), new Style(Botanikos.BOX_EDGING, TopiaryMesh.Species.BUXUS,
                sprite("topiary_buxus"), sprite("topiary_buxus_sprig"), sprite("box_edging_repeat")),
            Botanikos.YEW_HEDGE_ID.getPath(), new Style(Botanikos.YEW_HEDGE, TopiaryMesh.Species.YEW,
                sprite("topiary_yew"), sprite("topiary_yew_sprig"), sprite("yew_hedge_repeat"))
        );
        ModelLoadingPlugin.register(context -> {
            if (!com.oliver.botanikos.client.RendererNotice.available()) return;
            Map<Style, AtlasMeshes> atlases = new ConcurrentHashMap<>();
            context.modifyBlockModelAfterBake().register((model, bake) -> {
                if (!(bake.state().getBlock() instanceof BoxEdgingBlock)) return model;
                var style = styles.get(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(bake.state().getBlock()).getPath());
                return new EdgingModel(model, atlas(bake.baker(), style, atlases));
            });
            context.modifyItemModelAfterBake().register((model, bake) -> {
                if (!"botanikos".equals(bake.itemId().getNamespace())) return model;
                Style style = styles.get(bake.itemId().getPath());
                if (style == null) return model;
                var meshes = atlas(bake.bakingContext().blockModelBaker(), style, atlases);
                return GardenModel.item(bake.bakingContext().blockModelBaker(), bake.itemId(),
                    com.google.common.base.Suppliers.memoize(meshes::inventory));
            });
        });
    }

    private static AtlasMeshes atlas(net.minecraft.client.resources.model.ModelBaker baker, Style style, Map<Style, AtlasMeshes> atlases) {
        return atlases.computeIfAbsent(style, variety -> new AtlasMeshes(variety,
            GardenModel.sprite(baker, variety.leaves), GardenModel.sprite(baker, variety.sprigs),
            GardenModel.sprite(baker, variety.repeat)));
    }

    private static Material sprite(String path) {
        return new Material(Identifier.fromNamespaceAndPath("botanikos", "block/" + path));
    }

    static final class EdgingModel extends GardenModel {
        private final AtlasMeshes meshes;

        EdgingModel(BlockStateModel model, AtlasMeshes meshes) {
            wrapped = model;
            this.meshes = meshes;
        }

        @Override
        public void emitQuads(QuadEmitter emitter, BlockAndTintGetter world, BlockPos pos, BlockState state,
                              RandomSource random, java.util.function.Predicate<Direction> culled) {
            boolean tall = state.getValue(BoxEdgingBlock.TALL);
            int layers = state.getValue(BoxEdgingBlock.LAYERS);
            var run = BoxEdgingBlock.survey(state, world, pos);
            int key = run.key();
            HedgeSlope bend = run.bend();
            int phaseIndex = BoxEdgingMesh.phaseIndex(pos.getX(), pos.getY(), pos.getZ());
            QuadTransform phase = meshes.phases[phaseIndex];
            if (!tall) {
                Parts parts = meshes.parts(key, false, layers, 0, 0, bend);
                meshes.emit(parts.body, emitter, phase);
                meshes.emit(parts.roof, emitter, phase);
                // A supporting block covers only the anchor, not the span beyond its edge.
                if (key > 15 || layers < 8 || !culled.test(Direction.DOWN)) {
                    meshes.emit(parts.bottom, emitter, phase);
                }
                AccentMeshes accents = meshes.accents(new AccentKey(key, false, layers, 0, 0, key, null, phaseIndex, bend));
                accents.walls.outputTo(emitter);
                accents.roof.outputTo(emitter);
                return;
            }
            int shorter = run.shorter(), above = run.above(), below = run.below(), belowShorter = run.belowShorter();
            int visible = BoxEdgingFootprint.stepProfile(key, below, belowShorter);
            int borrowed = visible & ~key;
            int roundedBase = borrowed & belowShorter;
            int roundedTop = roundedBase | shorter;
            BoxEdgingMesh.Profile covering = above == BoxEdgingMesh.NO_CONTACT ? null : new BoxEdgingMesh.Profile(
                BoxEdgingFootprint.stepProfile(above, key, shorter), shorter & ~above);
            boolean roofVisible = covering != null || visible > 15 || layers < 8
                || bend != HedgeSlope.FLAT || !culled.test(Direction.UP);
            Parts parts = meshes.parts(visible, true, layers, roundedBase, roundedTop, bend);
            meshes.emit(parts.body, emitter, phase);
            for (int side = 0; side < parts.ports.size(); side++) {
                int bit = 1 << side;
                PortMeshes port = parts.ports.get(side);
                if ((borrowed & bit) != 0) {
                    meshes.emit(port.full, emitter, phase);
                    meshes.emit(port.lower, emitter, phase);
                } else if ((shorter & bit) != 0) {
                    meshes.emit(port.raised, emitter, phase);
                } else {
                    continue;
                }
                if (above != BoxEdgingMesh.NO_CONTACT || !roofVisible) {
                    meshes.emit(port.upper, emitter, phase);
                }
            }
            if (covering != null || !roofVisible) {
                meshes.emit(parts.upperWalls, emitter, phase);
            } else {
                meshes.emit(parts.roof, emitter, phase);
            }
            if (covering != null) {
                meshes.emitContact(emitter, phase, new Contact(new BoxEdgingMesh.Profile(visible, roundedTop),
                    covering, true, layers, bend));
            }
            if (below != BoxEdgingMesh.NO_CONTACT) {
                meshes.emit(parts.lowerWalls, emitter, phase);
                meshes.emitContact(emitter, phase, new Contact(new BoxEdgingMesh.Profile(visible, roundedBase),
                    new BoxEdgingMesh.Profile(below, belowShorter), false, layers, bend));
            } else if (visible > 15 || layers < 8 || !culled.test(Direction.DOWN)) {
                meshes.emit(parts.bottom, emitter, phase);
            }
            AccentMeshes accents = meshes.accents(new AccentKey(visible, true, layers, roundedBase, roundedTop,
                key, covering, phaseIndex, bend));
            accents.walls.outputTo(emitter);
            if (roofVisible) {
                accents.roof.outputTo(emitter);
            }
        }
    }

    static final class AtlasMeshes {
        private final Style style;
        private final BoxEdgingMesh.Foliage foliage;
        private final TextureAtlasSprite leaves;
        private final TextureAtlasSprite sprigs;
        private final TextureAtlasSprite canopy;
        private final boolean useSheet;
        private final QuadTransform[] phases;
        private final Renderer renderer = Renderer.get();
        private final Cache<PartKey, Parts> parts = CacheBuilder.newBuilder().maximumSize(384).build();
        private final Cache<Contact, Mesh> contact = CacheBuilder.newBuilder().maximumSize(512).build();
        private final Cache<AccentKey, AccentMeshes> accents = CacheBuilder.newBuilder().maximumSize(192).build();

        AtlasMeshes(Style style, TextureAtlasSprite leaves, TextureAtlasSprite sprigs, TextureAtlasSprite sheet) {
            this.style = style;
            foliage = BoxEdgingMesh.Foliage.of(style.species);
            this.leaves = leaves;
            this.sprigs = sprigs;
            useSheet = sheet.contents().name().equals(style.repeat.sprite());
            canopy = useSheet ? sheet : leaves;
            phases = phases(canopy);
        }

        Parts parts(int key, boolean tall, int layers, int roundedBase, int roundedTop, HedgeSlope bend) {
            var index = new PartKey(key, tall, layers, roundedBase, roundedTop, bend);
            Parts existing = parts.getIfPresent(index);
            if (existing != null) {
                return existing;
            }
            BoxEdgingMesh.Geometry geometry = BoxEdgingMesh.geometry(key, tall, roundedBase, roundedTop, foliage);
            Parts baked = new Parts(mesh(geometry.body(), layers, bend), mesh(geometry.roof(), layers, bend),
                mesh(geometry.bottom(), layers, bend), mesh(geometry.upperWalls(), layers, bend),
                mesh(geometry.lowerWalls(), layers, bend), geometry.ports().stream()
                .map(port -> new PortMeshes(mesh(port.raised(), layers, bend), mesh(port.full(), layers, bend),
                    mesh(port.upper(), layers, bend), mesh(port.lower(), layers, bend))).toList());
            Parts shared = parts.asMap().putIfAbsent(index, baked);
            return shared == null ? baked : shared;
        }

        AccentMeshes accents(AccentKey key) {
            AccentMeshes existing = accents.getIfPresent(key);
            if (existing != null) {
                return existing;
            }
            BoxEdgingMesh.Accents geometry = BoxEdgingMesh.accents(key.profile, key.tall, key.roundedBase,
                key.roundedTop, key.links, key.covering, key.phase, style.species);
            AccentMeshes baked = new AccentMeshes(mesh(geometry.walls(), key.layers, key.bend),
                mesh(geometry.roof(), key.layers, key.bend));
            AccentMeshes shared = accents.asMap().putIfAbsent(key, baked);
            return shared == null ? baked : shared;
        }

        void emit(Mesh mesh, QuadEmitter emitter, QuadTransform phase) {
            if (!useSheet) {
                mesh.outputTo(emitter);
                return;
            }
            mesh.forEach(quad -> {
                emitter.copyFrom(quad);
                // Outer render adapters, including Continuity, receive atlas coordinates from the first emit.
                phase.transform(emitter);
                emitter.emit();
            });
        }

        void emitContact(QuadEmitter emitter, QuadTransform phase, Contact join) {
            if (!join.owned.equals(join.neighbor)) {
                Mesh existing = contact.getIfPresent(join);
                if (existing == null) {
                    Mesh baked = mesh(BoxEdgingMesh.contact(join.owned, join.neighbor, join.top, foliage), join.layers, join.bend);
                    existing = contact.asMap().putIfAbsent(join, baked);
                    if (existing == null) {
                        existing = baked;
                    }
                }
                emit(existing, emitter, phase);
            }
        }

        private Mesh mesh(List<BoxEdgingMesh.Face> faces, int layers, HedgeSlope bend) {
            MutableMesh builder = renderer.mutableMesh();
            QuadEmitter emitter = builder.emitter();
            for (BoxEdgingMesh.Face face : HedgeUv.split(BoxEdgingMesh.seat(faces, layers, bend))) {
                TextureAtlasSprite sprite = face.sprig() ? sprigs : canopy;
                TopiaryMesh.Vec normal = face.normal();
                meshFace(emitter, sprite, normal, face.projection(), face.a(), face.b(), face.c(), face.d());
                if (face.doubleSided()) {
                    meshFace(emitter, sprite, normal.scale(-1), face.projection(), face.d(), face.c(), face.b(), face.a());
                }
            }
            return builder.immutableCopy();
        }

        private void meshFace(QuadEmitter emitter, TextureAtlasSprite sprite, TopiaryMesh.Vec normal, int projection,
                              TopiaryMesh.Vertex a, TopiaryMesh.Vertex b, TopiaryMesh.Vertex c, TopiaryMesh.Vertex d) {
            TopiaryModels.face(emitter, a, b, c, d, sprite, normal, 0, 0, 0, 1)
                .ambientOcclusion(net.fabricmc.fabric.api.util.TriState.DEFAULT);
            for (int i = 0; i < 4; i++) {
                emitter.color(i, 0xff000000 | foliage.rgb(emitter.color(i) & 255));
            }
            if (useSheet && projection >= 0) {
                emitter.tag(projection + 1).uv(0, a.u(), a.v()).uv(1, b.u(), b.v())
                    .uv(2, c.u(), c.v()).uv(3, d.u(), d.v());
            }
            emitter.emit();
        }

        private static QuadTransform[] phases(TextureAtlasSprite sprite) {
            int cycle = BoxEdgingMesh.REPEAT;
            QuadTransform[] phases = new QuadTransform[cycle * cycle * cycle];
            float[] uEdges = edges(sprite.getU0(), sprite.getU1());
            float[] vEdges = edges(sprite.getV0(), sprite.getV1());
            for (int z = 0; z < cycle; z++) {
                for (int y = 0; y < cycle; y++) {
                    for (int x = 0; x < cycle; x++) {
                        int[] u = new int[BoxEdgingMesh.PROJECTIONS];
                        int[] v = new int[u.length];
                        for (int i = 0; i < u.length; i++) {
                            u[i] = BoxEdgingMesh.tileU(i, x, y, z);
                            v[i] = BoxEdgingMesh.tileV(i, x, y, z);
                        }
                        phases[(z * cycle + y) * cycle + x] = quad -> {
                            int type = quad.tag() - 1;
                            if (type >= 0) {
                                for (int i = 0; i < 4; i++) {
                                    quad.uv(i, Mth.lerp(quad.u(i), uEdges[u[type]], uEdges[u[type] + 1]),
                                        Mth.lerp(quad.v(i), vEdges[v[type]], vEdges[v[type] + 1]));
                                }
                                quad.tag(0);
                            }
                            return true;
                        };
                    }
                }
            }
            return phases;
        }

        private static float[] edges(float low, float high) {
            float[] values = new float[BoxEdgingMesh.REPEAT + 1];
            for (int i = 1; i < values.length - 1; i++) {
                values[i] = Mth.lerp((float) i / BoxEdgingMesh.REPEAT, low, high);
            }
            values[0] = Math.nextUp(low);
            values[values.length - 1] = Math.nextDown(high);
            return values;
        }

        Mesh inventory() {
            var builder = renderer.mutableMesh();
            var emitter = builder.emitter();
            for (var face : BoxEdgingMesh.build(0, false, style.species == TopiaryMesh.Species.YEW, 0, -1, -1, 0, 8, 0, 0, 0, style.species)) {
                var sprite = face.sprig() ? sprigs : leaves;
                meshFace(emitter, sprite, face.normal(), -1, face.a(), face.b(), face.c(), face.d());
                if (face.doubleSided()) {
                    meshFace(emitter, sprite, face.normal().scale(-1), -1, face.d(), face.c(), face.b(), face.a());
                }
            }
            return builder.immutableCopy();
        }
    }

    record Style(Block block, TopiaryMesh.Species species, Material leaves, Material sprigs,
                 Material repeat) {
    }

    private record PartKey(int profile, boolean tall, int layers, int roundedBase, int roundedTop, HedgeSlope bend) {
    }

    private record Parts(Mesh body, Mesh roof, Mesh bottom, Mesh upperWalls, Mesh lowerWalls, List<PortMeshes> ports) {
    }

    private record PortMeshes(Mesh raised, Mesh full, Mesh upper, Mesh lower) {
    }

    private record AccentMeshes(Mesh walls, Mesh roof) {
    }

    private record AccentKey(int profile, boolean tall, int layers, int roundedBase, int roundedTop, int links,
                             BoxEdgingMesh.Profile covering, int phase, HedgeSlope bend) {
    }

    private record Contact(BoxEdgingMesh.Profile owned, BoxEdgingMesh.Profile neighbor, boolean top, int layers, HedgeSlope bend) {
    }
}
