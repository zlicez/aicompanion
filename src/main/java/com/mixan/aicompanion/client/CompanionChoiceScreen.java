package com.mixan.aicompanion.client;

import com.mixan.aicompanion.net.CompanionChoicePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Shown on world load: choose to play with an AI companion or without. */
public class CompanionChoiceScreen extends Screen {

    public CompanionChoiceScreen() {
        super(Component.translatable("screen.aicompanion.choice.title"));
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int cy = this.height / 2;
        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.aicompanion.choice.with"), b -> this.chooseWith())
                .bounds(cx - 100, cy - 12, 200, 20)
                .build());
        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.aicompanion.choice.without"), b -> this.chooseWithout())
                .bounds(cx - 100, cy + 12, 200, 20)
                .build());
    }

    private void chooseWith() {
        // Transition to the name screen; the companion is spawned once the name is confirmed.
        this.minecraft.setScreen(new CompanionNamingScreen(""));
    }

    private void chooseWithout() {
        PacketDistributor.sendToServer(new CompanionChoicePayload(false));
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
