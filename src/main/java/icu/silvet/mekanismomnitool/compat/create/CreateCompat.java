package icu.silvet.mekanismomnitool.compat.create;

import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import com.simibubi.create.content.equipment.clipboard.ClipboardContent;
import com.simibubi.create.content.equipment.clipboard.ClipboardOverrides.ClipboardType;
import com.simibubi.create.content.fluids.spout.FillingBySpout;
import com.simibubi.create.content.kinetics.belt.behaviour.TransportedItemStackHandlerBehaviour;
import com.simibubi.create.content.kinetics.belt.behaviour.TransportedItemStackHandlerBehaviour.TransportedResult;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import icu.silvet.mekanismomnitool.compat.mekanism.PipetteCompat;
import icu.silvet.mekanismomnitool.core.mode.OmniToolState;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.PipetteTankData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Soft-dependency Create compatibility handler.
 * Looks up Create's Wrench via registry (no Registrate compile dependency) and delegates directly to WrenchItem.useOn.
 */
public final class CreateCompat {
    public static final ResourceLocation WRENCH_ID = ResourceLocation.fromNamespaceAndPath("create", "wrench");

    private CreateCompat() {}

    public static Item getWrenchItem() {
        return BuiltInRegistries.ITEM.get(WRENCH_ID);
    }

    public static InteractionResult handleWrenchUseOn(PlayerInteractEvent.RightClickBlock event) {
        Item wrench = getWrenchItem();
        if (wrench == Items.AIR) {
            return InteractionResult.PASS;
        }
        Level level = event.getLevel();
        Player player = event.getEntity();
        var hand = event.getHand();
        ItemStack realHeld = player.getItemInHand(hand);
        ItemStack virtualWrench = wrench.getDefaultInstance();

        // Swap virtual wrench into player's hand so all Create blocks checking AllItems.WRENCH.isIn(held)
        // (Mechanical Crafter merging via EdgeInteractionHandler, Belt/Funnel/Ejector/Valve/Deployer/Station, etc.) work natively.
        InteractionResult result;
        player.setItemInHand(hand, virtualWrench);
        try {
            com.simibubi.create.foundation.blockEntity.behaviour.edgeInteraction.EdgeInteractionHandler
                    .onBlockActivated(event);
            if (event.isCanceled()) {
                return event.getCancellationResult();
            }
            result = level.getBlockState(event.getPos())
                    .useItemOn(virtualWrench, level, player, hand, event.getHitVec())
                    .result();
            if (result == InteractionResult.PASS) {
                UseOnContext ctx = new UseOnContext(level, player, hand, virtualWrench, event.getHitVec());
                result = virtualWrench.useOn(ctx);
            }
        } finally {
            player.setItemInHand(hand, realHeld);
        }
        return result;
    }

    /**
     * Entity interaction delegation for Create Wrench mode (picking up Minecart Contraptions,
     * interacting with Contraptions/Trains/Blueprints, etc.).
     */
    public static InteractionResult handleWrenchEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Item wrench = getWrenchItem();
        if (wrench == Items.AIR) {
            return InteractionResult.PASS;
        }
        Player player = event.getEntity();
        var hand = event.getHand();
        ItemStack realHeld = player.getItemInHand(hand);
        ItemStack virtualWrench = wrench.getDefaultInstance();

        InteractionResult result;
        player.setItemInHand(hand, virtualWrench);
        try {
            if (player.isShiftKeyDown()) {
                com.simibubi.create.content.contraptions.mounted.MinecartContraptionItem
                        .wrenchCanBeUsedToPickUpMinecartContraptions(event);
                if (event.isCanceled()) {
                    return event.getCancellationResult();
                }
            }
            result = event.getTarget().interact(player, hand);
        } finally {
            player.setItemInHand(hand, realHeld);
        }
        return result;
    }

    /**
     * Create Clipboard copy/paste support for CONFIG_CARD mode:
     * - Shift + Right Click copies machine settings into Meka-Tool's Create CLIPBOARD_CONTENT component.
     * - Right Click pastes copied settings onto a compatible Create SmartBlockEntity.
     */
    public static InteractionResult handleClipboardUseOn(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        if (!(level.getBlockEntity(pos) instanceof SmartBlockEntity smartBE)) {
            return InteractionResult.PASS;
        }
        Player player = event.getEntity();
        ItemStack tool = event.getItemStack();
        boolean copy = player.isShiftKeyDown();

        ClipboardContent content = tool.getOrDefault(AllDataComponents.CLIPBOARD_CONTENT, ClipboardContent.EMPTY);
        CompoundTag tag = copy ? new CompoundTag() : content.copiedValues().orElse(null);
        if (!copy && tag == null) {
            return InteractionResult.PASS;
        }

        boolean anyValid = false;
        boolean anySuccess = false;
        try {
            Object obj = smartBE;
            @SuppressWarnings("unchecked")
            Iterable<BlockEntityBehaviour> behaviours = (Iterable<BlockEntityBehaviour>)
                    obj.getClass().getMethod("getAllBehaviours").invoke(obj);
            for (BlockEntityBehaviour behaviour : behaviours) {
                if (!(behaviour instanceof ClipboardCloneable cc)) {
                    continue;
                }
                anyValid = true;
                String key = cc.getClipboardKey();
                if (copy) {
                    CompoundTag sub = new CompoundTag();
                    if (cc.writeToClipboard(level.registryAccess(), sub, event.getFace())) {
                        anySuccess = true;
                        tag.put(key, sub);
                    }
                } else {
                    anySuccess |= cc.readFromClipboard(level.registryAccess(), tag.getCompound(key), player, event.getFace(), level.isClientSide());
                }
            }
        } catch (Throwable ignored) {
        }
        if ((Object) smartBE instanceof ClipboardCloneable ccbe) {
            anyValid = true;
            String key = ccbe.getClipboardKey();
            if (copy) {
                CompoundTag sub = new CompoundTag();
                if (ccbe.writeToClipboard(level.registryAccess(), sub, event.getFace())) {
                    anySuccess = true;
                    tag.put(key, sub);
                }
            } else {
                anySuccess |= ccbe.readFromClipboard(level.registryAccess(), tag.getCompound(key), player, event.getFace(), level.isClientSide());
            }
        }
        if (!anyValid) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide && anySuccess) {
            if (copy) {
                ClipboardContent updated = content.setType(ClipboardType.WRITTEN).setCopiedValues(tag);
                tool.set(AllDataComponents.CLIPBOARD_CONTENT, updated);
                String descId = level.getBlockState(pos).getBlock().getDescriptionId();
                tool.set(ModDataComponents.LAST_CONFIG_SOURCE.get(), "create:" + descId);
                tool.set(ModDataComponents.LAST_CREATE_CLIPBOARD_SOURCE.get(), descId);
            }
            player.displayClientMessage(Component
                    .translatable(copy ? "create.clipboard.copied_from" : "create.clipboard.pasted_to",
                            level.getBlockState(pos).getBlock().getName().withStyle(ChatFormatting.WHITE))
                    .withStyle(ChatFormatting.GREEN), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    public static boolean tryProcessOneOnTransported(
            Level level,
            BlockPos pos,
            Function<ItemStack, List<ItemStack>> processor
    ) {
        TransportedItemStackHandlerBehaviour behaviour =
                BlockEntityBehaviour.get(level, pos, TransportedItemStackHandlerBehaviour.TYPE);
        if (behaviour == null) {
            return false;
        }
        boolean[] processed = {false};
        behaviour.handleProcessingOnAllItems(transported -> {
            if (processed[0] || transported.stack.isEmpty()) {
                return TransportedResult.doNothing();
            }
            List<ItemStack> outputs = processor.apply(transported.stack.copyWithCount(1));
            if (outputs == null) {
                return TransportedResult.doNothing();
            }
            processed[0] = true;
            List<TransportedItemStack> outTransported = new ArrayList<>(outputs.size());
            for (ItemStack out : outputs) {
                if (!out.isEmpty()) {
                    TransportedItemStack copy = transported.copy();
                    copy.stack = out.copy();
                    outTransported.add(copy);
                }
            }
            if (transported.stack.getCount() <= 1) {
                return outTransported.isEmpty()
                        ? TransportedResult.removeItem()
                        : TransportedResult.convertTo(outTransported);
            }
            TransportedItemStack left = transported.copy();
            left.stack.shrink(1);
            return TransportedResult.convertToAndLeaveHeld(outTransported, left);
        });
        return processed[0];
    }

    public static void insertOrDropAbove(Level level, BlockPos pos, IItemHandler handler, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemStack rem = ItemHandlerHelper.insertItemStacked(handler, stack, false);
        if (!rem.isEmpty()) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, rem);
        }
    }

    public static InteractionResult handlePipetteFillingBlock(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        ItemStack tool = event.getItemStack();
        BlockPos pos = event.getPos();
        if (player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        IItemHandler itemHandler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, event.getFace());
        if (itemHandler == null) {
            return InteractionResult.PASS;
        }
        FluidStack available = getPipetteFluid(level, tool);
        if (available.isEmpty()) {
            return InteractionResult.PASS;
        }

        // Prefer Create's native TransportedItemStackHandlerBehaviour (Depot / Belt) so outputs stay on the depot
        if (BlockEntityBehaviour.get(level, pos, TransportedItemStackHandlerBehaviour.TYPE) != null) {
            if (level.isClientSide) {
                for (int slot = 0; slot < itemHandler.getSlots(); slot++) {
                    ItemStack inSlot = itemHandler.getStackInSlot(slot);
                    if (inSlot.isEmpty()) {
                        continue;
                    }
                    int required = FillingBySpout.getRequiredAmountForItem(level, inSlot, available);
                    if (required > 0 && required <= available.getAmount()) {
                        return InteractionResult.SUCCESS;
                    }
                }
                return InteractionResult.PASS;
            }
            ItemStack[] filledRef = {ItemStack.EMPTY};
            int[] reqRef = {0};
            boolean[] denied = {false};
            boolean done = tryProcessOneOnTransported(level, pos, single -> {
                int required = FillingBySpout.getRequiredAmountForItem(level, single, available);
                if (required <= 0 || required > available.getAmount()) {
                    return null;
                }
                if (!canPayForFilling(player, tool, required)) {
                    denied[0] = true;
                    return null;
                }
                ItemStack result = FillingBySpout.fillItem(level, required, single, available.copy());
                if (result.isEmpty()) {
                    return null;
                }
                payForFilling(player, tool, required);
                filledRef[0] = result.copy();
                reqRef[0] = required;
                return List.of(result);
            });
            if (denied[0]) {
                return InteractionResult.FAIL;
            }
            if (done) {
                level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 0.7F, 1.0F);
                player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.filled_item",
                        filledRef[0].getHoverName(), reqRef[0]), true);
                return InteractionResult.CONSUME;
            }
            return InteractionResult.PASS;
        }

        for (int slot = 0; slot < itemHandler.getSlots(); slot++) {
            ItemStack inSlot = itemHandler.getStackInSlot(slot);
            if (inSlot.isEmpty()) {
                continue;
            }
            int required = FillingBySpout.getRequiredAmountForItem(level, inSlot, available);
            if (required <= 0 || required > available.getAmount()) {
                continue;
            }
            if (!level.isClientSide) {
                if (!canPayForFilling(player, tool, required)) {
                    return InteractionResult.FAIL;
                }
                ItemStack extracted = itemHandler.extractItem(slot, 1, false);
                if (extracted.isEmpty()) {
                    continue;
                }
                FluidStack fluidCopy = available.copy();
                ItemStack result = FillingBySpout.fillItem(level, required, extracted, fluidCopy);
                if (!result.isEmpty()) {
                    payForFilling(player, tool, required);
                    insertOrDropAbove(level, pos, itemHandler, result);
                    level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 0.7F, 1.0F);
                    player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.filled_item",
                            result.getHoverName(), required), true);
                    return InteractionResult.CONSUME;
                }
                // Rollback if FillingBySpout returned empty
                itemHandler.insertItem(slot, extracted, false);
            } else {
                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.PASS;
    }

    public static InteractionResult handlePipetteFillingOffhand(PlayerInteractEvent.RightClickItem event) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        ItemStack tool = event.getItemStack();
        if (player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        ItemStack offhand = player.getOffhandItem();
        if (offhand.isEmpty()) {
            return InteractionResult.PASS;
        }
        FluidStack available = getPipetteFluid(level, tool);
        if (available.isEmpty()) {
            return InteractionResult.PASS;
        }
        int required = FillingBySpout.getRequiredAmountForItem(level, offhand, available);
        if (required <= 0 || required > available.getAmount()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!canPayForFilling(player, tool, required)) {
            return InteractionResult.FAIL;
        }
        FluidStack fluidCopy = available.copy();
        ItemStack result = FillingBySpout.fillItem(level, required, offhand, fluidCopy);
        if (result.isEmpty()) {
            return InteractionResult.PASS;
        }
        payForFilling(player, tool, required);
        player.getInventory().placeItemBackInInventory(result);
        level.playSound(null, player.blockPosition(), SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 0.7F, 1.0F);
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.pipette.filled_item",
                result.getHoverName(), required), true);
        return InteractionResult.CONSUME;
    }

    private static FluidStack getPipetteFluid(Level level, ItemStack tool) {
        if (ModList.get().isLoaded("mekanism")) {
            return PipetteCompat.getAvailableFluidForFilling(level, tool);
        }
        PipetteTankData data = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        return data.toFluidStack();
    }

    private static boolean canPayForFilling(Player player, ItemStack tool, int required) {
        if (ModList.get().isLoaded("mekanism")) {
            return PipetteCompat.consumeFluidForFilling(player, tool, required, false);
        }
        PipetteTankData data = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        return !data.isFluidEmpty() && data.fluidAmount() >= required;
    }

    private static void payForFilling(Player player, ItemStack tool, int required) {
        if (ModList.get().isLoaded("mekanism")) {
            PipetteCompat.consumeFluidForFilling(player, tool, required, true);
            return;
        }
        PipetteTankData data = tool.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        int remaining = Math.max(0, data.fluidAmount() - required);
        ResourceLocation id = remaining > 0 ? data.fluidId().orElse(null) : null;
        tool.set(ModDataComponents.PIPETTE_TANK.get(), data.withFluid(id, remaining));
    }

    public static InteractionResult handlePortableMixerUseOn(PlayerInteractEvent.RightClickBlock event) {
        return PortableProcessingCompat.handleMixerUseOn(event);
    }

    public static InteractionResult handlePortableForgeHammerUseOn(PlayerInteractEvent.RightClickBlock event) {
        return PortableProcessingCompat.handleForgeHammerUseOn(event);
    }

    public static InteractionResult handlePortableSequencerUseOn(PlayerInteractEvent.RightClickBlock event) {
        return PortableProcessingCompat.handleSequencerUseOn(event);
    }

    public static InteractionResult handleProjectionUseOn(PlayerInteractEvent.RightClickBlock event, OmniToolState state) {
        return InteractionResult.PASS;
    }

    /**
     * Converts invalid rotated/mirrored BlockStates into AIR as required by plan.md §4.7.
     */
    public static BlockState sanitizeStateForPlacement(BlockState candidate) {
        if (candidate == null || candidate.isAir()) {
            return Blocks.AIR.defaultBlockState();
        }
        return candidate;
    }
}
