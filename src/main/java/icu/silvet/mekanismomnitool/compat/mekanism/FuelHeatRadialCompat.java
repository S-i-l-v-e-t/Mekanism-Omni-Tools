package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.core.unit.FuelTankData;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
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
 * Native Mekanism GuiRadialSelector wheel for choosing the shared Portable Processing heat mode:
 * NONE (0) / HEATED (1, Hydrogen) / SUPERHEATED (2, Ethylene).
 * Opened via LAlt + Mekanism radial key while in PORTABLE_MIXER or PORTABLE_FORGE_HAMMER mode.
 */
public final class FuelHeatRadialCompat {
    public static final ResourceLocation HEAT_WHEEL_ID =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "fuel_heat_wheel");

    private static final ResourceLocation ICON_OFF = ModuleExcavationEscalationUnit.ExcavationMode.OFF.icon();
    private static final ResourceLocation ICON_HEAT = ModuleExcavationEscalationUnit.ExcavationMode.FAST.icon();
    private static final ResourceLocation ICON_SUPER = ModuleExcavationEscalationUnit.ExcavationMode.EXTREME.icon();

    private static final List<HeatRadialMode> MODES = List.of(
            new HeatRadialMode(FuelTankData.HEAT_NONE, "radial.mekanismomnitool.heat_none", ICON_OFF, EnumColor.GRAY),
            new HeatRadialMode(FuelTankData.HEAT_HEATED, "radial.mekanismomnitool.heat_heated", ICON_HEAT, EnumColor.ORANGE),
            new HeatRadialMode(FuelTankData.HEAT_SUPERHEATED, "radial.mekanismomnitool.heat_superheated", ICON_SUPER, EnumColor.AQUA)
    );

    private static final RadialData<HeatRadialMode> RADIAL_DATA = new HeatRadialData(MODES);

    private FuelHeatRadialCompat() {}

    public static void open(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        mc.setScreen(new GuiRadialSelector(EquipmentSlot.MAINHAND, RADIAL_DATA, () -> mc.player));
    }

    public static boolean isHeatRadialData(RadialData<?> data) {
        return data != null && HEAT_WHEEL_ID.equals(data.getIdentifier());
    }

    @SuppressWarnings("unchecked")
    @Nullable
    public static <M extends IRadialMode> M getMode(ItemStack stack, RadialData<M> data) {
        FuelTankData d = stack.getOrDefault(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
        for (M m : data.getModes()) {
            if (m instanceof HeatRadialMode hrm && hrm.heatMode == d.heatMode()) {
                return m;
            }
        }
        return data.getModes().isEmpty() ? null : data.getModes().get(0);
    }

    public static <M extends IRadialMode> boolean setMode(ItemStack stack, Player player, RadialData<M> data, M mode) {
        if (!(mode instanceof HeatRadialMode hrm)) {
            return false;
        }
        FuelTankData d = stack.getOrDefault(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
        stack.set(ModDataComponents.FUEL_TANK.get(), d.withHeatMode(hrm.heatMode));
        return true;
    }

    public record HeatRadialMode(int heatMode, String langKey, ResourceLocation icon, EnumColor color) implements IRadialMode {
        @NotNull
        @Override
        public Component sliceName() {
            return Component.translatable(langKey);
        }
    }

    private static final class HeatRadialData extends RadialData<HeatRadialMode> {
        private final List<HeatRadialMode> modes;

        HeatRadialData(List<HeatRadialMode> modes) {
            super(HEAT_WHEEL_ID);
            this.modes = modes;
        }

        @Override
        public List<HeatRadialMode> getModes() {
            return modes;
        }

        @Override
        public int tryGetNetworkRepresentation(IRadialMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public int getNetworkRepresentation(HeatRadialMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public HeatRadialMode fromNetworkRepresentation(int networkRepresentation) {
            if (networkRepresentation < 0 || networkRepresentation >= modes.size()) {
                return null;
            }
            return modes.get(networkRepresentation);
        }
    }
}
