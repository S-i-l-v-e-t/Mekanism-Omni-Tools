package icu.silvet.mekanismomnitool.core.input;

import com.mojang.blaze3d.platform.InputConstants;
import icu.silvet.mekanismomnitool.MekanismOmniTool;
import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = MekanismOmniTool.MOD_ID, value = Dist.CLIENT)
public final class OmniKeyBindings {
    public static final String CATEGORY = "key.categories.mekanismomnitool";

    public static final KeyMapping PIPETTE_EXACT_INPUT = new KeyMapping(
            "key.mekanismomnitool.pipette_exact_input",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            CATEGORY
    );

    public static final KeyMapping SECONDARY_MODIFIER = new KeyMapping(
            "key.mekanismomnitool.secondary_modifier",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_ALT,
            CATEGORY
    );

    private OmniKeyBindings() {}

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(PIPETTE_EXACT_INPUT);
        event.register(SECONDARY_MODIFIER);
    }
}
