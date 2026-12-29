package com.oliver.botanikos.mixin;

import com.oliver.botanikos.ComplementaryFoliageLighting;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
abstract class IrisFoliageUniformMixin {
    @Inject(method = "generalCommonUniforms", at = @At("TAIL"), require = 0)
    private static void botanikos$registerFoliageSprites(UniformHolder uniforms, FrameUpdateNotifier notifier, PackDirectives directives, CallbackInfo ci) {
        if (ComplementaryFoliageLighting.ENABLED) {
            var sprites = ComplementaryFoliageLighting.SPRITES;
            for (int index = 0; index < sprites.size(); index++) {
                var sprite = sprites.get(index);
                uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, ComplementaryFoliageLighting.uniformName(index),
                    () -> ComplementaryFoliageLighting.bounds(sprite));
            }
        }
    }
}
