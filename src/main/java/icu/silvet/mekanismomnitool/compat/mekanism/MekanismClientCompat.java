package icu.silvet.mekanismomnitool.compat.mekanism;

import mekanism.client.key.MekanismKeyHandler;
import net.minecraft.client.KeyMapping;

/**
 * Client-only Mekanism helper to check Mekanism's bound radial menu key (supports keyboard and mouse buttons).
 */
public final class MekanismClientCompat {
    private MekanismClientCompat() {}

    public static KeyMapping getRadialModeKey() {
        return MekanismKeyHandler.handModeSwitchKey;
    }

    public static boolean matchesRadialKey(int keyCode, int scanCode) {
        return MekanismKeyHandler.handModeSwitchKey.matches(keyCode, scanCode);
    }

    public static boolean matchesRadialMouseButton(int button) {
        return MekanismKeyHandler.handModeSwitchKey.matchesMouse(button);
    }
}
