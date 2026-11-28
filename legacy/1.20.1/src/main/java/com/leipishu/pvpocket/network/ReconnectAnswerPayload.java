package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the answer to {@link ReconnectOfferPayload}.
 *
 * <p>An intent, like every other client packet: the server re-derives the session from its own
 * record and drops an answer for a session that is not this player's. {@code sessionId} rides along
 * so a stale screen left open across a series cannot answer the next one.
 */
public record ReconnectAnswerPayload(String sessionId, boolean accept)
        implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "reconnect_answer");

    public static final PvCodec<ReconnectAnswerPayload> CODEC =
            PvCodec.of(
                    (value, buf) -> {
                        buf.writeUtf(value.sessionId());
                        buf.writeBoolean(value.accept());
                    },
                    buf -> new ReconnectAnswerPayload(
                            buf.readUtf(),
                            buf.readBoolean()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
