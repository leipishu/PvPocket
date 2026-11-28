package com.leipishu.pvpocket.mixin.client;

import com.leipishu.pvpocket.client.render.ItemBlockPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.ForgeHooksClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Forge side of the 1.8 first-person sword block: skips the display transform and builds the pose
 * instead.
 *
 * <p>Forge replaces the {@code ItemTransform.apply} call inside {@code ItemRenderer.render} with
 * {@code ForgeHooksClient.handleCameraTransforms}, so the injection point is that call rather than
 * the transform itself. The numbers are shared: {@link ItemBlockPose} holds the pose.
 *
 * <p>The redirect cannot see the stack being rendered, so {@code @Inject} at HEAD parks it in a
 * field. Rendering runs on the render thread and {@code ItemRenderer} is a client singleton, so one
 * field is enough; it is overwritten on every call.
 *
 * <p>Shares its name with the Fabric twin. Each build sees one of them, from the loader's own
 * srcDir, so {@code pvpocket.client.mixins.json} keeps a single entry.
 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {

    @Unique
    private ItemStack pvpocket$rendering = ItemStack.EMPTY;

    @Inject(method = "render(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;Z"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II"
                    + "Lnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("HEAD"))
    private void pvpocket$captureStack(ItemStack stack, ItemDisplayContext renderMode,
                                       boolean leftHanded, PoseStack poses,
                                       MultiBufferSource buffers, int light, int overlay,
                                       BakedModel model, CallbackInfo ci) {
        pvpocket$rendering = stack;
    }

    @Redirect(method = "render(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;Z"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II"
                    + "Lnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraftforge/client/ForgeHooksClient;handleCameraTransforms("
                            + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                            + "Lnet/minecraft/client/resources/model/BakedModel;"
                            + "Lnet/minecraft/world/item/ItemDisplayContext;Z)"
                            + "Lnet/minecraft/client/resources/model/BakedModel;"))
    private BakedModel pvpocket$legacyBlockPose(PoseStack poses, BakedModel model,
                                                ItemDisplayContext renderMode, boolean leftHanded) {
        if (leftHanded || !ItemBlockPose.wants(pvpocket$rendering, renderMode)) {
            return ForgeHooksClient.handleCameraTransforms(poses, model, renderMode, leftHanded);
        }
        ItemBlockPose.apply(poses);
        return model;
    }
}
