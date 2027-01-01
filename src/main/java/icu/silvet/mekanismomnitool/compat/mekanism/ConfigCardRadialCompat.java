package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import mekanism.api.radial.RadialData;
import mekanism.api.radial.mode.IRadialMode;
import mekanism.api.text.EnumColor;
import mekanism.client.gui.GuiRadialSelector;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-only native Mekanism GuiRadialSelector wheel for switching CONFIG_CARD sub-modes.
 * Opened via Secondary Modifier + Mekanism radial key while in CONFIG_CARD mode.
 * Never referenced directly from dedicated server code.
 */
public final class ConfigCardRadialCompat {
    public static final int MODE_MEK_CONFIG_CARD = 0;
    public static final int MODE_AE2_MEMORY_CARD = 1;
    public static final int MODE_CREATE_CLIPBOARD = 2;
    public static final int MODE_ORITECH_DESIGNATOR = 3;
    public static final int MODE_ORITECH_LASER = 4;

    public static final ResourceLocation CONFIG_CARD_WHEEL_ID =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "config_card_wheel");

    public static final ResourceLocation ICON_MEK_CONFIG_CARD =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "gui/radial/mek_config_card.png");
    public static final ResourceLocation ICON_AE2_MEMORY_CARD =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "gui/radial/ae2_memory_card.png");
    public static final ResourceLocation ICON_CREATE_CLIPBOARD =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "gui/radial/create_clipboard.png");
    public static final ResourceLocation ICON_ORITECH_DESIGNATOR =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "gui/radial/oritech_target.png");
    public static final ResourceLocation ICON_ORITECH_LASER =
            ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "gui/radial/oritech_laser.png");

    private ConfigCardRadialCompat() {}

    public static void open(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        List<CardMode> modes = buildAvailableModes();
        if (modes.isEmpty()) {
            return;
        }
        mc.setScreen(new GuiRadialSelector(EquipmentSlot.MAINHAND, new CardRadialData(modes), () -> mc.player));
    }

    public static List<CardMode> buildAvailableModes() {
        List<CardMode> modes = new ArrayList<>();
        if (ModList.get().isLoaded("mekanism")) {
            modes.add(new CardMode(MODE_MEK_CONFIG_CARD, langKeyFor(MODE_MEK_CONFIG_CARD), ICON_MEK_CONFIG_CARD, EnumColor.BRIGHT_GREEN));
        }
        if (ModList.get().isLoaded("ae2")) {
            modes.add(new CardMode(MODE_AE2_MEMORY_CARD, langKeyFor(MODE_AE2_MEMORY_CARD), ICON_AE2_MEMORY_CARD, EnumColor.PURPLE));
        }
        if (ModList.get().isLoaded("create")) {
            modes.add(new CardMode(MODE_CREATE_CLIPBOARD, langKeyFor(MODE_CREATE_CLIPBOARD), ICON_CREATE_CLIPBOARD, EnumColor.YELLOW));
        }
        if (ModList.get().isLoaded("oritech")) {
            modes.add(new CardMode(MODE_ORITECH_DESIGNATOR, langKeyFor(MODE_ORITECH_DESIGNATOR), ICON_ORITECH_DESIGNATOR, EnumColor.AQUA));
            modes.add(new CardMode(MODE_ORITECH_LASER, langKeyFor(MODE_ORITECH_LASER), ICON_ORITECH_LASER, EnumColor.RED));
        }
        return modes;
    }

    public static String langKeyFor(int mode) {
        return switch (mode) {
            case MODE_AE2_MEMORY_CARD -> "radial.mekanismomnitool.config_card.ae2";
            case MODE_CREATE_CLIPBOARD -> "radial.mekanismomnitool.config_card.create";
            case MODE_ORITECH_DESIGNATOR -> "radial.mekanismomnitool.config_card.oritech_designator";
            case MODE_ORITECH_LASER -> "radial.mekanismomnitool.config_card.oritech_laser";
            default -> "radial.mekanismomnitool.config_card.mek";
        };
    }

    public static boolean isConfigCardRadialData(RadialData<?> data) {
        return data != null && CONFIG_CARD_WHEEL_ID.equals(data.getIdentifier());
    }

    @Nullable
    public static <M extends IRadialMode> M getMode(ItemStack stack, RadialData<M> data) {
        int current = stack.getOrDefault(ModDataComponents.CONFIG_CARD_MODE.get(), MODE_MEK_CONFIG_CARD);
        for (M m : data.getModes()) {
            if (m instanceof CardMode cm && cm.mode == current) {
                return m;
            }
        }
        return data.getModes().isEmpty() ? null : data.getModes().get(0);
    }

    public record CardMode(int mode, String langKey, ResourceLocation icon, EnumColor color) implements IRadialMode {
        @NotNull
        @Override
        public Component sliceName() {
            return Component.translatable(langKey);
        }
    }

    private static final class CardRadialData extends RadialData<CardMode> {
        private final List<CardMode> modes;

        CardRadialData(List<CardMode> modes) {
            super(CONFIG_CARD_WHEEL_ID);
            this.modes = modes;
        }

        @Override
        public List<CardMode> getModes() {
            return modes;
        }

        @Override
        public int tryGetNetworkRepresentation(IRadialMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public int getNetworkRepresentation(CardMode mode) {
            return modes.indexOf(mode);
        }

        @Override
        public CardMode fromNetworkRepresentation(int networkRepresentation) {
            if (networkRepresentation < 0 || networkRepresentation >= modes.size()) {
                return null;
            }
            return modes.get(networkRepresentation);
        }
    }
}
