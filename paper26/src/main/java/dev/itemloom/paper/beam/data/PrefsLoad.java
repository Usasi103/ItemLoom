package dev.itemloom.paper.beam.data;

/**
 * Three-state preference read result. Only {@link Outcome#NOT_FOUND} may initialize a savable
 * default record; {@link Outcome#FAILED} returns read-only defaults that are never written back.
 *
 * @param outcome found, not found, or failed
 * @param prefs stored row, savable defaults, or read-only defaults
 * @param error failure cause, or {@code null} unless {@link Outcome#FAILED}
 * @param <P> preference type
 */
public record PrefsLoad<P>(Outcome outcome, P prefs, Throwable error) {

    /** The three answers a read can give. */
    public enum Outcome {
        FOUND,
        NOT_FOUND,
        FAILED,
    }

    public static <P> PrefsLoad<P> found(P prefs) {
        return new PrefsLoad<>(Outcome.FOUND, prefs, null);
    }

    public static <P> PrefsLoad<P> notFound(P defaults) {
        return new PrefsLoad<>(Outcome.NOT_FOUND, defaults, null);
    }

    public static <P> PrefsLoad<P> failed(P readOnlyDefaults, Throwable error) {
        return new PrefsLoad<>(Outcome.FAILED, readOnlyDefaults, error);
    }

    public boolean failed() {
        return outcome == Outcome.FAILED;
    }

    /** One line for the log: the exception type and message. */
    public String reason() {
        return error == null ? "" : describe(error);
    }

    /** {@code SQLiteException: [SQLITE_BUSY] ...}; the bare message for our own state errors. */
    public static String describe(Throwable error) {
        String message = error.getMessage();
        if (message == null) {
            return error.getClass().getName();
        }
        if (error instanceof IllegalStateException) {
            return message;
        }
        return error.getClass().getSimpleName() + ": " + message;
    }
}
