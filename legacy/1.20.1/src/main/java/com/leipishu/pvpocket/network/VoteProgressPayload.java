package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the ballot's progress, pushed after every vote.
 *
 * <p>Only participation travels, never per-option tallies: showing the running counts turns the
 * vote into a bandwagon, and the tally is published in the result line anyway.
 *
 * <p>{@code myVotes} is included so a client that missed a packet can resynchronise its own
 * selections rather than showing them as blank.
 */
public record VoteProgressPayload(String sessionId, String myVotes, int votedPlayers, int totalPlayers)
        implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "vote_progress");

    public static final PvCodec<VoteProgressPayload> CODEC =
            PvCodec.of(
                    (value, buf) -> {
                        buf.writeUtf(value.sessionId());
                        buf.writeUtf(value.myVotes());
                        buf.writeVarInt(value.votedPlayers());
                        buf.writeVarInt(value.totalPlayers());
                    },
                    buf -> new VoteProgressPayload(
                            buf.readUtf(),
                            buf.readUtf(),
                            buf.readVarInt(),
                            buf.readVarInt()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
