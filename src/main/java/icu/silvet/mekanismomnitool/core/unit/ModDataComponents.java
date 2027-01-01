package icu.silvet.mekanismomnitool.core.unit;

import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.core.mode.OmniToolState;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * DataComponent registry for per-unit state stored on Meka-Tool in MC 1.21.1.
 */
public final class ModDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MekanismOmniTool.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<OmniToolState>> OMNI_TOOL_STATE =
            DATA_COMPONENTS.registerComponentType(
                    "omni_tool_state",
                    builder -> builder
                            .persistent(OmniToolState.CODEC)
                            .networkSynchronized(OmniToolState.STREAM_CODEC)
            );

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PipetteTankData>> PIPETTE_TANK =
            DATA_COMPONENTS.registerComponentType(
                    "pipette_tank",
                    builder -> builder
                            .persistent(PipetteTankData.CODEC)
                            .networkSynchronized(PipetteTankData.STREAM_CODEC)
            );

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<QuantumExtractionData>> QUANTUM_EXTRACTION =
            DATA_COMPONENTS.registerComponentType(
                    "quantum_extraction",
                    builder -> builder
                            .persistent(QuantumExtractionData.CODEC)
                            .networkSynchronized(QuantumExtractionData.STREAM_CODEC)
            );

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ParticleLauncherData>> PARTICLE_LAUNCHER =
            DATA_COMPONENTS.registerComponentType(
                    "particle_launcher",
                    builder -> builder
                            .persistent(ParticleLauncherData.CODEC)
                            .networkSynchronized(ParticleLauncherData.STREAM_CODEC)
            );

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<FuelTankData>> FUEL_TANK =
            DATA_COMPONENTS.registerComponentType(
                    "fuel_tank",
                    builder -> builder
                            .persistent(FuelTankData.CODEC)
                            .networkSynchronized(FuelTankData.STREAM_CODEC)
            );

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ProjectionAssistData>> PROJECTION_ASSIST =
            DATA_COMPONENTS.registerComponentType(
                    "projection_assist",
                    builder -> builder
                            .persistent(ProjectionAssistData.CODEC)
                            .networkSynchronized(ProjectionAssistData.STREAM_CODEC)
            );

    /** Stores which mod's config was most recently copied in CONFIG_CARD mode ("mekanism", "ae2", or "create:<descId>"). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> LAST_CONFIG_SOURCE =
            DATA_COMPONENTS.registerComponentType(
                    "last_config_source",
                    builder -> builder
                            .persistent(com.mojang.serialization.Codec.STRING)
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8)
            );

    /** Stores the explicit CONFIG_CARD sub-mode (0=Mek, 1=AE2, 2=Create Clipboard, 3=Oritech Designator, 4=Oritech Laser). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CONFIG_CARD_MODE =
            DATA_COMPONENTS.registerComponentType(
                    "config_card_mode",
                    builder -> builder
                            .persistent(com.mojang.serialization.Codec.INT)
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
            );

    /** Stores the descriptionId of the last block copied by Create Clipboard sub-mode. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> LAST_CREATE_CLIPBOARD_SOURCE =
            DATA_COMPONENTS.registerComponentType(
                    "last_create_clipboard_source",
                    builder -> builder
                            .persistent(com.mojang.serialization.Codec.STRING)
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8)
            );

    /** Stores Pipette auto-conversion priority: false = Fluid First, true = Gas/Chemical First. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> PIPETTE_PREFER_GAS =
            DATA_COMPONENTS.registerComponentType(
                    "pipette_prefer_gas",
                    builder -> builder
                            .persistent(com.mojang.serialization.Codec.BOOL)
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL)
            );

    private ModDataComponents() {}
}
