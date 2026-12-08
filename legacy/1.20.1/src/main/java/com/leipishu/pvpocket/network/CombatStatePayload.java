package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;
import com.leipishu.pvpocket.PvPocket;

/**
 * Server to client mirror of the local player's authoritative combat state.
 *
 * <p>The client never derives these values; it mirrors what the server decided, so movement
 * scaling, the attack indicator, block placement and explosions agree with the server.
 *
 * <p>{@code useGate} is the mask {@link com.leipishu.pvpocket.combat.UsePolicy} takes.
 */
public record CombatStatePayload(boolean legacy, boolean blocking, int useGate)
        implements PvPacket {

    public static final ResourceLocation ID =
            PvPocket.id("combat_state");

    public static final PvCodec<CombatStatePayload> CODEC = PvCodec.of(
            (value, buf) -> {
                buf.writeBoolean(value.legacy());
                buf.writeBoolean(value.blocking());
                buf.writeVarInt(value.useGate());
            },
            buf -> new CombatStatePayload(
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readVarInt()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
