package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.compat.mekanism.MekanismRadialCompat;
import icu.silvet.mekanismomnitool.compat.mekanism.ParticleSpeedRadialCompat;
import icu.silvet.mekanismomnitool.core.network.ModNetwork;
import mekanism.api.radial.RadialData;
import mekanism.api.radial.mode.IRadialMode;
import mekanism.client.gui.GuiRadialSelector;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1) Renders real 3D ItemStack models (Create Wrench, AE2 Network Tool, IE Hammer/Screwdriver, etc.)
 *    directly inside Mekanism's native GuiRadialSelector so icons are 100% identical to inventory renders.
 * 2) Routes standalone Particle Speed wheel selections via SetParticleSpeedTierPayload instead of
 *    Mekanism's root-path PacketRadialModeChange.
 */
@Mixin(value = GuiRadialSelector.class, remap = false)
public abstract class GuiRadialSelectorMixin {
    @Shadow
    @Nullable
    private IRadialMode selection;

    @Inject(method = "updateSelection", at = @At("HEAD"), cancellable = true)
    private <MODE extends IRadialMode> void mot$handleStandaloneSpeedWheel(RadialData<MODE> radialData, CallbackInfo ci) {
        if (ParticleSpeedRadialCompat.isSpeedRadialData(radialData)) {
            ci.cancel();
            if (this.selection instanceof ParticleSpeedRadialCompat.SpeedTierMode stm) {
                PacketDistributor.sendToServer(new ModNetwork.SetParticleSpeedTierPayload(stm.tier()));
            }
            return;
        }
        if (icu.silvet.mekanismomnitool.compat.mekanism.FuelHeatRadialCompat.isHeatRadialData(radialData)) {
            ci.cancel();
            if (this.selection instanceof icu.silvet.mekanismomnitool.compat.mekanism.FuelHeatRadialCompat.HeatRadialMode hrm) {
                PacketDistributor.sendToServer(new ModNetwork.SetFuelHeatModePayload(hrm.heatMode()));
            }
            return;
        }
        if (icu.silvet.mekanismomnitool.compat.mekanism.QuantumToggleRadialCompat.isQuantumRadialData(radialData)) {
            ci.cancel();
            if (this.selection instanceof icu.silvet.mekanismomnitool.compat.mekanism.QuantumToggleRadialCompat.ToggleMode tm) {
                PacketDistributor.sendToServer(new ModNetwork.SetQuantumEnabledPayload(tm.mode()));
            }
            return;
        }
        if (icu.silvet.mekanismomnitool.compat.mekanism.ConfigCardRadialCompat.isConfigCardRadialData(radialData)) {
            ci.cancel();
            if (this.selection instanceof icu.silvet.mekanismomnitool.compat.mekanism.ConfigCardRadialCompat.CardMode cm) {
                PacketDistributor.sendToServer(new ModNetwork.SetConfigCardModePayload(cm.mode()));
            }
            return;
        }
        if (icu.silvet.mekanismomnitool.compat.mekanism.PipettePriorityRadialCompat.isPipettePriorityRadialData(radialData)) {
            ci.cancel();
            if (this.selection instanceof icu.silvet.mekanismomnitool.compat.mekanism.PipettePriorityRadialCompat.PriorityMode pm) {
                PacketDistributor.sendToServer(new ModNetwork.SetPipettePriorityPayload(pm.preferGas()));
            }
        }
    }
    @Redirect(
            method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIFFLmekanism/api/radial/RadialData;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIFFIIII)V"
            ),
            require = 0
    )
    private void mot$renderRealItemIcon(
            GuiGraphics graphics,
            ResourceLocation texture,
            int x, int y, int width, int height,
            float uOffset, float vOffset, int uWidth, int vHeight, int texWidth, int texHeight
    ) {
        ItemStack realIcon = MekanismRadialCompat.resolveRealItemIcon(texture);
        if (realIcon != null && !realIcon.isEmpty()) {
            graphics.renderItem(realIcon, x + (width - 16) / 2, y + (height - 16) / 2);
            return;
        }
        graphics.blit(texture, x, y, width, height, uOffset, vOffset, uWidth, vHeight, texWidth, texHeight);
    }
}
