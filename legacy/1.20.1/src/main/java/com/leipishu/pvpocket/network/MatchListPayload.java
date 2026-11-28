package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: every duel currently on this server, behind {@code /pvpocket list}.
 *
 * <p>One flat string, one row per line, with {@code players} as {@code name:uuid,name:uuid}:
 *
 * <pre>
 *   sessionId | mapLabel | stageLabel | round | maxRounds | leftScore:rightScore | flags |
 *   spectators | players
 * </pre>
 *
 * <p>{@code flags}: bit 0 spectating ({@code b.spectator}), bit 1 participant, bit 2 watching.
 */
public record MatchListPayload(String entries) implements PvPacket {

    public static final int FLAG_SPECTATABLE = 1;
    public static final int FLAG_PARTICIPANT = 1 << 1;
    public static final int FLAG_WATCHING = 1 << 2;

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "match_list");

    public static final PvCodec<MatchListPayload> CODEC = PvCodec.of(
            (value, buf) -> {
                buf.writeUtf(value.entries());
            },
            buf -> new MatchListPayload(
                    buf.readUtf()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
