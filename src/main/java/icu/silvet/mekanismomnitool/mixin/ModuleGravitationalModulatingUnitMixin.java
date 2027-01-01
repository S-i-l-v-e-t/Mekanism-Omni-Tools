package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import mekanism.api.gear.IModule;
import mekanism.api.gear.IModuleContainer;
import mekanism.common.base.KeySync;
import mekanism.common.content.gear.mekasuit.ModuleGravitationalModulatingUnit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.UUID;

/**
 * Server-safe part: suppresses MekaSuit Gravitational Modulating Unit's sprint flight boost (Ctrl)
 * while holding Meka-Tool in PROJECTION_ASSIST mode.
 */
@Mixin(value = ModuleGravitationalModulatingUnit.class, remap = false)
public abstract class ModuleGravitationalModulatingUnitMixin {
    @Redirect(
            method = "tickServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lmekanism/common/base/KeySync;has(Ljava/util/UUID;I)Z"
            ),
            require = 0
    )
    private boolean mot$suppressServerBoost(
            KeySync keyMap,
            UUID uuid,
            int key,
            IModule<ModuleGravitationalModulatingUnit> module,
            IModuleContainer container,
            ItemStack stack,
            Player player
    ) {
        if (key == KeySync.BOOST) {
            ItemStack held = player.getMainHandItem();
            if (OmniToolStateHelper.isMekaTool(held)
                    && OmniToolStateHelper.getActiveMode(held) == InteractionMode.PROJECTION_ASSIST) {
                return false;
            }
        }
        return keyMap.has(uuid, key);
    }
}
