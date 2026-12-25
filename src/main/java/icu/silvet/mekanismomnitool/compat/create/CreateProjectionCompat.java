package icu.silvet.mekanismomnitool.compat.create;

import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.schematics.SchematicItem;
import icu.silvet.mekanismomnitool.core.unit.ProjectionAssistData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Soft-dependency Create Schematic bridge for §4.7 Projection Assist Unit.
 */
public final class CreateProjectionCompat {
    private CreateProjectionCompat() {}

    @Nullable
    public static ProjectionAssistData tryBindFromItem(ItemStack stack, ProjectionAssistData current) {
        if (stack.isEmpty()) {
            return null;
        }
        String file = stack.get(AllDataComponents.SCHEMATIC_FILE);
        if (file == null || file.isEmpty()) {
            return null;
        }
        String owner = stack.get(AllDataComponents.SCHEMATIC_OWNER);
        ProjectionAssistData bound = current.withCreateBinding(owner == null ? "" : owner, file);
        Boolean deployed = stack.get(AllDataComponents.SCHEMATIC_DEPLOYED);
        BlockPos anchor = stack.get(AllDataComponents.SCHEMATIC_ANCHOR);
        if (Boolean.TRUE.equals(deployed) && anchor != null) {
            Rotation rot = stack.get(AllDataComponents.SCHEMATIC_ROTATION);
            Mirror mir = stack.get(AllDataComponents.SCHEMATIC_MIRROR);
            int rotOrd = rot != null ? rot.ordinal() : 0;
            int mirOrd = mir != null ? mir.ordinal() : 0;
            bound = new ProjectionAssistData(
                    bound.sourceKind(), bound.boundOwner(), bound.boundFile(),
                    true, java.util.Optional.of(anchor), rotOrd, mirOrd, 0
            );
            // Cancel original schematic placement in the world
            stack.set(AllDataComponents.SCHEMATIC_DEPLOYED, false);
            stack.remove(AllDataComponents.SCHEMATIC_ANCHOR);
        }
        return bound;
    }

    @SuppressWarnings("unchecked")
    public static Map<BlockPos, BlockState> loadRawBlocks(Level level, String owner, String file) {
        Map<BlockPos, BlockState> map = new LinkedHashMap<>();
        if (file == null || file.isEmpty()) {
            return map;
        }
        ItemStack dummy = SchematicItem.create(level, file, owner == null ? "" : owner);
        StructureTemplate template = SchematicItem.loadSchematic(level, dummy);
        if (template == null || template.getSize().equals(net.minecraft.core.Vec3i.ZERO)) {
            return map;
        }
        try {
            Field palettesField = StructureTemplate.class.getDeclaredField("palettes");
            palettesField.setAccessible(true);
            List<StructureTemplate.Palette> palettes = (List<StructureTemplate.Palette>) palettesField.get(template);
            if (palettes == null || palettes.isEmpty()) {
                return map;
            }
            for (StructureTemplate.StructureBlockInfo info : palettes.get(0).blocks()) {
                BlockState state = info.state();
                if (state != null && !state.isAir()) {
                    map.put(info.pos().immutable(), state);
                }
            }
        } catch (Throwable ignored) {
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    public static Map<BlockPos, BlockState> loadBlocks(Level level, ProjectionAssistData data) {
        Map<BlockPos, BlockState> map = new LinkedHashMap<>();
        if (data.sourceKind() != ProjectionAssistData.SOURCE_CREATE_SCHEMATIC || data.boundFile().isEmpty()) {
            return map;
        }
        ItemStack dummy = SchematicItem.create(level, data.boundFile(), data.boundOwner());
        Rotation rot = data.getRotation();
        Mirror mir = data.getMirror();
        dummy.set(AllDataComponents.SCHEMATIC_ROTATION, rot);
        dummy.set(AllDataComponents.SCHEMATIC_MIRROR, mir);

        StructureTemplate template = SchematicItem.loadSchematic(level, dummy);
        if (template == null || template.getSize().equals(net.minecraft.core.Vec3i.ZERO)) {
            return map;
        }
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rot).setMirror(mir);

        try {
            Field palettesField = StructureTemplate.class.getDeclaredField("palettes");
            palettesField.setAccessible(true);
            List<StructureTemplate.Palette> palettes = (List<StructureTemplate.Palette>) palettesField.get(template);
            if (palettes == null || palettes.isEmpty()) {
                return map;
            }
            for (StructureTemplate.StructureBlockInfo info : palettes.get(0).blocks()) {
                BlockState state = info.state();
                if (state == null || state.isAir()) {
                    continue;
                }
                BlockPos rel = StructureTemplate.calculateRelativePosition(settings, info.pos());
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
        } catch (Throwable ignored) {
        }
        return map;
    }
}
