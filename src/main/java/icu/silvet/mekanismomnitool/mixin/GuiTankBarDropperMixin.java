package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.compat.mekanism.OmniToolModules;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import mekanism.api.gear.IModuleHelper;
import mekanism.client.gui.element.bar.GuiTankBar;
import mekanism.common.registries.MekanismItems;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Lets clicking any Mekanism GUI chemical/fluid tank bar (e.g. GuiChemicalTank, GuiFluidTank) while carrying
 * Meka-Tool (with Pipette Unit installed) trigger Mekanism's native PacketDropperUse just like ItemGaugeDropper.
 */
@Mixin(value = GuiTankBar.class, remap = false)
public abstract class GuiTankBarDropperMixin {
    @Redirect(
            method = "onClick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;getItem()Lnet/minecraft/world/item/Item;"
            ),
            require = 1
    )
    private Item mot$treatMekaToolAsGaugeDropper(ItemStack stack) {
        if (OmniToolStateHelper.isMekaTool(stack)) {
            var container = IModuleHelper.INSTANCE.getModuleContainer(stack);
            if (container != null && container.hasEnabled(OmniToolModules.PIPETTE_UNIT)) {
                return MekanismItems.GAUGE_DROPPER.get();
            }
        }
        return stack.getItem();
    }
}
