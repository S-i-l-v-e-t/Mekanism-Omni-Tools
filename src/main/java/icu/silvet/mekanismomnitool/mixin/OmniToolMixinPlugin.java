package icu.silvet.mekanismomnitool.mixin;

import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Guards optional-mod Mixins so Mekanism: Omni tool loads cleanly regardless of which optional mods are present.
 */
public final class OmniToolMixinPlugin implements IMixinConfigPlugin {
    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".IRadialModuleContainerItemMixin")
                || mixinClassName.endsWith(".GuiRadialSelectorMixin")
                || mixinClassName.endsWith(".ItemMekaToolVeinMixin")
                || mixinClassName.endsWith(".ModuleVeinMiningUnitMixin")
                || mixinClassName.endsWith(".RenderTickHandlerMixin")
                || mixinClassName.endsWith(".GuiTankGaugeDropperMixin")
                || mixinClassName.endsWith(".GuiTankBarDropperMixin")
                || mixinClassName.endsWith(".FluidUtilsMixin")
                || mixinClassName.endsWith(".PacketDropperUseMixin")
                || mixinClassName.endsWith(".ModuleElectrolyticBreathingUnitMixin")
                || mixinClassName.endsWith(".ModuleGravitationalModulatingUnitMixin")
                || mixinClassName.endsWith(".ModuleGravitationalModulatingUnitClientMixin")
                || mixinClassName.endsWith(".MekanismHUDMixin")
                || mixinClassName.endsWith(".HUDRendererMixin")) {
            return LoadingModList.get().getModFileById("mekanism") != null;
        }
        if (mixinClassName.endsWith(".CreateRadialWrenchHandlerMixin")
                || mixinClassName.endsWith(".CreateFluidHelperMixin")
                || mixinClassName.endsWith(".CreateTrainRelocatorMixin")
                || mixinClassName.endsWith(".CreateContraptionHandlerClientMixin")
                || mixinClassName.endsWith(".CreateEdgeInteractionRendererMixin")) {
            return LoadingModList.get().getModFileById("create") != null;
        }
        if (mixinClassName.endsWith(".AE2ItemMenuHostLocatorMixin")
                || mixinClassName.endsWith(".AE2ContainerItemStrategiesMixin")) {
            return LoadingModList.get().getModFileById("ae2") != null;
        }
        if (mixinClassName.endsWith(".ICQueueProcessorMixin")) {
            return LoadingModList.get().getModFileById("immersiveconvergence") != null
                    && LoadingModList.get().getModFileById("mekanism") != null;
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
