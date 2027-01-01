package com.oliver.botanikos.mixin;

import com.oliver.botanikos.options.OptionPolicy;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.DebugStickState;
import net.minecraft.world.item.DebugStickItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep automatic hedge connections and legacy topiary parts out of the selectable properties. */
@Mixin(DebugStickItem.class)
abstract class GardenDebugStickMixin {
    @Inject(method = "handleInteraction", at = @At("HEAD"), cancellable = true)
    private void botanikos$edit(ServerPlayer server, BlockState state, LevelAccessor world, BlockPos pos,
                                boolean update, ItemStack stack, CallbackInfoReturnable<Boolean> result) {
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!"botanikos".equals(id.getNamespace())) return;
        result.setReturnValue(false);
        if (!server.canUseGameMasterBlocks()
                || server.level() != world || !server.mayInteract(server.level(), pos)
                || !server.level().mayInteract(server, pos)) return;
        var list = OptionPolicy.controls(world, pos, state);
        if (list.isEmpty()) {
            server.sendOverlayMessage(Component.translatable("item.minecraft.debug_stick.empty", id.toString()));
            return;
        }
        var holder = state.getBlock().builtInRegistryHolder();
        var saved = stack.getOrDefault(DataComponents.DEBUG_STICK_STATE,
                DebugStickState.EMPTY).properties().get(holder);
        int step = server.isSecondaryUseActive() ? -1 : 1;
        int index = -1;
        for (int i = 0; i < list.size(); ++i) if (list.get(i) == saved) index = i;
        if (index < 0) index = 0;
        else if (!update) index = Math.floorMod(index + step, list.size());
        Property<?> property = list.get(index);
        stack.update(DataComponents.DEBUG_STICK_STATE, DebugStickState.EMPTY,
                selection -> selection.withProperty(holder, property));
        BlockState shown = state;
        if (update) {
            var choices = OptionPolicy.choices(world, pos, state, property);
            if (choices.isEmpty()) return;
            shown = choices.get(Math.floorMod(choices.indexOf(state) + step, choices.size()));
            if (!OptionPolicy.apply(server, pos, state, shown)) return;
        }
        String action = update ? "item.minecraft.debug_stick.update" : "item.minecraft.debug_stick.select";
        server.sendOverlayMessage(Component.translatable(action, property.getName(), shown.getValue(property).toString()));
        result.setReturnValue(true);
    }
}
