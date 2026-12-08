package com.leipishu.pvpocket.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import com.leipishu.pvpocket.platform.PvPlatform;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Round-trips every payload through its codec and compares the result.
 *
 * <p>The codecs write field order by hand, and a mismatch between the write and the read does not
 * fail at compile time and usually does not fail at run time either: the packet decodes into a
 * plausible but wrong value. This check makes that failure loud.
 *
 * <p>Samples are built reflectively, with a different value per field, so two fields of the same
 * type swapped in the codec produce a mismatch. Records compare by value, so {@code equals} is the
 * assertion.
 *
 * <p>Runs without a Minecraft runtime: {@code FriendlyByteBuf} is a plain buffer, and no payload
 * carries a game object.
 */
public final class PvCodecCheck {

    private static int counter;

    private PvCodecCheck() {
    }

    public static void main(String[] args) throws Exception {
        List<Class<?>> payloads = payloadClasses();
        int checked = 0;
        List<String> failures = new ArrayList<>();
        for (Class<?> type : payloads) {
            @SuppressWarnings("unchecked")
            PvCodec<Object> codec = (PvCodec<Object>) codecOf(type);
            if (codec == null) {
                failures.add(type.getSimpleName() + ": no CODEC field");
                continue;
            }
            counter = 0;
            Object original = sample(type);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            codec.encode(original, buf);
            Object decoded = codec.decode(buf);
            if (buf.readableBytes() != 0) {
                failures.add(type.getSimpleName() + ": " + buf.readableBytes()
                        + " byte(s) left after decode");
            } else if (!original.equals(decoded)) {
                failures.add(type.getSimpleName() + ": decoded value differs\n    was " + original
                        + "\n    got " + decoded);
            }
            checked++;
        }
        failures.addAll(checkRegistry());
        for (String failure : failures) {
            System.out.println("  ! " + failure);
        }
        System.out.println("[codecs] " + checked + " payload(s), " + failures.size() + " mismatch(es)");
        if (!failures.isEmpty()) {
            System.exit(1);
        }
    }

    /**
     * Every payload's channel must be in the shared codec table.
     *
     * <p>A sender holds only the payload and its id, so a channel that registered but never reached
     * the table throws on the first send, at the moment a player opens a panel.
     *
     * <p>{@code PvPayloads.register} takes a platform only to forward the channels, so a proxy that
     * answers nothing is enough to run the real registration path.
     */
    private static List<String> checkRegistry() {
        PvPlatform noop = (PvPlatform) Proxy.newProxyInstance(
                PvCodecCheck.class.getClassLoader(), new Class<?>[]{PvPlatform.class},
                (proxy, method, args) -> {
                    Class<?> type = method.getReturnType();
                    if (type == boolean.class) {
                        return false;
                    }
                    if (type == int.class) {
                        return 0;
                    }
                    if (type == long.class) {
                        return 0L;
                    }
                    if (type == float.class) {
                        return 0F;
                    }
                    if (type == double.class) {
                        return 0D;
                    }
                    return null;
                });
        PvPayloads.register(noop);
        List<String> failures = new ArrayList<>();
        for (Class<?> type : KnownPayloads.ALL) {
            try {
                Field id = type.getDeclaredField("ID");
                id.setAccessible(true);
                Object value = id.get(null);
                if (PvCodecs.codec((net.minecraft.resources.ResourceLocation) value) == null) {
                    failures.add(type.getSimpleName() + ": 通道已注册但 codec 表里没有");
                }
            } catch (ReflectiveOperationException error) {
                failures.add(type.getSimpleName() + ": " + error.getMessage());
            }
        }
        return failures;
    }

    /** Every payload record in this package that declares a codec. */
    private static List<Class<?>> payloadClasses() {
        List<Class<?>> out = new ArrayList<>();
        for (Class<?> type : KnownPayloads.ALL) {
            if (type.isRecord()) {
                out.add(type);
            }
        }
        return out;
    }

    private static PvCodec<?> codecOf(Class<?> type) throws Exception {
        Field field = type.getDeclaredField("CODEC");
        field.setAccessible(true);
        return (PvCodec<?>) field.get(null);
    }

    /** One instance of a record, with a distinct value per component. */
    private static Object sample(Class<?> type) throws Exception {
        RecordComponent[] components = type.getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] values = new Object[components.length];
        for (int i = 0; i < components.length; i++) {
            types[i] = components[i].getType();
            values[i] = value(types[i], components[i]);
        }
        Constructor<?> constructor = type.getDeclaredConstructor(types);
        constructor.setAccessible(true);
        return constructor.newInstance(values);
    }

    private static Object value(Class<?> type, RecordComponent component) throws Exception {
        counter++;
        if (type == List.class) {
            // One element: an empty list would not exercise the list codec at all.
            java.lang.reflect.Type elementType =
                    ((java.lang.reflect.ParameterizedType) component.getGenericType())
                            .getActualTypeArguments()[0];
            return List.of(value((Class<?>) elementType, component));
        }
        if (type == String.class) {
            return "v" + counter;
        }
        if (type == int.class) {
            return 1000 + counter;
        }
        if (type == long.class) {
            return 2000L + counter;
        }
        if (type == boolean.class) {
            return counter % 2 == 0;
        }
        if (type == float.class) {
            return 30.5F + counter;
        }
        if (type == double.class) {
            return 40.25D + counter;
        }
        if (type == UUID.class) {
            return new UUID(counter, counter * 31L);
        }
        if (type.isRecord()) {
            return sample(type);
        }
        throw new IllegalStateException("no sample value for " + type);
    }

    /** The payload types, listed once so the check cannot silently miss one. */
    private static final class KnownPayloads {

        static final List<Class<?>> ALL = List.of(
                ArenaBoundsPayload.class,
                BlockingPayload.class,
                BlockingStatePayload.class,
                CombatStatePayload.class,
                HomeActionPayload.class,
                HomeRequestPayload.class,
                HomeStatePayload.class,
                LoadoutOpenPayload.class,
                LoadoutRequestPayload.class,
                LoadoutSubmitPayload.class,
                MatchHudPayload.class,
                MatchListPayload.class,
                PossessPayload.class,
                PrepareScreensPayload.class,
                PrepareStatusPayload.class,
                PresetSharePayload.class,
                PresetShareResultPayload.class,
                ReconnectAnswerPayload.class,
                ReconnectOfferPayload.class,
                ResultOpenPayload.class,
                RulesClosePayload.class,
                RulesOpenPayload.class,
                RulesSubmitPayload.class,
                SeriesResultPayload.class,
                SpectateRequestPayload.class,
                SpectateStatePayload.class,
                SurrenderAnswerPayload.class,
                SurrenderStatePayload.class,
                VoteOpenPayload.class,
                VoteProgressPayload.class,
                VoteSubmitPayload.class);

        private KnownPayloads() {
        }
    }
}
