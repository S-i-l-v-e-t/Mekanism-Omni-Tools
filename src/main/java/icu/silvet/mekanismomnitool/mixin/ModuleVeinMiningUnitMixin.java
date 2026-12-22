package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.mode.VeinMode;
import mekanism.api.gear.IModule;
import mekanism.api.gear.IModuleContainer;
import mekanism.common.content.gear.mekatool.ModuleVeinMiningUnit;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

/**
 * Keeps Mekanism's bottom-right HUD synchronized with Omni-Tool's VeinMode.OFF state
 * without disabling the Vein Mining Unit itself.
 */
@Mixin(value = ModuleVeinMiningUnit.class, remap = false)
public abstract class ModuleVeinMiningUnitMixin {
    @Inject(method = "addHUDStrings", at = @At("HEAD"), cancellable = true)
    private void mot$syncVeinOffHud(
            IModule<ModuleVeinMiningUnit> module,
            IModuleContainer container,
            ItemStack stack,
            Player player,
            Consumer<Component> hudStringAdder,
            CallbackInfo ci
    ) {
        if (OmniToolStateHelper.isMekaTool(stack)
                && OmniToolStateHelper.getState(stack).getVeinMode() == VeinMode.OFF) {
            hudStringAdder.accept(
                    Component.translatable("radial.mekanismomnitool.vein_mode")
                            .append(": ")
                            .append(Component.translatable("vein.mekanismomnitool.off").withStyle(ChatFormatting.GRAY))
            );
            ci.cancel();
        }
    }

    @Inject(method = "getModeScrollComponent", at = @At("HEAD"), cancellable = true)
    private void mot$syncVeinOffScrollText(
            IModule<ModuleVeinMiningUnit> module,
            ItemStack stack,
            CallbackInfoReturnable<Component> cir
    ) {
        if (OmniToolStateHelper.isMekaTool(stack)
                && OmniToolStateHelper.getState(stack).getVeinMode() == VeinMode.OFF) {
            cir.setReturnValue(
                    Component.translatable("radial.mekanismomnitool.vein_mode")
                            .append(": ")
                            .append(Component.translatable("vein.mekanismomnitool.off").withStyle(ChatFormatting.GRAY))
            );
        }
    }
}
