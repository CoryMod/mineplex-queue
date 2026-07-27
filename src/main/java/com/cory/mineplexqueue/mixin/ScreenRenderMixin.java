package com.cory.mineplexqueue.mixin;

import com.cory.mineplexqueue.MineplexScanVisibility;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
abstract class ScreenRenderMixin {
    @Inject(method = "renderWithTooltip", at = @At("HEAD"), cancellable = true)
    private void mineplexqueue$hideScannerScreen(DrawContext context, int mouseX, int mouseY, float deltaTicks, CallbackInfo callbackInfo) {
        if (MineplexScanVisibility.shouldHide((Screen) (Object) this)) {
            callbackInfo.cancel();
        }
    }
}
