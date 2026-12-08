package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;
import com.leipishu.pvpocket.PvPocket;

/**
 * Client to server: one team-mate's answer to a surrender request.
 *
 * <p>An intent, not a state change. The server decides whether a request is open, whether the
 * sender is on that side, and whether this answer completes it.
 */
public record SurrenderAnswerPayload(boolean approve) implements PvPacket {

    public static final ResourceLocation ID =
            PvPocket.id("surrender_answer");

    public static final PvCodec<SurrenderAnswerPayload> CODEC =
            PvCodec.of(
                    (value, buf) -> {
                        buf.writeBoolean(value.approve());
                    },
                    buf -> new SurrenderAnswerPayload(
                            buf.readBoolean()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
