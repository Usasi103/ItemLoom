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
 * SQLite 持久化（plugins/LootBeam/data.db），一行一个玩家。
 *
 * <p>所有写入走 Keystone 的单线程存储队列（与环境效果的偏好共用），保证同一玩家的两次保存不会乱序；读是阻塞
 * JDBC，只应在异步线程调用（进服预载），主线程只在缓存未命中时兜底读一次。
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
        } catch (Throwable ex) {
            close();
            severe("打开 " + file().getPath() + " 失败：" + PrefsLoad.describe(ex));
            severe("掉落光柱设置已停用：所有玩家暂按默认运行，修改会被拒绝，插件不会写入这个数据库；修好 data.db 后重启服务器。");
            ex.printStackTrace();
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
     * 阻塞读，只在异步线程调用（或缓存未命中时主线程兜底一次）。只有数据库确实答复“没有这一行”时才给出可保存的默认值；存储不可用或读取出错时 给出只读的默认值（{@link
     * PrefsLoad#failed()}），调用方不得保存它。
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
        } catch (Throwable t) {
            return PrefsLoad.failed(PlayerPrefs.unavailable(uuid), t);
        }
    }

    public static void saveAsync(PlayerPrefs prefs) {
        saveAsync(prefs, () -> {});
    }

    /** 立刻快照，再在存储线程写入；写完后调用 onDone（在存储线程上）。读取失败时缓存的只读默认值一律拒绝写入，以免覆盖玩家库里真实的设置。 */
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
                    } catch (Throwable t) {
                        severe(
                                "Saving loot beam preferences for "
                                        + uuid
                                        + " failed: "
                                        + t.getMessage());
                    } finally {
                        prefs.getPendingSaves().decrementAndGet();
                        try {
                            onDone.run();
                        } catch (Throwable ignored) {
                            // The eviction callback must not break the writer.
                        }
                    }
                });
        return true;
    }

    /** 关服时排空队列（队列本身由主类最后关闭）。 */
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
