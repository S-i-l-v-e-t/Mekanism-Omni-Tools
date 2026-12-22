package icu.silvet.mekanismomnitool.compat.create;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Client-only Create helper to invoke Create's native RadialWrenchMenu directly
 * (uses reflection to avoid requiring Create's jar-in-jar Catnip AbstractSimiScreen on compileClasspath).
 */
public final class CreateClientCompat {
    private static Method tryCreateForMethod;
    private static boolean lookupDone = false;

    private CreateClientCompat() {}

    public static boolean tryOpenRadialWrench(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.screen != null) {
            return false;
        }
        if (!(mc.hitResult instanceof BlockHitResult hit)) {
            return false;
        }
        try {
            if (!lookupDone) {
                lookupDone = true;
                Class<?> menuClass = Class.forName("com.simibubi.create.content.contraptions.wrench.RadialWrenchMenu");
                tryCreateForMethod = menuClass.getMethod("tryCreateFor", BlockState.class, BlockPos.class, Level.class);
            }
            if (tryCreateForMethod == null) {
                return false;
            }
            BlockPos pos = hit.getBlockPos();
            BlockState state = mc.level.getBlockState(pos);
            Object result = tryCreateForMethod.invoke(null, state, pos, mc.level);
            if (result instanceof Optional<?> opt && opt.isPresent() && opt.get() instanceof Screen screen) {
                mc.setScreen(screen);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
