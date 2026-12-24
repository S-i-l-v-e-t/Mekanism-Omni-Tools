package icu.silvet.mekanismomnitool.compat.create;

import com.simibubi.create.AllDataComponents;
import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.fluids.potion.PotionMixingRecipes;
import com.simibubi.create.content.kinetics.crafter.MechanicalCraftingRecipe;
import com.simibubi.create.content.kinetics.deployer.DeployerApplicationRecipe;
import com.simibubi.create.content.kinetics.mixer.MixingRecipe;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.kinetics.press.PressingRecipe;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.simibubi.create.content.processing.recipe.HeatCondition;
import com.simibubi.create.content.processing.recipe.ProcessingRecipe;
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe;
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe.SequencedAssembly;
import com.simibubi.create.content.processing.sequenced.SequencedRecipe;
import com.simibubi.create.foundation.blockEntity.behaviour.fluid.SmartFluidTankBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.fluid.SmartFluidTankBehaviour.TankSegment;
import com.simibubi.create.infrastructure.config.AllConfigs;
import icu.silvet.mekanismomnitool.compat.mekanism.FuelTankCompat;
import icu.silvet.mekanismomnitool.core.unit.FuelTankData;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import net.neoforged.neoforge.items.IItemHandler;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Portable Processing Group (§4.5) with 20-tick (1s) animated processing:
 * 1) Portable Mixer: rotating Create-style item/electric-spark vortex + per-tick H2/Ethylene flame ring.
 *    Works on ANY Basin without requiring a Blaze Burner below when heat mode is chosen via LAlt wheel.
 * 2) Gravitational Forge Hammer: press-down shockwave + Create PressingBehaviour item particle burst.
 * 3) Precision Assembly: applies the player's OFFHAND item using Create's deployer/sequenced assembly rules (0% failure).
 */
public final class PortableProcessingCompat {
    private static final int PROCESS_DURATION_TICKS = 20;
    private static final Map<BlockPos, ActiveProcess> ACTIVE = new ConcurrentHashMap<>();

    private enum ProcessKind { MIX, COMPACT, PRESS }

    private static final class ActiveProcess {
        final ProcessKind kind;
        final ServerLevel level;
        final BlockPos pos;
        final UUID playerId;
        final BasinRecipe basinRecipe;
        final PressingRecipe pressingRecipe;
        final int slot;
        final ItemStack particleItem;
        final boolean needsHeat;
        final boolean superHeat;
        final BlockState originalBurnerState;
        final AllRecipeTypes recipeType;
        int tick = 0;

        ActiveProcess(
                ProcessKind kind, ServerLevel level, BlockPos pos, UUID playerId,
                BasinRecipe basinRecipe, PressingRecipe pressingRecipe, int slot, ItemStack particleItem,
                boolean needsHeat, boolean superHeat, BlockState originalBurnerState
        ) {
            this(kind, level, pos, playerId, basinRecipe, pressingRecipe, slot, particleItem,
                    needsHeat, superHeat, originalBurnerState,
                    kind == ProcessKind.COMPACT ? AllRecipeTypes.COMPACTING : AllRecipeTypes.MIXING);
        }

        ActiveProcess(
                ProcessKind kind, ServerLevel level, BlockPos pos, UUID playerId,
                BasinRecipe basinRecipe, PressingRecipe pressingRecipe, int slot, ItemStack particleItem,
                boolean needsHeat, boolean superHeat, BlockState originalBurnerState,
                AllRecipeTypes recipeType
        ) {
            this.kind = kind;
            this.level = level;
            this.pos = pos;
            this.playerId = playerId;
            this.basinRecipe = basinRecipe;
            this.pressingRecipe = pressingRecipe;
            this.slot = slot;
            this.particleItem = particleItem;
            this.needsHeat = needsHeat;
            this.superHeat = superHeat;
            this.originalBurnerState = originalBurnerState;
            this.recipeType = recipeType;
        }
    }

    private PortableProcessingCompat() {}

    public static void tickActiveProcesses(MinecraftServer server) {
        if (ACTIVE.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<BlockPos, ActiveProcess>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            ActiveProcess proc = it.next().getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(proc.playerId);
            if (player == null || player.level() != proc.level || proc.pos.distToCenterSqr(player.position()) > 100.0) {
                restoreBurner(proc);
                it.remove();
                continue;
            }
            ItemStack held = player.getMainHandItem();
            if (proc.needsHeat && ModList.get().isLoaded("mekanism")) {
                if (!FuelTankCompat.consumeSpecificGasPerTick(player, held, proc.superHeat, proc.tick)) {
                    restoreBurner(proc);
                    it.remove();
                    continue;
                }
                spawnHeatFlames(proc);
            }

            proc.tick++;
            if (proc.kind == ProcessKind.MIX) {
                spawnMixingParticles(proc);
                if (proc.tick == 10) {
                    proc.level.playSound(null, proc.pos, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, SoundSource.BLOCKS, 0.75F, 1.25F);
                }
            } else {
                spawnPressingParticles(proc);
            }

            if (proc.tick >= PROCESS_DURATION_TICKS) {
                finishProcess(proc, player);
                restoreBurner(proc);
                it.remove();
            }
        }
    }

    private static void spawnHeatFlames(ActiveProcess proc) {
        Vec3 center = Vec3.atCenterOf(proc.pos).add(0, -0.35, 0);
        var flame = proc.superHeat ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME;
        for (int i = 0; i < 4; i++) {
            double angle = (proc.tick * 0.65) + (i * Math.PI * 0.5);
            double x = center.x + Math.cos(angle) * 0.58;
            double z = center.z + Math.sin(angle) * 0.58;
            proc.level.sendParticles(flame, x, center.y, z, 1, 0.02, 0.04, 0.02, 0.01);
        }
    }

    private static void spawnMixingParticles(ActiveProcess proc) {
        Vec3 center = Vec3.atCenterOf(proc.pos).add(0, 0.35, 0);
        for (int i = 0; i < 3; i++) {
            double angle = (proc.tick * 0.75) + (i * (Math.PI * 2.0 / 3.0));
            double r = 0.32;
            proc.level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    center.x + Math.cos(angle) * r, center.y + 0.12, center.z + Math.sin(angle) * r,
                    1, 0.02, 0.02, 0.02, 0.01);
        }
        if (!proc.particleItem.isEmpty()) {
            double angle = proc.tick * 0.9;
            proc.level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, proc.particleItem),
                    center.x + Math.cos(angle) * 0.25, center.y, center.z + Math.sin(angle) * 0.25,
                    1, 0.04, 0.08, 0.04, 0.05);
        }
    }

    private static void spawnPressingParticles(ActiveProcess proc) {
        Vec3 top = Vec3.atCenterOf(proc.pos).add(0, 0.5, 0);
        if (proc.tick < PROCESS_DURATION_TICKS) {
            double progress = (double) proc.tick / PROCESS_DURATION_TICKS;
            double y = top.y + (1.0 - progress) * 0.9;
            double r = 0.15 + progress * 0.45;
            for (int i = 0; i < 6; i++) {
                double angle = i * (Math.PI / 3.0) + progress * 1.5;
                proc.level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        top.x + Math.cos(angle) * r, y, top.z + Math.sin(angle) * r,
                        1, 0.0, 0.0, 0.0, 0.0);
            }
        } else {
            proc.level.sendParticles(ParticleTypes.GUST, top.x, top.y, top.z, 1, 0.0, 0.0, 0.0, 0.0);
            if (!proc.particleItem.isEmpty()) {
                proc.level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, proc.particleItem),
                        top.x, top.y + 0.05, top.z, 14, 0.18, 0.1, 0.18, 0.12);
            }
        }
    }

    private static void restoreBurner(ActiveProcess proc) {
        if (proc.originalBurnerState != null) {
            proc.level.setBlock(proc.pos.below(), proc.originalBurnerState, 2);
        }
    }

    private static void finishProcess(ActiveProcess proc, ServerPlayer player) {
        if (proc.kind == ProcessKind.MIX || proc.kind == ProcessKind.COMPACT) {
            BlockEntity be = proc.level.getBlockEntity(proc.pos);
            if (!(be instanceof BasinBlockEntity basin)) {
                return;
            }
            HeatLevel burnerHeat = getBasinHeatLevel(basin);
            HeatLevel effectiveHeat = getEffectiveHeat(basin, proc.needsHeat, proc.superHeat);
            List<Recipe<?>> candidates = collectBasinRecipes(proc.level, proc.pos, proc.kind);
            candidates.sort((r1, r2) -> r2.getIngredients().size() - r1.getIngredients().size());
            for (Recipe<?> recipe : candidates) {
                HeatCondition reqHeat = (recipe instanceof BasinRecipe br) ? br.getRequiredHeat() : HeatCondition.NONE;
                if (!reqHeat.testBlazeBurner(effectiveHeat)) {
                    continue;
                }
                boolean burnerSatisfied = reqHeat.testBlazeBurner(burnerHeat);
                boolean applied = (burnerSatisfied && BasinRecipe.apply(basin, recipe))
                        || applyRecipeWithToolHeat(basin, recipe);
                if (applied) {
                    notifyBasinChanged(basin);
                    BlockState state = proc.level.getBlockState(proc.pos);
                    proc.level.sendBlockUpdated(proc.pos, state, state, 3);
                    if (proc.kind == ProcessKind.COMPACT) {
                        proc.level.playSound(null, proc.pos, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6F, 1.1F);
                    } else {
                        proc.level.playSound(null, proc.pos, SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.7F, 1.2F);
                    }
                    return;
                }
            }
        } else if (proc.kind == ProcessKind.PRESS && proc.pressingRecipe != null) {
            boolean done = CreateCompat.tryProcessOneOnTransported(proc.level, proc.pos, single -> {
                List<ItemStack> outputs = proc.pressingRecipe.rollResults(proc.level.random);
                return outputs;
            });
            if (done) {
                proc.level.playSound(null, proc.pos, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6F, 1.2F);
                return;
            }
            IItemHandler handler = proc.level.getCapability(Capabilities.ItemHandler.BLOCK, proc.pos, null);
            if (handler == null || proc.slot >= handler.getSlots()) {
                return;
            }
            ItemStack extracted = handler.extractItem(proc.slot, 1, false);
            if (extracted.isEmpty()) {
                return;
            }
            List<ItemStack> outputs = proc.pressingRecipe.rollResults(proc.level.random);
            for (ItemStack out : outputs) {
                CreateCompat.insertOrDropAbove(proc.level, proc.pos, handler, out);
            }
            proc.level.playSound(null, proc.pos, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6F, 1.2F);
        }
    }

    public static InteractionResult handleMixerUseOn(PlayerInteractEvent.RightClickBlock event) {
        return startBasinProcess(event, ProcessKind.MIX, AllRecipeTypes.MIXING);
    }

    public static InteractionResult handleForgeHammerUseOn(PlayerInteractEvent.RightClickBlock event) {
        BlockEntity be = event.getLevel().getBlockEntity(event.getPos());
        if (be instanceof BasinBlockEntity) {
            return startBasinProcess(event, ProcessKind.COMPACT, AllRecipeTypes.COMPACTING);
        }
        return startPressingProcess(event);
    }

    /**
     * Applies the player's OFFHAND item onto the clicked depot/inventory item using Create's
     * SequencedAssemblyRecipe or DeployerApplicationRecipe rules (zero failure on final step).
     */
    public static InteractionResult handleSequencerUseOn(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        BlockPos pos = event.getPos();
        ItemStack offhand = player.getOffhandItem();
        IItemHandler itemHandler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, event.getFace());
        if (itemHandler == null) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            boolean done = CreateCompat.tryProcessOneOnTransported(level, pos, single -> {
                RecipeHolder<SequencedAssemblyRecipe> seqMatch = findMatchingSequencedRecipe(level, single);
                if (seqMatch != null) {
                    SequencedAssemblyRecipe seq = seqMatch.value();
                    List<SequencedRecipe<?>> sequence = seq.getSequence();
                    if (!sequence.isEmpty()) {
                        SequencedAssembly data = single.get(AllDataComponents.SEQUENCED_ASSEMBLY);
                        int step = data != null ? data.step() : 0;
                        ProcessingRecipe<?, ?> nextStep = sequence.get(step % sequence.size()).getRecipe();
                        // Only handle DeployerApplicationRecipe steps in Precision Assembly Unit;
                        // pressing steps belong to Forge Hammer, filling steps belong to Pipette!
                        if (!(nextStep instanceof DeployerApplicationRecipe deploying)) {
                            return null;
                        }
                        Ingredient extra = deploying.getIngredients().size() > 1 ? deploying.getIngredients().get(1) : Ingredient.EMPTY;
                        if (offhand.isEmpty() || !extra.test(offhand)) {
                            return null;
                        }
                        if (!player.isCreative() && !deploying.shouldKeepHeldItem()) {
                            offhand.shrink(1);
                        }
                        ItemStack nextItem;
                        if ((step + 1) / sequence.size() >= seq.getLoops()) {
                            nextItem = seq.resultPool.isEmpty() ? ItemStack.EMPTY : seq.resultPool.get(0).getStack().copy();
                        } else {
                            nextItem = seq.getTransitionalItem().copyWithCount(1);
                            nextItem.set(AllDataComponents.SEQUENCED_ASSEMBLY, new SequencedAssembly(
                                    seqMatch.id(), step + 1, (step + 1) / (float) (seq.getLoops() * sequence.size())
                            ));
                        }
                        return nextItem.isEmpty() ? null : List.of(nextItem);
                    }
                }
                if (!offhand.isEmpty()) {
                    DeployerApplicationRecipe depRecipe = findDeployerRecipe(level, single, offhand);
                    if (depRecipe != null) {
                        if (!player.isCreative() && !depRecipe.shouldKeepHeldItem()) {
                            offhand.shrink(1);
                        }
                        return depRecipe.rollResults(level.random);
                    }
                }
                return null;
            });
            if (done) {
                level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.5F, 1.45F);
                return InteractionResult.CONSUME;
            }
        }
        for (int slot = 0; slot < itemHandler.getSlots(); slot++) {
            ItemStack inSlot = itemHandler.getStackInSlot(slot);
            if (inSlot.isEmpty()) {
                continue;
            }
            // 1. Check Sequenced Assembly step matching the offhand item (if deploying step)
            RecipeHolder<SequencedAssemblyRecipe> seqMatch = findMatchingSequencedRecipe(level, inSlot);
            if (seqMatch != null) {
                SequencedAssemblyRecipe seq = seqMatch.value();
                List<SequencedRecipe<?>> sequence = seq.getSequence();
                if (!sequence.isEmpty()) {
                    SequencedAssembly data = inSlot.get(AllDataComponents.SEQUENCED_ASSEMBLY);
                    int step = data != null ? data.step() : 0;
                    ProcessingRecipe<?, ?> nextStep = sequence.get(step % sequence.size()).getRecipe();
                    if (!(nextStep instanceof DeployerApplicationRecipe deploying)) {
                        continue;
                    }
                    Ingredient extra = deploying.getIngredients().size() > 1 ? deploying.getIngredients().get(1) : Ingredient.EMPTY;
                    if (offhand.isEmpty() || !extra.test(offhand)) {
                        continue;
                    }
                    if (level.isClientSide) {
                        return InteractionResult.SUCCESS;
                    }
                    if (!player.isCreative() && !deploying.shouldKeepHeldItem()) {
                        offhand.shrink(1);
                    }
                    ItemStack extracted = itemHandler.extractItem(slot, 1, false);
                    if (!extracted.isEmpty()) {
                        ItemStack nextItem;
                        if ((step + 1) / sequence.size() >= seq.getLoops()) {
                            nextItem = seq.resultPool.isEmpty() ? ItemStack.EMPTY : seq.resultPool.get(0).getStack().copy();
                        } else {
                            nextItem = seq.getTransitionalItem().copyWithCount(1);
                            nextItem.set(AllDataComponents.SEQUENCED_ASSEMBLY, new SequencedAssembly(
                                    seqMatch.id(), step + 1, (step + 1) / (float) (seq.getLoops() * sequence.size())
                            ));
                        }
                        if (!nextItem.isEmpty()) {
                            CreateCompat.insertOrDropAbove(level, pos, itemHandler, nextItem);
                            level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.5F, 1.5F);
                            return InteractionResult.CONSUME;
                        }
                        itemHandler.insertItem(slot, extracted, false);
                    }
                }
            }

            // 2. Standalone Create DeployerApplicationRecipe using the player's OFFHAND item
            if (!offhand.isEmpty()) {
                DeployerApplicationRecipe depRecipe = findDeployerRecipe(level, inSlot, offhand);
                if (depRecipe != null) {
                    if (level.isClientSide) {
                        return InteractionResult.SUCCESS;
                    }
                    ItemStack extracted = itemHandler.extractItem(slot, 1, false);
                    if (!extracted.isEmpty()) {
                        if (!player.isCreative() && !depRecipe.shouldKeepHeldItem()) {
                            offhand.shrink(1);
                        }
                        List<ItemStack> outputs = depRecipe.rollResults(level.random);
                        for (ItemStack out : outputs) {
                            CreateCompat.insertOrDropAbove(level, pos, itemHandler, out);
                        }
                        level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.5F, 1.4F);
                        return InteractionResult.CONSUME;
                    }
                }
            }
        }
        return InteractionResult.PASS;
    }

    @SuppressWarnings("unchecked")
    private static DeployerApplicationRecipe findDeployerRecipe(Level level, ItemStack target, ItemStack held) {
        List<RecipeHolder<Recipe<?>>> all = (List<RecipeHolder<Recipe<?>>>) (List<?>)
                level.getRecipeManager().getAllRecipesFor(AllRecipeTypes.DEPLOYING.getType());
        for (var holder : all) {
            if (holder.value() instanceof DeployerApplicationRecipe dep) {
                var ings = dep.getIngredients();
                if (ings.size() >= 2 && ings.get(0).test(target) && ings.get(1).test(held)) {
                    return dep;
                }
            }
        }
        return null;
    }

    private static InteractionResult startBasinProcess(
            PlayerInteractEvent.RightClickBlock event,
            ProcessKind kind,
            AllRecipeTypes recipeType
    ) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        ItemStack tool = event.getItemStack();
        BlockPos pos = event.getPos();
        if (ACTIVE.containsKey(pos)) {
            return InteractionResult.CONSUME;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof BasinBlockEntity)) {
            return InteractionResult.PASS;
        }
        if (!hasAnyBasinContent(level, pos)) {
            return InteractionResult.PASS;
        }

        FuelTankData fuelData = tool.getOrDefault(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
        int selectedHeat = fuelData.heatMode();
        boolean needsHeat = selectedHeat > FuelTankData.HEAT_NONE;
        boolean superHeat = selectedHeat >= FuelTankData.HEAT_SUPERHEATED;

        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        if (needsHeat && (!ModList.get().isLoaded("mekanism")
                || !FuelTankCompat.hasSpecificGas(player, tool, superHeat, FuelTankCompat.FUEL_PER_TICK_MB))) {
            return InteractionResult.FAIL;
        }

        BlockState origBurner = null;
        if (needsHeat) {
            BlockPos belowPos = pos.below();
            BlockState belowState = level.getBlockState(belowPos);
            if (belowState.hasProperty(BlazeBurnerBlock.HEAT_LEVEL)) {
                origBurner = belowState;
                level.setBlock(belowPos, belowState.setValue(BlazeBurnerBlock.HEAT_LEVEL,
                        superHeat ? HeatLevel.SEETHING : HeatLevel.KINDLED), 2);
            }
        }

        ItemStack sampleItem = getFirstItemInBlock(level, pos);
        ACTIVE.put(pos, new ActiveProcess(
                kind, (ServerLevel) level, pos, player.getUUID(),
                null, null, 0, sampleItem, needsHeat, superHeat, origBurner, recipeType
        ));
        return InteractionResult.CONSUME;
    }

    private static boolean hasAnyBasinContent(Level level, BlockPos pos) {
        IItemHandler items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
        if (items != null) {
            for (int i = 0; i < items.getSlots(); i++) {
                if (!items.getStackInSlot(i).isEmpty()) {
                    return true;
                }
            }
        }
        IFluidHandler fluids = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, null);
        if (fluids != null) {
            for (int i = 0; i < fluids.getTanks(); i++) {
                if (!fluids.getFluidInTank(i).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static HeatLevel getEffectiveHeat(BasinBlockEntity basin, boolean needsHeat, boolean superHeat) {
        HeatLevel burner = getBasinHeatLevel(basin);
        if (!needsHeat) {
            return burner;
        }
        HeatLevel toolHeat = superHeat ? HeatLevel.SEETHING : HeatLevel.KINDLED;
        return toolHeat.ordinal() >= burner.ordinal() ? toolHeat : burner;
    }

    /**
     * Collects candidate recipes matching Create's exact MechanicalMixerBlockEntity / MechanicalPressBlockEntity
     * static filters, including ALL PotionMixingRecipes (brewing), shapeless crafting, and 2x2/3x3 compacting.
     */
    @SuppressWarnings("unchecked")
    private static List<Recipe<?>> collectBasinRecipes(Level level, BlockPos pos, ProcessKind kind) {
        List<Recipe<?>> list = new ArrayList<>();
        if (kind == ProcessKind.MIX) {
            for (RecipeHolder<?> holder : level.getRecipeManager().getAllRecipesFor(AllRecipeTypes.MIXING.getType())) {
                list.add(holder.value());
            }
            if (isAllowShapelessInMixer()) {
                for (RecipeHolder<?> holder : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
                    Recipe<?> r = holder.value();
                    if (r instanceof CraftingRecipe && !(r instanceof ShapedRecipe)
                            && r.getIngredients().size() > 1
                            && !invokeCanCompress(r)
                            && !AllRecipeTypes.shouldIgnoreInAutomation(holder)) {
                        list.add(r);
                    }
                }
            }
            // Create native Brewing / PotionMixingRecipes
            IItemHandler availableItems = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
            if (availableItems != null) {
                Map<net.minecraft.world.item.Item, List<MixingRecipe>> potionMap = PotionMixingRecipes.sortRecipesByItem(level);
                for (int i = 0; i < availableItems.getSlots(); i++) {
                    ItemStack stack = availableItems.getStackInSlot(i);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    List<MixingRecipe> potionRecipes = potionMap.get(stack.getItem());
                    if (potionRecipes != null) {
                        list.addAll(potionRecipes);
                    }
                }
            }
        } else {
            for (RecipeHolder<?> holder : level.getRecipeManager().getAllRecipesFor(AllRecipeTypes.COMPACTING.getType())) {
                list.add(holder.value());
            }
            for (RecipeHolder<?> holder : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
                Recipe<?> r = holder.value();
                if (r instanceof CraftingRecipe && !(r instanceof MechanicalCraftingRecipe)
                        && invokeCanCompress(r)
                        && !AllRecipeTypes.shouldIgnoreInAutomation(holder)) {
                    list.add(r);
                }
            }
        }
        return list;
    }

    /**
     * Mirrors Create's BasinRecipe.apply(basin, recipe, simulate) for any Basin/Crafting recipe
     * without re-checking Blaze Burner heat (since the tool's fuel tank supplies the effective heat).
     */
    private static boolean applyRecipeWithToolHeat(BasinBlockEntity basin, Recipe<?> recipe) {
        BlockEntity basinBe = (BlockEntity) basin;
        Level level = basinBe.getLevel();
        if (level == null) {
            return false;
        }
        IItemHandler availableItems = level.getCapability(Capabilities.ItemHandler.BLOCK, basinBe.getBlockPos(), null);
        IFluidHandler availableFluids = level.getCapability(Capabilities.FluidHandler.BLOCK, basinBe.getBlockPos(), null);
        if (availableItems == null || availableFluids == null) {
            return false;
        }

        boolean isBasinRecipe = recipe instanceof BasinRecipe;
        List<Ingredient> ingredients = new ArrayList<>(recipe.getIngredients());
        List<SizedFluidIngredient> fluidIngredients = isBasinRecipe
                ? ((BasinRecipe) recipe).getFluidIngredients()
                : List.of();

        List<ItemStack> recipeOutputItems = new ArrayList<>();
        List<FluidStack> recipeOutputFluids = new ArrayList<>();

        for (boolean simulate : new boolean[]{true, false}) {
            int[] extractedItemsFromSlot = new int[availableItems.getSlots()];
            int[] extractedFluidsFromTank = new int[availableFluids.getTanks()];

            for (Ingredient ingredient : ingredients) {
                boolean matched = false;
                for (int slot = 0; slot < availableItems.getSlots(); slot++) {
                    if (simulate && availableItems.getStackInSlot(slot).getCount() <= extractedItemsFromSlot[slot]) {
                        continue;
                    }
                    ItemStack extracted = availableItems.extractItem(slot, 1, true);
                    if (!ingredient.test(extracted)) {
                        continue;
                    }
                    if (!simulate) {
                        availableItems.extractItem(slot, 1, false);
                    }
                    extractedItemsFromSlot[slot]++;
                    matched = true;
                    break;
                }
                if (!matched) {
                    return false;
                }
            }

            boolean fluidsAffected = false;
            for (SizedFluidIngredient fluidIngredient : fluidIngredients) {
                int amountRequired = fluidIngredient.amount();
                for (int tank = 0; tank < availableFluids.getTanks(); tank++) {
                    FluidStack fluidStack = availableFluids.getFluidInTank(tank);
                    if (simulate && fluidStack.getAmount() <= extractedFluidsFromTank[tank]) {
                        continue;
                    }
                    if (!fluidIngredient.test(fluidStack)) {
                        continue;
                    }
                    int drainedAmount = Math.min(amountRequired, fluidStack.getAmount());
                    if (!simulate) {
                        fluidStack.shrink(drainedAmount);
                        fluidsAffected = true;
                    }
                    amountRequired -= drainedAmount;
                    extractedFluidsFromTank[tank] += drainedAmount;
                    if (amountRequired <= 0) {
                        break;
                    }
                }
                if (amountRequired > 0) {
                    return false;
                }
            }

            if (fluidsAffected) {
                notifyBasinFluidsChanged(basin);
            }

            if (simulate) {
                NonNullList<ItemStack> inv = NonNullList.create();
                for (int slot = 0; slot < availableItems.getSlots(); slot++) {
                    ItemStack stack = availableItems.getStackInSlot(slot);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    for (int i = 0; i < extractedItemsFromSlot[slot]; i++) {
                        inv.add(stack.copyWithCount(1));
                    }
                }
                CraftingInput remainderInput = inv.isEmpty() ? CraftingInput.EMPTY : CraftingInput.of(inv.size(), 1, inv);

                if (recipe instanceof BasinRecipe basinRecipe) {
                    recipeOutputItems.addAll(basinRecipe.rollResults(level.random));
                    for (FluidStack fs : basinRecipe.getFluidResults()) {
                        if (!fs.isEmpty()) {
                            recipeOutputFluids.add(fs.copy());
                        }
                    }
                    for (ItemStack stack : basinRecipe.getRemainingItems(remainderInput)) {
                        if (!stack.isEmpty()) {
                            recipeOutputItems.add(stack);
                        }
                    }
                } else {
                    ItemStack result = recipe.getResultItem(level.registryAccess());
                    if (!result.isEmpty()) {
                        recipeOutputItems.add(result.copy());
                    }
                    if (recipe instanceof CraftingRecipe craftingRecipe) {
                        for (ItemStack stack : craftingRecipe.getRemainingItems(remainderInput)) {
                            if (!stack.isEmpty()) {
                                recipeOutputItems.add(stack);
                            }
                        }
                    }
                }
            }

            if (!invokeAcceptOutputs(basin, recipeOutputItems, recipeOutputFluids, simulate)) {
                return false;
            }
        }

        basinBe.setChanged();
        return true;
    }

    private static boolean isAllowShapelessInMixer() {
        try {
            Object recipes = AllConfigs.server().recipes;
            Object field = recipes.getClass().getField("allowShapelessInMixer").get(recipes);
            Method get = field.getClass().getMethod("get");
            return Boolean.TRUE.equals(get.invoke(field));
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static boolean invokeCanCompress(Recipe<?> recipe) {
        try {
            Method m = MechanicalPressBlockEntity.class.getMethod("canCompress", Recipe.class);
            return Boolean.TRUE.equals(m.invoke(null, recipe));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean invokeAcceptOutputs(
            BasinBlockEntity basin,
            List<ItemStack> outItems,
            List<FluidStack> outFluids,
            boolean simulate
    ) {
        try {
            Method acceptOutputs = BasinBlockEntity.class.getMethod("acceptOutputs", List.class, List.class, boolean.class);
            Object res = acceptOutputs.invoke(basin, outItems, outFluids, simulate);
            return Boolean.TRUE.equals(res);
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private static void notifyBasinFluidsChanged(BasinBlockEntity basin) {
        try {
            Method getBehaviour = BasinBlockEntity.class.getMethod("getBehaviour",
                    com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType.class);
            Object in = getBehaviour.invoke(basin, SmartFluidTankBehaviour.INPUT);
            if (in instanceof SmartFluidTankBehaviour sftb) {
                sftb.forEach(TankSegment::onFluidStackChanged);
            }
            Object out = getBehaviour.invoke(basin, SmartFluidTankBehaviour.OUTPUT);
            if (out instanceof SmartFluidTankBehaviour sftb) {
                sftb.forEach(TankSegment::onFluidStackChanged);
            }
        } catch (Throwable ignored) {
        }
    }

    private static InteractionResult startPressingProcess(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        BlockPos pos = event.getPos();
        if (ACTIVE.containsKey(pos)) {
            return InteractionResult.CONSUME;
        }
        IItemHandler itemHandler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, event.getFace());
        if (itemHandler == null) {
            return InteractionResult.PASS;
        }
        for (int slot = 0; slot < itemHandler.getSlots(); slot++) {
            ItemStack inSlot = itemHandler.getStackInSlot(slot);
            if (inSlot.isEmpty()) {
                continue;
            }
            SingleRecipeInput input = new SingleRecipeInput(inSlot);
            PressingRecipe pressing = SequencedAssemblyRecipe
                    .getRecipe(level, input, AllRecipeTypes.PRESSING.getType(), PressingRecipe.class)
                    .map(RecipeHolder::value)
                    .orElseGet(() -> level.getRecipeManager()
                            .getRecipeFor(AllRecipeTypes.PRESSING.getType(), input, level)
                            .map(h -> h.value() instanceof PressingRecipe pr ? pr : null)
                            .orElse(null));
            if (pressing == null) {
                continue;
            }
            if (level.isClientSide) {
                return InteractionResult.SUCCESS;
            }
            ACTIVE.put(pos, new ActiveProcess(
                    ProcessKind.PRESS, (ServerLevel) level, pos, player.getUUID(),
                    null, pressing, slot, inSlot.copyWithCount(1), false, false, null
            ));
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    private static ItemStack getFirstItemInBlock(Level level, BlockPos pos) {
        IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
        if (h == null) {
            return ItemStack.EMPTY;
        }
        for (int i = 0; i < h.getSlots(); i++) {
            ItemStack s = h.getStackInSlot(i);
            if (!s.isEmpty()) {
                return s.copyWithCount(1);
            }
        }
        return ItemStack.EMPTY;
    }

    private static void notifyBasinChanged(BasinBlockEntity basin) {
        try {
            Method m = BasinBlockEntity.class.getMethod("notifyChangeOfContents");
            m.invoke(basin);
        } catch (Throwable ignored) {
        }
    }

    private static HeatLevel getBasinHeatLevel(BasinBlockEntity basin) {
        try {
            Method m = BasinBlockEntity.class.getMethod("getHeatLevel");
            Object res = m.invoke(basin);
            if (res instanceof HeatLevel hl) {
                return hl;
            }
        } catch (Throwable ignored) {
        }
        return HeatLevel.NONE;
    }

    @SuppressWarnings("unchecked")
    private static RecipeHolder<SequencedAssemblyRecipe> findMatchingSequencedRecipe(Level level, ItemStack stack) {
        List<RecipeHolder<Recipe<net.neoforged.neoforge.items.wrapper.RecipeWrapper>>> all =
                (List<RecipeHolder<Recipe<net.neoforged.neoforge.items.wrapper.RecipeWrapper>>>) (List<?>)
                        level.getRecipeManager().getAllRecipesFor(AllRecipeTypes.SEQUENCED_ASSEMBLY.getType());
        for (var holder : all) {
            if (holder.value() instanceof SequencedAssemblyRecipe seq) {
                if (stack.has(AllDataComponents.SEQUENCED_ASSEMBLY)) {
                    SequencedAssembly data = stack.get(AllDataComponents.SEQUENCED_ASSEMBLY);
                    if (data != null && seq.getTransitionalItem().getItem() == stack.getItem() && data.id().equals(holder.id())) {
                        return new RecipeHolder<>(holder.id(), seq);
                    }
                } else if (seq.getIngredient().test(stack)) {
                    return new RecipeHolder<>(holder.id(), seq);
                }
            }
        }
        return null;
    }
}
