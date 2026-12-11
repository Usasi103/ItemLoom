package online.toraka.lootbeam.data;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Per-player loot beam and chime preferences mutated on the main thread and persisted through
 * {@link PrefsStore}. Failed reads yield a read-only default snapshot that is never written back.
 *
 * <p><b>Frozen contract:</b> class name, constructor, and getters ({@code getBeams()}, {@code
 * getSounds()}) are referenced by external callers.
 */
public final class PlayerPrefs {

    private final UUID uuid;
    private boolean beams;
    private boolean sounds;
    private final boolean readOnly;
    private final AtomicInteger pendingSaves = new AtomicInteger();

    public PlayerPrefs(UUID uuid, boolean beams, boolean sounds) {
        this(uuid, beams, sounds, false);
    }

    private PlayerPrefs(UUID uuid, boolean beams, boolean sounds, boolean readOnly) {
        this.uuid = uuid;
        this.beams = beams;
        this.sounds = sounds;
        this.readOnly = readOnly;
    }

    /** The defaults, for display only: shown while the player's stored row cannot be read. */
    public static PlayerPrefs unavailable(UUID uuid) {
        return new PlayerPrefs(uuid, true, true, true);
    }

    public final UUID getUuid() {
        return uuid;
    }

    public final boolean getBeams() {
        return beams;
    }

    public final void setBeams(boolean beams) {
        requireWritable();
        this.beams = beams;
    }

    public final boolean getSounds() {
        return sounds;
    }

    public final void setSounds(boolean sounds) {
        requireWritable();
        this.sounds = sounds;
    }

    /** True for the stand-in cached after a failed read: never changed, never saved. */
    public final boolean isReadOnly() {
        return readOnly;
    }

    public final AtomicInteger getPendingSaves() {
        return pendingSaves;
    }

    private void requireWritable() {
        if (readOnly) {
            throw new IllegalStateException("Loot beam preferences of " + uuid + " are read-only");
        }
    }
}
