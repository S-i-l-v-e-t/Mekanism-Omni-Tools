package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.core.config.OmniToolClientConfig;
import icu.silvet.mekanismomnitool.core.mode.HarvestMode;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolState;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.mode.VeinMode;
import mekanism.api.gear.IModule;
import mekanism.api.gear.IModuleContainer;
import mekanism.api.gear.IModuleHelper;
import mekanism.api.radial.RadialData;
import mekanism.api.radial.mode.IRadialMode;
import mekanism.api.radial.mode.NestedRadialMode;
import mekanism.api.text.EnumColor;
import mekanism.common.content.gear.IRadialModuleContainerItem;
import mekanism.common.content.gear.mekatool.ModuleExcavationEscalationUnit;
import mekanism.common.content.gear.mekatool.ModuleVeinMiningUnit;
import mekanism.common.item.ItemConfigurator;
import mekanism.common.lib.radial.data.NestingRadialData;
import mekanism.common.registries.MekanismModules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * Integrates Omni-Tool entries directly into Mekanism's NATIVE Meka-Tool radial wheel UI:
 * - Overrides RadialData network representation methods so server-side selection actually works!
 * - Replaces Mekanism's boolean-only Vein Mining menu with a single Vein Mode menu containing OFF.
 * - Uses clean 32bpp ARGB gui/radial/ icons for IE, Create, AE2, Oritech, Silk Touch, and Fortune.
 * - Reuses Mekanism's ConfiguratorMode icons/names/colors and OFF icon directly.
 * - Shows Harvest Mode only when Silk Touch / Fortune unit is installed and syncs real module state.
 * - Shows Interaction Mode ONLY when at least one corresponding unit is installed on this tool.
 */
public final class MekanismRadialCompat {
    private static final ResourceLocation ICON_OFF = ModuleExcavationEscalationUnit.ExcavationMode.OFF.icon();
    private static final ResourceLocation ICON_VEIN_NORMAL = ResourceLocation.fromNamespaceAndPath("mekanism", "gui/radial/vein_normal.png");
    private static final ResourceLocation ICON_VEIN_EXTENDED = ResourceLocation.fromNamespaceAndPath("mekanism", "gui/radial/vein_extended.png");

    private static final ResourceLocation ICON_SILK = radialIcon("mek_silk_touch.png");
    private static final ResourceLocation ICON_FORTUNE = radialIcon("mek_fortune.png");
    private static final ResourceLocation ICON_IE_HAMMER = radialIcon("ie_hammer.png");
    private static final ResourceLocation ICON_IE_SCREWDRIVER = radialIcon("ie_screwdriver.png");
    private static final ResourceLocation ICON_CREATE_WRENCH = radialIcon("create_wrench.png");
    private static final ResourceLocation ICON_AE2_NETWORK_TOOL = radialIcon("ae2_network_tool.png");
    private static final ResourceLocation ICON_AE2_MEMORY_CARD = radialIcon("ae2_memory_card.png");
    private static final ResourceLocation ICON_MEK_FARMING = radialIcon("mek_farming.png");
    private static final ResourceLocation ICON_MEK_SHEARING = radialIcon("mek_shearing.png");
    private static final ResourceLocation ICON_MEK_TELEPORTATION = radialIcon("mek_teleportation.png");
    private static final ResourceLocation ICON_UNIT_CONFIG_CARD = radialIcon("module_config_card_unit.png");
    private static final ResourceLocation ICON_UNIT_PIPETTE = radialIcon("module_pipette_unit.png");
    private static final ResourceLocation ICON_UNIT_QUANTUM = radialIcon("module_quantum_extraction_unit.png");
    private static final ResourceLocation ICON_UNIT_PARTICLE = radialIcon("module_particle_launcher_unit.png");
    private static final ResourceLocation ICON_UNIT_MIXER = radialIcon("module_mixer_unit.png");
    private static final ResourceLocation ICON_UNIT_FORGE_HAMMER = radialIcon("module_forge_hammer_unit.png");
    private static final ResourceLocation ICON_UNIT_PRECISION = radialIcon("module_precision_assembly_unit.png");
    private static final ResourceLocation ICON_UNIT_PROJECTION = radialIcon("module_projection_assist_unit.png");
    private static final ResourceLocation ICON_ORITECH_TARGET = radialIcon("oritech_target.png");
    private static final ResourceLocation ICON_MEK_CONFIG_CARD = radialIcon("mek_config_card.png");
    private static final ResourceLocation ICON_CREATE_CLIPBOARD = radialIcon("create_clipboard.png");
    private static final ResourceLocation ICON_ORITECH_LASER = radialIcon("oritech_laser.png");

    public static final ResourceLocation ID_HARVEST = motId("harvest_mode");
    public static final ResourceLocation ID_WRENCH = motId("wrench_mode");
    public static final ResourceLocation ID_VEIN = motId("vein_mode");
    public static final ResourceLocation ID_INTERACTION = motId("interaction_mode");

    private static final RadialData<VeinRadialMode> VEIN_DATA = new SimpleListRadialData<>(
            ID_VEIN,
            List.of(
                    new VeinRadialMode(VeinMode.OFF, ICON_OFF, EnumColor.GRAY),
                    new VeinRadialMode(VeinMode.NORMAL, ICON_VEIN_NORMAL, EnumColor.BRIGHT_GREEN),
                    new VeinRadialMode(VeinMode.EXTENDED, ICON_VEIN_EXTENDED, EnumColor.PINK)
            )
    );

    private MekanismRadialCompat() {}

    private static ResourceLocation motId(String path) {
        return ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, path);
    }

    private static ResourceLocation radialIcon(String file) {
        return ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "gui/radial/" + file);
    }

    /**
     * Resolves a marker radial icon ResourceLocation to the real in-game ItemStack for 3D model rendering
     * inside Mekanism's GuiRadialSelector. Zero hard dependency on optional mod item classes!
     */
    public static ItemStack resolveRealItemIcon(ResourceLocation texture) {
        ResourceLocation itemId = null;
        if (ICON_CREATE_WRENCH.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("create", "wrench");
        } else if (ICON_AE2_NETWORK_TOOL.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("ae2", "network_tool");
        } else if (ICON_AE2_MEMORY_CARD.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("ae2", "memory_card");
        } else if (ICON_IE_HAMMER.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("immersiveengineering", "hammer");
        } else if (ICON_IE_SCREWDRIVER.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("immersiveengineering", "screwdriver");
        } else if (ICON_ORITECH_TARGET.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("oritech", "target_designator");
        } else if (ICON_ORITECH_LASER.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("oritech", "laser_arm_block");
        } else if (ICON_MEK_CONFIG_CARD.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("mekanism", "configuration_card");
        } else if (ICON_CREATE_CLIPBOARD.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("create", "clipboard");
        } else if (ICON_MEK_FARMING.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("mekanism", "module_farming_unit");
        } else if (ICON_MEK_SHEARING.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("mekanism", "module_shearing_unit");
        } else if (ICON_MEK_TELEPORTATION.equals(texture)) {
            itemId = ResourceLocation.fromNamespaceAndPath("mekanism", "module_teleportation_unit");
        }
        if (itemId == null) {
            return ItemStack.EMPTY;
        }
        Item item = BuiltInRegistries.ITEM.get(itemId);
        return (item != null && item != Items.AIR) ? item.getDefaultInstance() : ItemStack.EMPTY;
    }

    private static boolean useDynamicRootIcons() {
        try {
            return OmniToolClientConfig.DYNAMIC_RADIAL_ICONS.get();
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    private static ItemConfigurator.ConfiguratorMode asConfiguratorMode(InteractionMode mode) {
        return mode.isMekConfiguratorMode() ? MekanismCompat.toConfiguratorMode(mode) : null;
    }

    private static ResourceLocation iconForInteraction(InteractionMode mode) {
        ItemConfigurator.ConfiguratorMode cfg = asConfiguratorMode(mode);
        if (cfg != null) {
            return cfg.icon();
        }
        return switch (mode) {
            case NONE -> ICON_OFF;
            case WRENCH_IE_HAMMER -> ICON_IE_HAMMER;
            case WRENCH_IE_SCREWDRIVER -> ICON_IE_SCREWDRIVER;
            case WRENCH_CREATE -> ICON_CREATE_WRENCH;
            case WRENCH_AE2_NET_STATUS -> ICON_AE2_NETWORK_TOOL;
            case MEK_FARMING -> ICON_MEK_FARMING;
            case MEK_SHEARING -> ICON_MEK_SHEARING;
            case MEK_TELEPORTATION -> ICON_MEK_TELEPORTATION;
            case CONFIG_CARD -> ICON_UNIT_CONFIG_CARD;
            case PIPETTE -> ICON_UNIT_PIPETTE;
            case QUANTUM_EXTRACTION -> ICON_UNIT_QUANTUM;
            case PARTICLE_LAUNCHER -> ICON_UNIT_PARTICLE;
            case PORTABLE_MIXER -> ICON_UNIT_MIXER;
            case PORTABLE_FORGE_HAMMER -> ICON_UNIT_FORGE_HAMMER;
            case PORTABLE_SEQUENCER -> ICON_UNIT_PRECISION;
            case PROJECTION_ASSIST -> ICON_UNIT_PROJECTION;
            default -> ICON_AE2_MEMORY_CARD;
        };
    }

    private static EnumColor colorForInteraction(InteractionMode mode) {
        ItemConfigurator.ConfiguratorMode cfg = asConfiguratorMode(mode);
        if (cfg != null) {
            return cfg.color();
        }
        return switch (mode) {
            case WRENCH_IE_HAMMER, WRENCH_IE_SCREWDRIVER -> EnumColor.ORANGE;
            case WRENCH_CREATE -> EnumColor.YELLOW;
            case WRENCH_AE2_NET_STATUS -> EnumColor.PURPLE;
            default -> EnumColor.BRIGHT_GREEN;
        };
    }

    private static Component labelForInteraction(InteractionMode mode) {
        ItemConfigurator.ConfiguratorMode cfg = asConfiguratorMode(mode);
        if (cfg != null) {
            return cfg.sliceName();
        }
        return Component.translatable(mode.getTranslationKey());
    }

    private static RadialData<InteractionRadialMode> buildWrenchData() {
        List<InteractionRadialMode> modes = new ArrayList<>();
        for (InteractionMode mode : InteractionMode.getAvailableByCategory(InteractionMode.Category.WRENCH)) {
            modes.add(new InteractionRadialMode(mode, iconForInteraction(mode), colorForInteraction(mode), labelForInteraction(mode)));
        }
        return new SimpleListRadialData<>(ID_WRENCH, modes);
    }

    private static RadialData<InteractionRadialMode> buildInstalledInteractionData(ItemStack stack) {
        List<InteractionRadialMode> installedModes = new ArrayList<>();
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        for (InteractionMode mode : InteractionMode.getAvailableByCategory(InteractionMode.Category.INTERACTION)) {
            boolean installed = switch (mode) {
                case MEK_FARMING -> container != null && container.has(MekanismModules.FARMING_UNIT);
                case MEK_SHEARING -> container != null && container.has(MekanismModules.SHEARING_UNIT);
                case MEK_TELEPORTATION -> container != null && container.has(MekanismModules.TELEPORTATION_UNIT);
                case CONFIG_CARD -> container != null && container.hasEnabled(OmniToolModules.CONFIG_CARD_UNIT);
                case PIPETTE -> container != null && container.hasEnabled(OmniToolModules.PIPETTE_UNIT);
                case QUANTUM_EXTRACTION -> container != null && container.hasEnabled(OmniToolModules.QUANTUM_EXTRACTION_UNIT);
                case PARTICLE_LAUNCHER -> container != null && container.hasEnabled(OmniToolModules.PARTICLE_LAUNCHER_UNIT);
                case PORTABLE_MIXER -> container != null && container.hasEnabled(OmniToolModules.MIXER_UNIT);
                case PORTABLE_FORGE_HAMMER -> container != null && container.hasEnabled(OmniToolModules.FORGE_HAMMER_UNIT);
                case PORTABLE_SEQUENCER -> container != null && container.hasEnabled(OmniToolModules.PRECISION_ASSEMBLY_UNIT);
                case PROJECTION_ASSIST -> container != null && container.hasEnabled(OmniToolModules.PROJECTION_ASSIST_UNIT);
                default -> OmniToolStateHelper.isInteractionUnitInstalled(stack, mode);
            };
            if (installed) {
                installedModes.add(new InteractionRadialMode(mode, iconForInteraction(mode), colorForInteraction(mode), labelForInteraction(mode)));
            }
        }
        // Only show Interaction submenu if at least one interaction unit is actually installed; prepend OFF option
        if (installedModes.isEmpty()) {
            return new SimpleListRadialData<>(ID_INTERACTION, List.of());
        }
        List<InteractionRadialMode> modes = new ArrayList<>(installedModes.size() + 1);
        modes.add(new InteractionRadialMode(InteractionMode.NONE, ICON_OFF, EnumColor.GRAY, Component.translatable("harvest.mekanismomnitool.off")));
        modes.addAll(installedModes);
        return new SimpleListRadialData<>(ID_INTERACTION, modes);
    }

    private static RadialData<HarvestRadialMode> buildHarvestData(ItemStack stack) {
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container == null) {
            return null;
        }
        boolean hasSilk = container.has(MekanismModules.SILK_TOUCH_UNIT);
        boolean hasFortune = container.has(MekanismModules.FORTUNE_UNIT);
        if (!hasSilk && !hasFortune) {
            return null;
        }
        List<HarvestRadialMode> modes = new ArrayList<>();
        modes.add(new HarvestRadialMode(HarvestMode.OFF, ICON_OFF, EnumColor.GRAY));
        if (hasSilk) {
            modes.add(new HarvestRadialMode(HarvestMode.SILK_TOUCH, ICON_SILK, EnumColor.AQUA));
        }
        if (hasFortune) {
            modes.add(new HarvestRadialMode(HarvestMode.FORTUNE, ICON_FORTUNE, EnumColor.BRIGHT_GREEN));
        }
        return new SimpleListRadialData<>(ID_HARVEST, modes);
    }

    private static HarvestMode getActiveHarvestMode(ItemStack stack) {
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container != null) {
            if (container.hasEnabled(MekanismModules.SILK_TOUCH_UNIT)) {
                return HarvestMode.SILK_TOUCH;
            }
            if (container.hasEnabled(MekanismModules.FORTUNE_UNIT)) {
                return HarvestMode.FORTUNE;
            }
            return HarvestMode.OFF;
        }
        return OmniToolStateHelper.getState(stack).getHarvestMode();
    }

    private static boolean isOriginalVeinEntry(NestedRadialMode entry) {
        if (entry == null || entry.nestedData() == null) {
            return false;
        }
        String path = entry.nestedData().getIdentifier().getPath();
        return path.contains("vein");
    }

    /**
     * Merges Omni-Tool entries into Meka-Tool's native radial wheel.
     * Replaces Mekanism's boolean-only Vein Mining entry with our Vein Mode (which includes OFF).
     */
    public static RadialData<?> augmentRadialData(IRadialModuleContainerItem containerItem, ItemStack stack, ResourceLocation rootId, RadialData<?> original) {
        List<NestedRadialMode> entries = new ArrayList<>();
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        boolean hasVeinUnit = container != null && container.has(MekanismModules.VEIN_MINING_UNIT);
        boolean dynamicIcons = useDynamicRootIcons();

        if (original instanceof NestingRadialData nesting) {
            for (NestedRadialMode mode : nesting.getModes()) {
                if (hasVeinUnit && isOriginalVeinEntry(mode)) {
                    // Replaced below by VEIN_DATA containing OFF
                    continue;
                }
                if (dynamicIcons && mode.hasNestedData()) {
                    IRadialMode currentSub = containerItem.getMode(stack, mode.nestedData());
                    if (currentSub != null && currentSub.icon() != null) {
                        entries.add(new NestedRadialMode(mode.nestedData(), mode.sliceName(), currentSub.icon(), mode.color()));
                        continue;
                    }
                }
                entries.add(mode);
            }
        } else if (original != null) {
            String path = original.getIdentifier().getPath();
            if (!(hasVeinUnit && path.contains("vein"))) {
                entries.add(new NestedRadialMode(original, Component.literal("Meka-Tool"), ICON_SILK, EnumColor.AQUA));
            }
        }

        // Vein Mode (single entry, WITH OFF) when Vein Mining Unit is installed
        if (hasVeinUnit) {
            ResourceLocation veinIcon = ICON_VEIN_NORMAL;
            if (dynamicIcons) {
                veinIcon = switch (OmniToolStateHelper.getState(stack).getVeinMode()) {
                    case OFF -> ICON_OFF;
                    case NORMAL -> ICON_VEIN_NORMAL;
                    case EXTENDED, EXTENDED_DIAG -> ICON_VEIN_EXTENDED;
                };
            }
            entries.add(new NestedRadialMode(
                    VEIN_DATA,
                    Component.translatable("radial.mekanismomnitool.vein_mode"),
                    veinIcon,
                    EnumColor.BRIGHT_GREEN
            ));
        }

        // Harvest Mode: only shown when Silk Touch or Fortune unit is installed
        RadialData<HarvestRadialMode> harvestData = buildHarvestData(stack);
        if (harvestData != null) {
            ResourceLocation harvestIcon = ICON_SILK;
            if (dynamicIcons) {
                harvestIcon = switch (getActiveHarvestMode(stack)) {
                    case SILK_TOUCH -> ICON_SILK;
                    case FORTUNE -> ICON_FORTUNE;
                    case OFF -> ICON_OFF;
                };
            }
            entries.add(new NestedRadialMode(
                    harvestData,
                    Component.translatable("radial.mekanismomnitool.harvest_mode"),
                    harvestIcon,
                    EnumColor.AQUA
            ));
        }

        // Wrench Mode: always available (built-in Configurator + IE hammer, plus loaded compat wrenches)
        ResourceLocation wrenchIcon = ItemConfigurator.ConfiguratorMode.WRENCH.icon();
        if (dynamicIcons) {
            InteractionMode activeMode = OmniToolStateHelper.getActiveMode(stack);
            if (activeMode.isWrenchMode()) {
                wrenchIcon = iconForInteraction(activeMode);
            }
        }
        entries.add(new NestedRadialMode(
                buildWrenchData(),
                Component.translatable("radial.mekanismomnitool.wrench_mode"),
                wrenchIcon,
                EnumColor.INDIGO
        ));

        // Interaction Mode: ONLY shown if at least one interaction unit is actually installed
        RadialData<InteractionRadialMode> interactionData = buildInstalledInteractionData(stack);
        if (!interactionData.getModes().isEmpty()) {
            ResourceLocation interactionIcon = ICON_OFF;
            if (dynamicIcons) {
                InteractionMode activeMode = OmniToolStateHelper.getActiveMode(stack);
                if (activeMode.getCategory() == InteractionMode.Category.INTERACTION) {
                    interactionIcon = iconForInteraction(activeMode);
                }
            }
            entries.add(new NestedRadialMode(
                    interactionData,
                    Component.translatable("radial.mekanismomnitool.interaction_mode"),
                    interactionIcon,
                    EnumColor.YELLOW
            ));
        }

        return new NestingRadialData(rootId, entries);
    }

    public static boolean isOmniRadialData(RadialData<?> data) {
        if (data == null) {
            return false;
        }
        ResourceLocation id = data.getIdentifier();
        return ID_HARVEST.equals(id) || ID_WRENCH.equals(id) || ID_VEIN.equals(id) || ID_INTERACTION.equals(id);
    }

    public static <M extends IRadialMode> M getMode(ItemStack stack, RadialData<M> data) {
        OmniToolState state = OmniToolStateHelper.getState(stack);
        ResourceLocation id = data.getIdentifier();
        if (ID_HARVEST.equals(id)) {
            HarvestMode active = getActiveHarvestMode(stack);
            for (M m : data.getModes()) {
                if (m instanceof HarvestRadialMode hm && hm.mode == active) {
                    return m;
                }
            }
        } else if (ID_VEIN.equals(id)) {
            VeinMode active = state.getVeinMode();
            for (M m : data.getModes()) {
                if (m instanceof VeinRadialMode vm && vm.mode == active) {
                    return m;
                }
            }
        } else if (ID_WRENCH.equals(id) || ID_INTERACTION.equals(id)) {
            InteractionMode active = state.getActiveMode();
            for (M m : data.getModes()) {
                if (m instanceof InteractionRadialMode im && im.mode == active) {
                    return m;
                }
            }
        }
        return null;
    }

    public static <M extends IRadialMode> boolean setMode(ItemStack stack, Player player, RadialData<M> data, M mode) {
        ResourceLocation id = data.getIdentifier();
        if (ID_HARVEST.equals(id) && mode instanceof HarvestRadialMode hm) {
            OmniToolStateHelper.setHarvestMode(stack, hm.mode);
            syncHarvestModuleState(stack, player, hm.mode);
            return true;
        }
        if (ID_VEIN.equals(id) && mode instanceof VeinRadialMode vm) {
            OmniToolStateHelper.setVeinMode(stack, vm.mode);
            syncVeinExtendedConfig(stack, player, vm.mode);
            return true;
        }
        if ((ID_WRENCH.equals(id) || ID_INTERACTION.equals(id)) && mode instanceof InteractionRadialMode im) {
            OmniToolStateHelper.selectInteractionMode(stack, im.mode);
            syncMekRightClickUnits(stack, player, im.mode);
            return true;
        }
        return false;
    }

    /**
     * Reuses Mekanism's own ModuleVeinMiningUnit.EXTENDED_MODE boolean config so NORMAL only veins ores/veinable blocks
     * and EXTENDED veins any contiguous matching block.
     */
    private static void syncVeinExtendedConfig(ItemStack stack, Player player, VeinMode mode) {
        if (mode == VeinMode.OFF) {
            return;
        }
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container == null) {
            return;
        }
        IModule<ModuleVeinMiningUnit> vein = container.get(MekanismModules.VEIN_MINING_UNIT);
        if (vein == null) {
            return;
        }
        boolean wantExtended = (mode == VeinMode.EXTENDED || mode == VeinMode.EXTENDED_DIAG);
        var cfg = vein.getConfigOrThrow(ModuleVeinMiningUnit.EXTENDED_MODE);
        if (cfg.get() instanceof Boolean current && current != wantExtended) {
            container.replaceModuleConfig(
                    player.registryAccess(),
                    stack,
                    vein.getDataHolder(),
                    cfg.with(wantExtended)
            );
        }
    }

    private static void syncHarvestModuleState(ItemStack stack, Player player, HarvestMode mode) {
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container == null) {
            return;
        }
        boolean wantSilk = mode == HarvestMode.SILK_TOUCH;
        boolean wantFortune = mode == HarvestMode.FORTUNE;

        IModule<?> silk = container.get(MekanismModules.SILK_TOUCH_UNIT);
        if (silk != null && silk.isEnabled() != wantSilk) {
            silk.toggleEnabled(container, stack, player, Component.translatable(HarvestMode.SILK_TOUCH.getTranslationKey()));
        }

        container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container == null) {
            return;
        }
        IModule<?> fortune = container.get(MekanismModules.FORTUNE_UNIT);
        if (fortune != null && fortune.isEnabled() != wantFortune) {
            fortune.toggleEnabled(container, stack, player, Component.translatable(HarvestMode.FORTUNE.getTranslationKey()));
        }
    }

    /**
     * Enforces strict mutual exclusion across Mekanism's built-in right-click units (Farming, Shearing, Teleportation)
     * whenever the active Omni-Tool interaction mode changes.
     */
    private static void syncMekRightClickUnits(ItemStack stack, Player player, InteractionMode active) {
        toggleUnitTo(stack, player, MekanismModules.FARMING_UNIT, active == InteractionMode.MEK_FARMING);
        toggleUnitTo(stack, player, MekanismModules.SHEARING_UNIT, active == InteractionMode.MEK_SHEARING);
        toggleUnitTo(stack, player, MekanismModules.TELEPORTATION_UNIT, active == InteractionMode.MEK_TELEPORTATION);
    }

    private static void toggleUnitTo(ItemStack stack, Player player, net.minecraft.core.Holder<mekanism.api.gear.ModuleData<?>> provider, boolean wantEnabled) {
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container == null) {
            return;
        }
        IModule<?> module = container.get(provider);
        if (module != null && module.isEnabled() != wantEnabled) {
            module.toggleEnabled(container, stack, player, Component.translatable(provider.value().getTranslationKey()));
        }
    }

    private record HarvestRadialMode(HarvestMode mode, ResourceLocation icon, EnumColor color) implements IRadialMode {
        @Override
        public Component sliceName() {
            return Component.translatable(mode.getTranslationKey());
        }
    }

    private record VeinRadialMode(VeinMode mode, ResourceLocation icon, EnumColor color) implements IRadialMode {
        @Override
        public Component sliceName() {
            return Component.translatable(mode.getTranslationKey());
        }
    }

    private record InteractionRadialMode(InteractionMode mode, ResourceLocation icon, EnumColor color, Component label) implements IRadialMode {
        @Override
        public Component sliceName() {
            return label;
        }
    }

    /**
     * RadialData implementation with proper network ID serialization so PacketRadialModeChange works on the server.
     */
    private static final class SimpleListRadialData<M extends IRadialMode> extends RadialData<M> {
        private final List<M> modes;

        SimpleListRadialData(ResourceLocation identifier, List<M> modes) {
            super(identifier);
            this.modes = modes;
        }

        @Override
        public List<M> getModes() {
            return modes;
        }

        @Override
        public int tryGetNetworkRepresentation(IRadialMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public int getNetworkRepresentation(M mode) {
            return modes.indexOf(mode);
        }

        @Override
        public M fromNetworkRepresentation(int networkRepresentation) {
            if (networkRepresentation < 0 || networkRepresentation >= modes.size()) {
                return null;
            }
            return modes.get(networkRepresentation);
        }
    }
}
