package com.oliver.botanikos;

import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.core.Direction;

public final class BotanikosClient implements ClientModInitializer {
    private static final Material LAWN_TOP = new Material(
        Identifier.fromNamespaceAndPath("botanikos", "block/mowed_lawn_top"));
    private static final Material LAWN_FRONDS = new Material(
        Identifier.fromNamespaceAndPath("botanikos", "block/mowed_lawn_fronds"));

    @Override
    public void onInitializeClient() {
        TopiaryModels.register();
        BoxEdgingModels.register();
        WisteriaModels.register();
        OrnamentalGrassModels.register();
        net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register((stack, source, flags, lines) -> {
            if (stack.getItem() instanceof net.minecraft.world.item.BlockItem item && item.getBlock() instanceof GardenTips tips) {
                tips.addGardenTips(lines);
            } else if (TopiaryBlockItem.heldPlant(stack.getItem()) != null) {
                TopiaryBlockItem.heldPlant(stack.getItem()).canonicalBlock().addGardenTips(lines);
            }
        });
        var grass = net.minecraft.client.color.block.BlockTintSources.grass();
        net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry.register(java.util.List.of(grass, grass, grass),
            Botanikos.MOWED_LAWN, Botanikos.MOWED_LAWN_LAYER);

        ModelLoadingPlugin.register(context -> {
            if (!com.oliver.botanikos.client.RendererNotice.available()) return;
            var frondAtlasMeshes = new ConcurrentHashMap<Direction, Mesh[]>();
            context.modifyBlockModelAfterBake().register((model, bake) -> {
                var state = bake.state();
                if (!(state.getBlock() instanceof MowedLawnBlock)) return model;
                Direction facing = state.getValue(MowedLawnBlock.FACING);
                float height = state.is(Botanikos.MOWED_LAWN_LAYER)
                    ? state.getValue(MowedLawnLayerBlock.LAYERS) / 8.0f : 1.0f;
                var sprite = GardenModel.sprite(bake.baker(), LAWN_FRONDS);
                Mesh[] meshes = sprite.contents().name().equals(LAWN_FRONDS.sprite())
                    ? frondAtlasMeshes.computeIfAbsent(facing, key -> LawnFronds.bake(Renderer.get(), sprite, key)) : null;
                return new LawnSurfaceModel(model, facing, GardenModel.sprite(bake.baker(), LAWN_TOP), meshes, height);
            });
        });
    }
}
