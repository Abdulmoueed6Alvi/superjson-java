package io.github.abdulmoueed6alvi.superjson;

import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Dates as JavaScript writes them (toISOString) and reads them (new Date(x)). */
final class Dates {
    private static final long MAX_MS = 8640000000000000L;
    private static final Pattern ISO = Pattern.compile(
        "([+-]\\d{6}|\\d{4})(?:-(\\d\\d)(?:-(\\d\\d))?)?(?:T(\\d\\d):(\\d\\d)(?::(\\d\\d)(?:[.,](\\d+))?)?(Z|[+-]\\d\\d:\\d\\d)?)?");

    private Dates() {
    }

    static String toIso(long ms) {
        long days = Math.floorDiv(ms, 86400000L);
        long rest = Math.floorMod(ms, 86400000L);
        long[] ymd = civil(days);
        long y = ymd[0];
        String year = y >= 0 && y <= 9999 ? String.format("%04d", y) : String.format("%s%06d", y < 0 ? "-" : "+", Math.abs(y));
        return String.format("%s-%02d-%02dT%02d:%02d:%02d.%03dZ", year, ymd[1], ymd[2], rest / 3600000,
            rest % 3600000 / 60000, rest % 60000 / 1000, rest % 1000);
    }

    static long toMs(Instant instant) {
        return Math.addExact(Math.multiplyExact(instant.getEpochSecond(), 1000L), instant.getNano() / 1000000);
    }

    /** new Date(value): an Instant, or a JsDate when Instant should not stand for it. */
    static Object fromJs(Object value) {
        if (value == null || value instanceof Boolean) {
            return fromMs(Boolean.TRUE.equals(value) ? 1 : 0);
        }
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                return JsDate.invalid();
            }
            if (Math.abs(d) > MAX_MS) {
                return JsDate.invalid();
            }
            return fromMs((long) (d < 0 ? Math.ceil(d) : Math.floor(d)));
        }
        if (!(value instanceof String)) {
            return JsDate.invalid();
        }
        String s = (String) value;
        Matcher m = ISO.matcher(s);
        if (!m.matches() || m.group(1).equals("-000000")) {
            return new JsDate(s);
        }
        boolean hasTime = m.group(4) != null;
        String zone = m.group(8);
        if (hasTime && zone == null) {
            return new JsDate(s); // local time: depends on the reader's time zone
        }
        long year = Long.parseLong(m.group(1).replace("+", ""));
        int month = m.group(2) != null ? Integer.parseInt(m.group(2)) : 1;
        int day = m.group(3) != null ? Integer.parseInt(m.group(3)) : 1;
        int hour = hasTime ? Integer.parseInt(m.group(4)) : 0;
        int min = hasTime ? Integer.parseInt(m.group(5)) : 0;
        int sec = m.group(6) != null ? Integer.parseInt(m.group(6)) : 0;
        int milli = 0;
        if (m.group(7) != null) {
            String f = (m.group(7) + "00").substring(0, 3);
            milli = Integer.parseInt(f);
        }
        boolean leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
        int[] lengths = {31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
        boolean midnight = hour == 24 && min == 0 && sec == 0 && milli == 0;
        if (month < 1 || month > 12 || day < 1 || day > lengths[month - 1] || (hour > 23 && !midnight) || min > 59 || sec > 59) {
            return JsDate.invalid();
        }
        long offset = 0;
        if (zone != null && !zone.equals("Z")) {
            int oh = Integer.parseInt(zone.substring(1, 3));
            int om = Integer.parseInt(zone.substring(4, 6));
            if (oh > 23 || om > 59) {
                return JsDate.invalid();
            }
            offset = (zone.charAt(0) == '-' ? -1 : 1) * (oh * 60L + om) * 60000L;
        }
        long ms = days(year, month, day) * 86400000L + ((hour * 60L + min) * 60 + sec) * 1000 + milli - offset;
        return fromMs(ms);
    }

    static Object fromMs(long ms) {
        if (Math.abs(ms) > MAX_MS) {
            return JsDate.invalid();
        }
        return Instant.ofEpochMilli(ms);
    }

    private static long days(long y, int m, int d) {
        y -= m <= 2 ? 1 : 0;
        long era = Math.floorDiv(y, 400);
        long yoe = y - era * 400;
        long doy = (153L * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
        long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097 + doe - 719468;
    }

    private static long[] civil(long z) {
        z += 719468;
        long era = Math.floorDiv(z, 146097);
        long doe = z - era * 146097;
        long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
        long y = yoe + era * 400;
        long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        long mp = (5 * doy + 2) / 153;
        long d = doy - (153 * mp + 2) / 5 + 1;
        long m = mp + (mp < 10 ? 3 : -9);
        return new long[] {y + (m <= 2 ? 1 : 0), m, d};
    }
}
