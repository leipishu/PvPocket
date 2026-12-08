package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: what a spectator's screen needs to draw the body they are riding in.
 *
 * <p>Attaching the camera with {@code setCameraEntity} gives the first-person view already, but not
 * the HUD: a spectator is in {@link net.minecraft.world.level.GameType#SPECTATOR}, where vanilla
 * draws no hotbar. The wire carries the target's hotbar plus its health and armour.
 *
 * <p>Nine slots are encoded as {@code id,count} separated by {@code ;}, empty for an empty slot; a
 * malformed entry is skipped rather than thrown on. {@code active = false} means stop drawing and
 * every other field is ignored, {@code targetId} is -1 when detached, {@code selected} is the
 * hotbar slot 0-8, and {@code name} labels the HUD.
 */
public record PossessPayload(boolean active, int targetId, String name, int selected,
                             String slots, Vitals vitals) implements PvPacket {

    /** Health and armour of the possessed body, kept together so they share a codec. */
    public record Vitals(float health, int armor) {

        public static final PvCodec<Vitals> CODEC = PvCodec.of(
                (value, buf) -> {
                    buf.writeFloat(value.health());
                    buf.writeVarInt(value.armor());
                },
                buf -> new Vitals(
                        buf.readFloat(),
                        buf.readVarInt()));
    }

    public static final ResourceLocation ID = new ResourceLocation("pvpocket", "possess");

    public static final PvCodec<PossessPayload> CODEC = PvCodec.of(
            (value, buf) -> {
                buf.writeBoolean(value.active());
                buf.writeVarInt(value.targetId());
                buf.writeUtf(value.name());
                buf.writeVarInt(value.selected());
                buf.writeUtf(value.slots());
                Vitals.CODEC.encode(value.vitals(), buf);
            },
            buf -> new PossessPayload(
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readUtf(),
                    buf.readVarInt(),
                    buf.readUtf(),
                    Vitals.CODEC.decode(buf)));

    public static PossessPayload hidden() {
        return new PossessPayload(false, -1, "", 0, "", new Vitals(0.0F, 0));
    }

    public float health() {
        return vitals.health();
    }

    public int armor() {
        return vitals.armor();
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
