package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.compat.mekanism.OmniToolModules;
import icu.silvet.mekanismomnitool.compat.mekanism.RotaryConvertHelper;
import icu.silvet.mekanismomnitool.core.mode.OmniToolState;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.PipetteTankData;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalTank;
import mekanism.api.chemical.IMekanismChemicalHandler;
import mekanism.api.chemical.attribute.ChemicalAttributes;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.api.fluid.IMekanismFluidHandler;
import mekanism.api.gear.IModuleContainer;
import mekanism.api.gear.IModuleHelper;
import mekanism.api.radiation.IRadiationManager;
import mekanism.api.tier.BaseTier;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.lib.multiblock.MultiblockData;
import mekanism.common.network.to_server.PacketDropperUse;
import mekanism.common.network.to_server.PacketDropperUse.DropperAction;
import mekanism.common.network.to_server.PacketDropperUse.TankType;
import mekanism.common.registries.MekanismModules;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.prefab.TileEntityMultiblock;
import mekanism.common.util.WorldUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Handles Mekanism's native PacketDropperUse when the player clicks a GUI tank gauge while carrying
 * Meka-Tool (with Pipette Unit installed), respecting pipetteStepMb and radiation shielding.
 */
@Mixin(value = PacketDropperUse.class, remap = false)
public abstract class PacketDropperUseMixin {
    @Shadow @Final private BlockPos pos;
    @Shadow @Final private DropperAction action;
    @Shadow @Final private TankType tankType;
    @Shadow @Final private int tankId;

    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void mot$handleMekaToolDropper(IPayloadContext context, CallbackInfo ci) {
        if (tankId < 0 || !(context.player() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack stack = player.containerMenu.getCarried();
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return;
        }
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container == null || !container.hasEnabled(OmniToolModules.PIPETTE_UNIT)) {
            return;
        }
        ci.cancel();

        TileEntityMekanism tile = WorldUtils.getTileEntity(TileEntityMekanism.class, player.level(), pos);
        if (tile == null) {
            return;
        }
        if (tile instanceof TileEntityMultiblock<?> multiblock) {
            MultiblockData structure = multiblock.getMultiblock();
            if (structure.isFormed()) {
                mot$handleTankType(structure, player, stack, player.level(), structure.getBounds().getCenter());
            }
        } else {
            if (action == DropperAction.DUMP_TANK && !player.isCreative()
                    && Attribute.getBaseTier(tile.getBlockHolder()) == BaseTier.CREATIVE) {
                return;
            }
            mot$handleTankType(tile, player, stack, tile.getLevel(), tile.getBlockPos());
        }
    }

    @Unique
    private <H extends IMekanismFluidHandler & IMekanismChemicalHandler> void mot$handleTankType(
            H handler, ServerPlayer player, ItemStack stack, Level level, BlockPos centerPos
    ) {
        OmniToolState state = OmniToolStateHelper.getState(stack);
        int stepMb = Math.max(1, Math.min(64_000, state.pipetteStepMb()));

        if (tankType == TankType.FLUID_TANK) {
            IExtendedFluidTank tank = handler.getFluidTank(tankId, null);
            if (tank != null) {
                mot$handleFluid(player, stack, tank, stepMb);
            }
        } else if (tankType == TankType.CHEMICAL_TANK) {
            IChemicalTank tank = handler.getChemicalTank(tankId, null);
            if (tank != null) {
                mot$handleChemical(player, stack, tank, level, centerPos, stepMb);
            }
        }
    }

    @Unique
    private void mot$handleFluid(ServerPlayer player, ItemStack stack, IExtendedFluidTank tank, int stepMb) {
        if (action == DropperAction.DUMP_TANK) {
            tank.setEmpty();
            return;
        }
        PipetteTankData data = stack.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        boolean autoConvert = OmniToolModules.PipetteModule.isAutoConvertEnabled(stack);
        if (action == DropperAction.FILL_DROPPER) {
            if (tank.isEmpty()) {
                return;
            }
            // Auto-convert fluid -> gas if enabled and Rotary recipe exists
            if (autoConvert && data.isFluidEmpty()) {
                long space = PipetteTankData.MAX_CAPACITY_MB - data.chemicalAmount();
                int toPull = (int) Math.min(stepMb, space);
                if (toPull > 0) {
                    FluidStack simFluid = tank.extract(toPull, Action.SIMULATE, AutomationType.MANUAL);
                    ChemicalStack converted = RotaryConvertHelper.findChemicalForFluid(player.level(), simFluid);
                    if (!converted.isEmpty() && converted.getAmount() <= space) {
                        boolean same = data.isChemicalEmpty();
                        if (!same) {
                            Holder<Chemical> heldHolder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(data.chemicalId().get()).orElse(null);
                            same = heldHolder != null && heldHolder.value().equals(converted.getChemical());
                        }
                        if (same) {
                            if (converted.getChemical().has(ChemicalAttributes.Radiation.class) && !mot$hasRadiationShielding(player, stack)) {
                                player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.need_radiation_shielding"), true);
                                return;
                            }
                            if (!player.isCreative() && !RotaryConvertHelper.tryConsumeEnergy(stack, converted.getAmount(), false)) {
                                player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.no_energy_convert"), true);
                                return;
                            }
                            FluidStack extracted = tank.extract(simFluid.getAmount(), Action.EXECUTE, AutomationType.MANUAL);
                            if (!extracted.isEmpty()) {
                                ChemicalStack actual = RotaryConvertHelper.findChemicalForFluid(player.level(), extracted);
                                if (!player.isCreative()) {
                                    RotaryConvertHelper.tryConsumeEnergy(stack, actual.getAmount(), true);
                                }
                                ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(actual.getChemical());
                                stack.set(ModDataComponents.PIPETTE_TANK.get(), data.withChemical(id, data.chemicalAmount() + actual.getAmount()));
                                player.containerMenu.broadcastChanges();
                                return;
                            }
                        }
                    }
                }
            }
            if (!data.isChemicalEmpty()) {
                return;
            }
            FluidStack cur = data.toFluidStack();
            if (!cur.isEmpty() && !FluidStack.isSameFluidSameComponents(cur, tank.getFluid())) {
                return;
            }
            int space = PipetteTankData.MAX_CAPACITY_MB - cur.getAmount();
            int toPull = Math.min(stepMb, space);
            if (toPull <= 0) {
                return;
            }
            FluidStack extracted = tank.extract(toPull, Action.EXECUTE, AutomationType.MANUAL);
            if (!extracted.isEmpty()) {
                stack.set(ModDataComponents.PIPETTE_TANK.get(), data.withFluid(extracted, cur.getAmount() + extracted.getAmount()));
                player.containerMenu.broadcastChanges();
            }
        } else if (action == DropperAction.DRAIN_DROPPER) {
            FluidStack cur = data.toFluidStack();
            if (!cur.isEmpty()) {
                int toPush = Math.min(stepMb, cur.getAmount());
                FluidStack remainder = tank.insert(cur.copyWithAmount(toPush), Action.EXECUTE, AutomationType.MANUAL);
                int inserted = toPush - remainder.getAmount();
                if (inserted > 0) {
                    int remaining = cur.getAmount() - inserted;
                    ResourceLocation id = remaining > 0 ? data.fluidId().orElse(null) : null;
                    stack.set(ModDataComponents.PIPETTE_TANK.get(), data.withFluid(id, remaining));
                    player.containerMenu.broadcastChanges();
                }
                return;
            }
            // Auto-convert gas -> fluid when draining into a fluid tank (consumes energy)
            if (autoConvert && !data.isChemicalEmpty()) {
                Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(data.chemicalId().get()).orElse(null);
                if (holder != null) {
                    long toPush = Math.min(stepMb, data.chemicalAmount());
                    FluidStack converted = RotaryConvertHelper.findFluidForChemical(player.level(), new ChemicalStack(holder, toPush));
                    if (!converted.isEmpty()) {
                        FluidStack simRem = tank.insert(converted, Action.SIMULATE, AutomationType.MANUAL);
                        int canInsert = converted.getAmount() - simRem.getAmount();
                        if (canInsert > 0 && (player.isCreative() || RotaryConvertHelper.tryConsumeEnergy(stack, canInsert, false))) {
                            FluidStack rem = tank.insert(converted.copyWithAmount(canInsert), Action.EXECUTE, AutomationType.MANUAL);
                            int inserted = canInsert - rem.getAmount();
                            if (inserted > 0) {
                                if (!player.isCreative()) {
                                    RotaryConvertHelper.tryConsumeEnergy(stack, inserted, true);
                                }
                                long remaining = Math.max(0L, data.chemicalAmount() - inserted);
                                ResourceLocation id = remaining > 0L ? data.chemicalId().orElse(null) : null;
                                stack.set(ModDataComponents.PIPETTE_TANK.get(), data.withChemical(id, remaining));
                                player.containerMenu.broadcastChanges();
                            }
                        }
                    }
                }
            }
        }
    }

    @Unique
    private void mot$handleChemical(ServerPlayer player, ItemStack stack, IChemicalTank tank, Level level, BlockPos centerPos, int stepMb) {
        if (action == DropperAction.DUMP_TANK) {
            if (!tank.isEmpty()) {
                IRadiationManager.INSTANCE.dumpRadiation(level, centerPos, tank.getStack());
                tank.setEmpty();
            }
            return;
        }
        PipetteTankData data = stack.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        boolean autoConvert = OmniToolModules.PipetteModule.isAutoConvertEnabled(stack);
        if (action == DropperAction.FILL_DROPPER) {
            if (tank.isEmpty()) {
                return;
            }
            ChemicalStack tankStack = tank.getStack();
            if (tankStack.getChemical().has(ChemicalAttributes.Radiation.class) && !mot$hasRadiationShielding(player, stack)) {
                player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.need_radiation_shielding"), true);
                return;
            }
            if (!data.isFluidEmpty()) {
                if (!autoConvert) {
                    return;
                }
                FluidStack cur = data.toFluidStack();
                int space = PipetteTankData.MAX_CAPACITY_MB - cur.getAmount();
                long toPull = Math.min(stepMb, space);
                if (toPull <= 0L) {
                    return;
                }
                ChemicalStack sim = tank.extract(toPull, Action.SIMULATE, AutomationType.MANUAL);
                FluidStack converted = RotaryConvertHelper.findFluidForChemical(level, sim);
                if (!converted.isEmpty() && FluidStack.isSameFluidSameComponents(cur, converted)
                        && (player.isCreative() || RotaryConvertHelper.tryConsumeEnergy(stack, converted.getAmount(), false))) {
                    ChemicalStack extracted = tank.extract(sim.getAmount(), Action.EXECUTE, AutomationType.MANUAL);
                    if (!extracted.isEmpty()) {
                        FluidStack actual = RotaryConvertHelper.findFluidForChemical(level, extracted);
                        if (!player.isCreative()) {
                            RotaryConvertHelper.tryConsumeEnergy(stack, actual.getAmount(), true);
                        }
                        ResourceLocation id = BuiltInRegistries.FLUID.getKey(actual.getFluid());
                        stack.set(ModDataComponents.PIPETTE_TANK.get(), data.withFluid(id, cur.getAmount() + actual.getAmount()));
                        player.containerMenu.broadcastChanges();
                    }
                }
                return;
            }
            if (!data.isChemicalEmpty()) {
                Holder<Chemical> heldHolder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(data.chemicalId().get()).orElse(null);
                if (heldHolder == null || !heldHolder.value().equals(tankStack.getChemical())) {
                    return;
                }
            }
            long space = PipetteTankData.MAX_CAPACITY_MB - data.chemicalAmount();
            long toPull = Math.min(stepMb, space);
            if (toPull <= 0L) {
                return;
            }
            ChemicalStack extracted = tank.extract(toPull, Action.EXECUTE, AutomationType.MANUAL);
            if (!extracted.isEmpty()) {
                ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(extracted.getChemical());
                stack.set(ModDataComponents.PIPETTE_TANK.get(), data.withChemical(id, data.chemicalAmount() + extracted.getAmount()));
                player.containerMenu.broadcastChanges();
            }
        } else if (action == DropperAction.DRAIN_DROPPER) {
            if (!data.isChemicalEmpty()) {
                Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(data.chemicalId().get()).orElse(null);
                if (holder == null) {
                    return;
                }
                long toPush = Math.min(stepMb, data.chemicalAmount());
                ChemicalStack remainder = tank.insert(new ChemicalStack(holder, toPush), Action.EXECUTE, AutomationType.MANUAL);
                long inserted = toPush - remainder.getAmount();
                if (inserted > 0L) {
                    long remaining = data.chemicalAmount() - inserted;
                    ResourceLocation id = remaining > 0L ? data.chemicalId().orElse(null) : null;
                    stack.set(ModDataComponents.PIPETTE_TANK.get(), data.withChemical(id, remaining));
                    player.containerMenu.broadcastChanges();
                }
                return;
            }
            if (autoConvert && !data.isFluidEmpty()) {
                FluidStack cur = data.toFluidStack();
                int toPush = Math.min(stepMb, cur.getAmount());
                ChemicalStack converted = RotaryConvertHelper.findChemicalForFluid(level, new FluidStack(cur.getFluid(), toPush));
                if (!converted.isEmpty()) {
                    ChemicalStack simRem = tank.insert(converted, Action.SIMULATE, AutomationType.MANUAL);
                    long canInsert = converted.getAmount() - simRem.getAmount();
                    if (canInsert > 0L && (player.isCreative() || RotaryConvertHelper.tryConsumeEnergy(stack, canInsert, false))) {
                        ChemicalStack remainder = tank.insert(converted, Action.EXECUTE, AutomationType.MANUAL);
                        long inserted = converted.getAmount() - remainder.getAmount();
                        if (inserted > 0L) {
                            if (!player.isCreative()) {
                                RotaryConvertHelper.tryConsumeEnergy(stack, inserted, true);
                            }
                            int remaining = Math.max(0, cur.getAmount() - (int) inserted);
                            ResourceLocation id = remaining > 0 ? data.fluidId().orElse(null) : null;
                            stack.set(ModDataComponents.PIPETTE_TANK.get(), data.withFluid(id, remaining));
                            player.containerMenu.broadcastChanges();
                        }
                    }
                }
            }
        }
    }

    @Unique
    private static boolean mot$hasRadiationShielding(ServerPlayer player, ItemStack tool) {
        IModuleContainer tc = IModuleHelper.INSTANCE.getModuleContainer(tool);
        if (tc != null && tc.has(MekanismModules.RADIATION_SHIELDING_UNIT)) {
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
}
