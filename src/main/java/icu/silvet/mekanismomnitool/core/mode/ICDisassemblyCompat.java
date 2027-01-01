package icu.silvet.mekanismomnitool.core.mode;

import net.neoforged.fml.ModList;

import java.lang.reflect.Field;

/**
 * Optional soft-dependency bridge for ImmersiveConvergence's multiblock disassembly mode.
 * When breaking with Meka-Tool:
 * - VeinMode.OFF  -> temporarily forces DisassemblyMode.TEMPLATE_BLOCKS (only breaks 1 block, reverts the rest)
 * - VeinMode != OFF -> temporarily forces DisassemblyMode.PROCESS_QUEUE (breaks & drops the whole structure)
 * Restores the user's original config value at the end of the server tick.
 */
public final class ICDisassemblyCompat {
    private static boolean cached = false;
    private static Field disassemblyModeField = null;
    private static Object modeTemplateBlocks = null;
    private static Object modeProcessQueue = null;
    private static Object savedOriginal = null;
    private static boolean dirty = false;

    private ICDisassemblyCompat() {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean init() {
        if (cached) {
            return disassemblyModeField != null;
        }
        cached = true;
        if (!ModList.get().isLoaded("immersiveconvergence")) {
            return false;
        }
        try {
            Class<?> cfg = Class.forName("com.immersiveconvergence.core.config.ICCommonConfig");
            Class<?> enumCls = Class.forName("com.immersiveconvergence.api.multiblock.disassembly.DisassemblyMode");
            disassemblyModeField = cfg.getField("disassemblyMode");
            modeTemplateBlocks = Enum.valueOf((Class<Enum>) enumCls, "TEMPLATE_BLOCKS");
            modeProcessQueue = Enum.valueOf((Class<Enum>) enumCls, "PROCESS_QUEUE");
            return true;
        } catch (Throwable ignored) {
            disassemblyModeField = null;
            return false;
        }
    }

    public static void applyForBreak(boolean veinOff) {
        if (!init()) {
            return;
        }
        try {
            if (!dirty) {
                savedOriginal = disassemblyModeField.get(null);
                dirty = true;
            }
            disassemblyModeField.set(null, veinOff ? modeTemplateBlocks : modeProcessQueue);
        } catch (Throwable ignored) {
        }
    }

    public static void restoreIfNeeded() {
        if (!dirty || disassemblyModeField == null) {
            return;
        }
        try {
            disassemblyModeField.set(null, savedOriginal);
        } catch (Throwable ignored) {
        } finally {
            dirty = false;
            savedOriginal = null;
        }
    }
}
