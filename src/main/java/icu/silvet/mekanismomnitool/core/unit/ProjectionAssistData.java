package icu.silvet.mekanismomnitool.core.unit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

import java.util.Optional;

/**
 * DataComponent state for §4.7 Projection Assist Unit:
 * - sourceKind: 0 = NONE, 1 = CREATE_SCHEMATIC, 2 = IP_PROJECTOR
 * - boundOwner: Create schematic owner name (empty for IP)
 * - boundFile: Create schematic file name (e.g. "foo.nbt") OR IP multiblock ResourceLocation string
 * - deployed: whether the anchor is locked in world (unlocked only via empty offhand LAlt + Right Click)
 * - rotation: 0..3 (Y-axis Rotation ordinal only; X/Z rotation intentionally omitted)
 * - mirror: 0..2 (Mirror ordinal: NONE, LEFT_RIGHT, FRONT_BACK)
 * - sliceLayer: 0 = unsliced (all layers), 1..totalLayers = show bottom sliceLayer layers only
 */
public record ProjectionAssistData(
        int sourceKind,
        String boundOwner,
        String boundFile,
        boolean deployed,
        Optional<BlockPos> anchor,
        int rotation,
        int mirror,
        int sliceLayer
) {
    public static final int SOURCE_NONE = 0;
    public static final int SOURCE_CREATE_SCHEMATIC = 1;
    public static final int SOURCE_IP_PROJECTOR = 2;

    public static final ProjectionAssistData EMPTY = new ProjectionAssistData(
            SOURCE_NONE, "", "", false, Optional.empty(), 0, 0, 0
    );

    public static final Codec<ProjectionAssistData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("source_kind", SOURCE_NONE).forGetter(ProjectionAssistData::sourceKind),
            Codec.STRING.optionalFieldOf("bound_owner", "").forGetter(ProjectionAssistData::boundOwner),
            Codec.STRING.optionalFieldOf("bound_file", "").forGetter(ProjectionAssistData::boundFile),
            Codec.BOOL.optionalFieldOf("deployed", false).forGetter(ProjectionAssistData::deployed),
            BlockPos.CODEC.optionalFieldOf("anchor").forGetter(ProjectionAssistData::anchor),
            Codec.INT.optionalFieldOf("rotation", 0).forGetter(ProjectionAssistData::rotation),
            Codec.INT.optionalFieldOf("mirror", 0).forGetter(ProjectionAssistData::mirror),
            Codec.INT.optionalFieldOf("slice_layer", 0).forGetter(ProjectionAssistData::sliceLayer)
    ).apply(instance, ProjectionAssistData::new));

    public static final StreamCodec<ByteBuf, ProjectionAssistData> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                ByteBufCodecs.VAR_INT.encode(buf, val.sourceKind);
                ByteBufCodecs.STRING_UTF8.encode(buf, val.boundOwner);
                ByteBufCodecs.STRING_UTF8.encode(buf, val.boundFile);
                ByteBufCodecs.BOOL.encode(buf, val.deployed);
                ByteBufCodecs.optional(BlockPos.STREAM_CODEC).encode(buf, val.anchor);
                ByteBufCodecs.VAR_INT.encode(buf, val.rotation);
                ByteBufCodecs.VAR_INT.encode(buf, val.mirror);
                ByteBufCodecs.VAR_INT.encode(buf, val.sliceLayer);
            },
            buf -> new ProjectionAssistData(
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.optional(BlockPos.STREAM_CODEC).decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf)
            )
    );

    public boolean isBound() {
        return sourceKind != SOURCE_NONE && !boundFile.isEmpty();
    }

    public Rotation getRotation() {
        Rotation[] vals = Rotation.values();
        return vals[Math.floorMod(rotation, vals.length)];
    }

    public Mirror getMirror() {
        Mirror[] vals = Mirror.values();
        return vals[Math.floorMod(mirror, vals.length)];
    }

    public ProjectionAssistData withCreateBinding(String owner, String file) {
        return new ProjectionAssistData(SOURCE_CREATE_SCHEMATIC, owner == null ? "" : owner, file == null ? "" : file, false, Optional.empty(), 0, 0, 0);
    }

    public ProjectionAssistData withIpBinding(String multiblockId, int rot, int mir) {
        return new ProjectionAssistData(SOURCE_IP_PROJECTOR, "", multiblockId == null ? "" : multiblockId, false, Optional.empty(), rot, mir, 0);
    }

    public ProjectionAssistData withDeployed(BlockPos anchorPos) {
        return new ProjectionAssistData(sourceKind, boundOwner, boundFile, true, Optional.of(anchorPos.immutable()), rotation, mirror, sliceLayer);
    }

    public ProjectionAssistData withUnlocked() {
        return new ProjectionAssistData(sourceKind, boundOwner, boundFile, false, Optional.empty(), rotation, mirror, sliceLayer);
    }

    public ProjectionAssistData withRotationDelta(int delta) {
        int next = Math.floorMod(rotation + delta, Rotation.values().length);
        return new ProjectionAssistData(sourceKind, boundOwner, boundFile, deployed, anchor, next, mirror, sliceLayer);
    }

    public ProjectionAssistData withMirrorDelta(int delta) {
        int next = Math.floorMod(mirror + delta, Mirror.values().length);
        return new ProjectionAssistData(sourceKind, boundOwner, boundFile, deployed, anchor, rotation, next, sliceLayer);
    }

    public ProjectionAssistData withSliceLayer(int nextSlice) {
        return new ProjectionAssistData(sourceKind, boundOwner, boundFile, deployed, anchor, rotation, mirror, nextSlice);
    }
}
