package icu.silvet.mekanismomnitool.core.unit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.Optional;

/**
 * Single-substance internal main tank DataComponent for the Pipette Unit.
 * Stores EITHER a Fluid (with full DataComponentPatch for Create potions, etc.) OR a Chemical (never both).
 * Tracks transferBudgetMb for Tank Mode single-step quota:
 *   - -1 means full quota (= current pipetteStepMb).
 *   - Deducted on each Tank Mode fill/drain/insert/extract.
 *   - Auto-resets to -1 when the tank becomes completely empty or completely full,
 *     or manually via Shift + Right Click in air / changing pipetteStepMb.
 */
public record PipetteTankData(
        Optional<ResourceLocation> fluidId,
        int fluidAmount,
        DataComponentPatch fluidComponents,
        Optional<ResourceLocation> chemicalId,
        long chemicalAmount,
        int transferBudgetMb
) {
    public static final int MAX_CAPACITY_MB = 64_000;

    public static final PipetteTankData EMPTY = new PipetteTankData(
            Optional.empty(), 0, DataComponentPatch.EMPTY,
            Optional.empty(), 0L,
            -1
    );

    public static final Codec<PipetteTankData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.optionalFieldOf("fluid_id").forGetter(PipetteTankData::fluidId),
            Codec.INT.optionalFieldOf("fluid_amount", 0).forGetter(PipetteTankData::fluidAmount),
            DataComponentPatch.CODEC.optionalFieldOf("fluid_components", DataComponentPatch.EMPTY).forGetter(PipetteTankData::fluidComponents),
            ResourceLocation.CODEC.optionalFieldOf("chemical_id").forGetter(PipetteTankData::chemicalId),
            Codec.LONG.optionalFieldOf("chemical_amount", 0L).forGetter(PipetteTankData::chemicalAmount),
            Codec.INT.optionalFieldOf("transfer_budget_mb", -1).forGetter(PipetteTankData::transferBudgetMb)
    ).apply(instance, PipetteTankData::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, PipetteTankData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), PipetteTankData::fluidId,
            ByteBufCodecs.VAR_INT, PipetteTankData::fluidAmount,
            DataComponentPatch.STREAM_CODEC, PipetteTankData::fluidComponents,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), PipetteTankData::chemicalId,
            ByteBufCodecs.VAR_LONG, PipetteTankData::chemicalAmount,
            ByteBufCodecs.VAR_INT, PipetteTankData::transferBudgetMb,
            PipetteTankData::new
    );

    public PipetteTankData {
        if (fluidComponents == null) {
            fluidComponents = DataComponentPatch.EMPTY;
        }
    }

    public boolean isFluidEmpty() {
        return fluidId.isEmpty() || fluidAmount <= 0;
    }

    public boolean isChemicalEmpty() {
        return chemicalId.isEmpty() || chemicalAmount <= 0L;
    }

    public boolean isEmpty() {
        return isFluidEmpty() && isChemicalEmpty();
    }

    public int effectiveBudget(int stepMb) {
        int clampedStep = Math.max(1, Math.min(MAX_CAPACITY_MB, stepMb));
        if (transferBudgetMb < 0) {
            return clampedStep;
        }
        return Math.min(transferBudgetMb, clampedStep);
    }

    public PipetteTankData withResetBudget() {
        return new PipetteTankData(fluidId, fluidAmount, fluidComponents, chemicalId, chemicalAmount, -1);
    }

    private static int nextBudget(int currentBudget, int stepMb, int transferred, long newAmount) {
        // Auto-reset quota when tank becomes completely empty or completely full
        if (newAmount <= 0L || newAmount >= MAX_CAPACITY_MB) {
            return -1;
        }
        int base = currentBudget < 0 ? Math.max(1, Math.min(MAX_CAPACITY_MB, stepMb)) : currentBudget;
        return Math.max(0, base - transferred);
    }

    public FluidStack toFluidStack() {
        if (isFluidEmpty()) {
            return FluidStack.EMPTY;
        }
        Fluid fluid = BuiltInRegistries.FLUID.get(fluidId.get());
        if (fluid == null) {
            return FluidStack.EMPTY;
        }
        return new FluidStack(fluid.builtInRegistryHolder(), fluidAmount, fluidComponents);
    }

    /** Sets fluid preserving full DataComponentPatch (Create potions, custom fluids, etc.). */
    public PipetteTankData withFluid(FluidStack stack, int amount) {
        if (stack == null || stack.isEmpty() || amount <= 0) {
            return EMPTY;
        }
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(stack.getFluid());
        DataComponentPatch patch = stack.getComponentsPatch();
        return new PipetteTankData(
                Optional.of(id),
                Math.min(MAX_CAPACITY_MB, amount),
                patch == null ? DataComponentPatch.EMPTY : patch,
                Optional.empty(), 0L, transferBudgetMb
        );
    }

    /** Sets fluid preserving existing DataComponentPatch when the fluid ID matches. */
    public PipetteTankData withFluid(ResourceLocation id, int amount) {
        if (id == null || amount <= 0) {
            return EMPTY;
        }
        DataComponentPatch patch = (fluidId.isPresent() && fluidId.get().equals(id))
                ? fluidComponents
                : DataComponentPatch.EMPTY;
        return new PipetteTankData(Optional.of(id), Math.min(MAX_CAPACITY_MB, amount), patch, Optional.empty(), 0L, transferBudgetMb);
    }

    public PipetteTankData withFluidAndBudget(FluidStack stack, int amount, int stepMb, int transferred) {
        if (stack == null || stack.isEmpty() || amount <= 0) {
            return EMPTY;
        }
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(stack.getFluid());
        DataComponentPatch patch = stack.getComponentsPatch();
        int clamped = Math.min(MAX_CAPACITY_MB, amount);
        return new PipetteTankData(
                Optional.of(id),
                clamped,
                patch == null ? DataComponentPatch.EMPTY : patch,
                Optional.empty(), 0L, nextBudget(transferBudgetMb, stepMb, transferred, clamped)
        );
    }

    public PipetteTankData withFluidAndBudget(ResourceLocation id, int amount, int stepMb, int transferred) {
        if (id == null || amount <= 0) {
            return EMPTY;
        }
        DataComponentPatch patch = (fluidId.isPresent() && fluidId.get().equals(id))
                ? fluidComponents
                : DataComponentPatch.EMPTY;
        int clamped = Math.min(MAX_CAPACITY_MB, amount);
        return new PipetteTankData(Optional.of(id), clamped, patch, Optional.empty(), 0L, nextBudget(transferBudgetMb, stepMb, transferred, clamped));
    }

    /** Setting a chemical clears any stored fluid (mutually exclusive). */
    public PipetteTankData withChemical(ResourceLocation id, long amount) {
        if (id == null || amount <= 0L) {
            return EMPTY;
        }
        return new PipetteTankData(Optional.empty(), 0, DataComponentPatch.EMPTY, Optional.of(id), Math.min(MAX_CAPACITY_MB, amount), transferBudgetMb);
    }

    public PipetteTankData withChemicalAndBudget(ResourceLocation id, long amount, int stepMb, int transferred) {
        if (id == null || amount <= 0L) {
            return EMPTY;
        }
        long clamped = Math.min(MAX_CAPACITY_MB, amount);
        return new PipetteTankData(Optional.empty(), 0, DataComponentPatch.EMPTY, Optional.of(id), clamped, nextBudget(transferBudgetMb, stepMb, transferred, clamped));
    }

    public double fillRatio() {
        if (!isFluidEmpty()) {
            return Math.min(1.0, (double) fluidAmount / MAX_CAPACITY_MB);
        }
        if (!isChemicalEmpty()) {
            return Math.min(1.0, (double) chemicalAmount / MAX_CAPACITY_MB);
        }
        return 0.0;
    }
}
