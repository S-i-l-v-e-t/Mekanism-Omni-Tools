package icu.silvet.mekanismomnitool.mixin;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.fluid.FluidHelper;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents Create's FluidHelper.tryEmptyItemIntoBE / tryFillItemFromBE from intercepting Meka-Tool.
 * In Creative mode, tryFillItemFromBE drains the entire Basin/Tank into a discarded copy of heldItem!
 * Our PipetteCompat handles world fluid interactions cleanly with quotas and full DataComponentPatch preservation.
 */
@Mixin(value = FluidHelper.class, remap = false)
public abstract class CreateFluidHelperMixin {
    @Inject(method = "tryEmptyItemIntoBE", at = @At("HEAD"), cancellable = true, require = 0)
    private static void mot$skipMekaToolEmpty(
            Level worldIn, Player player, InteractionHand handIn, ItemStack heldItem, SmartBlockEntity be,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (OmniToolStateHelper.isMekaTool(heldItem)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "tryFillItemFromBE", at = @At("HEAD"), cancellable = true, require = 0)
    private static void mot$skipMekaToolFill(
            Level world, Player player, InteractionHand hand, ItemStack heldItem, SmartBlockEntity be,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (OmniToolStateHelper.isMekaTool(heldItem)) {
            cir.setReturnValue(false);
        }
    }
}
