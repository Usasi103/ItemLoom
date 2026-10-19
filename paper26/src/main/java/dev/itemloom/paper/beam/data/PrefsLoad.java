package dev.itemloom.paper.beam.data;

/**
 * What one preference read found, for both stores ({@code Ambience/data.db} and {@code
 * LootBeam/data.db}). Only {@link Outcome#NOT_FOUND} - the database answered and the player has no
 * row - may start a new, savable entry from the defaults; a {@link Outcome#FAILED} read yields
 * read-only defaults that are shown but never saved (user rule 2026-09-29: a failed read must not
 * overwrite the player's real row).
 *
 * @param outcome found, not found, or failed
 * @param prefs the stored row, the savable defaults, or the read-only defaults
 * @param error why the read failed; null unless {@link Outcome#FAILED}
 * @param <P> the store's preference type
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
