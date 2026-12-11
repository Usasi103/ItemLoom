package online.toraka.lootbeam.data;

import dev.itemloom.paper.beam.compat.ModuleFiles;
import dev.itemloom.paper.beam.data.PrefsLoad;
import dev.keystone.Keystone;
import dev.keystone.storage.DataSources;
import dev.keystone.storage.StorageWriter;

import online.toraka.lootbeam.Log;

import java.io.File;
import java.util.UUID;
import java.util.concurrent.Executor;

import javax.sql.DataSource;

/**
 * SQLite persistence for player loot beam preferences ({@code plugins/LootBeam/data.db}), queuing
 * all writes through Keystone's single-threaded {@link StorageWriter}.
 */
public final class PrefsStore {

    private static DataSource dataSource;
    private static PrefsDatabase database;
    private static volatile boolean ready;

    private PrefsStore() {}

    public static boolean isReady() {
        return ready;
    }

    /** The old ENABLE awake: open LootBeam/data.db and create the table. */
    public static void setup() {
        try {
            File file = file();
            File parent = file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            dataSource = DataSources.sqlite(file);
            database = new PrefsDatabase(dataSource);
            database.createTable();
            ready = true;
            Log.storage("SQLite " + file.getName());
        } catch (Exception ex) {
            close();
            severe("打开 " + file().getPath() + " 失败：" + PrefsLoad.describe(ex));
            severe("掉落光柱设置已停用：所有玩家暂按默认运行，修改会被拒绝，插件不会写入这个数据库；修好 data.db 后重启服务器。");
            dev.keystone.log.Log.error("Failed to open lootbeam database " + file().getPath(), ex);
        }
    }

    /** The database file, relative to the server folder as the console shows it. */
    static File file() {
        return new File(ModuleFiles.lootBeam(), "data.db");
    }

    public static PlayerPrefs defaults(UUID uuid) {
        return new PlayerPrefs(uuid, true, true);
    }

    /**
     * Blocking database lookup (async thread or cache-miss fallback). Only absent rows yield
     * savable defaults; failures return read-only defaults that callers must not persist.
     */
    public static PrefsLoad<PlayerPrefs> load(UUID uuid) {
        PrefsDatabase current = database;
        if (!ready || current == null) {
            return PrefsLoad.failed(
                    PlayerPrefs.unavailable(uuid),
                    new IllegalStateException("掉落光柱数据库没有打开（启动时打开 LootBeam/data.db 失败，见启动日志）"));
        }
        return attempt(current, uuid);
    }

    /** One read: found, not found, or failed. Never throws. */
    static PrefsLoad<PlayerPrefs> attempt(PrefsDatabase database, UUID uuid) {
        try {
            PrefsDatabase.Row row = database.load(uuid);
            return row == null
                    ? PrefsLoad.notFound(defaults(uuid))
                    : PrefsLoad.found(new PlayerPrefs(uuid, row.beams(), row.sounds()));
        } catch (Exception t) {
            return PrefsLoad.failed(PlayerPrefs.unavailable(uuid), t);
        }
    }

    public static void saveAsync(PlayerPrefs prefs) {
        saveAsync(prefs, () -> {});
    }

    /** Snapshots and queues an async write; refuses read-only defaults from failed reads. */
    public static void saveAsync(PlayerPrefs prefs, Runnable onDone) {
        if (prefs.isReadOnly()) {
            severe("已拒绝保存玩家 " + prefs.getUuid() + " 的掉落光柱设置：这是读取失败时的只读默认值，不能写入 data.db。");
            return;
        }
        if (!ready) {
            return;
        }
        submit(task -> StorageWriter.execute(task::run), database, prefs, onDone);
    }

    /**
     * Snapshots {@code prefs} and queues the upsert on {@code writer}. Returns false, without
     * queueing anything, for read-only preferences.
     */
    static boolean submit(
            Executor writer, PrefsDatabase database, PlayerPrefs prefs, Runnable onDone) {
        if (prefs.isReadOnly()) {
            return false;
        }
        UUID uuid = prefs.getUuid();
        int beams = prefs.getBeams() ? 1 : 0;
        int sounds = prefs.getSounds() ? 1 : 0;
        prefs.getPendingSaves().incrementAndGet();
        writer.execute(
                () -> {
                    try {
                        database.upsert(uuid, beams, sounds, System.currentTimeMillis());
                    } catch (Exception t) {
                        severe(
                                "Saving loot beam preferences for "
                                        + uuid
                                        + " failed: "
                                        + t.getMessage());
                    } finally {
                        prefs.getPendingSaves().decrementAndGet();
                        try {
                            onDone.run();
                        } catch (Exception ignored) {
                            // The eviction callback must not break the writer.
                        }
                    }
                });
        return true;
    }

    /** Drains queued writes on disable before the plugin shuts down {@link StorageWriter}. */
    public static void shutdown() {
        StorageWriter.drain();
    }

    /** Closes the connection pool once the writer is closed. */
    public static void close() {
        ready = false;
        DataSource source = dataSource;
        dataSource = null;
        if (source == null) {
            return;
        }
        try {
            DataSources.close(source);
        } catch (Exception e) {
            severe("Closing LootBeam/data.db failed: " + e.getMessage());
        }
    }

    private static void severe(String text) {
        Keystone.plugin().getLogger().severe(text);
    }
}
