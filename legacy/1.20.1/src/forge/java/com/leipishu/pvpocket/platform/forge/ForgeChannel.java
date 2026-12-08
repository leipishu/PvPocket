package com.leipishu.pvpocket.platform.forge;

import com.leipishu.pvpocket.network.PvCodec;
import com.leipishu.pvpocket.network.PvPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The mod's single Forge channel, and the dispatch tables that go with it.
 *
 * <p>1.20.1 Forge registers one message class per channel index, so the channel carries the mod's
 * channel id plus the payload body rather than one class per payload. A body is a
 * {@link PvCodec} round trip into a byte array; the extra copy is the price of not writing 33
 * wrapper classes.
 *
 * <p>Both directions share this class because the receive tables have to be reachable from the
 * server platform and the client platform, and only one of them exists on a dedicated server.
 *
 * <p>The protocol version is the literal {@code "1"}. Both sides must agree or the handshake
 * fails; changing the wire format means changing it.
 */
public final class ForgeChannel {

    private static final String PROTOCOL = "1";
    private static final ResourceLocation NAME = new ResourceLocation("pvpocket", "main");
    private static final int INDEX_TO_SERVER = 0;
    private static final int INDEX_TO_CLIENT = 1;

    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            NAME, () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    private static final Map<ResourceLocation, PvCodec<?>> TO_SERVER = new LinkedHashMap<>();
    private static final Map<ResourceLocation, PvCodec<?>> TO_CLIENT = new LinkedHashMap<>();
    private static final Map<ResourceLocation, BiConsumer<ServerPlayer, Object>> SERVER_HANDLERS =
            new LinkedHashMap<>();
    private static final Map<ResourceLocation, Consumer<Object>> CLIENT_HANDLERS =
            new LinkedHashMap<>();

    private static boolean registered;

    private ForgeChannel() {
    }

    /** The channel, for sending. */
    public static SimpleChannel channel() {
        return CHANNEL;
    }

    /**
     * Registers the two message classes.
     *
     * <p>Called once, from the platform constructor. Registering twice would throw, and both
     * platforms are constructed on a client, so the guard is not optional.
     */
    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.messageBuilder(Message.class, INDEX_TO_SERVER, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Message::encode)
                .decoder(Message::decode)
                .consumerMainThread(ForgeChannel::handleToServer)
                .add();
        CHANNEL.messageBuilder(Message.class, INDEX_TO_CLIENT, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Message::encode)
                .decoder(Message::decode)
                .consumerMainThread(ForgeChannel::handleToClient)
                .add();
    }

    // ------------------------------------------------------------------ tables

    public static void registerToServer(ResourceLocation id, PvCodec<?> codec) {
        TO_SERVER.put(id, codec);
    }

    public static void registerToClient(ResourceLocation id, PvCodec<?> codec) {
        TO_CLIENT.put(id, codec);
    }

    public static void bindServerHandler(ResourceLocation id, BiConsumer<ServerPlayer, Object> handler) {
        SERVER_HANDLERS.put(id, handler);
    }

    public static void bindClientHandler(ResourceLocation id, Consumer<Object> handler) {
        CLIENT_HANDLERS.put(id, handler);
    }

    // ------------------------------------------------------------------ encode

    /** Packs a payload into the body the channel carries. */
    public static Message pack(PvPacket payload, PvCodec<?> codec) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        encode(codec, payload, buf);
        byte[] body = new byte[buf.readableBytes()];
        buf.readBytes(body);
        return new Message(payload.id(), body);
    }

    @SuppressWarnings("unchecked")
    private static void encode(PvCodec<?> codec, Object value, FriendlyByteBuf buf) {
        ((PvCodec<Object>) codec).encode(value, buf);
    }

    private static Object decode(PvCodec<?> codec, byte[] body) {
        return codec.decode(new FriendlyByteBuf(Unpooled.wrappedBuffer(body)));
    }

    // ------------------------------------------------------------------ receive

    private static void handleToServer(Message message, java.util.function.Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        PvCodec<?> codec = TO_SERVER.get(message.id);
        ServerPlayer sender = context.getSender();
        if (codec == null || sender == null) {
            context.setPacketHandled(true);
            return;
        }
        Object payload = decode(codec, message.body);
        // consumerMainThread already runs on the server thread, so the handler may touch the world.
        BiConsumer<ServerPlayer, Object> handler = SERVER_HANDLERS.get(message.id);
        if (handler != null) {
            handler.accept(sender, payload);
        }
        context.setPacketHandled(true);
    }

    private static void handleToClient(Message message, java.util.function.Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        PvCodec<?> codec = TO_CLIENT.get(message.id);
        if (codec != null) {
            Object payload = decode(codec, message.body);
            Consumer<Object> handler = CLIENT_HANDLERS.get(message.id);
            if (handler != null) {
                handler.accept(payload);
            }
        }
        context.setPacketHandled(true);
    }

    /** One channel message: which payload, and its encoded body. */
    public static final class Message {

        private final ResourceLocation id;
        private final byte[] body;

        Message(ResourceLocation id, byte[] body) {
            this.id = id;
            this.body = body;
        }

        private static void encode(Message message, FriendlyByteBuf buf) {
            buf.writeResourceLocation(message.id);
            buf.writeByteArray(message.body);
        }

        private static Message decode(FriendlyByteBuf buf) {
            return new Message(buf.readResourceLocation(), buf.readByteArray());
        }
    }
}
