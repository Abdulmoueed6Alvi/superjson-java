package io.github.abdulmoueed6alvi.superjson;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A JavaScript Error read from a payload: its name ({@code TypeError}...),
 * message, cause (any value, when the error had one), stack and any extra
 * properties allowed with {@link Serializer#allowErrorProps}. Java exceptions
 * are written as errors too; a JsError is written back as it came.
 */
public class JsError extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final String name;
    private final boolean hasCause;
    private final transient Object jsCause;
    private final transient Object stack;
    private final transient Map<String, Object> props;

    /** An error with this name and message and no cause. */
    public JsError(String name, String message) {
        this(name, message, false, null, Js.UNDEFINED, new LinkedHashMap<>());
    }

    /** An error with this name, message and cause (any value). */
    public JsError(String name, String message, Object cause) {
        this(name, message, true, cause, Js.UNDEFINED, new LinkedHashMap<>());
    }

    JsError(String name, String message, boolean hasCause, Object cause, Object stack, Map<String, Object> props) {
        super(message, null, false, false);
        this.name = name;
        this.hasCause = hasCause;
        this.jsCause = cause;
        this.stack = stack;
        this.props = props;
    }

    /** @return the error's name, such as {@code TypeError} */
    public String name() {
        return name;
    }

    /** @return whether the error had a cause */
    public boolean hasCause() {
        return hasCause;
    }

    /** @return the cause (any value), or null without one */
    public Object jsCause() {
        return jsCause;
    }

    /** @return the stack text as sent, or {@link Js#UNDEFINED} */
    public Object stack() {
        return stack;
    }

    /** @return extra properties (only those allowed with allowErrorProps) */
    public Map<String, Object> props() {
        return props;
    }

    @Override
    public String toString() {
        return name + ": " + getMessage();
    }
}
