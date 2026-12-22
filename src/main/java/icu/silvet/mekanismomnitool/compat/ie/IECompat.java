package icu.silvet.mekanismomnitool.compat.ie;

import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Soft-dependency Immersive Engineering compatibility handler.
 * - Engineer's Hammer: delegates directly to immersiveengineering:hammer (multiblock formation / rotation).
 * - Screwdriver: returns PASS so IE blocks receive the real right-click with Meka-Tool's dynamic screwdriver tag.
 */
public final class IECompat {
    private static final ResourceLocation HAMMER_ID = ResourceLocation.fromNamespaceAndPath("immersiveengineering", "hammer");

    private IECompat() {}

    public static InteractionResult handleWrenchUseOn(PlayerInteractEvent.RightClickBlock event, InteractionMode mode) {
        if (mode == InteractionMode.WRENCH_IE_SCREWDRIVER) {
            // IE's ScrewdriverItem is an empty class; IE blocks check the screwdriver tag on the real hand item.
            return InteractionResult.PASS;
        }
        if (mode != InteractionMode.WRENCH_IE_HAMMER) {
            return InteractionResult.PASS;
        }
        Item hammerItem = BuiltInRegistries.ITEM.get(HAMMER_ID);
        if (hammerItem == null || hammerItem == Items.AIR) {
            return InteractionResult.PASS;
        }
        ItemStack virtualHammer = hammerItem.getDefaultInstance();
        UseOnContext ctx = new UseOnContext(event.getLevel(), event.getEntity(), event.getHand(), virtualHammer, event.getHitVec());
        InteractionResult result = virtualHammer.onItemUseFirst(ctx);
        if (result == InteractionResult.PASS) {
            result = virtualHammer.useOn(ctx);
        }
        return result;
    }
}
