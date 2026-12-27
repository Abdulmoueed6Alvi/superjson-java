package io.github.abdulmoueed6alvi.superjson;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/** Annotation paths ("a.b", with \. and \\ escapes) and superjson's deep get and set along them. */
final class Paths {
    private Paths() {
    }

    static String escapeKey(String key) {
        if (key.indexOf('\\') < 0 && key.indexOf('.') < 0) {
            return key;
        }
        return key.replace("\\", "\\\\").replace(".", "\\.");
    }

    static String stringify(List<String> path) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < path.size(); i++) {
            if (i > 0) {
                out.append('.');
            }
            out.append(escapeKey(path.get(i)));
        }
        return out.toString();
    }

    static List<String> parse(String text, boolean legacy) {
        List<String> result = new ArrayList<>();
        if (text.indexOf('\\') < 0) {
            int start = 0;
            while (true) {
                int dot = text.indexOf('.', start);
                if (dot < 0) {
                    result.add(text.substring(start));
                    return result;
                }
                result.add(text.substring(start, dot));
                start = dot + 1;
            }
        }
        StringBuilder segment = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            char next = i + 1 < text.length() ? text.charAt(i + 1) : 0;
            if (!legacy && c == '\\') {
                if (next == '\\') {
                    segment.append('\\');
                    i++;
                    continue;
                } else if (next != '.') {
                    throw new SuperJsonException("invalid path");
                }
            }
            if (c == '\\' && next == '.') {
                segment.append('.');
                i++;
                continue;
            }
            if (c == '.') {
                result.add(segment.toString());
                segment.setLength(0);
                continue;
            }
            segment.append(c);
        }
        result.add(segment.toString());
        return result;
    }

    static void validate(List<String> path) {
        for (String forbidden : new String[] {"__proto__", "prototype", "constructor"}) {
            if (path.contains(forbidden)) {
                throw new SuperJsonException(forbidden + " is not allowed as a property");
            }
        }
    }

    /** JavaScript's Number(string). */
    static double toNumber(String s) {
        String t = Num.trimJs(s);
        if (t.isEmpty()) {
            return 0;
        }
        if (t.equals("Infinity") || t.equals("+Infinity")) {
            return Double.POSITIVE_INFINITY;
        }
        if (t.equals("-Infinity")) {
            return Double.NEGATIVE_INFINITY;
        }
        try {
            if (t.matches("0[xX][0-9a-fA-F]+")) {
                return new java.math.BigInteger(t.substring(2), 16).doubleValue();
            }
            if (t.matches("0[oO][0-7]+")) {
                return new java.math.BigInteger(t.substring(2), 8).doubleValue();
            }
            if (t.matches("0[bB][01]+")) {
                return new java.math.BigInteger(t.substring(2), 2).doubleValue();
            }
            if (t.matches("[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?")) {
                return Double.parseDouble(t);
            }
        } catch (NumberFormatException e) {
            // NaN
        }
        return Double.NaN;
    }

    /** The row getNthKey reaches for +key: it steps while n > 0 (so NaN and negatives read row 0). */
    private static int nth(String key, int size) {
        double n = toNumber(key);
        if (n > size) {
            throw new SuperJsonException("index out of bounds");
        }
        if (!(n > 0)) {
            return 0;
        }
        return (int) Math.ceil(n);
    }

    private static Object arrayGet(List<?> list, String key) {
        double n = toNumber(key);
        if (n >= 0 && n == Math.rint(n) && n < list.size()) {
            return list.get((int) n);
        }
        return Js.UNDEFINED;
    }

    private static Object mapGet(Map<?, ?> map, String key) {
        return map.containsKey(key) ? map.get(key) : Js.UNDEFINED;
    }

    /** object[key] for any other object: an error's fields, a class's fields, a string's characters. */
    static Object property(Object obj, String key) {
        if (obj == null || obj == Js.UNDEFINED) {
            throw new SuperJsonException("Cannot read properties of " + (obj == null ? "null" : "undefined") + " (reading '" + key + "')");
        }
        if (obj instanceof JsError) {
            JsError e = (JsError) obj;
            switch (key) {
                case "name":
                    return e.name();
                case "message":
                    return e.getMessage();
                case "cause":
                    return e.hasCause() ? e.jsCause() : Js.UNDEFINED;
                case "stack":
                    return e.stack();
                default:
                    return e.props().containsKey(key) ? e.props().get(key) : Js.UNDEFINED;
            }
        }
        if (obj instanceof String) {
            String s = (String) obj;
            double n = toNumber(key);
            if (key.equals("length")) {
                return s.length();
            }
            return n >= 0 && n == Math.rint(n) && n < s.length() && !key.trim().isEmpty() ? String.valueOf(s.charAt((int) n)) : Js.UNDEFINED;
        }
        if (obj instanceof List || obj instanceof Map) {
            return obj instanceof List ? arrayGet((List<?>) obj, key) : mapGet((Map<?, ?>) obj, key);
        }
        if (obj instanceof Number || obj instanceof Boolean || obj instanceof Character) {
            return Js.UNDEFINED;
        }
        Object field = Reflect.field(obj, key);
        return field;
    }

    static Object get(Object obj, List<String> path) {
        validate(path);
        for (int i = 0; i < path.size(); i++) {
            String key = path.get(i);
            if (obj instanceof JsSet) {
                JsSet set = (JsSet) obj;
                obj = set.nth(nth(key, set.size()));
            } else if (obj instanceof JsMap) {
                JsMap map = (JsMap) obj;
                int row = nth(key, map.size());
                i++;
                boolean isKey = i < path.size() && toNumber(path.get(i)) == 0;
                Object k = map.nthKey(row);
                obj = isKey ? k : map.jsGet(k);
            } else {
                obj = property(obj, key);
            }
        }
        return obj;
    }

    /** Leaves the segments a write needs: the last key, or a Map's row and selector. Returns {parent, index}. */
    static Object[] walk(Object parent, List<String> path) {
        int i = 0;
        for (; i < path.size() - 1; i++) {
            String key = path.get(i);
            if (parent instanceof List) {
                parent = arrayGet((List<?>) parent, key);
            } else if (parent instanceof Map) {
                parent = mapGet((Map<?, ?>) parent, key);
            } else if (parent instanceof JsSet) {
                JsSet set = (JsSet) parent;
                parent = set.nth(nth(key, set.size()));
            } else if (parent instanceof JsMap) {
                if (i == path.size() - 2) {
                    break;
                }
                JsMap map = (JsMap) parent;
                int row = nth(key, map.size());
                i++;
                boolean isKey = toNumber(path.get(i)) == 0;
                Object k = map.nthKey(row);
                parent = isKey ? k : map.jsGet(k);
            }
        }
        return new Object[] {parent, i};
    }

    static Object[] walkDeep(Object obj, List<String> path) {
        validate(path);
        Object[] r = walk(obj, path);
        return new Object[] {r[0], new ArrayList<>(path.subList((Integer) r[1], path.size()))};
    }

    static boolean strictEquals(Object a, Object b) {
        if (a instanceof Number && b instanceof Number && !(a instanceof java.math.BigInteger) && !(b instanceof java.math.BigInteger)) {
            return ((Number) a).doubleValue() == ((Number) b).doubleValue();
        }
        if (a instanceof String && b instanceof String) {
            return a.equals(b);
        }
        if (a instanceof java.math.BigInteger && b instanceof java.math.BigInteger) {
            return a.equals(b);
        }
        return a == b;
    }

    @SuppressWarnings("unchecked")
    static Object set(Object obj, List<String> path, UnaryOperator<Object> mapper) {
        validate(path);
        if (path.isEmpty()) {
            return mapper.apply(obj);
        }
        Object parent = walk(obj, path)[0];
        String last = path.get(path.size() - 1);
        if (parent instanceof List) {
            List<Object> list = (List<Object>) parent;
            double n = toNumber(last);
            if (n >= 0 && n == Math.rint(n) && n < 4294967295.0) {
                int at = (int) n;
                Object old = at < list.size() ? list.get(at) : Js.UNDEFINED;
                Object v = mapper.apply(old);
                while (list.size() <= at) {
                    list.add(Js.UNDEFINED);
                }
                list.set(at, v);
            } else {
                mapper.apply(Js.UNDEFINED);
            }
        } else if (parent instanceof Map) {
            Map<String, Object> map = (Map<String, Object>) parent;
            map.put(last, mapper.apply(mapGet(map, last)));
        }
        if (parent instanceof JsSet) {
            JsSet set = (JsSet) parent;
            int at = nth(last, set.size());
            Object old = set.nth(at);
            Object v = mapper.apply(old);
            if (!strictEquals(old, v)) {
                set.replaceAt(at, v);
            }
        }
        if (parent instanceof JsMap) {
            JsMap map = (JsMap) parent;
            int row = nth(path.get(path.size() - 2), map.size());
            Object key = map.nthKey(row);
            if (toNumber(last) == 0) {
                Object newKey = mapper.apply(key);
                if (!strictEquals(newKey, key)) {
                    map.replaceKey(key, newKey);
                }
            } else {
                map.set(key, mapper.apply(map.jsGet(key)));
            }
        }
        return obj;
    }

    /** Fields of other objects, read reflectively (records through their accessors). */
    static final class Reflect {
        private Reflect() {
        }

        static Object field(Object obj, String key) {
            Class<?> c = obj.getClass();
            try {
                Method accessor = c.getMethod(key);
                if (isRecord(c)) {
                    return accessor.invoke(obj);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                // not a record component
            }
            for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
                try {
                    Field f = k.getDeclaredField(key);
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        continue;
                    }
                    f.setAccessible(true);
                    return f.get(obj);
                } catch (NoSuchFieldException e) {
                    // look in the superclass
                } catch (ReflectiveOperationException | RuntimeException e) {
                    return Js.UNDEFINED;
                }
            }
            return Js.UNDEFINED;
        }

        static boolean isRecord(Class<?> c) {
            try {
                return (Boolean) Class.class.getMethod("isRecord").invoke(c);
            } catch (ReflectiveOperationException e) {
                return false;
            }
        }
    }
}
