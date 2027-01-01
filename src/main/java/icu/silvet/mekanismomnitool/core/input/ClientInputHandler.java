package icu.silvet.mekanismomnitool.core.input;

import com.mojang.blaze3d.platform.InputConstants;
import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.compat.create.CreateClientCompat;
import icu.silvet.mekanismomnitool.compat.mekanism.MekanismClientCompat;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.network.ModNetwork;
import icu.silvet.mekanismomnitool.core.radial.PipetteInputScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = MekanismOmniTool.MOD_ID, value = Dist.CLIENT)
public final class ClientInputHandler {
    private static boolean allowNextRadialScreen = false;

    private ClientInputHandler() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.screen != null) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!OmniToolStateHelper.isMekaTool(held)) {
            return;
        }

        while (OmniKeyBindings.PIPETTE_EXACT_INPUT.consumeClick()) {
            if (OmniToolStateHelper.getActiveMode(held) == InteractionMode.PIPETTE) {
                mc.setScreen(new PipetteInputScreen(OmniToolStateHelper.getState(held).pipetteStepMb()));
            }
        }
    }

    private static boolean isLeftAltDown(Minecraft mc) {
        InputConstants.Key key = OmniKeyBindings.SECONDARY_MODIFIER.getKey();
        if (key.equals(InputConstants.UNKNOWN)) {
            return false;
        }
        long window = mc.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        return InputConstants.isKeyDown(window, key.getValue());
    }

    /**
     * LAlt + Mekanism radial key (keyboard) opens Create's native RadialWrenchMenu in Create Wrench mode.
     */
    @SubscribeEvent
    public static void onKeyInput(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !isLeftAltDown(mc)) {
            return;
        }
        if (!ModList.get().isLoaded("mekanism")) {
            return;
        }
        ItemStack held = mc.player.getMainHandItem();
        if (!OmniToolStateHelper.isMekaTool(held)) {
            return;
        }
        if (MekanismClientCompat.matchesRadialKey(event.getKey(), event.getScanCode())) {
            InteractionMode mode = OmniToolStateHelper.getActiveMode(held);
            if (mode == InteractionMode.WRENCH_CREATE && ModList.get().isLoaded("create")) {
                if (CreateClientCompat.tryOpenRadialWrench(mc)) {
                    MekanismClientCompat.getRadialModeKey().consumeClick();
                }
            } else if (mode == InteractionMode.PARTICLE_LAUNCHER && ModList.get().isLoaded("oritech")) {
                allowNextRadialScreen = true;
                try {
                    icu.silvet.mekanismomnitool.compat.mekanism.ParticleSpeedRadialCompat.open(mc, held);
                } finally {
                    allowNextRadialScreen = false;
                }
                MekanismClientCompat.getRadialModeKey().consumeClick();
                MekanismClientCompat.getRadialModeKey().setDown(false);
            } else if (mode == InteractionMode.PORTABLE_MIXER || mode == InteractionMode.PORTABLE_FORGE_HAMMER) {
                allowNextRadialScreen = true;
                try {
                    icu.silvet.mekanismomnitool.compat.mekanism.FuelHeatRadialCompat.open(mc);
                } finally {
                    allowNextRadialScreen = false;
                }
                MekanismClientCompat.getRadialModeKey().consumeClick();
                MekanismClientCompat.getRadialModeKey().setDown(false);
            } else if (mode == InteractionMode.QUANTUM_EXTRACTION) {
                allowNextRadialScreen = true;
                try {
                    icu.silvet.mekanismomnitool.compat.mekanism.QuantumToggleRadialCompat.open(mc);
                } finally {
                    allowNextRadialScreen = false;
                }
                MekanismClientCompat.getRadialModeKey().consumeClick();
                MekanismClientCompat.getRadialModeKey().setDown(false);
            } else if (mode == InteractionMode.CONFIG_CARD) {
                allowNextRadialScreen = true;
                try {
                    icu.silvet.mekanismomnitool.compat.mekanism.ConfigCardRadialCompat.open(mc);
                } finally {
                    allowNextRadialScreen = false;
                }
                MekanismClientCompat.getRadialModeKey().consumeClick();
                MekanismClientCompat.getRadialModeKey().setDown(false);
            } else if (mode == InteractionMode.PIPETTE
                    && icu.silvet.mekanismomnitool.compat.mekanism.PipettePriorityRadialCompat.canOpen(held)) {
                allowNextRadialScreen = true;
                try {
                    icu.silvet.mekanismomnitool.compat.mekanism.PipettePriorityRadialCompat.open(mc, held);
                } finally {
                    allowNextRadialScreen = false;
                }
                MekanismClientCompat.getRadialModeKey().consumeClick();
                MekanismClientCompat.getRadialModeKey().setDown(false);
            }
        }
    }

    /**
     * LAlt + Mekanism radial key (mouse button, e.g. Mouse Button 5) opens Create's native RadialWrenchMenu in Create Wrench mode.
     */
    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null) {
            return;
        }
        ItemStack held = mc.player.getMainHandItem();
        if (!OmniToolStateHelper.isMekaTool(held)) {
            return;
        }
        // Vanilla Sprint key + Right Click in Projection Assist mode runs client-only 1s particle blueprint checker
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                && mc.options.keySprint.isDown()
                && !isLeftAltDown(mc)
                && !mc.options.keyShift.isDown()
                && OmniToolStateHelper.getActiveMode(held) == InteractionMode.PROJECTION_ASSIST) {
            if (icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.isVisionActive(mc.player)) {
                icu.silvet.mekanismomnitool.core.client.ProjectionAssistRenderer.runBlueprintCheck(mc, held);
                event.setCanceled(true);
            }
            return;
        }
        if (!isLeftAltDown(mc) || !ModList.get().isLoaded("mekanism")) {
            return;
        }
        // Alt + Right Click in Pipette mode clears internal tank (and leaks radiation if radioactive!)
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                && OmniToolStateHelper.getActiveMode(held) == InteractionMode.PIPETTE) {
            PacketDistributor.sendToServer(new ModNetwork.ClearPipetteTankPayload());
            event.setCanceled(true);
            return;
        }
        // Secondary Modifier + Right Click in Projection Assist mode:
        // - Sneak + Secondary + Right Click -> unlock anchor (or reset if already unlocked)
        // - Secondary + Right Click with offhand schematic/projector -> bind snapshot
        // - Secondary + Right Click with empty offhand & missing local Create schematic -> pull from server on demand
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                && OmniToolStateHelper.getActiveMode(held) == InteractionMode.PROJECTION_ASSIST) {
            if (icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.isVisionActive(mc.player)) {
                var data = held.getOrDefault(
                        icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PROJECTION_ASSIST.get(),
                        icu.silvet.mekanismomnitool.core.unit.ProjectionAssistData.EMPTY
                );
                if (mc.options.keyShift.isDown()) {
                    PacketDistributor.sendToServer(new ModNetwork.AdjustProjectionPayload(ModNetwork.AdjustProjectionPayload.ACTION_RESET_POS, 0));
                } else if (mc.player.getOffhandItem().isEmpty()
                        && icu.silvet.mekanismomnitool.core.client.ProjectionAssistRenderer.isMissingLocalSchematic(mc.level, data)) {
                    PacketDistributor.sendToServer(new ModNetwork.RequestSchematicSyncPayload(data.boundOwner(), data.boundFile()));
                } else if (!mc.player.getOffhandItem().isEmpty()) {
                    PacketDistributor.sendToServer(new ModNetwork.AdjustProjectionPayload(ModNetwork.AdjustProjectionPayload.ACTION_BIND, 0));
                }
                event.setCanceled(true);
            }
            return;
        }
        if (MekanismClientCompat.matchesRadialMouseButton(event.getButton())) {
            InteractionMode mode = OmniToolStateHelper.getActiveMode(held);
            if (mode == InteractionMode.WRENCH_CREATE && ModList.get().isLoaded("create")) {
                if (CreateClientCompat.tryOpenRadialWrench(mc)) {
                    event.setCanceled(true);
                }
            } else if (mode == InteractionMode.PARTICLE_LAUNCHER && ModList.get().isLoaded("oritech")) {
                allowNextRadialScreen = true;
                try {
                    icu.silvet.mekanismomnitool.compat.mekanism.ParticleSpeedRadialCompat.open(mc, held);
                } finally {
                    allowNextRadialScreen = false;
                }
                event.setCanceled(true);
            } else if (mode == InteractionMode.PORTABLE_MIXER || mode == InteractionMode.PORTABLE_FORGE_HAMMER) {
                allowNextRadialScreen = true;
                try {
                    icu.silvet.mekanismomnitool.compat.mekanism.FuelHeatRadialCompat.open(mc);
                } finally {
                    allowNextRadialScreen = false;
                }
                event.setCanceled(true);
            } else if (mode == InteractionMode.QUANTUM_EXTRACTION) {
                allowNextRadialScreen = true;
                try {
                    icu.silvet.mekanismomnitool.compat.mekanism.QuantumToggleRadialCompat.open(mc);
                } finally {
                    allowNextRadialScreen = false;
                }
                event.setCanceled(true);
            } else if (mode == InteractionMode.CONFIG_CARD) {
                allowNextRadialScreen = true;
                try {
                    icu.silvet.mekanismomnitool.compat.mekanism.ConfigCardRadialCompat.open(mc);
                } finally {
                    allowNextRadialScreen = false;
                }
                event.setCanceled(true);
            } else if (mode == InteractionMode.PIPETTE
                    && icu.silvet.mekanismomnitool.compat.mekanism.PipettePriorityRadialCompat.canOpen(held)) {
                allowNextRadialScreen = true;
                try {
                    icu.silvet.mekanismomnitool.compat.mekanism.PipettePriorityRadialCompat.open(mc, held);
                } finally {
                    allowNextRadialScreen = false;
                }
                event.setCanceled(true);
            }
        }
    }

    /**
     * Prevents Mekanism's main radial wheel from overwriting our particle speed wheel or Create's radial wrench
     * when Left Alt is held (works for both keyboard and mouse bindings regardless of tick order).
     */
    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !isLeftAltDown(mc) || !ModList.get().isLoaded("mekanism")) {
            return;
        }
        ItemStack held = mc.player.getMainHandItem();
        if (!OmniToolStateHelper.isMekaTool(held)) {
            return;
        }
        InteractionMode mode = OmniToolStateHelper.getActiveMode(held);
        if (mode != InteractionMode.PARTICLE_LAUNCHER
                && mode != InteractionMode.WRENCH_CREATE
                && mode != InteractionMode.PORTABLE_MIXER
                && mode != InteractionMode.PORTABLE_FORGE_HAMMER
                && mode != InteractionMode.QUANTUM_EXTRACTION
                && mode != InteractionMode.CONFIG_CARD
                && mode != InteractionMode.PIPETTE) {
            return;
        }
        if (icu.silvet.mekanismomnitool.compat.mekanism.ParticleSpeedRadialCompat.isRadialSelectorScreen(event.getNewScreen())) {
            // Allow our own standalone wheels through; block Mekanism's default main wheel while LAlt is held
            if (allowNextRadialScreen) {
                return;
            }
            if (mode == InteractionMode.PARTICLE_LAUNCHER && ModList.get().isLoaded("oritech")) {
                event.setCanceled(true);
            } else if (mode == InteractionMode.WRENCH_CREATE && ModList.get().isLoaded("create")) {
                event.setCanceled(true);
            } else if (mode == InteractionMode.PORTABLE_MIXER
                    || mode == InteractionMode.PORTABLE_FORGE_HAMMER
                    || mode == InteractionMode.QUANTUM_EXTRACTION
                    || mode == InteractionMode.CONFIG_CARD) {
                event.setCanceled(true);
            } else if (mode == InteractionMode.PIPETTE
                    && icu.silvet.mekanismomnitool.compat.mekanism.PipettePriorityRadialCompat.canOpen(held)) {
                event.setCanceled(true);
            }
        }
    }

    /**
     * Mode-scoped scroll routing:
     * Only intercepts InputEvent.MouseScrollingEvent when active mode is PIPETTE or PROJECTION_ASSIST
     * and modifier keys (Shift / Ctrl) are held.
     */
    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null) {
            return;
        }
        ItemStack held = mc.player.getMainHandItem();
        if (!OmniToolStateHelper.isMekaTool(held)) {
            return;
        }

        double deltaY = event.getScrollDeltaY();
        if (deltaY == 0.0) {
            return;
        }
        int dir = deltaY > 0 ? 1 : -1;
        boolean shift = mc.options.keyShift.isDown();
        boolean ctrl = mc.options.keySprint.isDown();
        boolean alt = isLeftAltDown(mc);
        if (!shift && !ctrl && !alt) {
            return;
        }

        InteractionMode mode = OmniToolStateHelper.getActiveMode(held);
        if (mode == InteractionMode.PIPETTE && (shift || ctrl)) {
            int step;
            if (shift && ctrl) {
                step = 1000 * dir;
            } else if (shift) {
                step = 100 * dir;
            } else {
                step = 10 * dir;
            }
            PacketDistributor.sendToServer(new ModNetwork.AdjustPipetteStepPayload(false, step));
            event.setCanceled(true);
        } else if (mode == InteractionMode.PROJECTION_ASSIST) {
            if (!icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.isVisionActive(mc.player)) {
                return;
            }
            if (alt && ctrl && !shift) {
                PacketDistributor.sendToServer(new ModNetwork.AdjustProjectionPayload(ModNetwork.AdjustProjectionPayload.ACTION_MOVE, dir));
                event.setCanceled(true);
            } else if (alt && !shift && !ctrl) {
                PacketDistributor.sendToServer(new ModNetwork.AdjustProjectionPayload(ModNetwork.AdjustProjectionPayload.ACTION_SLICE, dir));
                event.setCanceled(true);
            } else if (shift && !ctrl) {
                PacketDistributor.sendToServer(new ModNetwork.AdjustProjectionPayload(ModNetwork.AdjustProjectionPayload.ACTION_ROT_Y, dir));
                event.setCanceled(true);
            } else if (ctrl && !shift) {
                PacketDistributor.sendToServer(new ModNetwork.AdjustProjectionPayload(ModNetwork.AdjustProjectionPayload.ACTION_MIRROR, dir));
                event.setCanceled(true);
            }
        }
    }
}
