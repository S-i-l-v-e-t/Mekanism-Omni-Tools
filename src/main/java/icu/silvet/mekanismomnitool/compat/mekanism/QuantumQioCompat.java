package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData;
import mekanism.api.Action;
import mekanism.api.gear.IModuleContainer;
import mekanism.api.gear.IModuleHelper;
import mekanism.api.security.SecurityMode;
import mekanism.common.content.qio.QIOFrequency;
import mekanism.common.lib.frequency.Frequency;
import mekanism.common.lib.frequency.FrequencyType;
import mekanism.common.lib.frequency.IFrequencyHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

/**
 * Storage & drop routing handler for the Quantum Extraction Unit (§4.3).
 * Mutually exclusive: binds EITHER a Mekanism QIO frequency OR an AE2 Quantum Entangled Singularity.
 */
public final class QuantumQioCompat {
    private QuantumQioCompat() {}

    public static InteractionResult handleBindQioFrequency(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        BlockEntity be = event.getLevel().getBlockEntity(event.getPos());
        if (!(be instanceof IFrequencyHandler freqHandler)) {
            return InteractionResult.PASS;
        }
        QIOFrequency freq = freqHandler.getFrequency(FrequencyType.QIO);
        if (freq == null) {
            return InteractionResult.PASS;
        }
        if (event.getLevel().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        ItemStack tool = event.getItemStack();
        QuantumExtractionData data = tool.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        // Mutually exclusive: clears AE2 singularity automatically
        tool.set(ModDataComponents.QUANTUM_EXTRACTION.get(),
                data.withQioFrequency(freq.getName(), freq.getOwner(), freq.getSecurity().name()));
        player.displayClientMessage(
                Component.translatable("message.mekanismomnitool.quantum.bound_qio", freq.getName(), freq.getSecurity().name()),
                true
        );
        return InteractionResult.CONSUME;
    }

    /**
     * Surgical direct drop routing for callers that bypass BlockDropsEvent (e.g. IC QueueProcessor).
     * Returns any remainder that could not be inserted (or the original stack if Quantum Extraction is inactive).
     */
    public static ItemStack routeDirectDrop(ServerPlayer player, ItemStack tool, ItemStack drop) {
        if (player == null || drop.isEmpty() || !OmniToolStateHelper.isMekaTool(tool)) {
            return drop;
        }
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(tool);
        if (container == null || !container.hasEnabled(OmniToolModules.QUANTUM_EXTRACTION_UNIT)) {
            return drop;
        }
        QuantumExtractionData data = tool.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        if (!data.enabled()) {
            return drop;
        }
        boolean inventoryFirst = data.inventoryFirst();
        boolean useQio = data.hasQioFrequency();
        boolean useAe2 = !useQio && data.hasSingularity() && ModList.get().isLoaded("ae2");
        if (!inventoryFirst && !useQio && !useAe2) {
            return drop;
        }
        QIOFrequency freq = useQio ? resolveQioFrequency(player, data) : null;
        if (useQio && freq == null && !inventoryFirst) {
            return drop;
        }
        boolean whitelist = OmniToolModules.QuantumExtractionModule.isWhitelist(tool);
        boolean voidUnstackable = OmniToolModules.QuantumExtractionModule.isVoidUnstackable(tool);
        if (voidUnstackable && drop.getMaxStackSize() <= 1) {
            return ItemStack.EMPTY;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(drop.getItem());
        if (!data.passesFilter(id, whitelist)) {
            return drop;
        }
        ItemStack remainder = drop.copy();
        if (inventoryFirst) {
            player.getInventory().add(remainder);
            if (!remainder.isEmpty()) {
                if (useQio && freq != null) {
                    remainder = freq.addItem(remainder);
                } else if (useAe2) {
                    remainder = icu.silvet.mekanismomnitool.compat.ae2.AE2QuantumCompat
                            .insertDropToAE2(player, data.ae2SingularityId(), remainder);
                }
            }
        } else {
            if (useQio && freq != null) {
                remainder = freq.addItem(remainder);
            } else if (useAe2) {
                remainder = icu.silvet.mekanismomnitool.compat.ae2.AE2QuantumCompat
                        .insertDropToAE2(player, data.ae2SingularityId(), remainder);
            }
        }
        return remainder;
    }

    public static void handleBlockDrops(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack tool = event.getTool();
        if (!OmniToolStateHelper.isMekaTool(tool)) {
            return;
        }
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(tool);
        boolean hasQuantum = container != null && container.hasEnabled(OmniToolModules.QUANTUM_EXTRACTION_UNIT);
        QuantumExtractionData data = tool.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        if (!hasQuantum || !data.enabled()) {
            return;
        }
        boolean inventoryFirst = data.inventoryFirst();
        boolean useQio = data.hasQioFrequency();
        boolean useAe2 = !useQio && data.hasSingularity() && ModList.get().isLoaded("ae2");
        if (!inventoryFirst && !useQio && !useAe2) {
            return;
        }
        QIOFrequency freq = useQio ? resolveQioFrequency(player, data) : null;
        if (useQio && freq == null && !inventoryFirst) {
            return;
        }
        boolean whitelist = OmniToolModules.QuantumExtractionModule.isWhitelist(tool);
        boolean voidUnstackable = OmniToolModules.QuantumExtractionModule.isVoidUnstackable(tool);

        Iterator<ItemEntity> it = event.getDrops().iterator();
        while (it.hasNext()) {
            ItemEntity entity = it.next();
            ItemStack drop = entity.getItem();
            if (drop.isEmpty()) {
                continue;
            }
            if (voidUnstackable && drop.getMaxStackSize() <= 1) {
                it.remove();
                continue;
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(drop.getItem());
            if (!data.passesFilter(id, whitelist)) {
                continue;
            }
            ItemStack remainder = drop.copy();
            if (inventoryFirst) {
                // Inventory mode: insert into player inventory first, overflow into network, fallback to world drop.
                player.getInventory().add(remainder);
                if (!remainder.isEmpty()) {
                    if (useQio && freq != null) {
                        remainder = freq.addItem(remainder);
                    } else if (useAe2) {
                        remainder = icu.silvet.mekanismomnitool.compat.ae2.AE2QuantumCompat
                                .insertDropToAE2(player, data.ae2SingularityId(), remainder);
                    }
                }
            } else {
                // Storage Network mode: directly into QIO or AE2; remainder falls back to world drop.
                if (useQio && freq != null) {
                    remainder = freq.addItem(remainder);
                } else if (useAe2) {
                    remainder = icu.silvet.mekanismomnitool.compat.ae2.AE2QuantumCompat
                            .insertDropToAE2(player, data.ae2SingularityId(), remainder);
                }
            }
            if (remainder.isEmpty()) {
                it.remove();
            } else {
                entity.setItem(remainder);
            }
        }
    }

    public static int extractUpgradeFromQio(ServerPlayer player, QuantumExtractionData data, ItemStack template, int needed) {
        if (needed <= 0 || template.isEmpty() || !data.hasQioFrequency()) {
            return 0;
        }
        QIOFrequency freq = resolveQioFrequency(player, data);
        if (freq == null) {
            return 0;
        }
        return (int) freq.massExtract(template, needed, Action.EXECUTE);
    }

    @Nullable
    public static QIOFrequency resolveQioFrequency(Player player, QuantumExtractionData data) {
        if (!data.hasQioFrequency()) {
            return null;
        }
        SecurityMode mode;
        try {
            mode = SecurityMode.valueOf(data.qioSecurity().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            mode = SecurityMode.PUBLIC;
        }
        UUID owner = data.qioOwnerUuid().orElse(player.getUUID());
        Frequency.FrequencyIdentity identity = new Frequency.FrequencyIdentity(data.qioFreqName().get(), mode, owner);
        return FrequencyType.QIO.getFrequency(identity, player.getUUID());
    }
}
