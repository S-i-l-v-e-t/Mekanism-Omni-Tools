package icu.silvet.mekanismomnitool.mixin;

import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dynamic Tool Tag Mixin:
 * - c:tools/wrench and forge:tools/wrench return true ONLY in wrench sub-modes (excluding IE Screwdriver).
 * - c:tools/screwdriver, forge:tools/screwdriver, immersiveengineering:tools/screwdriver return true ONLY in IE Screwdriver mode.
 */
@Mixin(ItemStack.class)
public abstract class ItemStackWrenchTagMixin {
    @Unique
    private static final ResourceLocation MOT_C_WRENCH_TAG =
            ResourceLocation.fromNamespaceAndPath("c", "tools/wrench");

    @Unique
    private static final ResourceLocation MOT_FORGE_WRENCH_TAG =
            ResourceLocation.fromNamespaceAndPath("forge", "tools/wrench");

    @Unique
    private static final ResourceLocation MOT_C_SCREWDRIVER_TAG =
            ResourceLocation.fromNamespaceAndPath("c", "tools/screwdriver");

    @Unique
    private static final ResourceLocation MOT_FORGE_SCREWDRIVER_TAG =
            ResourceLocation.fromNamespaceAndPath("forge", "tools/screwdriver");

    @Unique
    private static final ResourceLocation MOT_IE_SCREWDRIVER_TAG =
            ResourceLocation.fromNamespaceAndPath("immersiveengineering", "tools/screwdriver");

    @Unique
    private static final ResourceLocation MOT_IE_SCREWDRIVERS_TAG =
            ResourceLocation.fromNamespaceAndPath("immersiveengineering", "tools/screwdrivers");

    @Unique
    private static final ResourceLocation MOT_C_SCREWDRIVERS_TAG =
            ResourceLocation.fromNamespaceAndPath("c", "tools/screwdrivers");

    @Inject(method = "is(Lnet/minecraft/tags/TagKey;)Z", at = @At("HEAD"), cancellable = true)
    private void mot$dynamicToolTags(TagKey<Item> tag, CallbackInfoReturnable<Boolean> cir) {
        ResourceLocation id = tag.location();
        boolean isWrench = MOT_C_WRENCH_TAG.equals(id) || MOT_FORGE_WRENCH_TAG.equals(id);
        boolean isScrewdriver = MOT_C_SCREWDRIVER_TAG.equals(id)
                || MOT_C_SCREWDRIVERS_TAG.equals(id)
                || MOT_FORGE_SCREWDRIVER_TAG.equals(id)
                || MOT_IE_SCREWDRIVER_TAG.equals(id)
                || MOT_IE_SCREWDRIVERS_TAG.equals(id);
        if (!isWrench && !isScrewdriver) {
            return;
        }
        ItemStack self = (ItemStack) (Object) this;
        if (!OmniToolStateHelper.isMekaTool(self)) {
            return;
        }
        if (isWrench) {
            cir.setReturnValue(OmniToolStateHelper.isWrenchActive(self));
        } else {
            cir.setReturnValue(OmniToolStateHelper.isScrewdriverActive(self));
        }
    }
}
