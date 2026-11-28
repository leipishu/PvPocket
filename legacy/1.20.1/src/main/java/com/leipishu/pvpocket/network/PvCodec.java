package com.leipishu.pvpocket.network;

import net.minecraft.network.FriendlyByteBuf;

/**
 * Encoder and decoder for one payload.
 *
 * <p>Field order is written once, in the payload class, as a pair of lambdas. 1.20.1 has no
 * {@code StreamCodec}, and {@code FriendlyByteBuf} is the buffer every loader version shares, so
 * the two lambdas are the whole abstraction: no per-loader codec type, no builder.
 *
 * <p>Reads must mirror the writes exactly. A mismatch does not fail at compile time and usually
 * does not fail at run time either: the packet decodes into a plausible but wrong value.
 */
public record PvCodec<T>(Encoder<T> encoder, Decoder<T> decoder) {

    /** Writes one payload. */
    @FunctionalInterface
    public interface Encoder<T> {
        void encode(T value, FriendlyByteBuf buf);
    }

    /** Reads one payload. */
    @FunctionalInterface
    public interface Decoder<T> {
        T decode(FriendlyByteBuf buf);
    }

    /** Builds a codec from its two halves. */
    public static <T> PvCodec<T> of(Encoder<T> encoder, Decoder<T> decoder) {
        return new PvCodec<>(encoder, decoder);
    }

    public void encode(T value, FriendlyByteBuf buf) {
        encoder.encode(value, buf);
    }

    public T decode(FriendlyByteBuf buf) {
        return decoder.decode(buf);
    }
}
