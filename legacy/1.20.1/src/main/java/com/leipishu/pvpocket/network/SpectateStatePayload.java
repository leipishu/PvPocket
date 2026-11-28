package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the reader is watching this session, and the camera is on this player.
 *
 * <p>Drives the spectator bar: {@code index} and {@code targets} let it say "1 / 2" and show what
 * the next press of the cycle key will switch to. {@code targets} uses the same
 * {@code name:uuid,name:uuid} encoding as {@link MatchListPayload}.
 *
 * <p>{@code active=false} means nothing is being watched. {@code mapId} and {@code round} are sent
 * instead of a rendered label, so the bar can name the map in the reader's language through
 * {@code pvpocket.map.<id>}.
 */
public record SpectateStatePayload(boolean active, String sessionId, String mapId, int round,
                                   int index, String targets)
        implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "spectate_state");

    public static final PvCodec<SpectateStatePayload> CODEC = PvCodec.of(
            (value, buf) -> {
                buf.writeBoolean(value.active());
                buf.writeUtf(value.sessionId());
                buf.writeUtf(value.mapId());
                buf.writeVarInt(value.round());
                buf.writeVarInt(value.index());
                buf.writeUtf(value.targets());
            },
            buf -> new SpectateStatePayload(
                    buf.readBoolean(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readUtf()));

    /** The "stop drawing the bar" packet. Immutable, so one instance is enough. */
    public static SpectateStatePayload hidden() {
        return new SpectateStatePayload(false, "", "", 0, 0, "");
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
