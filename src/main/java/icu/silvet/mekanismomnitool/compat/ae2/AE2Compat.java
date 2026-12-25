package icu.silvet.mekanismomnitool.compat.ae2;

import appeng.api.networking.GridHelper;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.blockentity.networking.ControllerBlockEntity;
import appeng.core.definitions.AEItems;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.networktool.NetworkStatusMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Soft-dependency Applied Energistics 2 compatibility handler.
 * - Network Status: opens AE2's native NetworkStatusMenu using MenuOpener + AE2ItemMenuHostLocatorMixin.
 * - Memory Card: delegates directly to the target block's useItemOn with an AE2 MemoryCardItem
 *   (syncing ONLY ae2:* DataComponents to/from Meka-Tool so Meka-Tool state is never overwritten).
 */
public final class AE2Compat {
    private AE2Compat() {}

    public static InteractionResult handleNetworkStatusUseOn(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        IInWorldGridNodeHost host = GridHelper.getNodeHost(level, pos);
        if (host == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (host instanceof ControllerBlockEntity controller) {
            MenuOpener.open(NetworkStatusMenu.CONTROLLER_TYPE, player, MenuLocators.forBlockEntity(controller));
            return InteractionResult.CONSUME;
        }
        UseOnContext ctx = new UseOnContext(level, player, event.getHand(), event.getItemStack(), event.getHitVec());
        MenuOpener.open(NetworkStatusMenu.NETWORK_TOOL_TYPE, player, MenuLocators.forItemUseContext(ctx));
        return InteractionResult.CONSUME;
    }

    public static InteractionResult handleMemoryCardUseOn(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        if (GridHelper.getNodeHost(level, pos) == null) {
            return InteractionResult.PASS;
        }
        Player player = event.getEntity();
        InteractionHand hand = event.getHand();
        ItemStack realHeld = player.getItemInHand(hand);
        ItemStack virtualCard = AEItems.MEMORY_CARD.stack();

        // Copy ONLY ae2:* DataComponents from Meka-Tool onto virtualCard
        copyAe2Components(realHeld, virtualCard);

        InteractionResult result;
        player.setItemInHand(hand, virtualCard);
        try {
            BlockState state = level.getBlockState(pos);
            result = state.useItemOn(virtualCard, level, player, hand, event.getHitVec()).result();
            if (result == InteractionResult.PASS) {
                result = virtualCard.useOn(new UseOnContext(level, player, hand, virtualCard, event.getHitVec()));
            }
        } finally {
            player.setItemInHand(hand, realHeld);
        }

        // Sync ONLY ae2:* DataComponents back onto Meka-Tool (removes cleared components too)
        if (!level.isClientSide && result.consumesAction()) {
            removeAe2Components(realHeld);
            copyAe2Components(virtualCard, realHeld);
            if (player.isShiftKeyDown() || virtualCard.has(appeng.api.ids.AEComponents.EXPORTED_SETTINGS_SOURCE)) {
                realHeld.set(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.LAST_CONFIG_SOURCE.get(), "ae2");
            }
            // Directly install any remaining exported upgrade cards from linked AE2/QIO into the machine
            // (never touches player inventory -> zero ghost items, async crafting -> zero deadlock!)
            if (!player.isShiftKeyDown() && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                boolean hasQuantum = net.neoforged.fml.ModList.get().isLoaded("mekanism")
                        && mekanism.api.gear.IModuleHelper.INSTANCE.getModuleContainer(realHeld) != null
                        && mekanism.api.gear.IModuleHelper.INSTANCE.getModuleContainer(realHeld)
                        .has(icu.silvet.mekanismomnitool.compat.mekanism.OmniToolModules.QUANTUM_EXTRACTION_UNIT);
                if (hasQuantum) {
                    AE2QuantumCompat.syncAe2UpgradesAfterPaste(sp, level, pos, event.getHitVec().getLocation(), realHeld, virtualCard);
                }
            }
        }
        return result;
    }

    private static void copyAe2Components(ItemStack from, ItemStack to) {
        for (TypedDataComponent<?> typed : from.getComponents()) {
            DataComponentType<?> type = typed.type();
            ResourceLocation id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
            if (id != null && "ae2".equals(id.getNamespace())) {
                applyTyped(to, typed);
            }
        }
    }

    private static void removeAe2Components(ItemStack target) {
        for (var entry : target.getComponentsPatch().entrySet()) {
            DataComponentType<?> type = entry.getKey();
            ResourceLocation id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
            if (id != null && "ae2".equals(id.getNamespace())) {
                target.remove(type);
            }
        }
    }

    private static <T> void applyTyped(ItemStack target, TypedDataComponent<T> typed) {
        target.set(typed.type(), typed.value());
    }

    @org.jetbrains.annotations.Nullable
    public static net.minecraft.network.chat.Component getMemoryCardSourceTooltip(ItemStack stack) {
        return stack.get(appeng.api.ids.AEComponents.EXPORTED_SETTINGS_SOURCE);
    }

    @org.jetbrains.annotations.Nullable
    public static net.minecraft.network.chat.Component getP2pFrequencyTooltip(ItemStack stack) {
        Short freq = stack.get(appeng.api.ids.AEComponents.EXPORTED_P2P_FREQUENCY);
        if (freq == null) {
            return null;
        }
        return appeng.util.Platform.p2p().toColoredHexString(freq)
                .withStyle(net.minecraft.ChatFormatting.BOLD);
    }
}
