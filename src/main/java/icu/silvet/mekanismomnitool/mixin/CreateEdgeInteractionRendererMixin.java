package icu.silvet.mekanismomnitool.mixin;

import com.simibubi.create.foundation.blockEntity.behaviour.edgeInteraction.EdgeInteractionRenderer;
import icu.silvet.mekanismomnitool.compat.create.CreateCompat;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Renders Create's native edge merge/separate highlight & tooltip (e.g. Mechanical Crafters)
 * when holding Meka-Tool in Create Wrench mode.
 */
@Mixin(value = EdgeInteractionRenderer.class, remap = false)
public abstract class CreateEdgeInteractionRendererMixin {
    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"
            ),
            require = 0
    )
    private static ItemStack mot$treatCreateWrenchAsMainHand(Player player) {
        ItemStack held = player.getMainHandItem();
        if (OmniToolStateHelper.isMekaTool(held)
                && OmniToolStateHelper.getActiveMode(held) == InteractionMode.WRENCH_CREATE) {
            Item wrench = CreateCompat.getWrenchItem();
            if (wrench != Items.AIR) {
                return wrench.getDefaultInstance();
            }
        }
        return held;
    }
}
