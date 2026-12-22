package icu.silvet.mekanismomnitool.core.mode;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;

/**
 * Immutable 1.21.1 DataComponent record storing per-tool Omni-Tool state.
 */
public record OmniToolState(
        String activeMode,
        String lastWrenchMode,
        String harvestMode,
        String veinMode,
        int pipetteStepMb,
        boolean pipetteFluidToGas,
        boolean qioBlacklist,
        boolean qioDestroyUnstackable,
        boolean projectionLocked,
        Optional<BlockPos> projectionPos,
        int projectionRotY,
        int projectionRotX,
        int projectionRotZ,
        boolean projectionMirror,
        String oritechState,
        Optional<BlockPos> oritechBoundPos,
        Optional<BlockPos> oritechCopiedPos,
        int particleLauncherUnits,
        int laserUnits
) {
    public static final OmniToolState DEFAULT = new OmniToolState(
            InteractionMode.WRENCH_MEK_ITEMS.getSerializedName(),
            InteractionMode.WRENCH_MEK_ITEMS.getSerializedName(),
            HarvestMode.OFF.getSerializedName(),
            VeinMode.OFF.getSerializedName(),
            1000,
            true,
            false,
            false,
            false,
            Optional.empty(),
            0, 0, 0,
            false,
            OritechSelectorState.IDLE.getSerializedName(),
            Optional.empty(),
            Optional.empty(),
            0,
            0
    );

    private record ProjectionData(
            boolean locked,
            Optional<BlockPos> pos,
            int rotY,
            int rotX,
            int rotZ,
            boolean mirror
    ) {
        static final ProjectionData DEFAULT = new ProjectionData(false, Optional.empty(), 0, 0, 0, false);

        static final Codec<ProjectionData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.BOOL.optionalFieldOf("locked", false).forGetter(ProjectionData::locked),
                BlockPos.CODEC.optionalFieldOf("pos").forGetter(ProjectionData::pos),
                Codec.INT.optionalFieldOf("rot_y", 0).forGetter(ProjectionData::rotY),
                Codec.INT.optionalFieldOf("rot_x", 0).forGetter(ProjectionData::rotX),
                Codec.INT.optionalFieldOf("rot_z", 0).forGetter(ProjectionData::rotZ),
                Codec.BOOL.optionalFieldOf("mirror", false).forGetter(ProjectionData::mirror)
        ).apply(instance, ProjectionData::new));
    }

    private record OritechData(
            String state,
            Optional<BlockPos> boundPos,
            Optional<BlockPos> copiedPos,
            int launcherUnits
    ) {
        static final OritechData DEFAULT = new OritechData(OritechSelectorState.IDLE.getSerializedName(), Optional.empty(), Optional.empty(), 0);

        static final Codec<OritechData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.optionalFieldOf("state", OritechSelectorState.IDLE.getSerializedName()).forGetter(OritechData::state),
                BlockPos.CODEC.optionalFieldOf("bound_pos").forGetter(OritechData::boundPos),
                BlockPos.CODEC.optionalFieldOf("copied_pos").forGetter(OritechData::copiedPos),
                Codec.INT.optionalFieldOf("launcher_units", 0).forGetter(OritechData::launcherUnits)
        ).apply(instance, OritechData::new));
    }

    public static final Codec<OmniToolState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("active_mode", DEFAULT.activeMode).forGetter(OmniToolState::activeMode),
            Codec.STRING.optionalFieldOf("last_wrench_mode", DEFAULT.lastWrenchMode).forGetter(OmniToolState::lastWrenchMode),
            Codec.STRING.optionalFieldOf("harvest_mode", DEFAULT.harvestMode).forGetter(OmniToolState::harvestMode),
            Codec.STRING.optionalFieldOf("vein_mode", DEFAULT.veinMode).forGetter(OmniToolState::veinMode),
            Codec.INT.optionalFieldOf("pipette_step_mb", DEFAULT.pipetteStepMb).forGetter(OmniToolState::pipetteStepMb),
            Codec.BOOL.optionalFieldOf("pipette_fluid_to_gas", DEFAULT.pipetteFluidToGas).forGetter(OmniToolState::pipetteFluidToGas),
            Codec.BOOL.optionalFieldOf("qio_blacklist", DEFAULT.qioBlacklist).forGetter(OmniToolState::qioBlacklist),
            Codec.BOOL.optionalFieldOf("qio_destroy_unstackable", DEFAULT.qioDestroyUnstackable).forGetter(OmniToolState::qioDestroyUnstackable),
            ProjectionData.CODEC.optionalFieldOf("projection", ProjectionData.DEFAULT).forGetter(s ->
                    new ProjectionData(s.projectionLocked, s.projectionPos, s.projectionRotY, s.projectionRotX, s.projectionRotZ, s.projectionMirror)),
            OritechData.CODEC.optionalFieldOf("oritech", OritechData.DEFAULT).forGetter(s ->
                    new OritechData(s.oritechState, s.oritechBoundPos, s.oritechCopiedPos, s.particleLauncherUnits)),
            Codec.INT.optionalFieldOf("laser_units", 0).forGetter(OmniToolState::laserUnits)
    ).apply(instance, (activeMode, lastWrenchMode, harvestMode, veinMode,
                       pipetteStepMb, pipetteFluidToGas,
                       qioBlacklist, qioDestroyUnstackable,
                       proj, ori, laserUnits) -> new OmniToolState(
            activeMode, lastWrenchMode, harvestMode, veinMode,
            pipetteStepMb, pipetteFluidToGas,
            qioBlacklist, qioDestroyUnstackable,
            proj.locked, proj.pos, proj.rotY, proj.rotX, proj.rotZ, proj.mirror,
            ori.state, ori.boundPos, ori.copiedPos, ori.launcherUnits,
            laserUnits
    )));

    public static final StreamCodec<ByteBuf, OmniToolState> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public OmniToolState decode(ByteBuf buf) {
            String activeMode = ByteBufCodecs.STRING_UTF8.decode(buf);
            String lastWrenchMode = ByteBufCodecs.STRING_UTF8.decode(buf);
            String harvestMode = ByteBufCodecs.STRING_UTF8.decode(buf);
            String veinMode = ByteBufCodecs.STRING_UTF8.decode(buf);
            int pipetteStepMb = ByteBufCodecs.VAR_INT.decode(buf);
            boolean pipetteFluidToGas = ByteBufCodecs.BOOL.decode(buf);
            boolean qioBlacklist = ByteBufCodecs.BOOL.decode(buf);
            boolean qioDestroyUnstackable = ByteBufCodecs.BOOL.decode(buf);
            boolean projectionLocked = ByteBufCodecs.BOOL.decode(buf);
            Optional<BlockPos> projectionPos = ByteBufCodecs.optional(BlockPos.STREAM_CODEC).decode(buf);
            int projectionRotY = ByteBufCodecs.VAR_INT.decode(buf);
            int projectionRotX = ByteBufCodecs.VAR_INT.decode(buf);
            int projectionRotZ = ByteBufCodecs.VAR_INT.decode(buf);
            boolean projectionMirror = ByteBufCodecs.BOOL.decode(buf);
            String oritechState = ByteBufCodecs.STRING_UTF8.decode(buf);
            Optional<BlockPos> oritechBoundPos = ByteBufCodecs.optional(BlockPos.STREAM_CODEC).decode(buf);
            Optional<BlockPos> oritechCopiedPos = ByteBufCodecs.optional(BlockPos.STREAM_CODEC).decode(buf);
            int particleLauncherUnits = ByteBufCodecs.VAR_INT.decode(buf);
            int laserUnits = ByteBufCodecs.VAR_INT.decode(buf);
            return new OmniToolState(
                    activeMode, lastWrenchMode, harvestMode, veinMode,
                    pipetteStepMb, pipetteFluidToGas,
                    qioBlacklist, qioDestroyUnstackable,
                    projectionLocked, projectionPos,
                    projectionRotY, projectionRotX, projectionRotZ, projectionMirror,
                    oritechState, oritechBoundPos, oritechCopiedPos,
                    particleLauncherUnits, laserUnits
            );
        }

        @Override
        public void encode(ByteBuf buf, OmniToolState value) {
            ByteBufCodecs.STRING_UTF8.encode(buf, value.activeMode);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.lastWrenchMode);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.harvestMode);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.veinMode);
            ByteBufCodecs.VAR_INT.encode(buf, value.pipetteStepMb);
            ByteBufCodecs.BOOL.encode(buf, value.pipetteFluidToGas);
            ByteBufCodecs.BOOL.encode(buf, value.qioBlacklist);
            ByteBufCodecs.BOOL.encode(buf, value.qioDestroyUnstackable);
            ByteBufCodecs.BOOL.encode(buf, value.projectionLocked);
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC).encode(buf, value.projectionPos);
            ByteBufCodecs.VAR_INT.encode(buf, value.projectionRotY);
            ByteBufCodecs.VAR_INT.encode(buf, value.projectionRotX);
            ByteBufCodecs.VAR_INT.encode(buf, value.projectionRotZ);
            ByteBufCodecs.BOOL.encode(buf, value.projectionMirror);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.oritechState);
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC).encode(buf, value.oritechBoundPos);
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC).encode(buf, value.oritechCopiedPos);
            ByteBufCodecs.VAR_INT.encode(buf, value.particleLauncherUnits);
            ByteBufCodecs.VAR_INT.encode(buf, value.laserUnits);
        }
    };

    public InteractionMode getActiveMode() {
        return InteractionMode.byName(activeMode);
    }

    public InteractionMode getLastWrenchMode() {
        InteractionMode mode = InteractionMode.byName(lastWrenchMode);
        return mode.isWrenchMode() ? mode : InteractionMode.WRENCH_MEK_ITEMS;
    }

    public HarvestMode getHarvestMode() {
        return HarvestMode.byName(harvestMode);
    }

    public VeinMode getVeinMode() {
        return VeinMode.byName(veinMode);
    }

    public OritechSelectorState getOritechSelectorState() {
        return OritechSelectorState.byName(oritechState);
    }

    public OmniToolState withInteractionMode(InteractionMode mode) {
        String newLastWrench = mode.isWrenchMode() ? mode.getSerializedName() : lastWrenchMode;
        return new OmniToolState(
                mode.getSerializedName(), newLastWrench, harvestMode, veinMode,
                pipetteStepMb, pipetteFluidToGas,
                qioBlacklist, qioDestroyUnstackable,
                projectionLocked, projectionPos,
                projectionRotY, projectionRotX, projectionRotZ, projectionMirror,
                oritechState, oritechBoundPos, oritechCopiedPos,
                particleLauncherUnits, laserUnits
        );
    }

    public OmniToolState withHarvestMode(HarvestMode mode) {
        return new OmniToolState(
                activeMode, lastWrenchMode, mode.getSerializedName(), veinMode,
                pipetteStepMb, pipetteFluidToGas,
                qioBlacklist, qioDestroyUnstackable,
                projectionLocked, projectionPos,
                projectionRotY, projectionRotX, projectionRotZ, projectionMirror,
                oritechState, oritechBoundPos, oritechCopiedPos,
                particleLauncherUnits, laserUnits
        );
    }

    public OmniToolState withVeinMode(VeinMode mode) {
        return new OmniToolState(
                activeMode, lastWrenchMode, harvestMode, mode.getSerializedName(),
                pipetteStepMb, pipetteFluidToGas,
                qioBlacklist, qioDestroyUnstackable,
                projectionLocked, projectionPos,
                projectionRotY, projectionRotX, projectionRotZ, projectionMirror,
                oritechState, oritechBoundPos, oritechCopiedPos,
                particleLauncherUnits, laserUnits
        );
    }

    public OmniToolState withPipetteStepMb(int stepMb) {
        int clamped = Math.max(1, Math.min(64_000, stepMb));
        return new OmniToolState(
                activeMode, lastWrenchMode, harvestMode, veinMode,
                clamped, pipetteFluidToGas,
                qioBlacklist, qioDestroyUnstackable,
                projectionLocked, projectionPos,
                projectionRotY, projectionRotX, projectionRotZ, projectionMirror,
                oritechState, oritechBoundPos, oritechCopiedPos,
                particleLauncherUnits, laserUnits
        );
    }

    public OmniToolState withProjectionTransform(int rotY, int rotX, int rotZ, boolean mirror) {
        return new OmniToolState(
                activeMode, lastWrenchMode, harvestMode, veinMode,
                pipetteStepMb, pipetteFluidToGas,
                qioBlacklist, qioDestroyUnstackable,
                projectionLocked, projectionPos,
                Math.floorMod(rotY, 4), Math.floorMod(rotX, 4), Math.floorMod(rotZ, 4), mirror,
                oritechState, oritechBoundPos, oritechCopiedPos,
                particleLauncherUnits, laserUnits
        );
    }

    public OmniToolState withProjectionPos(boolean locked, Optional<BlockPos> pos) {
        return new OmniToolState(
                activeMode, lastWrenchMode, harvestMode, veinMode,
                pipetteStepMb, pipetteFluidToGas,
                qioBlacklist, qioDestroyUnstackable,
                locked, pos,
                projectionRotY, projectionRotX, projectionRotZ, projectionMirror,
                oritechState, oritechBoundPos, oritechCopiedPos,
                particleLauncherUnits, laserUnits
        );
    }

    public OmniToolState withOritechState(OritechSelectorState state, Optional<BlockPos> bound, Optional<BlockPos> copied) {
        return new OmniToolState(
                activeMode, lastWrenchMode, harvestMode, veinMode,
                pipetteStepMb, pipetteFluidToGas,
                qioBlacklist, qioDestroyUnstackable,
                projectionLocked, projectionPos,
                projectionRotY, projectionRotX, projectionRotZ, projectionMirror,
                state.getSerializedName(), bound, copied,
                particleLauncherUnits, laserUnits
        );
    }
}
