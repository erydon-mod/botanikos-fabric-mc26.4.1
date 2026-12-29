package com.oliver.botanikos;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.Identifier;

/** Exercise the actual Indigo bake using separate atlas regions for every grass sheet. */
final class GrassRenderingTest {
    static void verify(OrnamentalGrassMesh data, OrnamentalGrass grass) {
        var id = Identifier.fromNamespaceAndPath("botanikos", "grass_test");
        try (var contents = new SpriteContents(id, new FrameSize(64, 64),
                new NativeImage(64, 64, false))) {
            TextureAtlasSprite[] pages = new TextureAtlasSprite[OrnamentalGrassMesh.PAGE_COUNT];
            for (int i = 0; i < pages.length; i++) {
                pages[i] = new TextureAtlasSprite(id, contents, (pages.length + 2) * 64, 256, (i + 1) * 64, 64, 0) {};
            }
            var atlas = new OrnamentalGrassModels.Atlas(data, pages);
            for (int size = 1; size <= 3; size++) {
                for (int variant = 0; variant < OrnamentalGrass.VARIANTS; variant++) {
                    var faces = data.faces(size, variant);
                    var mesh = atlas.mesh(size, variant);
                    check(mesh == atlas.mesh(size, variant), "Grass mesh was rebuilt");
                    int[] count = {0};
                    mesh.forEach(quad -> {
                        int index = count[0]++;
                        var face = faces.get(index / 2);
                        TextureAtlasSprite page = pages[face.page()];
                        check(quad.cullFace() == null && quad.chunkLayer() == net.minecraft.client.renderer.chunk.ChunkSectionLayer.CUTOUT,
                            "Grass cards need uncullable cutout quads");
                        for (int i = 0; i < 4; i++) {
                            int corner = index % 2 == 0 ? i : 3 - i;
                            check(quad.x(i) == face.x(corner) && quad.y(i) == face.y(corner) && quad.z(i) == face.z(corner),
                                "Grass card moved or reversed incorrectly");
                            float u = page.getU((corner == 0 || corner == 3 ? face.u0() : face.u1()) / 16f);
                            float v = page.getV((corner < 2 ? face.v1() : face.v0()) / 16f);
                            check(Math.abs(quad.u(i) - u) < 1e-6f && Math.abs(quad.v(i) - v) < 1e-6f,
                                "Wrong grass sprite, crop or orientation");
                        }
                    });
                    check(count[0] == faces.size() * 2, "Missing back faces");
                }

                var state = Botanikos.grass(grass).defaultBlockState().setValue(OrnamentalGrassBlock.SIZE, size);
                var layer = state.setValue(OrnamentalGrassBlock.LAYERS, 1);
                check(OrnamentalGrassBlock.verticalOffset(layer) == -7f / 8, "Grass detached from its layer");
            }
        }
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
