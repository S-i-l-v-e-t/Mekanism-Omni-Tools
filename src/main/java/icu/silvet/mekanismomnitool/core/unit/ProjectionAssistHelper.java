package icu.silvet.mekanismomnitool.core.unit;

import icu.silvet.mekanismomnitool.compat.ae2.AE2QuantumCompat;
import icu.silvet.mekanismomnitool.compat.create.CreateProjectionCompat;
import icu.silvet.mekanismomnitool.compat.ip.IPProjectionCompat;
import icu.silvet.mekanismomnitool.compat.mekanism.MekanismCompat;
import icu.silvet.mekanismomnitool.compat.mekanism.QuantumQioCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Map;

/**
 * Shared server/client logic for §4.7 Projection Assist Unit:
 * - Gated strictly by the same player's helmet Vision Enhancement Unit (silent if inactive).
 * - LAlt + Right Click with Create Schematic / IP Projector in offhand binds it; empty offhand resets & unlocks.
 * - Shift + Right Click block (or Shift + Alt + Right Click air) deploys and locks anchor.
 * - Shift + Scroll rotates Y axis; Ctrl + Scroll cycles Mirror (no X/Z rotation).
 * - Right Click performs Litematica-style Easy Place: Inventory -> QIO -> AE2 (exact BlockState, NO BE/storage NBT).
 */
public final class ProjectionAssistHelper {
    private ProjectionAssistHelper() {}

    public static boolean isVisionActive(Player player) {
        return ModList.get().isLoaded("mekanism") && MekanismCompat.hasActiveHelmetVisionEnhancement(player);
    }

    public static Map<BlockPos, BlockState> loadBlocks(Level level, ProjectionAssistData data) {
        if (!data.isBound()) {
            return Collections.emptyMap();
        }
        if (data.sourceKind() == ProjectionAssistData.SOURCE_CREATE_SCHEMATIC && ModList.get().isLoaded("create")) {
            return CreateProjectionCompat.loadBlocks(level, data);
        }
        if (data.sourceKind() == ProjectionAssistData.SOURCE_IP_PROJECTOR && ModList.get().isLoaded("immersivepetroleum")) {
            return IPProjectionCompat.loadBlocks(level, data);
        }
        return Collections.emptyMap();
    }

    /**
     * LAlt + Right Click:
     * - Offhand holds Create schematic or IP projector -> bind snapshot (unlocks previous anchor).
     * - Offhand is empty -> reset state & unlock anchor.
     */
    public static void handleBindOrReset(ServerPlayer player, ItemStack tool) {
        if (!isVisionActive(player)) {
            return;
        }
        ItemStack offhand = player.getOffhandItem();
        if (offhand.isEmpty()) {
            tool.set(ModDataComponents.PROJECTION_ASSIST.get(), ProjectionAssistData.EMPTY);
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.projection.reset"), true);
            return;
        }
        ProjectionAssistData current = tool.getOrDefault(ModDataComponents.PROJECTION_ASSIST.get(), ProjectionAssistData.EMPTY);
        ProjectionAssistData bound = null;
        if (ModList.get().isLoaded("create")) {
            bound = CreateProjectionCompat.tryBindFromItem(offhand, current);
        }
        if (bound == null && ModList.get().isLoaded("immersivepetroleum")) {
            bound = IPProjectionCompat.tryBindFromItem(offhand, current);
        }
        if (bound != null) {
            tool.set(ModDataComponents.PROJECTION_ASSIST.get(), bound);
            player.displayClientMessage(
                    Component.translatable("message.mekanismomnitool.projection.bound", bound.boundFile()),
                    true
            );
        }
    }

    public static InteractionResult handleDeployAt(Player player, ItemStack tool, BlockPos anchorPos) {
        if (!isVisionActive(player)) {
            return InteractionResult.PASS;
        }
        ProjectionAssistData data = tool.getOrDefault(ModDataComponents.PROJECTION_ASSIST.get(), ProjectionAssistData.EMPTY);
        if (!data.isBound() || data.deployed()) {
            return InteractionResult.PASS;
        }
        if (!player.level().isClientSide) {
            tool.set(ModDataComponents.PROJECTION_ASSIST.get(), data.withDeployed(anchorPos));
            player.displayClientMessage(
                    Component.translatable("message.mekanismomnitool.projection.deployed",
                            anchorPos.getX(), anchorPos.getY(), anchorPos.getZ()),
                    true
            );
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    public static InteractionResult handleDeployInAir(Player player, ItemStack tool) {
        if (!isVisionActive(player)) {
            return InteractionResult.PASS;
        }
        ProjectionAssistData data = tool.getOrDefault(ModDataComponents.PROJECTION_ASSIST.get(), ProjectionAssistData.EMPTY);
        if (!data.isBound() || data.deployed()) {
            return InteractionResult.PASS;
        }
        double dist = Math.min(5.0, player.blockInteractionRange() * 0.65);
        Vec3 target = player.getEyePosition().add(player.getLookAngle().scale(dist));
        return handleDeployAt(player, tool, BlockPos.containing(target));
    }

    /**
     * Ray-marches along the player's look vector up to blockInteractionRange() (includes Laser Interaction Unit bonus)
     * to find the first projected block that differs from the live world.
     */
    @Nullable
    public static BlockPos findHoveredProjectedPos(Level level, Player player, ProjectionAssistData data, Map<BlockPos, BlockState> blocks) {
        if (!data.deployed() || data.anchor().isEmpty() || blocks.isEmpty()) {
            return null;
        }
        BlockPos anchor = data.anchor().get();
        double maxDist = player.blockInteractionRange();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        BlockPos lastChecked = null;
        for (double d = 0.25; d <= maxDist; d += 0.1) {
            BlockPos worldPos = BlockPos.containing(eye.add(look.scale(d)));
            if (worldPos.equals(lastChecked)) {
                continue;
            }
            lastChecked = worldPos;
            BlockPos rel = worldPos.subtract(anchor);
            BlockState desired = blocks.get(rel);
            if (desired == null || desired.isAir()) {
                continue;
            }
            BlockState current = level.getBlockState(worldPos);
            if (!current.equals(desired)) {
                return worldPos;
            }
        }
        return null;
    }

    public static InteractionResult handleEasyPlace(Player player, ItemStack tool) {
        if (!isVisionActive(player)) {
            return InteractionResult.PASS;
        }
        ProjectionAssistData data = tool.getOrDefault(ModDataComponents.PROJECTION_ASSIST.get(), ProjectionAssistData.EMPTY);
        if (!data.deployed() || data.anchor().isEmpty()) {
            return InteractionResult.PASS;
        }
        Level level = player.level();
        Map<BlockPos, BlockState> blocks = loadBlocks(level, data);
        BlockPos worldPos = findHoveredProjectedPos(level, player, data, blocks);
        if (worldPos == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        // Server-side range validation (includes §4.6 Laser Interaction Unit bonus)
        double maxRange = serverPlayer.blockInteractionRange() + 0.5;
        if (serverPlayer.getEyePosition().distanceToSqr(Vec3.atCenterOf(worldPos)) > maxRange * maxRange) {
            return InteractionResult.FAIL;
        }
        if (!level.mayInteract(serverPlayer, worldPos)) {
            return InteractionResult.FAIL;
        }
        BlockState existing = level.getBlockState(worldPos);
        if (!existing.canBeReplaced()) {
            return InteractionResult.PASS;
        }
        BlockState desired = blocks.get(worldPos.subtract(data.anchor().get()));
        if (desired == null || desired.isAir() || !desired.canSurvive(level, worldPos)) {
            return InteractionResult.PASS;
        }
        Item neededItem = desired.getBlock().asItem();
        if (neededItem == Items.AIR) {
            return InteractionResult.PASS;
        }
        if (!serverPlayer.isCreative() && !consumeItemFromSources(serverPlayer, tool, neededItem)) {
            serverPlayer.displayClientMessage(
                    Component.translatable("message.mekanismomnitool.projection.missing_item", neededItem.getDescription()),
                    true
            );
            return InteractionResult.FAIL;
        }
        // Place exact BlockState ONLY — intentionally NEVER copy any BlockEntity/storage/container NBT in Survival!
        level.setBlock(worldPos, desired, 3);
        SoundType sound = desired.getSoundType(level, worldPos, serverPlayer);
        level.playSound(null, worldPos, sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        serverPlayer.swing(InteractionHand.MAIN_HAND, true);
        return InteractionResult.CONSUME;
    }

    /**
     * Extracts 1 matching item in strict priority order: Inventory -> QIO -> AE2.
     */
    private static boolean consumeItemFromSources(ServerPlayer player, ItemStack tool, Item item) {
        // 1. Player Inventory
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.is(item)) {
                st.shrink(1);
                return true;
            }
        }
        QuantumExtractionData qData = tool.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        ItemStack template = new ItemStack(item);
        // 2. QIO
        if (ModList.get().isLoaded("mekanism") && qData.hasQioFrequency()) {
            if (QuantumQioCompat.extractUpgradeFromQio(player, qData, template, 1) >= 1) {
                return true;
            }
        }
        // 3. AE2
        if (ModList.get().isLoaded("ae2") && qData.hasSingularity()) {
            if (AE2QuantumCompat.extractOneFromAe2(player, qData, template)) {
                return true;
            }
        }
        return false;
    }
}
