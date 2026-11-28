package com.leipishu.pvpocket.client.platform.forge;

import com.leipishu.pvpocket.client.platform.PvClientPlatform;
import com.leipishu.pvpocket.network.PvCodec;
import com.leipishu.pvpocket.network.PvCodecs;
import com.leipishu.pvpocket.network.PvPacket;
import com.leipishu.pvpocket.platform.forge.ForgeChannel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Forge implementation of {@link PvClientPlatform}.
 *
 * <p>Same shape as {@code FabricClientPlatform}. Key mapping registration timing and world render
 * stage names are the two largest differences; both carry the same meaning under a different API
 * shape, which this class absorbs.
 */
public final class ForgeClientPlatform implements PvClientPlatform {

    /**
     * Key mappings that arrive before {@link RegisterKeyMappingsEvent} fires.
     *
     * <p>The event fires once during mod initialization, while {@code HomeClient.register()} may
     * run before or after it. Buffering is safe either way.
     */
    private final List<KeyMapping> pendingKeys = new ArrayList<>();
    private boolean keysReady;

    private final List<Runnable> tickActions = new ArrayList<>();
    private final List<Runnable> disconnectActions = new ArrayList<>();
    private final List<ScreenInit> screenActions = new ArrayList<>();
    private final List<HudLayer> hudLayers = new ArrayList<>();
    private final List<WorldLayer> translucentLayers = new ArrayList<>();
    private final List<WorldLayer> lastLayers = new ArrayList<>();

    public ForgeClientPlatform(IEventBus modBus, IEventBus gameBus) {
        modBus.addListener(this::registerKeys);

        gameBus.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                tickActions.forEach(Runnable::run);
            }
        });
        gameBus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> disconnectActions.forEach(Runnable::run));
        gameBus.addListener((ScreenEvent.Init.Post event) -> screenActions.forEach(action -> action.init(
                        Minecraft.getInstance(), event.getScreen())));
        gameBus.addListener((RenderGuiEvent.Post event) -> hudLayers.forEach(layer -> layer.draw(
                        event.getGuiGraphics(), event.getPartialTick())));
        // The two stages are subscribed separately: after translucent blocks and after the level.
        // Fabric names them AFTER_TRANSLUCENT and LAST, at the same positions.
        gameBus.addListener((RenderLevelStageEvent event) -> {
            List<WorldLayer> layers;
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                layers = translucentLayers;
            } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                layers = lastLayers;
            } else {
                return;
            }
            WorldFrame frame = frame(event);
            for (WorldLayer layer : layers) {
                layer.render(frame);
            }
        });
    }

    @Override
    public String name() {
        return "forge";
    }

    // ------------------------------------------------------------------ networking

    @Override
    public <T extends PvPacket> void onServerPacket(
            ResourceLocation id, PvCodec<T> codec, Consumer<T> handler) {
        ForgeChannel.registerToClient(id, codec);
        ForgeChannel.bindClientHandler(id, payload -> handler.accept(cast(payload)));
    }

    @Override
    public boolean canSend(ResourceLocation id) {
        var listener = Minecraft.getInstance().getConnection();
        return listener != null && ForgeChannel.channel().isRemotePresent(listener.getConnection());
    }

    @Override
    public void send(PvPacket payload) {
        PvCodec<?> codec = PvCodecs.codec(payload.id());
        if (codec == null) {
            throw new IllegalStateException("no codec registered for " + payload.id());
        }
        ForgeChannel.channel().sendToServer(ForgeChannel.pack(payload, codec));
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    public void onClientTick(Runnable action) {
        tickActions.add(action);
    }

    @Override
    public void onDisconnect(Runnable action) {
        disconnectActions.add(action);
    }

    @Override
    public void onScreenInit(ScreenInit listener) {
        screenActions.add(listener);
    }

    // ------------------------------------------------------------------ input

    @Override
    public void registerKeyMapping(KeyMapping mapping) {
        if (keysReady) {
            // The event has already fired, so append to the vanilla key table directly.
            Minecraft.getInstance().options.keyMappings =
                    append(Minecraft.getInstance().options.keyMappings, mapping);
            return;
        }
        pendingKeys.add(mapping);
    }

    private void registerKeys(RegisterKeyMappingsEvent event) {
        keysReady = true;
        for (KeyMapping mapping : pendingKeys) {
            event.register(mapping);
        }
        pendingKeys.clear();
    }

    private static KeyMapping[] append(KeyMapping[] original, KeyMapping extra) {
        KeyMapping[] out = new KeyMapping[original.length + 1];
        System.arraycopy(original, 0, out, 0, original.length);
        out[original.length] = extra;
        return out;
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void onHudRender(HudLayer layer) {
        hudLayers.add(layer);
    }

    @Override
    public void onWorldRenderAfterTranslucent(WorldLayer layer) {
        translucentLayers.add(layer);
    }

    @Override
    public void onWorldRenderLast(WorldLayer layer) {
        lastLayers.add(layer);
    }

    // ------------------------------------------------------------------ environment

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public String modVersion() {
        return ModList.get().getModContainerById("pvpocket")
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("?");
    }

    /**
     * Converts a Forge render event into the platform-neutral {@link WorldFrame}.
     *
     * <p>1.20.1's event carries neither a buffer source nor a light texture, so both come from
     * {@link Minecraft}, where they are global singletons.
     */
    private static WorldFrame frame(RenderLevelStageEvent event) {
        Minecraft client = Minecraft.getInstance();
        PoseStack poses = event.getPoseStack();
        MultiBufferSource buffers = client.renderBuffers().bufferSource();
        LightTexture lightmap = client.gameRenderer.lightTexture();
        ClientLevel level = client.level;
        Camera camera = event.getCamera();
        float delta = event.getPartialTick();
        return new WorldFrame(level, poses, buffers, camera, delta, lightmap, null);
    }

    @SuppressWarnings("unchecked")
    private static <T> T cast(Object value) {
        return (T) value;
    }
}
