package com.mixan.aicompanion.client;

import net.minecraft.client.Minecraft;

/** Client-only helpers invoked from network handlers. */
public final class CompanionClientNetwork {

    public static void openChoiceScreen() {
        Minecraft.getInstance().setScreen(new CompanionChoiceScreen());
    }

    public static void openNamingScreen(String currentName) {
        Minecraft.getInstance().setScreen(new CompanionNamingScreen(currentName));
    }

    private CompanionClientNetwork() {
    }
}
