package icu.silvet.mekanismomnitool.core.unit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Optional;

/**
 * Independent DataComponent for the High-Energy Particle Launcher Unit (§4.4, Oritech only):
 * - Separate Antimatter chemical tank (capacity 100-500 mB = units * 100 mB, max 100 shots)
 * - Bundle-style stored particle item (single type, up to 64 count)
 * - Selected speed tier (0 = auto max installed, 1..5 = chosen speed tier: tier * 3000 m/s)
 */
public record ParticleLauncherData(
        long antimatterAmount,
        Optional<ResourceLocation> particleItemId,
        int particleCount,
        int selectedTier
) {
    public static final long ANTIMATTER_PER_UNIT_MB = 100L;
    public static final int MAX_PARTICLE_COUNT = 64;
    public static final ResourceLocation ANTIMATTER_ID = ResourceLocation.fromNamespaceAndPath("mekanism", "antimatter");

    public static long maxCapacityMb(int units) {
        return Math.max(1, Math.min(5, units)) * ANTIMATTER_PER_UNIT_MB;
    }

    public static final ParticleLauncherData EMPTY = new ParticleLauncherData(0L, Optional.empty(), 0, 0);

    public static final Codec<ParticleLauncherData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.optionalFieldOf("antimatter_amount", 0L).forGetter(ParticleLauncherData::antimatterAmount),
            ResourceLocation.CODEC.optionalFieldOf("particle_item_id").forGetter(ParticleLauncherData::particleItemId),
            Codec.INT.optionalFieldOf("particle_count", 0).forGetter(ParticleLauncherData::particleCount),
            Codec.INT.optionalFieldOf("selected_tier", 0).forGetter(ParticleLauncherData::selectedTier)
    ).apply(instance, ParticleLauncherData::new));

    public static final StreamCodec<ByteBuf, ParticleLauncherData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, ParticleLauncherData::antimatterAmount,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), ParticleLauncherData::particleItemId,
            ByteBufCodecs.VAR_INT, ParticleLauncherData::particleCount,
            ByteBufCodecs.VAR_INT, ParticleLauncherData::selectedTier,
            ParticleLauncherData::new
    );

    public int effectiveTier(int installedUnits) {
        int max = Math.max(1, Math.min(5, installedUnits));
        if (selectedTier <= 0) {
            return max;
        }
        return Math.max(1, Math.min(max, selectedTier));
    }

    public boolean hasParticle() {
        return particleItemId.isPresent() && particleCount > 0;
    }

    public ItemStack toParticleStack() {
        if (!hasParticle()) {
            return ItemStack.EMPTY;
        }
        Item item = BuiltInRegistries.ITEM.get(particleItemId.get());
        if (item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(item, Math.min(particleCount, MAX_PARTICLE_COUNT));
    }

    public ParticleLauncherData withAntimatter(long amount, int units) {
        return new ParticleLauncherData(Math.max(0L, Math.min(maxCapacityMb(units), amount)), particleItemId, particleCount, selectedTier);
    }

    public ParticleLauncherData withParticle(ResourceLocation id, int count) {
        if (id == null || count <= 0) {
            return new ParticleLauncherData(antimatterAmount, Optional.empty(), 0, selectedTier);
        }
        return new ParticleLauncherData(antimatterAmount, Optional.of(id), Math.min(MAX_PARTICLE_COUNT, count), selectedTier);
    }

    public ParticleLauncherData withSelectedTier(int tier) {
        return new ParticleLauncherData(antimatterAmount, particleItemId, particleCount, Math.max(0, Math.min(5, tier)));
    }

    public double fillRatio(int units) {
        return Math.min(1.0, (double) antimatterAmount / maxCapacityMb(units));
    }
}
