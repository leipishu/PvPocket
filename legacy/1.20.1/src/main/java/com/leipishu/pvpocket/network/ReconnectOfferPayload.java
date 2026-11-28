package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the match is still running and this player's place is still on the roster.
 *
 * <p>Opens a modal screen rather than a chat line. A returning player is already standing in the
 * arena as a spectator, so a line in chat reads as "you were put back in without being asked"; the
 * screen is the question.
 *
 * <p>{@code score} is the same {@code "1:0"} the scoreboard uses, so the screen does not have to
 * know how many sides there are.
 */
public record ReconnectOfferPayload(String sessionId, int round, int maxRounds, String score)
        implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "reconnect_offer");

    public static final PvCodec<ReconnectOfferPayload> CODEC =
            PvCodec.of(
                    (value, buf) -> {
                        buf.writeUtf(value.sessionId());
                        buf.writeVarInt(value.round());
                        buf.writeVarInt(value.maxRounds());
                        buf.writeUtf(value.score());
                    },
                    buf -> new ReconnectOfferPayload(
                            buf.readUtf(),
                            buf.readVarInt(),
                            buf.readVarInt(),
                            buf.readUtf()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
