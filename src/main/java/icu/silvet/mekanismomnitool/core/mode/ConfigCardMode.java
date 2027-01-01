package icu.silvet.mekanismomnitool.core.mode;

/**
 * Common (server-safe) constants and helpers for CONFIG_CARD sub-modes.
 */
public final class ConfigCardMode {
    public static final int MEK_CONFIG_CARD = 0;
    public static final int AE2_MEMORY_CARD = 1;
    public static final int CREATE_CLIPBOARD = 2;
    public static final int ORITECH_DESIGNATOR = 3;
    public static final int ORITECH_LASER = 4;

    private ConfigCardMode() {}

    public static int clamp(int mode) {
        return Math.max(MEK_CONFIG_CARD, Math.min(ORITECH_LASER, mode));
    }

    public static String langKeyFor(int mode) {
        return switch (mode) {
            case AE2_MEMORY_CARD -> "radial.mekanismomnitool.config_card.ae2";
            case CREATE_CLIPBOARD -> "radial.mekanismomnitool.config_card.create";
            case ORITECH_DESIGNATOR -> "radial.mekanismomnitool.config_card.oritech_designator";
            case ORITECH_LASER -> "radial.mekanismomnitool.config_card.oritech_laser";
            default -> "radial.mekanismomnitool.config_card.mek";
        };
    }
}
