package io.github.abdulmoueed6alvi.superjson;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Reads and writes superjson payloads (https://github.com/flightcontrol-hq/superjson),
 * the JSON format tRPC, Next.js and Blitz apps use to send dates, Map, Set,
 * bigints, undefined, NaN, regular expressions, errors and shared or circular
 * references. These methods use a shared default {@link Serializer}; make
 * your own for dedupe or separate registrations.
 *
 * <pre>{@code
 * String text = SuperJson.stringify(Map.of("at", Instant.parse("2026-01-02T00:00:00Z")));
 * // {"json":{"at":"2026-01-02T00:00:00.000Z"},"meta":{"values":{"at":["Date"]},"v":1}}
 * Map<?, ?> value = (Map<?, ?>) SuperJson.parse(text);
 * }</pre>
 */
public final class SuperJson {
    /** This library's version. */
    public static final String VERSION = "0.1.0";

    private static final Serializer DEFAULT = new Serializer();

    private SuperJson() {
    }

    /** @return the shared serializer these methods use */
    public static Serializer defaultSerializer() {
        return DEFAULT;
    }

    /** @see Serializer#serialize */
    public static Map<String, Object> serialize(Object value) {
        return DEFAULT.serialize(value);
    }

    /** @see Serializer#deserialize(Map) */
    public static Object deserialize(Map<?, ?> payload) {
        return DEFAULT.deserialize(payload);
    }

    /** @see Serializer#stringify */
    public static String stringify(Object value) {
        return DEFAULT.stringify(value);
    }

    /** @see Serializer#parse */
    public static Object parse(String text) {
        return DEFAULT.parse(text);
    }

    /**
     * Reads plain JSON as JavaScript's JSON.parse does (maps, lists,
     * Integer/Long/Double, strings, booleans, null), for picking a superjson
     * payload out of a bigger response without another JSON library.
     */
    public static Object parseJson(String text) {
        return JsonText.parse(text);
    }

    /** @see Serializer#registerClass(Class) */
    public static void registerClass(Class<?> type) {
        DEFAULT.registerClass(type);
    }

    /** @see Serializer#registerClass(Class, String, List) */
    public static void registerClass(Class<?> type, String identifier, List<String> allowProps) {
        DEFAULT.registerClass(type, identifier, allowProps);
    }

    /** @see Serializer#registerSymbol */
    public static void registerSymbol(Object value, String identifier) {
        DEFAULT.registerSymbol(value, identifier);
    }

    /** @see Serializer#registerCustom */
    public static void registerCustom(String name, Predicate<Object> applicable, Function<Object, Object> serialize,
                                      Function<Object, Object> deserialize) {
        DEFAULT.registerCustom(name, applicable, serialize, deserialize);
    }

    /** @see Serializer#allowErrorProps */
    public static void allowErrorProps(String... props) {
        DEFAULT.allowErrorProps(props);
    }
}
