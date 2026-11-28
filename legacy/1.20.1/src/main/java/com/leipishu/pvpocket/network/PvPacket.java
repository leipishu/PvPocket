package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * A payload of the mod's own protocol.
 *
 * <p>1.20.1 has no {@code CustomPacketPayload}: a channel is named by a {@link ResourceLocation}
 * and the body is whatever the codec writes. The type therefore only promises a channel name, and
 * the field layout lives in the payload's {@link PvCodec}.
 */
public interface PvPacket {

    /** The channel this payload travels on. */
    ResourceLocation id();
}
