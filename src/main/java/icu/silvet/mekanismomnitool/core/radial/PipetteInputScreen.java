package icu.silvet.mekanismomnitool.core.radial;

import icu.silvet.mekanismomnitool.core.network.ModNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Exact volume input dialog for the Pipette Unit.
 */
public class PipetteInputScreen extends Screen {
    private final int initialStepMb;
    private EditBox inputBox;

    public PipetteInputScreen(int initialStepMb) {
        super(Component.translatable("screen.mekanismomnitool.pipette.title"));
        this.initialStepMb = initialStepMb;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        int cx = this.width / 2;
        int cy = this.height / 2;

        inputBox = new EditBox(this.font, cx - 60, cy - 10, 120, 20,
                Component.literal("1 - 64000 mB"));
        inputBox.setMaxLength(5);
        inputBox.setValue(String.valueOf(Math.max(1, Math.min(64_000, initialStepMb))));
        inputBox.setFilter(s -> s.isEmpty() || s.chars().allMatch(Character::isDigit));
        addRenderableWidget(inputBox);
        setInitialFocus(inputBox);

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> confirm())
                .bounds(cx - 60, cy + 18, 56, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(cx + 4, cy + 18, 56, 20).build());
    }

    private void confirm() {
        String text = inputBox.getValue().trim();
        if (!text.isEmpty()) {
            try {
                int val = Math.max(1, Math.min(64_000, Integer.parseInt(text)));
                PacketDistributor.sendToServer(new ModNetwork.AdjustPipetteStepPayload(true, val));
            } catch (NumberFormatException ignored) {
            }
        }
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 28, 0xFFFFFF);
    }
}
