package com.cory.mineplexqueue;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;

public final class MineplexScanVisibility {
    private static boolean hiddenScanActive;

    private MineplexScanVisibility() {
    }

    static void setHiddenScanActive(boolean active) {
        hiddenScanActive = active;
    }

    public static boolean shouldHide(Screen screen) {
        return hiddenScanActive && screen instanceof HandledScreen<?>;
    }
}
