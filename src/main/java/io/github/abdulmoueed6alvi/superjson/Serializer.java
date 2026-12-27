package io.github.abdulmoueed6alvi.superjson;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigInteger;
import java.net.URI;
import java.net.URL;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * A superjson serializer with its own registered classes, symbols and custom
 * types, like a {@code new SuperJSON()} in JavaScript. {@link SuperJson}'s
 * static methods use a shared default instance.
 */
public final class Serializer {
    private final boolean dedupe;
    private final Map<Class<?>, String> classes = new LinkedHashMap<>();
    private final Map<String, Class<?>> classesByName = new HashMap<>();
    private final Map<Class<?>, List<String>> classProps = new HashMap<>();
    private final Map<Object, String> symbols = new IdentityHashMap<>();
    private final Map<String, Object> symbolsByName = new HashMap<>();
    private final Map<String, Custom> customs = new LinkedHashMap<>();
    private final List<String> allowedErrorProps = new ArrayList<>();

    /** A serializer without dedupe. */
    public Serializer() {
        this(false);
    }

    /**
     * @param dedupe write a value that appears several times once, with null
     *     in its other places (superjson's {@code dedupe} option)
     */
    public Serializer(boolean dedupe) {
        this.dedupe = dedupe;
    }

    /** @return whether this serializer dedupes */
    public boolean dedupe() {
        return dedupe;
    }

    private static final class Custom {
        final String name;
        final Predicate<Object> applicable;
        final Function<Object, Object> serialize;
        final Function<Object, Object> deserialize;

        Custom(String name, Predicate<Object> applicable, Function<Object, Object> serialize, Function<Object, Object> deserialize) {
            this.name = name;
            this.applicable = applicable;
            this.serialize = serialize;
            this.deserialize = deserialize;
        }
    }

    /** Sends instances of a class as {@code ["class", simpleName]} and rebuilds them on the way back. */
    public Serializer registerClass(Class<?> type) {
        return registerClass(type, type.getSimpleName(), null);
    }

    /** Sends instances of a class as {@code ["class", identifier]}. */
    public Serializer registerClass(Class<?> type, String identifier) {
        return registerClass(type, identifier, null);
    }

    /**
     * Sends instances of a class as {@code ["class", identifier]}, with only
     * these properties when {@code allowProps} is not null. The class needs a
     * no-argument constructor, or must be a record, to be rebuilt.
     */
    public Serializer registerClass(Class<?> type, String identifier, List<String> allowProps) {
        String id = identifier == null ? type.getSimpleName() : identifier;
        String old = classes.put(type, id);
        if (old != null) {
            classesByName.remove(old);
        }
        classesByName.put(id, type);
        if (allowProps != null) {
            classProps.put(type, new ArrayList<>(allowProps));
        }
        return this;
    }

    /** Sends a value (matched by identity) as {@code ["symbol", identifier]}. */
    public Serializer registerSymbol(Object value, String identifier) {
        String old = symbols.put(value, identifier);
        if (old != null) {
            symbolsByName.remove(old);
        }
        symbolsByName.put(identifier, value);
        return this;
    }

    /**
     * Adds a rule for values {@code applicable} accepts, sent as
     * {@code ["custom", name]}: {@code serialize} turns one into JSON-friendly
     * data and {@code deserialize} turns that back.
     */
    public Serializer registerCustom(String name, Predicate<Object> applicable, Function<Object, Object> serialize,
                                     Function<Object, Object> deserialize) {
        customs.put(name, new Custom(name, applicable, serialize, deserialize));
        return this;
    }

    /** Also sends these properties of errors (name and message always go). */
    public Serializer allowErrorProps(String... props) {
        allowedErrorProps.addAll(Arrays.asList(props));
        return this;
    }

    // ------------------------------------------------------------------ serialize

    private static class PathNode {
        final PathNode parent;
        final String key;

        PathNode(PathNode parent, String key) {
            this.parent = parent;
            this.key = key;
        }
    }

    private static final class Seen extends PathNode {
        List<PathNode> more;
        boolean done;
        Object value;
        Object annotations;

        Seen(PathNode parent, String key) {
            super(parent, key);
        }
    }

    private static final class Pending {
        final List<Object> indices = new ArrayList<>();
        final List<Object> rest = new ArrayList<>();
    }

    private static final class Ctx {
        final Map<Object, Seen> seen = new LinkedHashMap<>();
        Object annotations;
    }

    /** A Map key that compares by identity. */
    private static final class Identity {
        final Object value;

        Identity(Object value) {
            this.value = value;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Identity && ((Identity) o).value == value;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(value);
        }
    }

    private static final class Transformed {
        final Object value;
        final Object type;

        Transformed(Object value, Object type) {
            this.value = value;
            this.type = type;
        }
    }

    /**
     * Turns a value into superjson's {@code {"json": ..., "meta": ...}} form
     * (maps and lists ready for any JSON library).
     */
    public Map<String, Object> serialize(Object value) {
        Ctx ctx = new Ctx();
        Object json = walk(value, ctx, null, null);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("json", json);
        Map<String, Object> meta = new LinkedHashMap<>();
        Object annotations = toRecord(ctx.annotations);
        if (annotations != null) {
            meta.put("values", annotations);
        }
        Object equalities = equalityAnnotations(ctx);
        if (equalities != null) {
            meta.put("referentialEqualities", equalities);
        }
        if (!meta.isEmpty()) {
            meta.put("v", 1);
            result.put("meta", meta);
        }
        return result;
    }

    /** {@link #serialize} written as JSON: byte for byte what superjson's stringify writes. */
    public String stringify(Object value) {
        return JsonText.stringify(serialize(value));
    }

    private static boolean isBigint(Object o) {
        return Num.asBigint(o) != null;
    }

    private static boolean isNaN(Object o) {
        return (o instanceof Double && ((Double) o).isNaN()) || (o instanceof Float && ((Float) o).isNaN());
    }

    /** superjson's isPrimitive: NaN and bigints are not, registered symbols are. */
    private boolean isPrimitive(Object o) {
        if (o == null || o == Js.UNDEFINED || o instanceof Boolean || o instanceof String || o instanceof Character || o instanceof Enum) {
            return true;
        }
        if (o instanceof Number) {
            return !isBigint(o) && !isNaN(o);
        }
        return !symbols.isEmpty() && symbols.containsKey(o);
    }

    private static Object trackKey(Object o) {
        if (isNaN(o)) {
            return "nan";
        }
        BigInteger big = Num.asBigint(o);
        return big != null ? "g" + big : new Identity(o);
    }

    private static boolean stringKeys(Map<?, ?> map) {
        for (Object k : map.keySet()) {
            if (!(k instanceof CharSequence)) {
                return false;
            }
        }
        return true;
    }

    private boolean isPlainContainer(Object o) {
        if (o instanceof Map && !(o instanceof JsMap)) {
            return stringKeys((Map<?, ?>) o);
        }
        if (o instanceof List || (o != null && o.getClass().isArray())) {
            return true;
        }
        if (o instanceof Collection && !(o instanceof Set)) {
            return true;
        }
        return o != null && Paths.Reflect.isRecord(o.getClass()) && !classes.containsKey(o.getClass());
    }

    private boolean isDeep(Object o) {
        return isPlainContainer(o) || o instanceof JsMap || o instanceof Map || o instanceof JsSet || o instanceof Set
            || o instanceof Throwable || (o != null && classes.containsKey(o.getClass()));
    }

    private Transformed transformRegistered(Object value) {
        if (value == null) {
            return null;
        }
        String classId = classes.isEmpty() ? null : classes.get(value.getClass());
        if (classId != null) {
            return new Transformed(objectFields(value, classProps.get(value.getClass())), Arrays.asList("class", classId));
        }
        if (!symbols.isEmpty() && symbols.containsKey(value)) {
            Object description = value instanceof JsSymbol && ((JsSymbol) value).description() != null
                ? ((JsSymbol) value).description() : Js.UNDEFINED;
            return new Transformed(description, Arrays.asList("symbol", symbols.get(value)));
        }
        for (Custom c : customs.values()) {
            if (c.applicable.test(value)) {
                return new Transformed(c.serialize.apply(value), Arrays.asList("custom", c.name));
            }
        }
        return null;
    }

    private Transformed transformValue(Object value) {
        Transformed registered = transformRegistered(value);
        if (registered != null) {
            return registered;
        }
        if (value == Js.UNDEFINED) {
            return new Transformed(null, "undefined");
        }
        BigInteger big = Num.asBigint(value);
        if (big != null) {
            return new Transformed(big.toString(), "bigint");
        }
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (Double.isNaN(d)) {
                return new Transformed("NaN", "number");
            }
            if (Double.isInfinite(d)) {
                return new Transformed(d > 0 ? "Infinity" : "-Infinity", "number");
            }
            if (d == 0 && 1 / d < 0) {
                return new Transformed("-0", "number");
            }
            return null;
        }
        if (value == null || value instanceof String || value instanceof Boolean || value instanceof Character) {
            return null;
        }
        if (value instanceof TypedArray) {
            TypedArray t = (TypedArray) value;
            List<Object> out = new ArrayList<>();
            for (Object n : t.values()) {
                if (n instanceof BigInteger) {
                    out.add(n.toString());
                } else {
                    Transformed special = n instanceof Double ? transformValue(n) : null;
                    out.add(special != null ? special.value : n);
                }
            }
            return new Transformed(out, Arrays.asList("typed-array", t.kind()));
        }
        Long ms = epochMillis(value);
        if (ms != null) {
            return new Transformed(isoString(ms), "Date");
        }
        if (value instanceof Throwable) {
            return new Transformed(errorToPlain((Throwable) value), "Error");
        }
        if (value instanceof JsRegExp || value instanceof Pattern) {
            JsRegExp r = value instanceof Pattern ? JsRegExp.from((Pattern) value) : (JsRegExp) value;
            return new Transformed(r.toString(), "regexp");
        }
        if (value instanceof JsSet) {
            return new Transformed(((JsSet) value).toList(), "set");
        }
        if (value instanceof Set) {
            return new Transformed(new ArrayList<>((Set<?>) value), "set");
        }
        if (value instanceof JsMap || value instanceof Map) {
            List<Object> entries = new ArrayList<>();
            if (value instanceof JsMap) {
                for (Map.Entry<Object, Object> e : (JsMap) value) {
                    entries.add(new ArrayList<>(Arrays.asList(e.getKey(), e.getValue())));
                }
            } else {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) value).entrySet()) {
                    entries.add(new ArrayList<>(Arrays.asList(e.getKey(), e.getValue())));
                }
            }
            return new Transformed(entries, "map");
        }
        if (value instanceof JsUrl || value instanceof URI || value instanceof URL) {
            return new Transformed(value.toString(), "URL");
        }
        return null;
    }

    private static Long epochMillis(Object v) {
        if (v instanceof Instant) {
            return Dates.toMs((Instant) v);
        }
        if (v instanceof Date) {
            return ((Date) v).getTime();
        }
        if (v instanceof OffsetDateTime) {
            return Dates.toMs(((OffsetDateTime) v).toInstant());
        }
        if (v instanceof ZonedDateTime) {
            return Dates.toMs(((ZonedDateTime) v).toInstant());
        }
        return null;
    }

    /** Date.prototype.toISOString, as superjson writes dates. */
    private static String isoString(long ms) {
        return Dates.toIso(ms);
    }

    private Map<String, Object> errorToPlain(Throwable error) {
        Map<String, Object> base = new LinkedHashMap<>();
        if (error instanceof JsError) {
            JsError e = (JsError) error;
            base.put("name", e.name());
            base.put("message", e.getMessage());
            if (e.hasCause()) {
                base.put("cause", e.jsCause());
            }
        } else {
            base.put("name", error.getClass().getSimpleName());
            base.put("message", error.getMessage() == null ? "" : error.getMessage());
            if (error.getCause() != null) {
                base.put("cause", error.getCause());
            }
        }
        for (String prop : allowedErrorProps) {
            base.put(prop, error instanceof JsError ? Paths.property(error, prop) : beanProperty(error, prop));
        }
        return base;
    }

    private static Object beanProperty(Object obj, String prop) {
        String getter = "get" + Character.toUpperCase(prop.charAt(0)) + prop.substring(1);
        for (String name : new String[] {prop, getter}) {
            try {
                Method m = obj.getClass().getMethod(name);
                if (m.getParameterCount() == 0) {
                    return m.invoke(obj);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                // try the next
            }
        }
        return Paths.Reflect.field(obj, prop);
    }

    /** A class's own properties: record components, or instance fields (superclass first). */
    static Map<String, Object> objectFields(Object value, List<String> allowProps) {
        Map<String, Object> fields = new LinkedHashMap<>();
        Class<?> c = value.getClass();
        if (Paths.Reflect.isRecord(c)) {
            try {
                Object[] components = (Object[]) Class.class.getMethod("getRecordComponents").invoke(c);
                for (Object comp : components) {
                    String name = (String) comp.getClass().getMethod("getName").invoke(comp);
                    Method accessor = (Method) comp.getClass().getMethod("getAccessor").invoke(comp);
                    accessor.setAccessible(true);
                    fields.put(name, accessor.invoke(value));
                }
            } catch (ReflectiveOperationException e) {
                throw new SuperJsonException("cannot read record " + c.getName(), e);
            }
        } else {
            List<Class<?>> chain = new ArrayList<>();
            for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
                chain.add(0, k);
            }
            for (Class<?> k : chain) {
                for (Field f : k.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || Modifier.isTransient(f.getModifiers()) || f.isSynthetic()) {
                        continue;
                    }
                    try {
                        f.setAccessible(true);
                        fields.put(f.getName(), f.get(value));
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        throw new SuperJsonException("cannot read field " + f.getName() + " of " + c.getName(), e);
                    }
                }
            }
        }
        if (allowProps == null) {
            return fields;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (String p : allowProps) {
            out.put(p, fields.containsKey(p) ? fields.get(p) : Js.UNDEFINED);
        }
        return out;
    }

    private static boolean isArrayIndex(String key) {
        int n = key.length();
        if (n == 0 || n > 10) {
            return false;
        }
        for (int i = 0; i < n; i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        if (key.charAt(0) == '0') {
            return n == 1;
        }
        return n < 10 || Long.parseLong(key) < 4294967295L;
    }

    private static Map<String, Object> materialize(Pending pending, String prefix, Map<String, Object> out) {
        for (int i = 0; i < pending.indices.size(); i += 2) {
            out.put(prefix + pending.indices.get(i), pending.indices.get(i + 1));
        }
        for (int i = 0; i < pending.rest.size(); i += 2) {
            Object value = pending.rest.get(i + 1);
            if (value instanceof Pending) {
                materialize((Pending) value, prefix + pending.rest.get(i), out);
            } else {
                out.put(prefix + pending.rest.get(i), value);
            }
        }
        return out;
    }

    private static Object toRecord(Object annotations) {
        return annotations instanceof Pending ? materialize((Pending) annotations, "", new LinkedHashMap<>()) : annotations;
    }

    private static List<String> toPath(PathNode node) {
        List<String> path = new ArrayList<>();
        for (; node != null; node = node.parent) {
            if (node.key != null) {
                path.add(node.key);
            }
        }
        Collections.reverse(path);
        return path;
    }

    private static Object finish(Ctx ctx, Seen seen, Object value, Object annotations) {
        if (seen != null) {
            seen.done = true;
            seen.value = value;
            seen.annotations = annotations;
        }
        ctx.annotations = annotations;
        return value;
    }

    private Object leaf(Object object, Ctx ctx, Seen seen) {
        Transformed t = transformValue(object);
        if (t != null) {
            return finish(ctx, seen, t.value, Collections.singletonList(t.type));
        }
        if (object == null || object instanceof Boolean || object instanceof String || object instanceof Number) {
            return finish(ctx, seen, object, null);
        }
        if (object instanceof Character || object instanceof Enum) {
            return finish(ctx, seen, object instanceof Enum ? ((Enum<?>) object).name() : object.toString(), null);
        }
        if (object instanceof JsDate) {
            return finish(ctx, seen, null, null); // an invalid date: JSON.stringify writes null
        }
        throw new SuperJsonException(object.getClass().getName() + " cannot be serialized; register it with registerClass or registerCustom");
    }

    /** The (key, value) pairs of a container to walk, in JavaScript's order, and whether it is an array. */
    private static Object[] itemsOf(Object transformed) {
        List<String> keys = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        boolean isArray = false;
        if (transformed instanceof List || transformed.getClass().isArray() || (transformed instanceof Collection && !(transformed instanceof Set))) {
            isArray = true;
            List<Object> list = new ArrayList<>();
            if (transformed instanceof Collection) {
                list.addAll((Collection<?>) transformed);
            } else {
                int n = java.lang.reflect.Array.getLength(transformed);
                for (int i = 0; i < n; i++) {
                    list.add(java.lang.reflect.Array.get(transformed, i));
                }
            }
            for (int i = 0; i < list.size(); i++) {
                keys.add(Integer.toString(i));
                values.add(list.get(i));
            }
        } else if (transformed instanceof Map) {
            Map<String, Object> byName = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : ((Map<?, ?>) transformed).entrySet()) {
                byName.put(String.valueOf(e.getKey()), e.getValue());
            }
            for (String k : JsonText.order(byName.keySet())) {
                keys.add(k);
                values.add(byName.get(k));
            }
        } else if (transformed instanceof String) {
            String s = (String) transformed;
            for (int i = 0; i < s.length(); i++) {
                keys.add(Integer.toString(i));
                values.add(String.valueOf(s.charAt(i)));
            }
        } else if (Paths.Reflect.isRecord(transformed.getClass())) {
            Map<String, Object> fields = objectFields(transformed, null);
            for (String k : JsonText.order(fields.keySet())) {
                keys.add(k);
                values.add(fields.get(k));
            }
        }
        return new Object[] {keys, values, isArray};
    }

    @SuppressWarnings("unchecked")
    private Object walk(Object object, Ctx ctx, PathNode parent, String key) {
        boolean primitive = isPrimitive(object);
        Seen seen = null;
        if (!primitive) {
            Object id = trackKey(object);
            seen = ctx.seen.get(id);
            if (seen != null) {
                if (seen.more == null) {
                    seen.more = new ArrayList<>();
                }
                seen.more.add(new PathNode(parent, key));
                if (seen.done) {
                    if (dedupe) {
                        ctx.annotations = null;
                        return null;
                    }
                    ctx.annotations = seen.annotations;
                    return seen.value;
                }
                ctx.annotations = null;
                return isDeep(object) ? null : leaf(object, ctx, seen);
            }
            seen = new Seen(parent, key);
            ctx.seen.put(id, seen);
            parent = seen;
        }
        boolean plainContainer = !primitive && isPlainContainer(object);
        if (!plainContainer && !isDeep(object)) {
            return leaf(object, ctx, seen);
        }
        Transformed result = plainContainer ? transformRegistered(object) : transformValue(object);
        Object transformed = result == null || result.value == null || result.value == Js.UNDEFINED ? object : result.value;
        Object[] items = itemsOf(transformed);
        List<String> keys = (List<String>) items[0];
        List<Object> values = (List<Object>) items[1];
        boolean isArray = (Boolean) items[2];
        List<Object> outList = isArray ? new ArrayList<>() : null;
        Map<String, Object> outMap = isArray ? null : new LinkedHashMap<>();
        Pending inner = null;
        for (int i = 0; i < keys.size(); i++) {
            String index = keys.get(i);
            if (index.equals("__proto__") || index.equals("constructor") || index.equals("prototype")) {
                throw new SuperJsonException("Detected property " + index
                    + ". This is a prototype pollution risk, please remove it from your object.");
            }
            Object walked = walk(values.get(i), ctx, parent, index);
            if (isArray) {
                outList.add(walked);
            } else {
                outMap.put(index, walked);
            }
            Object child = ctx.annotations;
            if (child != null) {
                if (inner == null) {
                    inner = new Pending();
                }
                String escaped = Paths.escapeKey(index);
                if (child instanceof Pending) {
                    inner.rest.add(escaped + ".");
                    inner.rest.add(child);
                } else if (isArrayIndex(escaped)) {
                    inner.indices.add(escaped);
                    inner.indices.add(child);
                } else {
                    inner.rest.add(escaped);
                    inner.rest.add(child);
                }
            }
        }
        Object annotations;
        if (inner != null) {
            annotations = result != null ? Arrays.asList(result.type, materialize(inner, "", new LinkedHashMap<>())) : inner;
        } else {
            annotations = result != null ? Collections.singletonList(result.type) : null;
        }
        return finish(ctx, seen, isArray ? outList : outMap, annotations);
    }

    private Object equalityAnnotations(Ctx ctx) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<String> root = null;
        for (Seen seen : ctx.seen.values()) {
            if (seen.more == null) {
                continue;
            }
            List<List<String>> paths = new ArrayList<>();
            paths.add(toPath(seen));
            for (PathNode node : seen.more) {
                paths.add(toPath(node));
            }
            if (paths.size() <= 1) {
                continue;
            }
            if (!dedupe) {
                paths.sort((a, b) -> a.size() - b.size());
            }
            List<String> representative = paths.get(0);
            List<String> identical = new ArrayList<>();
            for (List<String> p : paths.subList(1, paths.size())) {
                identical.add(Paths.stringify(p));
            }
            if (representative.isEmpty()) {
                root = identical;
            } else {
                result.put(Paths.stringify(representative), identical);
            }
        }
        if (root != null) {
            return result.isEmpty() ? Collections.singletonList(root) : Arrays.asList(root, result);
        }
        return result.isEmpty() ? null : result;
    }

    // ---------------------------------------------------------------- deserialize

    /**
     * Rebuilds a value from a {@code {"json": ..., "meta": ...}} payload (maps
     * and lists, as any JSON library reads them). The payload is copied first.
     */
    public Object deserialize(Map<?, ?> payload) {
        return deserialize(payload, false);
    }

    /** As {@link #deserialize(Map)}, changing the payload's own maps and lists when {@code inPlace}. */
    public Object deserialize(Map<?, ?> payload, boolean inPlace) {
        Object plain = payload.get("json");
        Object meta = payload.get("meta");
        Object result = inPlace ? plain : copy(plain);
        if (meta instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) meta;
            Object v = m.get("v");
            boolean legacy = !(v instanceof Number) || ((Number) v).doubleValue() < 1;
            Object values = m.get("values");
            if (truthy(values)) {
                result = applyValues(result, values, legacy);
            }
            Object equalities = m.get("referentialEqualities");
            if (truthy(equalities)) {
                result = applyEqualities(result, equalities, legacy);
            }
        }
        return result;
    }

    private static boolean truthy(Object v) {
        if (v == null || v == Js.UNDEFINED || Boolean.FALSE.equals(v)) {
            return false;
        }
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            return d != 0 && !Double.isNaN(d);
        }
        return !(v instanceof String) || !((String) v).isEmpty();
    }

    /** Reads a JSON string written by superjson's stringify. */
    @SuppressWarnings("unchecked")
    public Object parse(String text) {
        Object parsed = JsonText.parse(text);
        if (!(parsed instanceof Map)) {
            throw new SuperJsonException("not a superjson payload");
        }
        return deserialize((Map<String, Object>) parsed, true);
    }

    private static Object copy(Object target) {
        if (target instanceof List) {
            List<Object> out = new ArrayList<>();
            for (Object o : (List<?>) target) {
                out.add(copy(o));
            }
            return out;
        }
        if (target instanceof Map && stringKeys((Map<?, ?>) target)) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : ((Map<?, ?>) target).entrySet()) {
                if (!"__proto__".equals(e.getKey().toString())) {
                    out.put(e.getKey().toString(), copy(e.getValue()));
                }
            }
            return out;
        }
        return target;
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    private Object applyValues(Object plain, Object annotations, boolean legacy) {
        return apply(plain, new ArrayList<>(), annotations, null, legacy);
    }

    @SuppressWarnings("unchecked")
    private Object apply(Object node, List<String> path, Object tree, RuntimeException error, boolean legacy) {
        if (!truthy(tree)) {
            return node;
        }
        Object children = tree instanceof List ? (((List<?>) tree).size() > 1 ? ((List<?>) tree).get(1) : null) : tree;
        if (truthy(children) && children instanceof Map) {
            Object parent = null;
            List<String> rest = new ArrayList<>();
            if (error == null) {
                try {
                    Object[] walked = Paths.walkDeep(node, path);
                    parent = walked[0];
                    rest = (List<String>) walked[1];
                } catch (RuntimeException e) {
                    error = e;
                }
            }
            Map<String, Object> byName = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : ((Map<?, ?>) children).entrySet()) {
                byName.put(String.valueOf(e.getKey()), e.getValue());
            }
            for (String k : JsonText.order(byName.keySet())) {
                apply(parent, concat(rest, Paths.parse(k, legacy)), byName.get(k), error, legacy);
            }
        }
        if (!(tree instanceof List)) {
            return node;
        }
        if (error != null) {
            throw error;
        }
        Object type = ((List<?>) tree).isEmpty() ? Js.UNDEFINED : ((List<?>) tree).get(0);
        return Paths.set(node, path, v -> untransform(v, type));
    }

    @SuppressWarnings("unchecked")
    private Object applyEqualities(Object plain, Object annotations, boolean legacy) {
        Object[] box = {plain};
        if (annotations instanceof List) {
            List<?> list = (List<?>) annotations;
            Object root = list.isEmpty() ? null : list.get(0);
            Object other = list.size() > 1 ? list.get(1) : null;
            if (root instanceof List) {
                for (Object p : (List<?>) root) {
                    Object current = box[0];
                    box[0] = Paths.set(box[0], Paths.parse(String.valueOf(p), legacy), v -> current);
                }
            }
            if (other instanceof Map) {
                applyRecord(box, (Map<?, ?>) other, legacy);
            }
        } else if (annotations instanceof Map) {
            applyRecord(box, (Map<?, ?>) annotations, legacy);
        }
        return box[0];
    }

    private static void applyRecord(Object[] box, Map<?, ?> record, boolean legacy) {
        Map<String, Object> byName = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : record.entrySet()) {
            byName.put(String.valueOf(e.getKey()), e.getValue());
        }
        for (String path : JsonText.order(byName.keySet())) {
            Object target = Paths.get(box[0], Paths.parse(path, legacy));
            Object identical = byName.get(path);
            if (identical instanceof List) {
                for (Object other : (List<?>) identical) {
                    box[0] = Paths.set(box[0], Paths.parse(String.valueOf(other), legacy), v -> target);
                }
            }
        }
    }

    private static String typeText(Object type) {
        if (type instanceof List) {
            List<String> parts = new ArrayList<>();
            for (Object o : (List<?>) type) {
                parts.add(String.valueOf(o));
            }
            return String.join(",", parts);
        }
        return String.valueOf(type);
    }

    private Object untransform(Object json, Object type) {
        if (type instanceof List) {
            List<?> t = (List<?>) type;
            String kind = t.isEmpty() ? "" : String.valueOf(t.get(0));
            String name = t.size() > 1 ? String.valueOf(t.get(1)) : "undefined";
            switch (kind) {
                case "symbol": {
                    Object value = symbolsByName.get(name);
                    if (value == null) {
                        throw new SuperJsonException("Trying to deserialize unknown symbol");
                    }
                    return value;
                }
                case "class": {
                    Class<?> c = classesByName.get(name);
                    if (c == null) {
                        throw new SuperJsonException("Trying to deserialize unknown class '" + name
                            + "' - check https://github.com/blitz-js/superjson/issues/116#issuecomment-773996564");
                    }
                    return build(c, json);
                }
                case "custom": {
                    Custom c = customs.get(name);
                    if (c == null) {
                        throw new SuperJsonException("Trying to deserialize unknown custom value");
                    }
                    return c.deserialize.apply(json);
                }
                case "typed-array":
                    return typedArrayIn(json, name);
                default:
                    throw new SuperJsonException("Unknown transformation: " + typeText(type));
            }
        }
        String annotation = String.valueOf(type);
        switch (annotation) {
            case "undefined":
                return Js.UNDEFINED;
            case "bigint":
                return Num.bigint(json == null ? Js.UNDEFINED : json);
            case "Date":
                return Dates.fromJs(json);
            case "Error":
                return plainToError(json);
            case "regexp":
                if (!(json instanceof String)) {
                    throw new SuperJsonException("regex.slice is not a function");
                }
                try {
                    return JsRegExp.parse((String) json);
                } catch (IllegalArgumentException e) {
                    throw new SuperJsonException(e.getMessage(), e);
                }
            case "set":
                if (!(json instanceof List)) {
                    throw new SuperJsonException("object is not iterable");
                }
                return JsSet.from((List<?>) json);
            case "map": {
                if (!(json instanceof List)) {
                    throw new SuperJsonException("object is not iterable");
                }
                JsMap map = new JsMap();
                for (Object entry : (List<?>) json) {
                    if (!(entry instanceof List)) {
                        throw new SuperJsonException("Iterator value " + entry + " is not an entry object");
                    }
                    List<?> pair = (List<?>) entry;
                    map.set(pair.isEmpty() ? Js.UNDEFINED : pair.get(0), pair.size() > 1 ? pair.get(1) : Js.UNDEFINED);
                }
                return map;
            }
            case "number":
                return jsNumber(json);
            case "URL": {
                String href = json == null ? "null" : String.valueOf(json);
                if (!href.matches("(?s)[a-zA-Z][a-zA-Z0-9+.-]*:.*")) {
                    throw new SuperJsonException("Invalid URL");
                }
                return new JsUrl(href);
            }
            default:
                throw new SuperJsonException("Unknown transformation: " + annotation);
        }
    }

    /** Number(value), as superjson rebuilds NaN, Infinity and -0. */
    private static Object jsNumber(Object v) {
        if (v instanceof Number && !(v instanceof BigInteger)) {
            return v;
        }
        if (v == null || Boolean.FALSE.equals(v)) {
            return 0;
        }
        if (Boolean.TRUE.equals(v)) {
            return 1;
        }
        if (v instanceof String) {
            String t = Num.trimJs((String) v);
            if (t.equals("-0")) {
                return -0.0;
            }
            return Num.normalize(Paths.toNumber(t));
        }
        return Double.NaN;
    }

    private Object plainToError(Object json) {
        Map<?, ?> v = json instanceof Map ? (Map<?, ?>) json : Collections.emptyMap();
        Object message = v.containsKey("message") ? v.get("message") : Js.UNDEFINED;
        String text = message == Js.UNDEFINED ? "" : jsString(message);
        Object name = v.containsKey("name") ? v.get("name") : Js.UNDEFINED;
        Map<String, Object> props = new LinkedHashMap<>();
        Object stack = v.containsKey("stack") ? v.get("stack") : Js.UNDEFINED;
        for (String prop : allowedErrorProps) {
            if (prop.equals("stack")) {
                continue;
            }
            props.put(prop, v.containsKey(prop) ? v.get(prop) : Js.UNDEFINED);
        }
        String nameText = name == Js.UNDEFINED ? "undefined" : jsString(name);
        if (v.containsKey("cause")) {
            return new JsError(nameText, text, true, v.get("cause"), stack, props);
        }
        return new JsError(nameText, text, false, null, stack, props);
    }

    private static String jsString(Object v) {
        if (v == null) {
            return "null";
        }
        if (v instanceof Number && !(v instanceof BigInteger)) {
            return Num.format((Number) v);
        }
        return String.valueOf(v);
    }

    private static TypedArray typedArrayIn(Object json, String kind) {
        if (!TypedArray.KINDS.contains(kind)) {
            throw new SuperJsonException("Trying to deserialize unknown typed array");
        }
        if (!(json instanceof List)) {
            throw new SuperJsonException("v.map is not a function");
        }
        List<Object> values = new ArrayList<>();
        for (Object n : (List<?>) json) {
            if (kind.startsWith("Big")) {
                values.add(Num.bigint(n));
            } else if ("NaN".equals(n)) {
                values.add(Double.NaN);
            } else if ("Infinity".equals(n)) {
                values.add(Double.POSITIVE_INFINITY);
            } else if ("-Infinity".equals(n)) {
                values.add(Double.NEGATIVE_INFINITY);
            } else if ("-0".equals(n)) {
                values.add(-0.0);
            } else if (n instanceof String) {
                values.add(Paths.toNumber((String) n));
            } else if (n == null) {
                values.add(0);
            } else if (n instanceof Boolean) {
                values.add((Boolean) n ? 1 : 0);
            } else {
                values.add(n);
            }
        }
        return new TypedArray(kind, values);
    }

    /** Object.assign(Object.create(Class.prototype), fields): a record through its constructor, else a no-argument constructor and fields. */
    private static Object build(Class<?> c, Object json) {
        Map<?, ?> fields = json instanceof Map ? (Map<?, ?>) json : Collections.emptyMap();
        try {
            if (Paths.Reflect.isRecord(c)) {
                Object[] components = (Object[]) Class.class.getMethod("getRecordComponents").invoke(c);
                Class<?>[] types = new Class<?>[components.length];
                Object[] args = new Object[components.length];
                for (int i = 0; i < components.length; i++) {
                    types[i] = (Class<?>) components[i].getClass().getMethod("getType").invoke(components[i]);
                    String name = (String) components[i].getClass().getMethod("getName").invoke(components[i]);
                    args[i] = convert(fields.get(name), types[i]);
                }
                Constructor<?> ctor = c.getDeclaredConstructor(types);
                ctor.setAccessible(true);
                return ctor.newInstance(args);
            }
            Constructor<?> ctor = c.getDeclaredConstructor();
            ctor.setAccessible(true);
            Object instance = ctor.newInstance();
            for (Map.Entry<?, ?> e : fields.entrySet()) {
                Field f = findField(c, String.valueOf(e.getKey()));
                if (f != null) {
                    f.setAccessible(true);
                    f.set(instance, convert(e.getValue(), f.getType()));
                }
            }
            return instance;
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new SuperJsonException("cannot rebuild " + c.getName() + ": " + e.getMessage(), e);
        }
    }

    private static Field findField(Class<?> c, String name) {
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                if (!Modifier.isStatic(f.getModifiers())) {
                    return f;
                }
            } catch (NoSuchFieldException e) {
                // look further up
            }
        }
        return null;
    }

    private static Object convert(Object v, Class<?> type) {
        if (v == Js.UNDEFINED) {
            v = null;
        }
        if (v == null) {
            if (type == boolean.class) {
                return false;
            }
            if (type == char.class) {
                return '\0';
            }
            if (type.isPrimitive()) {
                return convert(0, type);
            }
            return null;
        }
        if (v instanceof Number && !(v instanceof BigInteger)) {
            Number n = (Number) v;
            if (type == int.class || type == Integer.class) {
                return n.intValue();
            }
            if (type == long.class || type == Long.class) {
                return n.longValue();
            }
            if (type == double.class || type == Double.class) {
                return n.doubleValue();
            }
            if (type == float.class || type == Float.class) {
                return n.floatValue();
            }
            if (type == short.class || type == Short.class) {
                return n.shortValue();
            }
            if (type == byte.class || type == Byte.class) {
                return n.byteValue();
            }
            if (type == BigInteger.class) {
                return BigInteger.valueOf(n.longValue());
            }
        }
        if (v instanceof BigInteger) {
            if (type == long.class || type == Long.class) {
                return ((BigInteger) v).longValue();
            }
            if (type == int.class || type == Integer.class) {
                return ((BigInteger) v).intValue();
            }
        }
        if (v instanceof String && (type == char.class || type == Character.class) && ((String) v).length() == 1) {
            return ((String) v).charAt(0);
        }
        if (v instanceof String && type.isEnum()) {
            for (Object constant : type.getEnumConstants()) {
                if (((Enum<?>) constant).name().equals(v)) {
                    return constant;
                }
            }
        }
        return v;
    }
}
