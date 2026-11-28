package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: this negotiation is over, close the panel.
 *
 * <p>A panel can otherwise outlive its session: one side accepts while the other still has the
 * panel open, and the round starts with a modal dialog in front of a player in the arena. The same
 * applies to a rejection, a dismissal, or a failed start.
 *
 * <p>The client only closes a panel whose session id matches, so a late packet cannot shut a newer
 * negotiation's panel.
 */
public record RulesClosePayload(String sessionId) implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "rules_close");

    public static final PvCodec<RulesClosePayload> CODEC = PvCodec.of(
            (value, buf) -> {
                buf.writeUtf(value.sessionId());
            },
            buf -> new RulesClosePayload(
                    buf.readUtf()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
