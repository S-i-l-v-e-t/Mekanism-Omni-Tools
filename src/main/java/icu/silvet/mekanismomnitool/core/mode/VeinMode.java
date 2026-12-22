package icu.silvet.mekanismomnitool.core.mode;

/**
 * Vein mining mode submenu options.
 * OFF disables vein mining behavior while keeping the unit installed and accessible in the radial menu.
 */
public enum VeinMode {
    OFF("off"),
    NORMAL("normal"),
    EXTENDED("extended"),
    EXTENDED_DIAG("extended_diag");

    private final String serializedName;

    VeinMode(String serializedName) {
        this.serializedName = serializedName;
    }

    public String getSerializedName() {
        return serializedName;
    }

    public String getTranslationKey() {
        return "vein.mekanismomnitool." + serializedName;
    }

    public static VeinMode byName(String name) {
        for (VeinMode mode : values()) {
            if (mode.serializedName.equals(name)) {
                return mode;
            }
        }
        return OFF;
    }
}
