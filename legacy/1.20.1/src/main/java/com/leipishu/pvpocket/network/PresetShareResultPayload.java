package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the answer to a {@link PresetSharePayload}, success or refusal.
 *
 * <p>The status is an int rather than a message because the refusal has to be shown in the
 * reader's language; the client turns the code into a sentence.
 *
 * <p>On success the whole preset comes back, including the name, so the receiver stores it under
 * the name the sender chose.
 */
public record PresetShareResultPayload(int status, String kind, String name, String encoded,
                                       String code, int ttlSeconds) implements PvPacket {

    public static final int STATUS_PUBLISHED = 0;
    public static final int STATUS_FETCHED = 1;
    /** The code never existed, or it existed and has been swept. Not distinguished. */
    public static final int STATUS_UNKNOWN_CODE = 2;
    /** The publish request was unusable: unknown kind, blank name, or an oversized payload. */
    public static final int STATUS_REJECTED = 3;
    /** No room for another live code. */
    public static final int STATUS_FULL = 4;

    public static final ResourceLocation ID =
            new ResourceLocation("pvpocket", "preset_share_result");

    public static final PvCodec<PresetShareResultPayload> CODEC = PvCodec.of(
            (value, buf) -> {
                buf.writeVarInt(value.status());
                buf.writeUtf(value.kind());
                buf.writeUtf(value.name());
                buf.writeUtf(value.encoded());
                buf.writeUtf(value.code());
                buf.writeVarInt(value.ttlSeconds());
            },
            buf -> new PresetShareResultPayload(
                    buf.readVarInt(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readVarInt()));

    public boolean ok() {
        return status == STATUS_PUBLISHED || status == STATUS_FETCHED;
    }

    public static PresetShareResultPayload published(String kind, String name, String encoded,
                                                     String code, int ttlSeconds) {
        return new PresetShareResultPayload(STATUS_PUBLISHED, kind, name, encoded, code, ttlSeconds);
    }

    public static PresetShareResultPayload fetched(String kind, String name, String encoded,
                                                   String code) {
        return new PresetShareResultPayload(STATUS_FETCHED, kind, name, encoded, code, 0);
    }

    public static PresetShareResultPayload failure(int status) {
        return new PresetShareResultPayload(status, "", "", "", "", 0);
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
