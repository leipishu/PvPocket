package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: save this loadout onto the sender's side of the session.
 *
 * <p>The payload carries a loadout string, never item stacks. The string is re-validated against
 * the whitelist and the caps on the server before any item is constructed.
 */
public record LoadoutSubmitPayload(String sessionId, String loadout) implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "loadout_submit");

    public static final PvCodec<LoadoutSubmitPayload> CODEC = PvCodec.of(
            (value, buf) -> {
                buf.writeUtf(value.sessionId());
                buf.writeUtf(value.loadout());
            },
            buf -> new LoadoutSubmitPayload(
                    buf.readUtf(),
                    buf.readUtf()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
