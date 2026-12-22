package icu.silvet.mekanismomnitool.core.mode;

import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.List;

/**
 * Strict n-choose-1 active interaction mode for Mekanism: Omni tool.
 * Wrench sub-modes and non-wrench interaction behaviors are mutually exclusive.
 */
public enum InteractionMode {
    NONE("none", Category.NONE, null),

    // Mekanism Configurator sub-modes (built-in when mekanism is loaded)
    WRENCH_MEK_ITEMS("wrench_mek_items", Category.WRENCH, "mekanism"),
    WRENCH_MEK_FLUIDS("wrench_mek_fluids", Category.WRENCH, "mekanism"),
    WRENCH_MEK_CHEMICALS("wrench_mek_chemicals", Category.WRENCH, "mekanism"),
    WRENCH_MEK_ENERGY("wrench_mek_energy", Category.WRENCH, "mekanism"),
    WRENCH_MEK_HEAT("wrench_mek_heat", Category.WRENCH, "mekanism"),
    WRENCH_MEK_EMPTY("wrench_mek_empty", Category.WRENCH, "mekanism"),
    WRENCH_MEK_ROTATE("wrench_mek_rotate", Category.WRENCH, "mekanism"),
    WRENCH_MEK_WRENCH("wrench_mek_wrench", Category.WRENCH, "mekanism"),

    // Optional mod wrench sub-modes
    WRENCH_IE_HAMMER("wrench_ie_hammer", Category.WRENCH, "immersiveengineering"),
    WRENCH_IE_SCREWDRIVER("wrench_ie_screwdriver", Category.WRENCH, "immersiveengineering"),
    WRENCH_CREATE("wrench_create", Category.WRENCH, "create"),
    WRENCH_AE2_NET_STATUS("wrench_ae2_net_status", Category.WRENCH, "ae2"),

    // Vanilla Mekanism Meka-Tool right-click units (shown only when installed)
    MEK_FARMING("mek_farming", Category.INTERACTION, "mekanism"),
    MEK_SHEARING("mek_shearing", Category.INTERACTION, "mekanism"),
    MEK_TELEPORTATION("mek_teleportation", Category.INTERACTION, "mekanism"),

    // Non-wrench interactive behaviors (dynamic n-choose-1)
    CONFIG_CARD("config_card", Category.INTERACTION, null),
    PIPETTE("pipette", Category.INTERACTION, "mekanism"),
    QUANTUM_EXTRACTION("quantum_extraction", Category.INTERACTION, "mekanism"),
    PARTICLE_LAUNCHER("particle_launcher", Category.INTERACTION, "oritech"),
    PORTABLE_MIXER("portable_mixer", Category.INTERACTION, "create"),
    PORTABLE_FORGE_HAMMER("portable_forge_hammer", Category.INTERACTION, "create"),
    PORTABLE_SEQUENCER("portable_sequencer", Category.INTERACTION, "create"),
    PROJECTION_ASSIST("projection_assist", Category.INTERACTION, null);

    public enum Category {
        NONE,
        WRENCH,
        INTERACTION
    }

    private final String serializedName;
    private final Category category;
    private final String requiredModId;

    InteractionMode(String serializedName, Category category, String requiredModId) {
        this.serializedName = serializedName;
        this.category = category;
        this.requiredModId = requiredModId;
    }

    public String getSerializedName() {
        return serializedName;
    }

    public String getTranslationKey() {
        return "mode.mekanismomnitool." + serializedName;
    }

    public Category getCategory() {
        return category;
    }

    public boolean isWrenchMode() {
        return category == Category.WRENCH;
    }

    public boolean isMekConfiguratorMode() {
        return switch (this) {
            case WRENCH_MEK_ITEMS, WRENCH_MEK_FLUIDS, WRENCH_MEK_CHEMICALS,
                 WRENCH_MEK_ENERGY, WRENCH_MEK_HEAT, WRENCH_MEK_EMPTY,
                 WRENCH_MEK_ROTATE, WRENCH_MEK_WRENCH -> true;
            default -> false;
        };
    }

    public boolean isAvailable() {
        if (this == PROJECTION_ASSIST) {
            return ModList.get().isLoaded("create") || ModList.get().isLoaded("immersivepetroleum");
        }
        return requiredModId == null || ModList.get().isLoaded(requiredModId);
    }

    public static InteractionMode byName(String name) {
        for (InteractionMode mode : values()) {
            if (mode.serializedName.equals(name)) {
                return mode;
            }
        }
        return NONE;
    }

    public static List<InteractionMode> getAvailableByCategory(Category category) {
        List<InteractionMode> list = new ArrayList<>();
        for (InteractionMode mode : values()) {
            if (mode.category == category && mode.isAvailable()) {
                list.add(mode);
            }
        }
        return list;
    }
}
