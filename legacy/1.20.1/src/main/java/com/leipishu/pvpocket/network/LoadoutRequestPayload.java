package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: request to open the loadout editor.
 *
 * <p>Opening is a request because only the server knows whether the session is still in a stage
 * where a loadout may change. Once the round is running the answer is no, and the client is told
 * that instead of editing a copy that will never be applied.
 */
public record LoadoutRequestPayload() implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "loadout_request");

    public static final PvCodec<LoadoutRequestPayload> CODEC =
            PvCodec.of((value, buf) -> { }, buf -> new LoadoutRequestPayload());

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
