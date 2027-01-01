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
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import org.joml.Matrix4f;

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

    private static final java.util.List<HighlightedCheckBox> CHECK_HIGHLIGHTS = new java.util.ArrayList<>();
    private static int checkTicksRemaining = 0;

    private record HighlightedCheckBox(BlockPos pos, net.minecraft.core.particles.DustParticleOptions color) {}

    private static final net.minecraft.core.particles.DustParticleOptions PARTICLE_MISSING =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1.0F, 1.0F, 1.0F), 0.7F);
    private static final net.minecraft.core.particles.DustParticleOptions PARTICLE_WRONG_STATE =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1.0F, 0.55F, 0.0F), 0.7F);
    private static final net.minecraft.core.particles.DustParticleOptions PARTICLE_WRONG_BLOCK =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1.0F, 0.1F, 0.1F), 0.7F);

    private ProjectionAssistRenderer() {}

    /**
     * Client-only blueprint checker (Sprint + Right Click).
     * Marks mismatched blocks inside the active slice for 1s (20 ticks) with holder-only particle borders:
     * - White  = missing block
     * - Orange = wrong block state
     * - Red    = wrong block
     */
    public static void runBlueprintCheck(Minecraft mc, ItemStack tool) {
        if (mc.player == null || mc.level == null || !ProjectionAssistHelper.isVisionActive(mc.player)) {
            return;
        }
        ProjectionAssistData data = tool.getOrDefault(ModDataComponents.PROJECTION_ASSIST.get(), ProjectionAssistData.EMPTY);
        if (!data.deployed() || data.anchor().isEmpty()) {
            return;
        }
        Map<BlockPos, BlockState> blocks = getOrLoadBlocks(mc.level, data);
        int[] yRange = ProjectionAssistHelper.computeYRange(blocks);
        if (yRange == null) {
            return;
        }
        BlockPos anchor = data.anchor().get();
        CHECK_HIGHLIGHTS.clear();
        int missing = 0;
        int wrongState = 0;
        int wrongBlock = 0;
        for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
            if (!ProjectionAssistHelper.isWithinSlice(data, entry.getKey(), yRange[0], yRange[2])) {
                continue;
            }
            BlockState desired = entry.getValue();
            if (desired == null || desired.isAir()) {
                continue;
            }
            FluidState desiredFluid = desired.getFluidState();
            if (!desiredFluid.isEmpty() && !desiredFluid.isSource()) {
                continue;
            }
            BlockPos worldPos = anchor.offset(entry.getKey());
            BlockState existing = mc.level.getBlockState(worldPos);
            if (existing.equals(desired)) {
                continue;
            }
            if (existing.isAir() || (existing.canBeReplaced() && existing.getBlock() != desired.getBlock())) {
                CHECK_HIGHLIGHTS.add(new HighlightedCheckBox(worldPos, PARTICLE_MISSING));
                missing++;
            } else if (existing.getBlock() == desired.getBlock()) {
                CHECK_HIGHLIGHTS.add(new HighlightedCheckBox(worldPos, PARTICLE_WRONG_STATE));
                wrongState++;
            } else {
                CHECK_HIGHLIGHTS.add(new HighlightedCheckBox(worldPos, PARTICLE_WRONG_BLOCK));
                wrongBlock++;
            }
        }
        if (CHECK_HIGHLIGHTS.isEmpty()) {
            checkTicksRemaining = 0;
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.projection.check_ok"), true);
        } else {
            checkTicksRemaining = 20;
            emitCheckParticles(mc.level);
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "message.mekanismomnitool.projection.check_summary", missing, wrongState, wrongBlock), true);
        }
    }

    @SubscribeEvent
    public static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (checkTicksRemaining <= 0 || CHECK_HIGHLIGHTS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            CHECK_HIGHLIGHTS.clear();
            checkTicksRemaining = 0;
            return;
        }
        checkTicksRemaining--;
        if (checkTicksRemaining % 5 == 0) {
            emitCheckParticles(mc.level);
        }
        if (checkTicksRemaining <= 0) {
            CHECK_HIGHLIGHTS.clear();
        }
    }

    private static void emitCheckParticles(Level level) {
        int maxBoxes = Math.min(CHECK_HIGHLIGHTS.size(), 256);
        for (int i = 0; i < maxBoxes; i++) {
            HighlightedCheckBox box = CHECK_HIGHLIGHTS.get(i);
            spawnBlockBorderParticles(level, box.pos, box.color);
        }
    }

    private static void spawnBlockBorderParticles(Level level, BlockPos pos, net.minecraft.core.particles.DustParticleOptions particle) {
        double x0 = pos.getX();
        double y0 = pos.getY();
        double z0 = pos.getZ();
        double x1 = x0 + 1.0;
        double y1 = y0 + 1.0;
        double z1 = z0 + 1.0;
        double[] steps = {0.0, 0.33, 0.67, 1.0};
        for (double t : steps) {
            // X-aligned edges
            level.addAlwaysVisibleParticle(particle, x0 + t, y0, z0, 0, 0, 0);
            level.addAlwaysVisibleParticle(particle, x0 + t, y0, z1, 0, 0, 0);
            level.addAlwaysVisibleParticle(particle, x0 + t, y1, z0, 0, 0, 0);
            level.addAlwaysVisibleParticle(particle, x0 + t, y1, z1, 0, 0, 0);
            if (t > 0.0 && t < 1.0) {
                // Y-aligned edges
                level.addAlwaysVisibleParticle(particle, x0, y0 + t, z0, 0, 0, 0);
                level.addAlwaysVisibleParticle(particle, x1, y0 + t, z0, 0, 0, 0);
                level.addAlwaysVisibleParticle(particle, x0, y0 + t, z1, 0, 0, 0);
                level.addAlwaysVisibleParticle(particle, x1, y0 + t, z1, 0, 0, 0);
                // Z-aligned edges
                level.addAlwaysVisibleParticle(particle, x0, y0, z0 + t, 0, 0, 0);
                level.addAlwaysVisibleParticle(particle, x1, y0, z0 + t, 0, 0, 0);
                level.addAlwaysVisibleParticle(particle, x0, y1, z0 + t, 0, 0, 0);
                level.addAlwaysVisibleParticle(particle, x1, y1, z0 + t, 0, 0, 0);
            }
        }
    }

    private static Map<BlockPos, BlockState> getOrLoadBlocks(Level level, ProjectionAssistData data) {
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
        return cachedBlocks;
    }

    private static BlockPos resolvePreviewAnchor(Minecraft mc, Player player) {
        if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bhr
                && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            return bhr.getBlockPos().relative(bhr.getDirection());
        }
        double dist = Math.min(5.0, player.blockInteractionRange() * 0.65);
        return BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(dist)));
    }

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
        ItemStack tool = findProjectionToolInHotbar(player);
        if (tool.isEmpty()) {
            return;
        }
        if (!ProjectionAssistHelper.isVisionActive(player)) {
            return;
        }
        ProjectionAssistData data = tool.getOrDefault(ModDataComponents.PROJECTION_ASSIST.get(), ProjectionAssistData.EMPTY);
        if (!data.isBound()) {
            return;
        }
        // Unanchored preview only renders while actively held in mainhand/offhand, not when sitting in hotbar
        if (!data.deployed() && tool != player.getMainHandItem() && tool != player.getOffhandItem()) {
            return;
        }

        Map<BlockPos, BlockState> blocks = getOrLoadBlocks(level, data);
        if (blocks.isEmpty()) {
            return;
        }

        BlockPos anchor = (data.deployed() && data.anchor().isPresent())
                ? data.anchor().get()
                : resolvePreviewAnchor(mc, player);
        PoseStack poseStack = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        BlockRenderDispatcher dispatcher = mc.getBlockRenderer();

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);

        int[] yRange = ProjectionAssistHelper.computeYRange(blocks);
        if (yRange == null) {
            poseStack.popPose();
            return;
        }

        int rendered = 0;
        for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
            if (rendered >= 1500) {
                break;
            }
            if (!ProjectionAssistHelper.isWithinSlice(data, entry.getKey(), yRange[0], yRange[2])) {
                continue;
            }
            BlockPos worldPos = anchor.offset(entry.getKey());
            if (worldPos.distSqr(player.blockPosition()) > 64 * 64) {
                continue;
            }
            BlockState desired = entry.getValue();
            FluidState desiredFluid = desired.getFluidState();
            if (!desiredFluid.isEmpty() && !desiredFluid.isSource()) {
                continue;
            }
            BlockState existing = level.getBlockState(worldPos);
            if (existing.equals(desired)) {
                continue;
            }
            poseStack.pushPose();
            poseStack.translate(worldPos.getX(), worldPos.getY(), worldPos.getZ());
            poseStack.translate(0.05, 0.05, 0.05);
            poseStack.scale(0.9F, 0.9F, 0.9F);
            try {
                FluidState fluidState = desired.getFluidState();
                if (!fluidState.isEmpty() && desired.getBlock().asItem() == net.minecraft.world.item.Items.AIR) {
                    renderFluidGhost(mc, poseStack, buffers, level, worldPos, fluidState);
                } else {
                    dispatcher.renderSingleBlock(desired, poseStack, buffers, 0x00F000F0, OverlayTexture.NO_OVERLAY);
                }
            } catch (Throwable ignored) {
                // Ignore blocks whose custom renderers fail inside ghost pass
            }
            poseStack.popPose();
            rendered++;
        }

        BlockPos hovered = ProjectionAssistHelper.findHoveredProjectedPos(level, player, data, cachedBlocks);
        if (hovered != null) {
            VertexConsumer lineBuffer = buffers.getBuffer(RenderType.lines());
            LevelRenderer.renderLineBox(
                    poseStack, lineBuffer,
                    new AABB(hovered).inflate(0.005),
                    0.2F, 0.95F, 1.0F, 0.95F
            );
        }

        poseStack.popPose();
        buffers.endBatch();
    }

    private static ItemStack findProjectionToolInHotbar(Player player) {
        ItemStack main = player.getMainHandItem();
        if (isActiveProjectionTool(main)) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (isActiveProjectionTool(off)) {
            return off;
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack st = inv.getItem(i);
            if (isActiveProjectionTool(st)) {
                return st;
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean isActiveProjectionTool(ItemStack stack) {
        return OmniToolStateHelper.isMekaTool(stack)
                && OmniToolStateHelper.getActiveMode(stack) == InteractionMode.PROJECTION_ASSIST;
    }

    private static void renderFluidGhost(
            Minecraft mc,
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            Level level,
            BlockPos worldPos,
            FluidState fluidState
    ) {
        IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluidState.getType());
        ResourceLocation texId = ext.getStillTexture(fluidState, level, worldPos);
        if (texId == null) {
            return;
        }
        TextureAtlasSprite sprite = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(texId);
        int tint = ext.getTintColor(fluidState, level, worldPos);
        int a = (tint >>> 24) & 0xFF;
        if (a == 0) {
            a = 200;
        }
        int r = (tint >>> 16) & 0xFF;
        int g = (tint >>> 8) & 0xFF;
        int b = tint & 0xFF;
        float u0 = sprite.getU0();
        float u1 = sprite.getU1();
        float v0 = sprite.getV0();
        float v1 = sprite.getV1();
        int light = 0x00F000F0;
        int overlay = OverlayTexture.NO_OVERLAY;
        VertexConsumer vc = buffers.getBuffer(RenderType.translucent());
        Matrix4f m = poseStack.last().pose();
        float x0 = 0.0F, y0 = 0.0F, z0 = 0.0F;
        float x1 = 1.0F, y1 = 1.0F, z1 = 1.0F;
        // Top (+Y)
        vc.addVertex(m, x0, y1, z0).setColor(r, g, b, a).setUv(u0, v0).setOverlay(overlay).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x0, y1, z1).setColor(r, g, b, a).setUv(u0, v1).setOverlay(overlay).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setOverlay(overlay).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x1, y1, z0).setColor(r, g, b, a).setUv(u1, v0).setOverlay(overlay).setLight(light).setNormal(0, 1, 0);
        // Bottom (-Y)
        vc.addVertex(m, x0, y0, z1).setColor(r, g, b, a).setUv(u0, v1).setOverlay(overlay).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(m, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setOverlay(overlay).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(m, x1, y0, z0).setColor(r, g, b, a).setUv(u1, v0).setOverlay(overlay).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(m, x1, y0, z1).setColor(r, g, b, a).setUv(u1, v1).setOverlay(overlay).setLight(light).setNormal(0, -1, 0);
        // North (-Z)
        vc.addVertex(m, x1, y1, z0).setColor(r, g, b, a).setUv(u0, v0).setOverlay(overlay).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(m, x1, y0, z0).setColor(r, g, b, a).setUv(u0, v1).setOverlay(overlay).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(m, x0, y0, z0).setColor(r, g, b, a).setUv(u1, v1).setOverlay(overlay).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(m, x0, y1, z0).setColor(r, g, b, a).setUv(u1, v0).setOverlay(overlay).setLight(light).setNormal(0, 0, -1);
        // South (+Z)
        vc.addVertex(m, x0, y1, z1).setColor(r, g, b, a).setUv(u0, v0).setOverlay(overlay).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(m, x0, y0, z1).setColor(r, g, b, a).setUv(u0, v1).setOverlay(overlay).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(m, x1, y0, z1).setColor(r, g, b, a).setUv(u1, v1).setOverlay(overlay).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(u1, v0).setOverlay(overlay).setLight(light).setNormal(0, 0, 1);
        // West (-X)
        vc.addVertex(m, x0, y1, z0).setColor(r, g, b, a).setUv(u0, v0).setOverlay(overlay).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v1).setOverlay(overlay).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x0, y0, z1).setColor(r, g, b, a).setUv(u1, v1).setOverlay(overlay).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x0, y1, z1).setColor(r, g, b, a).setUv(u1, v0).setOverlay(overlay).setLight(light).setNormal(-1, 0, 0);
        // East (+X)
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(u0, v0).setOverlay(overlay).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x1, y0, z1).setColor(r, g, b, a).setUv(u0, v1).setOverlay(overlay).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x1, y0, z0).setColor(r, g, b, a).setUv(u1, v1).setOverlay(overlay).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x1, y1, z0).setColor(r, g, b, a).setUv(u1, v0).setOverlay(overlay).setLight(light).setNormal(1, 0, 0);
    }
}
