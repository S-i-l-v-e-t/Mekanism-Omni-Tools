package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.mode.VeinMode;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;
import mekanism.common.item.gear.ItemMekaTool;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Enforces VeinMode.OFF during block breaking WITHOUT disabling Mekanism's Vein Mining Unit itself,
 * while preserving the initial blocks selected by the Blasting Unit (matches vanilla ItemMekaTool#getVeinedBlocks).
 */
@Mixin(value = ItemMekaTool.class, remap = false)
public abstract class ItemMekaToolVeinMixin {
    @Inject(method = "getVeinedBlocks", at = @At("HEAD"), cancellable = true)
    private void mot$skipVeinWhenOff(
            Level level,
            ItemStack stack,
            Map<BlockPos, BlockState> initial,
            Reference2BooleanMap<Block> extended,
            CallbackInfoReturnable<Object2IntMap<BlockPos>> cir
    ) {
        if (OmniToolStateHelper.getState(stack).getVeinMode() == VeinMode.OFF) {
            if (initial.isEmpty()) {
                cir.setReturnValue(Object2IntMaps.emptyMap());
            } else {
                Object2IntMap<BlockPos> result = new Object2IntArrayMap<>(initial.size());
                for (BlockPos p : initial.keySet()) {
                    result.put(p, 0);
                }
                cir.setReturnValue(result);
            }
        }
    }
}
