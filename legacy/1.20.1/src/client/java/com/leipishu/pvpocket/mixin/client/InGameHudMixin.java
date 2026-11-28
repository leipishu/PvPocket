package com.leipishu.pvpocket.mixin.client;

import com.leipishu.pvpocket.client.hud.CrosshairGuard;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person half of the 1.8 block feedback: four corner brackets around the crosshair.
 *
 * <p>Hooks the crosshair pass of {@code Gui} at TAIL, the last point before the HUD hands the
 * frame on.
 */
@Mixin(Gui.class)
public abstract class InGameHudMixin {

    @Inject(method = "renderCrosshair", at = @At("TAIL"))
    private void pvpocket$blockingGuard(GuiGraphics context, CallbackInfo ci) {
        CrosshairGuard.draw(context);
    }
}
