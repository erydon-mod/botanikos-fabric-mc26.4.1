package com.oliver.botanikos;

import com.oliver.botanikos.TopiaryMesh.Vec;
import com.oliver.botanikos.TopiaryMesh.Vertex;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The grass cards share an atlas and one mesh per size and appearance across all planting heights. */
final class OrnamentalGrassModels extends GardenModel {
    private static final Logger LOGGER = LoggerFactory.getLogger("Botanikos");
    private final OrnamentalGrass grass;
    private final Atlas atlas;

    static void register() {
        PreparableModelLoadingPlugin.register(
            (resources, executor) -> CompletableFuture.supplyAsync(() -> load(resources.resourceManager()), executor),
            (plants, context) -> {
                if (!com.oliver.botanikos.client.RendererNotice.available()) return;
                Map<OrnamentalGrass, Atlas> atlases = new ConcurrentHashMap<>();
                context.modifyBlockModelAfterBake().register((model, bake) -> {
                    Identifier id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(bake.state().getBlock());
                    if (model == null || id == null
                        || !id.getNamespace().equals("botanikos")) {
                        return model;
                    }
                    Plant plant = plants.get(id.getPath());
                    if (plant == null) {
                        return model;
                    }
                    Atlas atlas = atlases.computeIfAbsent(plant.grass, grass -> {
                        TextureAtlasSprite[] pages = new TextureAtlasSprite[OrnamentalGrassMesh.PAGE_COUNT];
                        for (int i = 0; i < pages.length; i++) {
                            Identifier page = Identifier.fromNamespaceAndPath("botanikos", OrnamentalGrassMesh.pagePath(i));
                            pages[i] = GardenModel.sprite(bake.baker(), new Material(page));
                        }
                        return new Atlas(plant.data, pages);
                    });
                    return new OrnamentalGrassModels(model, plant.grass, atlas);
                });
            });
    }

    private record Plant(OrnamentalGrass grass, OrnamentalGrassMesh data) {}

    private static Map<String, Plant> load(ResourceManager resources) {
        Map<String, Plant> plants = new HashMap<>();
        for (var grass : OrnamentalGrass.values()) {
            Identifier id = Identifier.fromNamespaceAndPath("botanikos", "grass/" + grass.path() + ".bin");
            try (var stream = resources.open(id)) {
                plants.put(grass.path(), new Plant(grass, OrnamentalGrassMesh.read(stream)));
            } catch (IOException e) {
                LOGGER.warn("Using the cross model because {} could not be read", id, e);
            }
        }
        return plants;
    }

    private OrnamentalGrassModels(BlockStateModel model, OrnamentalGrass grass, Atlas atlas) {
        wrapped = model;
        this.grass = grass;
        this.atlas = atlas;
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter world, BlockPos pos, BlockState state,
                          RandomSource random, java.util.function.Predicate<Direction> culled) {
        int variant = grass.variant(pos.getX(), pos.getY(), pos.getZ());
        Mesh mesh = atlas.mesh(state.getValue(OrnamentalGrassBlock.SIZE), variant);
        float dy = OrnamentalGrassBlock.verticalOffset(state);
        if (dy == 0) {
            mesh.outputTo(emitter);
            return;
        }
        emitter.pushTransform(quad -> {
            for (int i = 0; i < 4; i++) {
                quad.pos(i, quad.x(i), quad.y(i) + dy, quad.z(i));
            }
            return true;
        });
        try {
            mesh.outputTo(emitter);
        } finally {
            emitter.popTransform();
        }
    }

    static final class Atlas {
        private final Renderer renderer = Renderer.get();
        private final OrnamentalGrassMesh data;
        private final TextureAtlasSprite[] pages;
        private final Map<Integer, Mesh> meshes = new ConcurrentHashMap<>();

        Atlas(OrnamentalGrassMesh data, TextureAtlasSprite[] pages) {
            this.data = data;
            this.pages = pages;
        }

        Mesh mesh(int size, int variant) {
            int key = (size - 1) * OrnamentalGrass.VARIANTS + variant;
            Mesh existing = meshes.get(key);
            return existing != null ? existing : meshes.computeIfAbsent(key, unused -> {
                MutableMesh builder = renderer.mutableMesh();
                QuadEmitter emitter = builder.emitter();
                emit(size, variant, emitter);
                return builder.immutableCopy();
            });
        }

        private void emit(int size, int variant, QuadEmitter emitter) {
            for (var face : data.faces(size, variant)) {
                TextureAtlasSprite sprite = pages[face.page()];
                Vertex a = vertex(face, 0, face.u0(), face.v1());
                Vertex b = vertex(face, 1, face.u1(), face.v1());
                Vertex c = vertex(face, 2, face.u1(), face.v0());
                Vertex d = vertex(face, 3, face.u0(), face.v0());
                Vec normal = c.position().minus(a.position()).cross(d.position().minus(b.position())).normalized();
                TopiaryModels.face(emitter, a, b, c, d, sprite, normal, 0, 0, 0, 1).emit();
                TopiaryModels.face(emitter, d, c, b, a, sprite, normal.scale(-1), 0, 0, 0, 1).emit();
            }
        }

        private static Vertex vertex(OrnamentalGrassMesh.Face face, int corner, float u, float v) {
            return new Vertex(new Vec(face.x(corner), face.y(corner), face.z(corner)), u / 16, v / 16, 1);
        }
    }
}
