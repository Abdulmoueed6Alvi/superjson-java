package io.github.abdulmoueed6alvi.superjson;

import java.util.Objects;

/** A JavaScript URL object, kept as its text (the href). {@link java.net.URI} values are written as URLs too. */
public final class JsUrl {
    private final String href;

    /** @param href the URL text */
    public JsUrl(String href) {
        this.href = Objects.requireNonNull(href);
    }

    /** @return the URL text */
    public String href() {
        return href;
    }

    /** @return the URL as a {@link java.net.URI} */
    public java.net.URI toUri() {
        return java.net.URI.create(href);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof JsUrl && ((JsUrl) o).href.equals(href);
    }

    @Override
    public int hashCode() {
        return href.hashCode();
    }

    @Override
    public String toString() {
        return href;
    }
}
