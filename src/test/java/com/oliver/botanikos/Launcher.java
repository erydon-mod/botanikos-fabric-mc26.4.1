package com.oliver.botanikos;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.knot.Knot;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;

/** Run the selected test with the same class loading setup as Fabric Loader's JUnit adapter. */
public final class Launcher {
    public static void main(String[] args) throws ReflectiveOperationException {
        System.setProperty("fabric.development", "true");
        System.setProperty("fabric.unitTest", "true");
        ClassLoader loader = new Knot(EnvType.CLIENT).init(new String[0]);
        loader.loadClass(Launcher.class.getName()).getMethod("run", String[].class).invoke(null, (Object) args);
    }

    // Both the bootstrap and the test must see Loader's transformed Minecraft classes.
    public static void run(String[] tests) throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        new Botanikos().onInitialize();
        // Standalone Knot tests have no resource reload to finalize registry tags.
        net.minecraft.core.registries.BuiltInRegistries.BLOCK.freeze();
        net.fabricmc.fabric.api.client.renderer.v1.Renderer.register(
            net.fabricmc.fabric.impl.client.indigo.renderer.IndigoRenderer.INSTANCE);
        for (String testClass : tests) {
            Class.forName(Launcher.class.getPackageName() + "." + testClass)
                .getMethod("main", String[].class).invoke(null, (Object) new String[0]);
        }
    }
}
