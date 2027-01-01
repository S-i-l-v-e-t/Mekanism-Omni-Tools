package icu.silvet.mekanismomnitool.compat.oritech;

import icu.silvet.mekanismomnitool.core.mode.OmniToolState;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.mode.OritechSelectorState;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.ParticleLauncherData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import rearth.oritech.block.blocks.accelerator.AcceleratorControllerBlock;
import rearth.oritech.block.blocks.accelerator.AcceleratorPassthroughBlock;
import rearth.oritech.block.blocks.processing.MachineCoreBlock;
import rearth.oritech.block.entity.accelerator.AcceleratorControllerBlockEntity;
import rearth.oritech.block.entity.accelerator.AcceleratorParticleLogic;
import rearth.oritech.block.entity.interaction.LaserArmBlockEntity;
import rearth.oritech.init.BlockContent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

/**
 * Soft-dependency Oritech compatibility handler.
 * Implements the 3-state Enderic Laser target selector from plan.md §4.1:
 *   IDLE -> Right-click Enderic Laser -> bind source & enter SELECT_TARGET
 *   IDLE -> Shift+Right-click Enderic Laser -> copy laser's target & enter COPY_PASTE
 *   SELECT_TARGET -> Right-click any block -> set target on bound laser & return IDLE
 *   COPY_PASTE -> Right-click another Enderic Laser -> paste copied target
 *   (Shift+Right-click any block while in SELECT_TARGET or COPY_PASTE exits mode in OmniToolEvents.)
 */
public final class OritechCompat {
    private OritechCompat() {}

    private static BlockPos resolveControllerPos(Level level, BlockPos clickedPos) {
        BlockState state = level.getBlockState(clickedPos);
        if (state.getBlock() instanceof MachineCoreBlock && state.getValue(MachineCoreBlock.USED)) {
            BlockEntity machine = MachineCoreBlock.getControllerEntity(level, clickedPos);
            if (machine instanceof LaserArmBlockEntity) {
                return MachineCoreBlock.getControllerPos(level, clickedPos);
            }
        }
        return clickedPos;
    }

    private static final net.minecraft.resources.ResourceLocation TARGET_DESIGNATOR_ID =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("oritech", "target_designator");

    /**
     * Pure 3-state Enderic Laser bind / copy / paste workflow (ORITECH_LASER sub-mode).
     */
    public static InteractionResult handleEndericLaserUseOn(PlayerInteractEvent.RightClickBlock event, OmniToolState state) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        ItemStack realHeld = event.getItemStack();
        BlockPos clickedPos = event.getPos();
        BlockPos resolvedPos = resolveControllerPos(level, clickedPos);
        BlockState resolvedState = level.getBlockState(resolvedPos);
        BlockEntity be = level.getBlockEntity(resolvedPos);

        OritechSelectorState selectorState = state.getOritechSelectorState();
        boolean isEndericLaser = resolvedState.is(BlockContent.LASER_ARM_BLOCK) && be instanceof LaserArmBlockEntity;

        if (selectorState == OritechSelectorState.SELECT_TARGET) {
            if (!level.isClientSide && state.oritechBoundPos().isPresent()) {
                BlockPos sourcePos = state.oritechBoundPos().get();
                BlockEntity sourceBe = level.getBlockEntity(sourcePos);
                if (sourceBe instanceof LaserArmBlockEntity) {
                    boolean ok = invokeSetTarget(sourceBe, clickedPos);
                    player.displayClientMessage(Component.translatable(
                            ok ? "message.oritech.target_designator.position_saved" : "message.oritech.target_designator.position_invalid"), true);
                }
                OmniToolStateHelper.setState(realHeld,
                        state.withOritechState(OritechSelectorState.IDLE, Optional.empty(), Optional.empty()));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (selectorState == OritechSelectorState.COPY_PASTE) {
            if (!isEndericLaser) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide && state.oritechCopiedPos().isPresent()) {
                boolean ok = invokeSetTarget(be, state.oritechCopiedPos().get());
                player.displayClientMessage(Component.translatable(
                        ok ? "message.oritech.target_designator.position_saved" : "message.oritech.target_designator.position_invalid"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (!isEndericLaser) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            if (player.isShiftKeyDown()) {
                BlockPos laserTarget = invokeGetTarget(be);
                if (laserTarget != null) {
                    OmniToolStateHelper.setState(realHeld,
                            state.withOritechState(OritechSelectorState.COPY_PASTE, Optional.empty(), Optional.of(laserTarget)));
                    player.displayClientMessage(Component.translatable("message.oritech.target_designator.position_stored"), true);
                }
            } else {
                OmniToolStateHelper.setState(realHeld,
                        state.withOritechState(OritechSelectorState.SELECT_TARGET, Optional.of(resolvedPos), Optional.empty()));
                player.displayClientMessage(Component.translatable("message.oritech.target_designator.position_stored"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * Pure delegation to Oritech's native target_designator item (ORITECH_DESIGNATOR sub-mode).
     * Syncs only oritech:* DataComponents so Meka-Tool state is never overwritten.
     */
    public static InteractionResult handleTargetDesignatorUseOn(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        ItemStack realHeld = event.getItemStack();
        net.minecraft.world.item.Item designatorItem = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(TARGET_DESIGNATOR_ID);
        if (designatorItem == net.minecraft.world.item.Items.AIR) {
            return InteractionResult.PASS;
        }
        var hand = event.getHand();
        ItemStack virtualDesignator = designatorItem.getDefaultInstance();
        copyOritechComponents(realHeld, virtualDesignator);
        InteractionResult result;
        player.setItemInHand(hand, virtualDesignator);
        try {
            result = virtualDesignator.useOn(new net.minecraft.world.item.context.UseOnContext(
                    level, player, hand, virtualDesignator, event.getHitVec()));
        } finally {
            player.setItemInHand(hand, realHeld);
        }
        if (!level.isClientSide && result.consumesAction()) {
            removeOritechComponents(realHeld);
            copyOritechComponents(virtualDesignator, realHeld);
        }
        return result;
    }

    /**
     * Returns the stored BlockPos from Oritech's target_designator DataComponent, if any.
     */
    @org.jetbrains.annotations.Nullable
    public static BlockPos getDesignatorTargetPos(ItemStack stack) {
        for (net.minecraft.core.component.TypedDataComponent<?> typed : stack.getComponents()) {
            net.minecraft.resources.ResourceLocation id =
                    net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(typed.type());
            if (id != null && "oritech".equals(id.getNamespace())) {
                Object val = typed.value();
                if (val instanceof BlockPos bp) {
                    return bp;
                }
                if (val instanceof net.minecraft.core.GlobalPos gp) {
                    return gp.pos();
                }
            }
        }
        return null;
    }

    private static void copyOritechComponents(ItemStack from, ItemStack to) {
        for (net.minecraft.core.component.TypedDataComponent<?> typed : from.getComponents()) {
            net.minecraft.core.component.DataComponentType<?> type = typed.type();
            net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
            if (id != null && "oritech".equals(id.getNamespace())) {
                applyTyped(to, typed);
            }
        }
    }

    private static void removeOritechComponents(ItemStack target) {
        for (var entry : target.getComponentsPatch().entrySet()) {
            net.minecraft.core.component.DataComponentType<?> type = entry.getKey();
            net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
            if (id != null && "oritech".equals(id.getNamespace())) {
                target.remove(type);
            }
        }
    }

    private static <T> void applyTyped(ItemStack target, net.minecraft.core.component.TypedDataComponent<T> typed) {
        target.set(typed.type(), typed.value());
    }

    public static InteractionResult handleParticleLaunchInAir(Level level, Player player, ItemStack tool) {
        int units = ModList.get().isLoaded("mekanism")
                ? icu.silvet.mekanismomnitool.compat.mekanism.ParticleAntimatterCompat.getInstalledUnits(tool)
                : 0;
        if (units <= 0) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        ParticleLauncherData data = tool.getOrDefault(ModDataComponents.PARTICLE_LAUNCHER.get(), ParticleLauncherData.EMPTY);
        int tier = data.effectiveTier(units);
        long cost = tier;
        long velocity = tier * 3000L;
        if (!player.isCreative() && data.antimatterAmount() < cost) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.particle.no_antimatter", cost), true);
            return InteractionResult.FAIL;
        }
        if (!data.hasParticle()) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.particle.no_item"), true);
            return InteractionResult.FAIL;
        }
        consumeAntimatterAndParticle(player, tool, data, cost, units);
        if (level instanceof ServerLevel serverLevel) {
            fireDirectParticleBeam(serverLevel, player, velocity);
        }
        playParticleSound(level, player.blockPosition());
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.particle.fired", velocity), true);
        return InteractionResult.CONSUME;
    }

    public static InteractionResult handleParticleLaunchUseOn(PlayerInteractEvent.RightClickBlock event, OmniToolState state) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        ItemStack tool = event.getItemStack();
        BlockPos pos = event.getPos();
        BlockState blockState = level.getBlockState(pos);

        int units = ModList.get().isLoaded("mekanism")
                ? icu.silvet.mekanismomnitool.compat.mekanism.ParticleAntimatterCompat.getInstalledUnits(tool)
                : 0;
        if (units <= 0) {
            return InteractionResult.PASS;
        }

        boolean isTrack = blockState.getBlock() instanceof AcceleratorControllerBlock
                || blockState.getBlock() instanceof AcceleratorPassthroughBlock;

        // Non-track blocks require Shift + Right Click to direct-fire
        if (!isTrack && !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        ParticleLauncherData data = tool.getOrDefault(ModDataComponents.PARTICLE_LAUNCHER.get(), ParticleLauncherData.EMPTY);
        int tier = data.effectiveTier(units);
        long cost = tier;
        long velocity = tier * 3000L;

        if (!player.isCreative() && data.antimatterAmount() < cost) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.particle.no_antimatter", cost), true);
            return InteractionResult.FAIL;
        }
        if (!data.hasParticle()) {
            player.displayClientMessage(Component.translatable("message.mekanismomnitool.particle.no_item"), true);
            return InteractionResult.FAIL;
        }

        ItemStack particleItem = data.toParticleStack().copyWithCount(1);

        if (isTrack) {
            if (level instanceof ServerLevel serverLevel) {
                AcceleratorControllerBlockEntity controller = findTrackController(level, pos);
                boolean isVirtual = false;
                if (controller == null) {
                    controller = new AcceleratorControllerBlockEntity(pos, BlockContent.ACCELERATOR_CONTROLLER.defaultBlockState());
                    ((BlockEntity) controller).setLevel(serverLevel);
                    isVirtual = true;
                }
                AcceleratorParticleLogic logic = new AcceleratorParticleLogic(
                        ((BlockEntity) controller).getBlockPos(), serverLevel, controller);
                Direction preferredDir = chooseTrackDirection(logic, pos, blockState, player.getDirection(), player.isShiftKeyDown(), velocity);
                if (injectParticleIntoController(serverLevel, player, pos, controller, logic, particleItem, velocity, preferredDir, isVirtual)) {
                    consumeAntimatterAndParticle(player, tool, data, cost, units);
                    level.playSound(null, pos, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.PLAYERS, 0.8F, 1.4F);
                    player.displayClientMessage(Component.translatable("message.mekanismomnitool.particle.injected",
                            particleItem.getHoverName(), velocity), true);
                    return InteractionResult.CONSUME;
                }
            }
            // NEVER fall through to direct escape beam when right-clicking a track block!
            return InteractionResult.FAIL;
        }

        // Direct high-energy launch in player's look direction
        consumeAntimatterAndParticle(player, tool, data, cost, units);
        if (level instanceof ServerLevel serverLevel) {
            fireDirectParticleBeam(serverLevel, player, velocity);
        }
        playParticleSound(level, player.blockPosition());
        player.displayClientMessage(Component.translatable("message.mekanismomnitool.particle.fired", velocity), true);
        return InteractionResult.CONSUME;
    }

    private static void consumeAntimatterAndParticle(Player player, ItemStack tool, ParticleLauncherData data, long cost, int units) {
        if (player.isCreative()) {
            return;
        }
        long nextAntimatter = Math.max(0L, data.antimatterAmount() - cost);
        int nextCount = Math.max(0, data.particleCount() - 1);
        tool.set(ModDataComponents.PARTICLE_LAUNCHER.get(),
                data.withAntimatter(nextAntimatter, units).withParticle(nextCount > 0 ? data.particleItemId().orElse(null) : null, nextCount));
    }

    private static final int[][] HORIZONTAL_8_DIRS = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    private static AcceleratorControllerBlockEntity findTrackController(Level level, BlockPos start) {
        if (level.getBlockEntity(start) instanceof AcceleratorControllerBlockEntity c) {
            return c;
        }
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(start);
        visited.add(start);
        int limit = 512;
        while (!queue.isEmpty() && visited.size() < limit) {
            BlockPos cur = queue.poll();
            // Check 8 horizontal directions (4 cardinal + 4 diagonal, matching Oritech's 45-degree ring bends)
            for (int[] d : HORIZONTAL_8_DIRS) {
                for (int dist = 1; dist <= 32; dist++) {
                    BlockPos next = cur.offset(d[0] * dist, 0, d[1] * dist);
                    BlockState st = level.getBlockState(next);
                    if (st.isAir()) {
                        continue;
                    }
                    if (level.getBlockEntity(next) instanceof AcceleratorControllerBlockEntity c) {
                        return c;
                    }
                    if (st.getBlock() instanceof AcceleratorPassthroughBlock) {
                        if (visited.add(next)) {
                            queue.add(next);
                        }
                        break;
                    }
                    break;
                }
            }
        }
        return null;
    }

    private static final List<VirtualParticleRunner> VIRTUAL_RUNNERS = new ArrayList<>();

    private record VirtualParticleRunner(
            ServerLevel level,
            AcceleratorControllerBlockEntity controller,
            AcceleratorParticleLogic logic,
            AcceleratorParticleLogic.ActiveParticle particle,
            UUID ownerId,
            int[] ticks
    ) {}

    public static void tickVirtualParticles(net.minecraft.server.MinecraftServer server) {
        if (VIRTUAL_RUNNERS.isEmpty()) {
            return;
        }
        Iterator<VirtualParticleRunner> it = VIRTUAL_RUNNERS.iterator();
        while (it.hasNext()) {
            VirtualParticleRunner runner = it.next();
            try {
                runner.ticks[0]++;
                if (runner.ticks[0] > 200) {
                    it.remove();
                    continue;
                }
                runner.logic.update(runner.particle);
                Player owner = server.getPlayerList().getPlayer(runner.ownerId);
                if (owner != null) {
                    transferControllerOutputs(runner.controller, owner);
                }
                Field particleField = AcceleratorControllerBlockEntity.class.getDeclaredField("particle");
                particleField.setAccessible(true);
                if (particleField.get(runner.controller) == null) {
                    it.remove();
                }
            } catch (Throwable t) {
                icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.error("[Oritech] Error ticking virtual accelerator particle", t);
                it.remove();
            }
        }
    }

    private static void transferControllerOutputs(AcceleratorControllerBlockEntity controller, Player player) {
        try {
            Field invField = AcceleratorControllerBlockEntity.class.getDeclaredField("inventory");
            invField.setAccessible(true);
            Object inv = invField.get(controller);
            if (inv instanceof net.minecraft.world.Container container) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    ItemStack out = container.getItem(i);
                    if (!out.isEmpty()) {
                        player.getInventory().placeItemBackInInventory(out.copy());
                        container.setItem(i, ItemStack.EMPTY);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean injectParticleIntoController(
            ServerLevel level,
            Player player,
            BlockPos injectPos,
            AcceleratorControllerBlockEntity controller,
            AcceleratorParticleLogic logic,
            ItemStack particleItem,
            long velocity,
            Direction preferredDir,
            boolean isVirtual
    ) {
        try {
            Field particleField = AcceleratorControllerBlockEntity.class.getDeclaredField("particle");
            particleField.setAccessible(true);
            Field activeItemField = AcceleratorControllerBlockEntity.class.getDeclaredField("activeItemParticle");
            activeItemField.setAccessible(true);

            // Check ONLY the live `particle` field (NOT getParticle(), which falls back to lastParticle!)
            var existing = (AcceleratorParticleLogic.ActiveParticle) particleField.get(controller);
            if (existing != null) {
                long impactSpeed = existing.velocity + velocity;
                Vec3 collisionPoint = Vec3.atCenterOf(injectPos);
                BlockPos controllerPos = ((BlockEntity) controller).getBlockPos();
                BlockState controllerState = ((BlockEntity) controller).getBlockState();
                var second = new AcceleratorControllerBlockEntity(controllerPos, controllerState);
                ((BlockEntity) second).setLevel(level);
                activeItemField.set(second, particleItem);
                particleField.set(second, new AcceleratorParticleLogic.ActiveParticle(collisionPoint, velocity, injectPos, injectPos));
                Method collideMethod = AcceleratorControllerBlockEntity.class.getMethod(
                        "onParticleCollided", long.class, Vec3.class, AcceleratorControllerBlockEntity.class);
                collideMethod.invoke(controller, impactSpeed, collisionPoint, second);
                transferControllerOutputs(second, player);
                return true;
            }

            // Find next gate along track in preferred direction using Oritech's AcceleratorParticleLogic.findNextGate
            BlockPos nextGate = logic.findNextGate(injectPos, preferredDir.getNormal(), velocity);
            if (nextGate == null) {
                nextGate = logic.findNextGate(injectPos, preferredDir.getOpposite().getNormal(), velocity);
            }
            if (nextGate == null) {
                nextGate = injectPos.relative(preferredDir);
            }
            // Ensure controller's AcceleratorParticleLogic is initialized
            Method initMethod = AcceleratorControllerBlockEntity.class.getDeclaredMethod("initParticleLogic");
            initMethod.setAccessible(true);
            initMethod.invoke(controller);

            Vec3 center = Vec3.atCenterOf(injectPos);
            AcceleratorParticleLogic.ActiveParticle active =
                    new AcceleratorParticleLogic.ActiveParticle(center, velocity, nextGate, injectPos);
            activeItemField.set(controller, particleItem);
            particleField.set(controller, active);

            // Register directly into Oritech's AcceleratorParticleLogic.activeParticles so it collides with OTHER controllers' particles too!
            Field activeMapField = AcceleratorParticleLogic.class.getDeclaredField("activeParticles");
            activeMapField.setAccessible(true);
            java.util.Map<BlockPos, BlockPos> activeMap = (java.util.Map<BlockPos, BlockPos>) activeMapField.get(null);
            BlockPos controllerPos = ((BlockEntity) controller).getBlockPos();
            activeMap.put(injectPos, controllerPos);
            activeMap.put(nextGate, controllerPos);

            if (isVirtual) {
                VIRTUAL_RUNNERS.add(new VirtualParticleRunner(level, controller, logic, active, player.getUUID(), new int[]{0}));
            } else {
                ((BlockEntity) controller).setChanged();
            }
            return true;
        } catch (Throwable t) {
            icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.error("[Oritech] Failed to inject particle into accelerator at {}", injectPos, t);
            return false;
        }
    }

    /**
     * Picks the injection direction strictly along the accelerator track:
     * - If the player is facing parallel to the track axis -> forward (Right Click) / backward (Shift + Right Click).
     * - Otherwise (perpendicular to track) -> right (Right Click) / left (Shift + Right Click).
     */
    private static Direction chooseTrackDirection(AcceleratorParticleLogic logic, BlockPos pos, BlockState state, Direction playerFacing, boolean sneak, long velocity) {
        Direction.Axis trackAxis = null;
        if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)) {
            trackAxis = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING).getAxis();
        }
        // Fallback: detect actual gate connectivity if property missing or ambiguous
        if (trackAxis == null) {
            boolean hasNS = logic.findNextGate(pos, Direction.NORTH.getNormal(), velocity) != null
                    || logic.findNextGate(pos, Direction.SOUTH.getNormal(), velocity) != null;
            boolean hasEW = logic.findNextGate(pos, Direction.EAST.getNormal(), velocity) != null
                    || logic.findNextGate(pos, Direction.WEST.getNormal(), velocity) != null;
            if (hasNS && !hasEW) {
                trackAxis = Direction.Axis.Z;
            } else if (hasEW && !hasNS) {
                trackAxis = Direction.Axis.X;
            }
        }
        if (trackAxis != null && playerFacing.getAxis() == trackAxis) {
            return sneak ? playerFacing.getOpposite() : playerFacing;
        }
        return sneak ? playerFacing.getCounterClockWise() : playerFacing.getClockWise();
    }

    private static void playParticleSound(Level level, BlockPos pos) {
        // Matches Oritech's ParticleAcceleratorBlockEntity.receiveEvent for particle exit
        level.playSound(null, pos, SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.BLOCKS, 3.0F, 1.0F);
    }

    /**
     * Full 3D high-energy particle beam (supports diagonal/vertical aiming):
     * - Full Oritech-scaled range: max(sqrt(velocity), 0.4) * 0.9 (~110 blocks at 15,000 m/s)
     * - Destroys blocks along path based on hardness (does not drain momentum on replaceable blocks)
     * - Deals magic damage + SONIC_BOOM on entity hits
     * - Calls Oritech's official AcceleratorControllerBlockEntity.createBlackHole(pos) on Portal hit
     * - Renders the glowing blue exit ray via ParticleBeamPayload
     */
    private static void fireDirectParticleBeam(ServerLevel level, Player player, long velocity) {
        Vec3 start = player.getEyePosition().add(player.getLookAngle().scale(0.6));
        Vec3 look = player.getLookAngle().normalize();
        // Snap near-horizontal shots (±5°) to pure horizontal so tiny mouse pitch doesn't dive into bedrock
        double horizSnap = Math.sin(Math.toRadians(5.0));
        if (Math.abs(look.y) <= horizSnap) {
            Vec3 flat = new Vec3(look.x, 0.0, look.z);
            if (flat.lengthSqr() > 1.0E-6) {
                look = flat.normalize();
            }
        }
        double distance = Math.max(Math.sqrt(velocity), 0.4) * 0.9;
        long remainingMomentum = velocity;
        long blackHoleThreshold = getBlackHoleRequiredSpeed();
        Set<BlockPos> checkedBlocks = new HashSet<>();
        Vec3 end = start.add(look.scale(distance));
        int broken = 0;
        String stopReason = "max_distance";

        for (double d = 0.5; d <= distance && remainingMomentum > 0L; d += 0.4) {
            Vec3 pt = start.add(look.scale(d));
            BlockPos blockPos = BlockPos.containing(pt);
            if (!checkedBlocks.add(blockPos)) {
                continue;
            }

            // Entity collision (magic damage + SONIC_BOOM)
            AABB box = new AABB(blockPos).inflate(0.3);
            for (LivingEntity mob : level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e != player && e.isAlive() && e.isAttackable() && !e.isSpectator())) {
                float maxDmg = mob.getHealth();
                float inflicted = Math.min(remainingMomentum, maxDmg);
                mob.hurt(level.damageSources().magic(), remainingMomentum);
                Vec3 hitCenter = mob.getBoundingBox().getCenter();
                level.sendParticles(ParticleTypes.SONIC_BOOM, hitCenter.x, hitCenter.y, hitCenter.z, 1, 0.3, 0.3, 0.3, 0.0);
                remainingMomentum -= (long) inflicted;
                if (remainingMomentum <= 0L) {
                    end = hitCenter;
                    stopReason = "entity:" + mob.getType();
                    break;
                }
            }
            if (remainingMomentum <= 0L) {
                break;
            }

            // Block collision
            BlockState hitState = level.getBlockState(blockPos);
            if (!hitState.isAir()) {
                if (hitState.getBlock() instanceof net.minecraft.world.level.block.Portal
                        && remainingMomentum >= blackHoleThreshold) {
                    try {
                        var dummy = new AcceleratorControllerBlockEntity(blockPos, BlockContent.ACCELERATOR_CONTROLLER.defaultBlockState());
                        ((BlockEntity) dummy).setLevel(level);
                        var blackHoleMethod = AcceleratorControllerBlockEntity.class.getDeclaredMethod("createBlackHole", BlockPos.class);
                        blackHoleMethod.setAccessible(true);
                        blackHoleMethod.invoke(dummy, blockPos);
                    } catch (Throwable t) {
                        icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.error("[Oritech] Failed to call createBlackHole at {}", blockPos, t);
                    }
                    end = Vec3.atCenterOf(blockPos);
                    stopReason = "portal";
                    break;
                }
                float hardness = hitState.getDestroySpeed(level, blockPos);
                if (hardness < 0) {
                    level.sendParticles(ParticleTypes.SONIC_BOOM, pt.x, pt.y, pt.z, 1, 0.2, 0.2, 0.2, 0.0);
                    end = pt;
                    stopReason = "unbreakable:" + hitState.getBlock();
                    break;
                }
                if (remainingMomentum >= hardness) {
                    level.levelEvent(2001, blockPos, net.minecraft.world.level.block.Block.getId(hitState));
                    level.playSound(null, blockPos, hitState.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.0F, 1.0F);
                    level.destroyBlock(blockPos, true);
                    broken++;
                    if (!hitState.canBeReplaced() && hardness > 0) {
                        remainingMomentum -= (long) Math.max(1.0F, hardness);
                    }
                } else {
                    end = pt;
                    stopReason = "hardness:" + hardness;
                    break;
                }
            }
        }

        icu.silvet.mekanismomnitool.MekanismOmniTool.LOGGER.debug(
                "[OritechBeam] vel={}, dist={}, rem={}, broken={}, stop={}, start={}, end={}",
                velocity, distance, remainingMomentum, broken, stopReason, start, end);

        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                player,
                new icu.silvet.mekanismomnitool.core.network.ModNetwork.ParticleBeamPayload(
                        start.x, start.y, start.z, end.x, end.y, end.z
                )
        );
    }

    private static long getBlackHoleRequiredSpeed() {
        try {
            Class<?> oritechCls = Class.forName("rearth.oritech.Oritech");
            Object cfg = oritechCls.getField("CONFIG").get(null);
            Object val = cfg.getClass().getMethod("blackHoleRequiredSpeed").invoke(cfg);
            if (val instanceof Number n) {
                return n.longValue();
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> cfgCls = Class.forName("rearth.oritech.config.OritechConfig");
            Object spec = cfgCls.getField("blackHoleRequiredSpeed").get(null);
            Object val = spec.getClass().getMethod("get").invoke(spec);
            if (val instanceof Number n) {
                return n.longValue();
            }
        } catch (Throwable ignored) {
        }
        return 15_000L;
    }

    private static boolean invokeSetTarget(BlockEntity be, BlockPos target) {
        try {
            var m = be.getClass().getMethod("setTargetFromDesignator", BlockPos.class);
            Object res = m.invoke(be, target);
            return res instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static BlockPos invokeGetTarget(BlockEntity be) {
        try {
            var m = be.getClass().getMethod("getCurrentTarget");
            Object res = m.invoke(be);
            return res instanceof BlockPos pos ? pos : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
