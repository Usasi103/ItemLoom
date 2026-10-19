package online.toraka.lootbeam.data;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 一个玩家的光柱偏好。所有修改都在主线程，保存走 {@link PrefsStore} 的存储线程。
 *
 * <p>两个开关分开：有人不想看满地光柱但想听见出货提示，也有人反过来。
 *
 * <p><b>Binary contract.</b> DialogMenu reads the preference by reflection ({@code
 * PrefsCache.INSTANCE.peek(uuid)}, then {@code getBeams()} / {@code getSounds()}): the class name,
 * the constructor and the accessors keep the shape the Kotlin class compiled to. Additions only:
 * {@link #unavailable(UUID)} and {@link #isReadOnly()} (2026-09-29).
 *
 * <p>读取失败时缓存的是只读的默认值：只用于显示，修改会抛异常（调用方先用 {@link PrefsCache#editable} 拒绝），也永远不会被保存。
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
