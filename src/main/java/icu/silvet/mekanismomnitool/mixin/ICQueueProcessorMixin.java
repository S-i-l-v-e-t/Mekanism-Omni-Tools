package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.compat.mekanism.QuantumQioCompat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Surgically routes ImmersiveConvergence QueueProcessor drops directly through Quantum Extraction
 * (owner's Meka-Tool) instead of spawning them in the world and watching ItemEntities.
 * Applied only when both immersiveconvergence and mekanism are loaded (no compile dependency).
 */
@Pseudo
@Mixin(targets = "com.immersiveconvergence.api.multiblock.process.QueueProcessor", remap = false)
public abstract class ICQueueProcessorMixin {
    @Shadow
    @Final
    private ServerPlayer owner;

    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/Containers;dropItemStack(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V"
            ),
            require = 0
    )
    private void mot$routeQueueDropThroughQuantum(Level level, double x, double y, double z, ItemStack stack) {
        ItemStack remainder = this.owner != null
                ? QuantumQioCompat.routeDirectDrop(this.owner, this.owner.getMainHandItem(), stack)
                : stack;
        if (!remainder.isEmpty()) {
            Containers.dropItemStack(level, x, y, z, remainder);
        }
    }
}
