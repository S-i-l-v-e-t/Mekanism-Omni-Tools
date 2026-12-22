package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.ParticleLauncherData;
import mekanism.api.radial.RadialData;
import mekanism.api.radial.mode.IRadialMode;
import mekanism.api.text.EnumColor;
import mekanism.client.gui.GuiRadialSelector;
import mekanism.common.content.gear.mekatool.ModuleExcavationEscalationUnit.ExcavationMode;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Native Mekanism GuiRadialSelector wheel for selecting High-Energy Particle Launcher speed tiers (1..installedUnits,
 * 3000 m/s to 15000 m/s), opened via LAlt + Mekanism radial key while in PARTICLE_LAUNCHER mode.
 * Reuses Mekanism's exact GuiRadialSelector + PacketRadialModeChange + IRadialModuleContainerItemMixin!
 */
public final class ParticleSpeedRadialCompat {
    public static final ResourceLocation SPEED_WHEEL_ID =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "particle_speed_wheel");
    private static final ResourceLocation ICON =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "gui/radial/module_particle_launcher_unit.png");

    private ParticleSpeedRadialCompat() {}

    public static void open(Minecraft mc, ItemStack stack) {
        int units = ParticleAntimatterCompat.getInstalledUnits(stack);
        if (units <= 0 || mc.player == null) {
            return;
        }
        List<SpeedTierMode> modes = new ArrayList<>(units);
        for (int i = 1; i <= units; i++) {
            modes.add(new SpeedTierMode(i));
        }
        RadialData<SpeedTierMode> radialData = new SpeedRadialData(modes);
        mc.setScreen(new GuiRadialSelector(EquipmentSlot.MAINHAND, radialData, () -> mc.player));
    }

    public static boolean isRadialSelectorScreen(Object screen) {
        return screen instanceof GuiRadialSelector;
    }

    public static boolean isSpeedRadialData(RadialData<?> data) {
        return data != null && SPEED_WHEEL_ID.equals(data.getIdentifier());
    }

    @SuppressWarnings("unchecked")
    @Nullable
    public static <M extends IRadialMode> M getMode(ItemStack stack, RadialData<M> data) {
        int units = ParticleAntimatterCompat.getInstalledUnits(stack);
        if (units <= 0) {
            return null;
        }
        ParticleLauncherData pData = stack.getOrDefault(ModDataComponents.PARTICLE_LAUNCHER.get(), ParticleLauncherData.EMPTY);
        int activeTier = pData.effectiveTier(units);
        for (M mode : data.getModes()) {
            if (mode instanceof SpeedTierMode stm && stm.tier == activeTier) {
                return mode;
            }
        }
        return data.getModes().isEmpty() ? null : data.getModes().get(data.getModes().size() - 1);
    }

    public static <M extends IRadialMode> boolean setMode(ItemStack stack, Player player, RadialData<M> data, M mode) {
        if (!(mode instanceof SpeedTierMode stm)) {
            return false;
        }
        int units = ParticleAntimatterCompat.getInstalledUnits(stack);
        int clamped = Math.max(1, Math.min(Math.max(1, units), stm.tier));
        ParticleLauncherData pData = stack.getOrDefault(ModDataComponents.PARTICLE_LAUNCHER.get(), ParticleLauncherData.EMPTY);
        stack.set(ModDataComponents.PARTICLE_LAUNCHER.get(), pData.withSelectedTier(clamped));
        if (!player.level().isClientSide) {
            player.displayClientMessage(
                    Component.translatable("message.mekanismomnitool.particle.speed_set", clamped * 3000L, clamped),
                    true
            );
        }
        return true;
    }

    public record SpeedTierMode(int tier) implements IRadialMode {
        @NotNull
        @Override
        public Component sliceName() {
            return Component.translatable("radial.mekanismomnitool.particle_speed", tier * 3000L);
        }

        @NotNull
        @Override
        public ResourceLocation icon() {
            return switch (tier) {
                case 1 -> ExcavationMode.SLOW.icon();
                case 2 -> ExcavationMode.NORMAL.icon();
                case 3 -> ExcavationMode.FAST.icon();
                case 4 -> ExcavationMode.SUPER_FAST.icon();
                default -> ExcavationMode.EXTREME.icon();
            };
        }

        @Override
        public EnumColor color() {
            return switch (tier) {
                case 1 -> EnumColor.AQUA;
                case 2 -> EnumColor.BRIGHT_GREEN;
                case 3 -> EnumColor.YELLOW;
                case 4 -> EnumColor.ORANGE;
                default -> EnumColor.PINK;
            };
        }
    }

    private static final class SpeedRadialData extends RadialData<SpeedTierMode> {
        private final List<SpeedTierMode> modes;

        SpeedRadialData(List<SpeedTierMode> modes) {
            super(SPEED_WHEEL_ID);
            this.modes = modes;
        }

        @Override
        public List<SpeedTierMode> getModes() {
            return modes;
        }

        @Override
        public int tryGetNetworkRepresentation(IRadialMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public int getNetworkRepresentation(SpeedTierMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public SpeedTierMode fromNetworkRepresentation(int networkRepresentation) {
            if (networkRepresentation < 0 || networkRepresentation >= modes.size()) {
                return null;
            }
            return modes.get(networkRepresentation);
        }
    }
}
