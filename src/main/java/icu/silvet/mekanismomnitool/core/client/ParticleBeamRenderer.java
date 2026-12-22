package icu.silvet.mekanismomnitool.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import icu.silvet.mekanismomnitool.MekanismOmniTool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Renders the authentic glowing blue particle-exit beam ray for the High-Energy Particle Launcher Unit (§4.4),
 * matching Oritech's ParticleAcceleratorRenderer core + outer glow geometry.
 */
@EventBusSubscriber(modid = MekanismOmniTool.MOD_ID, value = Dist.CLIENT)
public final class ParticleBeamRenderer {
    private static final long DURATION_MS = 650L;
    private static final List<BeamInstance> ACTIVE_BEAMS = new ArrayList<>();

    private record BeamInstance(Vec3 start, Vec3 end, long spawnTimeMs) {}

    private ParticleBeamRenderer() {}

    public static void addBeam(Vec3 start, Vec3 end) {
        synchronized (ACTIVE_BEAMS) {
            ACTIVE_BEAMS.add(new BeamInstance(start, end, System.currentTimeMillis()));
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        long now = System.currentTimeMillis();
        List<BeamInstance> snapshot;
        synchronized (ACTIVE_BEAMS) {
            if (ACTIVE_BEAMS.isEmpty()) {
                return;
            }
            Iterator<BeamInstance> it = ACTIVE_BEAMS.iterator();
            while (it.hasNext()) {
                if (now - it.next().spawnTimeMs > DURATION_MS) {
                    it.remove();
                }
            }
            if (ACTIVE_BEAMS.isEmpty()) {
                return;
            }
            snapshot = new ArrayList<>(ACTIVE_BEAMS);
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Vec3 cam = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RenderType.lightning());

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f mat = poseStack.last().pose();

        for (BeamInstance beam : snapshot) {
            float age = Math.min(1.0F, (float) (now - beam.spawnTimeMs) / DURATION_MS);
            float alpha = 1.0F - age;
            // Outer Oritech electric-blue glow
            drawBeamQuadPair(vc, mat, beam.start, beam.end, 0.08F * (0.5F + 0.5F * alpha), 0.16F, 0.66F, 1.0F, 0.55F * alpha);
            // Bright cyan-white inner core
            drawBeamQuadPair(vc, mat, beam.start, beam.end, 0.025F, 0.88F, 0.98F, 1.0F, 0.95F * alpha);
        }

        poseStack.popPose();
        buffers.endBatch(RenderType.lightning());
    }

    private static void drawBeamQuadPair(
            VertexConsumer vc, Matrix4f mat, Vec3 start, Vec3 end,
            float halfWidth, float r, float g, float b, float a
    ) {
        Vec3 dir = end.subtract(start);
        double len = dir.length();
        if (len < 1.0E-4) {
            return;
        }
        Vec3 nDir = dir.scale(1.0 / len);
        Vec3 upRef = Math.abs(nDir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = nDir.cross(upRef).normalize().scale(halfWidth);
        Vec3 up = nDir.cross(right).normalize().scale(halfWidth);

        addQuad(vc, mat, start, end, right, r, g, b, a);
        addQuad(vc, mat, start, end, up, r, g, b, a);
    }

    private static void addQuad(
            VertexConsumer vc, Matrix4f mat, Vec3 s, Vec3 e, Vec3 offset,
            float r, float g, float b, float a
    ) {
        vc.addVertex(mat, (float) (s.x - offset.x), (float) (s.y - offset.y), (float) (s.z - offset.z)).setColor(r, g, b, a);
        vc.addVertex(mat, (float) (s.x + offset.x), (float) (s.y + offset.y), (float) (s.z + offset.z)).setColor(r, g, b, a);
        vc.addVertex(mat, (float) (e.x + offset.x), (float) (e.y + offset.y), (float) (e.z + offset.z)).setColor(r, g, b, a);
        vc.addVertex(mat, (float) (e.x - offset.x), (float) (e.y - offset.y), (float) (e.z - offset.z)).setColor(r, g, b, a);
    }
}
