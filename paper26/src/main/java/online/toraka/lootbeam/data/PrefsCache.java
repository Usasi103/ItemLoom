package online.toraka.lootbeam.data;

import dev.itemloom.paper.beam.data.PrefsLoad;
import dev.keystone.Keystone;
import dev.keystone.event.Events;
import dev.keystone.task.Tasks;

import online.toraka.lootbeam.Log;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 主线程缓存。进服异步预载，每次修改立即写穿到 {@link PrefsStore}；退服后等最后一次保存落盘再驱逐，秒退秒进也不会读到旧行。
 *
 * <p>热路径（每个掉落都要查一遍"这个玩家关没关光柱"）只走 {@link #peek}，绝不碰 JDBC。
 *
 * <p>读取失败（存储不可用、数据库被锁、I/O 错误）时缓存的是只读的默认值：只用于显示（光柱与提示音按默认运行），玩家的修改被拒绝并提示 {@code
 * lootbeam-prefs-unavailable}，这个玩家的任何内容都不写回（关服时也不写），并在他在线期间于异步线程重试读取、下次进服再读。只有数据库确实答复“没有这一行”时
 * 才从默认值新建可保存的记录。
 *
 * <p><b>Binary contract.</b> DialogMenu loads this class by name from ItemLoom's class loader and
 * calls {@code INSTANCE.peek(UUID)} by reflection. The class name, the {@code public static final
 * INSTANCE} field and the instance methods keep the shape of the Kotlin {@code object} they were
 * compiled from; {@link #editable(Player)} is an addition (2026-09-29).
 */
public final class PrefsCache {

    public static final PrefsCache INSTANCE = new PrefsCache();

    /** First retry of a failed read; each further retry waits twice as long, up to the cap. */
    static final long FIRST_RETRY_TICKS = 30 * 20L;

    static final long MAX_RETRY_TICKS = 300 * 20L;

    private static volatile boolean stopping;

    private static final ConcurrentHashMap<UUID, PlayerPrefs> players = new ConcurrentHashMap<>();

    private PrefsCache() {}

    /** The old {@code @SubscribeEvent} handlers (NORMAL, cancelled events included). */
    public static void listen() {
        stopping = false;
        Events.listen(PlayerJoinEvent.class, INSTANCE::onJoin);
        Events.listen(PlayerQuitEvent.class, INSTANCE::onQuit);
    }

    public final PlayerPrefs of(Player player) {
        return of(player.getUniqueId());
    }

    /**
     * 缓存命中或同步读一次（只会在预载还没落地就敲命令时发生）。读取失败时返回只读的默认值（{@link PlayerPrefs#isReadOnly()}），要修改先用 {@link
     * #editable}。
     */
    public final PlayerPrefs of(UUID uuid) {
        if (stopping) return PlayerPrefs.unavailable(uuid);
        PlayerPrefs cached = players.get(uuid);
        if (cached != null) {
            return cached;
        }
        PrefsLoad<PlayerPrefs> load = PrefsStore.load(uuid);
        if (stopping) return PlayerPrefs.unavailable(uuid);
        if (load.failed()) {
            PlayerPrefs standIn = load.prefs();
            PlayerPrefs raced = players.putIfAbsent(uuid, standIn);
            if (raced != null) {
                return raced;
            }
            reportFailure(uuid, load, FIRST_RETRY_TICKS);
            scheduleRetry(uuid, standIn, FIRST_RETRY_TICKS);
            return standIn;
        }
        PlayerPrefs loaded = load.prefs();
        // A good read replaces a read-only stand-in; an entry that is already savable stays.
        return players.compute(
                uuid,
                (key, existing) -> existing == null || existing.isReadOnly() ? loaded : existing);
    }

    /**
     * The player's preferences for a change they asked for, or null after telling them ({@code
     * lootbeam-prefs-unavailable}) that their stored preferences cannot be read right now, in which
     * case nothing may be changed or saved.
     */
    public final PlayerPrefs editable(Player player) {
        PlayerPrefs prefs = of(player);
        if (!prefs.isReadOnly()) {
            return prefs;
        }
        Log.lang(player, "lootbeam-prefs-unavailable");
        return null;
    }

    /** 热路径只看缓存；还没预载回来时返回 null，调用方按"默认开着"处理。读取失败的玩家在这里得到只读的默认值。 */
    public final PlayerPrefs peek(UUID uuid) {
        return players.get(uuid);
    }

    public final void save(PlayerPrefs prefs) {
        PrefsStore.saveAsync(
                prefs,
                // 写完了：玩家已经不在线就把缓存放掉
                () -> Tasks.run(() -> evictIfGone(prefs)));
    }

    private static void evictIfGone(PlayerPrefs prefs) {
        if (Bukkit.getPlayer(prefs.getUuid()) == null && prefs.getPendingSaves().get() == 0) {
            players.remove(prefs.getUuid(), prefs);
        }
    }

    /**
     * Retries the read behind {@code standIn} off the main thread for as long as that stand-in is
     * the cached entry of an online player (a quit drops it; the next join reads again).
     */
    private static void scheduleRetry(UUID uuid, PlayerPrefs standIn, long delayTicks) {
        if (stopping || !Keystone.plugin().isEnabled() || !PrefsStore.isReady()) {
            // No pool at all: nothing to retry against until the plugin is enabled again.
            return;
        }
        Tasks.asyncLater(
                delayTicks,
                () -> {
                    if (stopping || players.get(uuid) != standIn) {
                        return;
                    }
                    PrefsLoad<PlayerPrefs> load = PrefsStore.load(uuid);
                    Tasks.run(() -> retried(uuid, standIn, load, delayTicks));
                });
    }

    private static void retried(
            UUID uuid, PlayerPrefs standIn, PrefsLoad<PlayerPrefs> load, long delayTicks) {
        if (stopping || players.get(uuid) != standIn) {
            return;
        }
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) {
            players.remove(uuid, standIn);
            return;
        }
        if (load.failed()) {
            long next = Math.min(delayTicks * 2, MAX_RETRY_TICKS);
            reportFailure(uuid, load, next);
            scheduleRetry(uuid, standIn, next);
            return;
        }
        PlayerPrefs loaded = load.prefs();
        if (players.replace(uuid, standIn, loaded)) {
            Keystone.plugin()
                    .getLogger()
                    .info("已重新读到玩家 " + player.getName() + "（" + uuid + "）的掉落光柱设置，恢复正常运行与保存。");
            // The stand-in showed nearby beams; re-judge them for a player who had them off.
            if (!loaded.getBeams()) {
                online.toraka.lootbeam.engine.BeamEngine.refresh(player);
            }
        }
    }

    /**
     * The console report of a failed read (user decision 2026-09-29): the cause, then what is
     * disabled for this player and how it recovers. There is no third (backup) line: the database
     * file is only read, never copied or changed.
     */
    private static void reportFailure(UUID uuid, PrefsLoad<PlayerPrefs> load, long retryTicks) {
        Player player = Bukkit.getPlayer(uuid);
        // "Alice（uuid）的…" online, "uuid 的…" when they already left.
        String who = player != null ? player.getName() + "（" + uuid + "）" : uuid + " ";
        String recovery =
                PrefsStore.isReady()
                        ? retryTicks / 20
                                + " 秒后自动重读，他下次进服也会重读；一直读不到时检查 data.db 是否被其他程序占用或已损坏，修好后重启服务器。"
                        : "存储恢复前不会重读；修好 data.db 后重启服务器。";
        java.util.logging.Logger logger = Keystone.plugin().getLogger();
        // Both stores read on their own async threads: keep each two-line report together.
        synchronized (PrefsLoad.class) {
            logger.severe("读取玩家 " + who + "的掉落光柱设置失败：" + load.reason());
            logger.severe(
                    "这名玩家的光柱与掉落提示音暂按默认运行，修改会被拒绝；读到之前插件不会写入 "
                            + PrefsStore.file().getPath()
                            + " 里他的设置（关服也不写）。"
                            + recovery);
        }
    }

    public final void onJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Tasks.async(() -> of(uuid));
    }

    public final void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        PlayerPrefs prefs = players.get(uuid);
        if (prefs == null) {
            return;
        }
        // A read-only stand-in was never saved: drop it, so the next join reads again.
        if (prefs.isReadOnly() || prefs.getPendingSaves().get() == 0) {
            players.remove(uuid, prefs);
        }
    }

    public final void shutdown() {
        stopping = true;
        for (PlayerPrefs prefs : players.values()) {
            // Read-only stand-ins hold defaults, not the player's settings: never write them back.
            if (!prefs.isReadOnly()) {
                PrefsStore.saveAsync(prefs);
            }
        }
        PrefsStore.shutdown();
        players.clear();
    }
}
