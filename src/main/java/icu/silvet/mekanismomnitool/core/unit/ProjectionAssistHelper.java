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
     * Secondary Modifier + Right Click: binds Create schematic / IP projector from offhand only (never unlocks/resets).
     */
    public static void handleBind(ServerPlayer player, ItemStack tool) {
        if (!isVisionActive(player)) {
            return;
        }
        ItemStack offhand = player.getOffhandItem();
        if (offhand.isEmpty()) {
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

    /**
     * Sneak + Secondary Modifier + Right Click:
     * - If currently deployed -> unlock world anchor while preserving rotation, mirror, and slice.
     * - If already unlocked -> reset projection state completely.
     */
    public static void handleUnlockOrReset(ServerPlayer player, ItemStack tool) {
        if (!isVisionActive(player)) {
            return;
        }
        ProjectionAssistData current = tool.getOrDefault(ModDataComponents.PROJECTION_ASSIST.get(), ProjectionAssistData.EMPTY);
        if (current.isBound() && current.deployed()) {
            tool.set(ModDataComponents.PROJECTION_ASSIST.get(), current.withUnlocked());
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.projection.unlocked"), true);
        } else if (current.isBound()) {
            tool.set(ModDataComponents.PROJECTION_ASSIST.get(), ProjectionAssistData.EMPTY);
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.projection.reset"), true);
        }
    }

    /**
     * Moves the deployed projection anchor by `delta` blocks strictly along the player's nearest
     * single cardinal look axis (±X, ±Y, or ±Z — never diagonal).
     */
    public static void handleMoveAxis(ServerPlayer player, ItemStack tool, int delta) {
        if (!isVisionActive(player) || delta == 0) {
            return;
        }
        var type = ModDataComponents.PROJECTION_ASSIST.get();
        ProjectionAssistData data = tool.getOrDefault(type, ProjectionAssistData.EMPTY);
        if (!data.deployed() || data.anchor().isEmpty()) {
            return;
        }
        net.minecraft.core.Direction nearest = net.minecraft.core.Direction.orderedByNearest(player)[0];
        BlockPos nextAnchor = data.anchor().get().relative(nearest, delta);
        tool.set(type, data.withDeployed(nextAnchor));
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
     * Returns {minY, maxY, totalLayers} for non-empty projected blocks (ignoring non-source fluids),
     * or null if there are no renderable blocks.
     */
    @Nullable
    public static int[] computeYRange(Map<BlockPos, BlockState> blocks) {
        if (blocks.isEmpty()) {
            return null;
        }
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
            BlockState st = entry.getValue();
            if (st == null || st.isAir()) {
                continue;
            }
            var fs = st.getFluidState();
            if (!fs.isEmpty() && !fs.isSource()) {
                continue;
            }
            int y = entry.getKey().getY();
            if (y < minY) {
                minY = y;
            }
            if (y > maxY) {
                maxY = y;
            }
        }
        if (minY > maxY) {
            return null;
        }
        return new int[]{minY, maxY, maxY - minY + 1};
    }

    public static boolean isWithinSlice(ProjectionAssistData data, BlockPos rel, int minY, int totalLayers) {
        int slice = data.sliceLayer();
        if (slice <= 0 || slice >= totalLayers) {
            return true;
        }
        return rel.getY() <= (minY + slice - 1);
    }

    /**
     * Adjusts the projection layer slice clamped strictly to [1, totalLayers] (never 0 or > totalLayers).
     */
    public static void handleAdjustSlice(ServerPlayer player, ItemStack tool, int delta) {
        var type = ModDataComponents.PROJECTION_ASSIST.get();
        ProjectionAssistData data = tool.getOrDefault(type, ProjectionAssistData.EMPTY);
        if (!data.isBound()) {
            return;
        }
        Map<BlockPos, BlockState> blocks = loadBlocks(player.level(), data);
        int[] yRange = computeYRange(blocks);
        if (yRange == null) {
            return;
        }
        int totalLayers = yRange[2];
        int current = data.sliceLayer();
        if (current <= 0 || current > totalLayers) {
            current = totalLayers;
        }
        int next = Math.max(1, Math.min(totalLayers, current + delta));
        tool.set(type, data.withSliceLayer(next));
        player.displayClientMessage(
                Component.translatable("message.mekanismomnitool.projection.slice", next, totalLayers),
                true
        );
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
        int[] yRange = computeYRange(blocks);
        if (yRange == null) {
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
            if (!isWithinSlice(data, rel, yRange[0], yRange[2])) {
                continue;
            }
            BlockState desired = blocks.get(rel);
            if (desired == null || desired.isAir()) {
                continue;
            }
            var fs = desired.getFluidState();
            if (!fs.isEmpty() && !fs.isSource()) {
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
            // Support fluid source blocks: Pipette tank -> AE2 fluid -> AE2 chemical (if Pipette Unit enabled)
            var fluidState = desired.getFluidState();
            if (fluidState.isEmpty() || !fluidState.isSource()) {
                return InteractionResult.PASS;
            }
            var fluid = fluidState.getType();
            int bucketMb = net.neoforged.neoforge.fluids.FluidType.BUCKET_VOLUME;
            if (!serverPlayer.isCreative() && !consumeFluidFromSources(serverPlayer, tool, fluid, bucketMb)) {
                Component fluidName = new net.neoforged.neoforge.fluids.FluidStack(fluid, bucketMb).getHoverName();
                serverPlayer.displayClientMessage(
                        Component.translatable("message.mekanismomnitool.projection.missing_item", fluidName),
                        true
                );
                return InteractionResult.FAIL;
            }
            // Directly write the fluid source into the LevelChunkSection to completely bypass LiquidBlock#onPlace
            // (which otherwise schedules a fluid flow tick) and neighbor updates -> stays a truly still fluid source.
            net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkAt(worldPos);
            int sectionIdx = chunk.getSectionIndex(worldPos.getY());
            if (sectionIdx >= 0 && sectionIdx < chunk.getSectionsCount()) {
                net.minecraft.world.level.chunk.LevelChunkSection section = chunk.getSection(sectionIdx);
                section.setBlockState(worldPos.getX() & 15, worldPos.getY() & 15, worldPos.getZ() & 15, desired, false);
                chunk.setUnsaved(true);
                level.getChunkSource().getLightEngine().checkBlock(worldPos);
                level.sendBlockUpdated(worldPos, existing, desired, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            } else {
                level.setBlock(worldPos, desired, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
            level.playSound(null, worldPos, net.minecraft.sounds.SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.8F, 1.0F);
            serverPlayer.swing(InteractionHand.MAIN_HAND, true);
            return InteractionResult.CONSUME;
        }
        if (!serverPlayer.isCreative() && !consumeItemFromSources(serverPlayer, tool, neededItem)) {
            boolean openedCraftMenu = false;
            if (ModList.get().isLoaded("ae2")) {
                openedCraftMenu = AE2QuantumCompat.tryOpenCraftAmountMenu(serverPlayer, tool, new ItemStack(neededItem), 1);
            }
            if (!openedCraftMenu) {
                serverPlayer.displayClientMessage(
                        Component.translatable("message.mekanismomnitool.projection.missing_item", neededItem.getDescription()),
                        true
                );
            }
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

    /**
     * Extracts `amountMb` of a fluid source block in strict priority order:
     * 1. Tool's Pipette tank fluid (if Pipette Unit enabled)
     * 2. Tool's Pipette tank matching Mekanism chemical (if Pipette Unit enabled, with rotary conversion)
     * 3. Linked AE2 storage network fluid
     * 4. Linked AE2 storage network matching Mekanism chemical (if Pipette Unit enabled, with rotary conversion)
     */
    private static boolean consumeFluidFromSources(
            ServerPlayer player,
            ItemStack tool,
            net.minecraft.world.level.material.Fluid fluid,
            int amountMb
    ) {
        // 1. Pipette tank fluid
        if (ModList.get().isLoaded("mekanism")
                && icu.silvet.mekanismomnitool.compat.mekanism.PipetteCompat.tryConsumeFluidFromPipette(tool, fluid, amountMb)) {
            return true;
        }
        // 2. Pipette tank matching chemical (converted via rotary conversion)
        if (ModList.get().isLoaded("mekanism")
                && icu.silvet.mekanismomnitool.compat.mekanism.PipetteCompat.tryConsumeChemicalFromPipetteAsFluid(player, tool, fluid, amountMb)) {
            return true;
        }
        QuantumExtractionData qData = tool.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
        // 3. AE2 fluid
        if (ModList.get().isLoaded("ae2") && AE2QuantumCompat.extractFluidFromAe2(player, qData, fluid, amountMb)) {
            return true;
        }
        // 4. AE2 chemical (converted via Pipette Unit's rotary conversion)
        if (ModList.get().isLoaded("mekanism") && ModList.get().isLoaded("ae2")
                && icu.silvet.mekanismomnitool.compat.mekanism.PipetteCompat.tryConsumeChemicalFromAe2AsFluid(player, tool, qData, fluid, amountMb)) {
            return true;
        }
        return false;
    }
}
