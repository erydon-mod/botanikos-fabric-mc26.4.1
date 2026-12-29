package com.oliver.botanikos;

import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.Sheets;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.render.FabricLayerRenderState;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/** Dynamic gardens depend on neighbours, so the wrapped vanilla model is not a valid cache key. */
abstract class GardenModel extends WrapperBlockStateModel {
    @Override
    public Object createGeometryKey(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random) {
        return null;
    }

    // All garden cards use the block atlas and binary alpha. Avoid scanning the
    // covered texels for transparency for every quad during the initial bake.
    static QuadEmitter foliage(QuadEmitter emitter, TextureAtlasSprite sprite) {
        return emitter.atlas(QuadAtlas.BLOCK)
            .animated(sprite.contents().isAnimated())
            .chunkLayer(ChunkSectionLayer.CUTOUT)
            .itemRenderType(Sheets.cutoutBlockItemSheet())
            .itemGlintRenderType(Sheets.cutoutBlockItemGlintSheet())
            .itemGlintSpecialRenderType(Sheets.cutoutBlockItemGlintSpecialSheet())
            .ambientOcclusion(TriState.FALSE);
    }

    static TextureAtlasSprite sprite(ModelBaker baker, Material material) {
        return baker.materials().get(material, () -> material.sprite().toString()).sprite();
    }

    static ItemModel item(ModelBaker baker, Identifier id, Supplier<Mesh> mesh) {
        var model = baker.getModel(id.withPrefix("item/"));
        var properties = ModelRenderProperties.fromResolvedModel(baker, model, model.getTopTextureSlots());
        return (state, stack, resolver, display, level, owner, seed) -> {
            state.appendModelIdentityElement(mesh);
            var layer = state.newLayer();
            properties.applyToLayer(layer, display);
            var emitter = ((FabricLayerRenderState) layer).emitter();
            mesh.get().outputTo(emitter);
        };
    }
}
