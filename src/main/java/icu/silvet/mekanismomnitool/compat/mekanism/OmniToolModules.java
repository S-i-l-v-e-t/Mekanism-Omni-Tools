package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import mekanism.api.MekanismAPI;
import mekanism.api.MekanismIMC;
import mekanism.api.gear.ICustomModule;
import mekanism.api.gear.IModule;
import mekanism.api.gear.IModuleContainer;
import mekanism.api.gear.IModuleHelper;
import mekanism.api.gear.ModuleData;
import mekanism.api.gear.ModuleData.ModuleDataBuilder;
import mekanism.api.gear.config.ModuleBooleanConfig;
import mekanism.common.registries.MekanismModules;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Registers all 9 custom Omni-Tool module items and ModuleData entries natively into Mekanism's
 * module registry, adds them to a dedicated Creative Tab, and registers them with Meka-Tool via MekanismIMC.
 * Loaded strictly when ModList.get().isLoaded("mekanism") is true.
 */
public final class OmniToolModules {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MekanismOmniTool.MOD_ID);
    public static final DeferredRegister<ModuleData<?>> MODULES =
            DeferredRegister.create(MekanismAPI.MODULE_REGISTRY_NAME, MekanismOmniTool.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MekanismOmniTool.MOD_ID);

    // Marker module instance for Omni-Tool custom units whose behavior is driven by OmniToolEvents / compat handlers
    public static final class MarkerModule implements ICustomModule<MarkerModule> {
        static final MarkerModule INSTANCE = new MarkerModule();
    }

    /** Pipette module integrates its current I/O step directly into Mekanism's native bottom-left HUD list. */
    public static final class PipetteModule implements ICustomModule<PipetteModule> {
        public static final ResourceLocation AUTO_GAS_FLUID_CONVERT =
                ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "auto_gas_fluid_convert");
        public static final ResourceLocation ALLOW_ELECTROLYTIC_FILL =
                ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "allow_electrolytic_fill");
        static final PipetteModule INSTANCE = new PipetteModule();

        public static boolean isAutoConvertEnabled(ItemStack stack) {
            IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
            if (container == null) {
                return false;
            }
            IModule<PipetteModule> module = container.get(PIPETTE_UNIT);
            return module != null && module.getBooleanConfigOrFalse(AUTO_GAS_FLUID_CONVERT);
        }

        @Override
        public void addHUDStrings(
                IModule<PipetteModule> module,
                IModuleContainer container,
                ItemStack stack,
                Player player,
                Consumer<Component> hudStringAdder
        ) {
            if (OmniToolStateHelper.getActiveMode(stack) == InteractionMode.PIPETTE) {
                int step = OmniToolStateHelper.getState(stack).pipetteStepMb();
                hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.pipette.io", step));
            }
        }
    }

    /** Config / Memory Card module renders only the HUD info matching the active ConfigCardMode sub-mode. */
    public static final class ConfigCardModule implements ICustomModule<ConfigCardModule> {
        static final ConfigCardModule INSTANCE = new ConfigCardModule();

        @Override
        public void addHUDStrings(
                IModule<ConfigCardModule> module,
                IModuleContainer container,
                ItemStack stack,
                Player player,
                Consumer<Component> hudStringAdder
        ) {
            if (OmniToolStateHelper.getActiveMode(stack) != InteractionMode.CONFIG_CARD) {
                return;
            }
            int subMode = stack.getOrDefault(
                    icu.silvet.mekanismomnitool.core.unit.ModDataComponents.CONFIG_CARD_MODE.get(),
                    icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.MEK_CONFIG_CARD
            );
            switch (subMode) {
                case icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.MEK_CONFIG_CARD -> {
                    Component mek = getMekConfigCardName(stack);
                    if (mek != null) {
                        hudStringAdder.accept(Component.translatable("tooltip.mekanismomnitool.config_card.copied", mek));
                    }
                }
                case icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.AE2_MEMORY_CARD -> {
                    if (ModList.get().isLoaded("ae2")) {
                        Component ae = icu.silvet.mekanismomnitool.compat.ae2.AE2Compat.getMemoryCardSourceTooltip(stack);
                        if (ae != null) {
                            hudStringAdder.accept(Component.translatable("tooltip.mekanismomnitool.config_card.copied", ae));
                        }
                        Component p2p = icu.silvet.mekanismomnitool.compat.ae2.AE2Compat.getP2pFrequencyTooltip(stack);
                        if (p2p != null) {
                            hudStringAdder.accept(Component.translatable("tooltip.mekanismomnitool.config_card.p2p", p2p));
                        }
                    }
                }
                case icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.CREATE_CLIPBOARD -> {
                    String descId = stack.get(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.LAST_CREATE_CLIPBOARD_SOURCE.get());
                    if (descId != null && !descId.isEmpty()) {
                        hudStringAdder.accept(Component.translatable("tooltip.mekanismomnitool.config_card.copied", Component.translatable(descId)));
                    } else {
                        String lastSource = stack.get(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.LAST_CONFIG_SOURCE.get());
                        if (lastSource != null && lastSource.startsWith("create:")) {
                            String fallback = lastSource.substring("create:".length());
                            if (!fallback.isEmpty()) {
                                hudStringAdder.accept(Component.translatable("tooltip.mekanismomnitool.config_card.copied", Component.translatable(fallback)));
                            }
                        }
                    }
                }
                case icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.ORITECH_DESIGNATOR -> {
                    if (ModList.get().isLoaded("oritech")) {
                        net.minecraft.core.BlockPos pos = icu.silvet.mekanismomnitool.compat.oritech.OritechCompat.getDesignatorTargetPos(stack);
                        if (pos != null) {
                            hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.oritech.designator_pos", pos.getX(), pos.getY(), pos.getZ()));
                        } else {
                            hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.oritech.designator_idle"));
                        }
                    }
                }
                case icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.ORITECH_LASER -> {
                    if (ModList.get().isLoaded("oritech")) {
                        var state = OmniToolStateHelper.getState(stack);
                        switch (state.getOritechSelectorState()) {
                            case SELECT_TARGET -> {
                                if (state.oritechBoundPos().isPresent()) {
                                    var bp = state.oritechBoundPos().get();
                                    hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.oritech.laser_select", bp.getX(), bp.getY(), bp.getZ()));
                                }
                            }
                            case COPY_PASTE -> {
                                if (state.oritechCopiedPos().isPresent()) {
                                    var cp = state.oritechCopiedPos().get();
                                    hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.oritech.laser_paste", cp.getX(), cp.getY(), cp.getZ()));
                                }
                            }
                            default -> hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.oritech.laser_idle"));
                        }
                    }
                }
                default -> {}
            }
        }

        @org.jetbrains.annotations.Nullable
        private static Component getMekConfigCardName(ItemStack stack) {
            net.minecraft.nbt.CompoundTag tag = stack.get(mekanism.common.registries.MekanismDataComponents.CONFIGURATION_DATA.get());
            if (tag != null && tag.contains(mekanism.api.SerializationConstants.DATA_NAME, net.minecraft.nbt.Tag.TAG_STRING)) {
                return Component.translatable(tag.getString(mekanism.api.SerializationConstants.DATA_NAME));
            }
            return null;
        }
    }

    // 1. Config / Memory Card Unit (renders last copied config & P2P channel on MekaSuit HUD)
    public static final DeferredHolder<ModuleData<?>, ModuleData<ConfigCardModule>> CONFIG_CARD_UNIT =
            MODULES.register("config_card_unit", () -> new ModuleData<>(
                    ModuleDataBuilder.<ConfigCardModule>custom(m -> ConfigCardModule.INSTANCE, OmniToolModules.MODULE_CONFIG_CARD)
                            .maxStackSize(1)
                            .rendersHUD()
            ));
    public static final DeferredItem<Item> MODULE_CONFIG_CARD =
            ITEMS.register("module_config_card_unit", () -> IModuleHelper.INSTANCE.createModuleItem(
                    () -> CONFIG_CARD_UNIT,
                    new Item.Properties().rarity(Rarity.UNCOMMON)
            ));

    // 2. Pipette Unit (renders I/O in Mekanism's native bottom-left HUD)
    public static final DeferredHolder<ModuleData<?>, ModuleData<PipetteModule>> PIPETTE_UNIT =
            MODULES.register("pipette_unit", () -> new ModuleData<>(
                    ModuleDataBuilder.<PipetteModule>custom(m -> PipetteModule.INSTANCE, OmniToolModules.MODULE_PIPETTE)
                            .maxStackSize(1)
                            .rendersHUD()
                            .addConfig(ModuleBooleanConfig.create(PipetteModule.AUTO_GAS_FLUID_CONVERT, true))
                            .addConfig(ModuleBooleanConfig.create(PipetteModule.ALLOW_ELECTROLYTIC_FILL, false))
            ));
    public static final DeferredItem<Item> MODULE_PIPETTE =
            ITEMS.register("module_pipette_unit", () -> IModuleHelper.INSTANCE.createModuleItem(
                    () -> PIPETTE_UNIT,
                    new Item.Properties().rarity(Rarity.UNCOMMON)
            ));

    /** Quantum Extraction Unit exposes filter/void/autocraft booleans natively in MekaSuit's module config GUI. */
    public static final class QuantumExtractionModule implements ICustomModule<QuantumExtractionModule> {
        public static final ResourceLocation QIO_FILTER_WHITELIST =
                ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "qio_filter_whitelist");
        public static final ResourceLocation QIO_VOID_UNSTACKABLE =
                ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "qio_void_unstackable");
        public static final ResourceLocation AE2_AUTO_CRAFT_UPGRADES =
                ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "ae2_auto_craft_upgrades");

        static final QuantumExtractionModule INSTANCE = new QuantumExtractionModule();

        public static boolean isWhitelist(ItemStack stack) {
            return getFlag(stack, QIO_FILTER_WHITELIST);
        }

        public static boolean isVoidUnstackable(ItemStack stack) {
            return getFlag(stack, QIO_VOID_UNSTACKABLE);
        }

        public static boolean isAutoCraftUpgrades(ItemStack stack) {
            return getFlag(stack, AE2_AUTO_CRAFT_UPGRADES);
        }

        private static boolean getFlag(ItemStack stack, ResourceLocation key) {
            IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
            if (container == null) {
                return false;
            }
            IModule<QuantumExtractionModule> module = container.get(QUANTUM_EXTRACTION_UNIT);
            return module != null && module.getBooleanConfigOrFalse(key);
        }

        @Override
        public void addHUDStrings(
                IModule<QuantumExtractionModule> module,
                IModuleContainer container,
                ItemStack stack,
                Player player,
                Consumer<Component> hudStringAdder
        ) {
            if (OmniToolStateHelper.getActiveMode(stack) == InteractionMode.QUANTUM_EXTRACTION) {
                var data = stack.getOrDefault(
                        icu.silvet.mekanismomnitool.core.unit.ModDataComponents.QUANTUM_EXTRACTION.get(),
                        icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData.EMPTY
                );
                if (!data.enabled()) {
                    hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.quantum.off"));
                } else if (data.inventoryFirst()) {
                    if (data.hasQioFrequency()) {
                        hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.quantum.inventory_qio", data.qioFreqName().get()));
                    } else if (data.hasSingularity()) {
                        hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.quantum.inventory_ae2", Long.toHexString(data.ae2SingularityId())));
                    } else {
                        hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.quantum.inventory_none"));
                    }
                } else if (data.hasQioFrequency()) {
                    hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.quantum.qio", data.qioFreqName().get()));
                } else if (data.hasSingularity()) {
                    hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.quantum.ae2", Long.toHexString(data.ae2SingularityId())));
                } else {
                    hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.quantum.none"));
                }
            }
        }
    }

    // 3. Quantum Extraction Unit
    public static final DeferredHolder<ModuleData<?>, ModuleData<QuantumExtractionModule>> QUANTUM_EXTRACTION_UNIT =
            MODULES.register("quantum_extraction_unit", () -> new ModuleData<>(
                    ModuleDataBuilder.<QuantumExtractionModule>custom(m -> QuantumExtractionModule.INSTANCE, OmniToolModules.MODULE_QUANTUM_EXTRACTION)
                            .maxStackSize(1)
                            .rendersHUD()
                            .addConfig(ModuleBooleanConfig.create(QuantumExtractionModule.QIO_FILTER_WHITELIST, false))
                            .addConfig(ModuleBooleanConfig.create(QuantumExtractionModule.QIO_VOID_UNSTACKABLE, false))
                            .addConfig(ModuleBooleanConfig.create(QuantumExtractionModule.AE2_AUTO_CRAFT_UPGRADES, true))
            ));
    public static final DeferredItem<Item> MODULE_QUANTUM_EXTRACTION =
            ITEMS.register("module_quantum_extraction_unit", () -> IModuleHelper.INSTANCE.createModuleItem(
                    () -> QUANTUM_EXTRACTION_UNIT,
                    new Item.Properties().rarity(Rarity.RARE)
            ));

    /** High-Energy Particle Launcher Unit displays antimatter, initial velocity, and loaded particle in Mekanism's HUD. */
    public static final class ParticleLauncherModule implements ICustomModule<ParticleLauncherModule> {
        static final ParticleLauncherModule INSTANCE = new ParticleLauncherModule();

        @Override
        public void addHUDStrings(
                IModule<ParticleLauncherModule> module,
                IModuleContainer container,
                ItemStack stack,
                Player player,
                Consumer<Component> hudStringAdder
        ) {
            if (OmniToolStateHelper.getActiveMode(stack) == InteractionMode.PARTICLE_LAUNCHER) {
                var data = stack.getOrDefault(
                        icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PARTICLE_LAUNCHER.get(),
                        icu.silvet.mekanismomnitool.core.unit.ParticleLauncherData.EMPTY
                );
                int units = Math.max(1, Math.min(5, container.installedCount(PARTICLE_LAUNCHER_UNIT)));
                long velocity = data.effectiveTier(units) * 3000L;
                hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.particle.status",
                        data.antimatterAmount(), velocity));
            }
        }
    }

    // 4. High-Energy Particle Launcher Unit (Oritech only, max 5)
    public static final DeferredHolder<ModuleData<?>, ModuleData<ParticleLauncherModule>> PARTICLE_LAUNCHER_UNIT =
            MODULES.register("particle_launcher_unit", () -> new ModuleData<>(
                    ModuleDataBuilder.<ParticleLauncherModule>custom(m -> ParticleLauncherModule.INSTANCE, OmniToolModules.MODULE_PARTICLE_LAUNCHER)
                            .maxStackSize(5)
                            .rendersHUD()
            ));
    public static final DeferredItem<Item> MODULE_PARTICLE_LAUNCHER =
            ITEMS.register("module_particle_launcher_unit", () -> IModuleHelper.INSTANCE.createModuleItem(
                    () -> PARTICLE_LAUNCHER_UNIT,
                    new Item.Properties().rarity(Rarity.EPIC)
            ));

    /** Portable Processing Group modules display Hydrogen/Ethylene fuel status in Mekanism's bottom-left HUD. */
    public static final class PortableProcessingModule implements ICustomModule<PortableProcessingModule> {
        public static final ResourceLocation ALLOW_ELECTROLYTIC_FILL =
                ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "allow_electrolytic_fill");
        static final PortableProcessingModule INSTANCE = new PortableProcessingModule();

        @Override
        public void addHUDStrings(
                IModule<PortableProcessingModule> module,
                IModuleContainer container,
                ItemStack stack,
                Player player,
                Consumer<Component> hudStringAdder
        ) {
            InteractionMode active = OmniToolStateHelper.getActiveMode(stack);
            var data = module.getData();
            // Emit ONCE (only from the module matching the active mode) instead of 3 duplicate lines!
            boolean isOwner = (active == InteractionMode.PORTABLE_MIXER && data == MIXER_UNIT.get())
                    || (active == InteractionMode.PORTABLE_FORGE_HAMMER && data == FORGE_HAMMER_UNIT.get())
                    || (active == InteractionMode.PORTABLE_SEQUENCER && data == PRECISION_ASSEMBLY_UNIT.get());
            if (!isOwner) {
                return;
            }
            var fuel = stack.getOrDefault(
                    icu.silvet.mekanismomnitool.core.unit.ModDataComponents.FUEL_TANK.get(),
                    icu.silvet.mekanismomnitool.core.unit.FuelTankData.EMPTY
            );
            if (fuel.isEmpty()) {
                hudStringAdder.accept(Component.translatable("hud.mekanismomnitool.fuel.empty"));
            } else {
                String labelKey = fuel.isEthylene() ? "hud.mekanismomnitool.fuel.ethylene" : "hud.mekanismomnitool.fuel.hydrogen";
                hudStringAdder.accept(Component.translatable(labelKey, fuel.amount()));
            }
        }
    }

    // 5. Mixer Unit (Create)
    public static final DeferredHolder<ModuleData<?>, ModuleData<PortableProcessingModule>> MIXER_UNIT =
            MODULES.register("mixer_unit", () -> new ModuleData<>(
                    ModuleDataBuilder.<PortableProcessingModule>custom(m -> PortableProcessingModule.INSTANCE, OmniToolModules.MODULE_MIXER)
                            .maxStackSize(1)
                            .rendersHUD()
                            .addConfig(ModuleBooleanConfig.create(PortableProcessingModule.ALLOW_ELECTROLYTIC_FILL, false))
            ));
    public static final DeferredItem<Item> MODULE_MIXER =
            ITEMS.register("module_mixer_unit", () -> IModuleHelper.INSTANCE.createModuleItem(
                    () -> MIXER_UNIT,
                    new Item.Properties().rarity(Rarity.UNCOMMON)
            ));

    // 6. Gravitational Forge Hammer Unit (Create / IE / GT)
    public static final DeferredHolder<ModuleData<?>, ModuleData<PortableProcessingModule>> FORGE_HAMMER_UNIT =
            MODULES.register("forge_hammer_unit", () -> new ModuleData<>(
                    ModuleDataBuilder.<PortableProcessingModule>custom(m -> PortableProcessingModule.INSTANCE, OmniToolModules.MODULE_FORGE_HAMMER)
                            .maxStackSize(1)
                            .rendersHUD()
                            .addConfig(ModuleBooleanConfig.create(PortableProcessingModule.ALLOW_ELECTROLYTIC_FILL, false))
            ));
    public static final DeferredItem<Item> MODULE_FORGE_HAMMER =
            ITEMS.register("module_forge_hammer_unit", () -> IModuleHelper.INSTANCE.createModuleItem(
                    () -> FORGE_HAMMER_UNIT,
                    new Item.Properties().rarity(Rarity.RARE)
            ));

    // 7. Precision Assembly Unit (Create)
    public static final DeferredHolder<ModuleData<?>, ModuleData<PortableProcessingModule>> PRECISION_ASSEMBLY_UNIT =
            MODULES.register("precision_assembly_unit", () -> new ModuleData<>(
                    ModuleDataBuilder.<PortableProcessingModule>custom(m -> PortableProcessingModule.INSTANCE, OmniToolModules.MODULE_PRECISION_ASSEMBLY)
                            .maxStackSize(1)
                            .rendersHUD()
                            .addConfig(ModuleBooleanConfig.create(PortableProcessingModule.ALLOW_ELECTROLYTIC_FILL, false))
            ));
    public static final DeferredItem<Item> MODULE_PRECISION_ASSEMBLY =
            ITEMS.register("module_precision_assembly_unit", () -> IModuleHelper.INSTANCE.createModuleItem(
                    () -> PRECISION_ASSEMBLY_UNIT,
                    new Item.Properties().rarity(Rarity.RARE)
            ));

    // 8. Laser Interaction Unit (max 4 -> +2 / +3 / +4 / +5 reach)
    public static final DeferredHolder<ModuleData<?>, ModuleData<MarkerModule>> LASER_INTERACTION_UNIT =
            registerModule("laser_interaction_unit", () -> OmniToolModules.MODULE_LASER_INTERACTION, 4);
    public static final DeferredItem<Item> MODULE_LASER_INTERACTION =
            registerModuleItem("module_laser_interaction_unit", LASER_INTERACTION_UNIT, Rarity.RARE);

    // 9. Projection Assist Unit (Create / IP)
    public static final DeferredHolder<ModuleData<?>, ModuleData<MarkerModule>> PROJECTION_ASSIST_UNIT =
            registerModule("projection_assist_unit", () -> OmniToolModules.MODULE_PROJECTION_ASSIST, 1);
    public static final DeferredItem<Item> MODULE_PROJECTION_ASSIST =
            registerModuleItem("module_projection_assist_unit", PROJECTION_ASSIST_UNIT, Rarity.EPIC);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> OMNI_TOOL_TAB = CREATIVE_TABS.register(
            "main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.mekanismomnitool"))
                    .icon(() -> MODULE_CONFIG_CARD.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(MODULE_CONFIG_CARD.get());
                        output.accept(MODULE_PIPETTE.get());
                        output.accept(MODULE_QUANTUM_EXTRACTION.get());
                        if (ModList.get().isLoaded("oritech")) {
                            output.accept(MODULE_PARTICLE_LAUNCHER.get());
                        }
                        if (ModList.get().isLoaded("create")) {
                            output.accept(MODULE_MIXER.get());
                            output.accept(MODULE_PRECISION_ASSEMBLY.get());
                        }
                        if (ModList.get().isLoaded("create") || ModList.get().isLoaded("immersiveengineering")) {
                            output.accept(MODULE_FORGE_HAMMER.get());
                        }
                        output.accept(MODULE_LASER_INTERACTION.get());
                        if (ModList.get().isLoaded("create") || ModList.get().isLoaded("immersivepetroleum")) {
                            output.accept(MODULE_PROJECTION_ASSIST.get());
                        }
                    })
                    .build()
    );

    private OmniToolModules() {}

    /**
     * Returns true ONLY if the Meka-Tool's currently active chemical tank module explicitly allows
     * Mekanism's helmet Electrolytic Breathing Unit to push Hydrogen into it (default: false).
     */
    public static boolean isElectrolyticFillAllowed(ItemStack stack) {
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container == null) {
            return false;
        }
        return switch (OmniToolStateHelper.getActiveMode(stack)) {
            case PIPETTE -> {
                IModule<PipetteModule> m = container.get(PIPETTE_UNIT);
                yield m != null && m.getBooleanConfigOrFalse(PipetteModule.ALLOW_ELECTROLYTIC_FILL);
            }
            case PORTABLE_MIXER -> {
                IModule<PortableProcessingModule> m = container.get(MIXER_UNIT);
                yield m != null && m.getBooleanConfigOrFalse(PortableProcessingModule.ALLOW_ELECTROLYTIC_FILL);
            }
            case PORTABLE_FORGE_HAMMER -> {
                IModule<PortableProcessingModule> m = container.get(FORGE_HAMMER_UNIT);
                yield m != null && m.getBooleanConfigOrFalse(PortableProcessingModule.ALLOW_ELECTROLYTIC_FILL);
            }
            case PORTABLE_SEQUENCER -> {
                IModule<PortableProcessingModule> m = container.get(PRECISION_ASSEMBLY_UNIT);
                yield m != null && m.getBooleanConfigOrFalse(PortableProcessingModule.ALLOW_ELECTROLYTIC_FILL);
            }
            default -> false;
        };
    }

    private static DeferredHolder<ModuleData<?>, ModuleData<MarkerModule>> registerModule(
            String name,
            java.util.function.Supplier<DeferredItem<Item>> itemSupplier,
            int maxStack
    ) {
        return MODULES.register(name, () -> new ModuleData<>(
                ModuleDataBuilder.<MarkerModule>custom(module -> MarkerModule.INSTANCE, itemSupplier.get())
                        .maxStackSize(maxStack)
        ));
    }

    private static DeferredItem<Item> registerModuleItem(
            String name,
            DeferredHolder<ModuleData<?>, ModuleData<MarkerModule>> moduleData,
            Rarity rarity
    ) {
        return ITEMS.register(name, () -> IModuleHelper.INSTANCE.createModuleItem(
                () -> moduleData,
                new Item.Properties().rarity(rarity)
        ));
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
        MODULES.register(modEventBus);
        CREATIVE_TABS.register(modEventBus);
        modEventBus.addListener(OmniToolModules::onInterModEnqueue);
        modEventBus.addListener(PipetteItemHandlers::registerCapabilities);
        if (FMLEnvironment.dist.isClient()) {
            PipetteClientDecorations.registerClientListeners(modEventBus);
        }
    }

    @SuppressWarnings("unchecked")
    private static void onInterModEnqueue(InterModEnqueueEvent event) {
        List<Holder<ModuleData<?>>> supported = new ArrayList<>();
        supported.add(CONFIG_CARD_UNIT);
        supported.add(PIPETTE_UNIT);
        supported.add(QUANTUM_EXTRACTION_UNIT);
        if (ModList.get().isLoaded("oritech")) {
            supported.add(PARTICLE_LAUNCHER_UNIT);
        }
        if (ModList.get().isLoaded("create")) {
            supported.add(MIXER_UNIT);
            supported.add(PRECISION_ASSEMBLY_UNIT);
        }
        if (ModList.get().isLoaded("create") || ModList.get().isLoaded("immersiveengineering")) {
            supported.add(FORGE_HAMMER_UNIT);
        }
        supported.add(LASER_INTERACTION_UNIT);
        // Allow installing Mekanism's Radiation Shielding Unit directly on Meka-Tool (also updates its "Supported:" tooltip!)
        supported.add(MekanismModules.RADIATION_SHIELDING_UNIT);
        if (ModList.get().isLoaded("create") || ModList.get().isLoaded("immersivepetroleum")) {
            supported.add(PROJECTION_ASSIST_UNIT);
        }
        MekanismIMC.addMekaToolModules(supported.toArray(new Holder[0]));
    }
}
