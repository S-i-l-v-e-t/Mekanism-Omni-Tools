package icu.silvet.mekanismomnitool.core.mode;

/**
 * Harvest mode submenu options.
 * OFF disables the effect without removing/disabling the unit entry from the radial menu.
 */
public enum HarvestMode {
    OFF("off"),
    SILK_TOUCH("silk_touch"),
    FORTUNE("fortune");

    private final String serializedName;

    HarvestMode(String serializedName) {
        this.serializedName = serializedName;
    }

    public String getSerializedName() {
        return serializedName;
    }

    public String getTranslationKey() {
        return "harvest.mekanismomnitool." + serializedName;
    }

    public static HarvestMode byName(String name) {
        for (HarvestMode mode : values()) {
            if (mode.serializedName.equals(name)) {
                return mode;
            }
        }
        return OFF;
    }
}
