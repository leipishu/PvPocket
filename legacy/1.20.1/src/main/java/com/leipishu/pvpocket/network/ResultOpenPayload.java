package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: publish the final shape of the match before it starts.
 *
 * <p>Everything here is the outcome, not an invitation to change anything: {@code items} is the
 * frozen ballot, {@code tallies} says how each item was decided, and {@code roster} is the winning
 * arrangement. The client renders them read-only and counts down.
 *
 * <p>{@code tallies} is one line per item, {@code id \t winner \t counts}, where counts are
 * comma-separated vote counts per option. An item with no line was not voted on at all.
 * {@code names} maps uuid to name so the arrangement can be drawn as names.
 */
public record ResultOpenPayload(String sessionId, String items, String tallies, String roster,
                                String names, int deadlineMsLeft) implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "result_open");

    public static final PvCodec<ResultOpenPayload> CODEC =
            PvCodec.of(
                    (value, buf) -> {
                        buf.writeUtf(value.sessionId());
                        buf.writeUtf(value.items());
                        buf.writeUtf(value.tallies());
                        buf.writeUtf(value.roster());
                        buf.writeUtf(value.names());
                        buf.writeVarInt(value.deadlineMsLeft());
                    },
                    buf -> new ResultOpenPayload(
                            buf.readUtf(),
                            buf.readUtf(),
                            buf.readUtf(),
                            buf.readUtf(),
                            buf.readUtf(),
                            buf.readVarInt()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
