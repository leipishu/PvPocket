package com.leipishu.pvpocket.client.platform.fabric;

import com.leipishu.pvpocket.client.platform.PvClientPlatform;
import com.leipishu.pvpocket.network.PvCodec;
import com.leipishu.pvpocket.network.PvCodecs;
import com.leipishu.pvpocket.network.PvPacket;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Fabric implementation of {@link PvClientPlatform}: forwards client events to the shared wiring.
 *
 * <p>1.20.1 names a channel with a {@link ResourceLocation} and carries the body in a
 * {@code PacketByteBuf}, so the codec handed to {@link #onServerPacket} is kept for sending as
 * well as decoding.
 */
public final class FabricClientPlatform implements PvClientPlatform {

    @Override
    public String name() {
        return "fabric";
    }

    @Override
    public <T extends PvPacket> void onServerPacket(
            ResourceLocation id, PvCodec<T> codec, Consumer<T> handler) {
        // Fabric delivers on the netty thread, where client state is off limits; the render thread
        // reads the same fields. The hop lives here so handlers never call client.execute.
        ClientPlayNetworking.registerGlobalReceiver(id, (client, netHandler, buf, sender) -> {
            T payload = codec.decode(buf);
            client.execute(() -> handler.accept(payload));
        });
    }

    @Override
    public boolean canSend(ResourceLocation id) {
        return ClientPlayNetworking.canSend(id);
    }

    @Override
    public void send(PvPacket payload) {
        PvCodec<?> codec = PvCodecs.codec(payload.id());
        if (codec == null) {
            throw new IllegalStateException("no codec registered for " + payload.id());
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        encode(codec, payload, buf);
        ClientPlayNetworking.send(payload.id(), buf);
    }

    @SuppressWarnings("unchecked")
    private static void encode(PvCodec<?> codec, Object value, FriendlyByteBuf buf) {
        ((PvCodec<Object>) codec).encode(value, buf);
    }

    @Override
    public void onClientTick(Runnable action) {
        ClientTickEvents.END_CLIENT_TICK.register(client -> action.run());
    }

    @Override
    public void onDisconnect(Runnable action) {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> action.run());
    }

    @Override
    public void onScreenInit(ScreenInit listener) {
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) ->
                listener.init(client, screen));
    }

    @Override
    public void registerKeyMapping(KeyMapping mapping) {
        // Fabric requires the instance so vanilla can list the key on the controls screen; the
        // call hands back the same instance, so discarding the result loses nothing.
        KeyBindingHelper.registerKeyBinding(mapping);
    }

    @Override
    public void onHudRender(HudLayer layer) {
        HudRenderCallback.EVENT.register(layer::draw);
    }

    @Override
    public void onWorldRenderAfterTranslucent(WorldLayer layer) {
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> layer.render(frame(context)));
    }

    @Override
    public void onWorldRenderLast(WorldLayer layer) {
        WorldRenderEvents.LAST.register(context -> layer.render(frame(context)));
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public String modVersion() {
        return FabricLoader.getInstance().getModContainer("pvpocket")
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("?");
    }

    /**
     * Converts a Fabric render context into the platform-neutral {@link WorldFrame}.
     *
     * <p>All six fields come from the loader's render context or the client singletons.
     * Reading a field here requires the NeoForge side to supply it too, and
     * {@code RenderLevelStageEvent} has no {@code LightTexture}.
     */
    private static WorldFrame frame(WorldRenderContext context) {
        return new WorldFrame(
                context.world(),
                context.matrixStack(),
                context.consumers(),
                context.camera(),
                context.tickDelta(),
                context.lightmapTextureManager(),
                null);
    }
}
