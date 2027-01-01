package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.compat.mekanism.MekanismRadialCompat;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import mekanism.api.radial.RadialData;
import mekanism.api.radial.mode.IRadialMode;
import mekanism.common.content.gear.IRadialModuleContainerItem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.FMLEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks directly into Mekanism's native Meka-Tool radial menu (IRadialModuleContainerItem).
 * Applied only when Mekanism is loaded via OmniToolMixinPlugin.
 * Client-only standalone wheels (Particle Speed, Fuel Heat) are guarded by FMLEnvironment.dist.isClient()
 * so dedicated servers NEVER load client GUI classes.
 */
@Mixin(value = IRadialModuleContainerItem.class, remap = false)
public interface IRadialModuleContainerItemMixin {
    @Inject(method = "getRadialData", at = @At("RETURN"), cancellable = true)
    private void mot$augmentRadialData(ItemStack stack, CallbackInfoReturnable<RadialData<?>> cir) {
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return;
        }
        IRadialModuleContainerItem self = (IRadialModuleContainerItem) this;
        cir.setReturnValue(MekanismRadialCompat.augmentRadialData(self, stack, self.getRadialIdentifier(), cir.getReturnValue()));
    }

    @Inject(method = "getMode", at = @At("HEAD"), cancellable = true)
    private <M extends IRadialMode> void mot$getOmniMode(ItemStack stack, RadialData<M> data, CallbackInfoReturnable<M> cir) {
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return;
        }
        if (FMLEnvironment.dist.isClient()) {
            if (icu.silvet.mekanismomnitool.compat.mekanism.ParticleSpeedRadialCompat.isSpeedRadialData(data)) {
                M mode = icu.silvet.mekanismomnitool.compat.mekanism.ParticleSpeedRadialCompat.getMode(stack, data);
                if (mode != null) {
                    cir.setReturnValue(mode);
                }
                return;
            }
            if (icu.silvet.mekanismomnitool.compat.mekanism.FuelHeatRadialCompat.isHeatRadialData(data)) {
                M mode = icu.silvet.mekanismomnitool.compat.mekanism.FuelHeatRadialCompat.getMode(stack, data);
                if (mode != null) {
                    cir.setReturnValue(mode);
                }
                return;
            }
            if (icu.silvet.mekanismomnitool.compat.mekanism.QuantumToggleRadialCompat.isQuantumRadialData(data)) {
                M mode = icu.silvet.mekanismomnitool.compat.mekanism.QuantumToggleRadialCompat.getMode(stack, data);
                if (mode != null) {
                    cir.setReturnValue(mode);
                }
                return;
            }
            if (icu.silvet.mekanismomnitool.compat.mekanism.ConfigCardRadialCompat.isConfigCardRadialData(data)) {
                M mode = icu.silvet.mekanismomnitool.compat.mekanism.ConfigCardRadialCompat.getMode(stack, data);
                if (mode != null) {
                    cir.setReturnValue(mode);
                }
                return;
            }
            if (icu.silvet.mekanismomnitool.compat.mekanism.PipettePriorityRadialCompat.isPipettePriorityRadialData(data)) {
                M mode = icu.silvet.mekanismomnitool.compat.mekanism.PipettePriorityRadialCompat.getMode(stack, data);
                if (mode != null) {
                    cir.setReturnValue(mode);
                }
                return;
            }
        }
        if (!MekanismRadialCompat.isOmniRadialData(data)) {
            return;
        }
        M mode = MekanismRadialCompat.getMode(stack, data);
        if (mode != null) {
            cir.setReturnValue(mode);
        }
    }

    @Inject(method = "setMode", at = @At("HEAD"), cancellable = true)
    private <M extends IRadialMode> void mot$setOmniMode(ItemStack stack, Player player, RadialData<M> data, M mode, CallbackInfo ci) {
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return;
        }
        if (FMLEnvironment.dist.isClient()) {
            if (icu.silvet.mekanismomnitool.compat.mekanism.ParticleSpeedRadialCompat.isSpeedRadialData(data)) {
                if (icu.silvet.mekanismomnitool.compat.mekanism.ParticleSpeedRadialCompat.setMode(stack, player, data, mode)) {
                    ci.cancel();
                }
                return;
            }
            if (icu.silvet.mekanismomnitool.compat.mekanism.FuelHeatRadialCompat.isHeatRadialData(data)) {
                if (icu.silvet.mekanismomnitool.compat.mekanism.FuelHeatRadialCompat.setMode(stack, player, data, mode)) {
                    ci.cancel();
                }
                return;
            }
        }
        if (!MekanismRadialCompat.isOmniRadialData(data)) {
            return;
        }
        if (MekanismRadialCompat.setMode(stack, player, data, mode)) {
            ci.cancel();
        }
    }
}
