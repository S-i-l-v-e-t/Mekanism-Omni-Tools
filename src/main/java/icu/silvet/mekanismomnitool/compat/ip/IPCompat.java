package icu.silvet.mekanismomnitool.compat.ip;

import icu.silvet.mekanismomnitool.core.mode.OmniToolState;
import net.minecraft.world.InteractionResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Soft-dependency Immersive Petroleum compatibility handler.
 * Handles IP projector linkage inside the Projection Assist unit.
 */
public final class IPCompat {
    private IPCompat() {}

    public static InteractionResult handleProjectionUseOn(PlayerInteractEvent.RightClickBlock event, OmniToolState state) {
        return InteractionResult.PASS;
    }
}
