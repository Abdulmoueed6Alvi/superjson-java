package io.github.abdulmoueed6alvi.superjson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class SuperJsonTest {
    enum Color { RED }

    /** A plain class for registerClass: no-argument constructor and fields. */
    static final class Point {
        int x;
        double y;
        String label;

        Point() {
        }

        Point(int x, double y, String label) {
            this.x = x;
            this.y = y;
            this.label = label;
        }
    }

    private static Map<String, Object> obj(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    @Test
    void readmeExample() {
        String text = SuperJson.stringify(obj(
            "at", Instant.parse("2026-12-20T06:30:00Z"),
            "tags", JsSet.of("java", "trpc"),
            "big", new BigInteger("1180591620717411303424")));
        assertEquals("{\"json\":{\"at\":\"2026-12-20T06:30:00.000Z\",\"tags\":[\"java\",\"trpc\"],\"big\":\"1180591620717411303424\"},"
            + "\"meta\":{\"values\":{\"at\":[\"Date\"],\"tags\":[\"set\"],\"big\":[\"bigint\"]},\"v\":1}}", text);
        Map<?, ?> value = (Map<?, ?>) SuperJson.parse(text);
        assertEquals(Instant.parse("2026-12-20T06:30:00Z"), value.get("at"));
        assertTrue(((JsSet) value.get("tags")).has("trpc"));
        assertEquals(new BigInteger("1180591620717411303424"), value.get("big"));
    }

    @Test
    void plainJsonHasNoMeta() {
        assertEquals("{\"json\":{\"a\":1,\"b\":[true,null,\"x\"]}}", SuperJson.stringify(obj("a", 1, "b", Arrays.asList(true, null, "x"))));
        assertEquals("{\"json\":\"hi\"}", SuperJson.stringify("hi"));
    }

    @Test
    void specialNumbersAndUndefined() {
        String text = SuperJson.stringify(obj("a", Js.UNDEFINED, "b", Double.NaN, "c", Double.POSITIVE_INFINITY, "d", -0.0, "e", 9007199254740993L));
        assertEquals("{\"json\":{\"a\":null,\"b\":\"NaN\",\"c\":\"Infinity\",\"d\":\"-0\",\"e\":\"9007199254740993\"},"
            + "\"meta\":{\"values\":{\"a\":[\"undefined\"],\"b\":[\"number\"],\"c\":[\"number\"],\"d\":[\"number\"],\"e\":[\"bigint\"]},\"v\":1}}", text);
        Map<?, ?> back = (Map<?, ?>) SuperJson.parse(text);
        assertSame(Js.UNDEFINED, back.get("a"));
        assertTrue(((Double) back.get("b")).isNaN());
        assertEquals(-0.0, back.get("d"));
        assertEquals(new BigInteger("9007199254740993"), back.get("e"));
    }

    @Test
    void javaTypes() {
        assertEquals("{\"json\":\"2026-12-20T06:30:15.123Z\",\"meta\":{\"values\":[\"Date\"],\"v\":1}}",
            SuperJson.stringify(OffsetDateTime.of(2026, 12, 20, 11, 30, 15, 123456789, ZoneOffset.ofHours(5))));
        assertEquals("{\"json\":\"1970-01-01T00:00:01.000Z\",\"meta\":{\"values\":[\"Date\"],\"v\":1}}", SuperJson.stringify(new Date(1000)));
        Map<Object, Object> numberKeys = new LinkedHashMap<>();
        numberKeys.put(1, "one");
        assertEquals("{\"json\":[[1,\"one\"]],\"meta\":{\"values\":[\"map\"],\"v\":1}}", SuperJson.stringify(numberKeys));
        assertEquals("{\"json\":[\"a\"],\"meta\":{\"values\":[\"set\"],\"v\":1}}", SuperJson.stringify(new LinkedHashSet<>(List.of("a"))));
        assertEquals("{\"json\":\"/^\\\\d+$/m\",\"meta\":{\"values\":[\"regexp\"],\"v\":1}}", SuperJson.stringify(Pattern.compile("^\\d+$", Pattern.MULTILINE)));
        assertEquals("{\"json\":\"https://example.com/x\",\"meta\":{\"values\":[\"URL\"],\"v\":1}}", SuperJson.stringify(java.net.URI.create("https://example.com/x")));
        assertEquals("{\"json\":[\"RED\",\"c\",[1,2]]}", SuperJson.stringify(Arrays.asList(Color.RED, 'c', new int[] {1, 2})));
        assertEquals("{\"json\":null}", SuperJson.stringify(new JsDate("")), "an invalid date is written as null, as JSON.stringify does");
    }

    @Test
    void exceptionsAreErrors() {
        Exception e = new IllegalStateException("broken", new RuntimeException("root"));
        String text = SuperJson.stringify(e);
        assertEquals("{\"json\":{\"name\":\"IllegalStateException\",\"message\":\"broken\",\"cause\":{\"name\":\"RuntimeException\","
            + "\"message\":\"root\"}},\"meta\":{\"values\":[\"Error\",{\"cause\":[\"Error\"]}],\"v\":1}}", text);
        JsError back = (JsError) SuperJson.parse(text);
        assertEquals("IllegalStateException", back.name());
        assertEquals("root", ((JsError) back.jsCause()).getMessage());

        Serializer sj = new Serializer().allowErrorProps("code");
        JsError withCode = (JsError) sj.parse("{\"json\":{\"name\":\"Error\",\"message\":\"m\",\"code\":42},\"meta\":{\"values\":[\"Error\"],\"v\":1}}");
        assertEquals(42, withCode.props().get("code"));
        assertEquals("{\"json\":{\"name\":\"Error\",\"message\":\"m\",\"code\":42},\"meta\":{\"values\":[\"Error\"],\"v\":1}}", sj.stringify(withCode));
    }

    @Test
    void sharedAndCircularValues() {
        Map<String, Object> shared = obj("id", 1);
        Map<String, Object> node = obj("a", shared, "b", shared);
        node.put("self", node);
        String text = SuperJson.stringify(node);
        assertEquals("{\"json\":{\"a\":{\"id\":1},\"b\":{\"id\":1},\"self\":null},\"meta\":{\"referentialEqualities\":[[\"self\"],"
            + "{\"a\":[\"b\"]}],\"v\":1}}", text);
        Map<?, ?> back = (Map<?, ?>) SuperJson.parse(text);
        assertSame(back.get("a"), back.get("b"));
        assertSame(back, back.get("self"));

        String deduped = new Serializer(true).stringify(node);
        assertEquals("{\"json\":{\"a\":{\"id\":1},\"b\":null,\"self\":null},\"meta\":{\"referentialEqualities\":[[\"self\"],"
            + "{\"a\":[\"b\"]}],\"v\":1}}", deduped);
        Map<?, ?> back2 = (Map<?, ?>) new Serializer(true).parse(deduped);
        assertSame(back2.get("a"), back2.get("b"));
    }

    @Test
    void registeredClasses() {
        Serializer sj = new Serializer().registerClass(Point.class);
        String text = sj.stringify(obj("p", new Point(1, 2.5, "a")));
        assertEquals("{\"json\":{\"p\":{\"x\":1,\"y\":2.5,\"label\":\"a\"}},\"meta\":{\"values\":{\"p\":[[\"class\",\"Point\"]]},\"v\":1}}", text);
        Point back = (Point) ((Map<?, ?>) sj.parse(text)).get("p");
        assertEquals(1, back.x);
        assertEquals(2.5, back.y);
        assertEquals("a", back.label);

        Serializer only = new Serializer().registerClass(Point.class, "Pt", List.of("label"));
        assertEquals("{\"json\":{\"label\":\"b\"},\"meta\":{\"values\":[[\"class\",\"Pt\"]],\"v\":1}}", only.stringify(new Point(3, 4, "b")));

        SuperJsonException e = assertThrows(SuperJsonException.class, () -> new Serializer().parse(text));
        assertTrue(e.getMessage().startsWith("Trying to deserialize unknown class 'Point'"));
    }

    @Test
    void symbolsAndCustomTypes() {
        JsSymbol marker = new JsSymbol("marker");
        Serializer sj = new Serializer()
            .registerSymbol(marker, "m")
            .registerCustom("decimal", v -> v instanceof java.math.BigDecimal, v -> v.toString(), v -> new java.math.BigDecimal((String) v));
        String text = sj.stringify(Arrays.asList(marker, new java.math.BigDecimal("1.10")));
        assertEquals("{\"json\":[\"marker\",\"1.10\"],\"meta\":{\"values\":{\"0\":[[\"symbol\",\"m\"]],\"1\":[[\"custom\",\"decimal\"]]},\"v\":1}}", text);
        List<?> back = (List<?>) sj.parse(text);
        assertSame(marker, back.get(0));
        assertEquals(new java.math.BigDecimal("1.10"), back.get(1));
    }

    @Test
    void serializeGivesMapsForOtherJsonLibraries() {
        Map<String, Object> payload = SuperJson.serialize(obj("at", Instant.EPOCH));
        assertEquals("1970-01-01T00:00:00.000Z", ((Map<?, ?>) payload.get("json")).get("at"));
        Object value = SuperJson.deserialize(payload);
        assertEquals(Instant.EPOCH, ((Map<?, ?>) value).get("at"));
        assertEquals("1970-01-01T00:00:00.000Z", ((Map<?, ?>) payload.get("json")).get("at"), "deserialize copies the payload");
    }

    @Test
    void typedArraysHoldWhatJavaScriptWould() {
        assertEquals(List.of(0.10000000149011612), TypedArray.of("Float32Array", 0.1).values());
        assertEquals(List.of(4464, -2), TypedArray.of("Int16Array", 70000, -2).values());
        assertEquals(List.of(0, 2, 255), TypedArray.of("Uint8ClampedArray", -5, 2.5, 300).values());
        assertEquals(List.of(BigInteger.valueOf(-1)), TypedArray.of("BigInt64Array", new BigInteger("18446744073709551615")).values());
        assertEquals("{\"json\":[\"NaN\",1.5],\"meta\":{\"values\":[[\"typed-array\",\"Float64Array\"]],\"v\":1}}",
            SuperJson.stringify(TypedArray.of("Float64Array", Double.NaN, 1.5)));
    }

    @Test
    void refusesWhatSuperjsonRefuses() {
        assertThrows(SuperJsonException.class, () -> SuperJson.stringify(obj("constructor", 1)));
        assertThrows(SuperJsonException.class, () -> SuperJson.stringify(new Thread()));
        assertThrows(SuperJsonException.class,
            () -> SuperJson.parse("{\"json\":{},\"meta\":{\"values\":{\"__proto__.x\":[\"Date\"]},\"v\":1}}"));
        SuperJsonException e = assertThrows(SuperJsonException.class,
            () -> SuperJson.parse("{\"json\":1,\"meta\":{\"values\":[\"nope\"],\"v\":1}}"));
        assertEquals("Unknown transformation: nope", e.getMessage());
    }

    @Test
    void legacyPathsWithoutVersion() {
        Map<?, ?> back = (Map<?, ?>) SuperJson.parse("{\"json\":{\"a.b\":\"1970-01-01T00:00:00.000Z\"},\"meta\":{\"values\":{\"a\\\\.b\":[\"Date\"]}}}");
        assertEquals(Instant.EPOCH, back.get("a.b"));
    }

    @Test
    void mapsAndSetsMatchKeysAsJavaScriptDoes() {
        JsMap map = new JsMap().set(1, "number").set("1", "string").set(-0.0, "zero");
        assertEquals("number", map.get(1.0));
        assertEquals("zero", map.get(0));
        assertNull(map.get(new Object()));
        assertEquals(2, JsSet.of(new ArrayList<>(), new ArrayList<>()).size());
        Map<?, ?> entry = (Map<?, ?>) ((JsMap) SuperJson.parse("{\"json\":[[{\"k\":1},2]],\"meta\":{\"values\":[\"map\"],\"v\":1}}")).keys().get(0);
        assertInstanceOf(Map.class, entry);
    }
}
