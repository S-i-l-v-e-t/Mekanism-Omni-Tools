package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import mekanism.api.IConfigCardAccess;
import mekanism.api.SerializationConstants;
import mekanism.api.Upgrade;
import mekanism.api.gear.IModule;
import mekanism.api.gear.IModuleContainer;
import mekanism.api.gear.IModuleHelper;
import mekanism.api.security.IBlockSecurityUtils;
import mekanism.api.text.EnumColor;
import mekanism.api.text.TextComponentUtil;
import mekanism.common.MekanismLang;
import mekanism.common.capabilities.Capabilities;
import mekanism.common.item.ItemConfigurator;
import mekanism.common.registries.MekanismDataComponents;
import mekanism.common.registries.MekanismItems;
import mekanism.common.registries.MekanismModules;
import mekanism.common.tile.component.TileComponentUpgrade;
import mekanism.common.tile.interfaces.IUpgradeTile;
import mekanism.common.util.NBTUtils;
import mekanism.common.util.UpgradeUtils;
import mekanism.common.util.WorldUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Soft-dependency Mekanism compatibility handler.
 * Delegates directly to Mekanism's own ItemConfigurator so zero configurator logic is duplicated.
 */
public final class MekanismCompat {
    private MekanismCompat() {}

    public static ItemConfigurator.ConfiguratorMode toConfiguratorMode(InteractionMode mode) {
        return switch (mode) {
            case WRENCH_MEK_ITEMS -> ItemConfigurator.ConfiguratorMode.CONFIGURATE_ITEMS;
            case WRENCH_MEK_FLUIDS -> ItemConfigurator.ConfiguratorMode.CONFIGURATE_FLUIDS;
            case WRENCH_MEK_CHEMICALS -> ItemConfigurator.ConfiguratorMode.CONFIGURATE_CHEMICALS;
            case WRENCH_MEK_ENERGY -> ItemConfigurator.ConfiguratorMode.CONFIGURATE_ENERGY;
            case WRENCH_MEK_HEAT -> ItemConfigurator.ConfiguratorMode.CONFIGURATE_HEAT;
            case WRENCH_MEK_EMPTY -> ItemConfigurator.ConfiguratorMode.EMPTY;
            case WRENCH_MEK_ROTATE -> ItemConfigurator.ConfiguratorMode.ROTATE;
            case WRENCH_MEK_WRENCH -> ItemConfigurator.ConfiguratorMode.WRENCH;
            default -> ItemConfigurator.ConfiguratorMode.CONFIGURATE_ITEMS;
        };
    }

    public static InteractionResult handleConfiguratorUseOn(PlayerInteractEvent.RightClickBlock event, InteractionMode mode) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        var hand = event.getHand();
        ItemStack realHeld = player.getItemInHand(hand);
        ItemStack virtualConfigurator = MekanismItems.CONFIGURATOR.asItem().getDefaultInstance();
        virtualConfigurator.set(MekanismDataComponents.CONFIGURATOR_MODE.get(), toConfiguratorMode(mode));

        // Swap virtual configurator into player's hand so Mekanism blocks checking
        // stack.canPerformAction(WRENCH_DISMANTLE / WRENCH_ROTATE) in useItemOn work natively.
        InteractionResult result;
        player.setItemInHand(hand, virtualConfigurator);
        try {
            if (mode == InteractionMode.WRENCH_MEK_WRENCH) {
                result = level.getBlockState(event.getPos())
                        .useItemOn(virtualConfigurator, level, player, hand, event.getHitVec())
                        .result();
            } else {
                UseOnContext ctx = new UseOnContext(level, player, hand, virtualConfigurator, event.getHitVec());
                result = virtualConfigurator.useOn(ctx);
                if (result == InteractionResult.PASS) {
                    result = level.getBlockState(event.getPos())
                            .useItemOn(virtualConfigurator, level, player, hand, event.getHitVec())
                            .result();
                }
            }
        } finally {
            player.setItemInHand(hand, realHeld);
        }
        return result;
    }

    /**
     * Reuses Mekanism's Capabilities.CONFIG_CARD and MekanismDataComponents.CONFIGURATION_DATA directly on Meka-Tool.
     */
    public static InteractionResult handleConfigCardUseOn(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        Level world = event.getLevel();
        BlockPos pos = event.getPos();
        Direction side = event.getFace();
        IConfigCardAccess access = WorldUtils.getCapability(world, Capabilities.CONFIG_CARD, pos, side);
        if (access == null) {
            return InteractionResult.PASS;
        }
        if (!IBlockSecurityUtils.INSTANCE.canAccessOrDisplayError(player, world, pos)) {
            return InteractionResult.FAIL;
        }
        ItemStack stack = event.getItemStack();
        if (player.isShiftKeyDown()) {
            if (!world.isClientSide) {
                String translationKey = access.getConfigCardName();
                CompoundTag data = access.getConfigurationData(world.registryAccess(), player);
                data.putString(SerializationConstants.DATA_NAME, translationKey);
                NBTUtils.writeRegistryEntry(data, SerializationConstants.DATA_TYPE, BuiltInRegistries.BLOCK, access.getConfigurationDataType());
                // Also record installed upgrades so pasting with Quantum Extraction Unit can sync them from inventory / AE2
                BlockEntity be = world.getBlockEntity(pos);
                if (be instanceof IUpgradeTile upgradeTile && upgradeTile.supportsUpgrades()) {
                    TileComponentUpgrade comp = upgradeTile.getComponent();
                    CompoundTag upgradesTag = new CompoundTag();
                    for (Upgrade u : comp.getSupportedTypes()) {
                        int count = comp.getUpgrades(u);
                        if (count > 0) {
                            upgradesTag.putInt(u.name(), count);
                        }
                    }
                    if (!upgradesTag.isEmpty()) {
                        data.put("mot_upgrades", upgradesTag);
                    }
                }
                stack.set(MekanismDataComponents.CONFIGURATION_DATA.get(), data);
                stack.set(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.LAST_CONFIG_SOURCE.get(), "mekanism");
                player.displayClientMessage(MekanismLang.CONFIG_CARD_GOT.translate(EnumColor.INDIGO, TextComponentUtil.translate(translationKey)), true);
            }
            return InteractionResult.sidedSuccess(world.isClientSide);
        }
        CompoundTag data = stack.get(MekanismDataComponents.CONFIGURATION_DATA.get());
        if (data == null || data.isEmpty() || !data.contains(SerializationConstants.DATA_TYPE, Tag.TAG_STRING)) {
            return InteractionResult.PASS;
        }
        ResourceLocation blockId = ResourceLocation.tryParse(data.getString(SerializationConstants.DATA_TYPE));
        Block storedType = blockId != null ? BuiltInRegistries.BLOCK.get(blockId) : null;
        if (storedType == null) {
            return InteractionResult.PASS;
        }
        if (!world.isClientSide) {
            if (access.isConfigurationDataCompatible(storedType)) {
                access.setConfigurationData(world.registryAccess(), player, data);
                access.configurationDataSet();
                // Sync copied upgrades onto target machine (creative sets directly; survival pulls from inventory -> AE2 -> auto-order)
                BlockEntity be = world.getBlockEntity(pos);
                if (be instanceof IUpgradeTile upgradeTile && upgradeTile.supportsUpgrades()
                        && data.contains("mot_upgrades", Tag.TAG_COMPOUND)) {
                    syncMekUpgradesOnPaste(player, stack, upgradeTile, data.getCompound("mot_upgrades"));
                }
                String nameKey = data.getString(SerializationConstants.DATA_NAME);
                player.displayClientMessage(MekanismLang.CONFIG_CARD_SET.translate(EnumColor.INDIGO, TextComponentUtil.translate(nameKey)), true);
            } else {
                player.displayClientMessage(MekanismLang.CONFIG_CARD_UNEQUAL.translateColored(EnumColor.RED), true);
            }
        }
        return InteractionResult.sidedSuccess(world.isClientSide);
    }

    private static void syncMekUpgradesOnPaste(Player player, ItemStack tool, IUpgradeTile target, CompoundTag upgradesTag) {
        TileComponentUpgrade comp = target.getComponent();
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(tool);
        boolean hasQuantum = container != null && container.hasEnabled(OmniToolModules.QUANTUM_EXTRACTION_UNIT);
        boolean autoCraft = hasQuantum && OmniToolModules.QuantumExtractionModule.isAutoCraftUpgrades(tool);

        for (String key : upgradesTag.getAllKeys()) {
            Upgrade upgrade;
            try {
                upgrade = Upgrade.valueOf(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (!comp.supports(upgrade)) {
                continue;
            }
            int desired = Math.min(upgrade.getMax(), upgradesTag.getInt(key));
            int current = comp.getUpgrades(upgrade);
            int needed = desired - current;
            if (needed <= 0) {
                continue;
            }
            if (player.isCreative()) {
                comp.addUpgrades(upgrade, needed);
                continue;
            }
            ItemStack upgradeStack = UpgradeUtils.getStack(upgrade);
            if (upgradeStack.isEmpty()) {
                continue;
            }
            // 1. Pull from player inventory
            int installed = 0;
            for (int i = 0; i < player.getInventory().getContainerSize() && installed < needed; i++) {
                ItemStack inv = player.getInventory().getItem(i);
                if (ItemStack.isSameItem(inv, upgradeStack)) {
                    int take = Math.min(inv.getCount(), needed - installed);
                    inv.shrink(take);
                    installed += take;
                }
            }
            // 2. Pull remaining from whichever storage is bound (AE2 with autocraft, or QIO)
            int stillNeeded = needed - installed;
            if (stillNeeded > 0 && hasQuantum && player instanceof ServerPlayer sp) {
                var qData = tool.getOrDefault(
                        icu.silvet.mekanismomnitool.core.unit.ModDataComponents.QUANTUM_EXTRACTION.get(),
                        icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData.EMPTY
                );
                if (qData.hasSingularity() && ModList.get().isLoaded("ae2")) {
                    installed += icu.silvet.mekanismomnitool.compat.ae2.AE2QuantumCompat
                            .extractOrOrderUpgrade(sp, tool, upgradeStack, stillNeeded, autoCraft);
                } else if (qData.hasQioFrequency()) {
                    installed += QuantumQioCompat.extractUpgradeFromQio(sp, qData, upgradeStack, stillNeeded);
                }
            }
            if (installed > 0) {
                comp.addUpgrades(upgrade, installed);
            }
        }
    }

    /**
     * Laser Interaction Unit stacking bonus: +2 / +3 / +4 / +5 blocks for 1..4 installed units.
     */
    public static double getLaserRangeBonus(ItemStack stack) {
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        if (container == null) {
            return 0.0;
        }
        if (!container.hasEnabled(OmniToolModules.LASER_INTERACTION_UNIT)) {
            return 0.0;
        }
        int units = container.installedCount(OmniToolModules.LASER_INTERACTION_UNIT);
        if (units <= 0) {
            return 0.0;
        }
        return Math.min(4, units) + 1;
    }

    /**
     * Checks whether the same player's equipped helmet has an enabled Vision Enhancement Unit.
     */
    public static boolean hasActiveHelmetVisionEnhancement(Player player) {
        ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
        if (helmet.isEmpty()) {
            return false;
        }
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(helmet);
        if (container == null) {
            return false;
        }
        IModule<?> module = container.getIfEnabled(MekanismModules.VISION_ENHANCEMENT_UNIT);
        return module != null;
    }
}
