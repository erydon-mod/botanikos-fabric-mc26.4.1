package com.oliver.botanikos;

import com.google.common.base.Suppliers;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.resources.model.ModelBaker;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.minecraft.core.BlockPos;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

final class TopiaryModels {
    private static final String NAMESPACE = "botanikos";
    private static final Map<String, Variant> VARIANTS = variants();
    private static final Material STEM = sprite("topiary_stem");

    private TopiaryModels() {
    }

    static void register() {
        ModelLoadingPlugin.register(context -> {
            if (!com.oliver.botanikos.client.RendererNotice.available()) return;
            Map<MeshKey, List<List<TopiaryMesh.Face>>> meshes = new ConcurrentHashMap<>();
            context.modifyBlockModelAfterBake().register((original, bake) -> {
                BlockState state = bake.state();
                if (!(state.getBlock() instanceof TopiaryBlock block)) return original;
                var variant = VARIANTS.get(BuiltInRegistries.BLOCK.getKey(block).getPath());
                boolean canonical = variant.legacySize == 0;
                int size = canonical ? state.getValue(TopiaryBlock.SIZE) : variant.legacySize;
                int layers = canonical ? state.getValue(TopiaryBlock.LAYERS) : 8;
                int part = canonical ? -1 : block.part(state);
                var mesh = plant(bake.baker(), meshes, variant, size, layers, part, false);
                return new GardenModel() {
                    { wrapped = original; }

                    @Override
                    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter world, BlockPos pos, BlockState state,
                                          RandomSource random, java.util.function.Predicate<Direction> culled) {
                        mesh.get().outputTo(emitter);
                    }
                };
            });
            context.modifyItemModelAfterBake().register((original, bake) -> {
                if (!NAMESPACE.equals(bake.itemId().getNamespace())) return original;
                var variant = VARIANTS.get(bake.itemId().getPath());
                if (variant == null) return original;
                var baker = bake.bakingContext().blockModelBaker();
                return GardenModel.item(baker, bake.itemId(),
                    plant(baker, meshes, variant, Math.max(1, variant.legacySize), 8, -1, true));
            });
        });
    }

    private static Supplier<Mesh> plant(ModelBaker baker, Map<MeshKey, List<List<TopiaryMesh.Face>>> meshes,
                                         Variant variant, int size, int layers, int part, boolean inventory) {
        var leaves = GardenModel.sprite(baker, variant.leaves);
        var sprigs = GardenModel.sprite(baker, variant.sprigs);
        var stem = GardenModel.sprite(baker, STEM);
        return Suppliers.memoize(() -> {
            var mesh = meshes.computeIfAbsent(new MeshKey(size, variant.species, variant.form),
                key -> TopiaryMesh.build(key.size, key.species, key.form));
            return assemble(mesh, size, layers, part, variant.legacySize == 0, inventory, leaves, sprigs, stem);
        });
    }

    private static Mesh assemble(List<List<TopiaryMesh.Face>> mesh, int size, int layers, int part,
                                             boolean canonical, boolean inventory, TextureAtlasSprite leaves, TextureAtlasSprite sprigs, TextureAtlasSprite stem) {
        var builder = Renderer.get().mutableMesh();
        var quads = builder.emitter();
        int partCount = mesh.size();
        if (!canonical && !inventory && part < partCount) {
            bakeFaces(quads, mesh.get(part), leaves, sprigs, stem, 0, 0, 0, 1.0f, false);
            return builder.immutableCopy();
        }
        int corner = part - partCount;
        float x = 0;
        float y = 0;
        float z = 0;
        float scale = 1;
        if (inventory) {
            scale = 1.0f / size;
        } else if (canonical) {
            x = TopiaryDimensions.anchorHorizontalOffset(size);
            y = TopiaryDimensions.anchorVerticalOffset(layers);
            z = x;
        } else {
            x = size == 3 ? -1 : -(corner % 2);
            z = size == 3 ? -1 : -(corner / 2);
        }
        for (int cell = 0; cell < partCount; cell++) {
            bakeFaces(quads, mesh.get(cell), leaves, sprigs, stem, cell % size + x,
                cell / (size * size) + y, cell / size % size + z, scale, inventory);
        }
        return builder.immutableCopy();
    }

    private static Map<String, Variant> variants() {
        Map<String, Variant> variants = new HashMap<>();
        for (TopiaryMesh.Species species : TopiaryMesh.Species.values()) {
            String name = species.name().toLowerCase(Locale.ROOT);
            Material leaves = sprite("topiary_" + name);
            Material sprigs = sprite("topiary_" + name + "_sprig");
            for (TopiaryForm form : TopiaryForm.values()) {
                String base = form.blockPath(name);
                variants.put(base, new Variant(0, species, form, leaves, sprigs));
                if (form == TopiaryForm.BALL) {
                    variants.put(base + "_medium", new Variant(2, species, form, leaves, sprigs));
                    variants.put(base + "_large", new Variant(3, species, form, leaves, sprigs));
                }
            }
        }
        return Map.copyOf(variants);
    }

    private static Material sprite(String path) {
        return new Material(Identifier.fromNamespaceAndPath(NAMESPACE, "block/" + path));
    }

    private static void bakeFaces(QuadEmitter quads, List<TopiaryMesh.Face> faces, TextureAtlasSprite leaves, TextureAtlasSprite sprigs, TextureAtlasSprite stem,
                                  float offsetX, float offsetY, float offsetZ, float scale, boolean inventory) {
        for (TopiaryMesh.Face face : faces) {
            TopiaryMesh.Vec normal = face.normal();
            TextureAtlasSprite sprite = face.stem() ? stem : face.sprig() ? sprigs : leaves;
            face(quads, face.a(), face.b(), face.c(), face.d(), sprite, normal, offsetX, offsetY, offsetZ, scale).emit();
            if (face.doubleSided()) {
                face(quads, face.d(), face.c(), face.b(), face.a(), sprite, normal.scale(-1), offsetX, offsetY, offsetZ, scale).emit();
            }
        }
    }

    // Emit directly into the renderer’s mesh, preserving each vertex's colour and normal.
    static QuadEmitter face(QuadEmitter emitter, TopiaryMesh.Vertex a, TopiaryMesh.Vertex b, TopiaryMesh.Vertex c,
                            TopiaryMesh.Vertex d, TextureAtlasSprite sprite, TopiaryMesh.Vec normal,
                            float x, float y, float z, float scale) {
        vertex(emitter, 0, a, sprite, normal, x, y, z, scale);
        vertex(emitter, 1, b, sprite, normal, x, y, z, scale);
        vertex(emitter, 2, c, sprite, normal, x, y, z, scale);
        vertex(emitter, 3, d, sprite, normal, x, y, z, scale);
        return GardenModel.foliage(emitter, sprite);
    }

    private static void vertex(QuadEmitter emitter, int index, TopiaryMesh.Vertex vertex, TextureAtlasSprite sprite,
                               TopiaryMesh.Vec normal, float x, float y, float z, float scale) {
        var position = vertex.position();
        int shade = Math.round(vertex.tone() * 255);
        emitter.pos(index, (x + position.x()) * scale, (y + position.y()) * scale, (z + position.z()) * scale)
            .color(index, 0xFF000000 | shade * 0x00010101)
            .normal(index, normal.x(), normal.y(), normal.z())
            .uv(index, atlasUv(vertex.u(), sprite.getU0(), sprite.getU1()), atlasUv(vertex.v(), sprite.getV0(), sprite.getV1()));
    }

    private static float atlasUv(float fraction, float low, float high) {
        return Math.clamp(Mth.lerp(fraction, low, high), Math.nextUp(low), Math.nextDown(high));
    }

    private record Variant(int legacySize, TopiaryMesh.Species species, TopiaryForm form, Material leaves, Material sprigs) {
    }

    private record MeshKey(int size, TopiaryMesh.Species species, TopiaryForm form) {
    }

}
