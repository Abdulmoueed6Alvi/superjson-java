package io.github.abdulmoueed6alvi.superjson;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** An ordered set with JavaScript Set semantics (values match as {@link JsMap} keys do). */
public final class JsSet implements Iterable<Object> {
    private final List<Object> items = new ArrayList<>();
    private final Map<Key, Integer> index = new LinkedHashMap<>();

    /** An empty set. */
    public JsSet() {
    }

    /** A set of these values, in order. */
    public static JsSet of(Object... values) {
        JsSet out = new JsSet();
        for (Object v : values) {
            out.add(v);
        }
        return out;
    }

    /** A set of a collection's values, in its iteration order. */
    public static JsSet from(Collection<?> values) {
        JsSet out = new JsSet();
        for (Object v : values) {
            out.add(v);
        }
        return out;
    }

    /** Adds a value unless it is there. */
    public JsSet add(Object value) {
        Object v = Key.normalize(value);
        Key id = Key.of(v);
        if (!index.containsKey(id)) {
            index.put(id, items.size());
            items.add(v);
        }
        return this;
    }

    /** @return whether the value is there */
    public boolean has(Object value) {
        return index.containsKey(Key.of(value));
    }

    /** @return whether the value was there */
    public boolean delete(Object value) {
        Integer at = index.remove(Key.of(value));
        if (at == null) {
            return false;
        }
        items.remove((int) at);
        List<Object> copy = new ArrayList<>(items);
        clear();
        for (Object o : copy) {
            add(o);
        }
        return true;
    }

    /** Removes every value. */
    public void clear() {
        items.clear();
        index.clear();
    }

    /** @return the number of values */
    public int size() {
        return items.size();
    }

    /** @return the values, in order */
    public List<Object> toList() {
        return new ArrayList<>(items);
    }

    @Override
    public Iterator<Object> iterator() {
        return new ArrayList<>(items).iterator();
    }

    /** The value at position n, as superjson's getNthKey (undefined one past the end). */
    Object nth(int n) {
        if (n > items.size() || n < 0) {
            throw new SuperJsonException("index out of bounds");
        }
        return n < items.size() ? items.get(n) : Js.UNDEFINED;
    }

    /** Replaces the value at position n, rebuilding the set, as superjson's setDeep does. */
    void replaceAt(int n, Object value) {
        List<Object> copy = new ArrayList<>(items);
        while (copy.size() <= n) {
            copy.add(Js.UNDEFINED);
        }
        copy.set(n, value);
        clear();
        for (Object o : copy) {
            add(o);
        }
    }

    @Override
    public String toString() {
        return "JsSet" + items;
    }
}
