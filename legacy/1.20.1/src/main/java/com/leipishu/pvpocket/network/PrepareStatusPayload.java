package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: show or dismiss the "preparing duel" screen.
 *
 * <p>Once every side has accepted, the panels close and the server waits for a dead or absent
 * participant before it can freeze and teleport. Without a screen that wait looks like the accept
 * click was lost. The client also opens the screen locally on click for immediate feedback; this
 * packet is the authoritative dismiss, including on abort.
 */
public record PrepareStatusPayload(String sessionId, boolean active)
        implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "prepare_status");

    public static final PvCodec<PrepareStatusPayload> CODEC =
            PvCodec.of(
                    (value, buf) -> {
                        buf.writeUtf(value.sessionId());
                        buf.writeBoolean(value.active());
                    },
                    buf -> new PrepareStatusPayload(
                            buf.readUtf(),
                            buf.readBoolean()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
