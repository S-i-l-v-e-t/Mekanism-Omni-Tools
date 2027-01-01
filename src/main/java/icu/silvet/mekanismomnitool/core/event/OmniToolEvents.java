package icu.silvet.mekanismomnitool.core.event;

import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.compat.ae2.AE2Compat;
import icu.silvet.mekanismomnitool.compat.create.CreateCompat;
import icu.silvet.mekanismomnitool.compat.ie.IECompat;
import icu.silvet.mekanismomnitool.compat.ip.IPCompat;
import icu.silvet.mekanismomnitool.compat.mekanism.MekanismCompat;
import icu.silvet.mekanismomnitool.compat.mekanism.PipetteCompat;
import icu.silvet.mekanismomnitool.compat.oritech.OritechCompat;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolState;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.mode.OritechSelectorState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Optional;

/**
 * Central event router dispatching to soft-dependency compat handlers guarded by ModList.get().isLoaded(...).
 */
public final class OmniToolEvents {
    private static final ResourceLocation LASER_RANGE_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "laser_interaction_range");

    private OmniToolEvents() {}

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        ItemStack stack = event.getItemStack();
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return;
        }
        Player player = event.getEntity();
        OmniToolState state = OmniToolStateHelper.getState(stack);
        InteractionMode mode = state.getActiveMode();

        // Shift + Right Click any block exits Oritech Enderic Laser selector state when in ORITECH_LASER sub-mode
        if (mode == InteractionMode.CONFIG_CARD
                && player.isShiftKeyDown()
                && stack.getOrDefault(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.CONFIG_CARD_MODE.get(),
                        icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.MEK_CONFIG_CARD)
                        == icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.ORITECH_LASER
                && state.getOritechSelectorState() != OritechSelectorState.IDLE) {
            if (!event.getLevel().isClientSide) {
                OmniToolStateHelper.setState(stack,
                        state.withOritechState(OritechSelectorState.IDLE, Optional.empty(), Optional.empty()));
            }
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }

        InteractionResult result = InteractionResult.PASS;
        switch (mode) {
            case WRENCH_MEK_ITEMS, WRENCH_MEK_FLUIDS, WRENCH_MEK_CHEMICALS,
                 WRENCH_MEK_ENERGY, WRENCH_MEK_HEAT, WRENCH_MEK_EMPTY,
                 WRENCH_MEK_ROTATE, WRENCH_MEK_WRENCH -> {
                if (ModList.get().isLoaded("mekanism")) {
                    result = MekanismCompat.handleConfiguratorUseOn(event, mode);
                }
            }
            case WRENCH_IE_HAMMER, WRENCH_IE_SCREWDRIVER -> {
                if (ModList.get().isLoaded("immersiveengineering")) {
                    result = IECompat.handleWrenchUseOn(event, mode);
                }
            }
            case WRENCH_CREATE -> {
                if (ModList.get().isLoaded("create")) {
                    result = CreateCompat.handleWrenchUseOn(event);
                }
            }
            case WRENCH_AE2_NET_STATUS -> {
                if (ModList.get().isLoaded("ae2")) {
                    result = AE2Compat.handleNetworkStatusUseOn(event);
                }
            }
            case CONFIG_CARD -> {
                int subMode = stack.getOrDefault(
                        icu.silvet.mekanismomnitool.core.unit.ModDataComponents.CONFIG_CARD_MODE.get(),
                        icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.MEK_CONFIG_CARD);
                switch (subMode) {
                    case icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.MEK_CONFIG_CARD -> {
                        if (ModList.get().isLoaded("mekanism")) {
                            result = MekanismCompat.handleConfigCardUseOn(event);
                        }
                    }
                    case icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.AE2_MEMORY_CARD -> {
                        if (ModList.get().isLoaded("ae2")) {
                            result = AE2Compat.handleMemoryCardUseOn(event);
                        }
                    }
                    case icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.CREATE_CLIPBOARD -> {
                        if (ModList.get().isLoaded("create")) {
                            result = CreateCompat.handleClipboardUseOn(event);
                        }
                    }
                    case icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.ORITECH_DESIGNATOR -> {
                        if (ModList.get().isLoaded("oritech")) {
                            result = OritechCompat.handleTargetDesignatorUseOn(event);
                        }
                    }
                    case icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.ORITECH_LASER -> {
                        if (ModList.get().isLoaded("oritech")) {
                            result = OritechCompat.handleEndericLaserUseOn(event, state);
                        }
                    }
                    default -> {}
                }
            }
            case PIPETTE -> {
                if (ModList.get().isLoaded("mekanism")) {
                    result = PipetteCompat.handlePipetteUseOn(event, state);
                }
                if (result == InteractionResult.PASS && ModList.get().isLoaded("create")) {
                    result = CreateCompat.handlePipetteFillingBlock(event);
                }
            }
            case QUANTUM_EXTRACTION -> {
                if (ModList.get().isLoaded("mekanism")) {
                    result = icu.silvet.mekanismomnitool.compat.mekanism.QuantumQioCompat.handleBindQioFrequency(event);
                }
                if (result == InteractionResult.PASS && ModList.get().isLoaded("ae2")) {
                    result = icu.silvet.mekanismomnitool.compat.ae2.AE2QuantumCompat.handleBindSingularityBlock(event);
                }
            }
            case PARTICLE_LAUNCHER -> {
                if (ModList.get().isLoaded("oritech")) {
                    result = OritechCompat.handleParticleLaunchUseOn(event, state);
                }
            }
            case PORTABLE_MIXER -> {
                if (ModList.get().isLoaded("create")) {
                    result = CreateCompat.handlePortableMixerUseOn(event);
                }
            }
            case PORTABLE_FORGE_HAMMER -> {
                if (ModList.get().isLoaded("create")) {
                    result = CreateCompat.handlePortableForgeHammerUseOn(event);
                }
            }
            case PORTABLE_SEQUENCER -> {
                if (ModList.get().isLoaded("create")) {
                    result = CreateCompat.handlePortableSequencerUseOn(event);
                }
            }
            case PROJECTION_ASSIST -> {
                if (!icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.isVisionActive(player)) {
                    return;
                }
                if (player.isShiftKeyDown()) {
                    result = icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.handleDeployAt(
                            player, stack, event.getPos().relative(event.getFace()));
                } else {
                    result = icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.handleEasyPlace(player, stack);
                }
            }
            default -> {}
        }

        if (result.consumesAction()) {
            event.setCancellationResult(result);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        ItemStack stack = event.getItemStack();
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return;
        }
        Player player = event.getEntity();
        OmniToolState state = OmniToolStateHelper.getState(stack);
        // Shift + Right Click air in Pipette mode resets Tank Mode single-step quota
        if (player.isShiftKeyDown() && state.getActiveMode() == InteractionMode.PIPETTE) {
            if (!event.getLevel().isClientSide) {
                var tank = stack.get(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PIPETTE_TANK.get());
                if (tank != null) {
                    stack.set(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PIPETTE_TANK.get(), tank.withResetBudget());
                }
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.pipette.budget_reset", state.pipetteStepMb()),
                        true
                );
            }
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            event.setCanceled(true);
            return;
        }
        if (!player.isShiftKeyDown()
                && state.getActiveMode() == InteractionMode.PIPETTE
                && ModList.get().isLoaded("create")) {
            InteractionResult fillResult = CreateCompat.handlePipetteFillingOffhand(event);
            if (fillResult.consumesAction()) {
                event.setCancellationResult(fillResult);
                event.setCanceled(true);
            }
            return;
        }
        if (!player.isShiftKeyDown() && state.getActiveMode() == InteractionMode.QUANTUM_EXTRACTION) {
            if (event.getLevel().isClientSide && FMLEnvironment.dist.isClient()) {
                icu.silvet.mekanismomnitool.core.radial.QuantumConfigScreen.open();
            }
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            event.setCanceled(true);
            return;
        }
        if (player.isShiftKeyDown()
                && state.getActiveMode() == InteractionMode.PARTICLE_LAUNCHER
                && ModList.get().isLoaded("oritech")) {
            InteractionResult fire = OritechCompat.handleParticleLaunchInAir(event.getLevel(), player, stack);
            if (fire.consumesAction()) {
                event.setCancellationResult(fire);
                event.setCanceled(true);
            }
            return;
        }
        if (state.getActiveMode() == InteractionMode.PROJECTION_ASSIST) {
            if (!icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.isVisionActive(player)) {
                return;
            }
            InteractionResult proj = player.isShiftKeyDown()
                    ? icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.handleDeployInAir(player, stack)
                    : icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.handleEasyPlace(player, stack);
            if (proj.consumesAction()) {
                event.setCancellationResult(proj);
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGH)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        ItemStack stack = event.getItemStack();
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return;
        }
        OmniToolState state = OmniToolStateHelper.getState(stack);
        if (state.getActiveMode() == InteractionMode.WRENCH_CREATE && ModList.get().isLoaded("create")) {
            InteractionResult result = CreateCompat.handleWrenchEntityInteract(event);
            if (result.consumesAction()) {
                event.setCancellationResult(result);
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    public static void onBlockBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        Player player = event.getPlayer();
        if (player == null || player.level().isClientSide) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return;
        }
        if (event.getLevel() instanceof net.minecraft.world.level.Level level) {
            icu.silvet.mekanismomnitool.core.mode.MultiblockBreakGuard.markIfDisassemblable(level, event.getPos());
            if (icu.silvet.mekanismomnitool.core.mode.MultiblockBreakGuard.get() != null) {
                boolean veinOff = OmniToolStateHelper.getState(stack).getVeinMode()
                        == icu.silvet.mekanismomnitool.core.mode.VeinMode.OFF;
                icu.silvet.mekanismomnitool.core.mode.ICDisassemblyCompat.applyForBreak(veinOff);
            }
        }
    }

    @SubscribeEvent
    public static void onBlockDrops(BlockDropsEvent event) {
        if (ModList.get().isLoaded("mekanism")) {
            icu.silvet.mekanismomnitool.compat.mekanism.QuantumQioCompat.handleBlockDrops(event);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        icu.silvet.mekanismomnitool.core.mode.ICDisassemblyCompat.restoreIfNeeded();
        if (ModList.get().isLoaded("create")) {
            icu.silvet.mekanismomnitool.compat.create.PortableProcessingCompat.tickActiveProcesses(event.getServer());
        }
        if (ModList.get().isLoaded("oritech")) {
            icu.silvet.mekanismomnitool.compat.oritech.OritechCompat.tickVirtualParticles(event.getServer());
        }
    }

    /**
     * Genuine vanilla Bundle-style interaction for loading/unloading particle items into the
     * High-Energy Particle Launcher Unit (§4.4) by right-clicking on Meka-Tool in inventory.
     */
    @SubscribeEvent
    public static void onItemStackedOnOther(ItemStackedOnOtherEvent event) {
        if (event.getClickAction() != ClickAction.SECONDARY) {
            return;
        }
        ItemStack slotItem = event.getStackedOnItem();
        ItemStack carried = event.getCarriedItem();

        // Bundle-style inventory interaction for Pipette Unit:
        // - Carrying container item, right-click Meka-Tool -> pull from item into pipette
        // - Carrying Meka-Tool, right-click container item -> push from pipette into item
        if (ModList.get().isLoaded("mekanism")) {
            if (OmniToolStateHelper.isMekaTool(slotItem)
                    && OmniToolStateHelper.getActiveMode(slotItem) == InteractionMode.PIPETTE
                    && !carried.isEmpty()) {
                if (PipetteCompat.handleInventoryBundleClick(event.getPlayer(), slotItem, carried, event.getCarriedSlotAccess(), true)) {
                    event.setCanceled(true);
                    return;
                }
            } else if (OmniToolStateHelper.isMekaTool(carried)
                    && OmniToolStateHelper.getActiveMode(carried) == InteractionMode.PIPETTE
                    && !slotItem.isEmpty()) {
                net.minecraft.world.entity.SlotAccess slotAccess = net.minecraft.world.entity.SlotAccess.of(
                        event.getSlot()::getItem, event.getSlot()::set);
                if (PipetteCompat.handleInventoryBundleClick(event.getPlayer(), carried, slotItem, slotAccess, false)) {
                    event.setCanceled(true);
                    return;
                }
            }
        }

        if (!OmniToolStateHelper.isMekaTool(slotItem)
                || !ModList.get().isLoaded("oritech")
                || !ModList.get().isLoaded("mekanism")) {
            return;
        }
        if (icu.silvet.mekanismomnitool.compat.mekanism.ParticleAntimatterCompat.getInstalledUnits(slotItem) <= 0) {
            return;
        }
        var dataType = icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PARTICLE_LAUNCHER.get();
        var data = slotItem.getOrDefault(dataType, icu.silvet.mekanismomnitool.core.unit.ParticleLauncherData.EMPTY);

        if (carried.isEmpty()) {
            // Empty cursor right-click Meka-Tool -> extract loaded particle stack
            if (data.hasParticle()) {
                ItemStack extracted = data.toParticleStack();
                event.getCarriedSlotAccess().set(extracted);
                slotItem.set(dataType, data.withParticle(null, 0));
                event.setCanceled(true);
            }
            return;
        }

        // Carrying an item right-click Meka-Tool -> load into particle launcher (single type, max 64)
        ResourceLocation carriedId = BuiltInRegistries.ITEM.getKey(carried.getItem());
        if (data.hasParticle() && !data.particleItemId().get().equals(carriedId)) {
            return;
        }
        int space = icu.silvet.mekanismomnitool.core.unit.ParticleLauncherData.MAX_PARTICLE_COUNT - data.particleCount();
        int toLoad = Math.min(space, carried.getCount());
        if (toLoad <= 0) {
            return;
        }
        slotItem.set(dataType, data.withParticle(carriedId, data.particleCount() + toLoad));
        carried.shrink(toLoad);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) {
            return;
        }
        var attr = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        if (attr == null) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        double bonus = (OmniToolStateHelper.isMekaTool(held) && ModList.get().isLoaded("mekanism"))
                ? MekanismCompat.getLaserRangeBonus(held)
                : 0.0;

        AttributeModifier existing = attr.getModifier(LASER_RANGE_MODIFIER_ID);
        if (bonus <= 0.0) {
            if (existing != null) {
                attr.removeModifier(LASER_RANGE_MODIFIER_ID);
            }
            return;
        }
        if (existing == null || existing.amount() != bonus) {
            attr.removeModifier(LASER_RANGE_MODIFIER_ID);
            attr.addTransientModifier(new AttributeModifier(
                    LASER_RANGE_MODIFIER_ID,
                    bonus,
                    AttributeModifier.Operation.ADD_VALUE
            ));
        }
    }
}
