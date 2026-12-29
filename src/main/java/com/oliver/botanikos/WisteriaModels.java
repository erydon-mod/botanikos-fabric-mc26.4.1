package com.oliver.botanikos;

import com.google.common.cache.CacheBuilder;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;

final class WisteriaModels extends GardenModel {
    private final Atlas atlas;
    private final boolean white;
    static void register() {
        ModelLoadingPlugin.register(context -> {
            if (!com.oliver.botanikos.client.RendererNotice.available()) return;
            Map<TextureAtlasSprite, Atlas> atlases = new ConcurrentHashMap<>();
            context.modifyBlockModelAfterBake().register((model, bake) -> {
                if (!(bake.state().getBlock() instanceof WisteriaBlock)) return model;
                return new WisteriaModels(model, atlas(bake.baker(), atlases), bake.state().is(Botanikos.WHITE_WISTERIA));
            });
            context.modifyItemModelAfterBake().register((model, bake) -> {
                boolean white = bake.itemId().equals(Botanikos.WHITE_WISTERIA_ID);
                if (!white && !bake.itemId().equals(Botanikos.WISTERIA_ID)) return model;
                var atlas = atlas(bake.bakingContext().blockModelBaker(), atlases);
                return GardenModel.item(bake.bakingContext().blockModelBaker(), bake.itemId(),
                    com.google.common.base.Suppliers.memoize(() -> atlas.inventory(white)));
            });
        });
    }

    private static Atlas atlas(net.minecraft.client.resources.model.ModelBaker baker, Map<TextureAtlasSprite, Atlas> atlases) {
        var leaves = sprite(baker, WisteriaMesh.LEAVES);
        return atlases.computeIfAbsent(leaves, leaf -> new Atlas(Map.of(
            WisteriaMesh.LEAVES, leaf, WisteriaMesh.BARK, sprite(baker, WisteriaMesh.BARK),
            WisteriaMesh.SPRAY, sprite(baker, WisteriaMesh.SPRAY),
            WisteriaMesh.WHITE_FLOWERS, sprite(baker, WisteriaMesh.WHITE_FLOWERS),
            WisteriaMesh.FLOWERS, sprite(baker, WisteriaMesh.FLOWERS))));
    }

    private static TextureAtlasSprite sprite(net.minecraft.client.resources.model.ModelBaker baker, String name) {
        return GardenModel.sprite(baker, new Material(Identifier.fromNamespaceAndPath("botanikos", "block/" + name)));
    }

    private WisteriaModels(BlockStateModel model, Atlas atlas, boolean white) {
        this.wrapped = model;
        this.atlas = atlas;
        this.white = white;
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter world, BlockPos pos, BlockState state,
                          RandomSource random, java.util.function.Predicate<Direction> culled) {
        WisteriaBlock.Layout layout = WisteriaBlock.survey(state, world, pos);
        int variant = WisteriaMesh.variant(pos.getX(), pos.getY(), pos.getZ());
        atlas.mesh(layout, variant, white).outputTo(emitter);
    }

    private record Key(WisteriaBlock.Layout layout, int variant, boolean white) {}

    // One bounded cache per atlas reload. Keys contain no world, position or block state references.
    static final class Atlas {
        private final Renderer renderer = Renderer.get();
        private final Map<String, TextureAtlasSprite> sprites;
        private final ConcurrentMap<Key, Mesh> meshes =
            CacheBuilder.newBuilder().maximumSize(384).<Key, Mesh>build().asMap();

        Atlas(Map<String, TextureAtlasSprite> sprites) {
            this.sprites = sprites;
        }

        Mesh mesh(WisteriaBlock.Layout layout, int variant, boolean white) {
            Key key = new Key(layout, variant, white && layout.canopy());
            Mesh existing = meshes.get(key);
            return existing != null ? existing : meshes.computeIfAbsent(key, this::bake);
        }

        private Mesh bake(Key key) {
            MutableMesh builder = renderer.mutableMesh();
            QuadEmitter emitter = builder.emitter();
            emit(key.layout, key.variant, false, key.white, emitter);
            return builder.immutableCopy();
        }

        private Mesh inventory(boolean white) {
            var builder = renderer.mutableMesh();
            emit(new WisteriaBlock.Layout(0, WisteriaMesh.DOWN, true), 7, true, white, builder.emitter());
            return builder.immutableCopy();
        }

        private void emit(WisteriaBlock.Layout layout, int variant, boolean item, boolean white, QuadEmitter emitter) {
            float shift = item ? .25f : 0, height = item ? .105f : 0, scale = item ? 2f / 3 : 1;
            for (var face : WisteriaMesh.build(layout.links(), layout.solid(), layout.canopy(), variant,
                    layout.bottomWall(), layout.topWall(), layout.layers(), layout.tiers())) {
                var normal = face.normal();
                TextureAtlasSprite sprite = sprites.get(white && WisteriaMesh.FLOWERS.equals(face.texture())
                    ? WisteriaMesh.WHITE_FLOWERS : face.texture());
                TopiaryModels.face(emitter, face.a(), face.b(), face.c(), face.d(), sprite, normal,
                    shift, height, shift, scale).emit();
                if (face.doubleSided()) {
                    TopiaryModels.face(emitter, face.d(), face.c(), face.b(), face.a(), sprite,
                        normal.scale(-1), shift, height, shift, scale).emit();
                }
            }
        }
    }
}
