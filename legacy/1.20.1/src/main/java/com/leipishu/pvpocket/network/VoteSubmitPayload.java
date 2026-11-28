package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: one vote, or a change of mind.
 *
 * <p>An intent, not a state change: the server re-checks that the session is voting, that the item
 * is on the frozen ballot and that the player is still in the match before recording anything.
 *
 * <p>{@code option} indexes the item's option list, where 0 is "keep what main has". Sending the
 * same item twice replaces the earlier vote.
 */
public record VoteSubmitPayload(String sessionId, String itemId, int option)
        implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "vote_submit");

    public static final PvCodec<VoteSubmitPayload> CODEC =
            PvCodec.of(
                    (value, buf) -> {
                        buf.writeUtf(value.sessionId());
                        buf.writeUtf(value.itemId());
                        buf.writeVarInt(value.option());
                    },
                    buf -> new VoteSubmitPayload(
                            buf.readUtf(),
                            buf.readUtf(),
                            buf.readVarInt()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
