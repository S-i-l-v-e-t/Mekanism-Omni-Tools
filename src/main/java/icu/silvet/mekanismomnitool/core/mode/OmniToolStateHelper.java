package icu.silvet.mekanismomnitool.core.mode;

import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Central helper for querying and updating Omni-Tool state with zero hard dependency on Mekanism classes.
 */
public final class OmniToolStateHelper {
    public static final ResourceLocation MEKA_TOOL_ID =
            ResourceLocation.fromNamespaceAndPath("mekanism", "meka_tool");

    private OmniToolStateHelper() {}

    public static boolean isMekaTool(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return MEKA_TOOL_ID.equals(id);
    }

    public static OmniToolState getState(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.OMNI_TOOL_STATE.get(), OmniToolState.DEFAULT);
    }

    public static void setState(ItemStack stack, OmniToolState state) {
        if (!stack.isEmpty()) {
            stack.set(ModDataComponents.OMNI_TOOL_STATE.get(), state);
        }
    }

    public static InteractionMode getActiveMode(ItemStack stack) {
        return getState(stack).getActiveMode();
    }

    public static boolean isWrenchActive(ItemStack stack) {
        if (!isMekaTool(stack)) {
            return false;
        }
        InteractionMode mode = getActiveMode(stack);
        // IE Screwdriver is intentionally NOT treated as a wrench tag
        return mode.isWrenchMode() && mode != InteractionMode.WRENCH_IE_SCREWDRIVER;
    }

    public static boolean isScrewdriverActive(ItemStack stack) {
        return isMekaTool(stack) && getActiveMode(stack) == InteractionMode.WRENCH_IE_SCREWDRIVER;
    }

    /**
     * Strict n-choose-1 switch: setting a non-wrench mode automatically clears any wrench mode,
     * and setting a wrench mode automatically clears any non-wrench interaction behavior.
     */
    public static void selectInteractionMode(ItemStack stack, InteractionMode mode) {
        if (!isMekaTool(stack) || !mode.isAvailable()) {
            return;
        }
        setState(stack, getState(stack).withInteractionMode(mode));
    }

    public static void restoreLastWrenchMode(ItemStack stack) {
        if (!isMekaTool(stack)) {
            return;
        }
        OmniToolState state = getState(stack);
        InteractionMode target = state.getLastWrenchMode();
        if (!target.isAvailable()) {
            target = InteractionMode.getAvailableByCategory(InteractionMode.Category.WRENCH)
                    .stream()
                    .findFirst()
                    .orElse(InteractionMode.NONE);
        }
        setState(stack, state.withInteractionMode(target));
    }

    public static void setHarvestMode(ItemStack stack, HarvestMode mode) {
        if (isMekaTool(stack)) {
            setState(stack, getState(stack).withHarvestMode(mode));
        }
    }

    public static void setVeinMode(ItemStack stack, VeinMode mode) {
        if (isMekaTool(stack)) {
            setState(stack, getState(stack).withVeinMode(mode));
        }
    }

    /**
     * Only interaction units actually installed on this Meka-Tool may appear in the radial menu.
     * Right now none of the custom Omni-Tool module items are installed by default, so this returns false
     * until the corresponding unit is installed/tracked in OmniToolState.
     */
    public static boolean isInteractionUnitInstalled(ItemStack stack, InteractionMode mode) {
        if (!mode.isAvailable() || mode.getCategory() != InteractionMode.Category.INTERACTION) {
            return false;
        }
        OmniToolState state = getState(stack);
        return switch (mode) {
            case PARTICLE_LAUNCHER -> state.particleLauncherUnits() > 0;
            default -> false;
        };
    }

    /**
     * Laser Interaction Unit stacking bonus: +2 / +3 / +4 / +5 blocks for 1..4 installed units.
     */
    public static double getLaserRangeBonus(ItemStack stack) {
        int units = Math.max(0, Math.min(4, getState(stack).laserUnits()));
        return units == 0 ? 0.0 : (units + 1);
    }

    /**
     * Oritech High-Energy Particle Launcher initial velocity: 1 mB antimatter = 3000 speed per unit, max 5 units = 15000.
     */
    public static int getParticleLaunchVelocity(ItemStack stack) {
        int units = Math.max(0, Math.min(5, getState(stack).particleLauncherUnits()));
        return units * 3000;
    }
}
