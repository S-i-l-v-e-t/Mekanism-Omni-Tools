package icu.silvet.mekanismomnitool.mixin;

import com.simibubi.create.content.contraptions.wrench.RadialWrenchHandler;
import icu.silvet.mekanismomnitool.compat.create.CreateCompat;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Allows Create's native RadialWrenchMenu (axis/direction wheel) to open when holding Meka-Tool
 * in Create Wrench sub-mode.
 */
@Mixin(value = RadialWrenchHandler.class, remap = false)
public abstract class CreateRadialWrenchHandlerMixin {
    @Redirect(
            method = "onKeyInput",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;getItem()Lnet/minecraft/world/item/Item;"
            ),
            require = 0
    )
    private static Item mot$treatOmniToolAsCreateWrench(ItemStack stack) {
        if (OmniToolStateHelper.isMekaTool(stack)
                && OmniToolStateHelper.getActiveMode(stack) == InteractionMode.WRENCH_CREATE) {
            Item wrench = CreateCompat.getWrenchItem();
            if (wrench != Items.AIR) {
                return wrench;
            }
        }
        return stack.getItem();
    }
}
