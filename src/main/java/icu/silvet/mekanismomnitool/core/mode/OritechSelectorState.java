package icu.silvet.mekanismomnitool.core.mode;

/**
 * Three-state machine for the Oritech Ender Laser Target Selector inside the Config Card unit.
 */
public enum OritechSelectorState {
    IDLE("idle"),
    SELECT_TARGET("select_target"),
    COPY_PASTE("copy_paste");

    private final String serializedName;

    OritechSelectorState(String serializedName) {
        this.serializedName = serializedName;
    }

    public String getSerializedName() {
        return serializedName;
    }

    public static OritechSelectorState byName(String name) {
        for (OritechSelectorState state : values()) {
            if (state.serializedName.equals(name)) {
                return state;
            }
        }
        return IDLE;
    }
}
