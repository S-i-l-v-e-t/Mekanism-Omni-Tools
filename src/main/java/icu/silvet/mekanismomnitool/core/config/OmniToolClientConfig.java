package icu.silvet.mekanismomnitool.core.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class OmniToolClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue DYNAMIC_RADIAL_ICONS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("radial");
        DYNAMIC_RADIAL_ICONS = builder
                .comment("If true, top-level radial menu icons reflect the currently active sub-mode (including speed and blast/excavation strength).")
                .define("dynamicRadialIcons", true);
        builder.pop();
        SPEC = builder.build();
    }

    private OmniToolClientConfig() {}
}
