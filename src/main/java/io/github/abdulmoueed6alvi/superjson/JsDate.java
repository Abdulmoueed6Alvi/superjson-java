package io.github.abdulmoueed6alvi.superjson;

import java.util.Objects;

/**
 * A JavaScript Date that {@link java.time.Instant} should not stand for: an
 * invalid date (text {@code ""}) or a date text this library cannot read
 * exactly, such as one in local time. It keeps the text and writes it back
 * unchanged.
 */
public final class JsDate {
    private final String text;

    /** @param text the date text; {@code ""} for an invalid date */
    public JsDate(String text) {
        this.text = Objects.requireNonNull(text);
    }

    /** An invalid date, as {@code new Date("nope")}. */
    public static JsDate invalid() {
        return new JsDate("");
    }

    /** @return the text as sent */
    public String text() {
        return text;
    }

    /** @return whether the text is not empty */
    public boolean isValid() {
        return !text.isEmpty();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof JsDate && ((JsDate) o).text.equals(text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }

    @Override
    public String toString() {
        return text;
    }
}
