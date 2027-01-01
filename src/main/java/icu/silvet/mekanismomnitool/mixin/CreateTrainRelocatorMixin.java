package icu.silvet.mekanismomnitool.mixin;

import com.simibubi.create.content.trains.entity.TrainRelocator;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Allows Meka-Tool in Create Wrench mode to start and maintain Train relocation without being aborted
 * by TrainRelocator's direct AllItems.WRENCH.isIn(mainHandItem) checks.
 */
@Mixin(value = TrainRelocator.class, remap = false)
public abstract class CreateTrainRelocatorMixin {
    @Redirect(
            method = {"clientTick", "carriageWrenched"},
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/tterrag/registrate/util/entry/ItemEntry;isIn(Lnet/minecraft/world/item/ItemStack;)Z"
            ),
            require = 0
    )
    private static boolean mot$treatCreateWrenchModeAsWrench(@Coerce Object entry, ItemStack stack) {
        try {
            Object res = entry.getClass().getMethod("isIn", ItemStack.class).invoke(entry, stack);
            if (Boolean.TRUE.equals(res)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return OmniToolStateHelper.isMekaTool(stack)
                && OmniToolStateHelper.getActiveMode(stack) == InteractionMode.WRENCH_CREATE;
    }
}
