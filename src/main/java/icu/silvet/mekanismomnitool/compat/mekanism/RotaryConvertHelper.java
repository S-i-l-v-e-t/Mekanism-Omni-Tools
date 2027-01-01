package icu.silvet.mekanismomnitool.compat.mekanism;

import mekanism.api.Action;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.energy.IEnergyContainer;
import mekanism.api.recipes.RotaryRecipe;
import mekanism.api.Upgrade;
import mekanism.common.config.MekanismConfig;
import mekanism.common.recipe.MekanismRecipeType;
import mekanism.common.util.StorageUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

/**
 * Shared helper for Mekanism Rotary Condensentrator (gas <-> fluid) auto-conversion
 * in both Pipette dropper mode and Tank capability mode.
 * Energy cost is extrapolated using Mekanism's native upgrade formula for 10 Speed Upgrades (0 Energy Upgrades),
 * applied symmetrically to BOTH directions (gas -> fluid and fluid -> gas).
 */
public final class RotaryConvertHelper {
    public static final int EQUIVALENT_SPEED_UPGRADES = 10;

    private RotaryConvertHelper() {}

    /**
     * Exact Mekanism Rotary Condensentrator formula extrapolated to 10 Speed Upgrades (0 Energy Upgrades):
     *   fractionSpeed = 10.0 / Upgrade.SPEED.getMax() (= 1.25)
     *   energyPerTick = baseUsage * maxUpgradeMultiplier ^ (2 * fractionSpeed)  (default: 50 * 10^2.5 ≈ 15811.39 J/t)
     *   opsPerTick    = 2 ^ 10 = 1024 mB/t
     *   energyPerMb   = ceil(energyPerTick / opsPerTick)  (default: 16 J/mB)
     */
    public static long getEnergyPerMb() {
        long baseUsage = MekanismConfig.usage.rotaryCondensentrator.get();
        int maxMult = MekanismConfig.general.maxUpgradeMultiplier.get();
        double maxSpeed = Math.max(1.0, Upgrade.SPEED.getMax());
        double fractionSpeed = EQUIVALENT_SPEED_UPGRADES / maxSpeed;
        double energyPerTick = baseUsage * Math.pow(maxMult, 2.0 * fractionSpeed);
        double opsPerTick = Math.pow(2.0, EQUIVALENT_SPEED_UPGRADES);
        return Math.max(1L, (long) Math.ceil(energyPerTick / opsPerTick));
    }

    @Nullable
    public static Level resolveLevel(@Nullable Level level) {
        if (level != null) {
            return level;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null ? server.overworld() : null;
    }

    /**
     * Finds the corresponding FluidStack for the given ChemicalStack using Mekanism's Rotary recipe cache.
     * Scales output amount proportionally to the input amount. Returns FluidStack.EMPTY if no recipe exists.
     */
    public static FluidStack findFluidForChemical(@Nullable Level level, ChemicalStack chem) {
        if (chem.isEmpty()) {
            return FluidStack.EMPTY;
        }
        Level resolved = resolveLevel(level);
        if (resolved == null) {
            return FluidStack.EMPTY;
        }
        RotaryRecipe recipe = MekanismRecipeType.ROTARY.getInputCache().findFirstRecipe(resolved, chem);
        if (recipe == null || !recipe.hasChemicalToFluid()) {
            return FluidStack.EMPTY;
        }
        FluidStack output = recipe.getFluidOutput(chem);
        if (output.isEmpty()) {
            return FluidStack.EMPTY;
        }
        long reqAmt = recipe.getChemicalInput().getRepresentations().isEmpty()
                ? 1L
                : Math.max(1L, recipe.getChemicalInput().getRepresentations().get(0).getAmount());
        long scaled = (output.getAmount() * chem.getAmount()) / reqAmt;
        if (scaled <= 0L) {
            return FluidStack.EMPTY;
        }
        return output.copyWithAmount((int) Math.min(Integer.MAX_VALUE, scaled));
    }

    /**
     * Finds the corresponding ChemicalStack for the given FluidStack using Mekanism's Rotary recipe cache.
     * Scales output amount proportionally to the input amount. Returns ChemicalStack.EMPTY if no recipe exists.
     */
    public static ChemicalStack findChemicalForFluid(@Nullable Level level, FluidStack fluid) {
        if (fluid.isEmpty()) {
            return ChemicalStack.EMPTY;
        }
        Level resolved = resolveLevel(level);
        if (resolved == null) {
            return ChemicalStack.EMPTY;
        }
        RotaryRecipe recipe = MekanismRecipeType.ROTARY.getInputCache().findFirstRecipe(resolved, fluid);
        if (recipe == null || !recipe.hasFluidToChemical()) {
            return ChemicalStack.EMPTY;
        }
        ChemicalStack output = recipe.getChemicalOutput(fluid);
        if (output.isEmpty()) {
            return ChemicalStack.EMPTY;
        }
        int reqAmt = recipe.getFluidInput().getRepresentations().isEmpty()
                ? 1
                : Math.max(1, recipe.getFluidInput().getRepresentations().get(0).getAmount());
        long scaled = ((long) output.getAmount() * fluid.getAmount()) / reqAmt;
        if (scaled <= 0L) {
            return ChemicalStack.EMPTY;
        }
        return output.copyWithAmount(scaled);
    }

    /**
     * Checks/consumes Meka-Tool energy for bidirectional gas <-> fluid rotary conversion.
     */
    public static boolean tryConsumeEnergy(ItemStack tool, long amountMb, boolean execute) {
        if (amountMb <= 0L) {
            return true;
        }
        IEnergyContainer container = StorageUtils.getEnergyContainer(tool, 0);
        if (container == null) {
            return false;
        }
        long cost = getEnergyPerMb() * amountMb;
        Action action = execute ? Action.EXECUTE : Action.SIMULATE;
        long extracted = container.extract(cost, action, mekanism.api.AutomationType.MANUAL);
        return extracted >= cost;
    }

    /**
     * Immediately converts whatever is currently stored in the Pipette tank to match the newly
     * chosen priority (preferGas=true -> fluid to chemical; preferGas=false -> chemical to fluid).
     */
    public static void applyPriorityAndConvert(net.minecraft.server.level.ServerPlayer player, ItemStack tool, boolean preferGas) {
        tool.set(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PIPETTE_PREFER_GAS.get(), preferGas);
        String modeKey = preferGas
                ? "radial.mekanismomnitool.pipette_gas_first"
                : "radial.mekanismomnitool.pipette_fluid_first";
        if (!OmniToolModules.PipetteModule.isAutoConvertEnabled(tool)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(modeKey), true);
            return;
        }
        var tankType = icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PIPETTE_TANK.get();
        var data = tool.getOrDefault(tankType, icu.silvet.mekanismomnitool.core.unit.PipetteTankData.EMPTY);
        if (preferGas && !data.isFluidEmpty()) {
            FluidStack fluid = data.toFluidStack();
            ChemicalStack converted = findChemicalForFluid(player.level(), fluid);
            if (!converted.isEmpty() && tryConsumeEnergy(tool, fluid.getAmount(), true)) {
                net.minecraft.resources.ResourceLocation id = mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.getKey(converted.getChemical());
                tool.set(tankType, data.withChemical(id, converted.getAmount()));
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.pipette.priority_converted",
                                net.minecraft.network.chat.Component.translatable(modeKey),
                                converted.getTextComponent(),
                                converted.getAmount()),
                        true
                );
                return;
            }
        } else if (!preferGas && !data.isChemicalEmpty()) {
            var holder = mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.getHolder(data.chemicalId().get()).orElse(null);
            if (holder != null) {
                ChemicalStack chem = new ChemicalStack(holder, data.chemicalAmount());
                FluidStack converted = findFluidForChemical(player.level(), chem);
                if (!converted.isEmpty() && tryConsumeEnergy(tool, chem.getAmount(), true)) {
                    tool.set(tankType, data.withFluid(converted, converted.getAmount()));
                    player.displayClientMessage(
                            net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.pipette.priority_converted",
                                    net.minecraft.network.chat.Component.translatable(modeKey),
                                    converted.getHoverName(),
                                    converted.getAmount()),
                            true
                    );
                    return;
                }
            }
        }
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(modeKey), true);
    }
}
