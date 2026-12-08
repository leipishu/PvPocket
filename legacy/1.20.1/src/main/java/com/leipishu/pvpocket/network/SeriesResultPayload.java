package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the data behind the series result screen and its poster, per participant.
 *
 * <p>{@code mySide} decides which score row is the reader's. {@code winnerSide} is {@code -1} when
 * the series ended without a winner, and a round that timed out with nobody ahead carries -1.
 *
 * <pre>
 *   head    sessionId|map|mode|mySide|winnerSide|endedAt|duration|reason
 *   rounds  one line per settled round: winnerSide,reason,milliseconds
 *   sides   one line per side:          side,score,name,name,...
 * </pre>
 */
public record SeriesResultPayload(String head, String rounds, String sides)
        implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "series_result");

    public static final PvCodec<SeriesResultPayload> CODEC = PvCodec.of(
            (value, buf) -> {
                buf.writeUtf(value.head());
                buf.writeUtf(value.rounds());
                buf.writeUtf(value.sides());
            },
            buf -> new SeriesResultPayload(
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
