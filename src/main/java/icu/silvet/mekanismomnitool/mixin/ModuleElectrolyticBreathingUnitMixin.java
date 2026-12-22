package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.compat.mekanism.OmniToolModules;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.common.capabilities.MultiTypeCapability;
import mekanism.common.content.gear.mekasuit.ModuleElectrolyticBreathingUnit;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Prevents Mekanism's Electrolytic Breathing Unit (helmet) from automatically pushing Hydrogen
 * into the held Meka-Tool's active chemical tank unless the user explicitly enables
 * "allow_electrolytic_fill" on that module (default: false).
 */
@Mixin(value = ModuleElectrolyticBreathingUnit.class, remap = false)
public abstract class ModuleElectrolyticBreathingUnitMixin {
    @Redirect(
            method = "tickServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lmekanism/common/capabilities/MultiTypeCapability;getCapability(Lnet/minecraft/world/item/ItemStack;)Ljava/lang/Object;",
                    ordinal = 1
            ),
            require = 0
    )
    private Object mot$gateHandElectrolyticFill(MultiTypeCapability<IChemicalHandler> capability, ItemStack handStack) {
        if (OmniToolStateHelper.isMekaTool(handStack) && !OmniToolModules.isElectrolyticFillAllowed(handStack)) {
            return null;
        }
        return capability.getCapability(handStack);
    }
}
