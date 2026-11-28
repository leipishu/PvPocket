package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the home screen is open, send what it shows.
 *
 * <p>Carries nothing. Every field is derived from the sender's own identity on the server, so a
 * client cannot ask for another player's stats.
 *
 * <p>Sent on open and on an explicit refresh. The server throttles repeats.
 */
public record HomeRequestPayload() implements PvPacket {

    public static final ResourceLocation ID = new ResourceLocation("pvpocket", "home_request");

    public static final PvCodec<HomeRequestPayload> CODEC =
            PvCodec.of((value, buf) -> { }, buf -> new HomeRequestPayload());

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
