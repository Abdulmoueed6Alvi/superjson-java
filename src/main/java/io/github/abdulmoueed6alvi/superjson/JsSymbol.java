package io.github.abdulmoueed6alvi.superjson;

/**
 * A stand-in for a JavaScript symbol, for use with
 * {@link Serializer#registerSymbol}: it matches by identity and is sent with
 * its description.
 */
public final class JsSymbol {
    private final String description;

    /** @param description the symbol's description, or null for none */
    public JsSymbol(String description) {
        this.description = description;
    }

    /** @return the description, or null */
    public String description() {
        return description;
    }

    @Override
    public String toString() {
        return "Symbol(" + (description == null ? "" : description) + ")";
    }
}
