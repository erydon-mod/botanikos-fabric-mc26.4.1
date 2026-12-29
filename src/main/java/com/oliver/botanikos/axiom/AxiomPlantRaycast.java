package com.oliver.botanikos.axiom;

import com.oliver.botanikos.TopiaryRaycast;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;

public final class AxiomPlantRaycast {
    private static final int MAX_DDA_STEPS = 3000;
    private static final ResultAccess ACCESS = resolveResultAccess();
    private static volatile boolean returnHookActive;

    private AxiomPlantRaycast() {
    }

    public static boolean enabled(boolean selections, boolean includePassable) {
        return !selections && includePassable && ACCESS != null;
    }

    public static boolean shouldDefer(boolean selections, boolean includePassable) {
        return returnHookActive && enabled(selections, includePassable);
    }

    public static void sawReturnHook() {
        // Never remove Axiom's original hit until the matching return callback has actually run.
        returnHookActive = true;
    }

    public static Object closest(Level world, Vector3d origin, Vector3d direction, Object original) {
        Vec3 start = new Vec3(origin.x, origin.y, origin.z);
        double stepsPerBlock = Math.abs(direction.x) + Math.abs(direction.y) + Math.abs(direction.z);
        if (!Double.isFinite(stepsPerBlock) || stepsPerBlock == 0.0 || !finite(start)) {
            return original;
        }
        BlockHitResult prior = null;
        if (original != null) {
            try {
                if ((boolean) ACCESS.selection.invoke(original)) {
                    return original;
                }
                prior = new BlockHitResult(
                    (Vec3) ACCESS.location.invoke(original), (Direction) ACCESS.direction.invoke(original),
                    (BlockPos) ACCESS.blockPos.invoke(original), false);
            } catch (Throwable unavailable) {
                return original;
            }
        }
        // Axiom limits voxel steps, rather than Euclidean reach. Reserve the endpoint cells for boundary ties.
        double reach = (MAX_DDA_STEPS - 3.0) / stepsPerBlock;
        Vec3 end = start.add(direction.x * reach, direction.y * reach, direction.z * reach);
        BlockHitResult closest = TopiaryRaycast.findCloser(world, start, end, prior);
        if (closest == null || closest == prior) {
            return original;
        }
        try {
            return ACCESS.constructor.invoke(closest.getBlockPos(), closest.getLocation(), closest.getDirection(), false);
        } catch (Throwable unavailable) {
            return original;
        }
    }

    private static boolean finite(Vec3 point) {
        return Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }

    private static ResultAccess resolveResultAccess() {
        try {
            Class<?> result = Class.forName("com.moulberry.axiom.RayCaster$RaycastResult", false,
                AxiomPlantRaycast.class.getClassLoader());
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            return new ResultAccess(
                lookup.findConstructor(result, MethodType.methodType(void.class, BlockPos.class, Vec3.class, Direction.class, boolean.class)),
                lookup.findVirtual(result, "getLocation", MethodType.methodType(Vec3.class)),
                lookup.findVirtual(result, "blockPos", MethodType.methodType(BlockPos.class)),
                lookup.findVirtual(result, "direction", MethodType.methodType(Direction.class)),
                lookup.findVirtual(result, "isSelection", MethodType.methodType(boolean.class)));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    private record ResultAccess(MethodHandle constructor, MethodHandle location, MethodHandle blockPos,
                                MethodHandle direction, MethodHandle selection) {
    }
}
