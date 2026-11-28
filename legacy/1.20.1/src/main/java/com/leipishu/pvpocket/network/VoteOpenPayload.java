package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: open the ballot.
 *
 * <p>{@code items} is {@code VoteItem#encodeAll}: one line per item, values only. Labels and diffs
 * are rendered by the client from its own catalog, because the server has no language.
 *
 * <p>{@code myVotes} restores this player's selections, {@code itemId=option;itemId=option}.
 * {@code names} maps uuid to name so a roster item can be drawn as names. {@code votedPlayers}
 * counts players who have voted on every item.
 */
public record VoteOpenPayload(String sessionId, Body body) implements PvPacket {

    /** The payload body, nested because {@code StreamCodec.composite} stops at six components. */
    public record Body(String items, String myVotes, String names, int deadlineMsLeft,
                       int votedPlayers, int totalPlayers) {

        public static final PvCodec<Body> CODEC = PvCodec.of(
                (value, buf) -> {
                    buf.writeUtf(value.items());
                    buf.writeUtf(value.myVotes());
                    buf.writeUtf(value.names());
                    buf.writeVarInt(value.deadlineMsLeft());
                    buf.writeVarInt(value.votedPlayers());
                    buf.writeVarInt(value.totalPlayers());
                },
                buf -> new Body(
                        buf.readUtf(),
                        buf.readUtf(),
                        buf.readUtf(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt()));
    }

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "vote_open");

    public static final PvCodec<VoteOpenPayload> CODEC =
            PvCodec.of(
                    (value, buf) -> {
                        buf.writeUtf(value.sessionId());
                        Body.CODEC.encode(value.body(), buf);
                    },
                    buf -> new VoteOpenPayload(
                            buf.readUtf(),
                            Body.CODEC.decode(buf)));

    public String items() {
        return body.items();
    }

    public String myVotes() {
        return body.myVotes();
    }

    public String names() {
        return body.names();
    }

    public int deadlineMsLeft() {
        return body.deadlineMsLeft();
    }

    public int votedPlayers() {
        return body.votedPlayers();
    }

    public int totalPlayers() {
        return body.totalPlayers();
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
