package icu.silvet.mekanismomnitool.mixin;

import appeng.api.implementations.menuobjects.ItemMenuHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.storage.ISubMenuHost;
import appeng.core.definitions.AEItems;
import appeng.items.contents.NetworkToolMenuHost;
import appeng.items.tools.NetworkToolItem;
import appeng.menu.ISubMenu;
import appeng.menu.locator.ItemMenuHostLocator;
import appeng.menu.locator.MenuLocators;
import icu.silvet.mekanismomnitool.compat.ae2.AE2QuantumCompat;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets AE2's native MenuOpener locate:
 * 1) NetworkToolMenuHost for NetworkStatusMenu (in AE2 Network Status mode).
 * 2) ItemMenuHost + ISubMenuHost + IActionHost for CraftAmountMenu / CraftConfirmMenu (when bound to an AE2 singularity).
 */
@Mixin(value = ItemMenuHostLocator.class, remap = false)
public interface AE2ItemMenuHostLocatorMixin {
    @Inject(method = "locate", at = @At("HEAD"), cancellable = true)
    private <T> void mot$locateOmniHosts(Player player, Class<T> hostClass, CallbackInfoReturnable<T> cir) {
        ItemMenuHostLocator self = (ItemMenuHostLocator) this;
        ItemStack stack = self.locateItem(player);
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return;
        }
        if (hostClass.isAssignableFrom(NetworkToolMenuHost.class)
                && OmniToolStateHelper.getActiveMode(stack) == InteractionMode.WRENCH_AE2_NET_STATUS) {
            NetworkToolItem networkTool = AEItems.NETWORK_TOOL.asItem();
            ItemMenuHostLocator virtualLocator = MenuLocators.forStack(AEItems.NETWORK_TOOL.stack());
            NetworkToolMenuHost<?> host = networkTool.getMenuHost(player, virtualLocator, self.hitResult());
            if (hostClass.isInstance(host)) {
                cir.setReturnValue(hostClass.cast(host));
            }
            return;
        }
        if (hostClass == ISubMenuHost.class) {
            QuantumExtractionData data = stack.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
            if (data.hasSingularity()) {
                long singularityId = data.ae2SingularityId();
                ISubMenuHost craftHost = new OmniCraftSubMenuHost(stack.getItem(), player, self, singularityId, stack.copyWithCount(1));
                cir.setReturnValue(hostClass.cast(craftHost));
            }
        }
    }

    final class OmniCraftSubMenuHost extends ItemMenuHost<Item> implements ISubMenuHost, IActionHost {
        private final long singularityId;
        private final ItemStack icon;

        OmniCraftSubMenuHost(Item item, Player player, ItemMenuHostLocator locator, long singularityId, ItemStack icon) {
            super(item, player, locator);
            this.singularityId = singularityId;
            this.icon = icon;
        }

        @Override
        public void returnToMainMenu(Player player, ISubMenu subMenu) {
            player.closeContainer();
        }

        @Override
        public ItemStack getMainMenuIcon() {
            return icon;
        }

        @Nullable
        @Override
        public IGridNode getActionableNode() {
            return AE2QuantumCompat.resolveActionNode(getPlayer().level(), singularityId);
        }
    }
}
