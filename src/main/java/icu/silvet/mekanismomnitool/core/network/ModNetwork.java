package icu.silvet.mekanismomnitool.core.network;

import icu.silvet.mekanismomnitool.MekanismOmniTool;
import icu.silvet.mekanismomnitool.core.mode.HarvestMode;
import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolState;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.mode.OritechSelectorState;
import icu.silvet.mekanismomnitool.core.mode.VeinMode;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Optional;

public final class ModNetwork {
    private ModNetwork() {}

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToServer(
                SetOmniModePayload.TYPE,
                SetOmniModePayload.STREAM_CODEC,
                SetOmniModePayload::handle
        );
        registrar.playToServer(
                AdjustPipetteStepPayload.TYPE,
                AdjustPipetteStepPayload.STREAM_CODEC,
                AdjustPipetteStepPayload::handle
        );
        registrar.playToServer(
                AdjustProjectionPayload.TYPE,
                AdjustProjectionPayload.STREAM_CODEC,
                AdjustProjectionPayload::handle
        );
        registrar.playToServer(
                ResetOritechSelectorPayload.TYPE,
                ResetOritechSelectorPayload.STREAM_CODEC,
                ResetOritechSelectorPayload::handle
        );
        registrar.playToServer(
                ClearPipetteTankPayload.TYPE,
                ClearPipetteTankPayload.STREAM_CODEC,
                ClearPipetteTankPayload::handle
        );
        registrar.playToServer(
                QuantumActionPayload.TYPE,
                QuantumActionPayload.STREAM_CODEC,
                QuantumActionPayload::handle
        );
        registrar.playToClient(
                ParticleBeamPayload.TYPE,
                ParticleBeamPayload.STREAM_CODEC,
                ParticleBeamPayload::handle
        );
        registrar.playToServer(
                SetParticleSpeedTierPayload.TYPE,
                SetParticleSpeedTierPayload.STREAM_CODEC,
                SetParticleSpeedTierPayload::handle
        );
        registrar.playToServer(
                SetFuelHeatModePayload.TYPE,
                SetFuelHeatModePayload.STREAM_CODEC,
                SetFuelHeatModePayload::handle
        );
        registrar.playToServer(
                RequestSchematicSyncPayload.TYPE,
                RequestSchematicSyncPayload.STREAM_CODEC,
                RequestSchematicSyncPayload::handle
        );
        registrar.playToClient(
                SyncSchematicBlocksPayload.TYPE,
                SyncSchematicBlocksPayload.STREAM_CODEC,
                SyncSchematicBlocksPayload::handle
        );
        registrar.playToServer(
                SetQuantumEnabledPayload.TYPE,
                SetQuantumEnabledPayload.STREAM_CODEC,
                SetQuantumEnabledPayload::handle
        );
        registrar.playToServer(
                SetConfigCardModePayload.TYPE,
                SetConfigCardModePayload.STREAM_CODEC,
                SetConfigCardModePayload::handle
        );
        registrar.playToServer(
                SetPipettePriorityPayload.TYPE,
                SetPipettePriorityPayload.STREAM_CODEC,
                SetPipettePriorityPayload::handle
        );
    }

    public record SetOmniModePayload(byte kind, String value) implements CustomPacketPayload {
        public static final byte KIND_INTERACTION = 0;
        public static final byte KIND_RESTORE_WRENCH = 1;
        public static final byte KIND_HARVEST = 2;
        public static final byte KIND_VEIN = 3;

        public static final Type<SetOmniModePayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "set_omni_mode"));

        public static final StreamCodec<ByteBuf, SetOmniModePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BYTE, SetOmniModePayload::kind,
                ByteBufCodecs.STRING_UTF8, SetOmniModePayload::value,
                SetOmniModePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(SetOmniModePayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                switch (payload.kind) {
                    case KIND_INTERACTION -> OmniToolStateHelper.selectInteractionMode(stack, InteractionMode.byName(payload.value));
                    case KIND_RESTORE_WRENCH -> OmniToolStateHelper.restoreLastWrenchMode(stack);
                    case KIND_HARVEST -> OmniToolStateHelper.setHarvestMode(stack, HarvestMode.byName(payload.value));
                    case KIND_VEIN -> OmniToolStateHelper.setVeinMode(stack, VeinMode.byName(payload.value));
                    default -> {}
                }
            });
        }
    }

    public record AdjustPipetteStepPayload(boolean absolute, int amount) implements CustomPacketPayload {
        public static final Type<AdjustPipetteStepPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "adjust_pipette_step"));

        public static final StreamCodec<ByteBuf, AdjustPipetteStepPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, AdjustPipetteStepPayload::absolute,
                ByteBufCodecs.VAR_INT, AdjustPipetteStepPayload::amount,
                AdjustPipetteStepPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(AdjustPipetteStepPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                OmniToolState state = OmniToolStateHelper.getState(stack);
                int next = payload.absolute ? payload.amount : (state.pipetteStepMb() + payload.amount);
                OmniToolState updated = state.withPipetteStepMb(next);
                OmniToolStateHelper.setState(stack, updated);
                // Reset Tank Mode single-step quota whenever I/O step is changed
                var tank = stack.get(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PIPETTE_TANK.get());
                if (tank != null) {
                    stack.set(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PIPETTE_TANK.get(), tank.withResetBudget());
                }
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.pipette.io_set", updated.pipetteStepMb()),
                        true
                );
            });
        }
    }

    public record AdjustProjectionPayload(byte action, int delta) implements CustomPacketPayload {
        public static final byte ACTION_ROT_Y = 0;
        public static final byte ACTION_MIRROR = 1;
        public static final byte ACTION_ROT_XZ = 2;
        public static final byte ACTION_RESET_POS = 3;
        public static final byte ACTION_SLICE = 4;
        public static final byte ACTION_BIND = 5;
        public static final byte ACTION_MOVE = 6;

        public static final Type<AdjustProjectionPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "adjust_projection"));

        public static final StreamCodec<ByteBuf, AdjustProjectionPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BYTE, AdjustProjectionPayload::action,
                ByteBufCodecs.VAR_INT, AdjustProjectionPayload::delta,
                AdjustProjectionPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(AdjustProjectionPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                if (!icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.isVisionActive(player)) {
                    return;
                }
                var type = icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PROJECTION_ASSIST.get();
                var data = stack.getOrDefault(type, icu.silvet.mekanismomnitool.core.unit.ProjectionAssistData.EMPTY);
                switch (payload.action) {
                    case ACTION_ROT_Y -> stack.set(type, data.withRotationDelta(payload.delta));
                    case ACTION_MIRROR -> stack.set(type, data.withMirrorDelta(payload.delta == 0 ? 1 : payload.delta));
                    case ACTION_BIND -> icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.handleBind(player, stack);
                    case ACTION_RESET_POS -> icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.handleUnlockOrReset(player, stack);
                    case ACTION_SLICE -> icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.handleAdjustSlice(player, stack, payload.delta);
                    case ACTION_MOVE -> icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.handleMoveAxis(player, stack, payload.delta);
                    default -> {}
                }
            });
        }
    }

    public record ResetOritechSelectorPayload() implements CustomPacketPayload {
        public static final Type<ResetOritechSelectorPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "reset_oritech_selector"));

        public static final StreamCodec<ByteBuf, ResetOritechSelectorPayload> STREAM_CODEC =
                StreamCodec.unit(new ResetOritechSelectorPayload());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(ResetOritechSelectorPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                OmniToolState state = OmniToolStateHelper.getState(stack);
                OmniToolStateHelper.setState(stack,
                        state.withOritechState(OritechSelectorState.IDLE, Optional.empty(), Optional.empty()));
            });
        }
    }

    public record ClearPipetteTankPayload() implements CustomPacketPayload {
        public static final Type<ClearPipetteTankPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "clear_pipette_tank"));

        public static final StreamCodec<ByteBuf, ClearPipetteTankPayload> STREAM_CODEC =
                StreamCodec.unit(new ClearPipetteTankPayload());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(ClearPipetteTankPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
                    icu.silvet.mekanismomnitool.compat.mekanism.PipetteCompat.clearPipetteTankWithRadiationLeak(player, stack);
                }
            });
        }
    }

    public record QuantumActionPayload(byte action, ResourceLocation itemId, int amount) implements CustomPacketPayload {
        public static final byte ACTION_BIND_OFFHAND_SINGULARITY = 0;
        public static final byte ACTION_CLEAR_SINGULARITY = 1;
        public static final byte ACTION_TOGGLE_FILTER = 2;
        public static final byte ACTION_CLEAR_FILTERS = 3;
        public static final byte ACTION_PULL_UPGRADE = 4;

        public static final Type<QuantumActionPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "quantum_action"));

        public static final StreamCodec<ByteBuf, QuantumActionPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BYTE, QuantumActionPayload::action,
                ResourceLocation.STREAM_CODEC, QuantumActionPayload::itemId,
                ByteBufCodecs.VAR_INT, QuantumActionPayload::amount,
                QuantumActionPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(QuantumActionPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                var dataType = icu.silvet.mekanismomnitool.core.unit.ModDataComponents.QUANTUM_EXTRACTION.get();
                var data = stack.getOrDefault(dataType, icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData.EMPTY);
                switch (payload.action) {
                    case ACTION_BIND_OFFHAND_SINGULARITY -> {
                        if (net.neoforged.fml.ModList.get().isLoaded("ae2")) {
                            boolean ok = icu.silvet.mekanismomnitool.compat.ae2.AE2QuantumCompat.bindSingularityFromStack(
                                    player, stack, player.getOffhandItem());
                            if (!ok) {
                                player.displayClientMessage(
                                        net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.quantum.invalid_singularity"),
                                        true
                                );
                            }
                        }
                    }
                    case ACTION_CLEAR_SINGULARITY -> {
                        stack.set(dataType, data.withSingularityId(0L).withQioFrequency(null, null, "PUBLIC"));
                        player.displayClientMessage(
                                net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.quantum.cleared_binding"),
                                true
                        );
                    }
                    case ACTION_TOGGLE_FILTER -> {
                        stack.set(dataType, data.withToggledFilterItem(payload.itemId));
                    }
                    case ACTION_CLEAR_FILTERS -> {
                        stack.set(dataType, data.withClearedFilters());
                        player.displayClientMessage(
                                net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.quantum.cleared_filters"),
                                true
                        );
                    }
                    default -> {}
                }
            });
        }
    }

    public record ParticleBeamPayload(
            double x1, double y1, double z1,
            double x2, double y2, double z2
    ) implements CustomPacketPayload {
        public static final Type<ParticleBeamPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "particle_beam"));

        public static final StreamCodec<ByteBuf, ParticleBeamPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, ParticleBeamPayload::x1,
                ByteBufCodecs.DOUBLE, ParticleBeamPayload::y1,
                ByteBufCodecs.DOUBLE, ParticleBeamPayload::z1,
                ByteBufCodecs.DOUBLE, ParticleBeamPayload::x2,
                ByteBufCodecs.DOUBLE, ParticleBeamPayload::y2,
                ByteBufCodecs.DOUBLE, ParticleBeamPayload::z2,
                ParticleBeamPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(ParticleBeamPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> icu.silvet.mekanismomnitool.core.client.ParticleBeamRenderer.addBeam(
                    new net.minecraft.world.phys.Vec3(payload.x1, payload.y1, payload.z1),
                    new net.minecraft.world.phys.Vec3(payload.x2, payload.y2, payload.z2)
            ));
        }
    }

    public record SetParticleSpeedTierPayload(int tier) implements CustomPacketPayload {
        public static final Type<SetParticleSpeedTierPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "set_particle_speed_tier"));

        public static final StreamCodec<ByteBuf, SetParticleSpeedTierPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SetParticleSpeedTierPayload::tier,
                SetParticleSpeedTierPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(SetParticleSpeedTierPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                var type = icu.silvet.mekanismomnitool.core.unit.ModDataComponents.PARTICLE_LAUNCHER.get();
                var data = stack.getOrDefault(type, icu.silvet.mekanismomnitool.core.unit.ParticleLauncherData.EMPTY);
                int clamped = Math.max(1, Math.min(5, payload.tier));
                stack.set(type, data.withSelectedTier(clamped));
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.particle.speed_set", clamped * 3000L, clamped),
                        true
                );
            });
        }
    }

    public record SetFuelHeatModePayload(int heatMode) implements CustomPacketPayload {
        public static final Type<SetFuelHeatModePayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "set_fuel_heat_mode"));

        public static final StreamCodec<ByteBuf, SetFuelHeatModePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SetFuelHeatModePayload::heatMode,
                SetFuelHeatModePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(SetFuelHeatModePayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                var type = icu.silvet.mekanismomnitool.core.unit.ModDataComponents.FUEL_TANK.get();
                var data = stack.getOrDefault(type, icu.silvet.mekanismomnitool.core.unit.FuelTankData.EMPTY);
                int clamped = Math.max(0, Math.min(2, payload.heatMode));
                stack.set(type, data.withHeatMode(clamped));
                String key = switch (clamped) {
                    case 1 -> "radial.mekanismomnitool.heat_heated";
                    case 2 -> "radial.mekanismomnitool.heat_superheated";
                    default -> "radial.mekanismomnitool.heat_none";
                };
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.fuel.heat_set",
                                net.minecraft.network.chat.Component.translatable(key)),
                        true
                );
            });
        }
    }

    public record RequestSchematicSyncPayload(String owner, String file) implements CustomPacketPayload {
        public static final Type<RequestSchematicSyncPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "request_schematic_sync"));

        public static final StreamCodec<ByteBuf, RequestSchematicSyncPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, RequestSchematicSyncPayload::owner,
                ByteBufCodecs.STRING_UTF8, RequestSchematicSyncPayload::file,
                RequestSchematicSyncPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(RequestSchematicSyncPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                if (!icu.silvet.mekanismomnitool.core.unit.ProjectionAssistHelper.isVisionActive(player)) {
                    return;
                }
                if (!net.neoforged.fml.ModList.get().isLoaded("create")) {
                    return;
                }
                var raw = icu.silvet.mekanismomnitool.compat.create.CreateProjectionCompat.loadRawBlocks(
                        player.level(), payload.owner, payload.file);
                if (raw.isEmpty()) {
                    player.displayClientMessage(
                            net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.projection.sync_failed", payload.file),
                            true
                    );
                    return;
                }
                java.util.List<Integer> stateIds = new java.util.ArrayList<>();
                java.util.Map<net.minecraft.world.level.block.state.BlockState, Integer> paletteIndex = new java.util.HashMap<>();
                java.util.List<Long> packedPos = new java.util.ArrayList<>();
                java.util.List<Integer> packedStateIdx = new java.util.ArrayList<>();
                int maxBlocks = 16_384;
                for (var entry : raw.entrySet()) {
                    if (packedPos.size() >= maxBlocks) {
                        break;
                    }
                    int idx = paletteIndex.computeIfAbsent(entry.getValue(), st -> {
                        int next = stateIds.size();
                        stateIds.add(net.minecraft.world.level.block.Block.getId(st));
                        return next;
                    });
                    packedPos.add(entry.getKey().asLong());
                    packedStateIdx.add(idx);
                }
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                        player,
                        new SyncSchematicBlocksPayload(payload.owner, payload.file, stateIds, packedPos, packedStateIdx)
                );
            });
        }
    }

    public record SyncSchematicBlocksPayload(
            String owner,
            String file,
            java.util.List<Integer> paletteStateIds,
            java.util.List<Long> positions,
            java.util.List<Integer> stateIndices
    ) implements CustomPacketPayload {
        public static final Type<SyncSchematicBlocksPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "sync_schematic_blocks"));

        public static final StreamCodec<ByteBuf, SyncSchematicBlocksPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, SyncSchematicBlocksPayload::owner,
                ByteBufCodecs.STRING_UTF8, SyncSchematicBlocksPayload::file,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), SyncSchematicBlocksPayload::paletteStateIds,
                ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list()), SyncSchematicBlocksPayload::positions,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), SyncSchematicBlocksPayload::stateIndices,
                SyncSchematicBlocksPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(SyncSchematicBlocksPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> raw =
                        new java.util.LinkedHashMap<>(payload.positions.size());
                int n = Math.min(payload.positions.size(), payload.stateIndices.size());
                for (int i = 0; i < n; i++) {
                    int pIdx = payload.stateIndices.get(i);
                    if (pIdx < 0 || pIdx >= payload.paletteStateIds.size()) {
                        continue;
                    }
                    net.minecraft.world.level.block.state.BlockState st =
                            net.minecraft.world.level.block.Block.stateById(payload.paletteStateIds.get(pIdx));
                    if (st != null && !st.isAir()) {
                        raw.put(net.minecraft.core.BlockPos.of(payload.positions.get(i)), st);
                    }
                }
                icu.silvet.mekanismomnitool.core.client.ProjectionAssistRenderer.receiveSyncedRawBlocks(
                        payload.owner, payload.file, raw);
                context.player().displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.mekanismomnitool.projection.synced", payload.file, raw.size()),
                        true
                );
            });
        }
    }

    public record SetQuantumEnabledPayload(int mode) implements CustomPacketPayload {
        public static final Type<SetQuantumEnabledPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "set_quantum_enabled"));

        public static final StreamCodec<ByteBuf, SetQuantumEnabledPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SetQuantumEnabledPayload::mode,
                SetQuantumEnabledPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(SetQuantumEnabledPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                var type = icu.silvet.mekanismomnitool.core.unit.ModDataComponents.QUANTUM_EXTRACTION.get();
                var data = stack.getOrDefault(type, icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData.EMPTY);
                var next = data.withMode(payload.mode);
                stack.set(type, next);
                String key = switch (next.mode()) {
                    case icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData.MODE_INVENTORY -> "radial.mekanismomnitool.quantum_inventory";
                    case icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData.MODE_STORAGE_NETWORK -> "radial.mekanismomnitool.quantum_storage_network";
                    default -> "radial.mekanismomnitool.quantum_off";
                };
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable(key), true);
            });
        }
    }

    public record SetConfigCardModePayload(int mode) implements CustomPacketPayload {
        public static final Type<SetConfigCardModePayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "set_config_card_mode"));

        public static final StreamCodec<ByteBuf, SetConfigCardModePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SetConfigCardModePayload::mode,
                SetConfigCardModePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(SetConfigCardModePayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                int clamped = icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.clamp(payload.mode);
                stack.set(icu.silvet.mekanismomnitool.core.unit.ModDataComponents.CONFIG_CARD_MODE.get(), clamped);
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable(
                                icu.silvet.mekanismomnitool.core.mode.ConfigCardMode.langKeyFor(clamped)),
                        true
                );
            });
        }
    }

    public record SetPipettePriorityPayload(boolean preferGas) implements CustomPacketPayload {
        public static final Type<SetPipettePriorityPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MekanismOmniTool.MOD_ID, "set_pipette_priority"));

        public static final StreamCodec<ByteBuf, SetPipettePriorityPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, SetPipettePriorityPayload::preferGas,
                SetPipettePriorityPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(SetPipettePriorityPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                ItemStack stack = player.getMainHandItem();
                if (!OmniToolStateHelper.isMekaTool(stack)) {
                    return;
                }
                if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
                    icu.silvet.mekanismomnitool.compat.mekanism.RotaryConvertHelper
                            .applyPriorityAndConvert(player, stack, payload.preferGas);
                }
            });
        }
    }
}
