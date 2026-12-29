package com.oliver.botanikos;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;

public final class OrnamentalGrassTest {
    public static void main(String[] args) throws Exception {
        check(OrnamentalGrass.WHITE_LAVENDER.path().equals("lavender_white"), "White Lavender ID");
        check(OrnamentalGrass.LILAC_LAVENDER.path().equals("lavender_lilac"), "Lilac Lavender ID");
        for (OrnamentalGrass grass : OrnamentalGrass.values()) {
            checkDimensions(grass);
            checkVariation(grass);
            checkModels(grass);
        }
        OrnamentalGrassMeshTest.verify();
    }

    private static void checkDimensions(OrnamentalGrass grass) {
        boolean lavender = grass == OrnamentalGrass.WHITE_LAVENDER || grass == OrnamentalGrass.LILAC_LAVENDER;
        check(grass.isLavender() == lavender, "Wrong plant family for " + grass);
        if (lavender) check(grass.width(2) == 2f, "Expected two-block spread for medium " + grass);
        for (int size = 1; size <= 3; size++) {
            int pixels = 32 + size * (lavender ? 32 : 64);
            check(grass.height(size) * 64 == pixels, "Wrong 64x height for " + grass);
            float ratio = grass.width(size) / grass.height(size);
            check(ratio > 0 && Math.abs(ratio - grass.width(2) / grass.height(2)) < 1e-6,
                "Width changed proportion for " + grass);
        }
    }

    private static void checkVariation(OrnamentalGrass grass) {
        // A reference row from Synapheia's staggered_random selection with three models per pool.
        int[] row = {4, 0, 4, 1, 4, 1, 3, 2, 3, 0, 5, 1, 5, 0, 5, 1};
        for (int i = 0; i < row.length; i++) {
            check(grass.variant(i - 8, 66, -17) == row[i], "Changed Synapheia pattern for " + grass);
        }
        for (int x = -32; x <= 32; x++) {
            for (int z = -32; z <= 32; z++) {
                int v = grass.variant(x, -1, z);
                check(v >= 0 && v < 6 && v == grass.variant(x, -1, z), "Unstable grass variant");
                check(v != grass.variant(x + 1, -1, z) && v != grass.variant(x, 0, z)
                    && v != grass.variant(x, -1, z + 1), "Adjacent grass variants repeated");
            }
        }
    }

    private static void checkModels(OrnamentalGrass grass) throws IOException {
        var block = Botanikos.grass(grass);
        Identifier id = Identifier.fromNamespaceAndPath("botanikos", grass.path());
        check(BuiltInRegistries.BLOCK.getValue(id) == block && BuiltInRegistries.ITEM.getValue(id) == block.asItem(), "Missing " + id);
        check(block.defaultBlockState().getValue(OrnamentalGrassBlock.SIZE) == 2, "Expected a medium " + id);
        var tooltip = new ArrayList<Component>();
        block.addGardenTips(tooltip);
        String resizeKey = grass.isLavender() ? "tooltip.botanikos.lavender.resize" : "tooltip.botanikos.grass.resize";
        check(tooltip.stream().anyMatch(line -> line.getContents() instanceof TranslatableContents text
            && resizeKey.equals(text.getKey())), "Wrong resize hint for " + id);
        String path = "/assets/botanikos/blockstates/" + grass.path() + ".json";
        try (var stream = OrnamentalGrassTest.class.getResourceAsStream(path)) {
            check(stream != null, "Missing " + path);
            var variants = com.google.gson.JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonObject("variants");
            check(variants.size() == 24, "Merged size or layer states for " + id);
            var weights = new java.util.HashSet<Integer>();
            for (var state : block.getStateDefinition().getPossibleStates()) {
                String key = "layers=" + state.getValue(OrnamentalGrassBlock.LAYERS)
                    + ",size=" + state.getValue(OrnamentalGrassBlock.SIZE);
                var model = variants.getAsJsonObject(key);
                check(model != null && model.get("model").getAsString().equals("botanikos:block/" + grass.path())
                    && weights.add(model.get("weight").getAsInt()), "Wrong or merged model for " + state);
            }
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
