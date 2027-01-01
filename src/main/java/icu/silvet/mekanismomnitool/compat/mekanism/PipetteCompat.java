package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolState;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import net.minecraft.sounds.SoundEvents;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.PipetteTankData;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.api.chemical.attribute.ChemicalAttributes;
import mekanism.api.gear.IModuleContainer;
import mekanism.api.gear.IModuleHelper;
import mekanism.common.capabilities.Capabilities;
import mekanism.common.registries.MekanismModules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * Soft-dependency Pipette Unit handler (plan.md §4.2):
 * - Shift + Right Click block: extract up to pipetteStepMb from Fluid or Chemical tank.
 * - Right Click block: insert up to pipetteStepMb from internal main tank into target Fluid or Chemical tank.
 * - Radiation shielding check: refuses radioactive chemical extraction without radiation shielding installed.
 */
public final class PipetteCompat {
    private PipetteCompat() {}

    public static InteractionResult handlePipetteUseOn(PlayerInteractEvent.RightClickBlock event, OmniToolState state) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        ItemStack tool = event.getItemStack();
        BlockPos pos = event.getPos();
        Direction face = event.getFace();
        int stepMb = Math.max(1, state.pipetteStepMb());

        IFluidHandler fluidFace = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, pos, face);
        IChemicalHandler chemFace = level.getCapability(Capabilities.CHEMICAL.block(), pos, face);
        // Fallback to null-side capability for non-IO faces and multiblocks (e.g. Immersive Engineering / Mekanism)
        IFluidHandler fluidNull = face != null ? level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, pos, null) : null;
        IChemicalHandler chemNull = face != null ? level.getCapability(Capabilities.CHEMICAL.block(), pos, null) : null;

        IFluidHandler fluidTarget = fluidFace != null ? fluidFace : fluidNull;
        IChemicalHandler chemTarget = chemFace != null ? chemFace : chemNull;

        if (fluidTarget == null && chemTarget == null) {
            // Even when the clicked block face has no capability (e.g. non-port multiblock part),
            // allow forced extraction from internal tanks when sneaking.
            if (player.isShiftKeyDown() && !level.isClientSide) {
                PipetteTankData tankData = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
                if (tryForceExtractFluid(player, level, pos, tool, tankData, null, stepMb)) {
                    return InteractionResult.CONSUME;
                }
            }
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        InteractionResult res = tryHandlePipetteTargets(player, tool, state, stepMb, fluidTarget, chemTarget);
        if (res == InteractionResult.PASS && (fluidNull != null && fluidNull != fluidTarget || chemNull != null && chemNull != chemTarget)) {
            res = tryHandlePipetteTargets(player, tool, state, stepMb,
                    fluidNull != null ? fluidNull : fluidTarget,
                    chemNull != null ? chemNull : chemTarget);
        }
        if (res == InteractionResult.PASS && player.isShiftKeyDown()) {
            PipetteTankData tankData = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
            if (tryForceExtractFluid(player, level, pos, tool, tankData, fluidNull != null ? fluidNull : fluidTarget, stepMb)) {
                return InteractionResult.CONSUME;
            }
        }
        return res;
    }

    private static boolean tryForceExtractFluid(
            Player player,
            Level level,
            BlockPos pos,
            ItemStack tool,
            PipetteTankData tankData,
            @org.jetbrains.annotations.Nullable IFluidHandler handler,
            int stepMb
    ) {
        if (!tankData.isChemicalEmpty()) {
            return false;
        }
        FluidStack current = tankData.toFluidStack();
        int space = PipetteTankData.MAX_CAPACITY_MB - current.getAmount();
        int toPull = Math.min(stepMb, space);
        if (toPull <= 0) {
            return false;
        }
        FluidStack drained = GenericFluidForceExtract.tryForceExtractFluid(level, pos, handler, current, toPull);
        if (drained.isEmpty()) {
            return false;
        }
        int total = current.isEmpty() ? drained.getAmount() : current.getAmount() + drained.getAmount();
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withFluid(drained, total));
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.pull_fluid",
                drained.getAmount(), drained.getHoverName(), total), true);
        return true;
    }

    private static InteractionResult tryHandlePipetteTargets(
            Player player,
            ItemStack tool,
            OmniToolState state,
            int stepMb,
            IFluidHandler fluidTarget,
            IChemicalHandler chemTarget
    ) {

        PipetteTankData tankData = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        boolean extract = player.isShiftKeyDown();
        boolean autoConvert = OmniToolModules.PipetteModule.isAutoConvertEnabled(tool);

        if (extract) {
            // Single-substance rule: if already holding chemical, only extract matching chemical (or fluid->chemical if autoConvert)
            if (!tankData.isChemicalEmpty()) {
                if (chemTarget != null && tryExtractChemical(player, tool, tankData, chemTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
                if (autoConvert && fluidTarget != null && tryExtractFluidAsChemical(player, tool, tankData, fluidTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
                return InteractionResult.PASS;
            }
            if (!tankData.isFluidEmpty()) {
                if (fluidTarget != null && tryExtractFluid(player, tool, tankData, fluidTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
                if (autoConvert && chemTarget != null && tryExtractChemicalAsFluid(player, tool, tankData, chemTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
                return InteractionResult.PASS;
            }
            // Empty tool: follow preferred type when autoConvert is ON, falling back to no conversion
            boolean preferGas = tool.getOrDefault(ModDataComponents.PIPETTE_PREFER_GAS.get(), false);
            if (fluidTarget != null) {
                if (autoConvert && preferGas && tryExtractFluidAsChemical(player, tool, tankData, fluidTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
                if (tryExtractFluid(player, tool, tankData, fluidTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
            }
            if (chemTarget != null) {
                if (autoConvert && !preferGas && tryExtractChemicalAsFluid(player, tool, tankData, chemTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
                if (tryExtractChemical(player, tool, tankData, chemTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
            }
            return InteractionResult.PASS;
        } else {
            if (!tankData.isFluidEmpty()) {
                if (fluidTarget != null && tryInsertFluid(player, tool, tankData, fluidTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
                if (autoConvert && chemTarget != null && tryInsertFluidAsChemical(player, tool, tankData, chemTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
            }
            if (!tankData.isChemicalEmpty()) {
                if (chemTarget != null && tryInsertChemical(player, tool, tankData, chemTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
                if (autoConvert && fluidTarget != null && tryInsertChemicalAsFluid(player, tool, tankData, fluidTarget, stepMb)) {
                    return InteractionResult.CONSUME;
                }
            }
            return InteractionResult.PASS;
        }
    }

    private static boolean tryExtractFluid(Player player, ItemStack tool, PipetteTankData tankData, IFluidHandler target, int stepMb) {
        FluidStack current = tankData.toFluidStack();
        int space = PipetteTankData.MAX_CAPACITY_MB - current.getAmount();
        int toPull = Math.min(stepMb, space);
        if (toPull <= 0) {
            return false;
        }
        FluidStack simulated = current.isEmpty()
                ? target.drain(toPull, IFluidHandler.FluidAction.SIMULATE)
                : target.drain(current.copyWithAmount(toPull), IFluidHandler.FluidAction.SIMULATE);
        if (simulated.isEmpty()) {
            return false;
        }
        if (!current.isEmpty() && !FluidStack.isSameFluidSameComponents(current, simulated)) {
            return false;
        }
        FluidStack drained = target.drain(simulated, IFluidHandler.FluidAction.EXECUTE);
        if (drained.isEmpty()) {
            return false;
        }
        int total = current.isEmpty() ? drained.getAmount() : current.getAmount() + drained.getAmount();
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withFluid(drained, total));
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.pull_fluid",
                drained.getAmount(), drained.getHoverName(), total), true);
        return true;
    }

    private static boolean tryInsertFluid(Player player, ItemStack tool, PipetteTankData tankData, IFluidHandler target, int stepMb) {
        FluidStack current = tankData.toFluidStack();
        if (current.isEmpty()) {
            return false;
        }
        int toPush = Math.min(stepMb, current.getAmount());
        int filled = target.fill(current.copyWithAmount(toPush), IFluidHandler.FluidAction.EXECUTE);
        if (filled <= 0) {
            return false;
        }
        int remaining = current.getAmount() - filled;
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withFluid(current, remaining));
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.push_fluid",
                filled, current.getHoverName(), remaining), true);
        return true;
    }

    private static boolean tryExtractChemical(Player player, ItemStack tool, PipetteTankData tankData, IChemicalHandler target, int stepMb) {
        long space = PipetteTankData.MAX_CAPACITY_MB - tankData.chemicalAmount();
        long toPull = Math.min(stepMb, space);
        if (toPull <= 0L) {
            return false;
        }
        ChemicalStack simulated;
        if (tankData.isChemicalEmpty()) {
            simulated = target.extractChemical(toPull, Action.SIMULATE);
        } else {
            Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(tankData.chemicalId().get()).orElse(null);
            if (holder == null) {
                return false;
            }
            simulated = target.extractChemical(new ChemicalStack(holder, toPull), Action.SIMULATE);
        }
        if (simulated.isEmpty()) {
            return false;
        }
        // Radiation shielding safety check
        if (simulated.getChemical().has(ChemicalAttributes.Radiation.class) && !hasRadiationShielding(player, tool)) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.need_radiation_shielding"), true);
            return true;
        }
        ChemicalStack drained = target.extractChemical(simulated, Action.EXECUTE);
        if (drained.isEmpty()) {
            return false;
        }
        ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(drained.getChemical());
        long total = tankData.isChemicalEmpty() ? drained.getAmount() : tankData.chemicalAmount() + drained.getAmount();
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withChemical(id, total));
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.pull_chemical",
                drained.getAmount(), drained.getTextComponent(), total), true);
        return true;
    }

    private static boolean tryInsertChemical(Player player, ItemStack tool, PipetteTankData tankData, IChemicalHandler target, int stepMb) {
        Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(tankData.chemicalId().orElse(null)).orElse(null);
        if (holder == null) {
            return false;
        }
        long toPush = Math.min(stepMb, tankData.chemicalAmount());
        ChemicalStack toInsert = new ChemicalStack(holder, toPush);
        ChemicalStack remainder = target.insertChemical(toInsert, Action.EXECUTE);
        long inserted = toPush - remainder.getAmount();
        if (inserted <= 0L) {
            return false;
        }
        long remaining = tankData.chemicalAmount() - inserted;
        ResourceLocation id = remaining > 0L ? tankData.chemicalId().orElse(null) : null;
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withChemical(id, remaining));
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.push_chemical",
                inserted, toInsert.getTextComponent(), remaining), true);
        return true;
    }

    private static boolean tryExtractFluidAsChemical(Player player, ItemStack tool, PipetteTankData tankData, IFluidHandler target, int stepMb) {
        long space = PipetteTankData.MAX_CAPACITY_MB - tankData.chemicalAmount();
        int toPull = (int) Math.min(stepMb, space);
        if (toPull <= 0) {
            return false;
        }
        FluidStack simFluid = target.drain(toPull, IFluidHandler.FluidAction.SIMULATE);
        if (simFluid.isEmpty()) {
            return false;
        }
        ChemicalStack converted = RotaryConvertHelper.findChemicalForFluid(player.level(), simFluid);
        if (converted.isEmpty()) {
            return false;
        }
        if (!tankData.isChemicalEmpty()) {
            Holder<Chemical> heldHolder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(tankData.chemicalId().get()).orElse(null);
            if (heldHolder == null || !heldHolder.value().equals(converted.getChemical())) {
                return false;
            }
        }
        if (converted.getChemical().has(ChemicalAttributes.Radiation.class) && !hasRadiationShielding(player, tool)) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.need_radiation_shielding"), true);
            return true;
        }
        if (converted.getAmount() > space) {
            return false;
        }
        if (!player.isCreative() && !RotaryConvertHelper.tryConsumeEnergy(tool, converted.getAmount(), false)) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.no_energy_convert"), true);
            return true;
        }
        FluidStack drained = target.drain(simFluid, IFluidHandler.FluidAction.EXECUTE);
        if (drained.isEmpty()) {
            return false;
        }
        ChemicalStack actualChem = RotaryConvertHelper.findChemicalForFluid(player.level(), drained);
        if (actualChem.isEmpty()) {
            return false;
        }
        if (!player.isCreative()) {
            RotaryConvertHelper.tryConsumeEnergy(tool, actualChem.getAmount(), true);
        }
        ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(actualChem.getChemical());
        long total = tankData.chemicalAmount() + actualChem.getAmount();
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withChemical(id, total));
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.pull_chemical_converted",
                actualChem.getAmount(), actualChem.getTextComponent(), total), true);
        return true;
    }

    private static boolean tryExtractChemicalAsFluid(Player player, ItemStack tool, PipetteTankData tankData, IChemicalHandler target, int stepMb) {
        FluidStack current = tankData.toFluidStack();
        int space = PipetteTankData.MAX_CAPACITY_MB - current.getAmount();
        long toPull = Math.min(stepMb, space);
        if (toPull <= 0L) {
            return false;
        }
        ChemicalStack simChem = target.extractChemical(toPull, Action.SIMULATE);
        if (simChem.isEmpty()) {
            return false;
        }
        FluidStack converted = RotaryConvertHelper.findFluidForChemical(player.level(), simChem);
        if (converted.isEmpty() || (!current.isEmpty() && !FluidStack.isSameFluidSameComponents(current, converted))) {
            return false;
        }
        if (simChem.getChemical().has(ChemicalAttributes.Radiation.class) && !hasRadiationShielding(player, tool)) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.need_radiation_shielding"), true);
            return true;
        }
        if (!player.isCreative() && !RotaryConvertHelper.tryConsumeEnergy(tool, converted.getAmount(), false)) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.no_energy_convert"), true);
            return false;
        }
        ChemicalStack drained = target.extractChemical(simChem, Action.EXECUTE);
        if (drained.isEmpty()) {
            return false;
        }
        FluidStack actualFluid = RotaryConvertHelper.findFluidForChemical(player.level(), drained);
        if (!player.isCreative()) {
            RotaryConvertHelper.tryConsumeEnergy(tool, actualFluid.getAmount(), true);
        }
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(actualFluid.getFluid());
        int total = Math.min(PipetteTankData.MAX_CAPACITY_MB, current.getAmount() + actualFluid.getAmount());
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withFluid(id, total));
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.pull_fluid_converted",
                actualFluid.getAmount(), actualFluid.getHoverName(), total), true);
        return true;
    }

    private static boolean tryInsertChemicalAsFluid(Player player, ItemStack tool, PipetteTankData tankData, IFluidHandler target, int stepMb) {
        Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(tankData.chemicalId().orElse(null)).orElse(null);
        if (holder == null) {
            return false;
        }
        long toPush = Math.min(stepMb, tankData.chemicalAmount());
        ChemicalStack srcChem = new ChemicalStack(holder, toPush);
        FluidStack converted = RotaryConvertHelper.findFluidForChemical(player.level(), srcChem);
        if (converted.isEmpty()) {
            return false;
        }
        int canFill = target.fill(converted, IFluidHandler.FluidAction.SIMULATE);
        if (canFill <= 0) {
            return false;
        }
        if (!player.isCreative() && !RotaryConvertHelper.tryConsumeEnergy(tool, canFill, false)) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.no_energy_convert"), true);
            return false;
        }
        int filled = target.fill(converted.copyWithAmount(canFill), IFluidHandler.FluidAction.EXECUTE);
        if (filled <= 0) {
            return false;
        }
        if (!player.isCreative()) {
            RotaryConvertHelper.tryConsumeEnergy(tool, filled, true);
        }
        long remaining = Math.max(0L, tankData.chemicalAmount() - filled);
        ResourceLocation id = remaining > 0L ? tankData.chemicalId().orElse(null) : null;
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withChemical(id, remaining));
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.push_fluid_converted",
                filled, converted.getHoverName(), remaining), true);
        return true;
    }

    private static boolean tryInsertFluidAsChemical(Player player, ItemStack tool, PipetteTankData tankData, IChemicalHandler target, int stepMb) {
        FluidStack current = tankData.toFluidStack();
        if (current.isEmpty()) {
            return false;
        }
        int toPush = Math.min(stepMb, current.getAmount());
        FluidStack srcFluid = new FluidStack(current.getFluid(), toPush);
        ChemicalStack converted = RotaryConvertHelper.findChemicalForFluid(player.level(), srcFluid);
        if (converted.isEmpty()) {
            return false;
        }
        ChemicalStack simRem = target.insertChemical(converted, Action.SIMULATE);
        long canInsert = converted.getAmount() - simRem.getAmount();
        if (canInsert <= 0L) {
            return false;
        }
        if (!player.isCreative() && !RotaryConvertHelper.tryConsumeEnergy(tool, canInsert, false)) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.no_energy_convert"), true);
            return true;
        }
        ChemicalStack remainder = target.insertChemical(converted, Action.EXECUTE);
        long inserted = converted.getAmount() - remainder.getAmount();
        if (inserted <= 0L) {
            return false;
        }
        if (!player.isCreative()) {
            RotaryConvertHelper.tryConsumeEnergy(tool, inserted, true);
        }
        int remaining = Math.max(0, current.getAmount() - (int) inserted);
        ResourceLocation id = remaining > 0 ? tankData.fluidId().orElse(null) : null;
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withFluid(id, remaining));
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.push_chemical_converted",
                inserted, converted.getTextComponent(), remaining), true);
        return true;
    }

    /**
     * Bundle-style inventory interaction for the Pipette Unit:
     * - pullFromOther = true  (carrying container item, right-click Meka-Tool): drain from container -> pipette.
     * - pullFromOther = false (carrying Meka-Tool, right-click container item): push from pipette -> container.
     * Transfers up to `pipetteStepMb`. Returns true if handled.
     */
    public static boolean handleInventoryBundleClick(
            Player player,
            ItemStack tool,
            ItemStack other,
            net.minecraft.world.entity.SlotAccess otherAccess,
            boolean pullFromOther
    ) {
        if (other.isEmpty() || OmniToolStateHelper.getActiveMode(tool) != InteractionMode.PIPETTE) {
            return false;
        }
        OmniToolState state = OmniToolStateHelper.getState(tool);
        IModuleContainer mc = IModuleHelper.INSTANCE.getModuleContainer(tool);
        if (mc == null || !mc.hasEnabled(OmniToolModules.PIPETTE_UNIT)) {
            return false;
        }
        int stepMb = state.pipetteStepMb();
        PipetteTankData tankData = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);

        if (other.getCount() != 1) {
            return false;
        }

        // 1. Fluid container capability (buckets, tanks, bottles, etc.)
        var otherFluid = other.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.ITEM);
        if (otherFluid != null) {
            if (pullFromOther) {
                if (!tankData.isChemicalEmpty()) {
                    return false;
                }
                FluidStack cur = tankData.toFluidStack();
                int space = PipetteTankData.MAX_CAPACITY_MB - cur.getAmount();
                if (space <= 0) {
                    return false;
                }
                int maxPull = Math.min(stepMb, space);
                FluidStack sim = cur.isEmpty()
                        ? otherFluid.drain(maxPull, IFluidHandler.FluidAction.SIMULATE)
                        : otherFluid.drain(cur.copyWithAmount(maxPull), IFluidHandler.FluidAction.SIMULATE);
                if (!sim.isEmpty() && (cur.isEmpty() || FluidStack.isSameFluidSameComponents(cur, sim))) {
                    FluidStack drained = otherFluid.drain(sim, IFluidHandler.FluidAction.EXECUTE);
                    if (!drained.isEmpty()) {
                        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withFluid(drained, cur.getAmount() + drained.getAmount()));
                        otherAccess.set(otherFluid.getContainer());
                        player.playSound(SoundEvents.BUCKET_FILL, 0.7F, 1.0F);
                        return true;
                    }
                }
            } else if (!tankData.isFluidEmpty()) {
                FluidStack cur = tankData.toFluidStack();
                FluidStack toPush = cur.copyWithAmount(Math.min(stepMb, cur.getAmount()));
                int canFill = otherFluid.fill(toPush, IFluidHandler.FluidAction.SIMULATE);
                if (canFill > 0) {
                    int filled = otherFluid.fill(cur.copyWithAmount(canFill), IFluidHandler.FluidAction.EXECUTE);
                    if (filled > 0) {
                        int rem = Math.max(0, cur.getAmount() - filled);
                        ResourceLocation id = rem > 0 ? tankData.fluidId().orElse(null) : null;
                        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withFluid(id, rem));
                        otherAccess.set(otherFluid.getContainer());
                        player.playSound(SoundEvents.BUCKET_EMPTY, 0.7F, 1.0F);
                        return true;
                    }
                }
            }
        }

        // 2. Mekanism Chemical container capability (chemical tanks, gauge droppers, etc.)
        IChemicalHandler otherChem = mekanism.common.capabilities.Capabilities.CHEMICAL.getCapability(other);
        if (otherChem != null) {
            if (pullFromOther) {
                if (!tankData.isFluidEmpty()) {
                    return false;
                }
                long space = PipetteTankData.MAX_CAPACITY_MB - tankData.chemicalAmount();
                if (space <= 0L) {
                    return false;
                }
                long maxPull = Math.min(stepMb, space);
                ChemicalStack sim;
                if (tankData.isChemicalEmpty()) {
                    sim = otherChem.extractChemical(maxPull, Action.SIMULATE);
                } else {
                    Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(tankData.chemicalId().get()).orElse(null);
                    if (holder == null) {
                        return false;
                    }
                    sim = otherChem.extractChemical(new ChemicalStack(holder, maxPull), Action.SIMULATE);
                }
                if (!sim.isEmpty()) {
                    if (sim.getChemical().has(ChemicalAttributes.Radiation.class) && !hasRadiationShielding(player, tool)) {
                        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.need_radiation_shielding"), true);
                        return true;
                    }
                    ChemicalStack extracted = otherChem.extractChemical(sim, Action.EXECUTE);
                    if (!extracted.isEmpty()) {
                        ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(extracted.getChemical());
                        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withChemical(id, tankData.chemicalAmount() + extracted.getAmount()));
                        player.playSound(SoundEvents.BOTTLE_FILL, 0.7F, 1.1F);
                        return true;
                    }
                }
            } else if (!tankData.isChemicalEmpty()) {
                Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(tankData.chemicalId().get()).orElse(null);
                if (holder != null) {
                    ChemicalStack cur = new ChemicalStack(holder, tankData.chemicalAmount());
                    ChemicalStack toPush = cur.copyWithAmount(Math.min(stepMb, cur.getAmount()));
                    ChemicalStack simRem = otherChem.insertChemical(toPush, Action.SIMULATE);
                    long canInsert = toPush.getAmount() - simRem.getAmount();
                    if (canInsert > 0L) {
                        ChemicalStack rem = otherChem.insertChemical(cur.copyWithAmount(canInsert), Action.EXECUTE);
                        long inserted = canInsert - rem.getAmount();
                        if (inserted > 0L) {
                            long left = Math.max(0L, cur.getAmount() - inserted);
                            ResourceLocation id = left > 0L ? tankData.chemicalId().orElse(null) : null;
                            tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withChemical(id, left));
                            player.playSound(SoundEvents.BOTTLE_EMPTY, 0.7F, 1.1F);
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    public static void clearPipetteTankWithRadiationLeak(Player player, ItemStack tool) {
        PipetteTankData tankData = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        if (tankData.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.empty"), true);
            return;
        }
        boolean leaked = false;
        if (!tankData.isChemicalEmpty()) {
            Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(tankData.chemicalId().get()).orElse(null);
            if (holder != null && holder.value().has(ChemicalAttributes.Radiation.class)) {
                ChemicalStack chem = new ChemicalStack(holder, tankData.chemicalAmount());
                mekanism.api.radiation.IRadiationManager.INSTANCE.dumpRadiation(player.level(), player.blockPosition(), chem);
                leaked = true;
            }
        }
        tool.set(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        if (leaked) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.cleared_radiation"), true);
        } else {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.cleared"), true);
        }
    }

    /**
     * Tries to consume `amountMb` of the given fluid for Projection Assist Easy Place:
     * 1. If the tool's Pipette Unit is enabled and its tank holds enough of this fluid, drain it.
     * 2. Otherwise returns false so caller can try AE2 fluid / AE2 chemical fallback.
     */
    public static boolean tryConsumeFluidFromPipette(ItemStack tool, net.minecraft.world.level.material.Fluid fluid, int amountMb) {
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(tool);
        if (container == null || !container.hasEnabled(OmniToolModules.PIPETTE_UNIT)) {
            return false;
        }
        PipetteTankData tankData = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        if (tankData.isFluidEmpty() || tankData.fluidAmount() < amountMb) {
            return false;
        }
        FluidStack current = tankData.toFluidStack();
        if (current.isEmpty() || current.getFluid() != fluid) {
            return false;
        }
        int remaining = current.getAmount() - amountMb;
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withFluid(current, remaining));
        return true;
    }

    /**
     * Tries to consume the matching Mekanism chemical stored inside the tool's own Pipette tank
     * and convert it into `amountMb` of the target fluid (checking radiation shielding & energy).
     */
    public static boolean tryConsumeChemicalFromPipetteAsFluid(
            net.minecraft.server.level.ServerPlayer player,
            ItemStack tool,
            net.minecraft.world.level.material.Fluid fluid,
            int amountMb
    ) {
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(tool);
        if (container == null || !container.hasEnabled(OmniToolModules.PIPETTE_UNIT)) {
            return false;
        }
        PipetteTankData tankData = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        if (tankData.isChemicalEmpty()) {
            return false;
        }
        ChemicalStack neededChem = RotaryConvertHelper.findChemicalForFluid(player.level(), new FluidStack(fluid, amountMb));
        if (neededChem.isEmpty()) {
            return false;
        }
        Holder<Chemical> heldHolder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(tankData.chemicalId().get()).orElse(null);
        if (heldHolder == null || !heldHolder.value().equals(neededChem.getChemical())) {
            return false;
        }
        if (tankData.chemicalAmount() < neededChem.getAmount()) {
            return false;
        }
        if (neededChem.getChemical().has(ChemicalAttributes.Radiation.class) && !hasRadiationShielding(player, tool)) {
            return false;
        }
        if (!RotaryConvertHelper.tryConsumeEnergy(tool, neededChem.getAmount(), false)) {
            return false;
        }
        RotaryConvertHelper.tryConsumeEnergy(tool, neededChem.getAmount(), true);
        long remaining = tankData.chemicalAmount() - neededChem.getAmount();
        ResourceLocation nextId = remaining > 0L ? tankData.chemicalId().orElse(null) : null;
        tool.set(ModDataComponents.PIPETTE_TANK.get(), tankData.withChemical(nextId, remaining));
        return true;
    }

    /**
     * If Pipette Unit is enabled and a matching Mekanism chemical exists in the linked AE2 network,
     * extracts and converts it using RotaryConvertHelper (checking radiation shielding & energy).
     */
    public static boolean tryConsumeChemicalFromAe2AsFluid(
            net.minecraft.server.level.ServerPlayer player,
            ItemStack tool,
            icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData qData,
            net.minecraft.world.level.material.Fluid fluid,
            int amountMb
    ) {
        if (!net.neoforged.fml.ModList.get().isLoaded("ae2") || !qData.enabled() || !qData.hasSingularity()) {
            return false;
        }
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(tool);
        if (container == null || !container.hasEnabled(OmniToolModules.PIPETTE_UNIT)) {
            return false;
        }
        ChemicalStack chem = RotaryConvertHelper.findChemicalForFluid(player.level(), new FluidStack(fluid, amountMb));
        if (chem.isEmpty()) {
            return false;
        }
        if (chem.getChemical().has(ChemicalAttributes.Radiation.class) && !hasRadiationShielding(player, tool)) {
            return false;
        }
        if (!RotaryConvertHelper.tryConsumeEnergy(tool, chem.getAmount(), false)) {
            return false;
        }
        ResourceLocation chemId = MekanismAPI.CHEMICAL_REGISTRY.getKey(chem.getChemical());
        if (chemId == null) {
            return false;
        }
        if (!icu.silvet.mekanismomnitool.compat.ae2.AE2QuantumCompat.extractChemicalFromAe2(player, qData, chemId, chem.getAmount())) {
            return false;
        }
        RotaryConvertHelper.tryConsumeEnergy(tool, chem.getAmount(), true);
        return true;
    }

    private static boolean hasRadiationShielding(Player player, ItemStack tool) {
        IModuleContainer toolContainer = IModuleHelper.INSTANCE.getModuleContainer(tool);
        if (toolContainer != null && toolContainer.has(MekanismModules.RADIATION_SHIELDING_UNIT)) {
            return true;
        }
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            IModuleContainer armor = IModuleHelper.INSTANCE.getModuleContainer(player.getItemBySlot(slot));
            if (armor != null && armor.has(MekanismModules.RADIATION_SHIELDING_UNIT)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the available FluidStack for Create Filling recipes (directly from fluid storage,
     * or converted from stored chemical if auto-convert is enabled in the module config).
     */
    public static FluidStack getAvailableFluidForFilling(Level level, ItemStack tool) {
        PipetteTankData data = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        if (!data.isFluidEmpty()) {
            return data.toFluidStack();
        }
        if (!data.isChemicalEmpty() && OmniToolModules.PipetteModule.isAutoConvertEnabled(tool)) {
            Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(data.chemicalId().get()).orElse(null);
            if (holder != null) {
                return RotaryConvertHelper.findFluidForChemical(level, new ChemicalStack(holder, data.chemicalAmount()));
            }
        }
        return FluidStack.EMPTY;
    }

    /**
     * Checks whether the tool can pay the energy cost (if converting from chemical) and deducts `amountMb`.
     */
    public static boolean consumeFluidForFilling(Player player, ItemStack tool, int amountMb, boolean execute) {
        if (amountMb <= 0) {
            return true;
        }
        PipetteTankData data = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        if (!data.isFluidEmpty()) {
            if (data.fluidAmount() < amountMb) {
                return false;
            }
            if (execute) {
                int remaining = data.fluidAmount() - amountMb;
                ResourceLocation id = remaining > 0 ? data.fluidId().orElse(null) : null;
                tool.set(ModDataComponents.PIPETTE_TANK.get(), data.withFluid(id, remaining));
            }
            return true;
        }
        if (!data.isChemicalEmpty() && OmniToolModules.PipetteModule.isAutoConvertEnabled(tool)) {
            if (data.chemicalAmount() < amountMb) {
                return false;
            }
            if (!player.isCreative() && !RotaryConvertHelper.tryConsumeEnergy(tool, amountMb, execute)) {
                if (!execute) {
                    player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.no_energy_convert"), true);
                }
                return false;
            }
            if (execute) {
                long remaining = data.chemicalAmount() - amountMb;
                ResourceLocation id = remaining > 0L ? data.chemicalId().orElse(null) : null;
                tool.set(ModDataComponents.PIPETTE_TANK.get(), data.withChemical(id, remaining));
            }
            return true;
        }
        return false;
    }
}
