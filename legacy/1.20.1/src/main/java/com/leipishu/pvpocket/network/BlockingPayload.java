package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;
import com.leipishu.pvpocket.PvPocket;

/**
 * Client to server intent: the sender is holding or has released a sword block.
 *
 * <p>An intent, not a state change. The server re-validates that the sender is in a legacy round
 * and holding a sword before trusting it.
 */
public record BlockingPayload(boolean blocking) implements PvPacket {

    public static final ResourceLocation ID =
            PvPocket.id("blocking");

    public static final PvCodec<BlockingPayload> CODEC =
            PvCodec.of(
                    (value, buf) -> {
                        buf.writeBoolean(value.blocking());
                    },
                    buf -> new BlockingPayload(
                            buf.readBoolean()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
