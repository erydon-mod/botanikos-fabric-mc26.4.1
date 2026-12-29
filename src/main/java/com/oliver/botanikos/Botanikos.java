package com.oliver.botanikos;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;

public final class Botanikos implements ModInitializer {
    static final Identifier MOWED_LAWN_ID = Identifier.fromNamespaceAndPath("botanikos", "mowed_lawn");
    static final Identifier MOWED_LAWN_LAYER_ID = Identifier.fromNamespaceAndPath("botanikos", "mowed_lawn_layer");
    static final Identifier BOX_EDGING_ID = Identifier.fromNamespaceAndPath("botanikos", "box_edging");
    static final Identifier YEW_HEDGE_ID = Identifier.fromNamespaceAndPath("botanikos", "yew_hedge");
    static final Identifier WISTERIA_ID = Identifier.fromNamespaceAndPath("botanikos", "wisteria_lilac");
    static final Identifier WHITE_WISTERIA_ID = Identifier.fromNamespaceAndPath("botanikos", "wisteria_white");
    static final Block MOWED_LAWN = new MowedLawnBlock(lawnSettings(MOWED_LAWN_ID));
    static final Block MOWED_LAWN_LAYER = new MowedLawnLayerBlock(lawnSettings(MOWED_LAWN_LAYER_ID).noOcclusion());
    static final Block BOX_EDGING = hedge(BOX_EDGING_ID, MapColor.COLOR_GREEN);
    static final Block YEW_HEDGE = hedge(YEW_HEDGE_ID, MapColor.PLANT);
    static final Block WISTERIA = wisteria(WISTERIA_ID);
    static final Block WHITE_WISTERIA = wisteria(WHITE_WISTERIA_ID);
    private static final EnumMap<OrnamentalGrass, OrnamentalGrassBlock> GRASSES = new EnumMap<>(OrnamentalGrass.class);

    public static OrnamentalGrassBlock grass(OrnamentalGrass species) {
        return GRASSES.get(species);
    }

    public static boolean isLegacyTopiary(Block block) {
        return TopiaryBlock.isLegacyState(block.defaultBlockState());
    }

    public static boolean isHedge(Block block) {
        return block instanceof BoxEdgingBlock;
    }

    @Override
    public void onInitialize() {
        LegacyTopiary.register();
        List<Item> gardenItems = new ArrayList<>(List.of(
            registerBlockItem(MOWED_LAWN_ID, MOWED_LAWN),
            registerBlockItem(MOWED_LAWN_LAYER_ID, MOWED_LAWN_LAYER),
            registerPlantedItem(BOX_EDGING_ID, BOX_EDGING),
            registerPlantedItem(YEW_HEDGE_ID, YEW_HEDGE),
            registerTopiary(TopiaryForm.BALL, "buxus", MapColor.COLOR_GREEN),
            registerTopiary(TopiaryForm.BALL, "yew", MapColor.PLANT),
            registerTopiary(TopiaryForm.BEEHIVE, "buxus", MapColor.COLOR_GREEN),
            registerTopiary(TopiaryForm.BEEHIVE, "yew", MapColor.PLANT),
            registerTopiary(TopiaryForm.CONE, "buxus", MapColor.COLOR_GREEN),
            registerTopiary(TopiaryForm.CONE, "yew", MapColor.PLANT),
            registerPlantedItem(WISTERIA_ID, WISTERIA),
            registerPlantedItem(WHITE_WISTERIA_ID, WHITE_WISTERIA)));
        for (OrnamentalGrass species : OrnamentalGrass.values()) {
            Identifier id = Identifier.fromNamespaceAndPath("botanikos", species.path());
            var block = new OrnamentalGrassBlock(settings(id).mapColor(MapColor.GRASS)
                .strength(0.2f).noOcclusion().noCollision().sound(BlockSoundSets.GRASS)
                .pushReaction(PushReaction.IMMOVEABLE), species);
            GRASSES.put(species, block);
            gardenItems.add(registerPlantedItem(id, block));
        }

        Item emblem = Registry.register(BuiltInRegistries.ITEM, Identifier.fromNamespaceAndPath("botanikos", "emblem"),
            new Item(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("botanikos", "emblem")))));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath("botanikos", "botanikos"),
            FabricCreativeModeTab.builder()
                .icon(() -> new ItemStack(emblem))
                .title(Component.translatable("itemGroup.botanikos"))
                .displayItems((context, entries) -> gardenItems.forEach(entries::accept))
                .build());
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(entries -> gardenItems.forEach(entries::accept));
    }

    private static BlockBehaviour.Properties settings(Identifier id) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id));
    }

    private static Item.Properties itemSettings(Identifier id) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix();
    }

    private static BlockBehaviour.Properties lawnSettings(Identifier id) {
        return settings(id)
            .mapColor(MapColor.GRASS)
            .strength(0.6f)
            .sound(BlockSoundSets.GRASS);
    }

    private static Item registerBlockItem(Identifier id, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        return Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, itemSettings(id)));
    }

    private static Block hedge(Identifier id, MapColor color) {
        return new BoxEdgingBlock(settings(id).mapColor(color).strength(0.35f)
            .noCollision().noOcclusion().sound(BlockSoundSets.AZALEA_LEAVES), "tooltip.botanikos." + id.getPath());
    }

    private static Block wisteria(Identifier id) {
        return new WisteriaBlock(settings(id).mapColor(MapColor.PLANT)
            .strength(0.35f).noOcclusion().noCollision().dynamicShape().sound(BlockSoundSets.AZALEA_LEAVES));
    }

    private static Item registerPlantedItem(Identifier id, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        return Registry.register(BuiltInRegistries.ITEM, id, new PlantingSurface.PlantedItem(block, itemSettings(id)));
    }

    private static BlockBehaviour.Properties topiarySettings(String name, MapColor mapColor) {
        return settings(Identifier.fromNamespaceAndPath("botanikos", name)).mapColor(mapColor).strength(0.35f)
            .noOcclusion().noCollision().sound(BlockSoundSets.AZALEA_LEAVES).pushReaction(PushReaction.IMMOVEABLE);
    }

    private static Item registerTopiary(TopiaryForm form, String species, MapColor color) {
        String name = form.blockPath(species);
        TopiaryBlock block = new TopiaryBlock(topiarySettings(name, color), form);
        Identifier id = Identifier.fromNamespaceAndPath("botanikos", name);
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        Item item = Registry.register(BuiltInRegistries.ITEM, id, new TopiaryBlockItem(block, itemSettings(id)));
        if (form == TopiaryForm.BALL) {
            registerLegacyTopiary(name + "_medium", new TopiaryBlock.Medium(topiarySettings(name + "_medium", color), block));
            registerLegacyTopiary(name + "_large", new TopiaryBlock.Large(topiarySettings(name + "_large", color), block));
        }
        return item;
    }

    private static void registerLegacyTopiary(String name, TopiaryBlock block) {
        Identifier id = Identifier.fromNamespaceAndPath("botanikos", name);
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        Registry.register(BuiltInRegistries.ITEM, id, new TopiaryBlockItem.LegacyItem(block, itemSettings(id)));
    }
}
