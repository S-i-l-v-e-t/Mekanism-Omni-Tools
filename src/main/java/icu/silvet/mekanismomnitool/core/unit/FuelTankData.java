package icu.silvet.mekanismomnitool.core.unit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * Independent fuel gas tank DataComponent for the Portable Processing Group (§4.5):
 * - Accepts ONLY Mekanism Hydrogen (mekanism:hydrogen) or Ethylene (mekanism:ethene).
 * - Stores shared heatMode: 0 = NONE (off), 1 = HEATED (Hydrogen), 2 = SUPERHEATED (Ethylene).
 */
public record FuelTankData(
        Optional<ResourceLocation> gasId,
        long amount,
        int heatMode
) {
    public static final int HEAT_NONE = 0;
    public static final int HEAT_HEATED = 1;
    public static final int HEAT_SUPERHEATED = 2;

    public static final long MAX_CAPACITY_MB = 16_000L;
    public static final ResourceLocation HYDROGEN_ID = ResourceLocation.fromNamespaceAndPath("mekanism", "hydrogen");
    public static final ResourceLocation ETHYLENE_ID = ResourceLocation.fromNamespaceAndPath("mekanism", "ethene");

    public static final FuelTankData EMPTY = new FuelTankData(Optional.empty(), 0L, HEAT_NONE);

    public static final Codec<FuelTankData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.optionalFieldOf("gas_id").forGetter(FuelTankData::gasId),
            Codec.LONG.optionalFieldOf("amount", 0L).forGetter(FuelTankData::amount),
            Codec.INT.optionalFieldOf("heat_mode", HEAT_NONE).forGetter(FuelTankData::heatMode)
    ).apply(instance, FuelTankData::new));

    public static final StreamCodec<ByteBuf, FuelTankData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), FuelTankData::gasId,
            ByteBufCodecs.VAR_LONG, FuelTankData::amount,
            ByteBufCodecs.VAR_INT, FuelTankData::heatMode,
            FuelTankData::new
    );

    public static boolean isValidFuelGas(ResourceLocation id) {
        return HYDROGEN_ID.equals(id) || ETHYLENE_ID.equals(id);
    }

    public boolean isEmpty() {
        return gasId.isEmpty() || amount <= 0L;
    }

    public boolean isEthylene() {
        return gasId.isPresent() && ETHYLENE_ID.equals(gasId.get()) && amount > 0L;
    }

    public boolean isHydrogen() {
        return gasId.isPresent() && HYDROGEN_ID.equals(gasId.get()) && amount > 0L;
    }

    public FuelTankData withGas(ResourceLocation id, long nextAmount) {
        if (id == null || nextAmount <= 0L || !isValidFuelGas(id)) {
            return new FuelTankData(Optional.empty(), 0L, heatMode);
        }
        return new FuelTankData(Optional.of(id), Math.min(MAX_CAPACITY_MB, nextAmount), heatMode);
    }

    public FuelTankData withHeatMode(int mode) {
        return new FuelTankData(gasId, amount, Math.max(HEAT_NONE, Math.min(HEAT_SUPERHEATED, mode)));
    }

    public double fillRatio() {
        return Math.min(1.0, (double) amount / MAX_CAPACITY_MB);
    }
}
