package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.PipetteTankData;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.common.capabilities.Capabilities;
import mekanism.common.registries.MekanismItems;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;

/**
 * Exposes REAL Fluid and Chemical item capabilities on Mekanism's Meka-Tool backed by PIPETTE_TANK,
 * active ONLY in PIPETTE mode, and strictly enforces single-step transferBudgetMb quota!
 */
public final class PipetteItemHandlers {
    private PipetteItemHandlers() {}

    private static boolean isPipetteActive(ItemStack stack) {
        if (!OmniToolStateHelper.isMekaTool(stack)
                || OmniToolStateHelper.getActiveMode(stack) != InteractionMode.PIPETTE) {
            return false;
        }
        var container = mekanism.api.gear.IModuleHelper.INSTANCE.getModuleContainer(stack);
        return container != null && container.hasEnabled(OmniToolModules.PIPETTE_UNIT);
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerItem(
                net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.ITEM,
                (stack, ctx) -> isPipetteActive(stack) ? new PipetteFluidHandler(stack) : null,
                MekanismItems.MEKA_TOOL.get()
        );
        event.registerItem(
                Capabilities.CHEMICAL.item(),
                (stack, ctx) -> {
                    if (isPipetteActive(stack)) {
                        return new PipetteChemicalHandler(stack);
                    }
                    if (ParticleAntimatterCompat.isParticleLauncherActive(stack)) {
                        return ParticleAntimatterCompat.createChemicalHandler(stack);
                    }
                    if (FuelTankCompat.isPortableProcessingMode(stack)) {
                        return FuelTankCompat.createChemicalHandler(stack);
                    }
                    return null;
                },
                MekanismItems.MEKA_TOOL.get()
        );
    }

    private static final class PipetteFluidHandler implements IFluidHandlerItem {
        private final ItemStack stack;

        PipetteFluidHandler(ItemStack stack) {
            this.stack = stack;
        }

        @Override
        public ItemStack getContainer() {
            return stack;
        }

        private PipetteTankData data() {
            return stack.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        }

        private int stepMb() {
            return OmniToolStateHelper.getState(stack).pipetteStepMb();
        }

        private boolean autoConvert() {
            return OmniToolModules.PipetteModule.isAutoConvertEnabled(stack);
        }

        private boolean preferGas() {
            return stack.getOrDefault(ModDataComponents.PIPETTE_PREFER_GAS.get(), false);
        }

        private ChemicalStack getStoredChemical(PipetteTankData d) {
            if (d.isChemicalEmpty()) {
                return ChemicalStack.EMPTY;
            }
            Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(d.chemicalId().get()).orElse(null);
            return holder == null ? ChemicalStack.EMPTY : new ChemicalStack(holder, d.chemicalAmount());
        }

        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            if (tank != 0) {
                return FluidStack.EMPTY;
            }
            PipetteTankData d = data();
            if (!d.isFluidEmpty()) {
                return d.toFluidStack();
            }
            if (autoConvert() && !d.isChemicalEmpty()) {
                return RotaryConvertHelper.findFluidForChemical(null, getStoredChemical(d));
            }
            return FluidStack.EMPTY;
        }

        @Override
        public int getTankCapacity(int tank) {
            return tank == 0 ? PipetteTankData.MAX_CAPACITY_MB : 0;
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack resource) {
            if (tank != 0 || resource.isEmpty()) {
                return false;
            }
            PipetteTankData d = data();
            if (!d.isChemicalEmpty()) {
                if (!autoConvert()) {
                    return false;
                }
                ChemicalStack conv = RotaryConvertHelper.findChemicalForFluid(null, resource);
                return !conv.isEmpty() && ChemicalStack.isSameChemical(conv, getStoredChemical(d));
            }
            FluidStack cur = d.toFluidStack();
            return cur.isEmpty() || FluidStack.isSameFluidSameComponents(cur, resource);
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) {
                return 0;
            }
            PipetteTankData d = data();
            int step = stepMb();
            int budget = d.effectiveBudget(step);
            if (budget <= 0) {
                return 0;
            }
            // Input conversion order: existing content type -> (if empty) preferred type -> no conversion
            boolean convertToChem = !d.isChemicalEmpty() || (d.isFluidEmpty() && preferGas());
            if (autoConvert() && d.isFluidEmpty() && convertToChem) {
                ChemicalStack conv = RotaryConvertHelper.findChemicalForFluid(null, resource);
                if (!conv.isEmpty()) {
                    ChemicalStack curChem = getStoredChemical(d);
                    if (curChem.isEmpty() || ChemicalStack.isSameChemical(curChem, conv)) {
                        long space = PipetteTankData.MAX_CAPACITY_MB - curChem.getAmount();
                        int filled = (int) Math.min(Math.min(space, resource.getAmount()), budget);
                        if (filled > 0 && RotaryConvertHelper.tryConsumeEnergy(stack, filled, action.execute())) {
                            if (action.execute()) {
                                ChemicalStack actual = RotaryConvertHelper.findChemicalForFluid(null, resource.copyWithAmount(filled));
                                if (!actual.isEmpty()) {
                                    ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(actual.getChemical());
                                    stack.set(ModDataComponents.PIPETTE_TANK.get(),
                                            d.withChemicalAndBudget(id, curChem.getAmount() + actual.getAmount(), step, filled));
                                }
                            }
                            return filled;
                        }
                        if (!d.isChemicalEmpty()) {
                            return 0;
                        }
                    }
                }
            }
            if (!d.isChemicalEmpty()) {
                return 0;
            }
            FluidStack cur = d.toFluidStack();
            if (!cur.isEmpty() && !FluidStack.isSameFluidSameComponents(cur, resource)) {
                return 0;
            }
            int space = PipetteTankData.MAX_CAPACITY_MB - cur.getAmount();
            int filled = Math.min(Math.min(space, resource.getAmount()), budget);
            if (filled > 0 && action.execute()) {
                stack.set(ModDataComponents.PIPETTE_TANK.get(), d.withFluidAndBudget(resource, cur.getAmount() + filled, step, filled));
            }
            return filled;
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) {
                return FluidStack.EMPTY;
            }
            FluidStack cur = getFluidInTank(0);
            if (cur.isEmpty() || !FluidStack.isSameFluidSameComponents(cur, resource)) {
                return FluidStack.EMPTY;
            }
            return drain(resource.getAmount(), action);
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            if (maxDrain <= 0) {
                return FluidStack.EMPTY;
            }
            PipetteTankData d = data();
            int step = stepMb();
            int budget = d.effectiveBudget(step);
            if (budget <= 0) {
                return FluidStack.EMPTY;
            }
            if (!d.isFluidEmpty()) {
                FluidStack cur = d.toFluidStack();
                int drained = Math.min(Math.min(cur.getAmount(), maxDrain), budget);
                if (drained > 0 && action.execute()) {
                    int remaining = cur.getAmount() - drained;
                    stack.set(ModDataComponents.PIPETTE_TANK.get(), d.withFluidAndBudget(cur, remaining, step, drained));
                }
                return cur.copyWithAmount(drained);
            }
            // Auto-convert stored chemical -> fluid when draining as fluid (consumes energy)
            if (autoConvert() && !d.isChemicalEmpty()) {
                ChemicalStack curChem = getStoredChemical(d);
                FluidStack conv = RotaryConvertHelper.findFluidForChemical(null, curChem);
                if (!conv.isEmpty()) {
                    int drained = Math.min(Math.min(conv.getAmount(), maxDrain), budget);
                    if (drained > 0 && RotaryConvertHelper.tryConsumeEnergy(stack, drained, action.execute())) {
                        if (action.execute()) {
                            long remaining = Math.max(0L, curChem.getAmount() - drained);
                            ResourceLocation id = remaining > 0L ? d.chemicalId().orElse(null) : null;
                            stack.set(ModDataComponents.PIPETTE_TANK.get(), d.withChemicalAndBudget(id, remaining, step, drained));
                        }
                        return conv.copyWithAmount(drained);
                    }
                }
            }
            return FluidStack.EMPTY;
        }
    }

    private static final class PipetteChemicalHandler implements IChemicalHandler {
        private final ItemStack stack;

        PipetteChemicalHandler(ItemStack stack) {
            this.stack = stack;
        }

        private PipetteTankData data() {
            return stack.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        }

        private int stepMb() {
            return OmniToolStateHelper.getState(stack).pipetteStepMb();
        }

        private boolean autoConvert() {
            return OmniToolModules.PipetteModule.isAutoConvertEnabled(stack);
        }

        private boolean preferGas() {
            return stack.getOrDefault(ModDataComponents.PIPETTE_PREFER_GAS.get(), false);
        }

        private ChemicalStack getStored(PipetteTankData d) {
            if (d.isChemicalEmpty()) {
                return ChemicalStack.EMPTY;
            }
            Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(d.chemicalId().get()).orElse(null);
            return holder == null ? ChemicalStack.EMPTY : new ChemicalStack(holder, d.chemicalAmount());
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
            PipetteTankData d = data();
            if (!d.isChemicalEmpty()) {
                return getStored(d);
            }
            if (autoConvert() && !d.isFluidEmpty()) {
                return RotaryConvertHelper.findChemicalForFluid(null, d.toFluidStack());
            }
            return ChemicalStack.EMPTY;
        }

        @Override
        public void setChemicalInTank(int tank, ChemicalStack chem) {
            if (tank != 0) {
                return;
            }
            if (chem.isEmpty()) {
                stack.set(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
            } else {
                ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(chem.getChemical());
                stack.set(ModDataComponents.PIPETTE_TANK.get(), data().withChemical(id, chem.getAmount()));
            }
        }

        @Override
        public long getChemicalTankCapacity(int tank) {
            return tank == 0 ? PipetteTankData.MAX_CAPACITY_MB : 0L;
        }

        @Override
        public boolean isValid(int tank, ChemicalStack chem) {
            if (tank != 0 || chem.isEmpty()) {
                return false;
            }
            PipetteTankData d = data();
            if (!d.isFluidEmpty()) {
                if (!autoConvert()) {
                    return false;
                }
                FluidStack conv = RotaryConvertHelper.findFluidForChemical(null, chem);
                return !conv.isEmpty() && FluidStack.isSameFluidSameComponents(conv, d.toFluidStack());
            }
            ChemicalStack cur = getStored(d);
            return cur.isEmpty() || ChemicalStack.isSameChemical(cur, chem);
        }

        @Override
        public ChemicalStack insertChemical(int tank, ChemicalStack chem, Action action) {
            if (tank != 0 || chem.isEmpty()) {
                return chem;
            }
            PipetteTankData d = data();
            int step = stepMb();
            int budget = d.effectiveBudget(step);
            if (budget <= 0) {
                return chem;
            }
            // Input conversion order: existing content type -> (if empty) preferred type -> no conversion
            boolean convertToFluid = !d.isFluidEmpty() || (d.isChemicalEmpty() && !preferGas());
            if (autoConvert() && d.isChemicalEmpty() && convertToFluid) {
                FluidStack curFluid = d.toFluidStack();
                FluidStack conv = RotaryConvertHelper.findFluidForChemical(null, chem);
                if (!conv.isEmpty() && (curFluid.isEmpty() || FluidStack.isSameFluidSameComponents(curFluid, conv))) {
                    int space = PipetteTankData.MAX_CAPACITY_MB - curFluid.getAmount();
                    long inserted = Math.min(Math.min(space, chem.getAmount()), budget);
                    if (inserted > 0L && RotaryConvertHelper.tryConsumeEnergy(stack, inserted, action.execute())) {
                        if (action.execute()) {
                            stack.set(ModDataComponents.PIPETTE_TANK.get(),
                                    d.withFluidAndBudget(conv, curFluid.getAmount() + (int) inserted, step, (int) inserted));
                        }
                        return inserted >= chem.getAmount() ? ChemicalStack.EMPTY : chem.copyWithAmount(chem.getAmount() - inserted);
                    }
                    if (!d.isFluidEmpty()) {
                        return chem;
                    }
                }
            }
            if (!d.isFluidEmpty()) {
                return chem;
            }
            ChemicalStack cur = getStored(d);
            if (!cur.isEmpty() && !ChemicalStack.isSameChemical(cur, chem)) {
                return chem;
            }
            long space = PipetteTankData.MAX_CAPACITY_MB - cur.getAmount();
            long inserted = Math.min(Math.min(space, chem.getAmount()), budget);
            if (inserted > 0L && action.execute()) {
                ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(chem.getChemical());
                stack.set(ModDataComponents.PIPETTE_TANK.get(), d.withChemicalAndBudget(id, cur.getAmount() + inserted, step, (int) inserted));
            }
            if (inserted >= chem.getAmount()) {
                return ChemicalStack.EMPTY;
            }
            return chem.copyWithAmount(chem.getAmount() - inserted);
        }

        @Override
        public ChemicalStack extractChemical(int tank, long amount, Action action) {
            if (tank != 0 || amount <= 0L) {
                return ChemicalStack.EMPTY;
            }
            PipetteTankData d = data();
            int step = stepMb();
            int budget = d.effectiveBudget(step);
            if (budget <= 0) {
                return ChemicalStack.EMPTY;
            }
            if (!d.isChemicalEmpty()) {
                ChemicalStack cur = getStored(d);
                if (cur.isEmpty()) {
                    return ChemicalStack.EMPTY;
                }
                long extracted = Math.min(Math.min(cur.getAmount(), amount), budget);
                if (extracted > 0L && action.execute()) {
                    long remaining = cur.getAmount() - extracted;
                    ResourceLocation id = remaining > 0L ? d.chemicalId().orElse(null) : null;
                    stack.set(ModDataComponents.PIPETTE_TANK.get(), d.withChemicalAndBudget(id, remaining, step, (int) extracted));
                }
                return cur.copyWithAmount(extracted);
            }
            if (autoConvert() && !d.isFluidEmpty()) {
                FluidStack curFluid = d.toFluidStack();
                ChemicalStack conv = RotaryConvertHelper.findChemicalForFluid(null, curFluid);
                if (!conv.isEmpty()) {
                    long extracted = Math.min(Math.min(conv.getAmount(), amount), budget);
                    if (extracted > 0L && RotaryConvertHelper.tryConsumeEnergy(stack, extracted, action.execute())) {
                        if (action.execute()) {
                            int remaining = Math.max(0, curFluid.getAmount() - (int) extracted);
                            ResourceLocation id = remaining > 0 ? d.fluidId().orElse(null) : null;
                            stack.set(ModDataComponents.PIPETTE_TANK.get(), d.withFluidAndBudget(id, remaining, step, (int) extracted));
                        }
                        return conv.copyWithAmount(extracted);
                    }
                    return ChemicalStack.EMPTY;
                }
            }
            return ChemicalStack.EMPTY;
        }
    }
}
