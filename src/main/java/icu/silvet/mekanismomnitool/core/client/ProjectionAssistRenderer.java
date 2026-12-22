package icu.silvet.mekanismomnitool.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.ProjectionAssistData;
import icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client hologram renderer for §4.7 Projection Assist Unit.
 * Only renders when the same player wears a MekaSuit helmet with Vision Enhancement Unit enabled.
 * Uses crisp ghost block rendering (Sodium/Iris friendly) for missing/mismatched blocks and highlights the Easy Place target.
 */
@EventBusSubscriber(modid = MekanismOmniTool.MOD_ID, value = Dist.CLIENT)
public final class ProjectionAssistRenderer {
    private static final Map<String, Map<BlockPos, BlockState>> SYNCED_RAW_CACHE = new HashMap<>();
    private static String cachedKey = "";
    private static Map<BlockPos, BlockState> cachedBlocks = Collections.emptyMap();

    private ProjectionAssistRenderer() {}

    public static void receiveSyncedRawBlocks(String owner, String file, Map<BlockPos, BlockState> rawBlocks) {
        String rawKey = (owner == null ? "" : owner) + "|" + (file == null ? "" : file);
        SYNCED_RAW_CACHE.put(rawKey, rawBlocks);
        cachedKey = "";
    }

    /**
     * Returns true if this is a Create schematic that has NO local file and has NOT been synced from the server yet.
     */
    public static boolean isMissingLocalSchematic(Level level, ProjectionAssistData data) {
        if (level == null || !data.isBound() || data.sourceKind() != ProjectionAssistData.SOURCE_CREATE_SCHEMATIC) {
            return false;
        }
        String rawKey = data.boundOwner() + "|" + data.boundFile();
        if (SYNCED_RAW_CACHE.containsKey(rawKey)) {
            return false;
        }
        return ProjectionAssistHelper.loadBlocks(level, data).isEmpty();
    }

    private static Map<BlockPos, BlockState> transformRaw(Map<BlockPos, BlockState> raw, ProjectionAssistData data) {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>(raw.size());
        Rotation rot = data.getRotation();
        Mirror mir = data.getMirror();
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rot).setMirror(mir);
        for (Map.Entry<BlockPos, BlockState> entry : raw.entrySet()) {
            BlockPos rel = StructureTemplate.calculateRelativePosition(settings, entry.getKey());
            BlockState transformed;
            try {
                transformed = entry.getValue().mirror(mir).rotate(rot);
            } catch (Throwable ignored) {
                transformed = Blocks.AIR.defaultBlockState();
            }
            if (transformed != null && !transformed.isAir()) {
                out.put(rel, transformed);
            }
        }
        return out;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        Level level = mc.level;
        if (player == null || level == null) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!OmniToolStateHelper.isMekaTool(held)
                || OmniToolStateHelper.getActiveMode(held) != InteractionMode.PROJECTION_ASSIST) {
            return;
        }
        if (!ProjectionAssistHelper.isVisionActive(player)) {
            return;
        }
        ProjectionAssistData data = held.getOrDefault(ModDataComponents.PROJECTION_ASSIST.get(), ProjectionAssistData.EMPTY);
        if (!data.deployed() || data.anchor().isEmpty()) {
            return;
        }

        String key = data.sourceKind() + "|" + data.boundOwner() + "|" + data.boundFile() + "|" + data.rotation() + "|" + data.mirror();
        if (!key.equals(cachedKey)) {
            cachedKey = key;
            Map<BlockPos, BlockState> loaded = ProjectionAssistHelper.loadBlocks(level, data);
            if (loaded.isEmpty() && data.sourceKind() == ProjectionAssistData.SOURCE_CREATE_SCHEMATIC) {
                String rawKey = data.boundOwner() + "|" + data.boundFile();
                Map<BlockPos, BlockState> raw = SYNCED_RAW_CACHE.get(rawKey);
                if (raw != null && !raw.isEmpty()) {
                    loaded = transformRaw(raw, data);
                }
            }
            cachedBlocks = loaded;
        }
        if (cachedBlocks.isEmpty()) {
            return;
        }

        BlockPos anchor = data.anchor().get();
        PoseStack poseStack = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        BlockRenderDispatcher dispatcher = mc.getBlockRenderer();
        VertexConsumer lineBuffer = buffers.getBuffer(RenderType.lines());

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);

        int rendered = 0;
        for (Map.Entry<BlockPos, BlockState> entry : cachedBlocks.entrySet()) {
            if (rendered >= 1500) {
                break;
            }
            BlockPos worldPos = anchor.offset(entry.getKey());
            if (worldPos.distSqr(player.blockPosition()) > 64 * 64) {
                continue;
            }
            BlockState desired = entry.getValue();
            BlockState existing = level.getBlockState(worldPos);
            if (existing.equals(desired)) {
                continue;
            }
            poseStack.pushPose();
            poseStack.translate(worldPos.getX(), worldPos.getY(), worldPos.getZ());
            poseStack.translate(0.05, 0.05, 0.05);
            poseStack.scale(0.9F, 0.9F, 0.9F);
            try {
                dispatcher.renderSingleBlock(desired, poseStack, buffers, 0x00F000F0, OverlayTexture.NO_OVERLAY);
            } catch (Throwable ignored) {
                // Ignore blocks whose custom renderers fail inside ghost pass
            }
            poseStack.popPose();
            rendered++;
        }

        BlockPos hovered = ProjectionAssistHelper.findHoveredProjectedPos(level, player, data, cachedBlocks);
        if (hovered != null) {
            LevelRenderer.renderLineBox(
                    poseStack, lineBuffer,
                    new AABB(hovered).inflate(0.005),
                    0.2F, 0.95F, 1.0F, 0.95F
            );
        }

        poseStack.popPose();
        buffers.endBatch();
    }
}
