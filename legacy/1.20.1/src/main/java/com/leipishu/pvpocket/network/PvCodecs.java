package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every payload's codec, keyed by channel id.
 *
 * <p>A sender holds a payload and its id, never the codec, and the id says nothing about direction.
 * Both directions therefore share one table: the server asks it when sending to a client, and the
 * client asks it when sending to the server. Two direction-keyed tables would leave the client
 * unable to encode its own requests.
 *
 * <p>{@link PvPayloads} fills this as it registers channels, so it is populated on both sides
 * before any screen can send anything.
 */
public final class PvCodecs {

    private static final Map<ResourceLocation, PvCodec<?>> BY_ID = new ConcurrentHashMap<>();

    private PvCodecs() {
    }

    public static void register(ResourceLocation id, PvCodec<?> codec) {
        BY_ID.put(id, codec);
    }

    /** The codec for a channel, or null when nothing registered it. */
    public static PvCodec<?> codec(ResourceLocation id) {
        return BY_ID.get(id);
    }
}
