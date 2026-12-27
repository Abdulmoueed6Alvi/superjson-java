package io.github.abdulmoueed6alvi.superjson;

import java.math.BigInteger;

/**
 * Map and Set keys that compare the way JavaScript's SameValueZero does:
 * strings, numbers, booleans, null, undefined and bigints by value (NaN
 * equals NaN, -0 equals 0); everything else by identity.
 */
final class Key {
    private final Object identity;
    private final String value;

    private Key(Object identity, String value) {
        this.identity = identity;
        this.value = value;
    }

    static Key of(Object o) {
        if (o == null) {
            return new Key(null, "null");
        }
        if (o instanceof String) {
            return new Key(null, "s" + o);
        }
        if (o instanceof Character) {
            return new Key(null, "s" + o);
        }
        if (o instanceof Boolean) {
            return new Key(null, o.toString());
        }
        if (o == Js.UNDEFINED) {
            return new Key(null, "undefined");
        }
        BigInteger big = Num.asBigint(o);
        if (big != null) {
            return new Key(null, "g" + big);
        }
        if (o instanceof Number) {
            double d = ((Number) o).doubleValue();
            return new Key(null, Double.isNaN(d) ? "nan" : "n" + Num.format(d == 0 ? 0.0 : d));
        }
        return new Key(o, null);
    }

    /** -0 becomes 0, as Map and Set store it. */
    static Object normalize(Object o) {
        if (o instanceof Double && (Double) o == 0) {
            return 0.0;
        }
        if (o instanceof Float && (Float) o == 0) {
            return 0.0f;
        }
        return o;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Key)) {
            return false;
        }
        Key k = (Key) o;
        return value != null ? value.equals(k.value) : k.value == null && identity == k.identity;
    }

    @Override
    public int hashCode() {
        return value != null ? value.hashCode() : System.identityHashCode(identity);
    }
}
