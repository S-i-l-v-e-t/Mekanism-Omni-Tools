package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import mekanism.client.render.hud.MekanismHUD;
import mekanism.common.item.interfaces.IItemHUDProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/**
 * Displays Meka-Tool's bottom-left HUD strings whenever it is anywhere in the player's hotbar
 * (slots 0..8), not only when actively held in mainhand/offhand.
 */
@Mixin(value = MekanismHUD.class, remap = false)
public abstract class MekanismHUDMixin {
    @Shadow
    private IItemHUDProvider getHudProvider(ItemStack stack) {
        return null;
    }

    @Redirect(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lmekanism/client/render/hud/MekanismHUD;makeComponent(Lmekanism/common/item/interfaces/IItemHUDProvider;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/EquipmentSlot;Ljava/util/List;Lmekanism/client/render/hud/MekanismHUD$HudComponentBuilder;)I",
                    ordinal = 0
            ),
            require = 0
    )
    private int mot$includeHotbarMekaToolStrings(
            MekanismHUD self,
            IItemHUDProvider hudProvider,
            Player player,
            ItemStack stack,
            EquipmentSlot slot,
            List<List<Component>> initial,
            @Coerce Object builder
    ) {
        int beforeGroups = initial.size();
        int count = mot$callMakeComponent(self, hudProvider, player, stack, slot, initial, builder);
        if (OmniToolStateHelper.isMekaTool(stack)) {
            count += mot$appendActiveModeLine(stack, initial, beforeGroups);
        }
        // On the first equipment slot (OFFHAND), append hotbar Meka-Tool strings if not already held in either hand
        if (slot == EquipmentSlot.OFFHAND) {
            ItemStack hotbarTool = mot$findUnheldHotbarMekaTool(player);
            if (!hotbarTool.isEmpty()) {
                IItemHUDProvider provider = getHudProvider(hotbarTool);
                if (provider != null) {
                    int hotbarBefore = initial.size();
                    count += mot$callMakeComponent(self, provider, player, hotbarTool, EquipmentSlot.MAINHAND, initial, builder);
                    count += mot$appendActiveModeLine(hotbarTool, initial, hotbarBefore);
                }
            }
        }
        return count;
    }

    @Unique
    private static int mot$appendActiveModeLine(ItemStack stack, List<List<Component>> initial, int groupStartIdx) {
        var mode = OmniToolStateHelper.getActiveMode(stack);
        String key = mode.isWrenchMode() ? "hud.mekanismomnitool.mode.wrench" : "hud.mekanismomnitool.mode.interaction";
        Component value;
        if (mode == icu.silvet.mekanismomnitool.core.mode.InteractionMode.CONFIG_CARD) {
            int subMode = stack.getOrDefault(
                    icu.silvet.mekanismomnitool.core.unit.ModDataComponents.CONFIG_CARD_MODE.get(),
                    icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.MEK_CONFIG_CARD
            );
            value = Component.translatable(icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.langKeyFor(subMode));
        } else {
            value = Component.translatable(mode.getTranslationKey());
        }
        Component line = Component.translatable(key, value);
        if (initial.size() > groupStartIdx) {
            initial.get(groupStartIdx).add(0, line);
        } else {
            var group = new java.util.ArrayList<Component>(1);
            group.add(line);
            initial.add(group);
        }
        return 1;
    }

    @Unique
    private static int mot$callMakeComponent(
            MekanismHUD self,
            IItemHUDProvider hudProvider,
            Player player,
            ItemStack stack,
            EquipmentSlot slot,
            List<List<Component>> initial,
            Object builder
    ) {
        try {
            var method = MekanismHUD.class.getDeclaredMethod(
                    "makeComponent",
                    IItemHUDProvider.class, Player.class, ItemStack.class, EquipmentSlot.class, List.class,
                    Class.forName("mekanism.client.render.hud.MekanismHUD$HudComponentBuilder")
            );
            method.setAccessible(true);
            return (int) method.invoke(self, hudProvider, player, stack, slot, initial, builder);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    @Unique
    private static ItemStack mot$findUnheldHotbarMekaTool(Player player) {
        if (OmniToolStateHelper.isMekaTool(player.getMainHandItem())
                || OmniToolStateHelper.isMekaTool(player.getOffhandItem())) {
            return ItemStack.EMPTY;
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack st = inv.getItem(i);
            if (OmniToolStateHelper.isMekaTool(st)) {
                return st;
            }
        }
        return ItemStack.EMPTY;
    }
}
