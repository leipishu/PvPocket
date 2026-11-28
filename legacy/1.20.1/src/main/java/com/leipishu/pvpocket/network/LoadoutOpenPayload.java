package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: "open the loadout editor for this session".
 *
 * <p>Only the values cross the wire. The catalog of kinds, materials, effects, blocks and limits is
 * compiled into the jar on both sides, so the editor is the same screen for the proposer and the
 * reviewer and a version mismatch cannot produce a half-populated list.</p>
 */
public record LoadoutOpenPayload(String sessionId, String loadout, int role, String otherName)
        implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "loadout_open");

    public static final PvCodec<LoadoutOpenPayload> CODEC = PvCodec.of(
            (value, buf) -> {
                buf.writeUtf(value.sessionId());
                buf.writeUtf(value.loadout());
                buf.writeVarInt(value.role());
                buf.writeUtf(value.otherName());
            },
            buf -> new LoadoutOpenPayload(
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readVarInt(),
                    buf.readUtf()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
