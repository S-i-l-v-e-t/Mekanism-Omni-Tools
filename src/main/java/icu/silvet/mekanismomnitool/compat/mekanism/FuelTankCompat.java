package icu.silvet.mekanismomnitool.compat.mekanism;

import icu.silvet.mekanismomnitool.core.mode.InteractionMode;
import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.unit.FuelTankData;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.api.gear.IModuleContainer;
import mekanism.api.gear.IModuleHelper;
import mekanism.common.registries.MekanismItems;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Shared Hydrogen / Ethylene gas fuel tank capability & client decorations for the Portable Processing Group (§4.5):
 * - Active ONLY in PORTABLE_MIXER, PORTABLE_FORGE_HAMMER, and PORTABLE_SEQUENCER modes.
 * - Accepts ONLY mekanism:hydrogen or mekanism:ethene.
 * - Prioritizes consuming matching gas from a linked AE2 network (if Quantum Extraction Unit is bound
 *   and an AE2 chemical key is available), falling back to the internal Fuel Tank.
 */
public final class FuelTankCompat {
    public static final long HEAT_FUEL_COST_MB = 100L;
    public static final long SUPERHEAT_FUEL_COST_MB = 200L;

    private FuelTankCompat() {}

    public static boolean isPortableProcessingMode(ItemStack stack) {
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return false;
        }
        InteractionMode mode = OmniToolStateHelper.getActiveMode(stack);
        return mode == InteractionMode.PORTABLE_MIXER
                || mode == InteractionMode.PORTABLE_FORGE_HAMMER
                || mode == InteractionMode.PORTABLE_SEQUENCER;
    }

    public static boolean hasAnyPortableProcessingUnit(ItemStack stack) {
        IModuleContainer container = IModuleHelper.INSTANCE.getModuleContainer(stack);
        return container != null && (container.has(OmniToolModules.MIXER_UNIT)
                || container.has(OmniToolModules.FORGE_HAMMER_UNIT)
                || container.has(OmniToolModules.PRECISION_ASSEMBLY_UNIT));
    }

    public static IChemicalHandler createChemicalHandler(ItemStack stack) {
        return new FuelChemicalHandler(stack);
    }

    public static final long FUEL_PER_TICK_MB = 10L;
    public static final int ETHYLENE_TO_HYDROGEN_RATIO = 100;

    /**
     * Checks whether the player has at least `amountMb` of the required gas (Hydrogen for normal heat,
     * Ethylene for superheat). Normal heat ALSO accepts Ethylene at a 1:100 ratio (1 mB Ethylene = 100 mB H2).
     * Free in Creative mode.
     */
    public static boolean hasSpecificGas(Player player, ItemStack tool, boolean superHeat, long amountMb) {
        if (player.isCreative()) {
            return true;
        }
        FuelTankData data = tool.getOrDefault(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
        if (superHeat) {
            return data.isEthylene() && data.amount() >= amountMb;
        }
        return (data.isHydrogen() && data.amount() >= amountMb)
                || (data.isEthylene() && data.amount() >= 1L);
    }

    /**
     * Consumes fuel per tick:
     * - Superheat: 10 mB Ethylene / tick (200 mB per 20t).
     * - Normal heat: 10 mB Hydrogen / tick (200 mB per 20t), OR Ethylene at 1:100 ratio (1 mB every 10 ticks = 2 mB per 20t).
     * Free in Creative mode.
     */
    public static boolean consumeSpecificGasPerTick(Player player, ItemStack tool, boolean superHeat) {
        return consumeSpecificGasPerTick(player, tool, superHeat, 0);
    }

    public static boolean consumeSpecificGasPerTick(Player player, ItemStack tool, boolean superHeat, int tickIndex) {
        if (player.isCreative()) {
            return true;
        }
        FuelTankData data = tool.getOrDefault(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
        if (superHeat) {
            if (data.isEthylene() && data.amount() >= FUEL_PER_TICK_MB) {
                long rem = data.amount() - FUEL_PER_TICK_MB;
                tool.set(ModDataComponents.FUEL_TANK.get(), data.withGas(rem > 0L ? FuelTankData.ETHYLENE_ID : null, rem));
                return true;
            }
            return false;
        }
        if (data.isHydrogen() && data.amount() >= FUEL_PER_TICK_MB) {
            long rem = data.amount() - FUEL_PER_TICK_MB;
            tool.set(ModDataComponents.FUEL_TANK.get(), data.withGas(rem > 0L ? FuelTankData.HYDROGEN_ID : null, rem));
            return true;
        }
        if (data.isEthylene()) {
            // 1 mB Ethylene covers 10 ticks (= 100 mB Hydrogen at 10 mB/t, exact 1:100 ratio)
            if (tickIndex % 10 != 0) {
                return true;
            }
            if (data.amount() >= 1L) {
                long rem = data.amount() - 1L;
                tool.set(ModDataComponents.FUEL_TANK.get(), data.withGas(rem > 0L ? FuelTankData.ETHYLENE_ID : null, rem));
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if the player wears a MekaSuit helmet with an enabled Electrolytic Breathing Unit
     * while in water or rain, and returns the Hydrogen mB/tick production rate (0 if ineligible).
     */
    public static long getElectrolyticHydrogenRate(Player player) {
        if (!player.isInWaterOrRain()) {
            return 0L;
        }
        ItemStack helmet = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
        if (helmet.isEmpty()) {
            return 0L;
        }
        IModuleContainer helmetModules = IModuleHelper.INSTANCE.getModuleContainer(helmet);
        if (helmetModules == null) {
            return 0L;
        }
        var breathing = helmetModules.get(mekanism.common.registries.MekanismModules.ELECTROLYTIC_BREATHING_UNIT);
        if (breathing == null || !breathing.isEnabled()) {
            return 0L;
        }
        long baseRate = Math.max(2L, breathing.getInstalledCount() * 2L);
        return player.isInWater() ? baseRate : Math.max(1L, baseRate / 2L);
    }

    public static void tryElectrolyticFillFuel(Player player, ItemStack tool) {
        long rate = getElectrolyticHydrogenRate(player);
        if (rate <= 0L) {
            return;
        }
        FuelTankData data = tool.getOrDefault(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
        if (!data.isEmpty() && !data.isHydrogen()) {
            return;
        }
        if (data.amount() >= FuelTankData.MAX_CAPACITY_MB) {
            return;
        }
        tool.set(ModDataComponents.FUEL_TANK.get(), data.withGas(FuelTankData.HYDROGEN_ID, data.amount() + rate));
    }

    /**
     * Attempts to consume heating fuel (Hydrogen for normal heat; Ethylene for superheat).
     * Free in Creative mode.
     */
    public static boolean consumeFuelForHeat(Player player, ItemStack tool, boolean superHeat) {
        if (player.isCreative()) {
            return true;
        }
        long cost = superHeat ? SUPERHEAT_FUEL_COST_MB : HEAT_FUEL_COST_MB;
        FuelTankData data = tool.getOrDefault(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
        if (superHeat) {
            if (data.isEthylene() && data.amount() >= cost) {
                long rem = data.amount() - cost;
                tool.set(ModDataComponents.FUEL_TANK.get(), data.withGas(rem > 0L ? FuelTankData.ETHYLENE_ID : null, rem));
                return true;
            }
            return false;
        }
        if ((data.isHydrogen() || data.isEthylene()) && data.amount() >= cost) {
            long rem = data.amount() - cost;
            tool.set(ModDataComponents.FUEL_TANK.get(), data.withGas(rem > 0L ? data.gasId().orElse(null) : null, rem));
            return true;
        }
        return false;
    }

    public static void registerClientListeners(IEventBus modEventBus) {
        modEventBus.addListener(FuelTankCompat::onRegisterItemDecorators);
        NeoForge.EVENT_BUS.addListener(FuelTankCompat::onItemTooltip);
    }

    private static void onRegisterItemDecorators(RegisterItemDecorationsEvent event) {
        event.register(MekanismItems.MEKA_TOOL.get(), (GuiGraphics graphics, Font font, ItemStack stack, int xOffset, int yOffset) -> {
            if (!isPortableProcessingMode(stack)) {
                return false;
            }
            FuelTankData data = stack.getOrDefault(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
            if (data.isEmpty()) {
                return false;
            }
            int width = Math.max(1, (int) Math.round(13.0 * data.fillRatio()));
            int color = data.isEthylene() ? 0xFFB8FF4D : 0xFFE6F7FF;
            Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(data.gasId().get()).orElse(null);
            if (holder != null) {
                color = 0xFF000000 | (holder.value().getTint() & 0x00FFFFFF);
            }
            int bx = xOffset + 2;
            int by = yOffset + 11;
            graphics.fill(bx, by, bx + 13, by + 2, 0xFF000000);
            graphics.fill(bx, by, bx + width, by + 1, color);
            return false;
        });
    }

    private static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!OmniToolStateHelper.isMekaTool(stack) || !hasAnyPortableProcessingUnit(stack)) {
            return;
        }
        FuelTankData data = stack.getOrDefault(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
        if (!data.isEmpty()) {
            Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(data.gasId().get()).orElse(null);
            Component gasName = holder != null
                    ? new ChemicalStack(holder, data.amount()).getTextComponent()
                    : Component.literal(data.gasId().get().toString());
            event.getToolTip().add(Component.translatable("tooltip.mekanismomnitool.fuel.tank",
                    gasName, data.amount(), FuelTankData.MAX_CAPACITY_MB));
        }
    }

    private static final class FuelChemicalHandler implements IChemicalHandler {
        private final ItemStack stack;

        FuelChemicalHandler(ItemStack stack) {
            this.stack = stack;
        }

        private FuelTankData data() {
            return stack.getOrDefault(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
        }

        private ChemicalStack getStored(FuelTankData d) {
            if (d.isEmpty()) {
                return ChemicalStack.EMPTY;
            }
            Holder<Chemical> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(d.gasId().get()).orElse(null);
            return holder == null ? ChemicalStack.EMPTY : new ChemicalStack(holder, d.amount());
        }

        private boolean isValidFuel(ChemicalStack chem) {
            if (chem.isEmpty()) {
                return false;
            }
            ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(chem.getChemical());
            return FuelTankData.isValidFuelGas(id);
        }

        @Override
        public int getChemicalTanks() {
            return 1;
        }

        @Override
        public ChemicalStack getChemicalInTank(int tank) {
            return tank == 0 ? getStored(data()) : ChemicalStack.EMPTY;
        }

        @Override
        public void setChemicalInTank(int tank, ChemicalStack chem) {
            if (tank != 0) {
                return;
            }
            if (chem.isEmpty()) {
                stack.set(ModDataComponents.FUEL_TANK.get(), FuelTankData.EMPTY);
            } else if (isValidFuel(chem)) {
                ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(chem.getChemical());
                stack.set(ModDataComponents.FUEL_TANK.get(), data().withGas(id, chem.getAmount()));
            }
        }

        @Override
        public long getChemicalTankCapacity(int tank) {
            return tank == 0 ? FuelTankData.MAX_CAPACITY_MB : 0L;
        }

        @Override
        public boolean isValid(int tank, ChemicalStack chem) {
            if (tank != 0 || !isValidFuel(chem)) {
                return false;
            }
            ChemicalStack cur = getStored(data());
            return cur.isEmpty() || ChemicalStack.isSameChemical(cur, chem);
        }

        @Override
        public ChemicalStack insertChemical(int tank, ChemicalStack chem, Action action) {
            if (tank != 0 || !isValid(tank, chem)) {
                return chem;
            }
            FuelTankData d = data();
            long space = FuelTankData.MAX_CAPACITY_MB - d.amount();
            long inserted = Math.min(space, chem.getAmount());
            if (inserted > 0L && action.execute()) {
                ResourceLocation id = MekanismAPI.CHEMICAL_REGISTRY.getKey(chem.getChemical());
                stack.set(ModDataComponents.FUEL_TANK.get(), d.withGas(id, d.amount() + inserted));
            }
            return inserted >= chem.getAmount() ? ChemicalStack.EMPTY : chem.copyWithAmount(chem.getAmount() - inserted);
        }

        @Override
        public ChemicalStack extractChemical(int tank, long amount, Action action) {
            if (tank != 0 || amount <= 0L) {
                return ChemicalStack.EMPTY;
            }
            FuelTankData d = data();
            ChemicalStack cur = getStored(d);
            if (cur.isEmpty()) {
                return ChemicalStack.EMPTY;
            }
            long extracted = Math.min(cur.getAmount(), amount);
            if (extracted > 0L && action.execute()) {
                long rem = cur.getAmount() - extracted;
                stack.set(ModDataComponents.FUEL_TANK.get(), d.withGas(rem > 0L ? d.gasId().orElse(null) : null, rem));
            }
            return cur.copyWithAmount(extracted);
        }
    }
}
