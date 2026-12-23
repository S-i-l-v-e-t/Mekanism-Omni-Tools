package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.PipetteTankData;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.gear.IModuleHelper;
import mekanism.common.registries.MekanismItems;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * Client-only native integration for Pipette Unit:
 * - Second durability-style tank bar directly above Meka-Tool's energy bar, shown ONLY in PIPETTE mode.
 * - Real fluid/chemical color (IClientFluidTypeExtensions + lava fallback / Chemical.getTint()).
 * - Tooltip displaying stored Fluid or Chemical and capacity.
 */
public final class PipetteClientDecorations {
    private PipetteClientDecorations() {}

    public static void registerClientListeners(net.neoforged.bus.api.IEventBus modEventBus) {
        modEventBus.addListener(PipetteClientDecorations::onRegisterItemDecorators);
        NeoForge.EVENT_BUS.addListener(PipetteClientDecorations::onItemTooltip);
    }

    private static int getFluidBarColor(FluidStack fluid) {
        int tint = IClientFluidTypeExtensions.of(fluid.getFluid()).getTintColor(fluid);
        // Un-tinted fluids (like Lava) report 0xFFFFFFFF; give Lava its authentic molten orange color
        if ((tint & 0x00FFFFFF) == 0x00FFFFFF) {
            if (fluid.is(FluidTags.LAVA)) {
                return 0xFFFF6600;
            }
            if (fluid.is(FluidTags.WATER)) {
                return 0xFF3F76E4;
            }
            return 0xFF39D7FF;
        }
        return 0xFF000000 | (tint & 0x00FFFFFF);
    }

    private static void onRegisterItemDecorators(RegisterItemDecorationsEvent event) {
        event.register(MekanismItems.MEKA_TOOL.get(), (GuiGraphics graphics, Font font, ItemStack stack, int xOffset, int yOffset) -> {
            if (!OmniToolStateHelper.isMekaTool(stack)) {
                return false;
            }
            // Antimatter tank bar (Particle Launcher mode)
            if (ParticleAntimatterCompat.isParticleLauncherActive(stack)) {
                var pData = stack.getOrDefault(ModDataComponents.PARTICLE_LAUNCHER.get(),
                        icu.silvet.mekanismomnitool.core.unit.ParticleLauncherData.EMPTY);
                if (pData.antimatterAmount() <= 0L) {
                    return false;
                }
                int units = ParticleAntimatterCompat.getInstalledUnits(stack);
                int width = Math.max(1, (int) Math.round(13.0 * pData.fillRatio(units)));
                int bx = xOffset + 2;
                int by = yOffset + 11;
                graphics.fill(bx, by, bx + 13, by + 2, 0xFF000000);
                graphics.fill(bx, by, bx + width, by + 1, 0xFFD966FF);
                return false;
            }
            // Shared H2 / Ethylene fuel tank bar (Portable Processing modes)
            if (FuelTankCompat.isPortableProcessingMode(stack)) {
                var fData = stack.getOrDefault(ModDataComponents.FUEL_TANK.get(),
                        icu.silvet.mekanismomnitool.core.unit.FuelTankData.EMPTY);
                if (fData.isEmpty()) {
                    return false;
                }
                int width = Math.max(1, (int) Math.round(13.0 * fData.fillRatio()));
                int color = fData.isEthylene() ? 0xFFB8FF4D : 0xFFE6F7FF;
                Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(fData.gasId().get()).orElse(null);
                if (holder != null) {
                    color = 0xFF000000 | (holder.value().getTint() & 0x00FFFFFF);
                }
                int bx = xOffset + 2;
                int by = yOffset + 11;
                graphics.fill(bx, by, bx + 13, by + 2, 0xFF000000);
                graphics.fill(bx, by, bx + width, by + 1, color);
                return false;
            }
            // Only show Pipette tank bar while in PIPETTE mode
            if (OmniToolStateHelper.getActiveMode(stack) != InteractionMode.PIPETTE) {
                return false;
            }
            var container = IModuleHelper.INSTANCE.getModuleContainer(stack);
            if (container == null || !container.has(OmniToolModules.PIPETTE_UNIT)) {
                return false;
            }
            PipetteTankData tank = stack.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
            if (tank.isEmpty()) {
                return false;
            }
            double ratio = tank.fillRatio();
            int width = Math.max(1, (int) Math.round(13.0 * ratio));
            int color = 0xFF39D7FF;
            if (!tank.isFluidEmpty()) {
                color = getFluidBarColor(tank.toFluidStack());
            } else if (!tank.isChemicalEmpty()) {
                Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(tank.chemicalId().get()).orElse(null);
                color = holder != null ? (0xFF000000 | (holder.value().getTint() & 0x00FFFFFF)) : 0xFFFFD84D;
            }
            int bx = xOffset + 2;
            int by = yOffset + 11;
            graphics.fill(bx, by, bx + 13, by + 2, 0xFF000000);
            graphics.fill(bx, by, bx + width, by + 1, color);
            return false;
        });
    }

    private static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return;
        }
        var container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container == null) {
            return;
        }
        if (container.has(OmniToolModules.PIPETTE_UNIT)) {
            PipetteTankData tank = stack.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
            if (!tank.isFluidEmpty()) {
                FluidStack fluid = tank.toFluidStack();
                if (!fluid.isEmpty()) {
                    event.getToolTip().add(Component.literal("§7流体: §b")
                            .append(fluid.getHoverName())
                            .append(Component.literal(" §7(" + fluid.getAmount() + " / " + PipetteTankData.MAX_CAPACITY_MB + " mB)")));
                }
            } else if (!tank.isChemicalEmpty()) {
                Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(tank.chemicalId().get()).orElse(null);
                if (holder != null) {
                    ChemicalStack chem = new ChemicalStack(holder, tank.chemicalAmount());
                    event.getToolTip().add(Component.literal("§7化学品: §e")
                            .append(chem.getTextComponent())
                            .append(Component.literal(" §7(" + chem.getAmount() + " / " + PipetteTankData.MAX_CAPACITY_MB + " mB)")));
                }
            } else {
                event.getToolTip().add(Component.literal("§8移液枪储罐: 空 (0 / " + PipetteTankData.MAX_CAPACITY_MB + " mB)"));
            }
        }
        if (container.has(OmniToolModules.PARTICLE_LAUNCHER_UNIT)) {
            var pData = stack.getOrDefault(ModDataComponents.PARTICLE_LAUNCHER.get(),
                    icu.silvet.mekanismomnitool.core.unit.ParticleLauncherData.EMPTY);
            int units = ParticleAntimatterCompat.getInstalledUnits(stack);
            if (pData.antimatterAmount() > 0L) {
                event.getToolTip().add(Component.translatable("tooltip.mekanismomnitool.particle.antimatter",
                        pData.antimatterAmount(), icu.silvet.mekanismomnitool.core.unit.ParticleLauncherData.maxCapacityMb(units)));
            }
            if (pData.hasParticle()) {
                ItemStack p = pData.toParticleStack();
                if (!p.isEmpty()) {
                    event.getToolTip().add(Component.translatable("tooltip.mekanismomnitool.particle.loaded",
                            p.getHoverName(), p.getCount()));
                }
            }
        }
        if (FuelTankCompat.hasAnyPortableProcessingUnit(stack)) {
            var fData = stack.getOrDefault(ModDataComponents.FUEL_TANK.get(),
                    icu.silvet.mekanismomnitool.core.unit.FuelTankData.EMPTY);
            if (!fData.isEmpty()) {
                Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(fData.gasId().get()).orElse(null);
                Component gasName = holder != null
                        ? new ChemicalStack(holder, fData.amount()).getTextComponent()
                        : Component.literal(fData.gasId().get().toString());
                event.getToolTip().add(Component.translatable("tooltip.mekanismomnitool.fuel.tank",
                        gasName, fData.amount(), icu.silvet.mekanismomnitool.core.unit.FuelTankData.MAX_CAPACITY_MB));
            }
        }
    }
}
