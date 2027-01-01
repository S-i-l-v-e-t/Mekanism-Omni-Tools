package icu.silvet.mekanismomnitool.core.mode;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Tracks a disassemblable multiblock block position captured during BreakEvent
 * (before onRemove() calls disassemble() and removes the BlockEntity / restores sibling blocks).
 * Works generically for IE core and all IE addons via getHelper().disassemble().
 */
public final class MultiblockBreakGuard {
    private static final ThreadLocal<BlockPos> BREAKING_POS = new ThreadLocal<>();

    private MultiblockBreakGuard() {}

    public static void markIfDisassemblable(Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be != null && isDisassemblable(be)) {
            BREAKING_POS.set(pos.immutable());
        } else {
            BREAKING_POS.remove();
        }
    }

    @Nullable
    public static BlockPos get() {
        return BREAKING_POS.get();
    }

    public static void clear() {
        BREAKING_POS.remove();
    }

    public static boolean isDisassemblable(BlockEntity be) {
        try {
            var getHelper = be.getClass().getMethod("getHelper");
            Object helper = getHelper.invoke(be);
            if (helper != null) {
                helper.getClass().getMethod("disassemble");
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
