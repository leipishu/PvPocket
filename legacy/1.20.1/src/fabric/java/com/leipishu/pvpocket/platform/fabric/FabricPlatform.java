package com.leipishu.pvpocket.platform.fabric;

import com.leipishu.pvpocket.network.PvCodec;
import com.leipishu.pvpocket.network.PvPacket;
import com.leipishu.pvpocket.platform.PvPlatform;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import com.mojang.brigadier.CommandDispatcher;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Fabric implementation of {@link PvPlatform}, mapping Fabric API events onto the platform
 * interface.
 *
 * <p>Methods here translate events only. Business decisions belong to {@code PvBootstrap} so
 * that every loader answers the same way. Type narrowing is the one exception: Fabric hands
 * over a {@code LivingEntity} where the interface asks for a player, and
 * {@link #onAllowDamage} passes non-players through by contract.
 *
 * <p>1.20.1 has no payload registry: a channel is a {@link ResourceLocation} and the body is a
 * {@code PacketByteBuf}. Registration therefore buffers the codec here and the handler arrives
 * later, from {@code PvPayloads}.
 */
public final class FabricPlatform implements PvPlatform {

    private final Map<ResourceLocation, PvCodec<?>> toServerCodecs = new LinkedHashMap<>();
    private final Map<ResourceLocation, PvCodec<?>> toClientCodecs = new LinkedHashMap<>();
    private final Map<ResourceLocation, BiConsumer<ServerPlayer, Object>> serverHandlers =
            new LinkedHashMap<>();

    @Override
    public String name() {
        return "fabric";
    }

    // ------------------------------------------------------------------ networking

    @Override
    public <T extends PvPacket> void registerPlayToServer(ResourceLocation id, PvCodec<T> codec) {
        toServerCodecs.put(id, codec);
        // The receiver has to exist before the server accepts the channel, which is earlier than
        // the handler is bound, so the handler is looked up at receive time.
        ServerPlayNetworking.registerGlobalReceiver(id, (server, player, handler, buf, sender) -> {
            T payload = codec.decode(buf);
            // Fabric delivers on the netty thread, where touching the world is undefined. The hop
            // to the server thread lives here so handlers never call server.execute.
            server.execute(() -> {
                BiConsumer<ServerPlayer, Object> bound = serverHandlers.get(id);
                if (bound != null) {
                    bound.accept(player, payload);
                }
            });
        });
    }

    @Override
    public <T extends PvPacket> void registerPlayToClient(ResourceLocation id, PvCodec<T> codec) {
        // Server to client needs no receiver registration; the codec is only used to encode.
        toClientCodecs.put(id, codec);
    }

    @Override
    public <T extends PvPacket> void onServerReceive(
            ResourceLocation id, Class<T> payloadType, BiConsumer<ServerPlayer, T> handler) {
        serverHandlers.put(id, (player, payload) -> handler.accept(player, payloadType.cast(payload)));
    }

    @Override
    public boolean canSend(ServerPlayer player, ResourceLocation id) {
        return ServerPlayNetworking.canSend(player, id);
    }

    @Override
    public void send(ServerPlayer player, PvPacket payload) {
        PvCodec<?> codec = toClientCodecs.get(payload.id());
        if (codec == null) {
            throw new IllegalStateException("no codec registered for " + payload.id());
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        encode(codec, payload, buf);
        ServerPlayNetworking.send(player, payload.id(), buf);
    }

    @SuppressWarnings("unchecked")
    private static void encode(PvCodec<?> codec, Object value, FriendlyByteBuf buf) {
        ((PvCodec<Object>) codec).encode(value, buf);
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    public void onServerStarted(Consumer<MinecraftServer> action) {
        ServerLifecycleEvents.SERVER_STARTED.register(action::accept);
    }

    @Override
    public void onServerStopping(Consumer<MinecraftServer> action) {
        ServerLifecycleEvents.SERVER_STOPPING.register(action::accept);
    }

    @Override
    public void onServerTick(Consumer<MinecraftServer> action) {
        ServerTickEvents.END_SERVER_TICK.register(action::accept);
    }

    @Override
    public void onPlayerJoin(Consumer<ServerPlayer> action) {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> action.accept(handler.player));
    }

    @Override
    public void onPlayerQuit(Consumer<ServerPlayer> action) {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> action.accept(handler.player));
    }

    @Override
    public void onPlayerDeath(Consumer<ServerPlayer> action) {
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) {
                action.accept(player);
            }
        });
    }

    @Override
    public void onPlayerRespawn(Consumer<ServerPlayer> action) {
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                action.accept(newPlayer));
    }

    @Override
    public void onCommands(Consumer<CommandDispatcher<CommandSourceStack>> action) {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                action.accept(dispatcher));
    }

    // ------------------------------------------------------------------ veto points

    @Override
    public void onAllowDamage(DamageVeto veto) {
        // Fires for every LivingEntity; non-players pass through, as the interface requires.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !(entity instanceof ServerPlayer victim) || veto.allow(victim, source, amount));
    }

    @Override
    public void onAllowBlockBreak(BlockBreakVeto veto) {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) ->
                veto.allow(player, world, pos));
    }

    @Override
    public void onAllowChat(ChatVeto veto) {
        // Fabric supplies undecorated content and params; joining them is platform work.
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) ->
                veto.allow(sender, params.decorate(message.decoratedContent())));
    }

    @Override
    public void onUseItem(UseItemVeto veto) {
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResultHolder.pass(player.getItemInHand(hand));
            }
            ItemStack stack = serverPlayer.getItemInHand(hand);
            return veto.allow(serverPlayer, world, hand) == UseVerdict.ALLOW
                    ? InteractionResultHolder.pass(stack)
                    : InteractionResultHolder.fail(stack);
        });
    }
}
