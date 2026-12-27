package io.github.abdulmoueed6alvi.superjson;

import java.util.regex.Pattern;

/**
 * A JavaScript regular expression: its source and flags, normalized the way
 * {@code new RegExp(source, flags)} normalizes them ({@code ""} becomes
 * {@code (?:)}, a bare {@code /} becomes {@code \/}, flags in JavaScript's
 * order).
 */
public final class JsRegExp {
    private static final String FLAG_ORDER = "dgimsuvy";

    private final String source;
    private final String flags;

    /**
     * @param source the pattern
     * @param flags such as {@code "gi"}
     * @throws IllegalArgumentException for flags JavaScript rejects
     */
    public JsRegExp(String source, String flags) {
        this.source = escapeSource(source);
        this.flags = normalizeFlags(flags);
    }

    /** @param source the pattern, with no flags */
    public JsRegExp(String source) {
        this(source, "");
    }

    /**
     * Reads a {@link Pattern}: CASE_INSENSITIVE, MULTILINE and DOTALL become
     * i, m and s; the syntax is not translated.
     */
    public static JsRegExp from(Pattern pattern) {
        StringBuilder f = new StringBuilder();
        int bits = pattern.flags();
        if ((bits & Pattern.CASE_INSENSITIVE) != 0) {
            f.append('i');
        }
        if ((bits & Pattern.MULTILINE) != 0) {
            f.append('m');
        }
        if ((bits & Pattern.DOTALL) != 0) {
            f.append('s');
        }
        return new JsRegExp(pattern.pattern(), f.toString());
    }

    /**
     * Reads a {@code /source/flags} literal, as {@code String(regexp)} writes
     * it and superjson sends it.
     */
    public static JsRegExp parse(String literal) {
        int last = literal.lastIndexOf('/');
        String body = literal.substring(Math.min(1, literal.length()), Math.max(Math.min(1, literal.length()), last));
        String flags = last < 0 ? literal : literal.substring(last + 1);
        return new JsRegExp(body, flags);
    }

    /** @return the source, as RegExp.prototype.source gives it */
    public String source() {
        return source;
    }

    /** @return the flags, in JavaScript's order */
    public String flags() {
        return flags;
    }

    /** @return the regexp compiled as a Java pattern (best effort: i, m, s and u carry over) */
    public Pattern toPattern() {
        int bits = 0;
        if (flags.indexOf('i') >= 0) {
            bits |= Pattern.CASE_INSENSITIVE;
        }
        if (flags.indexOf('m') >= 0) {
            bits |= Pattern.MULTILINE;
        }
        if (flags.indexOf('s') >= 0) {
            bits |= Pattern.DOTALL;
        }
        if (flags.indexOf('u') >= 0 || flags.indexOf('v') >= 0) {
            bits |= Pattern.UNICODE_CASE;
        }
        return Pattern.compile(source.equals("(?:)") ? "" : source.replace("\\/", "/"), bits);
    }

    private static String normalizeFlags(String flags) {
        boolean[] seen = new boolean[FLAG_ORDER.length()];
        for (int i = 0; i < flags.length(); i++) {
            int at = FLAG_ORDER.indexOf(flags.charAt(i));
            if (at < 0 || seen[at]) {
                throw new IllegalArgumentException("Invalid flags supplied to RegExp constructor '" + flags + "'");
            }
            seen[at] = true;
        }
        if (seen[FLAG_ORDER.indexOf('u')] && seen[FLAG_ORDER.indexOf('v')]) {
            throw new IllegalArgumentException("Invalid flags supplied to RegExp constructor '" + flags + "'");
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < seen.length; i++) {
            if (seen[i]) {
                out.append(FLAG_ORDER.charAt(i));
            }
        }
        return out.toString();
    }

    private static String escapeSource(String source) {
        if (source.isEmpty()) {
            return "(?:)";
        }
        StringBuilder out = new StringBuilder();
        boolean escaped = false;
        boolean inClass = false;
        for (int i = 0; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (escaped) {
                escaped = false;
                out.append(ch == '\n' ? 'n' : ch == '\r' ? 'r' : ch);
                continue;
            }
            if (ch == '\\') {
                escaped = true;
            } else if (ch == '[') {
                inClass = true;
            } else if (ch == ']') {
                inClass = false;
            } else if (ch == '/' && !inClass) {
                out.append('\\');
            } else if (ch == '\n') {
                out.append("\\n");
                continue;
            } else if (ch == '\r') {
                out.append("\\r");
                continue;
            } else if (ch == '\u2028' || ch == '\u2029') {
                out.append(ch == '\u2028' ? "\\u2028" : "\\u2029");
                continue;
            }
            out.append(ch);
        }
        return out.toString();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof JsRegExp && ((JsRegExp) o).source.equals(source) && ((JsRegExp) o).flags.equals(flags);
    }

    @Override
    public int hashCode() {
        return source.hashCode() * 31 + flags.hashCode();
    }

    @Override
    public String toString() {
        return "/" + source + "/" + flags;
    }
}
