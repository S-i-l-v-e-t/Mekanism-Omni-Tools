package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData;
import mekanism.api.radial.RadialData;
import mekanism.api.radial.mode.IRadialMode;
import mekanism.api.text.EnumColor;
import mekanism.client.gui.GuiRadialSelector;
import mekanism.common.content.gear.mekatool.ModuleExcavationEscalationUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Client-only native Mekanism GuiRadialSelector wheel for toggling Quantum Extraction ON / OFF.
 * Opened via LAlt + Mekanism radial key while in QUANTUM_EXTRACTION mode.
 * Never referenced directly from dedicated server code.
 */
public final class QuantumToggleRadialCompat {
    public static final ResourceLocation QUANTUM_WHEEL_ID =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "quantum_toggle_wheel");

    private static final ResourceLocation ICON_OFF = ModuleExcavationEscalationUnit.ExcavationMode.OFF.icon();
    private static final ResourceLocation ICON_NETWORK = ModuleExcavationEscalationUnit.ExcavationMode.NORMAL.icon();
    private static final ResourceLocation ICON_INVENTORY = ModuleExcavationEscalationUnit.ExcavationMode.FAST.icon();

    private static final List<ToggleMode> MODES = List.of(
            new ToggleMode(QuantumExtractionData.MODE_OFF, "radial.mekanismomnitool.quantum_off", ICON_OFF, EnumColor.GRAY),
            new ToggleMode(QuantumExtractionData.MODE_STORAGE_NETWORK, "radial.mekanismomnitool.quantum_storage_network", ICON_NETWORK, EnumColor.BRIGHT_GREEN),
            new ToggleMode(QuantumExtractionData.MODE_INVENTORY, "radial.mekanismomnitool.quantum_inventory", ICON_INVENTORY, EnumColor.AQUA)
    );

    private static final RadialData<ToggleMode> RADIAL_DATA = new ToggleRadialData(MODES);

    private QuantumToggleRadialCompat() {}

    public static void open(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        mc.setScreen(new GuiRadialSelector(EquipmentSlot.MAINHAND, RADIAL_DATA, () -> mc.player));
    }

    public static boolean isQuantumRadialData(RadialData<?> data) {
        return data != null && QUANTUM_WHEEL_ID.equals(data.getIdentifier());
    }

    @Nullable
    public static <M extends IRadialMode> M getMode(ItemStack stack, RadialData<M> data) {
        QuantumExtractionData d = stack.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        for (M m : data.getModes()) {
            if (m instanceof ToggleMode tm && tm.mode == d.mode()) {
                return m;
            }
        }
        return data.getModes().isEmpty() ? null : data.getModes().get(0);
    }

    public record ToggleMode(int mode, String langKey, ResourceLocation icon, EnumColor color) implements IRadialMode {
        @NotNull
        @Override
        public Component sliceName() {
            return Component.translatable(langKey);
        }
    }

    private static final class ToggleRadialData extends RadialData<ToggleMode> {
        private final List<ToggleMode> modes;

        ToggleRadialData(List<ToggleMode> modes) {
            super(QUANTUM_WHEEL_ID);
            this.modes = modes;
        }

        @Override
        public List<ToggleMode> getModes() {
            return modes;
        }

        @Override
        public int tryGetNetworkRepresentation(IRadialMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public int getNetworkRepresentation(ToggleMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public ToggleMode fromNetworkRepresentation(int networkRepresentation) {
            if (networkRepresentation < 0 || networkRepresentation >= modes.size()) {
                return null;
            }
            return modes.get(networkRepresentation);
        }
    }
}
