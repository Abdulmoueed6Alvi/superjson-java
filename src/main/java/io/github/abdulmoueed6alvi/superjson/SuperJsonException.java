package io.github.abdulmoueed6alvi.superjson;

/**
 * Thrown for values superjson cannot write and payloads it cannot read, with
 * superjson's own messages ("Trying to deserialize unknown class 'X'", ...).
 */
public final class SuperJsonException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    SuperJsonException(String message) {
        super(message);
    }

    SuperJsonException(String message, Throwable cause) {
        super(message, cause);
    }
}
