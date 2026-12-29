package com.oliver.botanikos.axiom;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.ThreeArgFunction;

public final class LawnFullCubeQuery extends ThreeArgFunction {
    public static final LawnFullCubeQuery INSTANCE = new LawnFullCubeQuery();

    private LawnFullCubeQuery() {
    }

    @Override
    public LuaValue call(LuaValue x, LuaValue y, LuaValue z) {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) {
            return FALSE;
        }
        BlockPos pos = new BlockPos(x.checkint(), y.checkint(), z.checkint());
        return valueOf(world.getBlockState(pos).isCollisionShapeFullBlock(world, pos));
    }
}
