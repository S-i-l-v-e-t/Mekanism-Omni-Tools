package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.ParticleLauncherData;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.api.gear.IModuleContainer;
import mekanism.api.gear.IModuleHelper;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Independent Antimatter chemical tank capability & client decorations for the High-Energy Particle Launcher Unit (§4.4).
 * Active ONLY in PARTICLE_LAUNCHER mode and strictly accepts ONLY mekanism:antimatter.
 */
public final class ParticleAntimatterCompat {
    private ParticleAntimatterCompat() {}

    public static boolean isParticleLauncherActive(ItemStack stack) {
        if (!OmniToolStateHelper.isMekaTool(stack)
                || OmniToolStateHelper.getActiveMode(stack) != InteractionMode.PARTICLE_LAUNCHER) {
            return false;
        }
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        return container != null && container.hasEnabled(OmniToolModules.PARTICLE_LAUNCHER_UNIT);
    }

    public static int getInstalledUnits(ItemStack stack) {
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container == null || !container.hasEnabled(OmniToolModules.PARTICLE_LAUNCHER_UNIT)) {
            return 0;
        }
        return Math.min(5, container.installedCount(OmniToolModules.PARTICLE_LAUNCHER_UNIT));
    }

    public static IChemicalHandler createChemicalHandler(ItemStack stack) {
        return new AntimatterChemicalHandler(stack);
    }

    private static final class AntimatterChemicalHandler implements IChemicalHandler {
        private final ItemStack stack;

        AntimatterChemicalHandler(ItemStack stack) {
            this.stack = stack;
        }

        private ParticleLauncherData data() {
            return stack.getOrDefault(ModDataComponents.PARTICLE_LAUNCHER.get(), ParticleLauncherData.EMPTY);
        }

        private boolean isAntimatter(ChemicalStack chem) {
            if (chem.isEmpty()) {
                return false;
            }
            ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(chem.getChemical());
            return ParticleLauncherData.ANTIMATTER_ID.equals(id);
        }

        @Override
        public int getChemicalTanks() {
            return 1;
        }

        @Override
        public ChemicalStack getChemicalInTank(int tank) {
            if (tank != 0) {
                return ChemicalStack.EMPTY;
            }
            ParticleLauncherData d = data();
            if (d.antimatterAmount() <= 0L) {
                return ChemicalStack.EMPTY;
            }
            Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(ParticleLauncherData.ANTIMATTER_ID).orElse(null);
            return holder == null ? ChemicalStack.EMPTY : new ChemicalStack(holder, d.antimatterAmount());
        }

        @Override
        public void setChemicalInTank(int tank, ChemicalStack chem) {
            if (tank != 0) {
                return;
            }
            int units = getInstalledUnits(stack);
            if (chem.isEmpty()) {
                stack.set(ModDataComponents.PARTICLE_LAUNCHER.get(), data().withAntimatter(0L, units));
            } else if (isAntimatter(chem)) {
                stack.set(ModDataComponents.PARTICLE_LAUNCHER.get(), data().withAntimatter(chem.getAmount(), units));
            }
        }

        @Override
        public long getChemicalTankCapacity(int tank) {
            return tank == 0 ? ParticleLauncherData.maxCapacityMb(getInstalledUnits(stack)) : 0L;
        }

        @Override
        public boolean isValid(int tank, ChemicalStack chem) {
            return tank == 0 && isAntimatter(chem);
        }

        @Override
        public ChemicalStack insertChemical(int tank, ChemicalStack chem, Action action) {
            if (tank != 0 || !isAntimatter(chem)) {
                return chem;
            }
            ParticleLauncherData d = data();
            int units = getInstalledUnits(stack);
            long cap = ParticleLauncherData.maxCapacityMb(units);
            long space = cap - d.antimatterAmount();
            long inserted = Math.min(space, chem.getAmount());
            if (inserted > 0L && action.execute()) {
                stack.set(ModDataComponents.PARTICLE_LAUNCHER.get(), d.withAntimatter(d.antimatterAmount() + inserted, units));
            }
            return inserted >= chem.getAmount() ? ChemicalStack.EMPTY : chem.copyWithAmount(chem.getAmount() - inserted);
        }

        @Override
        public ChemicalStack extractChemical(int tank, long amount, Action action) {
            if (tank != 0 || amount <= 0L) {
                return ChemicalStack.EMPTY;
            }
            ParticleLauncherData d = data();
            long extracted = Math.min(d.antimatterAmount(), amount);
            if (extracted <= 0L) {
                return ChemicalStack.EMPTY;
            }
            Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(ParticleLauncherData.ANTIMATTER_ID).orElse(null);
            if (holder == null) {
                return ChemicalStack.EMPTY;
            }
            if (action.execute()) {
                stack.set(ModDataComponents.PARTICLE_LAUNCHER.get(), d.withAntimatter(d.antimatterAmount() - extracted, getInstalledUnits(stack)));
            }
            return new ChemicalStack(holder, extracted);
        }
    }
}
