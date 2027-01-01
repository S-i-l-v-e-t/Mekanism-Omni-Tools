package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import mekanism.api.radial.RadialData;
import mekanism.api.radial.mode.IRadialMode;
import mekanism.api.text.EnumColor;
import mekanism.client.gui.GuiRadialSelector;
import mekanism.common.item.ItemConfigurator;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Client-only native Mekanism GuiRadialSelector wheel for choosing Pipette auto-conversion priority
 * (Fluid First / Gas First). Opened via Secondary Modifier + Mekanism radial key while in PIPETTE
 * mode and Auto Gas-Fluid Conversion is enabled.
 * Never referenced directly from dedicated server code.
 */
public final class PipettePriorityRadialCompat {
    public static final ResourceLocation PIPETTE_PRIORITY_WHEEL_ID =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "pipette_priority_wheel");

    private static final List<PriorityMode> MODES = List.of(
            new PriorityMode(false, "radial.mekanismomnitool.pipette_fluid_first",
                    ItemConfigurator.ConfiguratorMode.CONFIGURATE_FLUIDS.icon(), EnumColor.AQUA),
            new PriorityMode(true, "radial.mekanismomnitool.pipette_gas_first",
                    ItemConfigurator.ConfiguratorMode.CONFIGURATE_CHEMICALS.icon(), EnumColor.YELLOW)
    );

    private static final RadialData<PriorityMode> RADIAL_DATA = new PriorityRadialData(MODES);

    private PipettePriorityRadialCompat() {}

    public static boolean canOpen(ItemStack stack) {
        return OmniToolModules.PipetteModule.isAutoConvertEnabled(stack);
    }

    public static void open(Minecraft mc, ItemStack stack) {
        if (mc.player == null || !canOpen(stack)) {
            return;
        }
        mc.setScreen(new GuiRadialSelector(EquipmentSlot.MAINHAND, RADIAL_DATA, () -> mc.player));
    }

    public static boolean isPipettePriorityRadialData(RadialData<?> data) {
        return data != null && PIPETTE_PRIORITY_WHEEL_ID.equals(data.getIdentifier());
    }

    @Nullable
    public static <M extends IRadialMode> M getMode(ItemStack stack, RadialData<M> data) {
        boolean preferGas = stack.getOrDefault(ModDataComponents.PIPETTE_PREFER_GAS.get(), false);
        for (M m : data.getModes()) {
            if (m instanceof PriorityMode pm && pm.preferGas == preferGas) {
                return m;
            }
        }
        return data.getModes().isEmpty() ? null : data.getModes().get(0);
    }

    public record PriorityMode(boolean preferGas, String langKey, ResourceLocation icon, EnumColor color) implements IRadialMode {
        @NotNull
        @Override
        public Component sliceName() {
            return Component.translatable(langKey);
        }
    }

    private static final class PriorityRadialData extends RadialData<PriorityMode> {
        private final List<PriorityMode> modes;

        PriorityRadialData(List<PriorityMode> modes) {
            super(PIPETTE_PRIORITY_WHEEL_ID);
            this.modes = modes;
        }

        @Override
        public List<PriorityMode> getModes() {
            return modes;
        }

        @Override
        public int tryGetNetworkRepresentation(IRadialMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public int getNetworkRepresentation(PriorityMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public PriorityMode fromNetworkRepresentation(int networkRepresentation) {
            if (networkRepresentation < 0 || networkRepresentation >= modes.size()) {
                return null;
            }
            return modes.get(networkRepresentation);
        }
    }
}
