package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.compat.mekanism.MekanismCompat;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import mekanism.client.render.RenderTickHandler;
import mekanism.common.registries.MekanismDataComponents;
import mekanism.common.registries.MekanismItems;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Reuses Mekanism's native Configurator block-face overlay inside RenderTickHandler.onBlockHover
 * when holding Meka-Tool in a Mekanism Configurator sub-mode.
 */
@Mixin(value = RenderTickHandler.class, remap = false)
public abstract class RenderTickHandlerMixin {
    @Redirect(
            method = "onBlockHover",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"
            ),
            require = 1
    )
    private ItemStack mot$provideVirtualConfiguratorForOverlay(Player player) {
        ItemStack held = player.getMainHandItem();
        if (OmniToolStateHelper.isMekaTool(held)) {
            InteractionMode mode = OmniToolStateHelper.getActiveMode(held);
            if (mode.isMekConfiguratorMode()) {
                ItemStack virtualConfigurator = MekanismItems.CONFIGURATOR.asItem().getDefaultInstance();
                virtualConfigurator.set(MekanismDataComponents.CONFIGURATOR_MODE.get(), MekanismCompat.toConfiguratorMode(mode));
                return virtualConfigurator;
            }
        }
        return held;
    }
}
