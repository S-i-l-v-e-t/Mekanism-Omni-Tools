package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import mekanism.api.gear.IModule;
import mekanism.api.gear.IModuleContainer;
import mekanism.common.content.gear.mekasuit.ModuleGravitationalModulatingUnit;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Client-only part: suppresses MekaSuit Gravitational Modulating Unit's sprint flight boost (Ctrl)
 * while holding Meka-Tool in PROJECTION_ASSIST mode.
 */
@Mixin(value = ModuleGravitationalModulatingUnit.class, remap = false)
public abstract class ModuleGravitationalModulatingUnitClientMixin {
    @Redirect(
            method = "tickClient",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/KeyMapping;isDown()Z"
            ),
            require = 0
    )
    private boolean mot$suppressClientBoost(
            KeyMapping key,
            IModule<ModuleGravitationalModulatingUnit> module,
            IModuleContainer container,
            ItemStack stack,
            Player player
    ) {
        ItemStack held = player.getMainHandItem();
        if (OmniToolStateHelper.isMekaTool(held)
                && OmniToolStateHelper.getActiveMode(held) == InteractionMode.PROJECTION_ASSIST) {
            return false;
        }
        return key.isDown();
    }
}
