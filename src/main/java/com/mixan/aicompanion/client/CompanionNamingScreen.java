package com.mixan.aicompanion.client;

import com.mixan.aicompanion.net.SetCompanionNamePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Screen shown on world load to name the AI companion. */
public class CompanionNamingScreen extends Screen {

    private final String initialName;
    private EditBox nameField;

    public CompanionNamingScreen(String initialName) {
        super(Component.translatable("screen.aicompanion.naming.title"));
        this.initialName = initialName == null ? "" : initialName;
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int cy = this.height / 2;
        this.nameField = new EditBox(this.font, cx - 100, cy - 10, 200, 20,
                Component.translatable("screen.aicompanion.naming.field"));
        this.nameField.setMaxLength(32);
        this.nameField.setValue(this.initialName);
        this.addRenderableWidget(this.nameField);
        this.setInitialFocus(this.nameField);

        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.aicompanion.naming.done"), b -> this.confirm())
                .bounds(cx - 100, cy + 20, 200, 20)
                .build());
    }

    private void confirm() {
        String name = this.nameField.getValue().trim();
        if (!name.isEmpty()) {
            PacketDistributor.sendToServer(new SetCompanionNamePayload(name));
        }
        this.onClose();
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 40, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
