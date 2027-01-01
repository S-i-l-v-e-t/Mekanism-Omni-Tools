package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.core.mode.MultiblockBreakGuard;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.mode.VeinMode;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;
import mekanism.common.item.gear.ItemMekaTool;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.Map;

/**
 * Enforces VeinMode.OFF during block breaking WITHOUT disabling Mekanism's Vein Mining Unit itself,
 * while preserving the initial blocks selected by the Blasting Unit (matches vanilla ItemMekaTool#getVeinedBlocks).
 * Also prevents Blasting/Vein mining from breaking restored parts of disassemblable multiblocks
 * (IE core + all addons, captured in MultiblockBreakGuard during BreakEvent before onRemove runs).
 */
@Mixin(value = ItemMekaTool.class, remap = false)
public abstract class ItemMekaToolVeinMixin {
    @Inject(method = "getBlastedBlocks", at = @At("HEAD"), cancellable = true)
    private void mot$skipBlastOnDisassembledMultiblock(
            Level world,
            Player player,
            ItemStack stack,
            BlockPos pos,
            BlockState state,
            CallbackInfoReturnable<Map<BlockPos, BlockState>> cir
    ) {
        if (OmniToolStateHelper.getState(stack).getVeinMode() == VeinMode.OFF
                && pos.equals(MultiblockBreakGuard.get())) {
            cir.setReturnValue(Collections.emptyMap());
        }
    }

    @Inject(method = "getVeinedBlocks", at = @At("HEAD"), cancellable = true)
    private void mot$skipVeinWhenOff(
            Level level,
            ItemStack stack,
            Map<BlockPos, BlockState> initial,
            Reference2BooleanMap<Block> extended,
            CallbackInfoReturnable<Object2IntMap<BlockPos>> cir
    ) {
        BlockPos breakingMb = MultiblockBreakGuard.get();
        MultiblockBreakGuard.clear();

        if (OmniToolStateHelper.getState(stack).getVeinMode() == VeinMode.OFF) {
            if (initial.isEmpty()) {
                cir.setReturnValue(Object2IntMaps.emptyMap());
                return;
            }
            if (breakingMb != null && initial.containsKey(breakingMb)) {
                cir.setReturnValue(Object2IntMaps.emptyMap());
                return;
            }
            for (BlockPos p : initial.keySet()) {
                var be = level.getBlockEntity(p);
                if (be != null && MultiblockBreakGuard.isDisassemblable(be)) {
                    cir.setReturnValue(Object2IntMaps.emptyMap());
                    return;
                }
            }
            Object2IntMap<BlockPos> result = new Object2IntArrayMap<>(initial.size());
            for (BlockPos p : initial.keySet()) {
                result.put(p, 0);
            }
            cir.setReturnValue(result);
        }
    }
}
