package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Server to client: this player started or stopped blocking.
 *
 * <p>{@link CombatStatePayload} is a private mirror that only tells a client about itself, so this
 * packet carries the blocking flag of every other player. It is sent to every other player, not
 * just teammates, so the pose is readable across the arena.
 */
public record BlockingStatePayload(UUID player, boolean blocking) implements PvPacket {

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "blocking_state");

    public static final PvCodec<BlockingStatePayload> CODEC = PvCodec.of(
            (value, buf) -> {
                buf.writeUUID(value.player());
                buf.writeBoolean(value.blocking());
            },
            buf -> new BlockingStatePayload(
                    buf.readUUID(),
                    buf.readBoolean()));

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
