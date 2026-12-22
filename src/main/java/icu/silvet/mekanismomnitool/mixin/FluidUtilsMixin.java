package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.common.util.FluidUtils;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents Mekanism's BlockFluidTank.useItemOn -> FluidUtils.handleTankInteraction from hijacking
 * right-clicks with Meka-Tool (which in Creative mode passes SIMULATE to the item handler and
 * EXECUTE to the tank, silently draining/voiding the tank while leaving the pipette empty!).
 * Returning false lets the tank open its GUI normally when PipetteCompat returns PASS.
 */
@Mixin(value = FluidUtils.class, remap = false)
public abstract class FluidUtilsMixin {
    @Inject(method = "handleTankInteraction", at = @At("HEAD"), cancellable = true)
    private static void mot$skipMekaToolAutoTankInteraction(
            Player player,
            InteractionHand hand,
            ItemStack itemStack,
            IExtendedFluidTank fluidTank,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (OmniToolStateHelper.isMekaTool(itemStack)) {
            cir.setReturnValue(false);
        }
    }
}
