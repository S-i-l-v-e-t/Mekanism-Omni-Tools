package icu.silvet.mekanismomnitool.compat.ip;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import flaxbeard.immersivepetroleum.common.IPDataComponents;
import flaxbeard.immersivepetroleum.common.util.projector.Settings;
import icu.silvet.mekanismomnitool.core.unit.ProjectionAssistData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Soft-dependency Immersive Petroleum Projector bridge for §4.7 Projection Assist Unit.
 */
public final class IPProjectionCompat {
    private IPProjectionCompat() {}

    @Nullable
    public static ProjectionAssistData tryBindFromItem(ItemStack stack, ProjectionAssistData current) {
        if (stack.isEmpty() || !stack.has(IPDataComponents.PROJECTOR_SETTINGS)) {
            return null;
        }
        Settings.SettingsRecord rec = stack.get(IPDataComponents.PROJECTOR_SETTINGS);
        if (rec == null || rec.multiblock() == null) {
            return null;
        }
        int rot = rec.rotation() != null ? rec.rotation().ordinal() : 0;
        int mir = rec.isMirrored() ? Mirror.FRONT_BACK.ordinal() : Mirror.NONE.ordinal();
        ProjectionAssistData bound = current.withIpBinding(rec.multiblock().getUniqueName().toString(), rot, mir);
        if (rec.pos() != null) {
            bound = bound.withDeployed(rec.pos());
            // Cancel original IP projector placement (ProjectorItem checks pos != null, not isPlaced)
            stack.set(IPDataComponents.PROJECTOR_SETTINGS,
                    new Settings.SettingsRecord(rec.multiblock(), null, rec.mode(), rec.rotation(), rec.isMirrored(), false));
        }
        return bound;
    }

    public static Map<BlockPos, BlockState> loadBlocks(Level level, ProjectionAssistData data) {
        Map<BlockPos, BlockState> map = new LinkedHashMap<>();
        if (data.sourceKind() != ProjectionAssistData.SOURCE_IP_PROJECTOR || data.boundFile().isEmpty()) {
            return map;
        }
        ResourceLocation id = ResourceLocation.tryParse(data.boundFile());
        if (id == null) {
            return map;
        }
        MultiblockHandler.IMultiblock multiblock = MultiblockHandler.getByUniqueName(id);
        if (multiblock == null) {
            return map;
        }
        Rotation rot = data.getRotation();
        Mirror mir = data.getMirror();
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rot).setMirror(mir);
        BlockPos offset = computeIpOffset(multiblock.getSize(level), rot, mir == Mirror.FRONT_BACK);

        for (StructureTemplate.StructureBlockInfo info : multiblock.getStructure(level)) {
            BlockState state = info.state();
            if (state == null || state.isAir()) {
                continue;
            }
            BlockPos rel = StructureTemplate.calculateRelativePosition(settings, info.pos()).subtract(offset);
            BlockState transformed;
            try {
                transformed = state.mirror(mir).rotate(rot);
            } catch (Throwable ignored) {
                transformed = Blocks.AIR.defaultBlockState();
            }
            if (transformed != null && !transformed.isAir()) {
                map.put(rel, transformed);
            }
        }
        return map;
    }

    /**
     * Exact match of Immersive Petroleum's MultiblockProjection#updateData() corner-alignment & centering offset.
     */
    private static BlockPos computeIpOffset(net.minecraft.core.Vec3i size, Rotation rotation, boolean mirrored) {
        int ox = 0;
        int oz = 0;
        if (!mirrored) {
            switch (rotation) {
                case CLOCKWISE_90 -> ox = 1 - size.getZ();
                case CLOCKWISE_180 -> {
                    ox = 1 - size.getX();
                    oz = 1 - size.getZ();
                }
                case COUNTERCLOCKWISE_90 -> oz = 1 - size.getX();
                default -> {}
            }
        } else {
            switch (rotation) {
                case NONE -> ox = 1 - size.getX();
                case CLOCKWISE_90 -> {
                    ox = 1 - size.getZ();
                    oz = 1 - size.getX();
                }
                case CLOCKWISE_180 -> oz = 1 - size.getZ();
                default -> {}
            }
        }
        int cx = ((rotation.ordinal() % 2 == 0) ? size.getX() : size.getZ()) / 2;
        int cz = ((rotation.ordinal() % 2 == 0) ? size.getZ() : size.getX()) / 2;
        return new BlockPos(ox + cx, 0, oz + cz);
    }
}
