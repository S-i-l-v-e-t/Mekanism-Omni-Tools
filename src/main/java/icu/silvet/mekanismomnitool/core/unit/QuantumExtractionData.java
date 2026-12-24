package icu.silvet.mekanismomnitool.core.unit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Per-tool DataComponent storing Quantum Extraction Unit state (§4.3):
 * - Bound Mekanism QIO frequency (name, owner UUID, security mode)
 * - Ghost filter list (up to 9 item ResourceLocations; blacklist/whitelist controlled by module config)
 * - Bound AE2 Quantum Entangled Singularity ID (0L = unbound)
 * - enabled: toggled via LAlt + Mekanism radial wheel (default: true)
 */
public record QuantumExtractionData(
        Optional<String> qioFreqName,
        Optional<UUID> qioOwnerUuid,
        String qioSecurity,
        List<ResourceLocation> filterItems,
        long ae2SingularityId,
        boolean enabled
) {
    public static final int MAX_FILTER_SLOTS = 9;

    public static final QuantumExtractionData EMPTY = new QuantumExtractionData(
            Optional.empty(),
            Optional.empty(),
            "PUBLIC",
            List.of(),
            0L,
            true
    );

    public static final Codec<QuantumExtractionData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("qio_freq_name").forGetter(QuantumExtractionData::qioFreqName),
            UUIDUtil.CODEC.optionalFieldOf("qio_owner_uuid").forGetter(QuantumExtractionData::qioOwnerUuid),
            Codec.STRING.optionalFieldOf("qio_security", "PUBLIC").forGetter(QuantumExtractionData::qioSecurity),
            ResourceLocation.CODEC.listOf().optionalFieldOf("filter_items", List.of()).forGetter(QuantumExtractionData::filterItems),
            Codec.LONG.optionalFieldOf("ae2_singularity_id", 0L).forGetter(QuantumExtractionData::ae2SingularityId),
            Codec.BOOL.optionalFieldOf("enabled", true).forGetter(QuantumExtractionData::enabled)
    ).apply(instance, QuantumExtractionData::new));

    public static final StreamCodec<ByteBuf, QuantumExtractionData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), QuantumExtractionData::qioFreqName,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), QuantumExtractionData::qioOwnerUuid,
            ByteBufCodecs.STRING_UTF8, QuantumExtractionData::qioSecurity,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FILTER_SLOTS)), QuantumExtractionData::filterItems,
            ByteBufCodecs.VAR_LONG, QuantumExtractionData::ae2SingularityId,
            ByteBufCodecs.BOOL, QuantumExtractionData::enabled,
            QuantumExtractionData::new
    );

    public boolean hasQioFrequency() {
        return qioFreqName.isPresent() && !qioFreqName.get().isBlank();
    }

    public boolean hasSingularity() {
        return ae2SingularityId != 0L;
    }

    public QuantumExtractionData withEnabled(boolean nextEnabled) {
        return new QuantumExtractionData(qioFreqName, qioOwnerUuid, qioSecurity, filterItems, ae2SingularityId, nextEnabled);
    }

    /** Binding a QIO frequency clears any bound AE2 singularity (mutually exclusive). */
    public QuantumExtractionData withQioFrequency(String name, UUID owner, String security) {
        return new QuantumExtractionData(
                Optional.ofNullable(name),
                Optional.ofNullable(owner),
                security == null ? "PUBLIC" : security,
                filterItems,
                0L,
                enabled
        );
    }

    /** Binding an AE2 singularity clears any bound QIO frequency (mutually exclusive). */
    public QuantumExtractionData withSingularityId(long id) {
        if (id != 0L) {
            return new QuantumExtractionData(Optional.empty(), Optional.empty(), "PUBLIC", filterItems, id, enabled);
        }
        return new QuantumExtractionData(qioFreqName, qioOwnerUuid, qioSecurity, filterItems, 0L, enabled);
    }

    public QuantumExtractionData withToggledFilterItem(ResourceLocation itemId) {
        if (itemId == null) {
            return this;
        }
        List<ResourceLocation> next = new ArrayList<>(filterItems);
        if (next.contains(itemId)) {
            next.remove(itemId);
        } else if (next.size() < MAX_FILTER_SLOTS) {
            next.add(itemId);
        }
        return new QuantumExtractionData(qioFreqName, qioOwnerUuid, qioSecurity, List.copyOf(next), ae2SingularityId, enabled);
    }

    public QuantumExtractionData withClearedFilters() {
        return new QuantumExtractionData(qioFreqName, qioOwnerUuid, qioSecurity, List.of(), ae2SingularityId, enabled);
    }

    /**
     * Checks whether the given item ID passes the filter list.
     * - When whitelist == false (blacklist): allowed iff NOT in filterItems.
     * - When whitelist == true (whitelist): allowed iff IN filterItems.
     */
    public boolean passesFilter(ResourceLocation itemId, boolean whitelist) {
        boolean match = filterItems.contains(itemId);
        return whitelist ? match : !match;
    }
}
