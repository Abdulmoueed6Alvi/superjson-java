package io.github.abdulmoueed6alvi.superjson;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;

/** Numbers as JavaScript sees them. */
final class Num {
    static final long MAX_SAFE = 9007199254740991L;
    private static final BigInteger BIG_MAX_SAFE = BigInteger.valueOf(MAX_SAFE);

    private Num() {
    }

    /** Whether a value is a JavaScript number (not a bigint). */
    static boolean isNumber(Object o) {
        return o instanceof Number && !(o instanceof BigInteger);
    }

    /** Integral Java numbers that are too big for a JavaScript number, as a BigInteger; otherwise null. */
    static BigInteger asBigint(Object o) {
        if (o instanceof BigInteger) {
            return (BigInteger) o;
        }
        if (o instanceof Long || o instanceof java.util.concurrent.atomic.AtomicLong) {
            long v = ((Number) o).longValue();
            return Math.abs(v) > MAX_SAFE || v == Long.MIN_VALUE ? BigInteger.valueOf(v) : null;
        }
        return null;
    }

    /** Number.prototype.toString for a double. */
    static String format(double v) {
        if (Double.isNaN(v)) {
            return "NaN";
        }
        if (Double.isInfinite(v)) {
            return v > 0 ? "Infinity" : "-Infinity";
        }
        if (v == 0) {
            return "0";
        }
        String sign = v < 0 ? "-" : "";
        double abs = Math.abs(v);
        BigDecimal exact = new BigDecimal(abs);
        BigDecimal shortest = exact;
        for (int p = 1; p <= 17; p++) {
            BigDecimal r = exact.round(new MathContext(p, RoundingMode.HALF_EVEN));
            if (r.doubleValue() == abs) {
                shortest = r;
                break;
            }
        }
        String digits = shortest.unscaledValue().toString();
        int scale = shortest.scale();
        int stripped = digits.length();
        while (stripped > 1 && digits.charAt(stripped - 1) == '0') {
            stripped--;
        }
        scale -= digits.length() - stripped;
        digits = digits.substring(0, stripped);
        int k = digits.length();
        int n = k - scale; // decimal point position
        String body;
        if (k <= n && n <= 21) {
            body = digits + "0".repeat(n - k);
        } else if (n > 0 && n <= 21) {
            body = digits.substring(0, n) + "." + digits.substring(n);
        } else if (n > -6 && n <= 0) {
            body = "0." + "0".repeat(-n) + digits;
        } else {
            int e = n - 1;
            String es = e < 0 ? "-" + (-e) : "+" + e;
            body = k == 1 ? digits + "e" + es : digits.charAt(0) + "." + digits.substring(1) + "e" + es;
        }
        return sign + body;
    }

    /** A Java number as JavaScript's String(n). */
    static String format(Number n) {
        if (n instanceof Float) {
            // a float is meant as its shortest decimal (0.1f is 0.1, not 0.10000000149011612)
            float f = n.floatValue();
            return Float.isNaN(f) || Float.isInfinite(f) ? format(n.doubleValue()) : format(Double.parseDouble(Float.toString(f)));
        }
        if (n instanceof Integer || n instanceof Short || n instanceof Byte
            || ((n instanceof Long) && Math.abs(n.longValue()) <= MAX_SAFE)) {
            return Long.toString(n.longValue());
        }
        return format(n.doubleValue());
    }

    /** The JSON number as Java reads it: Integer, Long within the safe range, or Double. */
    static Number fromJson(String text) {
        if (text.equals("-0")) {
            return -0.0;
        }
        if (text.indexOf('.') < 0 && text.indexOf('e') < 0 && text.indexOf('E') < 0) {
            String digits = text.startsWith("-") ? text.substring(1) : text;
            if (digits.length() <= 16) {
                long v = Long.parseLong(text);
                if (Math.abs(v) <= MAX_SAFE) {
                    return v >= Integer.MIN_VALUE && v <= Integer.MAX_VALUE ? (Number) (int) v : (Number) v;
                }
            }
        }
        return Double.parseDouble(text);
    }

    /** A number as the plainest Java type: Integer, Long or Double. */
    static Number normalize(double d) {
        if (d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) <= MAX_SAFE && !(d == 0 && 1 / d < 0)) {
            long v = (long) d;
            return v >= Integer.MIN_VALUE && v <= Integer.MAX_VALUE ? (Number) (int) v : (Number) v;
        }
        return d;
    }

    /** BigInt(value) as JavaScript reads it. */
    static BigInteger bigint(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value ? BigInteger.ONE : BigInteger.ZERO;
        }
        if (value instanceof BigInteger) {
            return (BigInteger) value;
        }
        if (value instanceof Number) {
            if (value instanceof Integer || value instanceof Long) {
                return BigInteger.valueOf(((Number) value).longValue());
            }
            double d = ((Number) value).doubleValue();
            if (!Double.isInfinite(d) && !Double.isNaN(d) && d == Math.rint(d)) {
                return new BigDecimal(d).toBigIntegerExact();
            }
            throw new SuperJsonException("The number " + format(d) + " cannot be converted to a BigInt because it is not an integer");
        }
        if (value instanceof String) {
            String t = trimJs((String) value);
            if (t.isEmpty()) {
                return BigInteger.ZERO;
            }
            try {
                if (t.matches("[+-]?[0-9]+")) {
                    return new BigInteger(t.startsWith("+") ? t.substring(1) : t);
                }
                if (t.matches("0[xX][0-9a-fA-F]+")) {
                    return new BigInteger(t.substring(2), 16);
                }
                if (t.matches("0[oO][0-7]+")) {
                    return new BigInteger(t.substring(2), 8);
                }
                if (t.matches("0[bB][01]+")) {
                    return new BigInteger(t.substring(2), 2);
                }
            } catch (NumberFormatException e) {
                // fall through
            }
            throw new SuperJsonException("Cannot convert " + value + " to a BigInt");
        }
        throw new SuperJsonException("Cannot convert " + (value == Js.UNDEFINED ? "undefined" : String.valueOf(value)) + " to a BigInt");
    }

    /** String.prototype.trim: whitespace and line terminators. */
    static String trimJs(String s) {
        int a = 0;
        int b = s.length();
        while (a < b && isJsSpace(s.charAt(a))) {
            a++;
        }
        while (b > a && isJsSpace(s.charAt(b - 1))) {
            b--;
        }
        return s.substring(a, b);
    }

    private static boolean isJsSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == 0x0C || c == 0xA0 || c == 0xFEFF
            || c == 0x1680 || (c >= 0x2000 && c <= 0x200A) || c == 0x2028 || c == 0x2029 || c == 0x202F
            || c == 0x205F || c == 0x3000;
    }

    static boolean isSafe(BigInteger b) {
        return b.abs().compareTo(BIG_MAX_SAFE) <= 0;
    }
}
