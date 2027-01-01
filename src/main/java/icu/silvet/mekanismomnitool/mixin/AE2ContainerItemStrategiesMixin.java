package icu.silvet.mekanismomnitool.mixin;

import appeng.api.behaviors.ContainerItemContext;
import appeng.api.behaviors.ContainerItemStrategies;
import appeng.api.stacks.AEKeyType;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.PipetteTankData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;
import java.util.Map;

/**
 * Prevents other AE2 key-type addons (e.g. AppliedFlux reading Meka-Tool's FE battery)
 * from hijacking carried Meka-Tool interactions in PIPETTE mode, and prioritizes the
 * Pipette tank's actual stored content type (fluid vs. chemical).
 */
@Mixin(value = ContainerItemStrategies.class, remap = false)
public abstract class AE2ContainerItemStrategiesMixin {
    @Inject(method = "findCarriedContext", at = @At("RETURN"))
    private static void mot$prioritizePipetteContent(
            AEKeyType keyType,
            Player player,
            AbstractContainerMenu menu,
            CallbackInfoReturnable<ContainerItemContext> cir
    ) {
        if (keyType != null) {
            return;
        }
        ContainerItemContext ctx = cir.getReturnValue();
        if (ctx == null || menu == null) {
            return;
        }
        ItemStack carried = menu.getCarried();
        if (!OmniToolStateHelper.isMekaTool(carried)
                || OmniToolStateHelper.getActiveMode(carried) != InteractionMode.PIPETTE) {
            return;
        }
        PipetteTankData tank = carried.getOrDefault(ModDataComponents.PIPETTE_TANK.get(), PipetteTankData.EMPTY);
        try {
            Field entriesField = ContainerItemContext.class.getDeclaredField("entries");
            entriesField.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<AEKeyType, ?> entries = (Map<AEKeyType, ?>) entriesField.get(ctx);
            if (entries == null || entries.isEmpty()) {
                return;
            }
            // Never let AppliedFlux dump Meka-Tool's battery when in Pipette mode
            entries.keySet().removeIf(t -> t != null && "appflux".equals(t.getId().getNamespace()));

            // If tank already holds a fluid or chemical, keep only the matching strategy type
            if (!tank.isFluidEmpty()) {
                entries.keySet().removeIf(t -> t != AEKeyType.fluids());
            } else if (!tank.isChemicalEmpty()) {
                entries.keySet().removeIf(t -> t == AEKeyType.fluids());
            }
        } catch (Throwable ignored) {
        }
    }
}
