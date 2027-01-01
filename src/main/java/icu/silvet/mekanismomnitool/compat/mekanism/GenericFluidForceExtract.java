package icu.silvet.mekanismomnitool.compat.mekanism;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Generic fallback for Pipette Unit forced extraction from machine input tanks and
 * non-IO faces across mods (Create, IE, IP, Oritech, etc.) without hard dependencies.
 */
public final class GenericFluidForceExtract {
    private static final int MAX_DEPTH = 3;

    private GenericFluidForceExtract() {}

    public static FluidStack tryForceExtractFluid(
            Level level,
            BlockPos pos,
            @Nullable IFluidHandler initialHandler,
            FluidStack want,
            int maxDrain
    ) {
        if (maxDrain <= 0) {
            return FluidStack.EMPTY;
        }
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        BlockEntity be = level.getBlockEntity(pos);
        Object multiblockHelper = null;

        // 1. Check IE / IP multiblock master state via getHelper().getState() if present
        if (be != null) {
            try {
                Method getHelper = be.getClass().getMethod("getHelper");
                Object helper = getHelper.invoke(be);
                if (helper != null) {
                    multiblockHelper = helper;
                    try {
                        Object state = helper.getClass().getMethod("getState").invoke(helper);
                        if (state != null) {
                            FluidStack res = scanObject(state, want, maxDrain, initialHandler, 0, visited);
                            if (!res.isEmpty()) {
                                markDirty(level, pos, be, multiblockHelper);
                                return res;
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // 2. Scan the capability handler itself (unwrap fill-only wrappers)
        if (initialHandler != null) {
            FluidStack res = scanObject(initialHandler, want, maxDrain, initialHandler, 0, visited);
            if (!res.isEmpty()) {
                markDirty(level, pos, be, multiblockHelper);
                return res;
            }
        }

        // 3. Scan the BlockEntity directly (e.g. Create SmartBlockEntity / SmartFluidTankBehaviour, Oritech, etc.)
        if (be != null) {
            FluidStack res = scanObject(be, want, maxDrain, initialHandler, 0, visited);
            if (!res.isEmpty()) {
                markDirty(level, pos, be, multiblockHelper);
                return res;
            }
        }

        return FluidStack.EMPTY;
    }

    private static FluidStack scanObject(
            Object obj,
            FluidStack want,
            int maxDrain,
            @Nullable IFluidHandler skipHandler,
            int depth,
            Set<Object> visited
    ) {
        if (obj == null || depth > MAX_DEPTH || !visited.add(obj)) {
            return FluidStack.EMPTY;
        }
        if (shouldSkipType(obj.getClass())) {
            return FluidStack.EMPTY;
        }

        // Direct FluidTank (works for FluidTank, FluidTankFiltered, SmartFluidTank, etc.)
        if (obj instanceof FluidTank tank) {
            FluidStack stored = tank.getFluid();
            if (!stored.isEmpty() && (want.isEmpty() || FluidStack.isSameFluidSameComponents(stored, want))) {
                int take = Math.min(maxDrain, stored.getAmount());
                FluidStack drained = tank.drain(take, IFluidHandler.FluidAction.EXECUTE);
                if (drained.isEmpty()) {
                    // Input-only FluidTank subclass overrode drain() to refuse extraction -> update directly
                    drained = stored.copyWithAmount(take);
                    int rem = stored.getAmount() - take;
                    tank.setFluid(rem <= 0 ? FluidStack.EMPTY : stored.copyWithAmount(rem));
                }
                if (!drained.isEmpty()) {
                    return drained;
                }
            }
            return FluidStack.EMPTY;
        }

        // Unwrapped nested IFluidHandler
        if (obj != skipHandler && obj instanceof IFluidHandler fh) {
            FluidStack sim = want.isEmpty()
                    ? fh.drain(maxDrain, IFluidHandler.FluidAction.SIMULATE)
                    : fh.drain(want.copyWithAmount(maxDrain), IFluidHandler.FluidAction.SIMULATE);
            if (!sim.isEmpty() && (want.isEmpty() || FluidStack.isSameFluidSameComponents(sim, want))) {
                FluidStack drained = fh.drain(sim, IFluidHandler.FluidAction.EXECUTE);
                if (!drained.isEmpty()) {
                    return drained;
                }
            }
        }

        // Arrays
        if (obj.getClass().isArray()) {
            if (!obj.getClass().getComponentType().isPrimitive()) {
                int len = Math.min(Array.getLength(obj), 32);
                for (int i = 0; i < len; i++) {
                    FluidStack res = scanObject(Array.get(obj, i), want, maxDrain, skipHandler, depth + 1, visited);
                    if (!res.isEmpty()) {
                        return res;
                    }
                }
            }
            return FluidStack.EMPTY;
        }

        // Collections / Iterables
        if (obj instanceof Iterable<?> iterable) {
            int count = 0;
            for (Object elem : iterable) {
                if (++count > 32) {
                    break;
                }
                FluidStack res = scanObject(elem, want, maxDrain, skipHandler, depth + 1, visited);
                if (!res.isEmpty()) {
                    return res;
                }
            }
            return FluidStack.EMPTY;
        }

        // Recurse into instance fields of this class and superclasses
        for (Class<?> cls = obj.getClass(); cls != null && cls != Object.class && cls != BlockEntity.class; cls = cls.getSuperclass()) {
            if (shouldSkipPackage(cls.getName())) {
                break;
            }
            Field[] fields;
            try {
                fields = cls.getDeclaredFields();
            } catch (Throwable ignored) {
                break;
            }
            for (Field f : fields) {
                int mods = f.getModifiers();
                if (Modifier.isStatic(mods) || f.getType().isPrimitive()) {
                    continue;
                }
                if (shouldSkipType(f.getType())) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    Object val = f.get(obj);
                    if (val != null) {
                        FluidStack res = scanObject(val, want, maxDrain, skipHandler, depth + 1, visited);
                        if (!res.isEmpty()) {
                            return res;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return FluidStack.EMPTY;
    }

    private static boolean shouldSkipPackage(String className) {
        return className.startsWith("java.")
                || className.startsWith("javax.")
                || className.startsWith("net.minecraft.")
                || className.startsWith("com.mojang.")
                || className.startsWith("org.slf4j.");
    }

    private static boolean shouldSkipType(Class<?> cls) {
        if (cls.isPrimitive() || cls.isEnum()) {
            return true;
        }
        String name = cls.getName();
        return shouldSkipPackage(name)
                || cls == String.class
                || cls == Class.class;
    }

    private static void markDirty(Level level, BlockPos pos, @Nullable BlockEntity be, @Nullable Object multiblockHelper) {
        if (multiblockHelper != null) {
            try {
                multiblockHelper.getClass().getMethod("markMasterDirty").invoke(multiblockHelper);
            } catch (Throwable ignored) {
            }
            try {
                multiblockHelper.getClass().getMethod("requestMasterBESync").invoke(multiblockHelper);
            } catch (Throwable ignored) {
            }
        }
        if (be != null) {
            be.setChanged();
            var st = level.getBlockState(pos);
            level.sendBlockUpdated(pos, st, st, 3);
        }
    }
}
