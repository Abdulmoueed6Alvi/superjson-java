package io.github.abdulmoueed6alvi.superjson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Compares this library with superjson 2.2.7, the JavaScript library it
 * ports, by running src/test/js/compat.mjs with Node. Skipped without node
 * and {@code npm ci} in src/test/js, unless SUPERJSON_REQUIRE_JS=1.
 * SUPERJSON_RANDOM_CASES and SUPERJSON_RANDOM_START pick the random values.
 */
class CompatTest {
    private static final String[] KEYS = {"a", "b", "x.y", "a\\b", "0", "7", "10", "01", "é", "π.π", "", "\\.", "4294967295", "-1"};
    private static final String[] STRINGS = {"", "hello", "a.b", "ü", "😀", "line\nbreak", "\"q\"", "\u2028", "\ud800"};

    private static int env(String name, int fallback) {
        String v = System.getenv(name);
        return v == null || v.isEmpty() ? fallback : Integer.parseInt(v);
    }

    private static String rewrite(String text, boolean dedupe) {
        try {
            Serializer sj = new Serializer(dedupe);
            return sj.stringify(sj.parse(text));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String cases(List<Map<String, Object>> cases) {
        return JsonText.stringify(cases);
    }

    @Test
    void javaRewritesJavaScriptOutputByteForByte() throws Exception {
        int count = env("SUPERJSON_RANDOM_CASES", 400);
        int start = env("SUPERJSON_RANDOM_START", 0);
        List<?> fixtures = (List<?>) JsonText.parse(Node.compat("", "fixtures", Integer.toString(count), Integer.toString(start)));
        List<Map<String, Object>> input = new ArrayList<>();
        for (Object f : fixtures) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("dedupe", ((Map<?, ?>) f).get("dedupe"));
            c.put("text", ((Map<?, ?>) f).get("text"));
            input.add(c);
        }
        List<?> expected = (List<?>) JsonText.parse(Node.compat(cases(input), "roundtrip"));
        List<String> failures = new ArrayList<>();
        for (int i = 0; i < fixtures.size(); i++) {
            Map<?, ?> f = (Map<?, ?>) fixtures.get(i);
            String got = rewrite((String) f.get("text"), Boolean.TRUE.equals(f.get("dedupe")));
            if (!Objects.equals(got, expected.get(i))) {
                failures.add(f.get("name") + "\n  text: " + f.get("text") + "\n  js:   " + expected.get(i) + "\n  java: " + got);
            }
        }
        assertTrue(failures.isEmpty(), failures.size() + " of " + fixtures.size() + " differ:\n"
            + String.join("\n", failures.subList(0, Math.min(3, failures.size()))));
    }

    @Test
    void handpickedValuesReadAsExpected() throws Exception {
        Map<String, String> byName = new LinkedHashMap<>();
        for (Object f : (List<?>) JsonText.parse(Node.compat("", "fixtures", "0"))) {
            byName.put((String) ((Map<?, ?>) f).get("name"), (String) ((Map<?, ?>) f).get("text"));
        }
        assertEquals(Instant.parse("2026-12-20T06:30:15.123Z"), SuperJson.parse(byName.get("date")));
        assertEquals(Arrays.asList(BigInteger.ONE, new BigInteger("-123456789012345678901234567890"), BigInteger.ZERO),
            SuperJson.parse(byName.get("bigints")));
        JsError error = (JsError) SuperJson.parse(byName.get("error"));
        assertEquals("TypeError", error.name());
        assertEquals("bad", error.getMessage());
        assertEquals(Instant.ofEpochMilli(5), error.jsCause());
        Map<?, ?> cycle = (Map<?, ?>) SuperJson.parse(byName.get("cycle"));
        assertSame(cycle, cycle.get("self"));
        List<?> root = (List<?>) SuperJson.parse(byName.get("root-cycle"));
        assertSame(root, root.get(0));
        List<?> shared = (List<?>) SuperJson.parse(byName.get("shared"));
        assertSame(shared.get(0), shared.get(2));
        assertSame(shared.get(0), ((Map<?, ?>) shared.get(1)).get("y"));
        Map<?, ?> keys = (Map<?, ?>) SuperJson.parse(byName.get("keys"));
        assertEquals(Arrays.asList("2", "10", "b", "x.y", "a\\b", ""), new ArrayList<>(keys.keySet()));
        assertSame(Js.UNDEFINED, keys.get("x.y"));
        assertSame(Js.UNDEFINED, SuperJson.parse(byName.get("undefined-root")));
        List<?> typed = (List<?>) SuperJson.parse(byName.get("typed-arrays"));
        assertEquals(TypedArray.of("BigUint64Array", new BigInteger("18446744073709551615")), typed.get(2));
    }

    private static Object pick(Random r, Object[] list) {
        return list[r.nextInt(list.length)];
    }

    private static Object randomValue(Random r, int depth, List<Object> pool) {
        if (!pool.isEmpty() && r.nextDouble() < 0.08) {
            return pool.get(r.nextInt(pool.size()));
        }
        if (depth <= 0 || r.nextDouble() < 0.45) {
            switch (r.nextInt(14)) {
                case 0:
                    return r.nextInt(2000) - 1000;
                case 1:
                    return (r.nextDouble() - 0.5) * Math.pow(10, r.nextInt(40) - 20);
                case 2:
                    return pick(r, new Object[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -0.0, 0.0,
                        9007199254740991L, 1e21, 5e-324, Long.MAX_VALUE, 0.25f});
                case 3:
                    return pick(r, STRINGS);
                case 4:
                    return Js.UNDEFINED;
                case 5:
                    return null;
                case 6:
                    return r.nextBoolean();
                case 7:
                    return pick(r, new Object[] {BigInteger.valueOf(r.nextInt(1000000)), new BigInteger("18446744073709551716"),
                        new BigInteger("-1180591620717411303424")});
                case 8:
                    return Instant.ofEpochMilli((long) (r.nextDouble() * 2e14) - 30610224000000L);
                case 9:
                    return pick(r, new Object[] {new JsRegExp("a.b", "g"), new JsRegExp("x/y", "i"), new JsRegExp(""),
                        java.util.regex.Pattern.compile("^\\d+$", java.util.regex.Pattern.MULTILINE)});
                case 10:
                    return pick(r, new Object[] {new JsUrl("https://example.com/a%20b?x=1#f"), new JsUrl("http://localhost:8080/"),
                        java.net.URI.create("mailto:me@example.com")});
                case 11:
                    return pick(r, new Object[] {TypedArray.of("Float64Array", 0.1, Double.NaN, -0.0),
                        TypedArray.of("Float32Array", 0.1, Double.POSITIVE_INFINITY),
                        TypedArray.of("Int16Array", 1, -2, 300, 70000), TypedArray.of("Uint8Array", 0, 255, 7, 256),
                        TypedArray.of("Uint8ClampedArray", -5, 2.5, 300),
                        TypedArray.of("BigInt64Array", BigInteger.ONE, BigInteger.ONE.shiftLeft(63).negate())});
                case 12:
                    return pick(r, KEYS);
                default:
                    return 1.5;
            }
        }
        switch (r.nextInt(6)) {
            case 0: {
                List<Object> list = new ArrayList<>();
                pool.add(list);
                int n = r.nextInt(4);
                for (int i = 0; i < n; i++) {
                    list.add(randomValue(r, depth - 1, pool));
                }
                return list;
            }
            case 1:
            case 2: {
                Map<String, Object> obj = new LinkedHashMap<>();
                pool.add(obj);
                int n = r.nextInt(4);
                for (int i = 0; i < n; i++) {
                    obj.put((String) pick(r, KEYS), randomValue(r, depth - 1, pool));
                }
                return obj;
            }
            case 3: {
                JsSet set = new JsSet();
                pool.add(set);
                int n = r.nextInt(4);
                for (int i = 0; i < n; i++) {
                    set.add(randomValue(r, depth - 1, pool));
                }
                return set;
            }
            case 4: {
                JsMap map = new JsMap();
                pool.add(map);
                int n = r.nextInt(3);
                for (int i = 0; i < n; i++) {
                    map.set(randomValue(r, depth - 1, pool), randomValue(r, depth - 1, pool));
                }
                return map;
            }
            default: {
                JsError error = r.nextDouble() < 0.5
                    ? new JsError((String) pick(r, new Object[] {"Error", "TypeError"}), (String) pick(r, STRINGS))
                    : new JsError((String) pick(r, new Object[] {"Error", "RangeError"}), (String) pick(r, STRINGS),
                        randomValue(r, depth - 1, pool));
                pool.add(error);
                return error;
            }
        }
    }

    @Test
    void javaScriptReadsJavaOutput() throws Exception {
        int count = env("SUPERJSON_RANDOM_CASES", 400);
        int start = env("SUPERJSON_RANDOM_START", 0);
        List<Map<String, Object>> input = new ArrayList<>();
        for (int i = start; i < start + count; i++) {
            boolean dedupe = i % 5 == 0;
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("dedupe", dedupe);
            c.put("text", new Serializer(dedupe).stringify(randomValue(new Random(i), 4, new ArrayList<>())));
            input.add(c);
        }
        List<?> js = (List<?>) JsonText.parse(Node.compat(cases(input), "roundtrip"));
        int unchanged = 0;
        List<String> failures = new ArrayList<>();
        for (int i = 0; i < input.size(); i++) {
            String text = (String) input.get(i).get("text");
            // Both sides read the payload and write it again. A few graphs do not
            // survive superjson's own round trip, so the check is that Java and
            // JavaScript agree.
            String ours = rewrite(text, (Boolean) input.get(i).get("dedupe"));
            if (text.equals(js.get(i))) {
                unchanged++;
            }
            if (!Objects.equals(js.get(i), ours)) {
                failures.add("text: " + text + "\n  js:   " + js.get(i) + "\n  java: " + ours);
            }
        }
        assertTrue(failures.isEmpty(), failures.size() + " of " + input.size() + " differ:\n"
            + String.join("\n", failures.subList(0, Math.min(3, failures.size()))));
        assertTrue(unchanged >= input.size() * 0.95, "only " + unchanged + " of " + input.size() + " unchanged");
    }
}
