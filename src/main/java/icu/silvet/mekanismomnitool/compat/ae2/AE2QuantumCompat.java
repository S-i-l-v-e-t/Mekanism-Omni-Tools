package icu.silvet.mekanismomnitool.compat.ae2;

import appeng.api.config.Actionable;
import appeng.api.features.Locatables;
import appeng.api.ids.AEComponents;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.api.upgrades.IUpgradeableObject;
import appeng.blockentity.qnb.QuantumBridgeBlockEntity;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.crafting.CraftAmountMenu;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

/**
 * AE2 Quantum Entangled Singularity integration for Quantum Extraction Unit (§4.3):
 * - Mutually exclusive with QIO (binding a singularity clears any bound QIO frequency).
 * - Directly installs upgrade cards into machines without touching player inventory (zero ghost items).
 * - When stock is short and crafting is enabled, opens AE2's native CraftAmountMenu (supporting BOTH
 *   Pattern Providers via isCraftable AND ME Level Emitters via canEmitFor) so the player confirms the job.
 */
public final class AE2QuantumCompat {
    private AE2QuantumCompat() {}

    @Nullable
    public static IGridNode resolveActionNode(Level level, long singularityId) {
        if (singularityId == 0L || level.isClientSide) {
            return null;
        }
        IActionHost host = Locatables.quantumNetworkBridges().get(level, singularityId);
        if (host == null) {
            host = Locatables.quantumNetworkBridges().get(level, -singularityId);
        }
        if (host == null) {
            return null;
        }
        IGridNode node = host.getActionableNode();
        return node != null && node.isActive() ? node : null;
    }

    @Nullable
    public static IGrid resolveGrid(Level level, long singularityId) {
        IGridNode node = resolveActionNode(level, singularityId);
        return node != null ? node.getGrid() : null;
    }

    public static InteractionResult handleBindSingularityBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        BlockEntity be = event.getLevel().getBlockEntity(event.getPos());
        if (!(be instanceof QuantumBridgeBlockEntity bridge)) {
            return InteractionResult.PASS;
        }
        long id = bridge.getQEFrequency();
        if (id == 0L) {
            return InteractionResult.PASS;
        }
        if (event.getLevel().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        ItemStack tool = event.getItemStack();
        QuantumExtractionData data = tool.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        // Mutually exclusive: clears QIO frequency automatically
        tool.set(ModDataComponents.QUANTUM_EXTRACTION.get(), data.withSingularityId(id));
        player.displayClientMessage(
                Component.translatable("message.mekanismomnitool.quantum.bound_ae2", Long.toHexString(id)),
                true
        );
        return InteractionResult.CONSUME;
    }

    public static boolean bindSingularityFromStack(Player player, ItemStack tool, ItemStack candidate) {
        if (candidate.isEmpty() || !candidate.has(AEComponents.ENTANGLED_SINGULARITY_ID)) {
            return false;
        }
        long id = candidate.getOrDefault(AEComponents.ENTANGLED_SINGULARITY_ID, 0L);
        if (id == 0L) {
            return false;
        }
        QuantumExtractionData data = tool.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        tool.set(ModDataComponents.QUANTUM_EXTRACTION.get(), data.withSingularityId(id));
        player.displayClientMessage(
                Component.translatable("message.mekanismomnitool.quantum.bound_ae2", Long.toHexString(id)),
                true
        );
        return true;
    }

    public static ItemStack insertDropToAE2(ServerPlayer player, long singularityId, ItemStack drop) {
        IGrid grid = resolveGrid(player.level(), singularityId);
        if (grid == null || drop.isEmpty()) {
            return drop;
        }
        AEItemKey key = AEItemKey.of(drop);
        long inserted = grid.getStorageService().getInventory()
                .insert(key, drop.getCount(), Actionable.MODULATE, IActionSource.ofPlayer(player));
        if (inserted >= drop.getCount()) {
            return ItemStack.EMPTY;
        }
        return drop.copyWithCount((int) (drop.getCount() - inserted));
    }

    /**
     * If the player is linked to an AE2 quantum network and the item is craftable or emittable,
     * opens AE2's native CraftAmountMenu so the player can confirm the crafting job.
     * Returns true if the menu was opened.
     */
    public static boolean tryOpenCraftAmountMenu(ServerPlayer player, ItemStack tool, ItemStack template, int amount) {
        if (amount <= 0 || template.isEmpty()) {
            return false;
        }
        QuantumExtractionData data = tool.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        if (!data.enabled() || !data.hasSingularity()) {
            return false;
        }
        IGrid grid = resolveGrid(player.level(), data.ae2SingularityId());
        if (grid == null) {
            return false;
        }
        AEItemKey key = AEItemKey.of(template);
        ICraftingService crafting = grid.getCraftingService();
        if (crafting.isCraftable(key) || crafting.canEmitFor(key)) {
            CraftAmountMenu.open(
                    player,
                    MenuLocators.forHand(player, InteractionHand.MAIN_HAND),
                    key,
                    amount
            );
            return true;
        }
        return false;
    }

    /**
     * Extracts up to `count` of the given upgrade item from the linked AE2 quantum network without touching player inventory.
     * If stock is short and autoCraft is true and AE2 can craft/emit it, opens AE2's native CraftAmountMenu!
     */
    public static int extractOrOrderUpgrade(ServerPlayer player, ItemStack tool, ItemStack template, int count, boolean autoCraft) {
        if (count <= 0 || template.isEmpty()) {
            return 0;
        }
        QuantumExtractionData data = tool.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        if (!data.hasSingularity()) {
            icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] extractOrOrderUpgrade: no singularity bound");
            return 0;
        }
        IGrid grid = resolveGrid(player.level(), data.ae2SingularityId());
        if (grid == null) {
            icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] extractOrOrderUpgrade: grid null for singularity #{}", Long.toHexString(data.ae2SingularityId()));
            return 0;
        }
        AEItemKey key = AEItemKey.of(template);
        IActionSource source = IActionSource.ofPlayer(player);
        MEStorage storage = grid.getStorageService().getInventory();

        long extracted = storage.extract(key, count, Actionable.MODULATE, source);
        long missing = count - extracted;
        icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] extractOrOrderUpgrade: item={}, req={}, extracted={}, missing={}, autoCraft={}",
                template.getItem(), count, extracted, missing, autoCraft);
        if (missing > 0L && autoCraft) {
            ICraftingService crafting = grid.getCraftingService();
            boolean craftable = crafting.isCraftable(key);
            boolean emittable = crafting.canEmitFor(key);
            icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] craftable={}, emittable={}", craftable, emittable);
            if (craftable || emittable) {
                CraftAmountMenu.open(
                        player,
                        MenuLocators.forHand(player, InteractionHand.MAIN_HAND),
                        key,
                        (int) Math.min(Integer.MAX_VALUE, missing)
                );
            }
        }
        return (int) extracted;
    }

    /**
     * Directly inserts missing exported upgrade cards into the target AE2 IUpgradeableObject AFTER MemoryCard paste,
     * pulling straight from linked AE2/QIO storage — NEVER touching player inventory (zero ghost items!).
     * If a card is short and craftable/emittable in AE2, opens AE2's native CraftAmountMenu for the player.
     */
    public static void syncAe2UpgradesAfterPaste(
            ServerPlayer player,
            Level level,
            BlockPos pos,
            Vec3 hitLocation,
            ItemStack realHeld,
            ItemStack virtualCard
    ) {
        if (player.getAbilities().instabuild) {
            icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] syncAe2UpgradesAfterPaste: skipped (creative)");
            return;
        }
        var exported = virtualCard.get(AEComponents.EXPORTED_UPGRADES);
        if (exported == null || exported.upgrades().isEmpty()) {
            icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] syncAe2UpgradesAfterPaste: no EXPORTED_UPGRADES");
            return;
        }
        IUpgradeableObject upgradeable = findUpgradeable(level, pos, hitLocation);
        if (upgradeable == null) {
            icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] syncAe2UpgradesAfterPaste: upgradeable null at {}", pos);
            return;
        }
        var data = realHeld.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        boolean autoCraft = net.neoforged.fml.ModList.get().isLoaded("mekanism")
                && icu.silvet.mekanismomnitool.compat.mekanism.OmniToolModules.QuantumExtractionModule.isAutoCraftUpgrades(realHeld);
        var upgradesInv = upgradeable.getUpgrades();
        icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] syncAe2UpgradesAfterPaste: target={}, desired={}, autoCraft={}, hasSing={}, hasQio={}",
                upgradeable.getClass().getSimpleName(), exported.upgrades(), autoCraft, data.hasSingularity(), data.hasQioFrequency());

        AEItemKey firstMissingKey = null;
        int firstMissingAmount = 0;

        for (ItemStack desired : exported.upgrades()) {
            if (desired.isEmpty()) {
                continue;
            }
            int installed = upgradeable.getInstalledUpgrades(desired.getItem());
            int missing = desired.getCount() - installed;
            icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] upgrade {}: desired={}, installed={}, missing={}",
                    desired.getItem(), desired.getCount(), installed, missing);
            if (missing <= 0) {
                continue;
            }
            int pulled = 0;
            if (data.hasSingularity()) {
                pulled = extractOrOrderUpgrade(player, realHeld, desired, missing, false);
            } else if (data.hasQioFrequency() && net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
                pulled = icu.silvet.mekanismomnitool.compat.mekanism.QuantumQioCompat
                        .extractUpgradeFromQio(player, data, desired, missing);
            }
            if (pulled > 0) {
                ItemStack remainder = upgradesInv.addItems(desired.copyWithCount(pulled));
                if (!remainder.isEmpty()) {
                    if (data.hasSingularity()) {
                        insertDropToAE2(player, data.ae2SingularityId(), remainder);
                    } else if (data.hasQioFrequency() && net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
                        var freq = icu.silvet.mekanismomnitool.compat.mekanism.QuantumQioCompat.resolveQioFrequency(player, data);
                        if (freq != null) {
                            freq.addItem(remainder);
                        }
                    }
                }
            }
            int stillMissing = missing - pulled;
            if (stillMissing > 0 && firstMissingKey == null && autoCraft && data.hasSingularity()) {
                IGrid grid = resolveGrid(player.level(), data.ae2SingularityId());
                if (grid != null) {
                    AEItemKey key = AEItemKey.of(desired);
                    ICraftingService crafting = grid.getCraftingService();
                    boolean craftable = crafting.isCraftable(key);
                    boolean emittable = crafting.canEmitFor(key);
                    icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] stillMissing={}: craftable={}, emittable={}",
                            stillMissing, craftable, emittable);
                    if (craftable || emittable) {
                        firstMissingKey = key;
                        firstMissingAmount = stillMissing;
                    }
                }
            }
        }

        if (firstMissingKey != null) {
            icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug("[Quantum] Opening CraftAmountMenu for {}x {}", firstMissingAmount, firstMissingKey);
            CraftAmountMenu.open(
                    player,
                    MenuLocators.forHand(player, InteractionHand.MAIN_HAND),
                    firstMissingKey,
                    firstMissingAmount
            );
        }
    }

    public static boolean extractOneFromAe2(ServerPlayer player, QuantumExtractionData data, ItemStack template) {
        if (template.isEmpty() || !data.hasSingularity()) {
            return false;
        }
        IGrid grid = resolveGrid(player.level(), data.ae2SingularityId());
        if (grid == null) {
            return false;
        }
        MEStorage storage = grid.getStorageService().getInventory();
        AEItemKey key = AEItemKey.of(template);
        if (key == null) {
            return false;
        }
        long extracted = storage.extract(key, 1, Actionable.MODULATE, IActionSource.ofPlayer(player));
        return extracted >= 1;
    }

    public static boolean extractFluidFromAe2(ServerPlayer player, QuantumExtractionData data, net.minecraft.world.level.material.Fluid fluid, int amountMb) {
        if (!data.enabled() || !data.hasSingularity() || amountMb <= 0) {
            return false;
        }
        IGrid grid = resolveGrid(player.level(), data.ae2SingularityId());
        if (grid == null) {
            return false;
        }
        AEFluidKey key = AEFluidKey.of(fluid);
        MEStorage storage = grid.getStorageService().getInventory();
        IActionSource source = IActionSource.ofPlayer(player);
        if (storage.extract(key, amountMb, Actionable.SIMULATE, source) < amountMb) {
            return false;
        }
        return storage.extract(key, amountMb, Actionable.MODULATE, source) >= amountMb;
    }

    /**
     * Soft-dependency extraction for Mekanism chemicals stored in an AE2 network (e.g. via Applied Mekanistics).
     * Matches any non-item, non-fluid AEKey whose ResourceLocation ID matches chemicalId.
     */
    public static boolean extractChemicalFromAe2(
            ServerPlayer player,
            QuantumExtractionData data,
            net.minecraft.resources.ResourceLocation chemicalId,
            long amountMb
    ) {
        if (!data.enabled() || !data.hasSingularity() || chemicalId == null || amountMb <= 0L) {
            return false;
        }
        IGrid grid = resolveGrid(player.level(), data.ae2SingularityId());
        if (grid == null) {
            return false;
        }
        MEStorage storage = grid.getStorageService().getInventory();
        IActionSource source = IActionSource.ofPlayer(player);
        for (var entry : storage.getAvailableStacks()) {
            AEKey key = entry.getKey();
            if (key instanceof AEItemKey || key instanceof AEFluidKey) {
                continue;
            }
            if (chemicalId.equals(key.getId()) && entry.getLongValue() >= amountMb) {
                if (storage.extract(key, amountMb, Actionable.SIMULATE, source) >= amountMb) {
                    return storage.extract(key, amountMb, Actionable.MODULATE, source) >= amountMb;
                }
            }
        }
        return false;
    }

    @Nullable
    private static IUpgradeableObject findUpgradeable(Level level, BlockPos pos, Vec3 hitLocation) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof IUpgradeableObject obj) {
            return obj;
        }
        if (be instanceof IPartHost host) {
            Vec3 local = hitLocation.subtract(pos.getX(), pos.getY(), pos.getZ());
            IPart part = host.selectPartLocal(local).part;
            if (part instanceof IUpgradeableObject partObj) {
                return partObj;
            }
        }
        return null;
    }
}
