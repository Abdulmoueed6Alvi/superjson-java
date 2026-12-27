package io.github.abdulmoueed6alvi.superjson;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A JavaScript typed array, as superjson sends it: its kind (such as
 * {@code Float32Array}) and its values. Values are stored the way the typed
 * array would hold them: integers wrap or clamp to the kind's range,
 * Float32Array values are rounded to float precision, and the 64-bit kinds
 * hold BigIntegers.
 */
public final class TypedArray {
    /** The kinds superjson sends (DataView is not one). */
    public static final List<String> KINDS = Collections.unmodifiableList(Arrays.asList("Int8Array", "Uint8Array",
        "Uint8ClampedArray", "Int16Array", "Uint16Array", "Int32Array", "Uint32Array", "Float32Array", "Float64Array",
        "BigInt64Array", "BigUint64Array"));

    private static final BigInteger TWO_64 = BigInteger.ONE.shiftLeft(64);
    private static final BigInteger TWO_63 = BigInteger.ONE.shiftLeft(63);

    private final String kind;
    private final List<Object> values;

    /**
     * @param kind such as {@code Float32Array}
     * @param values numbers (BigIntegers or longs for the 64-bit kinds)
     */
    public TypedArray(String kind, List<?> values) {
        if (!KINDS.contains(kind)) {
            throw new IllegalArgumentException("unknown typed array kind: " + kind);
        }
        this.kind = kind;
        List<Object> out = new ArrayList<>(values.size());
        for (Object v : values) {
            out.add(coerce(kind, v));
        }
        this.values = Collections.unmodifiableList(out);
    }

    /** A typed array of these numbers. */
    public static TypedArray of(String kind, Object... values) {
        return new TypedArray(kind, Arrays.asList(values));
    }

    /** @return the kind */
    public String kind() {
        return kind;
    }

    /**
     * @return the values: Integer for 8-, 16- and 32-bit kinds (Long for
     *     Uint32Array), Double for the float kinds, BigInteger for the 64-bit kinds
     */
    public List<Object> values() {
        return values;
    }

    private static Object coerce(String kind, Object v) {
        if (kind.startsWith("Big")) {
            BigInteger b;
            if (v instanceof BigInteger) {
                b = (BigInteger) v;
            } else if (v instanceof Number && !(v instanceof Double) && !(v instanceof Float)) {
                b = BigInteger.valueOf(((Number) v).longValue());
            } else {
                b = Num.bigint(v);
            }
            b = b.mod(TWO_64);
            if (kind.equals("BigInt64Array") && b.compareTo(TWO_63) >= 0) {
                b = b.subtract(TWO_64);
            }
            return b;
        }
        double d = v instanceof Number ? ((Number) v).doubleValue() : Double.NaN;
        switch (kind) {
            case "Float64Array":
                return d;
            case "Float32Array":
                return (double) (float) d;
            case "Uint8ClampedArray":
                return Double.isNaN(d) ? 0 : (int) Math.max(0, Math.min(255, Math.rint(d)));
            default:
                long bits = toUint32(d);
                switch (kind) {
                    case "Int8Array":
                        return (int) (byte) bits;
                    case "Uint8Array":
                        return (int) (bits & 0xFF);
                    case "Int16Array":
                        return (int) (short) bits;
                    case "Uint16Array":
                        return (int) (bits & 0xFFFF);
                    case "Int32Array":
                        return (int) bits;
                    default:
                        return bits & 0xFFFFFFFFL;
                }
        }
    }

    /** JavaScript's ToUint32 (the low 32 bits of the truncated number). */
    private static long toUint32(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            return 0;
        }
        double t = d < 0 ? Math.ceil(d) : Math.floor(d);
        return new java.math.BigDecimal(t).toBigInteger().mod(BigInteger.ONE.shiftLeft(32)).longValue();
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof TypedArray) || !((TypedArray) o).kind.equals(kind)) {
            return false;
        }
        List<Object> other = ((TypedArray) o).values;
        if (other.size() != values.size()) {
            return false;
        }
        for (int i = 0; i < values.size(); i++) {
            Object a = values.get(i);
            Object b = other.get(i);
            if (a instanceof Double && b instanceof Double) {
                if (Double.compare((Double) a, (Double) b) != 0) {
                    return false;
                }
            } else if (!a.equals(b)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        return kind.hashCode() * 31 + values.hashCode();
    }

    @Override
    public String toString() {
        return kind + values;
    }
}
