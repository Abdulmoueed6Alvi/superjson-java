package io.github.abdulmoueed6alvi.superjson;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An ordered map with JavaScript Map semantics: keys may be any value.
 * Strings, numbers, booleans, null, {@link Js#UNDEFINED} and bigints match by
 * value (NaN matches NaN, -0 matches 0, 1 matches 1.0); everything else,
 * lists and maps included, matches by identity, as in JavaScript.
 */
public final class JsMap implements Iterable<Map.Entry<Object, Object>> {
    private final List<Object> keys = new ArrayList<>();
    private final List<Object> values = new ArrayList<>();
    private final Map<Key, Integer> index = new LinkedHashMap<>();

    /** An empty map. */
    public JsMap() {
    }

    /** A map with the entries of a Java map, in its iteration order. */
    public static JsMap from(Map<?, ?> map) {
        JsMap out = new JsMap();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            out.set(e.getKey(), e.getValue());
        }
        return out;
    }

    /** Sets a key, keeping its first place if it was there. */
    public JsMap set(Object key, Object value) {
        Object k = Key.normalize(key);
        Key id = Key.of(k);
        Integer at = index.get(id);
        if (at != null) {
            values.set(at, value);
        } else {
            index.put(id, keys.size());
            keys.add(k);
            values.add(value);
        }
        return this;
    }

    /** @return the value, or null when the key is missing */
    public Object get(Object key) {
        Integer at = index.get(Key.of(key));
        return at == null ? null : values.get(at);
    }

    /** @return the value, or {@link Js#UNDEFINED} when the key is missing, as JavaScript's get */
    Object jsGet(Object key) {
        Integer at = index.get(Key.of(key));
        return at == null ? Js.UNDEFINED : values.get(at);
    }

    /** @return whether the key is there */
    public boolean has(Object key) {
        return index.containsKey(Key.of(key));
    }

    /** @return whether the key was there */
    public boolean delete(Object key) {
        Integer at = index.remove(Key.of(key));
        if (at == null) {
            return false;
        }
        keys.remove((int) at);
        values.remove((int) at);
        rebuild();
        return true;
    }

    /** Removes every entry. */
    public void clear() {
        keys.clear();
        values.clear();
        index.clear();
    }

    /** @return the number of entries */
    public int size() {
        return keys.size();
    }

    /** @return the keys, in order */
    public List<Object> keys() {
        return new ArrayList<>(keys);
    }

    /** @return the values, in order */
    public List<Object> values() {
        return new ArrayList<>(values);
    }

    /** @return the entries as a Java LinkedHashMap (keys then compare with equals) */
    public Map<Object, Object> toMap() {
        Map<Object, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            out.put(keys.get(i), values.get(i));
        }
        return out;
    }

    @Override
    public Iterator<Map.Entry<Object, Object>> iterator() {
        List<Map.Entry<Object, Object>> out = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++) {
            out.add(new AbstractMap.SimpleImmutableEntry<>(keys.get(i), values.get(i)));
        }
        return out.iterator();
    }

    private void rebuild() {
        index.clear();
        for (int i = 0; i < keys.size(); i++) {
            index.put(Key.of(keys.get(i)), i);
        }
    }

    /** The key of row n, as superjson's getNthKey (undefined one past the end). */
    Object nthKey(int n) {
        if (n > keys.size() || n < 0) {
            throw new SuperJsonException("index out of bounds");
        }
        return n < keys.size() ? keys.get(n) : Js.UNDEFINED;
    }

    /** Replaces one key, keeping the order, as superjson's setDeep does. */
    void replaceKey(Object oldKey, Object newKey) {
        List<Object> ks = new ArrayList<>(keys);
        List<Object> vs = new ArrayList<>(values);
        clear();
        for (int i = 0; i < ks.size(); i++) {
            set(ks.get(i) == oldKey ? newKey : ks.get(i), vs.get(i));
        }
    }

    @Override
    public String toString() {
        return "JsMap" + toMap();
    }
}
