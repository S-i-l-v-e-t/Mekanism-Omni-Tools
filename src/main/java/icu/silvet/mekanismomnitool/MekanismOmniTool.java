package icu.silvet.mekanismomnitool;

import com.mojang.logging.LogUtils;
import icu.silvet.mekanismomnitool.compat.mekanism.OmniToolModules;
import icu.silvet.mekanismomnitool.core.config.OmniToolClientConfig;
import icu.silvet.mekanismomnitool.core.event.OmniToolEvents;
import icu.silvet.mekanismomnitool.core.network.ModNetwork;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(MekanismOmniTool.MOD_ID)
public class MekanismOmniTool {
    public static final String MOD_ID = "mekanismomnitool";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MekanismOmniTool(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.CLIENT, OmniToolClientConfig.SPEC);
        ModDataComponents.DATA_COMPONENTS.register(modEventBus);
        if (ModList.get().isLoaded("mekanism")) {
            OmniToolModules.register(modEventBus);
        }
        modEventBus.addListener(ModNetwork::registerPayloads);
        NeoForge.EVENT_BUS.register(OmniToolEvents.class);

        LOGGER.info("Mekanism: Omni tool initialized. Detected optional mods: mek={}, ie={}, ip={}, ae2={}, oritech={}, create={}, jei={}",
                ModList.get().isLoaded("mekanism"),
                ModList.get().isLoaded("immersiveengineering"),
                ModList.get().isLoaded("immersivepetroleum"),
                ModList.get().isLoaded("ae2"),
                ModList.get().isLoaded("oritech"),
                ModList.get().isLoaded("create"),
                ModList.get().isLoaded("jei"));
    }
}
