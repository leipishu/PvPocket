package com.leipishu.pvpocket.mixin.client;

import com.leipishu.pvpocket.client.render.ArenaFog;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pulls the terrain fog in inside the arena dimension, so a plot's neighbours stay out of sight.
 *
 * <p>1.20.1 writes the pair into {@code RenderSystem} inside the static {@code setupFog}, so the
 * hook is its tail. Only the render-distance pair is touched, so water, lava and the sky keep the
 * fog vanilla gave them.
 *
 * <p>Nothing here is a wall. The arena is void, so what the player loses is empty distance.
 */
@Mixin(FogRenderer.class)
public abstract class ArenaFogMixin {

    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void pvpocket$arenaFog(Camera camera, FogRenderer.FogMode mode, float tickDelta,
                                          boolean thickFog, float fov, CallbackInfo ci) {
        // The sky pass runs first and terrain last, and the shader keeps the last pair written.
        if (mode == FogRenderer.FogMode.FOG_TERRAIN) {
            ArenaFog.limitShaderFog();
        }
    }
}
