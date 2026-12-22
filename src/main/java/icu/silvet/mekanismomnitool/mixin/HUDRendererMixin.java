package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import mekanism.api.gear.IHUDElement;
import mekanism.api.gear.IModuleContainer;
import mekanism.api.gear.IModuleHelper;
import mekanism.client.render.HUDRenderer;
import mekanism.client.render.hud.MekanismHUD.DelayedString;
import mekanism.common.item.gear.ItemMekaSuitArmor;
import mekanism.common.item.gear.ItemMekaTool;
import mekanism.common.util.EnumUtils;
import mekanism.common.util.StorageUtils;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Displays Meka-Tool's top-left energy icon & bottom-right module HUD icons whenever it is
 * anywhere in the player's hotbar (slots 0..8), not only when actively held in hand.
 */
@Mixin(value = HUDRenderer.class, remap = false)
public abstract class HUDRendererMixin {
    @Shadow
    @Final
    private static ResourceLocation TOOL_ICON;

    @Shadow
    @Final
    private static EquipmentSlot[] EQUIPMENT_ORDER;

    @Shadow
    protected abstract void renderHUDElement(
            Font font,
            GuiGraphics guiGraphics,
            Matrix4f matrix,
            List<DelayedString> delayedDraws,
            int x,
            int y,
            IHUDElement element,
            boolean flipped
    );

    @Inject(
            method = "renderMekaSuitEnergyIcons",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"
            ),
            require = 0
    )
    private void mot$renderHotbarToolEnergyIcon(
            Player player,
            Font font,
            GuiGraphics guiGraphics,
            List<DelayedString> delayedDraws,
            CallbackInfo ci
    ) {
        ItemStack hotbarTool = mot$findUnheldHotbarMekaTool(player);
        if (hotbarTool.isEmpty()) {
            return;
        }
        int posX = 0;
        for (EquipmentSlot slot : EnumUtils.ARMOR_SLOTS) {
            if (player.getItemBySlot(slot).getItem() instanceof ItemMekaSuitArmor) {
                posX += 48;
            }
        }
        for (EquipmentSlot hand : EnumUtils.HAND_SLOTS) {
            if (player.getItemBySlot(hand).getItem() instanceof ItemMekaTool) {
                posX += 48;
            }
        }
        Matrix4f matrix = new Matrix4f(guiGraphics.pose().last().pose());
        renderHUDElement(
                font, guiGraphics, matrix, delayedDraws,
                posX, 0,
                IModuleHelper.INSTANCE.hudElementPercent(TOOL_ICON, StorageUtils.getEnergyRatio(hotbarTool)),
                false
        );
    }

    @Inject(method = "renderMekaSuitModuleIcons", at = @At("TAIL"), require = 0)
    private void mot$renderHotbarToolModuleIcons(
            Player player,
            Font font,
            GuiGraphics guiGraphics,
            List<DelayedString> delayedDraws,
            int screenWidth,
            int screenHeight,
            boolean reverseHud,
            int subtitlesWidth,
            CallbackInfo ci
    ) {
        ItemStack hotbarTool = mot$findUnheldHotbarMekaTool(player);
        if (hotbarTool.isEmpty()) {
            return;
        }
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(hotbarTool);
        if (container == null) {
            return;
        }
        List<IHUDElement> elements = container.getHUDElements(player, hotbarTool);
        if (elements.isEmpty()) {
            return;
        }
        int startX = screenWidth - 10;
        int curY = screenHeight - 10;
        for (EquipmentSlot type : EQUIPMENT_ORDER) {
            ItemStack st = player.getItemBySlot(type);
            IModuleContainer mc = IModuleHelper.INSTANCE.getModuleContainer(st);
            if (mc != null) {
                curY -= 18 * mc.getHUDElements(player, st).size();
            }
        }
        Matrix4f matrix = new Matrix4f(guiGraphics.pose().last().pose());
        for (IHUDElement element : elements) {
            curY -= 18;
            if (reverseHud) {
                renderHUDElement(font, guiGraphics, matrix, delayedDraws, 10, curY, element, false);
            } else {
                renderHUDElement(font, guiGraphics, matrix, delayedDraws, startX, curY, element, true);
            }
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
