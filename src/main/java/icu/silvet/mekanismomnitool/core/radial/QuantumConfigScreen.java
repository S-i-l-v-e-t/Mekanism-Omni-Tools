package icu.silvet.mekanismomnitool.core.radial;

import icu.silvet.mekanismomnitool.core.mode.OmniToolStateHelper;
import icu.silvet.mekanismomnitool.core.network.ModNetwork.QuantumActionPayload;
import icu.silvet.mekanismomnitool.core.unit.ModDataComponents;
import icu.silvet.mekanismomnitool.core.unit.QuantumExtractionData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Lightweight config GUI for Quantum Extraction Unit (§4.3):
 * - Displays the single bound storage link (QIO OR AE2 Quantum Entangled Singularity, mutually exclusive)
 * - Singularity marker controls (bind from offhand / clear)
 * - 9 ghost filter slots (add offhand item / click slot to remove / clear all)
 */
public class QuantumConfigScreen extends Screen {
    private static final ResourceLocation EMPTY_ID = ResourceLocation.fromNamespaceAndPath("minecraft", "air");

    public QuantumConfigScreen() {
        super(Component.translatable("screen.mekanismomnitool.quantum.title"));
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new QuantumConfigScreen());
    }

    private QuantumExtractionData getData() {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return QuantumExtractionData.EMPTY;
        }
        ItemStack stack = player.getMainHandItem();
        if (!OmniToolStateHelper.isMekaTool(stack)) {
            return QuantumExtractionData.EMPTY;
        }
        return stack.getOrDefault(ModDataComponents.QUANTUM_EXTRACTION.get(), QuantumExtractionData.EMPTY);
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int top = this.height / 2 - 58;

        addRenderableWidget(Button.builder(Component.translatable("screen.mekanismomnitool.quantum.bind_offhand"), b ->
                PacketDistributor.sendToServer(new QuantumActionPayload(QuantumActionPayload.ACTION_BIND_OFFHAND_SINGULARITY, EMPTY_ID, 0))
        ).bounds(cx - 110, top + 28, 104, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.mekanismomnitool.quantum.clear_binding"), b ->
                PacketDistributor.sendToServer(new QuantumActionPayload(QuantumActionPayload.ACTION_CLEAR_SINGULARITY, EMPTY_ID, 0))
        ).bounds(cx + 6, top + 28, 104, 18).build());

        addRenderableWidget(Button.builder(Component.translatable("screen.mekanismomnitool.quantum.add_filter"), b -> {
            var player = Minecraft.getInstance().player;
            if (player != null && !player.getOffhandItem().isEmpty()) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(player.getOffhandItem().getItem());
                PacketDistributor.sendToServer(new QuantumActionPayload(QuantumActionPayload.ACTION_TOGGLE_FILTER, id, 0));
            }
        }).bounds(cx - 110, top + 76, 104, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.mekanismomnitool.quantum.clear_filters"), b ->
                PacketDistributor.sendToServer(new QuantumActionPayload(QuantumActionPayload.ACTION_CLEAR_FILTERS, EMPTY_ID, 0))
        ).bounds(cx + 6, top + 76, 104, 18).build());

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(cx - 40, top + 102, 80, 18).build());
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        super.renderBackground(graphics, mouseX, mouseY, partialTicks);
        int cx = this.width / 2;
        int top = this.height / 2 - 58;
        graphics.fill(cx - 120, top - 8, cx + 120, top + 128, 0xCC10141A);
        graphics.renderOutline(cx - 120, top - 8, 240, 136, 0xFF39D7FF);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        super.render(graphics, mouseX, mouseY, partialTicks);
        int cx = this.width / 2;
        int top = this.height / 2 - 58;

        QuantumExtractionData data = getData();
        graphics.drawCenteredString(this.font, this.title, cx, top, 0xFF39D7FF);

        Component status;
        if (data.hasQioFrequency()) {
            status = Component.translatable("screen.mekanismomnitool.quantum.status_qio", data.qioFreqName().get(), data.qioSecurity());
        } else if (data.hasSingularity()) {
            status = Component.translatable("screen.mekanismomnitool.quantum.status_ae2", Long.toHexString(data.ae2SingularityId()));
        } else {
            status = Component.translatable("screen.mekanismomnitool.quantum.status_none");
        }
        graphics.drawCenteredString(this.font, status, cx, top + 13, 0xFFFFFF);

        int fx = cx - 90;
        int fy = top + 52;
        List<ResourceLocation> filters = data.filterItems();
        for (int i = 0; i < QuantumExtractionData.MAX_FILTER_SLOTS; i++) {
            int sx = fx + i * 20;
            graphics.fill(sx, fy, sx + 18, fy + 18, 0xFF222831);
            graphics.renderOutline(sx, fy, 18, 18, 0xFF555E6B);
            if (i < filters.size()) {
                Item item = BuiltInRegistries.ITEM.get(filters.get(i));
                if (item != Items.AIR) {
                    graphics.renderItem(item.getDefaultInstance(), sx + 1, fy + 1);
                }
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int cx = this.width / 2;
        int top = this.height / 2 - 58;
        int fx = cx - 90;
        int fy = top + 52;
        List<ResourceLocation> filters = getData().filterItems();
        for (int i = 0; i < filters.size(); i++) {
            int sx = fx + i * 20;
            if (mouseX >= sx && mouseX < sx + 18 && mouseY >= fy && mouseY < fy + 18) {
                PacketDistributor.sendToServer(new QuantumActionPayload(QuantumActionPayload.ACTION_TOGGLE_FILTER, filters.get(i), 0));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
